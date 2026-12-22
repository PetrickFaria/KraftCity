package br.com.kraftcity.military;

import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.ResidentialLadderRoute;
import br.com.residenciasaldeoes.ResidentialMeals;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class MilitaryTravelDefense {
    private static final String SHOT_TARGET = "KraftCityTravelDefenseTarget";
    private static final Map<Villager, Incident> INCIDENTS = new WeakHashMap<>();
    private static final Map<Villager, Rejected> REJECTED = new WeakHashMap<>();

    private record Rejected(Mob attacker, long until) {}

    private static final class Incident {
        final Mob attacker;
        final MilitaryArea localArea;
        long lastHit;
        long lastSeen;
        long lastProgress;
        double nearestDistance;
        boolean started;

        Incident(Villager soldier, Mob attacker, long now) {
            this.attacker = attacker;
            localArea = new MilitaryArea(new AABB(soldier.position(), soldier.position()).inflate(22, 10, 22));
            lastHit = lastSeen = lastProgress = now;
            nearestDistance = soldier.distanceToSqr(attacker);
        }
    }

    private MilitaryTravelDefense() {}

    static void attacked(ServerLevel level, EmploymentData.Station station, Villager soldier, Mob attacker) {
        if (!Military.military(station) || soldier.isNoAi() || soldier.isSleeping() || soldier.isPassenger()
                || !Military.defenseAttacker(level, station, soldier, attacker)) return;
        var incident = INCIDENTS.get(soldier);
        long now = level.getGameTime();
        if (rejects(soldier,attacker)) return;
        if (incident != null && incident.attacker == attacker) {
            incident.lastHit = now;
            return;
        }
        if (incident != null && valid(level, station, soldier, incident)) return;
        if (Military.atStationaryGuard(station, soldier) || !travelling(level, station, soldier)) return;
        INCIDENTS.put(soldier, new Incident(soldier, attacker, now));
    }

    private static boolean travelling(ServerLevel level, EmploymentData.Station station, Villager soldier) {
        return !soldier.getNavigation().isDone() || ResidentialLadderRoute.active(soldier)
                || ResidentialMeals.ownsNavigation(soldier) || !Military.onDuty(level, station)
                || !Military.insideArea(station, soldier.position()) || station.military.getBoolean("guard_order");
    }

    private static boolean valid(ServerLevel level, EmploymentData.Station station, Villager soldier, Incident incident) {
        long now = level.getGameTime();
        return soldier.isAlive() && !soldier.isSleeping() && !soldier.isPassenger()
                && Military.defenseAttacker(level, station, soldier, incident.attacker)
                && incident.localArea.contains(soldier.position()) && incident.localArea.contains(incident.attacker.position())
                && soldier.distanceToSqr(incident.attacker) <= 19 * 19
                && now - incident.lastHit <= 200 && now - incident.lastSeen <= 55;
    }

    static boolean tick(ServerLevel level, EmploymentData.Station station, Villager soldier) {
        var incident = INCIDENTS.get(soldier);
        if (incident == null) return false;
        long now = level.getGameTime();
        var distance = soldier.distanceToSqr(incident.attacker);
        if (distance + 1 < incident.nearestDistance) {
            incident.nearestDistance = distance;
            incident.lastProgress = now;
        }
        boolean stalled = now - incident.lastProgress > 160 || now - incident.lastSeen > 55;
        if (stalled || !valid(level, station, soldier, incident)) {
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
            incident.started = true;
        }
        if (soldier.hasLineOfSight(incident.attacker)) incident.lastSeen = level.getGameTime();
        Military.combat(level, station, soldier, incident.attacker, incident.localArea, true);
        return true;
    }

    static boolean active(Villager soldier) {
        return INCIDENTS.containsKey(soldier);
    }

    static boolean rejects(Villager soldier,LivingEntity attacker) {
        var rejected = REJECTED.get(soldier);
        return rejected != null && rejected.attacker == attacker && soldier.level.getGameTime() < rejected.until;
    }

    static Vec3 limit(Villager soldier, Vec3 movement) {
        var incident = INCIDENTS.get(soldier);
        return incident == null ? movement : incident.localArea.limit(soldier, movement);
    }

    static boolean authorizes(ServerLevel level, EmploymentData.Station station, Villager soldier, LivingEntity target) {
        var incident = INCIDENTS.get(soldier);
        return incident != null && incident.started && incident.attacker == target && valid(level, station, soldier, incident);
    }

    static void markShot(Villager soldier, Projectile projectile) {
        var incident = INCIDENTS.get(soldier);
        if (incident != null && incident.started) projectile.getPersistentData().putUUID(SHOT_TARGET, incident.attacker.getUUID());
    }

    static boolean isDefensiveShot(Projectile projectile) {
        return projectile.getPersistentData().hasUUID(SHOT_TARGET);
    }

    static boolean shotAllows(Projectile projectile, LivingEntity target) {
        return isDefensiveShot(projectile) && projectile.getPersistentData().getUUID(SHOT_TARGET).equals(target.getUUID());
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
