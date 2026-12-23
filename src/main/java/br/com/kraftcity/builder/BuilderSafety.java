package br.com.kraftcity.builder;

import br.com.kraftcity.commerce.BakerWork;
import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.ResidentWaterEscape;
import br.com.kraftcity.industry.FarmerLogistics;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;

/** Runtime restrictions derived from the jobs saved by BuilderData. */
public final class BuilderSafety {
    static final String EVACUATION_STATUS = "Aguardando saída segura dos residentes.";
    private record Index(long tick, List<AABB> areas, Map<Long, List<AABB>> chunks) {}
    private static final Map<ServerLevel, Index> INDEX = new WeakHashMap<>();
    private record Exit(Path path, Vec3 checkpoint, long retry, BlockPos avoid) {}
    private static final Map<Villager, Exit> EXITS = new WeakHashMap<>();

    private BuilderSafety() {}

    static void invalidate() { INDEX.clear(); }
    static void stop() { INDEX.clear(); EXITS.clear(); }

    static AABB area(BuilderData.Job job, Blueprint blueprint) {
        if (job.safetyArea == null)
            job.safetyArea = new AABB(net.minecraft.world.phys.Vec3.atLowerCornerOf(job.origin), net.minecraft.world.phys.Vec3.atLowerCornerOf(job.origin.offset(blueprint.transformedSize(job.rotation))));
        return job.safetyArea;
    }

    private static Index index(ServerLevel level) {
        var previous = INDEX.get(level);
        long now = level.getGameTime();
        if (previous != null && previous.tick == now) return previous;
        var data = BuilderData.get(level);
        var areas = new ArrayList<AABB>();
        for (var job : data.jobs.values()) {
            if (job.verified || job.cancelled || !job.dimension.equals(level.dimension())) continue;
            var paper = data.papers.get(job.paper);
            var blueprint = paper == null ? null : data.blueprint(paper);
            if (blueprint != null) areas.add(area(job, blueprint));
        }
        Map<Long, List<AABB>> chunks = previous != null && previous.areas.equals(areas)
            ? previous.chunks : indexChunks(areas);
        var index = new Index(now, List.copyOf(areas), chunks);
        INDEX.put(level, index);
        return index;
    }

    private static Map<Long, List<AABB>> indexChunks(List<AABB> areas) {
        var chunks = new HashMap<Long, List<AABB>>();
        for (var area : areas) {
            for (int x = chunk(area.minX); x <= chunk(Math.nextDown(area.maxX)); x++) {
                for (int z = chunk(area.minZ); z <= chunk(Math.nextDown(area.maxZ)); z++) {
                    chunks.computeIfAbsent(ChunkPos.asLong(x,z), ignored -> new ArrayList<>()).add(area);
                }
            }
        }
        return chunks;
    }

    private static int chunk(double coordinate) { return Mth.floor(coordinate) >> 4; }

    public static boolean hasProtectedSites(ServerLevel level) { return !index(level).areas.isEmpty(); }

    private static List<AABB> nearby(ServerLevel level, AABB region) {
        var index = index(level);
        if (index.areas.isEmpty()) return List.of();
        int x1 = chunk(region.minX), x2 = chunk(region.maxX);
        int z1 = chunk(region.minZ), z2 = chunk(region.maxZ);
        if ((long)(x2 - x1 + 1) * (z2 - z1 + 1) > index.chunks.size())
            return index.areas.stream().filter(region::intersects).toList();
        if (x1 == x2 && z1 == z2)
            return index.chunks.getOrDefault(ChunkPos.asLong(x1,z1), List.of()).stream()
                .filter(region::intersects).toList();
        var candidates = new LinkedHashSet<AABB>();
        for (int x=x1; x<=x2; x++) for (int z=z1; z<=z2; z++)
            candidates.addAll(index.chunks.getOrDefault(ChunkPos.asLong(x,z), List.of()));
        return candidates.stream().filter(region::intersects).toList();
    }

    private static boolean resident(ServerLevel level, Villager villager) {
        return villager.isAlive() && ResidenceData.get(level).owner(villager.getUUID()) != null;
    }

    public static boolean evacuating(Villager villager) {
        return villager.level() instanceof ServerLevel level
            && !nearby(level, villager.getBoundingBox()).isEmpty() && resident(level, villager);
    }

    /** Expand the structure by the resident's body so path nodes represent safe foot positions. */
    public static List<AABB> routingAreas(ServerLevel level, Villager villager, AABB search) {
        var areas = nearby(level, search);
        if (areas.isEmpty() || !resident(level, villager)) return List.of();
        double half = villager.getBbWidth() / 2.0 - .001;
        double height = villager.getBbHeight() - .001;
        return areas.stream().map(a -> new AABB(a.minX-half,a.minY-height,a.minZ-half,
            a.maxX+half,a.maxY,a.maxZ+half)).toList();
    }

    /** Additional shapes for the vanilla movement and step solver. Occupants can leave. */
    public static List<net.minecraft.world.phys.shapes.VoxelShape> movementBarriers(ServerLevel level,
                                                                                  Villager villager, AABB sweep) {
        var body = villager.getBoundingBox();
        var areas = nearby(level, sweep.expandTowards(0,villager.maxUpStep(),0));
        if (areas.isEmpty() || !resident(level, villager)) return List.of();
        return areas.stream().filter(a -> !a.intersects(body)).map(Shapes::create).toList();
    }

    static boolean occupied(ServerLevel level, AABB area) {
        return !level.getEntitiesOfClass(Villager.class, area, v -> resident(level, v)).isEmpty();
    }

    static boolean evacuate(ServerLevel level, AABB area) {
        var occupants = level.getEntitiesOfClass(Villager.class, area, v -> resident(level, v));
        if (occupants.isEmpty()) return false;
        var reserved = new LinkedHashSet<BlockPos>();
        for (var resident : occupants) findExit(level, resident, area, reserved);
        return true;
    }

    private static void findExit(ServerLevel level, Villager resident, AABB area, Set<BlockPos> reserved) {
        if (resident.isNoAi() || resident.isPassenger() || ResidentWaterEscape.active(resident)) return;
        long now = level.getGameTime();
        var last = EXITS.get(resident);
        var navigation = resident.getNavigation();
        var current = navigation.getPath();
        boolean hasExit = current != null && current.canReach() && !area.intersects(resident.getBoundingBox()
                .move(Vec3.atBottomCenterOf(current.getTarget()).subtract(resident.position())));
        boolean sharedExit = hasExit && reserved.contains(current.getTarget());
        if (last != null && now < last.retry && !sharedExit) {
            if (hasExit) reserved.add(current.getTarget());
            return;
        }
        BlockPos avoid = last == null ? null : last.avoid;
        if (hasExit && !sharedExit) {
            boolean progressing = last == null || last.path != current
                || resident.position().distanceToSqr(last.checkpoint) > .09;
            if (progressing) {
                if (!current.isDone()) {
                    reserved.add(current.getTarget());
                    EXITS.put(resident,new Exit(current,resident.position(),now+30,null));
                    return;
                }
                // Vanilla can finish a route up to half a block early while the body still overlaps.
                var center = BuilderAccess.standingAt(level,resident,current.getTarget());
                if (center != null && resident.distanceToSqr(center) < 1) {
                    reserved.add(current.getTarget());
                    resident.getMoveControl().setWantedPosition(center.x,center.y,center.z,Employment.WALK_SPEED);
                    EXITS.put(resident,new Exit(current,resident.position(),now+20,null));
                    return;
                }
            }
            avoid = current.getTarget();
        }
        if (resident.isSleeping()) resident.stopSleeping();
        FarmerLogistics.stopRoute(resident);
        for (int clearance : new int[]{2,1}) {
            var exits = exits(level,resident,resident.blockPosition(),area,clearance);
            exits.removeAll(reserved);
            if (exits.isEmpty()) continue;
            if (exits.size()>1) exits.remove(avoid);
            var path = BakerWork.withLongPathSearch(resident, () -> navigation.createPath(exits,0));
            if (path != null && path.canReach() && navigation.moveTo(path,Employment.WALK_SPEED)) {
                reserved.add(path.getTarget());
                EXITS.put(resident,new Exit(path,resident.position(),now+30,avoid));
                return;
            }
        }
        EXITS.put(resident,new Exit(null,resident.position(),now+20,null));
    }

    private static LinkedHashSet<BlockPos> exits(ServerLevel level, Villager resident, BlockPos from,
                                               AABB area, int clearance) {
        int west=(int)area.minX, east=(int)area.maxX-1, north=(int)area.minZ, south=(int)area.maxZ-1;
        int nearX=Math.clamp(from.getX(),west,east), nearZ=Math.clamp(from.getZ(),north,south);
        var destinations = new LinkedHashSet<BlockPos>();
        for (int y : new int[]{from.getY(),from.getY()-1,from.getY()+1,from.getY()-2,from.getY()+2,(int)area.minY}) {
            for (int x : samples(west,east,nearX)) {
                addExit(level,resident,destinations,new BlockPos(x,y,north-clearance));
                addExit(level,resident,destinations,new BlockPos(x,y,south+clearance));
            }
            for (int z : samples(north,south,nearZ)) {
                addExit(level,resident,destinations,new BlockPos(west-clearance,y,z));
                addExit(level,resident,destinations,new BlockPos(east+clearance,y,z));
            }
        }
        return destinations;
    }

    private static List<Integer> samples(int min, int max, int near) {
        var values = new LinkedHashSet<Integer>();
        for (int delta = -3; delta <= 3; delta++) values.add(Math.clamp(near+delta,min,max));
        for (int value = min; value <= max; value += 8) values.add(value);
        values.add(max);
        return List.copyOf(values);
    }

    private static void addExit(ServerLevel level, Villager resident, LinkedHashSet<BlockPos> exits, BlockPos pos) {
        var feet = BuilderAccess.standingAt(level, resident, pos);
        if (feet == null) return;
        var body = resident.getBoundingBox().move(feet.subtract(resident.position()));
        if (nearby(level,body).isEmpty() && level.getEntities(resident,body,
                entity -> entity.isAlive() && entity.isPickable()).isEmpty()) exits.add(pos);
    }
}
