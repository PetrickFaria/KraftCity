package br.com.kraftcity.industry;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("residenciasaldeoes")
@PrefixGameTestTemplate(false)
public final class WolfRestAlignmentGameTests {
    @GameTest(template="empty",batch="trainer_blueprints")
    public static void all_five_blueprints_rotate_without_moving_or_repeating_blue_squares(GameTestHelper helper) {
        var origin=helper.absolutePos(new BlockPos(4,2,8));
        int[][][] blue = {
            {{0,-2},{0,2}},
            {{-3,-3},{3,-3},{0,-1}},
            {{-3,-3},{3,-3},{-3,3},{3,3}},
            {{-4,-4},{0,-4},{4,-4},{-2,-2},{2,-2}},
            {{-5,-5},{5,-5},{0,-2},{0,2},{-5,5},{5,5}}
        };
        for(int index=0;index<blue.length;index++){
            int[][] offsets=blue[index];
            for(Direction front:Direction.Plane.HORIZONTAL){
                List<BlockPos> expected=java.util.Arrays.stream(offsets).map(cell->switch(front){
                    case NORTH->origin.offset(cell[0],0,cell[1]);
                    case SOUTH->origin.offset(-cell[0],0,-cell[1]);
                    case EAST->origin.offset(-cell[1],0,cell[0]);
                    case WEST->origin.offset(cell[1],0,-cell[0]);
                    default->throw new AssertionError(front);
                }).toList();
                if(!WolfRest.positions(origin,front,index+2).equals(expected))
                    helper.fail("Blue square planning differed at width "+(7+2*index)+" facing "+front);
            }
        }
        helper.succeed();
    }
}
