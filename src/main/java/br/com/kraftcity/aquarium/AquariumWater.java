package br.com.kraftcity.aquarium;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class AquariumWater {
    static final int SURFACE_HEIGHT = 25;
    static final double FLOAT_AMPLITUDE = .06;
    private static final int SHORE_REACH = 25;

    record Tank(BlockPos post, Map<BlockPos, Vec3> cells, Map<BlockPos, Vec3> surfaces, Map<BlockPos, Vec3> entries) {
        Vec3 bottom() {
            return cells.get(post.above());
        }

        List<Vec3> route(ServerLevel level, Villager worker, boolean surface) {
            var position = worker.position();
            if (!inWater(level, position)) {
                return entries.values().stream().filter(point -> point.distanceToSqr(position) < 2.8
                                && entryPassage(level, worker, position, point))
                        .min(Comparator.comparingDouble(point -> point.distanceToSqr(position)))
                        .map(point -> List.of(new Vec3(point.x, position.y, point.z), point)).orElse(List.of());
            }
            var start = cells.entrySet().stream()
                    .filter(cell -> cell.getValue().distanceToSqr(position) < 2.3
                            && passage(level, worker, position, cell.getValue(), false))
                    .min(Comparator.comparingDouble(cell -> cell.getValue().distanceToSqr(position)))
                    .map(Map.Entry::getKey).orElse(null);
            if (start == null) return List.of();
            var previous = new HashMap<BlockPos, BlockPos>();
            var open = new ArrayDeque<BlockPos>();
            open.add(start);
            previous.put(start, null);
            while (!open.isEmpty()) {
                var cell = open.removeFirst();
                if (surface ? surfaces.containsKey(cell) : cell.equals(post.above())) {
                    var result = new ArrayDeque<Vec3>();
                    if (surface) result.add(surfaces.get(cell));
                    for (var node = cell; node != null; node = previous.get(node)) result.addFirst(cells.get(node));
                    return List.copyOf(result);
                }
                for (var direction : Direction.values()) {
                    var next = cell.relative(direction);
                    Vec3 target = cells.get(next);
                    if (target != null && !previous.containsKey(next)
                            && passage(level, worker, cells.get(cell), target, true)) {
                        previous.put(next, cell);
                        open.addLast(next);
                    }
                }
            }
            return List.of();
        }

        List<BlockPos> banks(ServerLevel level, Villager worker) {
            var banks = new ArrayList<BlockPos>();
            for (var entry : entries.entrySet()) {
                for (var direction : Direction.Plane.HORIZONTAL) {
                    var bank = entry.getKey().relative(direction);
                    addBank(level, worker, banks, bank, entry.getValue());
                    addBank(level, worker, banks, bank.above(), entry.getValue());
                }
            }
            return banks;
        }

        private void addBank(ServerLevel level, Villager worker, List<BlockPos> banks, BlockPos bank, Vec3 entry) {
            var feet = Vec3.atBottomCenterOf(bank);
            if (loaded(level, bank) && level.getFluidState(bank).isEmpty()
                    && level.getBlockState(bank.below()).isFaceSturdy(level, bank.below(), Direction.UP)
                    && clear(level, worker, feet) && entryPassage(level, worker, feet, entry)) banks.add(bank);
        }
    }

    static Tank scan(ServerLevel level, Villager worker, BlockPos post) {
        return scan(level, worker, post, true);
    }

    static Tank scan(ServerLevel level, Villager worker, BlockPos post, boolean findShore) {
        var cells = new LinkedHashMap<BlockPos, Vec3>();
        var surfaces = new LinkedHashMap<BlockPos, Vec3>();
        var bottom = post.above();
        Vec3 center = feet(bottom);
        if (!inWater(level, center) || !inWater(level, center.add(0, worker.getEyeHeight(), 0))
                || !clear(level, worker, center)) return null;

        // Explore only the connected 3×3 column, including collision space at every water step.
        cells.put(bottom, center);
        var open = new ArrayDeque<BlockPos>();
        open.add(bottom);
        while (!open.isEmpty()) {
            var cell = open.removeFirst();
            for (var direction : Direction.values()) {
                var next = cell.relative(direction);
                int height = next.getY() - post.getY();
                if (height < 1 || height > SURFACE_HEIGHT || Math.abs(next.getX() - post.getX()) > 1
                        || Math.abs(next.getZ() - post.getZ()) > 1 || cells.containsKey(next) || !wet(level, next)) continue;
                var target = feet(next);
                if (!passage(level, worker, cells.get(cell), target, true)) continue;
                cells.put(next, target);
                open.addLast(next);
            }
        }
        long columns = cells.keySet().stream().filter(cell -> cell.getY() <= post.getY() + 3)
                .map(cell -> cell.atY(0)).distinct().count();
        if (columns < 3) return null;
        for (var entry : cells.entrySet()) {
            var point = surface(level, worker, entry.getKey(), entry.getValue(), true);
            if (point != null) surfaces.put(entry.getKey(), point);
        }
        if (!findShore) return new Tank(post, cells, surfaces, surfaces);
        // The swim between the shore and the work column uses connected surface cells only.
        var entries = new LinkedHashMap<>(surfaces);
        open.addAll(surfaces.keySet());
        while (!open.isEmpty()) {
            var cell = open.removeFirst();
            for (var direction : Direction.Plane.HORIZONTAL) {
                var next = cell.relative(direction);
                if (Math.abs(next.getX() - post.getX()) > SHORE_REACH || Math.abs(next.getZ() - post.getZ()) > SHORE_REACH
                        || entries.containsKey(next) || !wet(level, next)) continue;
                var nextFeet = feet(next);
                var point = surface(level, worker, next, nextFeet, false);
                if (point == null || !passage(level, worker, cells.get(cell), nextFeet, true)) continue;
                cells.putIfAbsent(next, nextFeet);
                entries.put(next, point);
                open.addLast(next);
            }
        }
        return new Tank(post, cells, surfaces, entries);
    }

    private static Vec3 surface(ServerLevel level, Villager worker, BlockPos cell, Vec3 feet, boolean resting) {
        if (!loaded(level, cell.above()) || wet(level, cell.above())) return null;
        double height = level.getFluidState(cell).getHeight(level, cell);
        double offset = resting ? height - worker.getBbHeight() * .5 : Math.max(.03, height - .30);
        var floating = Vec3.atBottomCenterOf(cell).add(0, offset, 0);
        if (resting) {
            var trough = floating.add(0, -FLOAT_AMPLITUDE, 0);
            var crest = floating.add(0, FLOAT_AMPLITUDE, 0);
            if (!passage(level, worker, floating, trough, true)
                    || !passage(level, worker, floating, crest, true)) return null;
        }
        var eyes = BlockPos.containing(floating.add(0, worker.getEyeHeight() - (resting ? FLOAT_AMPLITUDE : 0), 0));
        return loaded(level, eyes) && level.getFluidState(eyes).isEmpty()
                && passage(level, worker, feet, floating, true) ? floating : null;
    }

    static Vec3 birthSite(ServerLevel level, Entity animal, BlockPos post, BlockPos origin) {
        // A connected tank may extend beyond the work cube. Check nearby water around the parents too.
        var candidates = new ArrayList<BlockPos>();
        if (origin != null) {
            for (var cell : BlockPos.betweenClosed(origin.offset(-2, -1, -2), origin.offset(2, 1, 2)))
                candidates.add(cell.immutable());
            candidates.sort(Comparator.comparingDouble(cell -> cell.distSqr(origin)));
        }
        for (var cell : BlockPos.betweenClosed(post.offset(-1, 1, -1), post.offset(1, 3, 1)))
            candidates.add(cell.immutable());
        for (var cell : candidates) {
            if (!AquariumAnimals.contains(post, cell) || !wet(level, cell)) continue;
            var target = Vec3.atBottomCenterOf(cell).add(0, .12, 0);
            AABB box = animal.getBoundingBox().move(target.subtract(animal.position())).deflate(.01);
            if (!clear(level, animal, target) || !inWater(level, new Vec3(target.x, box.maxY - .05, target.z))
                    || !level.getEntities(animal, box.inflate(.06), Entity::isAlive).isEmpty()) continue;
            return target;
        }
        return null;
    }

    static boolean wet(ServerLevel level, BlockPos pos) {
        return loaded(level, pos) && level.getFluidState(pos).is(FluidTags.WATER);
    }

    static boolean inWater(ServerLevel level, Vec3 point) {
        var pos = BlockPos.containing(point);
        return wet(level, pos) && point.y < pos.getY() + level.getFluidState(pos).getHeight(level, pos);
    }

    static boolean loaded(ServerLevel level, BlockPos pos) {
        return !level.isOutsideBuildHeight(pos) && level.hasChunkAt(pos) && level.getWorldBorder().isWithinBounds(pos);
    }

    static boolean passage(ServerLevel level, Entity entity, Vec3 from, Vec3 to, boolean waterOnly) {
        for (int sample = 1; sample <= 4; sample++) {
            var point = from.lerp(to, sample / 4.0);
            if (!clear(level, entity, point) || waterOnly && !inWater(level, point)) return false;
        }
        return true;
    }

    private static boolean entryPassage(ServerLevel level, Villager worker, Vec3 bank, Vec3 surface) {
        var ledge = new Vec3(surface.x, bank.y, surface.z);
        return passage(level, worker, bank, ledge, false) && passage(level, worker, ledge, surface, false);
    }

    static boolean clear(ServerLevel level, Entity entity, Vec3 feet) {
        var cell = BlockPos.containing(feet);
        return loaded(level, cell) && !level.getFluidState(cell).is(FluidTags.LAVA)
                && !level.getBlockCollisions(entity, entity.getBoundingBox().move(feet.subtract(entity.position()))
                        .deflate(.012)).iterator().hasNext();
    }

    private static Vec3 feet(BlockPos cell) {
        return Vec3.atBottomCenterOf(cell).add(0, .03, 0);
    }

    private AquariumWater() {}
}
