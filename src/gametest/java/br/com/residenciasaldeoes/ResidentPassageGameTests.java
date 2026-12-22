package br.com.residenciasaldeoes;

import br.com.residenciasaldeoes.data.ResidenceData;
import net.minecraft.core.BlockPos;
import net.minecraftforge.gametest.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestNamespace;
import net.minecraftforge.gametest.GameTestDontPrefix;

@GameTestNamespace("residenciasaldeoes")
@GameTestDontPrefix
public final class ResidentPassageGameTests {
    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/resident_pedestrian_corridor",maxTicks=220)
    public static void residents_pass_each_other_in_a_one_block_corridor(GameTestHelper helper) {
        crossing(helper,true);
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/resident_pedestrian_open",maxTicks=220)
    public static void residents_can_use_a_clear_siding_to_pass(GameTestHelper helper) {
        crossing(helper,false);
    }

    private static void crossing(GameTestHelper helper,boolean narrow){
        var level=helper.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 2000);
        level.getServer().setWeatherParameters(10000,0,false,false);
        for(int x=1;x<=13;x++){
            for(int z=3;z<=7;z++)helper.setBlock(new BlockPos(x,1,z),Blocks.STONE);
            if(narrow)for(int y=2;y<=4;y++){
                helper.setBlock(new BlockPos(x,y,4),Blocks.STONE);
                helper.setBlock(new BlockPos(x,y,6),Blocks.STONE);
            }
        }
        var left=new BlockPos(3,2,5);
        var right=new BlockPos(11,2,5);
        var first=occupant(helper,left,left.north(2));
        var second=occupant(helper,right,right.south(2));
        var from=helper.absolutePos(left);
        var to=helper.absolutePos(right);
        int firstSide=from.getZ();
        int[] furthest=new int[]{first.blockPosition().getX(),second.blockPosition().getX()};
        helper.onEachTick(()->{
            if(narrow)check(first.blockPosition().getZ()==firstSide&&second.blockPosition().getZ()==firstSide,
                    "A resident crossed a corridor wall "+first.position()+" / "+second.position());
            furthest[0]=Math.max(furthest[0],first.blockPosition().getX());
            furthest[1]=Math.min(furthest[1],second.blockPosition().getX());
        });
        helper.startSequence().thenWaitUntil(()->check(first.onGround()&&second.onGround(),"The residents have not landed"))
            .thenExecute(()->{
                walk(first,to);
                walk(second,from);
            }).thenWaitUntil(()->check(furthest[0]>=to.getX()-1&&furthest[1]<=from.getX()+1,
                "Both residents must pass and continue to their own destinations "+first.position()+" / "+second.position()
                        +" pathActive="+!first.getNavigation().isDone()+"/"+!second.getNavigation().isDone()))
            .thenSucceed();
    }

    private static Villager occupant(GameTestHelper helper,BlockPos feet,BlockPos anchor) {
        helper.setBlock(anchor,ResidenciasDosAldeoes.ANCHOR.get());
        var worker=helper.spawn(net.minecraft.world.entity.EntityTypes.VILLAGER,feet);
        worker.setAge(0);
        // The two chosen routes are the independent inputs of this fixture.
        // Normal movement, path following, gate interactions and entity collisions still tick.
        worker.getBrain().removeAllBehaviors();
        check(ResidenceData.get(helper.getLevel()).link(helper.getLevel(),helper.absolutePos(anchor),worker).equals("ok"),
                "Missing corridor resident");
        return worker;
    }

    private static void check(boolean condition,String message){
        if(!condition)throw new GameTestAssertException(net.minecraft.network.chat.Component.literal(message), 0);
    }

    private static void walk(Villager villager,BlockPos target){
        villager.getBrain().setMemory(MemoryModuleType.WALK_TARGET,new WalkTarget(target,.65F,0));
        var path=villager.getNavigation().createPath(target,0);
        check(path!=null&&path.canReach()&&villager.getNavigation().moveTo(path,.65),
                "No initial path from "+villager.position()+" to "+target);
    }
}
