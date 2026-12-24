package br.com.kraftcity.employment;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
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
    private static final Map<Villager, Passage> PASSAGES = new WeakHashMap<>();
    private static final Map<Villager, Progress> PROGRESS = new WeakHashMap<>();
    private static final ThreadLocal<Detour> DETOUR = new ThreadLocal<>();

    private record Detour(Villager resident, BlockPos obstacle) {}
    private record Passage(BlockPos cell, Direction.Axis axis, long until) {}
    private record Progress(BlockPos target, Vec3 position, long movedAt) {}

    private ResidentTraffic() {}

    public static void retry(ServerLevel level, Villager resident, PathNavigation navigation, Path path, double speed) {
        long now = level.getGameTime();
        if ((now + resident.getId()) % SAMPLE_TICKS != 0) return;
        boolean climbing = ResidentialLadderRoute.active(resident) && resident.onClimbable();
        if (resident.isSleeping() || resident.isNoAi() || resident.isPassenger() || resident.isInWater()
                || ResidentWaterEscape.active(resident) || Employment.fleeing(resident)
                || !climbing && (path == null || path.isDone() || !resident.onGround())
                || !WorkerGates.manages(level, resident)) {
            PASSAGES.remove(resident);
            PROGRESS.remove(resident);
            return;
        }
        Passage passage = passage(level, resident, path, now);
        if (passage != null) {
            PASSAGES.put(resident, passage);
            if (!climbing && !ResidentialLadderRoute.active(resident) && !ResidentialLadderRoute.marchingToDuty(resident))
                recoverPassage(resident, navigation, path, now);
        } else {
            PASSAGES.remove(resident);
            PROGRESS.remove(resident);
        }
        if (climbing || ResidentialLadderRoute.active(resident)
                || RETRY_AFTER.getOrDefault(resident, Long.MIN_VALUE) > now) return;

        int next = path.getNextNodeIndex();
        for (var other : level.getEntitiesOfClass(Villager.class, resident.getBoundingBox().inflate(LOOKAHEAD, .5, LOOKAHEAD),
                candidate -> candidate != resident && candidate.isAlive() && !candidate.isSleeping()
                        && candidate.distanceToSqr(resident) <= LOOKAHEAD * LOOKAHEAD)) {
            BlockPos occupied = other.blockPosition();
            if (occupied.equals(resident.blockPosition()) || occupied.equals(path.getTarget())
                    || sharesPassage(resident, other)) continue;
            for (int index = next; index < Math.min(path.getNodeCount(), next + 4); index++) {
                if (!path.getNode(index).asBlockPos().equals(occupied)) continue;
                RETRY_AFTER.put(resident, now + RETRY_TICKS);
                detour(resident, navigation, path, speed, occupied);
                return;
            }
        }
    }

    private static void recoverPassage(Villager resident, PathNavigation navigation, Path path, long now) {
        var progress = PROGRESS.get(resident);
        var target = path.getTarget();
        if (progress == null || !target.equals(progress.target())
                || resident.distanceToSqr(progress.position()) >= .04) {
            PROGRESS.put(resident, new Progress(target, resident.position(), now));
        } else if (resident.horizontalCollision && now - progress.movedAt() >= 32
                && RETRY_AFTER.getOrDefault(resident, Long.MIN_VALUE) <= now) {
            // Ask the navigator to re-evaluate its current target. Keep the task
            // and its destination, even if this attempt finds no new route.
            RETRY_AFTER.put(resident, now + RETRY_TICKS);
            navigation.recomputePath();
            PROGRESS.put(resident, new Progress(target, resident.position(), now));
        }
    }

    private static Passage passage(ServerLevel level, Villager resident, Path path, long now) {
        var feet = resident.blockPosition();
        long until = now + 2 * SAMPLE_TICKS;
        if (resident.onClimbable()) return new Passage(feet, Direction.Axis.Y, until);
        if (path == null || path.isDone()) return null;
        int next = path.getNextNodeIndex();
        for (int i = Math.max(0, next - 1); i < Math.min(path.getNodeCount(), next + 2); i++) {
            var cell = path.getNode(i).asBlockPos();
            if (!level.hasChunkAt(cell) || !cell.closerToCenterThan(resident.position().add(0, .5, 0), 1.65)) continue;
            var state = level.getBlockState(cell);
            if (state.getBlock() instanceof DoorBlock || state.getBlock() instanceof FenceGateBlock)
                return new Passage(cell, state.getValue(BlockStateProperties.HORIZONTAL_FACING).getAxis(), until);
            var stairs = state.is(BlockTags.STAIRS) ? state : level.getBlockState(cell.below());
            if (stairs.getBlock() instanceof StairBlock)
                return new Passage(cell, stairs.getValue(BlockStateProperties.HORIZONTAL_FACING).getAxis(), until);
            // Keep the same corridor through short recesses used for detours.
            if (narrow(level, cell, Direction.EAST) && narrow(level, cell, Direction.WEST))
                return new Passage(cell, Direction.Axis.Z, until);
            if (narrow(level, cell, Direction.NORTH) && narrow(level, cell, Direction.SOUTH))
                return new Passage(cell, Direction.Axis.X, until);
        }
        return null;
    }

    private static boolean narrow(ServerLevel level, BlockPos feet, Direction side) {
        var cell = feet.relative(side);
        return level.hasChunkAt(cell) && (!level.getBlockState(cell).getCollisionShape(level, cell).isEmpty()
            || !level.getBlockState(cell.above()).getCollisionShape(level, cell.above()).isEmpty());
    }

    /** Pairwise push relief for two moving residents in the same narrow access. */
    public static boolean sharesPassage(Entity entity, Entity other) {
        if (!(entity instanceof Villager first) || !(other instanceof Villager second)
                || !(first.level() instanceof ServerLevel level) || second.level() != level) return false;
        var a = PASSAGES.get(first);
        var b = PASSAGES.get(second);
        long now = level.getGameTime();
        if (a == null || b == null || a.until() < now || b.until() < now
                || first.isSleeping() || second.isSleeping() || a.axis() != b.axis()) return false;
        var delta = a.cell().subtract(b.cell());
        return switch (a.axis()) {
            case X -> delta.getZ() == 0 && Math.abs(delta.getX()) <= 2 && Math.abs(delta.getY()) <= 1;
            case Z -> delta.getX() == 0 && Math.abs(delta.getZ()) <= 2 && Math.abs(delta.getY()) <= 1;
            case Y -> delta.getX() == 0 && delta.getZ() == 0 && Math.abs(delta.getY()) <= 2;
        };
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
