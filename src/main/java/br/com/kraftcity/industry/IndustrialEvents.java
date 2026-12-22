package br.com.kraftcity.industry;

import br.com.kraftcity.employment.*;
import java.util.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.animal.*;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraftforge.event.*;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;
import net.minecraftforge.server.ServerLifecycleHooks;

public final class IndustrialEvents {
    private final Map<UUID,Long> next=new HashMap<>();private int cursor;
    @SubscribeEvent public void tick(TickEvent.ServerTickEvent.Post e){
        var server=ServerLifecycleHooks.getCurrentServer();if(server==null)return;
        for(var level:server.getAllLevels())LumberjackPlantings.settleGrowth(level);
        long now=server.getTickCount();
        var industrial=EmploymentData.get(server.overworld()).stations().stream().filter(IndustrialWork::industrial).toList();
        var stations=new ArrayList<EmploymentData.Station>();
        for(var station:industrial){
            if (station.profession == Profession.AQUARIST) continue;
            if(station.profession==Profession.LUMBERJACK){
                var level=server.getLevel(station.dimension);
                if(level!=null)IndustrialWork.tick(level,station);
            }else if(station.profession==Profession.FISHERMAN||station.profession==Profession.MINER){
                // Clock-driven fishing and mining keep their configured cadence when other workshops are busy.
                tickWhenDue(server,station,now);
            }else stations.add(station);
        }
        for(int i=0;i<Math.min(4,stations.size());i++)
            tickWhenDue(server,stations.get(Math.floorMod(cursor++,stations.size())),now);
        if(now%20==0)for(ServerPlayer p:server.getPlayerList().getPlayers())IndustryNetwork.sendBounds(p);
    }

    private void tickWhenDue(MinecraftServer server,EmploymentData.Station station,long now){
        if(now<next.getOrDefault(station.id,0L))return;
        var level=server.getLevel(station.dimension);
        if(level==null)return;
        int interval=EmploymentConfig.ACTION_TICKS.get();
        if(station.profession==Profession.MINER)interval=Math.min(interval,10);
        if(station.profession==Profession.FISHERMAN)interval=Math.min(interval,20);
        boolean clearingGate=HerdQuotas.applies(station.profession)&&level.getEntity(station.worker) instanceof Villager worker
            &&ButcherFence.restoreEvictionLeases(level,station,worker);
        if(!clearingGate)IndustrialWork.tick(level,station);
        if(station.profession==Profession.MINER&&level.getEntity(station.worker) instanceof Villager miner){
            MinerWork.finishTick(level,miner);
            if(MinerWork.cutting(miner))interval=1;
            else if(MinerWork.nearingFace(miner))interval=Math.min(interval,2);
        }
        if(station.profession==Profession.FISHERMAN&&level.getEntity(station.worker) instanceof Villager fisher
                &&FishermanWork.casting(fisher)){
            int elapsed=station.industry.getIntOr("fish_elapsed", 0);
            int duration=FishermanWork.duration(IndustrialRules.level(level,station));
            int biteStart=FishermanWork.biteStart(duration);
            int boundary=elapsed<biteStart?biteStart:duration;
            interval=Math.max(1,Math.min(interval,boundary-elapsed));
        }
        next.put(station.id,now+interval);
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.listener.Priority.LOWEST)
    public void placed(net.minecraftforge.event.level.BlockEvent.EntityPlaceEvent event){
        LumberjackTrees.placed(event);
        if(event.getLevel() instanceof ServerLevel level
            &&event.getEntity() instanceof ServerPlayer&&!(event.getEntity() instanceof br.com.kraftcity.compat.WorkerActor)
            &&!event.isCanceled()){
            LumberjackPlantings.placed(level,event.getPos(),event.getPlacedBlock());
            ButcherFence.forgetPlacement(level,event.getPos());
        }
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.listener.Priority.LOWEST)
    public void broke(net.minecraftforge.event.level.BlockEvent.BreakEvent event){
        if(event.getLevel() instanceof ServerLevel level
            &&!(event.getPlayer() instanceof br.com.kraftcity.compat.WorkerActor)&&!event.isCanceled())
            {
                LumberjackPlantings.playerBroke(level,event.getPos());
                ButcherFence.forgetPlacement(level,event.getPos());
            }
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.listener.Priority.LOWEST)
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
        if(e.getEntity() instanceof Villager v&&v.level() instanceof ServerLevel l){
            var station=EmploymentData.get(l).assigned(v.getUUID());
            if(station!=null&&!FarmerLogistics.allowsTrample(v,e.getPos())){
                e.setCanceled(true);
                com.mojang.logging.LogUtils.getLogger().debug("Blocked workplace trampling by {} at {}",v.getUUID(),e.getPos());
            }
        }
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.listener.Priority.LOWEST)
    public void butcherBirth(net.minecraftforge.event.entity.living.BabyEntitySpawnEvent event){
        ButcherWork.birth(event);
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.listener.Priority.LOWEST)
    public void endIdleWalk(LivingEvent.LivingTickEvent event){
        if(event.getEntity() instanceof Villager worker&&worker.level() instanceof ServerLevel)
            IndustrialIdle.enforceDeadline(worker);
        if(event.getEntity() instanceof Animal animal&&animal.level() instanceof ServerLevel level)
            ButcherWork.observeMovement(level,animal);
        if(event.getEntity() instanceof net.minecraft.world.entity.Mob mob&&mob.level() instanceof ServerLevel level){
            WolfTrainerWork.endFlight(mob,false);
            WolfTerritory.tick(level,mob);
        }
    }

    @SubscribeEvent public void wolf(LivingEvent.LivingTickEvent e){
        if(e.getEntity() instanceof Wolf wolf&&wolf.level() instanceof ServerLevel level )
            WolfTrainerWork.tick(level,wolf);
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.listener.Priority.LOWEST)
    public void protectManagedLivestock(net.minecraftforge.event.entity.living.LivingAttackEvent event){
        if(event.getEntity() instanceof net.minecraft.world.entity.Mob animal&&animal.level() instanceof ServerLevel level
                &&event.getSource().getEntity() instanceof Wolf wolf&&WolfTrainerWork.managed(level,wolf)
                &&WolfTrainerWork.protectedTarget(level,animal)){
            event.setCanceled(true);
            if(wolf.getTarget()==animal){
                wolf.setTarget(null);
                wolf.getNavigation().stop();
            }
        }
    }

    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.listener.Priority.LOWEST)
    public void wolfDefense(net.minecraftforge.event.entity.living.LivingDamageEvent event){
        if(event.getAmount()>0&&event.getEntity().level() instanceof ServerLevel level
                &&event.getSource().getEntity() instanceof net.minecraft.world.entity.LivingEntity attacker)
            WolfTrainerWork.defend(level,event.getEntity(),attacker);
    }

    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.listener.Priority.LOWEST)
    public void joined(net.minecraftforge.event.entity.EntityJoinLevelEvent e){
        if(e.getEntity() instanceof net.minecraft.world.entity.Mob mob&&e.getLevel() instanceof ServerLevel)
            WolfTerritory.joined(mob);
        if(e.getEntity() instanceof Animal animal&&e.getLevel() instanceof ServerLevel level){
            if(animal instanceof Wolf wolf)WolfTrainerWork.restoreTaming(wolf);
            ButcherWork.joined(level,animal);
        }
        if(e.getEntity() instanceof Villager v&&e.getLevel() instanceof ServerLevel l&&!Employment.active(v))IndustrialWork.restoreHand(v);
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.listener.Priority.LOWEST)
    public void butcherDrops(net.minecraftforge.event.entity.living.LivingDropsEvent event){
        if(event.getEntity() instanceof Animal animal && animal.level() instanceof ServerLevel level
            && event.getSource().getEntity() instanceof Villager worker) {
            var station=ButcherWork.slaughterStation(level,animal,worker);
            if(station==null)return;
            var drops = event.getDrops();
            drops.forEach(drop -> drop.getPersistentData().store(FarmerLogistics.HARVEST_STATION, net.minecraft.core.UUIDUtil.CODEC,station.id));
            var data = animal.getPersistentData();
            if (!data.getBooleanOr(ButcherWork.GOLD_SLAUGHTER, false)) return;
            data.remove(ButcherWork.GOLD_SLAUGHTER);
            var goods = drops.stream().filter(drop -> drop.getPersistentData().read(FarmerLogistics.HARVEST_STATION, net.minecraft.core.UUIDUtil.CODEC).isPresent()
                && ProfessionalLoot.matches(Profession.BUTCHER, drop.getItem())).toList();
            if (goods.isEmpty() || !ProfessionalToolOutput.rollGoldBonus(level.random)) return;
            for (var original : goods) {
                var extra = new net.minecraft.world.entity.item.ItemEntity(level, original.getX(), original.getY(),
                    original.getZ(), original.getItem().copy());
                extra.setDeltaMovement(original.getDeltaMovement());
                extra.setDefaultPickUpDelay();
                extra.getPersistentData().store(FarmerLogistics.HARVEST_STATION, net.minecraft.core.UUIDUtil.CODEC,station.id);
                drops.add(extra);
            }
        }
    }

    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.listener.Priority.HIGH)
    public void died(net.minecraftforge.event.entity.living.LivingDeathEvent e){
        if(e.getEntity() instanceof Villager v&&v.level() instanceof ServerLevel)LumberjackWork.pause(v);
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.listener.Priority.LOWEST)
    public void livestockDied(net.minecraftforge.event.entity.living.LivingDeathEvent event){
        if(event.getEntity() instanceof Animal animal && animal.level() instanceof ServerLevel level)
            ButcherWork.removeAnimal(level,animal);
    }
    @SubscribeEvent public void left(net.minecraftforge.event.entity.EntityLeaveLevelEvent e){
        if(e.getEntity() instanceof Animal animal&&e.getLevel() instanceof ServerLevel level
                &&animal.getRemovalReason()!=null&&animal.getRemovalReason().shouldDestroy()){
            ButcherWork.removeAnimal(level,animal);
        }
        if(e.getEntity() instanceof net.minecraft.world.entity.Mob mob&&e.getLevel() instanceof ServerLevel){
            WolfTrainerWork.endFlight(mob,true);
            WolfTerritory.removed(mob);
        }
        if(e.getEntity() instanceof Villager v&&e.getLevel() instanceof ServerLevel){
            LumberjackWork.unloaded(v);
            MinerWork.pause(v);
        }
    }
    @SubscribeEvent public void starting(net.minecraftforge.event.server.ServerAboutToStartEvent event) {
        br.com.residenciasaldeoes.data.SkinDirectory.prepare();
    }

    @SubscribeEvent public void stopped(net.minecraftforge.event.server.ServerStoppedEvent e){next.clear();cursor=0;}
}
