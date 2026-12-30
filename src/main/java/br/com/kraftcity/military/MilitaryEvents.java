package br.com.kraftcity.military;

import br.com.kraftcity.employment.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.neoforge.event.entity.living.*;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

public final class MilitaryEvents {
    @SubscribeEvent public void joined(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent e){
        if(!(e.getLevel() instanceof ServerLevel l))return;
        if(e.getEntity() instanceof net.minecraft.world.entity.animal.equine.Horse horse) MilitaryMount.joined(l,horse);
        if(e.getEntity() instanceof net.minecraft.world.entity.projectile.Projectile shot
            &&shot.getOwner() instanceof Villager soldier&&Military.isSoldier(soldier)){
            shot.getPersistentData().store("KCSoldierShot", net.minecraft.core.UUIDUtil.CODEC,soldier.getUUID());
            if(!e.loadedFromDisk())MilitaryTravelDefense.markShot(soldier,shot);
        }
        if(e.getEntity() instanceof Villager v){var job=Military.station(v);if(Military.military(job))Military.bind(job,v);else if(v.getPersistentData().getBooleanOr("KCSoldier", false)){for(var slot:Military.GEAR)v.setItemSlot(slot,net.minecraft.world.item.ItemStack.EMPTY);v.getPersistentData().remove("KCSoldier");Military.residentHealth(l,v);}return;}if(!(e.getEntity() instanceof SoldierZombie z))return;var s=Military.station(z);
        if(s!=null&&(!s.dimension.equals(l.dimension())||!s.active))Employment.release(l,z.getUUID());
        if(s!=null&&s.active&&z.getUUID().equals(s.worker)&&s.dimension.equals(l.dimension())){Military.stats(l,z);Military.bind(s,z);}else for(var slot:Military.GEAR)z.setItemSlot(slot,net.minecraft.world.item.ItemStack.EMPTY);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public void onNeoBowProjectile(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent event) {
        if (bowProjectile(event)) event.setCanceled(true);
    }

    public boolean bowProjectile(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent event){
        if(!event.loadedFromDisk()&&event.getLevel() instanceof ServerLevel level
            &&event.getEntity() instanceof net.minecraft.world.entity.projectile.arrow.AbstractArrow arrow
            &&arrow.getOwner() instanceof Villager soldier&&Military.isSoldier(soldier)){
            if(!MilitaryBow.admit(level,soldier,arrow))return true;
            if(arrow.getWeaponItem()!=null&&arrow.getWeaponItem().getItem() instanceof net.minecraft.world.item.CrossbowItem)arrow.getPersistentData().putLong("KraftCityCrossbowTick",level.getGameTime());
        }
        return false;
    }

    @SubscribeEvent public void removed(net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent e){
        if(!(e.getLevel() instanceof ServerLevel l))return;
        if(e.getEntity() instanceof Villager soldier){
            MilitaryLoot.finish(soldier);
            MilitaryAmmo.cancel(soldier);
            MilitaryCombatContinuation.clear(soldier);
            MilitaryCombatMovement.clear(soldier);
            MilitaryMelee.clear(soldier);
            MilitaryTravelDefense.remove(soldier);
            ResidentialDefense.remove(soldier);
            return;
        }
        if(!(e.getEntity() instanceof SoldierZombie z)||z.getRemovalReason()==null||!z.getRemovalReason().shouldDestroy())return;
        var s=Military.station(z);
        if(s==null){
            var data=EmploymentData.get(l);
            if(!data.detachedSoldier(z.getUUID()).isEmpty()){
                data.forgetDetachedSoldier(z.getUUID());
                br.com.residenciasaldeoes.data.ResidenceData.get(l).unlink(l,z.getUUID());
            }
            return;
        }
        if(!s.military.getBooleanOr("zombie", false))return;
        Employment.release(l,z.getUUID());s.military.remove("zombie");s.military.remove("villager");s.setChanged();br.com.residenciasaldeoes.data.ResidenceData.get(l).unlink(l,z.getUUID());
    }
    @SubscribeEvent public void unload(net.neoforged.neoforge.event.level.LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) ResidentialDefense.unload(level);
    }

    @SubscribeEvent public void tick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post e){
        var server=ServerLifecycleHooks.getCurrentServer();if(server==null)return;
        for(var s:EmploymentData.get(server.overworld()).stations())if(s.active&&s.worker!=null&&Military.military(s)){
            var l=server.getLevel(s.dimension);if(l==null)continue;
            if(l.getEntity(s.worker) instanceof Villager v){if(!v.isNoAi())Military.tick(l,s,v);else Military.bind(s,v);}
            else if(l.getEntity(s.worker) instanceof SoldierZombie z){Military.bind(s,z);Military.stats(l,z);s.setChanged();}
        }
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST) public void onNeoDying(LivingDeathEvent e) {
        if (dying(e)) e.setCanceled(true);
    }

    public boolean dying(LivingDeathEvent e){
        if(!(e.getEntity().level() instanceof ServerLevel l))return false;
        if(e.getEntity() instanceof Villager v&&Military.isSoldier(v)&&!MilitaryMount.knight(Military.station(v))
                &&e.getSource().getEntity() instanceof Zombie){
            if(Military.zombify(l,v)!=null)return true;
        }
        return false;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public void died(LivingDeathEvent e){
        if(!(e.getEntity().level() instanceof ServerLevel l))return;
        if (e.getEntity() instanceof net.minecraft.world.entity.animal.equine.Horse horse && MilitaryMount.bound(horse)) {
            MilitaryMount.died(l, horse);
            return;
        }
        if(Military.isSoldier(e.getEntity()))Military.death(l,e.getEntity());
        Military.award(l,e.getEntity(),e.getSource().getEntity()!=null?e.getSource().getEntity():e.getEntity().getKillCredit());
    }
    @SubscribeEvent public void tossed(net.neoforged.neoforge.event.entity.item.ItemTossEvent event){
        MilitaryDropOrigin.playerToss(event.getEntity());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public void drops(LivingDropsEvent event){
        MilitaryDropOrigin.record(event);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public void onNeoDamage(LivingDamageEvent.Pre e) {
        if (damage(e)) e.setNewDamage(0);
    }

    public boolean damage(LivingDamageEvent.Pre e){
        if(e.getNewDamage()<=0||!(e.getEntity().level() instanceof ServerLevel l))return false;var source=e.getSource().getEntity();
        if(e.getEntity() instanceof Villager soldier&&source instanceof Mob attacker)
            MilitaryTravelDefense.attacked(l,Military.station(soldier),soldier,attacker);
        if(source instanceof Villager v&&Military.isSoldier(v)){
            var s=Military.station(v);
            boolean defence=e.getSource().getDirectEntity() instanceof net.minecraft.world.entity.projectile.Projectile shot
                    &&MilitaryTravelDefense.shotAllows(shot,e.getEntity())&&Military.defenseAttacker(l,s,v,e.getEntity());
            if(!defence&&!Military.authorized(l,s,v,e.getEntity())){return true;}
            MilitaryTravelDefense.hit(l,v,e.getEntity());
            Military.contribute(l,e.getEntity(),v.getUUID());
        }
        if(source instanceof SoldierZombie z&&Military.isSoldier(z)){var gear=Military.station(z);var sword=gear.equipment.getItem(0);if(sword.is(net.minecraft.tags.ItemTags.SWORDS))sword.hurtAndBreak(1,z, EquipmentSlot.MAINHAND);gear.setChanged();}
        if(source instanceof Player p)for(var s:EmploymentData.get(l).stations())if(s.active&&Military.military(s)&&s.worker!=null&&s.military.read("player", net.minecraft.core.UUIDUtil.CODEC).isPresent()&&p.getUUID().equals(s.military.read("player", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())){s.military.store("orderedTarget", net.minecraft.core.UUIDUtil.CODEC,e.getEntity().getUUID());s.military.putLong("orderAt",l.getGameTime());var orders=s.military.getCompoundOrEmpty("orders");for(String key:java.util.Set.copyOf(orders.keySet()))if(l.getGameTime()-orders.getLongOr(key, 0L)>MilitaryModule.CONTRIBUTION_TICKS.get())orders.remove(key);orders.putLong(e.getEntity().getUUID().toString(),l.getGameTime());s.military.put("orders",orders);s.setChanged();}
        return false;
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public void linkedMountDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity().level() instanceof ServerLevel level
                && MilitaryMount.incoming(level,event.getEntity(),event.getSource(),event.getAmount()))
            event.setCanceled(true);
    }

    @SubscribeEvent
    public void riderDamageApplied(net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post event) {
        CreeperRetaliation.damaged(event);
        if (!(event.getEntity() instanceof Villager rider) || !(rider.level() instanceof ServerLevel)
                || !rider.isAlive()) return;
        var horse = MilitaryMount.ridden(rider);
        if (horse!=null) MilitaryMount.synchronize(horse,rider);
    }

    @SubscribeEvent
    public void linkedMountHeal(LivingHealEvent event) {
        if (event.getEntity() instanceof net.minecraft.world.entity.animal.equine.Horse horse
                && horse.level() instanceof ServerLevel level && MilitaryMount.heal(level,horse,event.getAmount()))
            event.setCanceled(true);
    }

    @SubscribeEvent
    public void mountedInteraction(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof net.minecraft.world.entity.animal.equine.Horse horse)
                || !MilitaryMount.bound(horse)) return;
        event.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
        event.setCanceled(true);
        if (event.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND
                || !(event.getEntity() instanceof ServerPlayer player)) return;
        var station = MilitaryMount.station(player.level(),horse);
        if (station != null && Employment.validWorkerMenu(player,station,horse.getUUID(),Employment.epoch(station)))
            WorkBlock.open(player,station,horse.getUUID());
    }

    @SubscribeEvent
    public void maintainUnattendedMount(net.neoforged.neoforge.event.tick.EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof net.minecraft.world.entity.animal.equine.Horse horse)
                || horse.isVehicle() || horse.tickCount%5!=0 || !(horse.level() instanceof ServerLevel level)) return;
        var station=MilitaryMount.station(level,horse);
        if (station!=null) MilitaryMount.holdParked(level,station,horse);
    }

    @SubscribeEvent
    public void protectParkedMount(LivingChangeTargetEvent event) {
        if (!(event.getNewAboutToBeSetTarget() instanceof net.minecraft.world.entity.animal.equine.Horse horse)
                || !MilitaryMount.bound(horse) || !(horse.level() instanceof ServerLevel level)
                || !(event.getEntity() instanceof Mob attacker)
                || !(MilitaryHostility.automaticallyHostile(attacker) || MilitaryHostility.creeper(attacker))) return;
        if (MilitaryMount.station(level,horse) != null)
            event.setNewAboutToBeSetTarget(MilitaryMount.redirectParkedTarget(level,attacker,horse));
    }

    @SubscribeEvent(priority=EventPriority.LOWEST) public void onNeoSkeletonShot(LivingIncomingDamageEvent event) {
        if (skeletonShot(event)) event.setCanceled(true);
    }

    public boolean skeletonShot(LivingIncomingDamageEvent event){
        if(event.getEntity() instanceof Villager soldier&&soldier.level() instanceof ServerLevel level
                &&event.getSource().getEntity() instanceof net.minecraft.world.entity.monster.skeleton.AbstractSkeleton skeleton
                &&event.getSource().getDirectEntity() instanceof net.minecraft.world.entity.projectile.arrow.AbstractArrow)
            MilitaryTravelDefense.attacked(level,Military.station(soldier),soldier,skeleton,true);
        return false;
    }
    @SubscribeEvent public void projectile(ProjectileImpactEvent event){
        var projectile=event.getProjectile();
        boolean tracked=projectile.getPersistentData().read("KCSoldierShot", net.minecraft.core.UUIDUtil.CODEC).isPresent();
        if(!(projectile.level() instanceof ServerLevel level))return;
        var owner=projectile.getOwner();
        if(!tracked&&!(owner instanceof Villager candidate&&Military.isSoldier(candidate)))return;
        if(!(owner instanceof Villager soldier)||!Military.isSoldier(soldier)||!permitsImpact(level,soldier,projectile,event)){
            projectile.discard();
            event.setCanceled(true);
        }
    }

    private static boolean permitsImpact(ServerLevel level,Villager soldier,net.minecraft.world.entity.projectile.Projectile shot,
                                         ProjectileImpactEvent event){
        var station=Military.station(soldier);
        if(MilitaryTravelDefense.isDefensiveShot(shot)){
            return !(event.getRayTraceResult() instanceof EntityHitResult hit)
                ||hit.getEntity() instanceof LivingEntity target&&MilitaryTravelDefense.shotAllows(shot,target)
                    &&Military.defenseAttacker(level,station,soldier,target);
        }
        return Military.insideArea(station,event.getRayTraceResult().getLocation())
            &&(!(event.getRayTraceResult() instanceof EntityHitResult hit)||!(hit.getEntity() instanceof LivingEntity target)
                ||Military.authorized(level,station,soldier,target));
    }
}
