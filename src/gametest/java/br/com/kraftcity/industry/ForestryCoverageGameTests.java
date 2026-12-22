package br.com.kraftcity.industry;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraftforge.gametest.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.gametest.GameTestNamespace;
import net.minecraftforge.gametest.GameTestDontPrefix;

@GameTestNamespace("residenciasaldeoes")
@GameTestDontPrefix
public final class ForestryCoverageGameTests {
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=20,environment="residenciasaldeoes:batch/lumberjack_giant_threshold")
    public static void trunk_coverage_is_inclusive_at_exactly_fifty_percent(GameTestHelper helper) {
        var area=new AABB(0,0,0,15,15,15);
        for(int ratio:List.of(25,49,50,75,100)) {
            long[] trunks=new long[100];
            for(int i=0;i<trunks.length;i++)
                trunks[i]=BlockPos.asLong(i%10,i<ratio?7:15,i/10);
            if (LumberjackTrees.halfInside(area,trunks)!=(ratio>=50)) throw new net.minecraft.gametest.framework.GameTestAssertException(net.minecraft.network.chat.Component.literal("Incorrect coverage for "+ratio+"%"), 0);
        }
        helper.succeed();
    }
}
