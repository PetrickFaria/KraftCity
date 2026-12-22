package br.com.kraftcity.builder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class EngineerSelection {
    public static final int DEFAULT_DISTANCE = 6;
    public static final int MAX_AIR_DISTANCE = 64;
    public static final int REACH = 128;

    public record Bounds(BlockPos min, BlockPos max) {
        public BlockPos size() { return max.subtract(min).offset(1, 1, 1); }

        public long volume() {
            var size = size();
            return (long) size.getX() * size.getY() * size.getZ();
        }

        public AABB box() { return new AABB(net.minecraft.world.phys.Vec3.atLowerCornerOf(min), net.minecraft.world.phys.Vec3.atLowerCornerOf(max.offset(1, 1, 1))); }

        public Bounds moveFace(Direction face, int steps) {
            if (face.getAxisDirection() == Direction.AxisDirection.NEGATIVE)
                return new Bounds(min.relative(face, steps), max);
            return new Bounds(min, max.relative(face, steps));
        }

        public Direction aimedFace(Vec3 eye, Vec3 look) {
            var box = box();
            Direction best = null;
            double closest = REACH + 1.0E-6;
            for (Direction face : Direction.values()) {
                var axis = face.getAxis();
                double component = axis.choose(look.x, look.y, look.z);
                if (Math.abs(component) < 1.0E-8) continue;
                double plane = face.getAxisDirection() == Direction.AxisDirection.NEGATIVE
                    ? box.min(axis) : box.max(axis);
                double distance = (plane - axis.choose(eye.x, eye.y, eye.z)) / component;
                if (distance <= 1.0E-6 || distance >= closest) continue;
                Vec3 hit = eye.add(look.scale(distance));
                if (hit.x >= box.minX - 1.0E-6 && hit.x <= box.maxX + 1.0E-6
                        && hit.y >= box.minY - 1.0E-6 && hit.y <= box.maxY + 1.0E-6
                        && hit.z >= box.minZ - 1.0E-6 && hit.z <= box.maxZ + 1.0E-6) {
                    closest = distance;
                    best = face;
                }
            }
            return best;
        }
    }

    public static Bounds between(BlockPos a, BlockPos b) {
        return new Bounds(
            new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ())),
            new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ())));
    }

    public static int distance(int value) { return Math.clamp(value, 1, MAX_AIR_DISTANCE); }

    public static BlockPos inAir(Vec3 eye, Vec3 look, int distance) {
        return BlockPos.containing(eye.add(look.scale(distance)));
    }

    public static String geometryError(Level level, Bounds bounds, Vec3 player) {
        var size = bounds.size();
        if (size.getX() < 1 || size.getY() < 1 || size.getZ() < 1)
            return "A seleção precisa ter pelo menos um bloco em cada eixo.";
        int edge = BuilderModule.MAX_EDGE.get();
        int volume = BuilderModule.MAX_VOLUME.get();
        if (size.getX() > edge || size.getY() > edge || size.getZ() > edge || bounds.volume() > volume)
            return "Limite de " + edge + " blocos por eixo e " + volume + " posições por seleção.";
        if (level.isOutsideBuildHeight(bounds.min()) || level.isOutsideBuildHeight(bounds.max())
                || !level.getWorldBorder().isWithinBounds(bounds.min()) || !level.getWorldBorder().isWithinBounds(bounds.max()))
            return "A seleção ultrapassa os limites do mundo.";
        var min = Vec3.atCenterOf(bounds.min());
        var max = Vec3.atCenterOf(bounds.max());
        double dx = Math.max(Math.abs(min.x - player.x), Math.abs(max.x - player.x));
        double dy = Math.max(Math.abs(min.y - player.y), Math.abs(max.y - player.y));
        double dz = Math.max(Math.abs(min.z - player.z), Math.abs(max.z - player.z));
        if (dx * dx + dy * dy + dz * dz > REACH * REACH)
            return "Aproxime-se dos cantos da seleção.";
        return "";
    }

    private EngineerSelection() {}
}
