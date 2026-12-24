package br.com.kraftcity.employment;

import br.com.residenciasaldeoes.data.ResidenceData;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.pathfinder.Path;

/** Replans a walking route when a resident occupies one of its immediate waypoints. */
public final class ResidentTraffic {
    private static final int SAMPLE_TICKS = 4;
    private static final int RETRY_TICKS = 32;
    private static final double LOOKAHEAD = 2.35;
    private static final Map<Villager, Long> RETRY_AFTER = new WeakHashMap<>();
    private static final ThreadLocal<Detour> DETOUR = new ThreadLocal<>();

    private record Detour(Villager resident, BlockPos obstacle) {}

    private ResidentTraffic() {}

    public static void retry(ServerLevel level, Villager resident, PathNavigation navigation, Path path, double speed) {
        long now = level.getGameTime();
        if (path == null || path.isDone() || (now + resident.getId()) % SAMPLE_TICKS != 0
                || RETRY_AFTER.getOrDefault(resident, Long.MIN_VALUE) > now
                || resident.isSleeping() || resident.isNoAi() || resident.isPassenger()
                || !resident.onGround() || resident.isInWater() || ResidentialLadderRoute.active(resident)
                || ResidentWaterEscape.active(resident) || Employment.fleeing(resident)) return;
        if (!Employment.active(resident) && ResidenceData.get(level).owner(resident.getUUID()) == null) return;

        int next = path.getNextNodeIndex();
        for (var other : level.getEntitiesOfClass(Villager.class, resident.getBoundingBox().inflate(LOOKAHEAD, .5, LOOKAHEAD),
                candidate -> candidate != resident && candidate.isAlive() && !candidate.isSleeping()
                        && candidate.distanceToSqr(resident) <= LOOKAHEAD * LOOKAHEAD)) {
            BlockPos occupied = other.blockPosition();
            if (occupied.equals(resident.blockPosition()) || occupied.equals(path.getTarget())) continue;
            for (int index = next; index < Math.min(path.getNodeCount(), next + 4); index++) {
                if (!path.getNode(index).asBlockPos().equals(occupied)) continue;
                RETRY_AFTER.put(resident, now + RETRY_TICKS);
                detour(resident, navigation, path, speed, occupied);
                return;
            }
        }
    }

    private static void detour(Villager resident, PathNavigation navigation, Path path, double speed, BlockPos occupied) {
        // Remove the cached route so navigation searches anew for the original destination.
        navigation.stop();
        DETOUR.set(new Detour(resident, occupied));
        Path alternate;
        try {
            alternate = navigation.createPath(path.getTarget(), 0);
        } finally {
            DETOUR.remove();
        }
        if (alternate == null || !alternate.canReach() || !navigation.moveTo(alternate, speed)) {
            navigation.moveTo(path, speed);
        }
    }

    public static boolean blocks(Mob mob, int x, int y, int z) {
        var request = DETOUR.get();
        if (request == null || request.resident != mob) return false;
        var obstacle = request.obstacle;
        return x == obstacle.getX() && z == obstacle.getZ() && y >= obstacle.getY() && y <= obstacle.getY() + 1;
    }
}
