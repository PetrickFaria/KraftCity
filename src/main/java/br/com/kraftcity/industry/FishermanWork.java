package br.com.kraftcity.industry;

import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.WorkBlock;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

public final class FishermanWork {
    public static final int CYCLE_TICKS=3000;
    private static final int SURFACE_MIN_DEPTH=1, SURFACE_MAX_DEPTH=5;
    private static final double FRONT_OFFSET=.24;
    private static final int WATER_RADIUS=2, CAST_RADIUS=4;
    private static final int[] FORWARD_CELLS={2,1};
    private static final int[] LATERAL_CELLS={0,-1,1,-2,2};
    private static final int[] CAST_SIDES={0,-1,1,-2,2,-3,3,-4,4};
    private record Cast(BlockPos hook,long tick) {}
    private static final java.util.Map<Villager,Cast> CASTS=new java.util.WeakHashMap<>();
    private record Access(BlockPos post,BlockPos landing) {}
    private static final java.util.Map<Villager,Access> ACCESS=new java.util.WeakHashMap<>();

    static void pause(Villager worker) {
        var old=CASTS.remove(worker);
        if(old!=null)IndustryNetwork.clearFishingLine(worker,old.hook);
    }

    static boolean casting(Villager worker) {
        return CASTS.containsKey(worker);
    }

    public static net.minecraft.world.phys.AABB bounds(BlockPos post) {
        return new net.minecraft.world.phys.AABB(post.offset(-2,-7,-2),post.offset(3,4,3));
    }

    private record WaterFailure(BlockPos pos, String reason) {
        String details(ServerLevel level) {
            if (!level.hasChunkAt(pos)) return pos.toShortString() + " — " + reason;
            var state=level.getBlockState(pos);
            var fluid=state.getFluidState();
            var block=net.minecraft.core.Registry.BLOCK.getKey(state.getBlock());
            var fluidId=net.minecraft.core.Registry.FLUID.getKey(fluid.getType());
            String waterLevel=state.hasProperty(LiquidBlock.LEVEL)?" nível "+state.getValue(LiquidBlock.LEVEL):"";
            String falling=fluid.hasProperty(FlowingFluid.FALLING)&&fluid.getValue(FlowingFluid.FALLING)?", em queda":"";
            return pos.toShortString()+" — "+reason+" ("+block+", "+fluidId+waterLevel+falling+")";
        }
    }

    private record CastFailure(BlockPos pos, String reason) {
        String details(ServerLevel level) {
            var block=level.hasChunkAt(pos)?net.minecraft.core.Registry.BLOCK.getKey(level.getBlockState(pos).getBlock()):null;
            return pos.toShortString()+" — "+reason+(block==null?"":" ("+block+")");
        }
    }

    private record WaterSearch(BlockPos hook, WaterFailure waterFailure, CastFailure castFailure) {}

    private static WaterFailure waterFailure(ServerLevel level,BlockPos surface) {
        // Check downwards from the source sheet. Full falling water below it fills
        // the column, while sideways flow and source-less waterfalls do not.
        for(int depth=0;depth<3;depth++){
            var center=surface.below(depth);
            for(var pos:BlockPos.betweenClosed(center.offset(-2,0,-2),center.offset(2,0,2))){
                var failure=waterCellFailure(level,pos,depth);
                if(failure!=null)return failure;
            }
        }
        return null;
    }

    private static WaterFailure waterCellFailure(ServerLevel level,BlockPos pos,int depth) {
        if(!level.hasChunkAt(pos))return new WaterFailure(pos.immutable(),"chunk indisponível");
        var state=level.getBlockState(pos);
        if(!state.getCollisionShape(level,pos).isEmpty())
            return new WaterFailure(pos.immutable(),"bloco com colisão dentro do volume");
        var fluid=state.getFluidState();
        if(fluid.is(FluidTags.WATER)&&(fluid.isSource()||depth>0&&fluid.getAmount()==8
                &&fluid.hasProperty(FlowingFluid.FALLING)&&fluid.getValue(FlowingFluid.FALLING)))return null;
        return new WaterFailure(pos.immutable(),depth==0?"a superfície precisa conter água-fonte"
                :"a coluna precisa conter água-fonte ou água em queda a partir dela");
    }

    private static boolean samePool(ServerLevel level,BlockPos center,BlockPos hook) {
        // Any extension must connect to the certified square through complete water columns.
        var cell=hook;
        while(Math.abs(cell.getX()-center.getX())>WATER_RADIUS||Math.abs(cell.getZ()-center.getZ())>WATER_RADIUS){
            for(int depth=0;depth<3;depth++)if(waterCellFailure(level,cell.below(depth),depth)!=null)return false;
            int dx=center.getX()-cell.getX(),dz=center.getZ()-cell.getZ();
            cell=Math.abs(dx)>=Math.abs(dz)?cell.offset(Integer.signum(dx),0,0):cell.offset(0,0,Integer.signum(dz));
        }
        return true;
    }

    private static CastFailure castFailure(ServerLevel level,Villager worker,BlockPos hook) {
        if(level.getFluidState(hook.above()).is(FluidTags.WATER))
            return new CastFailure(hook.above(),"superfície coberta por outra camada de água");
        var from=worker.getEyePosition();
        var to=Vec3.atBottomCenterOf(hook).add(0,level.getFluidState(hook).getHeight(level,hook),0);
        for(int x=net.minecraft.util.Mth.floor(Math.min(from.x,to.x))>>4;x<=net.minecraft.util.Mth.floor(Math.max(from.x,to.x))>>4;x++)
            for(int z=net.minecraft.util.Mth.floor(Math.min(from.z,to.z))>>4;z<=net.minecraft.util.Mth.floor(Math.max(from.z,to.z))>>4;z++)
                if(level.getChunkSource().getChunkNow(x,z)==null)
                    return new CastFailure(new BlockPos(x<<4,hook.getY(),z<<4),"chunk indisponível no lançamento");
        var hit=level.clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,worker));
        return hit.getType()==HitResult.Type.MISS?null:new CastFailure(hit.getBlockPos(),"bloco com colisão no trajeto do anzol");
    }

    /** Center of the middle layer in the 5 by 5, three-layer water prism. */
    public static boolean validWater(ServerLevel level,BlockPos center) {
        return waterFailure(level,center.above())==null;
    }

    private static WaterSearch findWater(ServerLevel level,EmploymentData.Station station,Villager worker,
                                        net.minecraft.core.Direction facing) {
        WaterFailure missing=null;
        WaterFailure belowSurface=null;
        CastFailure obstructed=null;
        var current=CASTS.get(worker);
        for(int depth=SURFACE_MIN_DEPTH;depth<=SURFACE_MAX_DEPTH;depth++){
            var surface=station.pos.below(depth);
            var failure=waterFailure(level,surface);
            if(failure!=null){
                if(missing==null)missing=failure;
                if(belowSurface==null&&level.hasChunkAt(surface)&&level.getFluidState(surface).is(FluidTags.WATER))
                    belowSurface=failure;
                continue;
            }
            var side=facing.getClockWise();
            if(current!=null&&current.hook.getY()==surface.getY()&&samePool(level,surface,current.hook)
                    &&castFailure(level,worker,current.hook)==null)return new WaterSearch(current.hook,null,null);
            for(int forward:FORWARD_CELLS){
                for(int lateral:LATERAL_CELLS){
                    var hook=surface.relative(facing,forward).relative(side,lateral);
                    var blocked=castFailure(level,worker,hook);
                    if(blocked==null)return new WaterSearch(hook,null,null);
                    if(obstructed==null)obstructed=blocked;
                }
            }
            // A wide dock can cover the entire preferred side. Try open water around it.
            for(int radius=1;radius<=CAST_RADIUS;radius++)for(int forward=radius;forward>=-radius;forward--){
                for(int lateral:CAST_SIDES){
                    if(Math.max(Math.abs(forward),Math.abs(lateral))!=radius
                            ||forward>=1&&forward<=2&&Math.abs(lateral)<=WATER_RADIUS)continue;
                    var hook=surface.relative(facing,forward).relative(side,lateral);
                    if(samePool(level,surface,hook)&&castFailure(level,worker,hook)==null)
                        return new WaterSearch(hook,null,null);
                }
            }
        }
        return new WaterSearch(null,belowSurface!=null?belowSurface:missing,obstructed);
    }

    private static void alignOnPost(ServerLevel level,Villager worker,BlockPos post,net.minecraft.core.Direction front){
        var center=Vec3.atBottomCenterOf(post.above());
        // Walkable-cell navigation handles the trip. Only correct the final position
        // while the worker is standing on the post itself.
        if(Math.abs(worker.getY()-center.y)>.05)return;
        var target=center.add(front.getStepX()*FRONT_OFFSET,0,front.getStepZ()*FRONT_OFFSET);
        var move=new Vec3(target.x-worker.getX(),0,target.z-worker.getZ());
        if(move.lengthSqr()>1e-4&&level.noCollision(worker,worker.getBoundingBox().move(move)))
            worker.move(MoverType.SELF,move);
    }

    private static int approachDock(ServerLevel level,Villager worker,BlockPos post,Direction facing) {
        var target=post.above();
        if(worker.blockPosition().equals(target)){
            ACCESS.remove(worker);
            return FarmerLogistics.approachWalkableCell(level,worker,target);
        }
        return br.com.kraftcity.commerce.BakerWork.withLongPathSearch(worker,()->{
            var access=ACCESS.get(worker);
            if(access!=null&&access.post.equals(post)
                    &&FarmerLogistics.approachWalkableCell(level,worker,access.landing)==0)return 0;
            ACCESS.remove(worker);
            int direct=FarmerLogistics.approachWalkableCell(level,worker,target);
            if(direct>=0)return direct;

            // Prefer the dry landing at the foot of stairs that ascend toward the post.
            // A route directly across a recessed pool can discard the accessible staircase.
            for(int forward=7;forward>=2;forward--)for(int down=4;down>=0;down--){
                var row=post.relative(facing,forward).below(down);
                for(int lateral:LATERAL_CELLS){
                    var stair=row.relative(facing.getClockWise(),lateral);
                    var landing=stair.relative(facing);
                    if(!level.hasChunkAt(stair)||!level.hasChunkAt(landing))continue;
                    var shape=level.getBlockState(stair);
                    if(!(shape.getBlock() instanceof StairBlock)||shape.getValue(StairBlock.FACING)!=facing.getOpposite()
                            ||!level.getFluidState(landing).isEmpty()
                            ||!Block.canSupportCenter(level,landing.below(),Direction.UP)
                            ||worker.blockPosition().equals(landing))continue;
                    if(FarmerLogistics.approachWalkableCell(level,worker,landing)==0){
                        ACCESS.put(worker,new Access(post.immutable(),landing));
                        return 0;
                    }
                }
            }
            return -1;
        });
    }

    private static boolean obtainRod(ServerLevel level,EmploymentData.Station station,Villager worker) {
        if(WorkshopMaterials.prepareSpare(station))return true;
        var stock=WorkshopMaterials.snapshot(station);
        int thread=WorkshopMaterials.consume(stock,stack->stack.is(Items.STRING),2);
        if(thread<2)return WorkshopMaterials.supply(level,station,worker,stack->stack.is(Items.STRING),2-thread,"fisher_thread");
        if(!WorkshopMaterials.sticks(level,stock,3))return WorkshopMaterials.supplyWood(level,station,worker,"fisher_wood");
        if(!WorkshopMaterials.add(stock,station.getItem(EmploymentData.TOOL))
                ||!IndustrialWork.allowed(level,station,worker,station.pos,null,"fisher_craft_rod"))return false;
        WorkshopMaterials.commit(station,stock);
        station.setItem(EmploymentData.TOOL,new ItemStack(Items.FISHING_ROD));
        return true;
    }

    static boolean tick(ServerLevel level,EmploymentData.Station station,Villager worker) {
        var rod=station.getItem(EmploymentData.TOOL);
        if(!(rod.getItem() instanceof FishingRodItem)){
            pause(worker);
            if(obtainRod(level,station,worker))return true;
            IndustrialWork.alert(level,station,"tool","Falta vara de pesca ou materiais para fabricá-la.");
            return false;
        }
        var facing=level.getBlockState(station.pos).getValue(WorkBlock.FACING);
        int travel=approachDock(level,worker,station.pos,facing);
        if(travel!=1){pause(worker);return true;}
        alignOnPost(level,worker,station.pos,facing);
        var water=findWater(level,station,worker,facing);
        var hook=water.hook();
        if(hook==null){
            pause(worker);
            if(water.castFailure()!=null)IndustrialWork.alert(level,station,"cast",
                    "Água de pesca 5×5×3 reconhecida, mas nenhum lançamento está livre. "+water.castFailure().details(level));
            else IndustrialWork.alert(level,station,"water","Área de pesca 5×5×3 inválida. "+water.waterFailure().details(level));
            return true;
        }
        if(!IndustrialWork.allowed(level,station,worker,hook,null,"fish")){pause(worker);return true;}
        float yaw=(float)Math.toDegrees(Math.atan2(worker.getX()-hook.getX()-.5,hook.getZ()+.5-worker.getZ()));
        worker.setYRot(yaw);
        worker.yBodyRot=yaw;
        worker.setYHeadRot(yaw);
        worker.getLookControl().setLookAt(hook.getX()+.5,worker.getEyeY(),hook.getZ()+.5);
        int previous=net.minecraft.util.Mth.clamp(station.industry.getInt("fish_elapsed"),0,CYCLE_TICKS);
        long now=level.getGameTime();
        var last=CASTS.put(worker,new Cast(hook,now));
        boolean casting=last==null||!last.hook.equals(hook);
        int ticks=casting?0:(int)Math.min(CYCLE_TICKS-previous,Math.max(0,now-last.tick));
        int elapsed=previous+ticks;
        if(elapsed!=previous){
            station.industry.putInt("fish_elapsed",elapsed);
            station.setChanged();
        }
        if(casting){
            worker.swing(InteractionHand.MAIN_HAND);
            level.playSound(null,station.pos,SoundEvents.FISHING_BOBBER_THROW,SoundSource.NEUTRAL,.5F,1F);
        }
        if(previous<CYCLE_TICKS-20&&elapsed>=CYCLE_TICKS-20){
            worker.swing(InteractionHand.MAIN_HAND);
            level.playSound(null,hook,SoundEvents.FISHING_BOBBER_SPLASH,SoundSource.NEUTRAL,.5F,1F);
            level.sendParticles(ParticleTypes.BUBBLE,hook.getX()+.5,hook.getY()+.75,hook.getZ()+.5,8,.15,.25,.15,.04);
            level.sendParticles(ParticleTypes.FISHING,hook.getX()+.5,hook.getY()+1,hook.getZ()+.5,4,.2,.02,.2,.1);
        }
        if(elapsed<CYCLE_TICKS)IndustryNetwork.fishingLine(worker,hook,elapsed>=CYCLE_TICKS-20);
        if(elapsed<CYCLE_TICKS)return true;

        ItemStack catchStack=ItemStack.of(station.industry.getCompound("fish_pending"));
        if(catchStack.isEmpty()){
            var context=new LootContext.Builder(level).withParameter(LootContextParams.ORIGIN,Vec3.atCenterOf(hook))
                    .withParameter(LootContextParams.TOOL,rod).withParameter(LootContextParams.THIS_ENTITY,worker);
            var drops=level.getServer().getLootTables().get(new ResourceLocation("gameplay/fishing/fish"))
                    .getRandomItems(context.create(LootContextParamSets.FISHING));
            if(drops.isEmpty()){
                station.industry.remove("fish_elapsed");
                station.setChanged();
                return true;
            }
            catchStack=drops.get(0).copy();
            catchStack.setCount(1+level.random.nextInt(IndustrialRules.level(level,station)));
            station.industry.put("fish_pending",catchStack.save(new net.minecraft.nbt.CompoundTag()));
            station.setChanged();
        }
        if(!IndustrialWork.insert(station,catchStack,true)){
            pause(worker);
            FarmerLogistics.blockedOutput(station,-1,0,List.of(catchStack));
            return true;
        }
        pause(worker);
        worker.swing(InteractionHand.MAIN_HAND);
        level.playSound(null,station.pos,SoundEvents.FISHING_BOBBER_RETRIEVE,SoundSource.NEUTRAL,.6F,1F);
        IndustrialRules.wear(level,station,rod);
        IndustrialRules.progress(level,station);
        station.industry.remove("fish_pending");
        station.industry.remove("fish_elapsed");
        station.setChanged();
        return true;
    }

    private FishermanWork() {}
}
