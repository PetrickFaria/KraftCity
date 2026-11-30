package br.com.kraftcity.industry;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("residenciasaldeoes")
@PrefixGameTestTemplate(false)
public final class ForestryCoverageGameTests {
    @GameTest(template="empty",timeoutTicks=20,batch="lumberjack_giant_threshold")
    public static void trunk_coverage_is_inclusive_at_exactly_fifty_percent(GameTestHelper helper) {
        var area=new AABB(0,0,0,15,15,15);
        for(int ratio:List.of(25,49,50,75,100)) {
            long[] trunks=new long[100];
            for(int i=0;i<trunks.length;i++)
                trunks[i]=BlockPos.asLong(i%10,i<ratio?7:15,i/10);
            if (LumberjackTrees.halfInside(area,trunks)!=(ratio>=50)) throw new net.minecraft.gametest.framework.GameTestAssertException("Incorrect coverage for "+ratio+"%");
        }
        helper.succeed();
    }
}
