package br.com.kraftcity.employment;

import br.com.kraftcity.workforce.WorkforceData;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.data.ResidenceData;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("residenciasaldeoes")
@PrefixGameTestTemplate(false)
public final class RemoteLevelPaymentGameTests {
    @GameTest(template="empty", batch="professional_payment_unloaded_post", timeoutTicks=40)
    public static void fisherman_levels_through_villager_with_workstation_unloaded(GameTestHelper helper) {
        levelsThroughVillager(helper, Profession.FISHERMAN, new int[]{25, 50, 75, 100});
    }

    @GameTest(template="empty", batch="professional_payment_unloaded_post", timeoutTicks=40)
    public static void aquarist_levels_through_villager_with_workstation_unloaded(GameTestHelper helper) {
        levelsThroughVillager(helper, Profession.AQUARIST, new int[]{20475000, 40950000, 61425000, 81900000});
    }

    private static void levelsThroughVillager(GameTestHelper helper, Profession profession, int[] experienceGoals) {
        var level=helper.getLevel();
        var home=new BlockPos(2,2,2);
        helper.setBlock(home,ResidenciasDosAldeoes.ANCHOR.get());
        var resident=helper.spawn(EntityType.VILLAGER,home.east());
        resident.setNoAi(true);
        resident.setAge(0);
        var worker=resident.getUUID();
        check(ResidenceData.get(level).link(level,helper.absolutePos(home),resident).equals("ok"),
                "Expected a registered resident");
        BlockPos distantPosition=helper.absolutePos(home).east(8192);
        var station=EmploymentData.get(level).create(profession.sector,level,distantPosition);
        station.profession=profession;
        station.hireWorker(worker);
        var player=FakePlayerFactory.get(level,new GameProfile(UUID.randomUUID(),"RemoteLevelPayment"));
        player.setPos(resident.getX(),resident.getY(),resident.getZ()+1);
        var workforce=WorkforceData.get(level);
        for(int rank=1;rank<=4;rank++){
            int goal=experienceGoals[rank-1];
            var checkout=new LevelPaymentMenu(15,player.getInventory(),station.id,worker,profession,rank,
                    Employment.epoch(station),profession.label,worker);
            player.containerMenu=checkout;
            if(profession==Profession.FISHERMAN&&rank==2){
                workforce.setProgress(worker,profession.id(),2,37);
                checkout.broadcastChanges();
                check(checkout.current()==2&&checkout.targetLevel()==3&&checkout.experience()==37
                        &&!checkout.goalReached()&&!checkout.stillValid(player),"37 fish cannot fund Lv3");
            }
            workforce.setProgress(worker,profession.id(),rank,goal-1);
            checkout.broadcastChanges();
            check(!checkout.canConfirm()&&!checkout.stillValid(player),"Payment unlocked below the goal");
            int earned=profession==Profession.FISHERMAN&&rank==1?37:goal;
            workforce.setProgress(worker,profession.id(),rank,earned);
            checkout.getSlot(0).set(new ItemStack(Items.EMERALD,9));
            checkout.broadcastChanges();
            check(checkout.experience()==earned&&checkout.goalReached()&&checkout.targetLevel()==rank+1
                    &&checkout.stillValid(player)&&!checkout.canConfirm()
                    &&!checkout.clickMenuButton(player,0)&&checkout.deposited()==9,"Nine emeralds advanced the level");
            checkout.getSlot(0).set(new ItemStack(Items.EMERALD,10));
            check(checkout.canConfirm()&&checkout.clickMenuButton(player,0)&&checkout.deposited()==0,
                    "Ten emeralds failed through the authenticated resident");
            var saved=WorkforceData.load(workforce.save(new CompoundTag())).progress(worker,profession.id());
            check(saved.level()==rank+1&&saved.xp()==earned,"Round-trip lost the worker's experience or level");
            check(!level.hasChunkAt(distantPosition),"Payment loaded the distant workstation");
        }
        var maximum=new LevelPaymentMenu(15,player.getInventory(),station.id,worker,profession,5,
                Employment.epoch(station),profession.label,worker);
        check(!maximum.stillValid(player),"Expected five levels");
        player.containerMenu=player.inventoryMenu;
        Employment.release(level,worker);
        helper.succeed();
    }

    private static void check(boolean condition,String message) {
        if(!condition)throw new AssertionError(message);
    }
}
