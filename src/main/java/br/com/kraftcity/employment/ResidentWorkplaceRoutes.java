package br.com.kraftcity.employment;

import br.com.kraftcity.builder.BuilderSafety;
import br.com.kraftcity.commerce.CommercialWork;
import br.com.kraftcity.industry.IndustrialWork;
import br.com.residenciasaldeoes.VillagerResidenceEvents;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Limits voluntary movement by residents who are between jobs. */
public final class ResidentWorkplaceRoutes {
    private record Workplace(EmploymentData.Station station, AABB area) {}
    private record Snapshot(long tick, List<Workplace> workplaces, List<AABB> exclusions) {}
    private record Visit(BlockPos destination, Villager worker, AABB workplace, Path path, long deadline, boolean observing) {}
    private record Rejected(BlockPos destination, long until) {}

    private static final Map<ServerLevel, Snapshot> SNAPSHOTS = new WeakHashMap<>();
    private static final Map<Path, Boolean> HOME_TRANSITS = new WeakHashMap<>();
    private static final Map<Villager, Set<BlockPos>> RESIDENTIAL_APPROACH = new WeakHashMap<>();
    private static final Map<Villager, Visit> VISITS = new WeakHashMap<>();
    private static final Map<Villager, Long> NEXT_VISIT = new WeakHashMap<>();
    private static final Map<Villager, Rejected> REJECTED = new WeakHashMap<>();
    private static final double VIEW_DISTANCE = 14;

    private ResidentWorkplaceRoutes() {}

    static boolean unemployed(ServerLevel level, Villager resident) {
        var home = ResidenceData.get(level).owner(resident.getUUID());
        return home != null && home.dimension.equals(level.dimension()) && !Employment.active(resident);
    }

    private static boolean escapingDanger(Villager resident) {
        var brain = resident.getBrain();
        return Employment.fleeing(resident) || resident.isOnFire() || resident.isInWater()
            || resident.isInLava() || brain.hasMemoryValue(MemoryModuleType.IS_PANICKING)
            || brain.getMemory(MemoryModuleType.NEAREST_HOSTILE).filter(hostile -> hostile.isAlive()
                   && resident.distanceToSqr(hostile) < 100).isPresent()
            || brain.getMemory(MemoryModuleType.HURT_BY_ENTITY).filter(attacker -> attacker.isAlive()
                   && resident.distanceToSqr(attacker) < 100).isPresent();
    }

    private static Snapshot snapshot(ServerLevel level) {
        var snapshot = SNAPSHOTS.get(level);
        if (snapshot != null && snapshot.tick == level.getGameTime()) return snapshot;
        var workplaces = new ArrayList<Workplace>();
        for (var station : EmploymentData.get(level).stations()) {
            if (!station.active || station.worker == null || station.profession == null
                    || station.profession == Profession.LUMBERJACK || station.profession == Profession.COLLECTOR
                    || !station.dimension.equals(level.dimension()) || !level.hasChunkAt(station.pos)
                    || !(level.getBlockEntity(station.pos) instanceof WorkBlockEntity post)
                    || !station.id.equals(post.identity())) continue;
            workplaces.add(new Workplace(station, IndustrialWork.area(level, station)));
        }
        snapshot = new Snapshot(level.getGameTime(), List.copyOf(workplaces),
            workplaces.stream().map(Workplace::area).toList());
        SNAPSHOTS.put(level, snapshot);
        return snapshot;
    }

    public static List<AABB> exclusions(ServerLevel level, Villager resident) {
        if (!unemployed(level, resident) || escapingDanger(resident)) return List.of();
        return snapshot(level).exclusions;
    }

    public static boolean blocked(List<AABB> areas, BlockPos target) {
        Vec3 position = Vec3.atBottomCenterOf(target).add(0, .125, 0);
        return areas.stream().anyMatch(area -> area.contains(position));
    }

    public static boolean canStep(List<AABB> areas, Vec3 from, Vec3 to) {
        for (var area : areas) {
            // A resident already inside can walk out of this volume, with no re-entry.
            if (!area.contains(from) && (area.contains(to) || area.clip(from, to).isPresent())) return false;
        }
        return true;
    }

    public static boolean canPlan(ServerLevel level, Villager resident, BlockPos target, List<AABB> areas) {
        if (blocked(areas, target)) return false;
        var rejected = REJECTED.get(resident);
        return rejected == null || !rejected.destination.equals(target) || level.getGameTime() >= rejected.until;
    }

    public static boolean residentialDestination(ServerLevel level, Villager resident, BlockPos destination) {
        var home = ResidenceData.get(level).owner(resident.getUUID());
        return home != null && home.dimension.equals(level.dimension())
            && (RESIDENTIAL_APPROACH.getOrDefault(resident, Set.of()).contains(destination)
                || VillagerResidenceEvents.isResidentialTaskDestination(resident, destination)
                || home.contains(destination) && VillagerResidenceEvents.needsResidentialRoute(level, resident));
    }

    public static Path planResidentialApproach(Villager resident, BlockPos target) {
        return planResidentialApproach(resident,target,0);
    }

    public static Path planResidentialApproach(Villager resident, BlockPos target, float range) {
        var targets = Set.of(target);
        RESIDENTIAL_APPROACH.put(resident, targets);
        try {
            return range>0?ResidentialLadderRoute.walkingPath(resident,targets,range)
                    :resident.getNavigation().createPath(target,0);
        } finally {
            RESIDENTIAL_APPROACH.remove(resident);
        }
    }

    public static Path planResidentialApproach(Villager resident, Set<BlockPos> targets) {
        RESIDENTIAL_APPROACH.put(resident, targets);
        try {
            return resident.getNavigation().createPath(targets, 0);
        } finally {
            RESIDENTIAL_APPROACH.remove(resident);
        }
    }

    public static void authorizeResidentialTransit(Path path) {
        HOME_TRANSITS.put(path, true);
    }

    public static boolean ownsNavigation(Villager resident) {
        return VISITS.containsKey(resident) && resident.level() instanceof ServerLevel level
            && unemployed(level, resident) && canVisit(level, resident);
    }

    private static boolean canVisit(ServerLevel level, Villager resident) {
        return IndustrialWork.day(level) && !level.isRaining() && !resident.isSleeping() && !resident.isTrading()
            && !resident.isPassenger() && !resident.isNoAi() && !escapingDanger(resident)
            && !VillagerResidenceEvents.needsResidentialRoute(level, resident);
    }

    static void tick(ServerLevel level, Villager resident) {
        if (resident.isNoAi() || resident.isSleeping() || resident.isTrading() || resident.isPassenger()
                || escapingDanger(resident)) {
            var visit = VISITS.remove(resident);
            if (visit != null && resident.getNavigation().getPath() == visit.path) resident.getNavigation().stop();
            return;
        }

        var snapshot = snapshot(level);
        var areas = snapshot.exclusions;
        var navigation = resident.getNavigation();
        var path = navigation.getPath();
        var brain = resident.getBrain();
        var walk = brain.getMemory(MemoryModuleType.WALK_TARGET).orElse(null);
        BlockPos target = walk == null ? null : walk.getTarget().currentBlockPosition();
        if (target != null && blocked(areas, target) && !residentialDestination(level, resident, target)) {
            stop(resident);
            if (brain.getMemory(MemoryModuleType.INTERACTION_TARGET)
                    .filter(other -> blocked(areas, other.blockPosition())).isPresent()) {
                brain.eraseMemory(MemoryModuleType.INTERACTION_TARGET);
            }
            if (brain.getMemory(MemoryModuleType.LOOK_TARGET)
                    .filter(look -> blocked(areas, look.currentBlockPosition())).isPresent()) {
                brain.eraseMemory(MemoryModuleType.LOOK_TARGET);
            }
        } else if (path != null && !path.isDone()
                && !(HOME_TRANSITS.containsKey(path) && residentialDestination(level, resident, path.getTarget()))
                && !validPath(resident, path, areas)) {
            REJECTED.put(resident, new Rejected(path.getTarget(), level.getGameTime() + 35));
            stop(resident);
        }

        var visit = VISITS.get(resident);
        if (visit != null) {
            if (continueVisit(level, resident, visit, areas)) return;
            VISITS.remove(resident);
        }

        long now = level.getGameTime();
        if (!canVisit(level, resident) || !navigation.isDone() || !resident.onGround()
                || now < NEXT_VISIT.getOrDefault(resident, 0L)) return;

        var enclosing = areas.stream().filter(area -> area.contains(resident.position().add(0,.125,0)))
            .min(Comparator.comparingDouble(AABB::getSize)).orElse(null);
        if (enclosing != null) {
            NEXT_VISIT.put(resident, now + 35);
            startVisit(level, resident, enclosing, null, areas);
        } else if (resident.tickCount % 20 == 0 && !brain.hasMemoryValue(MemoryModuleType.WALK_TARGET)) {
            NEXT_VISIT.put(resident, now + 220 + resident.getRandom().nextInt(181));
            for (var workplace : snapshot.workplaces) {
                if (!(level.getEntity(workplace.station.worker) instanceof Villager worker)
                        || !visibleWorker(workplace.area, worker) || resident.distanceToSqr(worker) > VIEW_DISTANCE * VIEW_DISTANCE
                        || !resident.hasLineOfSight(worker)) continue;
                if (startVisit(level, resident, workplace.area, worker, areas)) break;
            }
        }
    }

    private static boolean validPath(Villager resident, Path path, List<AABB> areas) {
        if (blocked(areas, path.getTarget())) return false;
        var from = resident.position().add(0,.125,0);
        for (int index = path.getNextNodeIndex(); index < path.getNodeCount(); index++) {
            var next = path.getEntityPosAtNode(resident, index).add(0,.125,0);
            if (!canStep(areas, from, next)) return false;
            from = next;
        }
        return true;
    }

    public static boolean canFollow(ServerLevel level, Villager resident, Path path, boolean skipNode) {
        int next = path.getNextNodeIndex() + 1;
        var from = resident.position();
        if (BuilderSafety.hasProtectedSites(level)) {
            if (skipNode && next < path.getNodeCount()) {
                var to = path.getEntityPosAtNode(resident,next);
                if (!canStep(BuilderSafety.routingAreas(level,resident,new AABB(from,to).inflate(2)),from,to)) return false;
            } else if (!skipNode) {
                var span = AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(resident.blockPosition()));
                for (int i=path.getNextNodeIndex(); i<path.getNodeCount(); i++)
                    span=span.minmax(AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(path.getNode(i).asBlockPos())));
                var sites=BuilderSafety.routingAreas(level,resident,span.inflate(2));
                if (!sites.isEmpty() && !validPath(resident,path,sites)) return false;
            }
        }
        var areas = exclusions(level, resident);
        if (areas.isEmpty() || HOME_TRANSITS.containsKey(path) && residentialDestination(level, resident, path.getTarget())) return true;
        if (!skipNode) return validPath(resident, path, areas);
        return next >= path.getNodeCount() || canStep(areas, resident.position().add(0,.125,0),
            path.getEntityPosAtNode(resident, next).add(0,.125,0));
    }

    private static boolean continueVisit(ServerLevel level, Villager resident, Visit visit, List<AABB> areas) {
        var navigation = resident.getNavigation();
        boolean ours = navigation.getPath() == visit.path;
        if (!canVisit(level, resident) || level.getGameTime() >= visit.deadline || blocked(areas, visit.destination)
                || visit.worker != null && (!visibleWorker(visit.workplace, visit.worker)
                    || resident.distanceToSqr(visit.worker) > VIEW_DISTANCE * VIEW_DISTANCE)) {
            if (ours) stop(resident);
            return false;
        }
        if (!navigation.isDone()) return ours;
        if (visit.worker == null || resident.position().distanceToSqr(Vec3.atBottomCenterOf(visit.destination)) > 1
                || !resident.hasLineOfSight(visit.worker)) return false;
        if (resident.tickCount % 10 == 0 && !safeStandingSpot(level, resident, visit.destination, visit.worker)) return false;
        if (!visit.observing) {
            long until = level.getGameTime() + 60 + resident.getRandom().nextInt(41);
            VISITS.put(resident, new Visit(visit.destination, visit.worker, visit.workplace, visit.path, until, true));
        }
        resident.getLookControl().setLookAt(visit.worker);
        return true;
    }

    private static boolean visibleWorker(AABB bounds, Villager worker) {
        return worker.isAlive() && !worker.isSleeping() && bounds.contains(worker.position().add(0,.125,0))
            && (IndustrialWork.ownsNavigation(worker) || CommercialWork.ownsNavigation(worker));
    }

    private static boolean startVisit(ServerLevel level, Villager resident, AABB workplace, Villager observed, List<AABB> areas) {
        var destinations = edgeSpots(resident.blockPosition(), workplace, observed == null ? resident : observed);
        destinations.sort(Comparator.comparingDouble(pos -> resident.distanceToSqr(Vec3.atBottomCenterOf(pos))));
        int paths = 0;
        for (var destination : destinations) {
            if (blocked(areas, destination) || !safeStandingSpot(level, resident, destination, observed)) continue;
            if (++paths > 12) break;
            var path = resident.getNavigation().createPath(destination, 0);
            if (path == null || !path.canReach() || !validPath(resident, path, areas)) continue;

            stop(resident);
            resident.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);
            if (resident.getNavigation().moveTo(path, Employment.WALK_SPEED)) {
                VISITS.put(resident, new Visit(destination, observed, workplace, path, level.getGameTime() + 140, false));
                return true;
            }
        }
        return false;
    }

    private static List<BlockPos> edgeSpots(BlockPos start, AABB area, Villager near) {
        int west = (int) area.minX, east = (int) area.maxX - 1;
        int north = (int) area.minZ, south = (int) area.maxZ - 1;
        int x = Math.clamp(near.getBlockX(), west, east);
        int z = Math.clamp(near.getBlockZ(), north, south);
        var spots = new ArrayList<BlockPos>();
        for (int distance = 1; distance <= 3; distance++) {
            for (int dy : new int[]{0, -1, 1}) {
                int y = start.getY() + dy;
                for (int row = Math.max(north,z-3); row <= Math.min(south,z+3); row++) {
                    spots.add(new BlockPos(west-distance,y,row));
                    spots.add(new BlockPos(east+distance,y,row));
                }
                for (int column = Math.max(west,x-3); column <= Math.min(east,x+3); column++) {
                    spots.add(new BlockPos(column,y,north-distance));
                    spots.add(new BlockPos(column,y,south+distance));
                }
            }
        }
        return spots;
    }

    private static boolean safeStandingSpot(ServerLevel level, Villager resident, BlockPos feet, Villager worker) {
        if (!level.hasChunkAt(feet) || !level.getWorldBorder().isWithinBounds(feet)
                || !level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)) return false;
        var center = Vec3.atBottomCenterOf(feet);
        if (!level.noCollision(resident, resident.getBoundingBox().move(center.subtract(resident.position())))
                || !level.getFluidState(feet).isEmpty() || !level.getFluidState(feet.above()).isEmpty()
                || level.getBlockState(feet).isBurning(level, feet) || level.getBlockState(feet.below()).isBurning(level, feet.below())
                || level.getBlockState(feet.below()).is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)
                || level.getBlockState(feet).is(net.minecraft.world.level.block.Blocks.POWDER_SNOW)
                || level.getBlockState(feet.below()).getBlock() instanceof net.minecraft.world.level.block.CampfireBlock) return false;
        if (worker == null) return true;
        for (var direction : Direction.Plane.HORIZONTAL) {
            var approach = feet.relative(direction);
            if (!level.hasChunkAt(approach) || entrance(level, approach) || entrance(level, approach.above())
                    || entrance(level, approach.below())) return false;
        }
        if (entrance(level, feet) || entrance(level, feet.above()) || entrance(level, feet.below())) return false;
        var workerRoute = worker.getNavigation().getPath();
        if (workerRoute != null && !workerRoute.isDone()) {
            for (int i = workerRoute.getNextNodeIndex(); i < workerRoute.getNodeCount(); i++) {
                if (feet.distSqr(workerRoute.getNode(i).asBlockPos()) <= 1) return false;
            }
        }
        return level.clip(new ClipContext(center.add(0,resident.getEyeHeight(),0), worker.getEyePosition(),
            ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, resident)).getType() == HitResult.Type.MISS;
    }

    private static boolean entrance(ServerLevel level, BlockPos pos) {
        var block = level.getBlockState(pos).getBlock();
        return block instanceof DoorBlock || block instanceof FenceGateBlock;
    }

    private static void stop(Villager resident) {
        resident.getNavigation().stop();
        resident.getMoveControl().setWantedPosition(resident.getX(),resident.getY(),resident.getZ(),0);
        resident.setSpeed(0);
        resident.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
        resident.getBrain().eraseMemory(MemoryModuleType.PATH);
    }
}
