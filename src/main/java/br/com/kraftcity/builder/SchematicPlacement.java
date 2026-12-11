package br.com.kraftcity.builder;

import br.com.kraftcity.builder.BuilderPlanning.Placement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class SchematicPlacement {
    public enum Mode {
        DEPLOY("Posicionar"), HORIZONTAL("Mover X/Z"), VERTICAL("Mover Y"), ROTATE("Girar"), MIRROR("Espelhar");

        public final String label;
        Mode(String label) { this.label = label; }

        public Mode cycle(int steps) { return values()[Math.floorMod(ordinal() + steps, values().length)]; }
    }

    public static final int RANGE_SQUARED = 128 * 128;

    public static BlockPos extent(BlockPos size, int rotation) {
        return rotation % 2 == 0 ? size : new BlockPos(size.getZ(), size.getY(), size.getX());
    }

    private static BlockPos centerOffset(BlockPos extent) {
        return new BlockPos((extent.getX() - 1) / 2, 0, (extent.getZ() - 1) / 2);
    }

    public static Placement centered(BlockPos base, BlockPos size, int rotation, int mirror) {
        return new Placement(base.subtract(centerOffset(extent(size, rotation))), rotation, mirror);
    }

    public static Direction aimedFace(Placement placement, BlockPos size, Vec3 eye, Vec3 direction) {
        var bounds = new EngineerSelection.Bounds(placement.origin(),
            placement.origin().offset(extent(size, placement.rotation())).offset(-1, -1, -1));
        return bounds.aimedFace(eye, direction);
    }

    public static Placement adjust(Placement before, BlockPos size, Mode mode, Direction face, int steps) {
        var origin = before.origin();
        int rotation = before.rotation();
        int mirror = before.mirror();
        switch (mode) {
            case HORIZONTAL -> {
                if (face != null && face.getAxis().isHorizontal()) origin = origin.relative(face, steps);
            }
            case VERTICAL -> origin = origin.above(steps);
            case ROTATE -> {
                if (face != null) {
                    var center = origin.offset(centerOffset(extent(size, rotation)));
                    return centered(center, size, Math.floorMod(rotation + steps, 4), mirror);
                }
            }
            case MIRROR -> {
                if (face != null && face.getAxis().isHorizontal() && steps % 2 != 0) {
                    int axis = face.getAxis() == Direction.Axis.X ? 1 : 2;
                    mirror = mirror == axis ? 0 : axis;
                }
            }
            case DEPLOY -> { }
        }
        return new Placement(origin, rotation, mirror);
    }

    public static String positionError(Level level, Placement placement, BlockPos size, BlockPos player) {
        var origin = placement.origin();
        var max = origin.offset(extent(size, placement.rotation())).offset(-1, -1, -1);
        if (origin.distSqr(player) > RANGE_SQUARED) return "A origem precisa estar a até 128 blocos do jogador.";
        if (level.isOutsideBuildHeight(origin) || level.isOutsideBuildHeight(max)
                || !level.getWorldBorder().isWithinBounds(origin) || !level.getWorldBorder().isWithinBounds(max))
            return "A projeção ultrapassa os limites do mundo.";
        return "";
    }

    private SchematicPlacement() {}
}
