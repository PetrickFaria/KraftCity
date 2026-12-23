package br.com.kraftcity.test;

import br.com.kraftcity.employment.Employment;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.data.ResidenceData;
import net.minecraft.core.BlockPos;
import net.minecraftforge.gametest.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestNamespace;
import net.minecraftforge.gametest.GameTestDontPrefix;

@GameTestNamespace("residenciasaldeoes")
@GameTestDontPrefix
public final class ResidentDefenseGameTests {
    private record Scene(IsolatedGameTestArea area, ServerLevel level, BlockPos origin, Villager villager) {}

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/resident_zombie_vanilla_combat", maxTicks=320)
    public static void zombie_and_husk_use_their_attacks_on_residents(GameTestHelper h) {
        start(h, 165888, false, scene -> {
            var zombie = spawn(scene, net.minecraft.world.entity.EntityTypes.ZOMBIE, 7);
            var husk = new Zombie[1];
            float initial = scene.villager.getHealth();
            h.startSequence().thenWaitUntil(() -> check(zombie.getTarget() == scene.villager, "Zombie did not acquire the resident"))
                .thenWaitUntil(() -> check(scene.villager.getHealth() < initial, "Zombie did not land a melee hit"))
                .thenExecute(() -> {
                    check(scene.villager.getLastHurtByMob() == zombie, "Wrong damage source");
                    zombie.discard();
                    husk[0] = spawn(scene, net.minecraft.world.entity.EntityTypes.HUSK, 7);
                }).thenWaitUntil(() -> check(husk[0].getTarget() == scene.villager, "Husk did not acquire the resident"))
                .thenWaitUntil(() -> check(scene.villager.getLastHurtByMob() == husk[0], "Husk did not land a melee hit"))
                .thenExecute(() -> finish(scene, husk[0])).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/resident_skeleton_vanilla_combat", maxTicks=380)
    public static void skeleton_fires_arrows_at_a_registered_resident(GameTestHelper h) {
        start(h, 166912, false, scene -> {
            var skeleton = spawn(scene, net.minecraft.world.entity.EntityTypes.SKELETON, 10);
            skeleton.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
            h.startSequence().thenWaitUntil(() -> check(skeleton.getTarget() == scene.villager, "Skeleton did not acquire the resident"))
                .thenWaitUntil(() -> check(!scene.level.getEntitiesOfClass(AbstractArrow.class,
                    scene.villager.getBoundingBox().inflate(18), arrow -> arrow.getOwner() == skeleton).isEmpty()
                    || scene.villager.getLastHurtByMob() == skeleton, "Skeleton did not shoot its bow"))
                .thenExecute(() -> finish(scene, skeleton)).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/resident_drowned_and_stray", maxTicks=350)
    public static void drowned_and_stray_can_select_residents_at_night(GameTestHelper h) {
        start(h, 172032, false, scene -> {
            var drowned = spawn(scene, net.minecraft.world.entity.EntityTypes.DROWNED, 11);
            var stray = spawn(scene, net.minecraft.world.entity.EntityTypes.STRAY, 10);
            stray.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
            h.startSequence().thenWaitUntil(() -> {
                check(drowned.getTarget() == scene.villager, "Drowned missed the resident at night");
                check(stray.getTarget() == scene.villager, "Stray missed the resident at night");
            })
                .thenExecute(() -> finish(scene, drowned, stray)).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/resident_spider_brightness", maxTicks=380)
    public static void spider_targets_residents_in_darkness_and_stays_neutral_in_daylight(GameTestHelper h) {
        start(h, 167936, false, scene -> {
            var spider = spawn(scene, net.minecraft.world.entity.EntityTypes.SPIDER, 7);
            br.com.kraftcity.test.ForgeFixtures.setDayTime(scene.level, 1000);
            scene.level.updateSkyBrightness();
            h.startSequence().thenExecuteFor(45, () -> {
                check(spider.getLightLevelDependentMagicValue() >= .5F, "Spider was not in daylight");
                check(spider.getTarget() == null, "Spider provoked in daylight");
            }).thenExecute(() -> {
                br.com.kraftcity.test.ForgeFixtures.setDayTime(scene.level, 13000);
                scene.level.updateSkyBrightness();
            }).thenWaitUntil(() -> check(spider.getTarget() == scene.villager, "Spider did not acquire the resident after dark"))
                .thenExecute(() -> finish(scene, spider)).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/resident_creeper_vanilla_pursuit", maxTicks=350)
    public static void creeper_ignores_resident_and_still_uses_vanilla_fuse_against_player(GameTestHelper h) {
        start(h, 168960, false, scene -> {
            var creeper = spawn(scene, net.minecraft.world.entity.EntityTypes.CREEPER, 2);
            var player = br.com.kraftcity.compat.WorkerActor.get(scene.level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "CreeperTarget"));
            var initialHealth = scene.villager.getHealth();
            h.startSequence().thenExecuteFor(45, () -> {
                creeper.setTarget(scene.villager);
                check(creeper.getTarget() != scene.villager, "Creeper acquired the protected resident");
                check(creeper.isAlive() && creeper.getSwellDir() <= 0 && scene.villager.getHealth() == initialHealth,
                    "Creeper swelled beside the resident without a player");
            }).thenExecute(() -> {
                player.setPos(creeper.position().add(2, 0, 0));
                scene.level.addNewPlayer(player);
                creeper.setTarget(player);
                creeper.setTarget(scene.villager);
                check(creeper.getTarget() == player, "Resident protection cancelled an existing player attack");
            }).thenWaitUntil(() -> check(creeper.getSwellDir() > 0, "Vanilla fuse against player did not start"))
                .thenWaitUntil(() -> check(!creeper.isAlive(), "Vanilla explosion against player did not finish"))
                .thenExecute(() -> { player.discard(); finish(scene, creeper); }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/resident_creeper_shelter", maxTicks=420)
    public static void resident_evades_a_creeper_and_reaches_a_safe_home_in_daylight(GameTestHelper h) {
        start(h, 169984, true, scene -> {
            br.com.kraftcity.test.ForgeFixtures.setDayTime(scene.level, 1000);
            var creeper = spawn(scene, net.minecraft.world.entity.EntityTypes.CREEPER, 6);
            primeForEscape(creeper);
            var home = ResidenceData.get(scene.level).owner(scene.villager.getUUID());
            var start = scene.villager.position();
            h.startSequence().thenWaitUntil(() -> {
                check(Employment.fleeing(scene.villager), "Resident did not notice the Creeper before close contact");
                check(scene.villager.getLastHurtByMob() == null, "Fleeing first required damage");
            }).thenWaitUntil(() -> {
                check(scene.villager.position().distanceToSqr(start) > 4, "Fleeing resident did not move");
                check(creeper.distanceToSqr(scene.villager) > creeper.distanceToSqr(start), "Resident moved toward the Creeper");
                check(home.contains(scene.villager.blockPosition()), "Daylight escape did not approach the linked residence");
            }).thenExecute(creeper::discard)
                .thenWaitUntil(() -> check(!Employment.fleeing(scene.villager), "Resident did not leave the escape state"))
                .thenExecute(() -> finish(scene, creeper)).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/resident_unsafe_home_route", maxTicks=430)
    public static void resident_moves_away_when_a_creeper_blocks_the_way_home(GameTestHelper h) {
        start(h, 173056, true, scene -> {
            var creeper = spawn(scene, net.minecraft.world.entity.EntityTypes.CREEPER, -4);
            primeForEscape(creeper);
            var start = scene.villager.position();
            var home = ResidenceData.get(scene.level).owner(scene.villager.getUUID());
            double distance = creeper.distanceToSqr(scene.villager);
            h.startSequence().thenWaitUntil(() ->
                check(Employment.fleeing(scene.villager), "Danger did not interrupt the resident"))
                .thenWaitUntil(() -> {
                    check(creeper.distanceToSqr(scene.villager) >= distance, "Resident ran toward the Creeper");
                    check(!home.contains(scene.villager.blockPosition()), "Resident crossed the dangerous way home");
                    check(scene.villager.position().distanceToSqr(start) > 4, "Resident did not escape");
                }).thenWaitUntil(() ->
                    check(!scene.villager.getNavigation().isDone() || creeper.distanceToSqr(scene.villager) > 25,
                        "Resident stopped too close to the Creeper"))
                .thenExecute(() -> finish(scene, creeper)).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/resident_neutral_mobs", maxTicks=240)
    public static void neutral_enderman_and_zombified_piglin_keep_their_aggro_rules(GameTestHelper h) {
        start(h, 171008, false, scene -> {
            var enderman = spawn(scene, net.minecraft.world.entity.EntityTypes.ENDERMAN, 8);
            var piglin = spawn(scene, net.minecraft.world.entity.EntityTypes.ZOMBIFIED_PIGLIN, 7);
            h.startSequence().thenExecuteFor(80, () ->
                check(enderman.getTarget() == null && piglin.getTarget() == null, "A neutral mob attacked without provocation"))
                .thenExecute(() -> finish(scene, enderman, piglin)).thenSucceed();
        });
    }

    private static void start(GameTestHelper h, int xOffset, boolean autonomous,
                              java.util.function.Consumer<Scene> test) {
        var area = new IsolatedGameTestArea(h, new BlockPos(xOffset, 0, 151552));
        var origin = h.absolutePos(new BlockPos(8, 52, 8)).offset(area.offset);
        area.include(origin.east(24));
        area.whenReady(h, () -> {
            var level = h.getLevel();
            br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 13000);
            level.getServer().setWeatherParameters(10000, 0, false, false);
            for (var cell : BlockPos.betweenClosed(origin.offset(-15, 0, -8), origin.offset(23, 0, 8)))
                level.setBlockAndUpdate(cell, Blocks.STONE.defaultBlockState());
            var anchor = origin.west(8);
            level.setBlockAndUpdate(anchor, ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
            var villager = IsolatedGameTestArea.spawnVillager(h, new BlockPos(8, 53, 8), area.offset);
            villager.setAge(0);
            villager.setNoAi(!autonomous);
            check(ResidenceData.get(level).link(level, anchor, villager).equals("ok"), "Residential link fixture");
            test.accept(new Scene(area, level, origin, villager));
        });
    }

    private static <T extends Mob> T spawn(Scene scene, EntityType<T> type, int east) {
        var mob = type.create(scene.level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        check(mob != null, "Could not create " + type);
        mob.setPersistenceRequired();
        mob.setPos(Vec3.atBottomCenterOf(scene.origin.east(east).above()));
        check(scene.level.addFreshEntity(mob), "Could not add " + type);
        return mob;
    }

    private static void primeForEscape(Creeper creeper) {
        creeper.setNoAi(true);
        var nbt = br.com.kraftcity.test.ForgeFixtures.saveEntity(creeper);
        nbt.putShort("Fuse", (short) 300);
        br.com.kraftcity.test.ForgeFixtures.loadEntity(creeper, nbt);
        creeper.ignite();
    }

    private static void finish(Scene scene, Mob... mobs) {
        for (var mob : mobs) mob.discard();
        scene.villager.discard();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(scene.level, 1000);
        scene.area.release();
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new GameTestAssertException(net.minecraft.network.chat.Component.literal(message), 0);
    }
}
