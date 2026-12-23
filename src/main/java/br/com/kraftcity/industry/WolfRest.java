package br.com.kraftcity.industry;

import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.WorkBlock;
import br.com.kraftcity.employment.WorkerGates;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.phys.Vec3;

final class WolfRest extends Goal {
    private static final List<List<BlockPos>> SLOTS = List.of(
            List.of(cell(4, 2)),
            List.of(cell(2, 2), cell(6, 2)),
            List.of(cell(2, 2), cell(4, 2), cell(6, 2)),
            List.of(cell(2, 2), cell(4, 2), cell(6, 2), cell(4, 6)),
            List.of(cell(2, 2), cell(4, 2), cell(6, 2), cell(2, 4), cell(6, 4)));

    private final Wolf wolf;
    private final Function<ServerLevel, EmploymentData.Station> workplace;
    private final Predicate<ServerLevel> orphan;
    private BlockPos destination;
    private long nextPath;
    private long nextSpotCheck;
    private BlockPos refusedGate;
    private long gateRetry;

    WolfRest(Wolf wolf, Function<ServerLevel, EmploymentData.Station> workplace, Predicate<ServerLevel> orphan) {
        this.wolf = wolf;
        this.workplace = workplace;
        this.orphan = orphan;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    private static BlockPos cell(int column, int row) {
        return new BlockPos(column - 4, 0, row - 4);
    }

    static List<BlockPos> positions(BlockPos post, Direction front, int count) {
        if (count <= 0) return List.of();
        return SLOTS.get(Math.min(count, SLOTS.size()) - 1).stream()
                .map(offset -> post.relative(front, -offset.getZ()).relative(front.getClockWise(), offset.getX()))
                .toList();
    }

    @Override public boolean canUse() {
        return wolf.level() instanceof ServerLevel level && (!IndustrialWork.day(level) || orphan.test(level))
                && wolf.getTarget() == null && !wolf.isOrderedToSit() && !wolf.isPassenger()
                && !wolf.isLeashed() && workplace.apply(level) != null;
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
        nextSpotCheck = 0;
    }

    static void wake(Wolf wolf) {
        if (wolf instanceof WolfSleeping sleeping && sleeping.kraftcity$isResting()) sleeping.kraftcity$setResting(false);
        if (wolf.isInSittingPose() && !wolf.isOrderedToSit()) wolf.setInSittingPose(false);
        if (wolf.getPose() == Pose.SLEEPING) wolf.setPose(Pose.STANDING);
    }

    static void settle(Wolf wolf, boolean eyesClosed) {
        if (!wolf.getNavigation().isDone()) wolf.getNavigation().stop();
        ((WolfSleeping)wolf).kraftcity$setResting(eyesClosed);
        if (!wolf.isInSittingPose()) wolf.setInSittingPose(true);
    }

    boolean canCrossGate(ServerLevel level, BlockPos pos){
        var station=workplace.apply(level);
        return station!=null&&(!IndustrialWork.day(level)||orphan.test(level))&&wolf.getTarget()==null&&!wolf.isOrderedToSit()
                &&(gateRetry<=level.getGameTime()||!pos.equals(refusedGate))
                &&IndustrialWork.area(level,station).inflate(1,0,1).contains(Vec3.atBottomCenterOf(pos));
    }

    @Override public void tick() {
        if (!(wolf.level() instanceof ServerLevel level)) return;
        boolean waitingForTrainer = orphan.test(level);
        if (IndustrialWork.day(level) && !waitingForTrainer) {
            wake(wolf);
            return;
        }
        var station = workplace.apply(level);
        if (station == null || !level.hasChunkAt(station.pos)) return;
        var state = level.getBlockState(station.pos);
        if (!state.hasProperty(WorkBlock.FACING)) return;
        var front = state.getValue(WorkBlock.FACING);
        long now = level.getGameTime();
        if (now >= nextSpotCheck) {
            var spot = assignedPosition(level, station, front);
            if (!java.util.Objects.equals(spot, destination)) {
                stop();
                destination = spot;
            }
            nextSpotCheck = now + 20;
        }
        var target = destination;
        if (target == null) {
            if (waitingForTrainer) settle(wolf,!IndustrialWork.day(level));
            return;
        }
        var center = Vec3.atBottomCenterOf(target);
        double distance = wolf.distanceToSqr(center);
        if (wolf.blockPosition().equals(target) && wolf.onGround() && distance > .09 && distance < .8
                && Math.abs(center.y-wolf.getY()) < .15
                && level.noCollision(wolf, wolf.getBoundingBox().move(center.subtract(wolf.position())))) {
            wake(wolf);
            wolf.getNavigation().stop();
            var step = new Vec3(center.x-wolf.getX(),0,center.z-wolf.getZ()).normalize().scale(.12);
            wolf.move(MoverType.SELF,step);
            wolf.setDeltaMovement(0,wolf.getDeltaMovement().y,0);
            return;
        }
        if (distance <= .09 && Math.abs(center.y-wolf.getY()) < .15
                && level.noCollision(wolf, wolf.getBoundingBox().move(center.subtract(wolf.position())))) {
            wolf.getNavigation().stop();
            if (distance>.000001) wolf.move(MoverType.SELF,center.subtract(wolf.position()));
            wolf.setDeltaMovement(Vec3.ZERO);
            wolf.setYRot(front.toYRot());
            wolf.setYHeadRot(front.toYRot());
            wolf.setYBodyRot(front.toYRot());
            wolf.setXRot(0);
            settle(wolf,!IndustrialWork.day(level));
            return;
        }
        // Once the seat is close, use a supported straight approach. This avoids
        // repeatedly rebuilding a path whose final waypoints the wolf is overshooting.
        if (wolf.onGround() && distance <= 4 && Math.abs(center.y-wolf.getY()) < .15
                && level.noCollision(wolf, wolf.getBoundingBox().move(center.subtract(wolf.position())))
                && ButcherFence.directLanding(level, wolf, wolf.position(), center, Math.sqrt(distance))) {
            wake(wolf);
            wolf.setInSittingPose(false);
            wolf.getNavigation().stop();
            wolf.getMoveControl().setWantedPosition(center.x, center.y, center.z, 0.65);
            return;
        }
        var navigation = wolf.getNavigation();
        if (!navigation.isDone()) {
            openGateAhead(level,station);
            return;
        }
        if (now < nextPath) return;
        nextPath = now + (waitingForTrainer ? 80 : 20);
        wake(wolf);
        wolf.setInSittingPose(false);
        navigation.setMaxVisitedNodesMultiplier(4);
        try {
            var path = navigation.createPath(target, 0, (int) Math.ceil(Math.sqrt(distance)) + 16);
            if (path != null && path.canReach() && path.getNodeCount() > 1
                    && navigation.moveTo(path, 1.0)) return;
            var bounds = IndustrialWork.area(level, station);
            for (int attempt = 0; attempt < 6; attempt++) {
                var point = DefaultRandomPos.getPosTowards(wolf, 14, 4, center, Math.PI / 3);
                if (point == null || point.distanceToSqr(center) >= distance
                        || bounds.contains(wolf.position()) && !bounds.contains(point)) continue;
                path = navigation.createPath(BlockPos.containing(point), 0);
                if (path != null && path.canReach()
                        && navigation.moveTo(path, 1.0)) return;
            }
        } finally {
            navigation.resetMaxVisitedNodesMultiplier();
        }
        if (waitingForTrainer) settle(wolf,!IndustrialWork.day(level));
    }

    private BlockPos assignedPosition(ServerLevel level, EmploymentData.Station station, Direction front) {
        var wolves = ButcherWork.recordedWolfIds(station);
        int index = wolves.indexOf(wolf.getUUID());
        if (index < 0) return null;
        var positions = positions(station.pos, front, wolves.size());
        var columns = ButcherWork.assignWolfColumns(station, wolves, positions);
        var bounds = IndustrialWork.area(level, station);
        var used = new HashSet<>(positions);
        for (int i = 0; i <= index; i++) {
            var column = columns.get(i);
            BlockPos foot = column == null ? null : footPosition(level, bounds, station.pos.getY() + 1, column);
            if (column == null) column = station.pos;
            if (foot == null) {
                for (var candidate : BlockPos.spiralAround(column, 2, front, front.getClockWise())) {
                    if (candidate.equals(station.pos) || used.contains(candidate)) continue;
                    foot = footPosition(level, bounds, station.pos.getY() + 1, candidate);
                    if (foot == null) continue;
                    used.add(candidate.immutable());
                    break;
                }
            }
            if (i == index) return foot;
        }
        return null;
    }

    private void openGateAhead(ServerLevel level, EmploymentData.Station station){
        var path=wolf.getNavigation().getPath();
        for(int i=path.getNextNodeIndex();i<Math.min(path.getNodeCount(),path.getNextNodeIndex()+3);i++){
            var pos=path.getNode(i).asBlockPos();
            if(!level.hasChunkAt(pos)||wolf.distanceToSqr(Vec3.atCenterOf(pos))>4)continue;
            var state=level.getBlockState(pos);
            if(!(state.getBlock() instanceof FenceGateBlock)||state.getValue(FenceGateBlock.OPEN))continue;
            if(!canCrossGate(level,pos)||!WorkerGates.openForProfessionalWolf(level,station,wolf,pos)){
                refusedGate=pos;
                gateRetry=level.getGameTime()+100;
                wolf.getNavigation().stop();
            }
            return;
        }
    }

    private BlockPos footPosition(ServerLevel level, net.minecraft.world.phys.AABB bounds, int preferredY, BlockPos column) {
        for (int i=0; i<=2*(int)bounds.getYsize(); i++) {
            int y = preferredY + (i+1)/2*(i%2==0 ? -1 : 1);
            if (y<bounds.minY || y>=bounds.maxY) continue;
            var foot = new BlockPos(column.getX(), y, column.getZ());
            if (!bounds.contains(Vec3.atBottomCenterOf(foot)) || !level.hasChunkAt(foot)
                    || !level.getFluidState(foot).isEmpty() || level.getBlockState(foot).isBurning(level, foot)
                    || level.getBlockState(foot.below()).isBurning(level, foot.below())) continue;
            if (!level.getBlockState(foot.below()).isFaceSturdy(level, foot.below(), Direction.UP)) continue;
            var adultBox = net.minecraft.world.entity.EntityType.WOLF.getDimensions().makeBoundingBox(Vec3.atBottomCenterOf(foot));
            if (!level.getBlockCollisions(wolf,adultBox).iterator().hasNext()) return foot;
        }
        return null;
    }
}
