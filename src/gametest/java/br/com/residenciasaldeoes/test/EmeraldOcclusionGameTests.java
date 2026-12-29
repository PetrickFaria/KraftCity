package br.com.residenciasaldeoes.test;

import br.com.kraftcity.test.GameTest;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public final class EmeraldOcclusionGameTests {
    private EmeraldOcclusionGameTests() {}

    @GameTest(structure = "residenciasaldeoes:empty", maxTicks = 40, environment = "residenciasaldeoes:batch/emerald_occlusion")
    public static void recessed_emerald_blocks_keep_neighbor_faces_visible_in_every_orientation(GameTestHelper helper) {
        var level = helper.getLevel();
        var position = helper.absolutePos(new BlockPos(1, 2, 1));
        var residential = ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState();
        var converter = ResidenciasDosAldeoes.EMERALD_CHEST.get().defaultBlockState();
        var stone = Blocks.SMOOTH_STONE.defaultBlockState();
        for (var base : new BlockState[]{residential, converter,
                converter.setValue(BlockStateProperties.WATERLOGGED, true)}) {
            for (var facing : Direction.Plane.HORIZONTAL) {
                var state = base.setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
                for (var side : Direction.values()) {
                    var neighborPos = position.relative(side);
                    for (var neighbor : new BlockState[]{stone, residential, converter}) {
                        helper.assertTrue(Block.shouldRenderFace(level, neighborPos, neighbor, state, side.getOpposite()),
                                "Recessed block hides its neighbor on " + side + " facing " + facing);
                    }
                    helper.assertTrue(state.getFaceOcclusionShape(side).isEmpty() && state.isFaceSturdy(level, position, side),
                            "Recessed model must preserve physical support and expose the neighboring face");
                }
                helper.assertTrue(state.isCollisionShapeFullBlock(level, position) && state.getLightBlock() == 15,
                        "Render occlusion changed collision or light blocking");
            }
        }
        helper.assertTrue(!Block.shouldRenderFace(level, position, stone, stone, Direction.NORTH),
                "Two fully cubical blocks must still cull their shared face");
        helper.succeed();
    }
}
