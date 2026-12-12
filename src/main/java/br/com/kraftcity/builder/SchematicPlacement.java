package br.com.kraftcity.builder;

import br.com.kraftcity.builder.BuilderPlanning.Placement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class SchematicPlacement {
    public enum Mode {
        VERTICAL("Alterar para cima ou baixo"), FORWARD("Frente ou trás"), SIDEWAYS("Direita ou esquerda"),
        ROTATE("Girar para os lados"), MIRROR("Inverter");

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

    public static Direction orient(Direction direction, int rotation, int mirror) {
        if (mirror == 1 && direction.getAxis() == Direction.Axis.X
                || mirror == 2 && direction.getAxis() == Direction.Axis.Z) direction = direction.getOpposite();
        for (int turn=0; turn<rotation; turn++) direction=direction.getClockWise();
        return direction;
    }

    static Direction localFront(Direction reference, Placement placement) {
        return unorient(reference.getOpposite(),placement.rotation(),placement.mirror());
    }

    static Direction unorient(Direction front,int rotation,int mirror) {
        for (int turn=0; turn<rotation; turn++) front=front.getCounterClockWise();
        return orient(front,0,mirror);
    }

    static Direction frontToward(Placement placement,BlockPos size,Vec3 viewer,Direction fallback) {
        var extent=extent(size,placement.rotation());
        double x=(viewer.x-placement.origin().getX()-extent.getX()/2.0)/extent.getX();
        double z=(viewer.z-placement.origin().getZ()-extent.getZ()/2.0)/extent.getZ();
        if (Math.abs(x)<=.5&&Math.abs(z)<=.5) return fallback;
        if (Math.abs(x)>Math.abs(z)) return x>0?Direction.EAST:Direction.WEST;
        return z>0?Direction.SOUTH:Direction.NORTH;
    }

    public static Placement adjust(Placement before, BlockPos size, Mode mode, Direction reference,
                                   Direction localFront, int steps) {
        var origin=before.origin();
        int rotation=before.rotation(), mirror=before.mirror();
        switch (mode) {
            case VERTICAL -> origin=origin.above(steps);
            case FORWARD -> origin=origin.relative(reference,steps);
            case SIDEWAYS -> origin=origin.relative(reference.getClockWise(),steps);
            case ROTATE -> {
                var pivot=origin.offset(centerOffset(extent(size,rotation)));
                return centered(pivot,size,Math.floorMod(rotation+Math.abs(steps),4),mirror);
            }
            case MIRROR -> {
                if (steps%2!=0) {
                    int sideAxis=localFront.getAxis()==Direction.Axis.Z?1:2;
                    if(mirror!=0&&mirror!=sideAxis){
                        rotation=(rotation+2)%4;
                        mirror=0;
                    }else mirror=mirror==sideAxis?0:sideAxis;
                }
            }
        }
        return new Placement(origin,rotation,mirror);
    }

    /** Serpentine row index as viewed from the chosen facade. */
    static int rowOrder(BlockPos offset,BlockPos extent,Direction front) {
        var left=front.getClockWise();
        int width=left.getAxis()==Direction.Axis.X?extent.getX():extent.getZ();
        int depth=front.getAxis()==Direction.Axis.X?extent.getX():extent.getZ();
        int row=distanceFromFace(offset,extent,front);
        int column=distanceFromFace(offset,extent,left);
        return (offset.getY()*depth+row)*width+(row%2==0?column:width-1-column);
    }

    private static int distanceFromFace(BlockPos offset,BlockPos extent,Direction side) {
        return switch(side){
            case NORTH -> offset.getZ();
            case SOUTH -> extent.getZ()-1-offset.getZ();
            case WEST -> offset.getX();
            case EAST -> extent.getX()-1-offset.getX();
            default -> throw new IllegalArgumentException("Horizontal facade required");
        };
    }

    public static Vec3 labelCenter(BlockPos origin,BlockPos extent,int height,Direction front) {
        double distance=(front.getAxis()==Direction.Axis.X?extent.getX():extent.getZ())/2.0+.65;
        return new Vec3(origin.getX()+extent.getX()/2.0+distance*front.getStepX(),
                origin.getY()+height+.65,origin.getZ()+extent.getZ()/2.0+distance*front.getStepZ());
    }

    public static int percent(int done,int total,boolean verified) {
        if(verified&&total>0&&done>=total)return 100;
        return Math.min(99,(int)(Math.max(0,done)*100L/Math.max(1,total)));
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
