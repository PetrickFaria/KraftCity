package br.com.kraftcity.employment;

import br.com.kraftcity.industry.FarmerLogistics;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.Vec3;

/** Owns movement only while a resident swims or finishes climbing onto a bank. */
public final class ResidentWaterEscape {
    private static final WeakHashMap<Villager, Escape> ESCAPES = new WeakHashMap<>();
    private static final Direction[] SIDES = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private static final int[] HEIGHTS = {0, 1, -1};
    private static final int[] BANK_HEIGHTS = {0, 1, -1, 2};
    private static final int NORMAL_SEARCH = 10;
    private static final int EXPANDED_SEARCH = 24;
    private static final double MAX_BANK_STEP = 1.5;

    private static final class Escape {
        final ArrayDeque<Vec3> waypoints = new ArrayDeque<>();
        long lastWet;
        long searchAt;
        long progressedAt;
        double closest = Double.POSITIVE_INFINITY;
        boolean expand;
    }

    private record Node(BlockPos cell, Vec3 feet, Node previous) {}

    private ResidentWaterEscape() {}

    public static boolean active(Villager resident) {
        return ESCAPES.containsKey(resident);
    }

    static void release(Villager worker) {
        ESCAPES.remove(worker);
    }

    static boolean tick(ServerLevel level, Villager resident) {
        boolean wet = resident.isInWater();
        var escape = ESCAPES.get(resident);
        if (!wet && escape == null) return false;
        long now = level.getGameTime();
        if (!resident.isAlive() || resident.isNoAi() || resident.isPassenger()
                || !wet && (resident.onGround() || now - escape.lastWet > 12)) {
            ESCAPES.remove(resident);
            return false;
        }
        if (escape == null) {
            var home = ResidenceData.get(level).owner(resident.getUUID());
            if ((home == null || !home.dimension.equals(level.dimension())) && !Employment.active(resident)) return false;
            escape = new Escape();
            ESCAPES.put(resident, escape);
            FarmerLogistics.stopRoute(resident);
            resident.stopUsingItem();
            if (resident.isSleeping()) resident.stopSleeping();
        }
        if (wet) escape.lastWet = now;

        boolean submerged = resident.isEyeInFluid(FluidTags.WATER);
        boolean rise = submerged && clear(level, resident, resident.position().add(0, .35, 0));
        if (rise) {
            escape.waypoints.clear();
            escape.searchAt = now;
            escape.closest = Double.POSITIVE_INFINITY;
        } else {
            steerToExit(level, resident, escape, now, submerged);
        }

        var target = escape.waypoints.peek();
        var motion = resident.getDeltaMovement();
        Vec3 forward = target == null ? Vec3.ZERO : new Vec3(target.x - resident.getX(), 0, target.z - resident.getZ());
        double horizontal = forward.horizontalDistance();
        if (horizontal > .12) forward = forward.scale(.12 / horizontal);
        double vertical = motion.y;
        if (wet) {
            double depth = resident.getFluidHeight(FluidTags.WATER);
            // Keep the normal fluid forces, collisions and air supply. Lift the feet for a bank step.
            if (target != null && target.y - resident.getY() > .08) {
                double lift = target.y - resident.getY() > 1 ? .52 : .25;
                vertical = Math.max(vertical, lift);
            }
            else if (rise) vertical = Math.max(vertical, .19);
            else if (!submerged && depth > .52 && clear(level, resident, resident.position().add(0, .12, 0))) {
                vertical = Math.max(vertical, .09);
            }
            if (rise || target != null && target.y > resident.getY() + .08) resident.getJumpControl().jump();
        }
        var steering = new Vec3(forward.x - motion.x, 0, forward.z - motion.z);
        double adjustment = steering.horizontalDistance();
        if (adjustment > .075) steering = steering.scale(.075 / adjustment);
        resident.setDeltaMovement(motion.x + steering.x, vertical, motion.z + steering.z);
        return true;
    }

    private static void steerToExit(ServerLevel level, Villager resident, Escape escape, long now, boolean submerged) {
        var position = resident.position();
        var target = escape.waypoints.peek();
        if (target != null) {
            var difference = target.subtract(position);
            if (escape.waypoints.size() > 1 && difference.horizontalDistanceSqr() < .10 && Math.abs(difference.y) < .65) {
                escape.waypoints.remove();
                escape.closest = Double.POSITIVE_INFINITY;
                target = escape.waypoints.peek();
            }
        }
        if (target != null) {
            double distance = target.distanceToSqr(position);
            if (distance + .025 < escape.closest) {
                escape.closest = distance;
                escape.progressedAt = now;
            }
            if (now - escape.progressedAt < 25 && edge(level, resident, position, target)) return;
            escape.waypoints.clear();
        }
        if (!resident.isInWater() || now < escape.searchAt) return;
        var route = findExit(level, resident, submerged, escape.expand ? EXPANDED_SEARCH : NORMAL_SEARCH);
        escape.waypoints.addAll(route);
        escape.searchAt = now + (route.isEmpty() && escape.expand ? 28 : 9);
        escape.expand = route.isEmpty() && !escape.expand;
        escape.closest = Double.POSITIVE_INFINITY;
        escape.progressedAt = now;
    }

    private static List<Vec3> findExit(ServerLevel level, Villager resident, boolean submerged, int radius) {
        var origin = resident.blockPosition();
        var queue = new ArrayDeque<Node>();
        var visited = new HashSet<BlockPos>();
        var directions = searchDirections(level, resident, origin);
        queue.add(new Node(origin, resident.position(), null));
        visited.add(origin);
        int budget = radius == NORMAL_SEARCH ? 180 : 480;
        while (!queue.isEmpty() && budget-- > 0) {
            var node = queue.remove();
            if (submerged && node.previous != null && clear(level, resident, node.feet.add(0, .75, 0))) return path(node);
            for (var side : directions) {
                var adjacent = node.cell.relative(side);
                // Feet near the surface can still round down into the water block.
                // The adjacent bank may be two cells up but within one physical step.
                for (int dy : BANK_HEIGHTS) {
                    var cell = adjacent.above(dy);
                    if (!level.hasChunkAt(cell) || level.isOutsideBuildHeight(cell)) continue;
                    var landing = bank(level, resident, cell);
                    if (landing != null && landing.y - node.feet.y <= MAX_BANK_STEP && node.feet.y - landing.y <= .75
                            && edge(level, resident, node.feet, landing)) return path(new Node(cell, landing, node));
                }
                for (int dy : HEIGHTS) {
                    var cell = adjacent.above(dy);
                    if (origin.distManhattan(cell) > radius || visited.contains(cell) || !level.hasChunkAt(cell)
                            || !level.getFluidState(cell).is(FluidTags.WATER)) continue;
                    double surface = cell.getY() + level.getFluidState(cell).getHeight(level, cell);
                    double y = submerged ? node.feet.y : surface - .36;
                    if (Math.abs(y - node.feet.y) > .6 || y < cell.getY() - .5 || y >= surface) continue;
                    var feet = new Vec3(cell.getX()+.5, y, cell.getZ()+.5);
                    if (edge(level, resident, node.feet, feet) && visited.add(cell)) {
                        queue.add(new Node(cell, feet, node));
                    }
                }
            }
        }
        return List.of();
    }

    private static Direction[] searchDirections(ServerLevel level, Villager resident, BlockPos origin) {
        var station = EmploymentData.get(level).assigned(resident.getUUID());
        if (station == null || station.profession != Profession.AQUARIST) return SIDES;
        var home = ResidenceData.get(level).owner(resident.getUUID());
        if (home == null || !home.dimension.equals(level.dimension())) return SIDES;
        int dx = home.pos.getX() - origin.getX();
        int dz = home.pos.getZ() - origin.getZ();
        if (dx == 0 && dz == 0) return SIDES;
        // Prefer the near shore that leads home when there are equally short exits.
        var direction = Direction.getApproximateNearest(dx, 0, dz);
        return new Direction[]{direction, direction.getClockWise(), direction.getCounterClockWise(), direction.getOpposite()};
    }

    private static List<Vec3> path(Node end) {
        var result = new ArrayDeque<Vec3>();
        for (var node = end; node.previous != null; node = node.previous) result.addFirst(node.feet);
        return List.copyOf(result);
    }

    private static Vec3 bank(ServerLevel level, Villager resident, BlockPos cell) {
        var state = level.getBlockState(cell);
        var support = level.getBlockState(cell.below());
        if (!state.getFluidState().isEmpty() || !level.getFluidState(cell.above()).isEmpty()
                || unsafe(level, cell) || unsafe(level, cell.below())
                || support.getCollisionShape(level, cell.below()).isEmpty()) return null;
        double y = WalkNodeEvaluator.getFloorLevel(level, cell);
        var feet = new Vec3(cell.getX()+.5, y, cell.getZ()+.5);
        return clear(level, resident, feet) ? feet : null;
    }

    private static boolean unsafe(ServerLevel level, BlockPos cell) {
        var state = level.getBlockState(cell);
        return state.is(BlockTags.FENCES) || state.is(BlockTags.WALLS)
                || state.getBlock() instanceof FenceGateBlock && !state.getValue(FenceGateBlock.OPEN)
                || state.isBurning(level, cell) || state.is(Blocks.CACTUS) || state.is(Blocks.POWDER_SNOW)
                || state.is(Blocks.SWEET_BERRY_BUSH) || state.getFluidState().is(FluidTags.LAVA);
    }

    private static boolean edge(ServerLevel level, Villager resident, Vec3 from, Vec3 to) {
        var up = new Vec3(from.x, Math.max(from.y, to.y), from.z);
        var across = new Vec3(to.x, up.y, to.z);
        return clear(level, resident, up) && clear(level, resident, up.lerp(across, .5))
                && clear(level, resident, across) && clear(level, resident, to);
    }

    private static boolean clear(ServerLevel level, Villager resident, Vec3 feet) {
        var cell = BlockPos.containing(feet);
        return level.hasChunkAt(cell) && level.getWorldBorder().isWithinBounds(cell)
                && !level.getFluidState(cell).is(FluidTags.LAVA)
                && !level.getBlockCollisions(resident, resident.getBoundingBox().move(feet.subtract(resident.position()))
                        .deflate(.01)).iterator().hasNext();
    }
}
