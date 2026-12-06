package br.com.kraftcity.industry;

import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.WorkBlock;
import java.util.EnumSet;
import java.util.List;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.phys.Vec3;

final class WolfRest extends Goal {
    private static final List<List<BlockPos>> SLOTS = List.of(
            List.of(offset(0, -2), offset(0, 2)),
            List.of(offset(-3, -3), offset(3, -3), offset(0, -1)),
            List.of(offset(-3, -3), offset(3, -3), offset(-3, 3), offset(3, 3)),
            List.of(offset(-4, -4), offset(0, -4), offset(4, -4), offset(-2, -2), offset(2, -2)),
            List.of(offset(-5, -5), offset(5, -5), offset(0, -2), offset(0, 2), offset(-5, 5), offset(5, 5)));

    private final Wolf wolf;
    private final Function<ServerLevel, EmploymentData.Station> workplace;
    private BlockPos destination;
    private long nextPath;

    WolfRest(Wolf wolf, Function<ServerLevel, EmploymentData.Station> workplace) {
        this.wolf = wolf;
        this.workplace = workplace;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    private static BlockPos offset(int x, int z) {
        return new BlockPos(x, 0, z);
    }

    static List<BlockPos> positions(BlockPos post, Direction front, int capacity) {
        return SLOTS.get(capacity - 2).stream()
                .map(offset -> post.relative(front, -offset.getZ()).relative(front.getClockWise(), offset.getX()))
                .toList();
    }

    @Override public boolean canUse() {
        return wolf.level instanceof ServerLevel level && !IndustrialWork.day(level)
                && wolf.getTarget() == null && !wolf.isOrderedToSit() && workplace.apply(level) != null;
    }

    @Override public boolean canContinueToUse() {
        return canUse();
    }

    @Override public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override public void stop() {
        wake(wolf);
        wolf.getNavigation().stop();
        destination = null;
        nextPath = 0;
    }

    static void wake(Wolf wolf) {
        if (wolf.getPose() == Pose.SLEEPING) wolf.setPose(Pose.STANDING);
    }

    @Override public void tick() {
        if (!(wolf.level instanceof ServerLevel level)) return;
        var station = workplace.apply(level);
        if (station == null || !level.hasChunkAt(station.pos)) return;
        var state = level.getBlockState(station.pos);
        if (!state.hasProperty(WorkBlock.FACING)) return;
        var front = state.getValue(WorkBlock.FACING);
        var slots = positions(station.pos, front, IndustrialRules.husbandryCapacity(level, station));
        int index = ButcherWork.recordedWolfIds(station).indexOf(wolf.getUUID());
        if (index < 0) return;
        var spot = index < slots.size() ? footPosition(level, station, slots.get(index)) : null;
        if (spot == null && IndustrialWork.area(level, station).contains(wolf.position())) {
            stop();
            return;
        }
        var target = spot != null ? spot : footPosition(level, station, station.pos);
        if (target == null) return;
        var center = Vec3.atBottomCenterOf(target);
        double distance = wolf.distanceToSqr(center);
        if (!target.equals(destination)) {
            stop();
            destination = target;
        }
        if (spot != null && distance <= .09 && Math.abs(center.y-wolf.getY()) < .15
                && level.noCollision(wolf, wolf.getBoundingBox().move(center.subtract(wolf.position())))) {
            wolf.getNavigation().stop();
            // Center the last few pixels once the wolf has physically walked onto the cell.
            if (distance>.000001) wolf.setPos(center);
            wolf.setDeltaMovement(Vec3.ZERO);
            wolf.setYRot(front.toYRot());
            wolf.setYHeadRot(front.toYRot());
            wolf.setYBodyRot(front.toYRot());
            wolf.setXRot(0);
            wolf.setPose(Pose.SLEEPING);
            return;
        }
        wake(wolf);
        if (distance < 0.8 && Math.abs(center.y-wolf.getY()) < .15
                && level.noCollision(wolf, wolf.getBoundingBox().move(center.subtract(wolf.position())))) {
            wolf.getNavigation().stop();
            wolf.getMoveControl().setWantedPosition(center.x, center.y, center.z, 0.65);
            return;
        }
        var navigation = wolf.getNavigation();
        if (!navigation.isDone() || level.getGameTime() < nextPath) return;
        nextPath = level.getGameTime() + 20;
        navigation.setMaxVisitedNodesMultiplier(4);
        try {
            var path = navigation.createPath(target, 0, (int) Math.ceil(Math.sqrt(distance)) + 16);
            if (path != null && path.canReach() && path.getNodeCount() > 1
                    && navigation.moveTo(path, 1.0)) return;
            for (int attempt = 0; attempt < 6; attempt++) {
                var point = DefaultRandomPos.getPosTowards(wolf, 14, 4, center, Math.PI / 3);
                if (point == null || point.distanceToSqr(center) >= distance) continue;
                path = navigation.createPath(new BlockPos(point), 0);
                if (path != null && path.canReach()
                        && navigation.moveTo(path, 1.0)) return;
            }
        } finally {
            navigation.resetMaxVisitedNodesMultiplier();
        }
    }

    private BlockPos footPosition(ServerLevel level, EmploymentData.Station station, BlockPos column) {
        var bounds = IndustrialWork.area(level, station);
        int preferredY = station.pos.getY()+1;
        for (int i=0; i<=2*(int)bounds.getYsize(); i++) {
            int y = preferredY + (i+1)/2*(i%2==0 ? -1 : 1);
            if (y<bounds.minY || y>=bounds.maxY) continue;
            var foot = new BlockPos(column.getX(), y, column.getZ());
            if (!level.hasChunkAt(foot) || !level.getFluidState(foot).isEmpty()) continue;
            if (!level.getBlockState(foot.below()).isFaceSturdy(level, foot.below(), Direction.UP)) continue;
            var movement = Vec3.atBottomCenterOf(foot).subtract(wolf.position());
            if (level.noCollision(wolf, wolf.getBoundingBox().move(movement))) return foot;
        }
        return null;
    }
}
