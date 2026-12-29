package br.com.kraftcity.employment;

import br.com.residenciasaldeoes.data.ResidenceData;
import java.util.Comparator;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import java.util.List;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.phys.AABB;
import br.com.kraftcity.military.MilitaryHostility;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/** Nearby pursuit and blast danger shared by residential shelter and emergency movement. */
public final class ResidentThreats {
    private static final int NOTICE_RANGE = 12;

    private ResidentThreats() {}

    static boolean protectedFromCreeper(ServerLevel level, LivingEntity target) {
        return target instanceof Villager villager && ResidenceData.get(level).owner(villager.getUUID()) != null;
    }

    static List<Mob> nearby(ServerLevel level, Villager resident, boolean creepersOnly, boolean employed) {
        var mobs=level.getEntitiesOfClass(Mob.class, resident.getBoundingBox().inflate(NOTICE_RANGE), mob ->
                (!creepersOnly || MilitaryHostility.creeper(mob)) && (threatening(resident, mob, employed) || creepersOnly && mob.isAlive()
                    && resident.distanceToSqr(mob)<=25 && resident.hasLineOfSight(mob)));
        mobs.sort(Comparator.<Mob>comparingInt(mob -> MilitaryHostility.creeper(mob) ? 0 : 1)
                .thenComparingDouble(resident::distanceToSqr));
        return mobs;
    }

    public static List<Mob> along(ServerLevel level, Villager resident, Path path) {
        var origin=resident.position();
        var bounds=new AABB(origin,Vec3.atBottomCenterOf(path.getTarget()));
        for (int i=path.getNextNodeIndex();i<path.getNodeCount();i++)
            bounds=bounds.minmax(new AABB(path.getNode(i).asBlockPos()));
        return level.getEntitiesOfClass(Mob.class, bounds.inflate(5,3,5),
                mob -> (MilitaryHostility.automaticallyHostile(mob) || MilitaryHostility.creeper(mob) || mob.getTarget()==resident)
                        && mob.isAlive() && !mob.isAlliedTo(resident));
    }

    public static boolean safePath(Villager resident, List<? extends LivingEntity> threats, Path path) {
        if (path == null || path.isDone() || !path.canReach()) return false;
        return threats.stream().allMatch(threat -> safePath(resident, threat, path));
    }

    private static boolean threatening(Villager resident, Mob mob, boolean employed) {
        if (!mob.isAlive() || mob.isAlliedTo(resident)) return false;
        double distance = resident.distanceToSqr(mob);
        if (distance > NOTICE_RANGE * NOTICE_RANGE) return false;
        boolean pursuit = mob.getTarget() == resident || resident.getLastHurtByMob() == mob
                && resident.tickCount - resident.getLastHurtByMobTimestamp() < 60;
        if (mob instanceof Slime)
            return distance <= 9 && (pursuit || resident.hasLineOfSight(mob));
        if (pursuit) return true;
        if (mob instanceof Creeper creeper) {
            return (creeper.isIgnited() || creeper.getSwellDir() > 0) && resident.hasLineOfSight(mob);
        }
        if (mob instanceof RangedAttackMob && distance <= 36 && resident.hasLineOfSight(mob)) return true;
        if (MilitaryHostility.creeper(mob)) return distance <= 16 && resident.hasLineOfSight(mob);
        // Keep the early zombie warning even before its target selector runs.
        if (mob instanceof Zombie)
            return distance <= 64 && (employed || !mob.isNoAi() || mob instanceof br.com.kraftcity.military.SoldierZombie)
                    && resident.hasLineOfSight(mob);
        return distance <= 16 && !mob.isNoAi() && MilitaryHostility.automaticallyHostile(mob) && resident.hasLineOfSight(mob);
    }

    public static boolean safePath(Villager resident, LivingEntity threat, Path path) {
        if (path == null || path.isDone() || !path.canReach()) return false;
        for (int i = path.getNextNodeIndex(); i < path.getNodeCount(); i++) {
            if (!safeStep(resident,threat,path.getNode(i).asBlockPos())) return false;
        }
        return true;
    }

    public static boolean safeStep(Villager resident,LivingEntity threat,BlockPos node) {
        if (!threat.isAlive() || node.equals(resident.blockPosition())) return true;
        double unsafeRadius = MilitaryHostility.creeper(threat) ? 5 : threat instanceof RangedAttackMob ? 4 : 2;
        double clearance = Math.min(unsafeRadius * unsafeRadius, resident.distanceToSqr(threat));
        return threat.distanceToSqr(Vec3.atBottomCenterOf(node)) + .01 >= clearance;
    }
}
