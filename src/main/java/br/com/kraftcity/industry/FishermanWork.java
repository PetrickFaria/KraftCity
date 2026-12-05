package br.com.kraftcity.industry;

import br.com.kraftcity.employment.EmploymentConfig;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.WorkBlock;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

public final class FishermanWork {
    public static final int CYCLE_TICKS=3000;
    private record Cast(BlockPos hook,long tick) {}
    private static final java.util.Map<Villager,Cast> CASTS=new java.util.WeakHashMap<>();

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

    /** Center of the middle layer in the 5 by 5, three-layer water prism. */
    public static boolean validWater(ServerLevel level,BlockPos center) {
        for(var pos:BlockPos.betweenClosed(center.offset(-2,-1,-2),center.offset(2,1,2))){
            if(!level.hasChunkAt(pos)||!level.getFluidState(pos).is(FluidTags.WATER)
                    ||!level.getBlockState(pos).getCollisionShape(level,pos).isEmpty())return false;
        }
        return true;
    }

    private static BlockPos hook(ServerLevel level,EmploymentData.Station station,Villager worker) {
        var facing=level.getBlockState(station.pos).getValue(WorkBlock.FACING);
        for(int depth=2;depth<=6;depth++){
            var center=station.pos.below(depth);
            if(!validWater(level,center))continue;
            var hook=center.above().relative(facing,2);
            if(FarmerLogistics.visible(level,worker,Vec3.atCenterOf(hook),hook))return hook;
        }
        return null;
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
        int travel=FarmerLogistics.approachWalkableCell(level,worker,station.pos.above());
        if(travel!=1){pause(worker);return travel==0;}
        var hook=hook(level,station,worker);
        if(hook==null){
            pause(worker);
            IndustrialWork.alert(level,station,"water","É necessária uma área de água de pelo menos 5×5×3 abaixo do posto.");
            return true;
        }
        if(!IndustrialWork.allowed(level,station,worker,hook,null,"fish")){pause(worker);return true;}
        var facing=level.getBlockState(station.pos).getValue(WorkBlock.FACING);
        worker.setYRot(facing.toYRot());
        worker.yBodyRot=facing.toYRot();
        worker.setYHeadRot(facing.toYRot());
        worker.getLookControl().setLookAt(worker.getX()+facing.getStepX()*3,worker.getEyeY(),worker.getZ()+facing.getStepZ()*3);
        int previous=station.industry.getInt("fish_elapsed");
        long now=level.getGameTime();
        var last=CASTS.put(worker,new Cast(hook,now));
        boolean casting=last==null||!last.hook.equals(hook);
        int ticks=casting?0:(int)Math.min(EmploymentConfig.ACTION_TICKS.get(),Math.max(0,now-last.tick));
        int elapsed=Math.min(CYCLE_TICKS,previous+ticks);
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
