package br.com.kraftcity.industry;

import br.com.kraftcity.employment.*;
import java.util.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.animal.*;
import net.minecraft.world.entity.npc.Villager;
import net.minecraftforge.event.*;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.server.ServerLifecycleHooks;

public final class IndustrialEvents {
    private final Map<UUID,Long> next=new HashMap<>();private int cursor;
    @SubscribeEvent public void tick(TickEvent.ServerTickEvent e){
        var server=ServerLifecycleHooks.getCurrentServer();if(e.phase!=TickEvent.Phase.END||server==null)return;
        for(var level:server.getAllLevels())LumberjackPlantings.settleGrowth(level);
        var industrial=EmploymentData.get(server.overworld()).stations().stream().filter(IndustrialWork::industrial).toList();
        for(var station:industrial)if(station.profession==Profession.LUMBERJACK){
            var level=server.getLevel(station.dimension);
            if(level!=null)IndustrialWork.tick(level,station);
        }
        var stations=industrial.stream().filter(s->s.profession!=Profession.LUMBERJACK).toList();
        long now=server.getTickCount();
        for(int i=0;i<Math.min(4,stations.size());i++){
            var s=stations.get(Math.floorMod(cursor++,stations.size()));var l=server.getLevel(s.dimension);
            if(l!=null&&now>=next.getOrDefault(s.id,0L)){
                int interval=EmploymentConfig.ACTION_TICKS.get();
                if(s.profession==Profession.MINER)interval=Math.min(interval,10);
                next.put(s.id,now+interval);
                if(HerdQuotas.applies(s.profession)&&l.getEntity(s.worker) instanceof Villager worker)
                    ButcherFence.restoreEvictionLeases(l,s,worker);
                IndustrialWork.tick(l,s);
            }
        }
        if(now%20==0)for(ServerPlayer p:server.getPlayerList().getPlayers())IndustryNetwork.sendBounds(p);
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public void placed(net.minecraftforge.event.level.BlockEvent.EntityPlaceEvent event){
        LumberjackTrees.placed(event);
        if(event.getLevel() instanceof ServerLevel level
            &&event.getEntity() instanceof ServerPlayer&&!(event.getEntity() instanceof net.minecraftforge.common.util.FakePlayer)
            &&!event.isCanceled()){
            LumberjackPlantings.placed(level,event.getPos(),event.getPlacedBlock());
            ButcherFence.forgetPlacement(level,event.getPos());
        }
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public void broke(net.minecraftforge.event.level.BlockEvent.BreakEvent event){
        if(event.getLevel() instanceof ServerLevel level
            &&!(event.getPlayer() instanceof net.minecraftforge.common.util.FakePlayer)&&!event.isCanceled())
            {
                LumberjackPlantings.playerBroke(level,event.getPos());
                ButcherFence.forgetPlacement(level,event.getPos());
            }
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public void fenceExplosion(net.minecraftforge.event.level.ExplosionEvent.Detonate event){
        if(event.getLevel() instanceof ServerLevel level)
            for(var pos:event.getAffectedBlocks()){
                var state=level.getBlockState(pos);
                if(state.is(net.minecraft.tags.BlockTags.FENCES)
                    ||state.getBlock() instanceof net.minecraft.world.level.block.FenceGateBlock)
                    ButcherFence.forgetPlacement(level,pos);
            }
    }
    @SubscribeEvent public void trample(net.minecraftforge.event.level.BlockEvent.FarmlandTrampleEvent e){
        if(e.getEntity() instanceof Villager v&&v.level instanceof ServerLevel l){
            var station=EmploymentData.get(l).assigned(v.getUUID());
            if(station!=null&&!FarmerLogistics.allowsTrample(v,e.getPos())){
                e.setCanceled(true);
                com.mojang.logging.LogUtils.getLogger().debug("Blocked workplace trampling by {} at {}",v.getUUID(),e.getPos());
            }
        }
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public void butcherBirth(net.minecraftforge.event.entity.living.BabyEntitySpawnEvent event){
        ButcherWork.birth(event);
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public void endIdleWalk(LivingEvent.LivingTickEvent event){
        if(event.getEntity() instanceof Villager worker&&worker.level instanceof ServerLevel)
            IndustrialIdle.enforceDeadline(worker);
        if(event.getEntity() instanceof Animal animal&&animal.level instanceof ServerLevel level){
            ButcherWork.observeMovement(level,animal);
            ButcherWork.markManaged(level,animal);
            WolfTrainerWork.endFlight(animal,false);
        }
    }

    @SubscribeEvent public void wolf(LivingEvent.LivingTickEvent e){
        if(e.getEntity() instanceof Wolf wolf&&wolf.level instanceof ServerLevel level )
            WolfTrainerWork.tick(level,wolf);
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public void protectManagedLivestock(net.minecraftforge.event.entity.living.LivingAttackEvent event){
        if(event.getEntity() instanceof Animal animal&&animal.level instanceof ServerLevel level
                &&event.getSource().getEntity() instanceof Wolf wolf&&WolfTrainerWork.managed(level,wolf)
                &&ButcherWork.protectedAnimal(level,animal)){
            event.setCanceled(true);
            if(wolf.getTarget()==animal){
                wolf.setTarget(null);
                wolf.getNavigation().stop();
            }
        }
    }

    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public void wolfDefense(net.minecraftforge.event.entity.living.LivingDamageEvent event){
        if(event.getAmount()>0&&event.getEntity().level instanceof ServerLevel level
                &&event.getSource().getEntity() instanceof net.minecraft.world.entity.LivingEntity attacker)
            WolfTrainerWork.defend(level,event.getEntity(),attacker);
    }

    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public void joined(net.minecraftforge.event.entity.EntityJoinLevelEvent e){
        if(e.getEntity() instanceof Animal animal&&e.getLevel() instanceof ServerLevel level){
            if(animal instanceof Wolf wolf)WolfTrainerWork.restoreTaming(wolf);
            ButcherWork.joined(level,animal);
        }
        if(e.getEntity() instanceof Villager v&&e.getLevel() instanceof ServerLevel l&&!Employment.active(v))IndustrialWork.restoreHand(v);
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public void butcherDrops(net.minecraftforge.event.entity.living.LivingDropsEvent event){
        if(event.getEntity() instanceof Animal animal && animal.level instanceof ServerLevel level
            && event.getSource().getEntity() instanceof Villager worker
            && worker.getUUID().equals(animal.getPersistentData().hasUUID("KCHerdWorker")
                ? animal.getPersistentData().getUUID("KCHerdWorker") : null)) {
            var drops = event.getDrops();
            drops.forEach(drop -> ButcherWork.markDrop(level, animal, drop));
            var data = animal.getPersistentData();
            if (!data.getBoolean(ButcherWork.GOLD_SLAUGHTER)) return;
            data.remove(ButcherWork.GOLD_SLAUGHTER);
            var goods = drops.stream().filter(drop -> drop.getPersistentData().hasUUID(FarmerLogistics.HARVEST_STATION)
                && ProfessionalLoot.matches(Profession.BUTCHER, drop.getItem())).toList();
            if (goods.isEmpty() || !ProfessionalToolOutput.rollGoldBonus(level.random)) return;
            for (var original : goods) {
                var extra = new net.minecraft.world.entity.item.ItemEntity(level, original.getX(), original.getY(),
                    original.getZ(), original.getItem().copy());
                extra.setDeltaMovement(original.getDeltaMovement());
                extra.setDefaultPickUpDelay();
                ButcherWork.markDrop(level, animal, extra);
                drops.add(extra);
            }
        }
    }

    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.HIGH)
    public void died(net.minecraftforge.event.entity.living.LivingDeathEvent e){
        if(e.getEntity() instanceof Villager v&&v.level instanceof ServerLevel)LumberjackWork.pause(v);
    }
    @SubscribeEvent public void left(net.minecraftforge.event.entity.EntityLeaveLevelEvent e){
        if(e.getEntity() instanceof Animal animal&&e.getLevel() instanceof ServerLevel level){
            ButcherWork.removed(level,animal);
            WolfTrainerWork.endFlight(animal,true);
        }
        if(e.getEntity() instanceof Villager v&&e.getLevel() instanceof ServerLevel)LumberjackWork.unloaded(v);
    }
    @SubscribeEvent public void stopped(net.minecraftforge.event.server.ServerStoppedEvent e){next.clear();cursor=0;}
}
