package br.com.kraftcity.employment;

import net.neoforged.neoforge.network.PacketDistributor;

import br.com.kraftcity.api.ResidentUnlinkedEvent;
import br.com.kraftcity.api.ResidentIdentityChangedEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

public final class EmploymentEvents {
    @SubscribeEvent
    public void migrateFormerSoldiers(net.neoforged.neoforge.event.server.ServerStartedEvent event) {
        var level = event.getServer().overworld();
        var jobs = EmploymentData.get(level);
        var workforce = br.com.kraftcity.workforce.WorkforceData.get(level);
        var known = new java.util.HashMap<java.util.UUID, br.com.kraftcity.military.MilitaryRole>();
        var ambiguous = new java.util.HashSet<java.util.UUID>();
        for (var post : jobs.stations()) {
            if (post.profession != Profession.SOLDIER || post.military.getBooleanOr("specialty_history", false)) continue;
            var worker = post.military.read("identity", net.minecraft.core.UUIDUtil.CODEC).orElse(null);
            if (worker == null || !workforce.hasLegacyMilitaryHistory(worker)) continue;
            var assigned = jobs.assigned(worker);
            if (assigned != null && assigned.profession == Profession.SOLDIER) continue;
            var role = br.com.kraftcity.military.MilitaryRole.stored(post);
            if (role == null) ambiguous.add(worker);
            else {
                var previous = known.putIfAbsent(worker,role);
                if (previous != null && previous != role) ambiguous.add(worker);
            }
        }
        known.forEach((worker,role) -> {
            if (!ambiguous.contains(worker)) workforce.recoverFormerMilitary(worker,role);
        });
    }

    @SubscribeEvent public void unlinked(ResidentUnlinkedEvent event){var server=ServerLifecycleHooks.getCurrentServer();if(server!=null)Employment.release(server.overworld(),event.resident,"vínculo residencial encerrado");}
    @SubscribeEvent public void identityChanged(ResidentIdentityChangedEvent event){
        var server=ServerLifecycleHooks.getCurrentServer();if(server==null)return;
        Employment.release(server.overworld(),event.previous,"identidade residencial substituída");
        br.com.kraftcity.workforce.WorkforceData.get(server.overworld()).rebindHistory(event.previous,event.current);
    }
    @SubscribeEvent public void removed(EntityLeaveLevelEvent event){
        if(!(event.getLevel() instanceof ServerLevel level)||event.getEntity().getRemovalReason()==null
            ||!event.getEntity().getRemovalReason().shouldDestroy())return;
        if(event.getEntity() instanceof Villager v&&!EmploymentData.get(level).awaitingCure(v.getUUID())
            &&!br.com.kraftcity.military.Military.transferring(v.getUUID()))Employment.release(level,v.getUUID(),"entidade removida: "+v.getRemovalReason());
        if(event.getEntity() instanceof net.minecraft.world.entity.monster.zombie.ZombieVillager zombie)
            WorkerConversion.loseInfectedWorker(level,zombie.getUUID());
    }
    @SubscribeEvent public void onNeoWorkerBreeding(net.neoforged.neoforge.event.entity.living.BabyEntitySpawnEvent event) {
        if (workerBreeding(event)) event.setCanceled(true);
    }

    public boolean workerBreeding(net.neoforged.neoforge.event.entity.living.BabyEntitySpawnEvent event){
        return event.getParentA() instanceof Villager first&&Employment.active(first)
            ||event.getParentB() instanceof Villager second&&Employment.active(second);
    }
    @SubscribeEvent public void died(LivingDeathEvent event){if(event.getEntity() instanceof Villager v&&v.level() instanceof ServerLevel l&&!WorkerConversion.mayInfect(v,event.getSource())&&!br.com.kraftcity.military.Military.isSoldier(v))Employment.release(l,v.getUUID(),"morte do trabalhador");}
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public void onNeoDenyDuplicateInfectedIdentity(EntityJoinLevelEvent event) {
        if (denyDuplicateInfectedIdentity(event)) event.setCanceled(true);
    }

    public boolean denyDuplicateInfectedIdentity(EntityJoinLevelEvent event){
        return event.getLevel() instanceof ServerLevel level&&event.getEntity() instanceof Villager villager
            &&WorkerConversion.blockedIdentity(level,villager);
    }
    @SubscribeEvent public void joined(EntityJoinLevelEvent event){
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (event.getEntity() instanceof Creeper creeper && ResidentThreats.protectedFromCreeper(level, creeper.getTarget())) {
            creeper.setTarget(null);
            if (!creeper.isIgnited()) creeper.setSwellDir(-1);
        } else if (event.getEntity() instanceof Villager villager) {
            var station = EmploymentData.get(level).assigned(villager.getUUID());
            if (station != null && !station.dimension.equals(level.dimension()))
                Employment.release(level, villager.getUUID(), "aldeão entrou em outra dimensão");
            else Employment.valid(level, villager);
        }
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public void onNeoProtectResidentsFromCreepers(LivingChangeTargetEvent event) {
        if (protectResidentsFromCreepers(event)) event.setCanceled(true);
    }

    public boolean protectResidentsFromCreepers(LivingChangeTargetEvent event) {
        return event.getEntity() instanceof net.minecraft.world.entity.Mob creeper
                && br.com.kraftcity.military.MilitaryHostility.creeper(creeper)
                && creeper.level() instanceof ServerLevel level
                && ResidentThreats.protectedFromCreeper(level, event.getNewAboutToBeSetTarget())
                && !br.com.kraftcity.military.CreeperRetaliation.permits(creeper, event.getNewAboutToBeSetTarget());
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public void survival(net.neoforged.neoforge.event.tick.EntityTickEvent.Post event){
        if(event.getEntity() instanceof Villager v&&v.level() instanceof ServerLevel level){
            var station = EmploymentData.get(level).assigned(v.getUUID());
            boolean aquarist = station != null && station.profession == Profession.AQUARIST;
            if (aquarist) {
                Employment.flee(level, v);
                if (br.com.kraftcity.aquarium.AquaristWork.tick(level, station, v)) {
                    ResidentWaterEscape.release(v);
                    WorkerGates.openAlongPath(level, v);
                    return;
                }
            }
            if(ResidentWaterEscape.tick(level,v))return;
            if(br.com.kraftcity.builder.BuilderSafety.evacuating(v)){
                WorkerGates.openAlongPath(level,v);
                return;
            }
            if (!aquarist) Employment.flee(level,v);
            if (Employment.tickEscapeLadder(level,v)) {
                WorkerGates.openAlongPath(level,v);
                return;
            }
            if (br.com.residenciasaldeoes.ResidentialMeals.stepOffPlate(level,v)) return;
            WorkplaceVisits.tick(level,v);
            WorkerGates.openAlongPath(level,v);
        }
    }

    @SubscribeEvent public void tick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event){
        var server=ServerLifecycleHooks.getCurrentServer();if(server==null)return;
        WorkerConversion.finishDeaths(server);
        if(server.getTickCount()%5==0)for(var level:server.getAllLevels())WorkerGates.closeVacant(level);
        if(server.getTickCount()%10==0)for(var s:EmploymentData.get(server.overworld()).stations()){
            if(!s.active||s.worker==null||s.profession==null)continue;
            var level=server.getLevel(s.dimension);
            if(level==null)continue;
            for(var id:s.workers()){
                if(!(level.getEntity(id) instanceof Villager worker))continue;
                boolean soldier=s.sector==Profession.Sector.MILITARY;
                boolean interrupted=worker.isSleeping()||ResidentWaterEscape.active(worker)||Employment.fleeing(worker)
                        ||br.com.residenciasaldeoes.ResidentialMeals.ownsNavigation(worker)
                        ||!soldier&&(worker.getTarget()!=null||worker.isUsingItem());
                boolean working=soldier
                    ?br.com.kraftcity.military.Military.onDuty(level,s) && !br.com.kraftcity.military.Military.recovering(s,worker)
                        ||br.com.kraftcity.military.Military.defendingDuringTravel(worker)
                        ||br.com.kraftcity.military.Military.defendingResidence(worker)
                        ||s.military.read("target", net.minecraft.core.UUIDUtil.CODEC).isPresent()
                    :br.com.kraftcity.industry.IndustrialWork.day(level)&&!level.isThundering()
                        ||br.com.kraftcity.industry.FarmerLogistics.ending(worker);
                ItemStack stowed=worker.isSleeping()||!interrupted&&!working?restingTool(s,worker):ItemStack.EMPTY;
                boolean producing=working&&!interrupted&&(s.profession==Profession.AQUARIST
                    ?br.com.kraftcity.aquarium.AquaristWork.swimming(worker)
                    :s.sector==Profession.Sector.COMMERCIAL&&br.com.kraftcity.commerce.CommercialWork.animatingProduction(level,s,worker));
                boolean floating=working&&!interrupted&&s.profession==Profession.AQUARIST
                        &&br.com.kraftcity.aquarium.AquaristWork.floating(worker);
                PacketDistributor.sendToPlayersTrackingEntity(worker, new WorkNetwork.Activity(worker.getId(),worker.getUUID(),s.profession,working&&!interrupted,producing,floating,stowed,
                        s.profession==Profession.SOLDIER?br.com.kraftcity.military.MilitaryRole.of(s).label:""));
            }
        }
        if(server.getTickCount()%20!=0)return;
        for(var s:EmploymentData.get(server.overworld()).stations()){
            Employment.reconcile(server.overworld(),s);
            // Leave slot positions stable while any viewer can send click packets.
            if(!ProfessionalInventoryOrder.isBeingViewed(server,s))s.organizeStorage();
        }
    }
    private static ItemStack restingTool(EmploymentData.Station station,Villager worker){
        ItemStack stack=switch(station.sector){
            case INDUSTRIAL->station.getItem(EmploymentData.TOOL);
            case MILITARY->station.equipment.getItem(0);
            default->worker.getMainHandItem();
        };
        var item=stack.getItem();
        if(stack.isEmpty()||!(br.com.kraftcity.industry.IndustrialTools.tieredTool(stack)||item instanceof ShearsItem||item instanceof FishingRodItem
            ||item instanceof ProjectileWeaponItem||item instanceof TridentItem))return ItemStack.EMPTY;
        var view=stack.copy();
        view.setCount(1);
        return view;
    }

    @SubscribeEvent(priority=EventPriority.HIGH) public void onNeoInteract(PlayerInteractEvent.EntityInteractSpecific event) {
        if (interact(event)) event.setCanceled(true);
    }

    public boolean interact(PlayerInteractEvent.EntityInteractSpecific event){
        if(!(event.getEntity() instanceof ServerPlayer player)||!(event.getTarget() instanceof Villager v)||event.getHand()!=InteractionHand.MAIN_HAND)return false;
        var data=player.getPersistentData();if(data.getBooleanOr("residenciasaldeoes_register", false)||data.getBooleanOr("residenciasaldeoes_unlink", false))return false;
        if(Employment.valid(player.level(),v.getUUID())){
            var s=EmploymentData.get(player.level()).assigned(v.getUUID());
            WorkBlock.open(player,s,v.getUUID());event.setCancellationResult(InteractionResult.SUCCESS);
            return true;
        }
        return false;
    }
}
