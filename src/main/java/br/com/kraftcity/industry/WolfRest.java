package br.com.kraftcity.industry;

import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.WorkBlock;
import br.com.kraftcity.employment.WorkerGates;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.level.block.FenceGateBlock;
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
    private long nextSpotCheck;
    private BlockPos refusedGate;
    private long gateRetry;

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
        if (wolf instanceof WolfSleeping sleeping && sleeping.kraftcity$isResting()) {
            sleeping.kraftcity$setResting(false);
            if (!wolf.isOrderedToSit()) wolf.setInSittingPose(false);
        }
        if (wolf.getPose() == Pose.SLEEPING) wolf.setPose(Pose.STANDING);
    }

    boolean canCrossGate(ServerLevel level, BlockPos pos){
        var station=workplace.apply(level);
        return station!=null&&!IndustrialWork.day(level)&&wolf.getTarget()==null&&!wolf.isOrderedToSit()
                &&(gateRetry<=level.getGameTime()||!pos.equals(refusedGate))
                &&IndustrialWork.area(level,station).inflate(1,0,1).contains(Vec3.atBottomCenterOf(pos));
    }

    @Override public void tick() {
        if (!(wolf.level instanceof ServerLevel level)) return;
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
        if (target == null) return;
        var center = Vec3.atBottomCenterOf(target);
        double distance = wolf.distanceToSqr(center);
        if (distance <= .09 && Math.abs(center.y-wolf.getY()) < .15
                && level.noCollision(wolf, wolf.getBoundingBox().move(center.subtract(wolf.position())))) {
            wolf.getNavigation().stop();
            if (distance>.000001) wolf.move(MoverType.SELF,center.subtract(wolf.position()));
            wolf.setDeltaMovement(Vec3.ZERO);
            wolf.setYRot(front.toYRot());
            wolf.setYHeadRot(front.toYRot());
            wolf.setYBodyRot(front.toYRot());
            wolf.setXRot(0);
            ((WolfSleeping)wolf).kraftcity$setResting(true);
            wolf.setInSittingPose(true);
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
        if (!navigation.isDone()) {
            openGateAhead(level,station);
            return;
        }
        if (now < nextPath) return;
        nextPath = now + 20;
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

    private BlockPos assignedPosition(ServerLevel level, EmploymentData.Station station, Direction front) {
        var wolves = ButcherWork.recordedWolfIds(station);
        int index = wolves.indexOf(wolf.getUUID());
        if (index < 0) return null;
        var positions = positions(station.pos, front, IndustrialRules.husbandryCapacity(level, station));
        var bounds = IndustrialWork.area(level, station);
        var used = new HashSet<>(positions);
        for (int i = 0; i <= index; i++) {
            var column = i < positions.size() ? positions.get(i) : station.pos;
            BlockPos foot = i < positions.size() ? footPosition(level, bounds, station.pos.getY() + 1, column) : null;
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
            if(!canCrossGate(level,pos)||!WorkerGates.openForRestingWolf(level,station,wolf,pos)){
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
            var adultBox = EntityType.WOLF.getDimensions().makeBoundingBox(Vec3.atBottomCenterOf(foot));
            if (!level.getBlockCollisions(wolf,adultBox).iterator().hasNext()) return foot;
        }
        return null;
    }
}
