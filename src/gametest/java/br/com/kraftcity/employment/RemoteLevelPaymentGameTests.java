package br.com.kraftcity.employment;

import br.com.kraftcity.compat.WorkerActor;
import br.com.kraftcity.workforce.WorkforceData;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.data.ResidenceData;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraftforge.gametest.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.gametest.GameTestNamespace;
import net.minecraftforge.gametest.GameTestDontPrefix;

@GameTestNamespace("residenciasaldeoes")
@GameTestDontPrefix
public final class RemoteLevelPaymentGameTests {
    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/professional_payment_unloaded_post", maxTicks=40)
    public static void fisherman_levels_through_villager_with_workstation_unloaded(GameTestHelper helper) {
        levelsThroughVillager(helper, Profession.FISHERMAN, 37);
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/professional_payment_unloaded_post", maxTicks=40)
    public static void aquarist_levels_through_villager_with_workstation_unloaded(GameTestHelper helper) {
        levelsThroughVillager(helper, Profession.AQUARIST, 0);
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/professional_payment_unloaded_post", maxTicks=40)
    public static void migration_restores_earned_ranks_without_consuming_xp(GameTestHelper helper) {
        var old=new WorkforceData();
        var fish=UUID.randomUUID();
        var aquarist=UUID.randomUUID();
        old.setProgress(fish,Profession.FISHERMAN.id(),1,75);
        old.setProgress(aquarist,Profession.AQUARIST.id(),4,0);
        var legacy=UUID.randomUUID();
        var baker=Profession.BAKER;
        var post=new br.com.kraftcity.workforce.Workstation(baker.id(),helper.getLevel().dimension(),BlockPos.ZERO);
        old.put(new br.com.kraftcity.workforce.WorkerRecord(legacy,java.util.Optional.of(baker.id()),0,
                java.util.Optional.of(post),java.util.Optional.empty(),java.util.List.of()));
        old.setProgress(legacy,baker.id(),0,25);
        var saved=old.save(new CompoundTag());
        saved.remove("earned_levels_restored");
        var migrated=WorkforceData.load(saved);
        check(migrated.progress(fish,Profession.FISHERMAN.id()).equals(new WorkforceData.Progress(4,75)),
                "Migration did not restore the three earned ranks");
        check(migrated.progress(aquarist,Profession.AQUARIST.id()).equals(new WorkforceData.Progress(4,0)),
                "Migration regressed a prepaid rank");
        check(migrated.progress(legacy,baker.id()).equals(new WorkforceData.Progress(2,25)),
                "Legacy active level zero lost its earned rank");
        migrated.setProgress(legacy,baker.id(),0,24);
        migrated.awardExperience(legacy,baker,1);
        check(migrated.progress(legacy,baker.id()).equals(new WorkforceData.Progress(2,25)),
                "The first new award could not repair effective Lv1");
        var reopened=WorkforceData.load(migrated.save(new CompoundTag()));
        check(reopened.progress(fish,Profession.FISHERMAN.id()).equals(new WorkforceData.Progress(4,75)),
                "Reopen repeated earned rank migration");
        helper.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/professional_payment_unloaded_post", maxTicks=40)
    public static void automatic_level_invalidates_a_funded_checkout_and_refunds(GameTestHelper helper) {
        var level=helper.getLevel();
        var home=new BlockPos(2,2,2);
        helper.setBlock(home,ResidenciasDosAldeoes.ANCHOR.get());
        var resident=helper.spawn(net.minecraft.world.entity.EntityTypes.VILLAGER,home.east());
        resident.setNoAi(true);
        resident.setAge(0);
        var worker=resident.getUUID();
        check(ResidenceData.get(level).link(level,helper.absolutePos(home),resident).equals("ok"),"Expected residence");
        var profession=Profession.FISHERMAN;
        var station=EmploymentData.get(level).create(profession.sector,level,helper.absolutePos(home).east(8192));
        station.profession=profession;
        station.hireWorker(worker);
        var player=WorkerActor.get(level,new GameProfile(UUID.randomUUID(),"EarnedLevelPayment"));
        player.setPos(resident.getX(),resident.getY(),resident.getZ()+1);
        var data=WorkforceData.get(level);
        data.setProgress(worker,profession.id(),1,24);
        var checkout=new LevelPaymentMenu(16,player.getInventory(),station.id,worker,profession,1,
                Employment.epoch(station),profession.label,worker);
        player.containerMenu=checkout;
        checkout.getSlot(0).set(new ItemStack(Items.EMERALD,10));
        check(checkout.stillValid(player)&&checkout.canConfirm(),"The original payment was not possible");
        data.awardExperience(worker,profession,1);
        check(!checkout.stillValid(player)&&!checkout.clickMenuButton(player,0),"Stale level bought another advancement");
        check(data.progress(worker,profession.id()).equals(new WorkforceData.Progress(2,25)),"The automatic award was lost");
        check(player.getInventory().countItem(Items.EMERALD)==10&&checkout.deposited()==0,"Stale checkout lost or duplicated funds");
        checkout.removed(player);
        check(player.getInventory().countItem(Items.EMERALD)==10,"Closing again duplicated emeralds");
        Employment.release(level,worker);
        helper.succeed();
    }

    private static void levelsThroughVillager(GameTestHelper helper, Profession profession, int earned) {
        var level=helper.getLevel();
        var home=new BlockPos(2,2,2);
        helper.setBlock(home,ResidenciasDosAldeoes.ANCHOR.get());
        var resident=helper.spawn(net.minecraft.world.entity.EntityTypes.VILLAGER,home.east());
        resident.setNoAi(true);
        resident.setAge(0);
        var worker=resident.getUUID();
        check(ResidenceData.get(level).link(level,helper.absolutePos(home),resident).equals("ok"),
                "Expected a registered resident");
        BlockPos distantPosition=helper.absolutePos(home).east(8192);
        var station=EmploymentData.get(level).create(profession.sector,level,distantPosition);
        station.profession=profession;
        station.hireWorker(worker);
        var player = helper.makeMockServerPlayerInLevel();
        try {
            player.setPos(resident.getX(),resident.getY(),resident.getZ()+1);
            var workforce=WorkforceData.get(level);
            for(int rank=1;rank<=4;rank++){
                workforce.setProgress(worker,profession.id(),rank,earned);
                var checkout=new LevelPaymentMenu(15,player.getInventory(),station.id,worker,profession,rank,
                        Employment.epoch(station),profession.label,worker);
                player.containerMenu=checkout;
                checkout.getSlot(0).set(new ItemStack(Items.EMERALD,9));
                checkout.broadcastChanges();
                check(checkout.experience()==earned&&checkout.targetLevel()==rank+1
                        &&checkout.stillValid(player)&&!checkout.canConfirm()
                        &&!checkout.clickMenuButton(player,0)&&checkout.deposited()==9,"Nine emeralds advanced the level");
                checkout.getSlot(0).set(new ItemStack(Items.EMERALD,10));
                check(checkout.canConfirm()&&checkout.clickMenuButton(player,0)&&checkout.deposited()==0,
                        "Ten emeralds failed through the authenticated resident");
                check(!checkout.clickMenuButton(player,0),"Repeated packet paid for a second level");
                var saved=WorkforceData.load(workforce.save(new CompoundTag())).progress(worker,profession.id());
                check(saved.level()==rank+1&&saved.xp()==earned,"Round-trip lost the worker's experience or level");
                check(!level.hasChunkAt(distantPosition),"Payment loaded the distant workstation");
            }
            var maximum=new LevelPaymentMenu(15,player.getInventory(),station.id,worker,profession,5,
                    Employment.epoch(station),profession.label,worker);
            check(!maximum.stillValid(player),"Expected five levels");
        } finally {
            player.containerMenu=player.inventoryMenu;
            level.getServer().getPlayerList().remove(player);
            Employment.release(level,worker);
        }
        helper.succeed();
    }

    private static void check(boolean condition,String message) {
        if(!condition)throw new AssertionError(message);
    }
}
