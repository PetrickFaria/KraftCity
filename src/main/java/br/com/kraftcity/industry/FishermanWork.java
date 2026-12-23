package br.com.kraftcity.industry;

import net.minecraft.core.registries.BuiltInRegistries;

import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.ResidentialLadderRoute;
import br.com.kraftcity.employment.WorkBlock;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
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
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

public final class FishermanWork {
    private static final int SURFACE_MIN_DEPTH=1, SURFACE_MAX_DEPTH=5;
    private static final int TICKS_PER_MINUTE=1200;
    private static final int BITE_TICKS=200;
    private static final int FISH_PER_LEVEL=25;
    private static final String ELAPSED="fish_elapsed";
    private static final String DURATION="fish_duration";
    private static final String PENDING="fish_pending";
    private static final String OWNER="fish_worker";
    private static final String DISCARD_COUNT="fish_since_discard";
    private static final int DISCARD_INTERVAL=5;
    public static final float STEADY_ARM_PITCH=-.30F;
    private static final int WATER_RADIUS=2;
    private static final int[] LATERAL_CELLS={0,-1,1,-2,2};
    private record Target(BlockPos water,Vec3 bobber,Direction direction) {}
    private record Cast(Target target,long tick) {}
    private static final java.util.Map<Villager,Cast> CASTS=new java.util.WeakHashMap<>();
    private record Access(BlockPos post,BlockPos landing) {}
    private static final java.util.Map<Villager,Access> ACCESS=new java.util.WeakHashMap<>();

    static void pause(Villager worker) {
        var old=CASTS.remove(worker);
        if(old!=null)IndustryNetwork.clearFishingLine(worker,old.target.water);
    }

    static boolean casting(Villager worker) {
        return CASTS.containsKey(worker);
    }

    static boolean discardDue(EmploymentData.Station station){
        return station.industry.getIntOr(DISCARD_COUNT, 0)>=DISCARD_INTERVAL;
    }

    static void discarded(EmploymentData.Station station,int[] remaining){
        if(station.profession==br.com.kraftcity.employment.Profession.FISHERMAN
                &&station.industry.contains(DISCARD_COUNT)
                &&!br.com.kraftcity.logistics.DiscardChests.hasOffers(remaining)){
            station.industry.remove(DISCARD_COUNT);
            station.setChanged();
        }
    }

    public static net.minecraft.world.phys.AABB bounds(BlockPos post) {
        return new net.minecraft.world.phys.AABB(net.minecraft.world.phys.Vec3.atLowerCornerOf(post.offset(-2,-7,-2)),net.minecraft.world.phys.Vec3.atLowerCornerOf(post.offset(3,4,3)));
    }

    private record WaterFailure(BlockPos pos, String reason) {
        String details(ServerLevel level) {
            if (!level.hasChunkAt(pos)) return pos.toShortString() + " — " + reason;
            var state=level.getBlockState(pos);
            var fluid=state.getFluidState();
            var block=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock());
            var fluidId=net.minecraft.core.registries.BuiltInRegistries.FLUID.getKey(fluid.getType());
            String waterLevel=state.hasProperty(LiquidBlock.LEVEL)?" nível "+state.getValue(LiquidBlock.LEVEL):"";
            String falling=fluid.hasProperty(net.minecraft.world.level.material.FlowingFluid.FALLING) && fluid.getValue(net.minecraft.world.level.material.FlowingFluid.FALLING)?", em queda":"";
            return pos.toShortString()+" — "+reason+" ("+block+", "+fluidId+waterLevel+falling+")";
        }
    }

    private record CastFailure(BlockPos pos, String reason) {
        String details(ServerLevel level) {
            var block=level.hasChunkAt(pos)?net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()):null;
            return pos.toShortString()+" — "+reason+(block==null?"":" ("+block+")");
        }
    }

    private record WaterSearch(Target target, WaterFailure waterFailure, CastFailure castFailure) {}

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
                &&fluid.hasProperty(net.minecraft.world.level.material.FlowingFluid.FALLING) && fluid.getValue(net.minecraft.world.level.material.FlowingFluid.FALLING)))return null;
        return new WaterFailure(pos.immutable(),depth==0?"a superfície precisa conter água-fonte"
                :"a coluna precisa conter água-fonte ou água em queda a partir dela");
    }

    private static CastFailure castFailure(ServerLevel level,Villager worker,Vec3 from,BlockPos water,Vec3 to) {
        if(level.getFluidState(water.above()).is(FluidTags.WATER))
            return new CastFailure(water.above(),"superfície coberta por outra camada de água");
        for(int x=net.minecraft.util.Mth.floor(Math.min(from.x,to.x))>>4;x<=net.minecraft.util.Mth.floor(Math.max(from.x,to.x))>>4;x++)
            for(int z=net.minecraft.util.Mth.floor(Math.min(from.z,to.z))>>4;z<=net.minecraft.util.Mth.floor(Math.max(from.z,to.z))>>4;z++)
                if(level.getChunkSource().getChunkNow(x,z)==null)
                    return new CastFailure(new BlockPos(x<<4,water.getY(),z<<4),"chunk indisponível no lançamento");
        var hit=level.clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,worker));
        return hit.getType()==HitResult.Type.MISS?null:new CastFailure(hit.getBlockPos(),"bloco com colisão no trajeto do anzol");
    }

    /** Center of the middle layer in the 5 by 5, three-layer water prism. */
    public static boolean validWater(ServerLevel level,BlockPos center) {
        return waterFailure(level,center.above())==null;
    }

    public static int duration(int level) {
        return (IndustrialRules.MAX_LEVEL+1-Math.clamp(level,1,IndustrialRules.MAX_LEVEL))*TICKS_PER_MINUTE;
    }

    public static int biteStart(int duration) {
        return duration-BITE_TICKS;
    }

    public static boolean biting(int elapsed,int duration) {
        return elapsed>=biteStart(duration)&&elapsed<duration;
    }

    public static int captureGoal(int level) {
        return Math.min(IndustrialRules.MAX_LEVEL,Math.max(1,level))*FISH_PER_LEVEL;
    }

    public static int displayedElapsed(EmploymentData.Station station,int duration) {
        if(station.industry.contains(PENDING))return duration;
        if(station.industry.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).isPresent()&&!station.industry.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(station.worker))return 0;
        int elapsed=Math.max(0,station.industry.getIntOr(ELAPSED, 0));
        int savedDuration=station.industry.getIntOr(DURATION, 0);
        if(savedDuration==duration)return Math.min(elapsed,duration);
        if(savedDuration>0)elapsed=(int)((long)Math.min(elapsed,savedDuration)*duration/savedDuration);
        return Math.min(elapsed,duration-1);
    }

    public static Vec3 workingFeet(BlockPos post,Direction direction,float width) {
        // Keep the collision center inside the post with part of the feet still supported.
        double edge=Math.min(.40,.50-width*.17);
        return Vec3.atBottomCenterOf(post.above()).relative(direction,edge);
    }

    private static Vec3 rodTip(Vec3 feet,Direction direction) {
        // Standing adult arm, hand transform and the vanilla handheld_rod display pose.
        // The client also captures the rendered tip for both resident models.
        return feet.relative(direction,.74).relative(direction.getClockWise(),.35).add(0,1.20,0);
    }

    private static Target candidate(ServerLevel level,BlockPos water,double x,double z,Direction direction) {
        double height=level.getFluidState(water).getHeight(level,water);
        return new Target(water,new Vec3(x,water.getY()+height,z),direction);
    }

    private static WaterSearch findWater(ServerLevel level,EmploymentData.Station station,Villager worker,Direction front) {
        WaterFailure missing=null;
        WaterFailure belowSurface=null;
        CastFailure obstructed=null;
        var directions=List.of(front,front.getClockWise(),front.getCounterClockWise(),front.getOpposite());
        Target nearest=null;
        double distance=Double.MAX_VALUE;
        for(int depth=SURFACE_MIN_DEPTH;depth<=SURFACE_MAX_DEPTH;depth++){
            var surface=station.pos.below(depth);
            var failure=waterFailure(level,surface);
            if(failure!=null){
                if(missing==null)missing=failure;
                if(belowSurface==null&&level.hasChunkAt(surface)&&level.getFluidState(surface).is(FluidTags.WATER))
                    belowSurface=failure;
                continue;
            }
            var active=CASTS.get(worker);
            if(active!=null&&active.target.water.getY()==surface.getY()){
                var target=active.target;
                var feet=workingFeet(station.pos,target.direction,worker.getBbWidth());
                if(clearFeet(level,worker,feet)&&castFailure(level,worker,rodTip(feet,target.direction),target.water,target.bobber)==null)
                    return new WaterSearch(target,null,null);
            }
            for(var direction:directions){
                var feet=workingFeet(station.pos,direction,worker.getBbWidth());
                if(!clearFeet(level,worker,feet))continue;
                var tip=rodTip(feet,direction);
                var water=BlockPos.containing(tip.x,surface.getY(),tip.z);
                var target=candidate(level,water,tip.x,tip.z,direction);
                var blocked=castFailure(level,worker,tip,water,target.bobber);
                if(blocked==null)return new WaterSearch(target,null,null);
                if(obstructed==null)obstructed=blocked;
                // Keep a usable cast on covered docks where even the edge has no vertical opening.
                // Prefer the shortest horizontal displacement and stay inside the certified square.
                for(var cell:BlockPos.betweenClosed(surface.offset(-WATER_RADIUS,0,-WATER_RADIUS),
                        surface.offset(WATER_RADIUS,0,WATER_RADIUS))){
                    double x=Math.clamp(tip.x,cell.getX()+.12,cell.getX()+.88);
                    double z=Math.clamp(tip.z,cell.getZ()+.12,cell.getZ()+.88);
                    double dx=x-tip.x,dz=z-tip.z;
                    double offset=dx*dx+dz*dz;
                    if(offset>=distance)continue;
                    var alternate=candidate(level,cell.immutable(),x,z,direction);
                    if(castFailure(level,worker,tip,cell,alternate.bobber)==null){
                        distance=offset;
                        nearest=alternate;
                    }
                }
            }
        }
        return new WaterSearch(nearest,belowSurface!=null?belowSurface:missing,obstructed);
    }

    private static boolean clearFeet(ServerLevel level,Villager worker,Vec3 feet){
        return !level.getBlockCollisions(worker,worker.getBoundingBox().move(feet.subtract(worker.position()))).iterator().hasNext();
    }

    private static boolean alignOnPost(ServerLevel level,Villager worker,BlockPos post,Direction direction){
        var target=workingFeet(post,direction,worker.getBbWidth());
        if(Math.abs(worker.getY()-target.y)>.05)return false;
        var move=new Vec3(target.x-worker.getX(),0,target.z-worker.getZ());
        if(move.lengthSqr()>1e-4){
            if(level.getBlockCollisions(worker,worker.getBoundingBox().expandTowards(move)).iterator().hasNext())return false;
            worker.move(MoverType.SELF,move);
            if(worker.position().distanceToSqr(target)>.003)return false;
        }
        worker.setDeltaMovement(0,worker.getDeltaMovement().y,0);
        float yaw=direction.toYRot();
        worker.setYRot(yaw);
        worker.setYBodyRot(yaw);
        worker.setYHeadRot(yaw);
        worker.getLookControl().setLookAt(worker.getX()+direction.getStepX()*4,worker.getEyeY(),worker.getZ()+direction.getStepZ()*4);
        return true;
    }

    private static int approachDock(ServerLevel level,Villager worker,BlockPos post,Direction facing) {
        var target=post.above();
        if(worker.blockPosition().equals(target)){
            ACCESS.remove(worker);
            return FarmerLogistics.approachDockCell(level,worker,target);
        }
        return br.com.kraftcity.commerce.BakerWork.withLongPathSearch(worker,()->{
            var access=ACCESS.get(worker);
            if(access!=null&&access.post.equals(post)
                    &&FarmerLogistics.approachDockCell(level,worker,access.landing)==0)return 0;
            ACCESS.remove(worker);
            int direct=FarmerLogistics.approachDockCell(level,worker,target);
            if(direct>=0)return direct;

            // A landing at dock height can still be isolated from the dock by a drop.
            if(ResidentialLadderRoute.descendToWork(level,worker,target,Employment.WALK_SPEED))return 0;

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
                    if(FarmerLogistics.approachDockCell(level,worker,landing)==0){
                        ACCESS.put(worker,new Access(post.immutable(),landing));
                        return 0;
                    }
                }
            }
            return -1;
        });
    }

    static boolean returnToDock(ServerLevel level,EmploymentData.Station station,Villager worker) {
        var facing=level.getBlockState(station.pos).getValue(WorkBlock.FACING);
        if(approachDock(level,worker,station.pos,facing)==1)return true;
        pause(worker);
        return false;
    }

    private static boolean obtainRod(ServerLevel level,EmploymentData.Station station,Villager worker) {
        if(WorkshopMaterials.prepareSpare(station))return true;
        return WorkerTools.obtain(level, station, worker, WorkerTools.Tool.ROD,
                stack -> stack.getItem() instanceof FishingRodItem, "fisher_craft_rod") != WorkerTools.Result.UNAVAILABLE;
    }

    static boolean tick(ServerLevel level,EmploymentData.Station station,Villager worker) {
        var rod=station.getItem(EmploymentData.TOOL);
        if(!(rod.getItem() instanceof FishingRodItem)||!WorkerTools.usable(rod)){
            pause(worker);
            if(obtainRod(level,station,worker))return true;
            IndustrialWork.alert(level,station,"tool","Falta vara de pesca ou materiais para fabricá-la.");
            return false;
        }
        var facing=level.getBlockState(station.pos).getValue(WorkBlock.FACING);
        int travel=approachDock(level,worker,station.pos,facing);
        if(travel!=1){pause(worker);return true;}
        var water=findWater(level,station,worker,facing);
        var target=water.target();
        if(target==null){
            pause(worker);
            if(water.castFailure()!=null)IndustrialWork.alert(level,station,"cast",
                    "Água de pesca 5×5×3 reconhecida, mas nenhum lançamento está livre. "+water.castFailure().details(level));
            else if(water.waterFailure()!=null)IndustrialWork.alert(level,station,"water",
                    "Área de pesca 5×5×3 inválida. "+water.waterFailure().details(level));
            else IndustrialWork.alert(level,station,"cast","A borda do posto precisa de espaço livre para o Pescador.");
            return true;
        }
        var hook=target.water;
        if(!alignOnPost(level,worker,station.pos,target.direction)
                ||!IndustrialWork.allowed(level,station,worker,hook,null,"fish")){pause(worker);return true;}
        int duration=duration(IndustrialRules.level(level,station));
        int previous=displayedElapsed(station,duration);
        boolean ownerChanged=!station.industry.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).isPresent()||!worker.getUUID().equals(station.industry.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        if(!station.industry.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).isPresent()||ownerChanged&&!station.industry.contains(PENDING))
            station.industry.store(OWNER, net.minecraft.core.UUIDUtil.CODEC,worker.getUUID());
        long now=level.getGameTime();
        var last=CASTS.put(worker,new Cast(target,now));
        boolean casting=last==null||!last.target.equals(target);
        boolean durationChanged=station.industry.getIntOr(DURATION, 0)!=duration;
        int ticks=casting||durationChanged||ownerChanged?0:(int)Math.min(duration-previous,Math.max(0,now-last.tick));
        int elapsed=previous+ticks;
        if(durationChanged||ownerChanged||elapsed!=previous){
            station.industry.putInt(ELAPSED,elapsed);
            station.industry.putInt(DURATION,duration);
            station.setChanged();
        }
        if(casting){
            worker.swing(InteractionHand.MAIN_HAND);
            level.playSound(null,station.pos,SoundEvents.FISHING_BOBBER_THROW,SoundSource.NEUTRAL,.5F,1F);
        }
        boolean biting=biting(elapsed,duration);
        if(biting&&(casting||durationChanged||previous/20!=elapsed/20)){
            var bobber=target.bobber;
            if(previous<biteStart(duration))level.playSound(null,hook,SoundEvents.FISHING_BOBBER_SPLASH,SoundSource.NEUTRAL,.5F,1F);
            level.sendParticles(ParticleTypes.BUBBLE,bobber.x,bobber.y-.09,bobber.z,6,.12,.12,.12,.025);
            level.sendParticles(ParticleTypes.FISHING,bobber.x,bobber.y+.03,bobber.z,3,.14,.02,.14,.07);
        }
        if(elapsed<duration){
            IndustryNetwork.fishingLine(worker,hook,target.bobber,biting);
            return true;
        }

        ItemStack catchStack=br.com.kraftcity.persistence.ItemStackNbt.read(station.industry.getCompoundOrEmpty(PENDING));
        if(catchStack.isEmpty()){
            var context=new net.minecraft.world.level.storage.loot.LootParams.Builder(level).withParameter(LootContextParams.ORIGIN,Vec3.atCenterOf(hook))
                    .withParameter(LootContextParams.TOOL,new ItemStack(Items.FISHING_ROD)).withParameter(LootContextParams.THIS_ENTITY,worker);
            var drops=level.getServer().reloadableRegistries().getLootTable(net.minecraft.world.level.storage.loot.BuiltInLootTables.FISHING_FISH)
                    .getRandomItems(context.create(LootContextParamSets.FISHING));
            if(drops.isEmpty()){
                station.industry.remove(ELAPSED);
                station.setChanged();
                return true;
            }
            catchStack=drops.get(0).copy();
        }
        if(catchStack.getCount()!=1||!station.industry.contains(PENDING)){
            catchStack.setCount(1);
            station.industry.put(PENDING,br.com.kraftcity.persistence.ItemStackNbt.write(catchStack));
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
        var catcher=station.industry.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).isPresent()?station.industry.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).orElseThrow():worker.getUUID();
        if(catcher.equals(worker.getUUID()))IndustrialRules.wear(level,station,rod);
        var workforce=br.com.kraftcity.workforce.WorkforceData.get(level);
        workforce.awardExperience(catcher,Profession.FISHERMAN,1);
        station.industry.putInt(DISCARD_COUNT,Math.min(DISCARD_INTERVAL,
                Math.max(0,station.industry.getIntOr(DISCARD_COUNT, 0))+1));
        station.industry.remove(PENDING);
        station.industry.remove(ELAPSED);
        station.industry.remove(OWNER);
        station.setChanged();
        return true;
    }

    private FishermanWork() {}
}
