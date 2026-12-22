package br.com.kraftcity.builder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraftforge.gametest.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestNamespace;
import net.minecraftforge.gametest.GameTestDontPrefix;

@GameTestNamespace("residenciasaldeoes")
@GameTestDontPrefix
public final class EngineerGameTests {
    private static void check(boolean condition, String message) {
        if (!condition) throw new GameTestAssertException(net.minecraft.network.chat.Component.literal(message), 0);
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/builder_engineer")
    public static void reversed_corners_include_the_two_endpoint_blocks(GameTestHelper h) {
        var a = new BlockPos(-14, 22, 9);
        var b = new BlockPos(-17, 21, 11);
        var bounds = EngineerSelection.between(a, b);
        check(bounds.equals(EngineerSelection.between(b, a)), "Corner order changed the selection");
        check(bounds.size().equals(new BlockPos(4, 2, 3)) && bounds.volume() == 24, "Inclusive bounds are incorrect");
        check(bounds.box().contains(Vec3.atCenterOf(a)) && bounds.box().contains(Vec3.atCenterOf(b)), "An endpoint was excluded");
        check(EngineerSelection.between(a, a).volume() == 1, "A single selected block must be valid");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/builder_engineer")
    public static void ray_picks_each_face_and_changes_only_that_side(GameTestHelper h) {
        var bounds = EngineerSelection.between(BlockPos.ZERO, new BlockPos(2, 2, 2));
        var center = bounds.box().getCenter();
        for (var face : Direction.values()) {
            var normal = Vec3.atLowerCornerOf(face.getUnitVec3i());
            check(bounds.aimedFace(center.add(normal.scale(5)), normal.reverse()) == face, "Wrong exterior face " + face);
            check(bounds.aimedFace(center, normal) == face, "Wrong interior exit " + face);
            var larger = bounds.moveFace(face, 1);
            check(larger.volume() == 36 && larger.moveFace(face, -1).equals(bounds), "Face did not move exactly one block");
            if (face.getAxisDirection() == Direction.AxisDirection.NEGATIVE) {
                check(larger.min().equals(bounds.min().relative(face)) && larger.max().equals(bounds.max()), "Opposite side moved");
            } else check(larger.min().equals(bounds.min()) && larger.max().equals(bounds.max().relative(face)), "Opposite side moved");
        }
        check(bounds.aimedFace(center.add(5, 0, 0), new Vec3(0, 1, 0)) == null, "A missed face consumed the input");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/builder_engineer")
    public static void live_world_limits_reject_empty_oversized_and_outside_selections(GameTestHelper h) {
        var level = h.getLevel();
        var at = h.absolutePos(new BlockPos(1, 2, 1));
        var eye = Vec3.atCenterOf(at);
        var one = EngineerSelection.between(at, at);
        check(EngineerSelection.geometryError(level, one, eye).isEmpty(), "A normal selection was denied");
        check(!EngineerSelection.geometryError(level, one.moveFace(Direction.EAST, -1), eye).isEmpty(), "Face crossed the opposite limit");
        var large = EngineerSelection.between(at, at.offset(31, 15, 15));
        check(EngineerSelection.geometryError(level, large, eye).isEmpty(), "A valid large volume was denied");
        var oversized = EngineerSelection.between(at, at.offset(127, 127, 127));
        check(EngineerSelection.geometryError(level, oversized, eye).contains("Limite"), "Illegal volume was accepted");
        var bottom = at.atY(level.getMinY());
        check(EngineerSelection.geometryError(level, EngineerSelection.between(bottom, bottom), Vec3.atCenterOf(bottom)).isEmpty(),
            "Lower valid layer was rejected");
        check(EngineerSelection.geometryError(level, EngineerSelection.between(bottom.below(), bottom), Vec3.atCenterOf(bottom))
            .contains("mundo"), "Lower build boundary was ignored");
        var edge = new BlockPos((int) level.getWorldBorder().getMaxX() - 1, at.getY(), at.getZ());
        check(EngineerSelection.geometryError(level, EngineerSelection.between(edge, edge), Vec3.atCenterOf(edge)).isEmpty(),
            "The last valid horizontal column was rejected");
        check(EngineerSelection.geometryError(level, EngineerSelection.between(edge, edge.east()), Vec3.atCenterOf(edge))
            .contains("mundo"), "The horizontal world border was ignored");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/builder_engineer")
    public static void air_target_and_capture_names_are_bounded(GameTestHelper h) {
        var eye = new Vec3(-2.25, 64.5, 3.5);
        var look = new Vec3(0, 0, -1);
        check(EngineerSelection.inAir(eye, look, 6).equals(new BlockPos(-3, 64, -3)), "Air projection used the wrong cell");
        check(EngineerSelection.inAir(eye, look, 7).equals(new BlockPos(-3, 64, -4)), "One scroll did not move one block");
        check(EngineerSelection.distance(-12) == 1 && EngineerSelection.distance(1000) == 64, "Air distance escaped its bounds");
        check(BlueprintLibrary.validCaptureName("Casa térrea 02"), "A normal name was refused");
        for (var name : new String[]{"", " ", ".", "..", "../casa", "pasta\\casa", "n\nme", "casa|2", "x".repeat(81)})
            check(!BlueprintLibrary.validCaptureName(name), "Invalid name accepted");
        h.succeed();
    }

    private EngineerGameTests() {}
}
