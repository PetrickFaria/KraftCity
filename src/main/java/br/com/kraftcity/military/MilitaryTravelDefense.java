package br.com.kraftcity.military;

import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.ResidentThreats;
import br.com.kraftcity.employment.ResidentialLadderRoute;
import br.com.residenciasaldeoes.ResidentialMeals;
import br.com.residenciasaldeoes.VillagerResidenceEvents;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class MilitaryTravelDefense {
    private static final int DIRECT_RANGE_SQUARED = 9 * 9;
    private static final String SHOT_TARGET = "KraftCityTravelDefenseTarget";
    private static final Map<Villager, Incident> INCIDENTS = new WeakHashMap<>();
    private static final Map<Villager, Rejected> REJECTED = new WeakHashMap<>();

    private record Rejected(Mob attacker, long until) {}

    private static final class Incident {
        final Mob attacker;
        final MilitaryArea localArea;
        final boolean skeletonRetreat;
        final boolean direct;
        long lastHit;
        long lastSeen;
        long lastProgress;
        double nearestDistance;
        boolean started;
        long nextRoute;

        Incident(Villager soldier, Mob attacker, long now, boolean skeletonRetreat, boolean direct) {
            this.attacker = attacker;
            this.skeletonRetreat=skeletonRetreat;
            this.direct=direct;
            localArea = new MilitaryArea(new AABB(soldier.position(), soldier.position()).inflate(22, 10, 22));
            lastHit = lastSeen = lastProgress = now;
            nearestDistance = soldier.distanceToSqr(attacker);
        }
    }

    private MilitaryTravelDefense() {}

    static void attacked(ServerLevel level, EmploymentData.Station station, Villager soldier, Mob attacker) {
        attacked(level,station,soldier,attacker,false);
    }

    static void attacked(ServerLevel level, EmploymentData.Station station, Villager soldier, Mob attacker,
                         boolean skeletonShot) {
        if (!Military.military(station) || soldier.isNoAi() || soldier.isSleeping() || soldier.isPassenger()
                || ResidentialDefense.active(soldier)) return;
        boolean eligible = Military.defenseAttacker(level, station, soldier, attacker);
        boolean direct = eligible && directThreat(soldier, attacker) && betweenHomeAndPost(level, station, soldier);
        if (!skeletonShot && !eligible) return;
        if (direct) skeletonShot = false;
        var incident = INCIDENTS.get(soldier);
        long now = level.getGameTime();
        if (!skeletonShot&&rejects(soldier,attacker)) return;
        if (incident != null && incident.attacker == attacker && (!skeletonShot||incident.skeletonRetreat)) {
            incident.lastHit = now;
            return;
        }
        if (incident != null && valid(level, station, soldier, incident) && (!skeletonShot||incident.skeletonRetreat)) return;
        if (Military.atStationaryGuard(station, soldier) || !travelling(level, station, soldier)) return;
        if(skeletonShot&&station.military.read("target", net.minecraft.core.UUIDUtil.CODEC).isPresent()&&Military.onDuty(level,station)
                &&Military.insideArea(station,soldier.position())&&!station.military.getBooleanOr("guard_order", false)
                &&!ResidentialLadderRoute.active(soldier)&&!ResidentialMeals.ownsNavigation(soldier))return;
        INCIDENTS.put(soldier, new Incident(soldier, attacker, now, skeletonShot, direct));
    }

    private static boolean travelling(ServerLevel level, EmploymentData.Station station, Villager soldier) {
        return !soldier.getNavigation().isDone() || ResidentialLadderRoute.active(soldier)
                || ResidentialMeals.ownsNavigation(soldier) || !Military.onDuty(level, station)
                || !Military.insideArea(station, soldier.position()) || station.military.getBooleanOr("guard_order", false);
    }

    private static boolean betweenHomeAndPost(ServerLevel level, EmploymentData.Station station, Villager soldier) {
        var home = ResidenceData.get(level).owner(soldier.getUUID());
        if (home == null || !home.dimension.equals(level.dimension()) || soldier.isSleeping()
                || ResidentialMeals.ownsNavigation(soldier) || VillagerResidenceEvents.deliveringFragments(soldier)
                || station.military.getBooleanOr("wooden_weapon_trip", false) || Military.atStationaryGuard(station, soldier)) return false;
        if (VillagerResidenceEvents.returningFromWork(soldier) && !home.contains(soldier.blockPosition())) return true;
        if (ResidentialLadderRoute.marchingToDuty(soldier)) return true;
        var navigation = soldier.getNavigation();
        var destination = navigation.getTargetPos();
        if (navigation.isDone() || destination == null) return false;
        if (!Military.onDuty(level, station) || Military.recovering(station, soldier))
            return home.contains(destination) && !home.contains(soldier.blockPosition());
        return !station.military.read("target", net.minecraft.core.UUIDUtil.CODEC).isPresent()
            && (destination.distManhattan(station.pos.above()) <= 2
                || station.military.getBooleanOr("guard_order", false));
    }

    private static boolean directThreat(Villager soldier, Mob candidate) {
        return candidate.getTarget() == soldier && soldier.distanceToSqr(candidate) <= DIRECT_RANGE_SQUARED;
    }

    private static Incident nearby(ServerLevel level, EmploymentData.Station station, Villager soldier) {
        if (soldier.tickCount % 5 != 0 || !betweenHomeAndPost(level, station, soldier)) return null;
        Mob nearest = null;
        double distance = Double.POSITIVE_INFINITY;
        for (var mob : level.getEntitiesOfClass(Mob.class, soldier.getBoundingBox().inflate(9),
                candidate -> directThreat(soldier, candidate) && Military.defenseAttacker(level, station, soldier, candidate)
                    && !rejects(soldier, candidate))) {
            double next = soldier.distanceToSqr(mob);
            if (next < distance) {
                distance = next;
                nearest = mob;
            }
        }
        return nearest == null ? null : new Incident(soldier, nearest, level.getGameTime(), false, true);
    }

    private static boolean valid(ServerLevel level, EmploymentData.Station station, Villager soldier, Incident incident) {
        long now = level.getGameTime();
        if(incident.skeletonRetreat)return soldier.isAlive()&&!soldier.isSleeping()&&!soldier.isPassenger()
                &&incident.attacker.level()==level&&incident.attacker.isAlive()&&now-incident.lastHit<=240;
        return soldier.isAlive() && !soldier.isSleeping() && !soldier.isPassenger()
                && Military.defenseAttacker(level, station, soldier, incident.attacker)
                && incident.localArea.contains(soldier.position()) && incident.localArea.contains(incident.attacker.position())
                && (incident.direct ? directThreat(soldier, incident.attacker)
                    : soldier.distanceToSqr(incident.attacker) <= 19 * 19 && now - incident.lastHit <= 200)
                && now - incident.lastSeen <= 55;
    }

    static boolean tick(ServerLevel level, EmploymentData.Station station, Villager soldier) {
        var incident = INCIDENTS.get(soldier);
        if (incident == null) {
            incident = nearby(level, station, soldier);
            if (incident == null) return false;
            INCIDENTS.put(soldier, incident);
        }
        long now = level.getGameTime();
        var distance = soldier.distanceToSqr(incident.attacker);
        if (distance + 1 < incident.nearestDistance) {
            incident.nearestDistance = distance;
            incident.lastProgress = now;
        }
        boolean stalled = !incident.skeletonRetreat&&(now - incident.lastProgress > 160 || now - incident.lastSeen > 55);
        if (stalled || !valid(level, station, soldier, incident)) {
            if (incident.started && !incident.attacker.isAlive())
                MilitaryCombatContinuation.defeated(level,soldier,incident.attacker);
            INCIDENTS.remove(soldier);
            // A mob above a ledge can keep landing hits while a sword has no way to
            // reach it. Give the original journey time to move past that position.
            if (stalled && incident.attacker.isAlive())
                REJECTED.put(soldier, new Rejected(incident.attacker, now + 120));
            if (incident.started) Military.finishTravelDefense(level, station, soldier);
            return false;
        }
        if (!incident.started) {
            ResidentialMeals.pause(soldier);
            br.com.residenciasaldeoes.VillagerResidenceEvents.interruptFragmentDelivery(level, soldier);
            Military.clearTask(soldier, station);
            soldier.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
            soldier.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.PATH);
            // Interrupted residential deliveries can restore the hand they saved at the start.
            Military.bind(station,soldier);
            incident.started = true;
        }
        if(incident.skeletonRetreat){
            if(retreatHome(level,station,soldier,incident))return true;
            INCIDENTS.remove(soldier);
            Military.finishTravelDefense(level,station,soldier);
            return false;
        }
        if (soldier.hasLineOfSight(incident.attacker)) incident.lastSeen = level.getGameTime();
        Military.combat(level, station, soldier, incident.attacker, incident.localArea, true);
        return true;
    }

    private static boolean retreatHome(ServerLevel level,EmploymentData.Station station,Villager soldier,Incident incident){
        var threat=incident.attacker;
        var home=ResidenceData.get(level).owner(soldier.getUUID());
        boolean visible=soldier.hasLineOfSight(threat);
        if(home!=null&&home.dimension.equals(level.dimension())&&home.contains(soldier.blockPosition())
                &&(!visible&&!home.contains(threat.blockPosition())&&!level.canSeeSky(soldier.blockPosition().above())
                    ||soldier.distanceToSqr(threat)>24*24))return false;
        boolean shield=soldier.getOffhandItem().has(net.minecraft.core.component.DataComponents.BLOCKS_ATTACKS);
        var navigation=soldier.getNavigation();
        double speed=shield?MilitaryArea.WALK:Employment.PANIC_SPEED;
        navigation.setSpeedModifier(speed);
        if(shield&&visible&&!soldier.onClimbable()&&soldier.distanceToSqr(threat)<=24*24){
            MilitaryCombatMovement.aim(soldier,threat);
            MilitaryCombatMovement.preserveFacing(soldier,false,soldier.getYRot());
            if(soldier.isUsingItem()&&soldier.getUsedItemHand()!=net.minecraft.world.InteractionHand.OFF_HAND)
                soldier.stopUsingItem();
            Military.shield(soldier,true);
        }else{
            MilitaryCombatMovement.clear(soldier);
            if(soldier.isUsingItem())soldier.stopUsingItem();
        }
        if(home!=null)ResidentialLadderRoute.handOffToHome(soldier,home);
        if(ResidentialLadderRoute.tick(level,soldier,speed))return true;
        long now=level.getGameTime();
        if(!navigation.isDone()||now<incident.nextRoute)return true;
        incident.nextRoute=now+30;
        if(VillagerResidenceEvents.routeToSoldierShelter(level,soldier,threat,home,speed))return true;
        br.com.kraftcity.industry.IndustrialWork.alert(level,station,"skeleton_shelter",
                "A rota até a residência está bloqueada. O Soldado procura cobertura próxima.");
        var escape=DefaultRandomPos.getPosAway(soldier,8,2,threat.position());
        if(escape!=null){
            var path=navigation.createPath(net.minecraft.core.BlockPos.containing(escape),0);
            if(ResidentThreats.safePath(soldier,threat,path)&&VillagerResidenceEvents.safeShelterPath(level,soldier,path))
                navigation.moveTo(path,speed);
        }
        return true;
    }

    static boolean active(Villager soldier) {
        return INCIDENTS.containsKey(soldier);
    }

    static boolean rejects(Villager soldier,LivingEntity attacker) {
        var rejected = REJECTED.get(soldier);
        return rejected != null && rejected.attacker == attacker && soldier.level().getGameTime() < rejected.until;
    }

    static Vec3 limit(Villager soldier, Vec3 movement) {
        var incident = INCIDENTS.get(soldier);
        return incident == null || incident.skeletonRetreat ? movement : incident.localArea.limit(soldier, movement);
    }

    static boolean authorizes(ServerLevel level, EmploymentData.Station station, Villager soldier, LivingEntity target) {
        var incident = INCIDENTS.get(soldier);
        return incident != null && !incident.skeletonRetreat && incident.started
                && incident.attacker == target && valid(level, station, soldier, incident);
    }

    static void markShot(Villager soldier, Projectile projectile) {
        LivingEntity target = ResidentialDefense.target(soldier);
        var incident = INCIDENTS.get(soldier);
        if (target == null && incident != null && incident.started) target = incident.attacker;
        if (target != null) projectile.getPersistentData().store(SHOT_TARGET, net.minecraft.core.UUIDUtil.CODEC, target.getUUID());
    }

    static boolean isDefensiveShot(Projectile projectile) {
        return projectile.getPersistentData().read(SHOT_TARGET, net.minecraft.core.UUIDUtil.CODEC).isPresent();
    }

    static boolean shotAllows(Projectile projectile, LivingEntity target) {
        return isDefensiveShot(projectile) && projectile.getPersistentData().read(SHOT_TARGET, net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(target.getUUID());
    }

    static void hit(ServerLevel level,Villager soldier,LivingEntity target) {
        var incident = INCIDENTS.get(soldier);
        if (incident != null && incident.started && incident.attacker == target)
            incident.lastHit = incident.lastProgress = level.getGameTime();
    }

    static void remove(Villager soldier) {
        INCIDENTS.remove(soldier);
        REJECTED.remove(soldier);
    }
}
