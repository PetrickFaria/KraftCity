package br.com.kraftcity.employment;

import br.com.residenciasaldeoes.data.ResidenceData;
import java.util.Comparator;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/** Nearby pursuit and blast danger shared by residential shelter and emergency movement. */
public final class ResidentThreats {
    private static final int NOTICE_RANGE = 12;

    private ResidentThreats() {}

    static boolean protectedFromCreeper(ServerLevel level, LivingEntity target) {
        if (!(target instanceof Villager villager)) return false;
        var home = ResidenceData.get(level).owner(villager.getUUID());
        return home != null && home.dimension.equals(level.dimension());
    }

    static Mob closest(ServerLevel level, Villager resident, boolean creepersOnly, boolean employed) {
        return level.getEntitiesOfClass(Mob.class, resident.getBoundingBox().inflate(NOTICE_RANGE), mob ->
                (!creepersOnly || mob instanceof Creeper) && threatening(resident, mob, employed)).stream()
            .min(Comparator.<Mob>comparingInt(mob -> mob instanceof Creeper ? 0 : 1)
                .thenComparingDouble(resident::distanceToSqr)).orElse(null);
    }

    private static boolean threatening(Villager resident, Mob mob, boolean employed) {
        if (!(mob instanceof Enemy) || !mob.isAlive() || mob.isAlliedTo(resident)) return false;
        double distance = resident.distanceToSqr(mob);
        if (distance > NOTICE_RANGE * NOTICE_RANGE) return false;
        if (mob.getTarget() == resident || resident.getLastHurtByMob() == mob
                && resident.tickCount - resident.getLastHurtByMobTimestamp() < 60) return true;
        if (mob instanceof Creeper creeper) {
            return (creeper.isIgnited() || creeper.getSwellDir() > 0) && resident.hasLineOfSight(mob);
        }
        // Keep the early zombie warning even before its target selector runs.
        return distance <= 64 && mob instanceof Zombie
            && (employed || !mob.isNoAi() || mob instanceof br.com.kraftcity.military.SoldierZombie)
            && resident.hasLineOfSight(mob);
    }

    public static boolean safePath(Villager resident, LivingEntity threat, Path path) {
        if (path == null || path.isDone() || !path.canReach()) return false;
        double unsafeRadius = threat instanceof Creeper ? 5 : 2;
        double clearance = Math.min(unsafeRadius * unsafeRadius, resident.distanceToSqr(threat));
        for (int i = path.getNextNodeIndex(); i < path.getNodeCount(); i++) {
            var node = path.getNode(i).asBlockPos();
            if (!node.equals(resident.blockPosition())
                    && threat.distanceToSqr(Vec3.atBottomCenterOf(node)) + .01 < clearance) return false;
        }
        return true;
    }
}
