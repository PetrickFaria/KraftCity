package br.com.kraftcity.test;

import br.com.kraftcity.compat.WorkerActor;
import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.ResidentialLadderRoute;
import br.com.kraftcity.employment.WorkBlockEntity;
import br.com.kraftcity.employment.WorkModule;
import br.com.kraftcity.industry.IndustrialWork;
import br.com.kraftcity.workforce.WorkforceData;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.ResidentialMeals;
import br.com.residenciasaldeoes.block.IronPlateBlock;
import br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity;
import br.com.residenciasaldeoes.data.ResidenceData;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraftforge.gametest.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestNamespace;
import net.minecraftforge.gametest.GameTestDontPrefix;

/** An isolated, replayable district. The observer records transitions without steering residents. */
@GameTestNamespace("residenciasaldeoes")
@GameTestDontPrefix
public final class ResidentDistrictGameTests {
    private static final BlockPos OFFSET = new BlockPos(32768, 0, 28672);
    private static final int[] STOREYS = {1, 2, 5, 10};
    private static final List<List<Profession>> CREWS = List.of(
            List.of(Profession.COLLECTOR, Profession.FARMER, Profession.BAKER, Profession.CONFECTIONER),
            List.of(Profession.SOLDIER, Profession.FISHERMAN, Profession.BUTCHER, Profession.GRILL_COOK),
            List.of(Profession.LUMBERJACK, Profession.BEEKEEPER, Profession.SHEPHERD, Profession.BREEDER),
            List.of(Profession.BUILDER, Profession.WOLF_TRAINER, Profession.MINER, Profession.AQUARIST));
    private static final int OBSERVATION_TICKS = 3050;

    private enum Scenario {
        FEW(0, 1, 1), PROFESSIONS(0, 4, 1), TOWERS(2, 4, 1), DENSE(0, 4, 2);

        final int firstDistrict;
        final int lastDistrict;
        final int copies;

        Scenario(int firstDistrict, int lastDistrict, int copies) {
            this.firstDistrict = firstDistrict;
            this.lastDistrict = lastDistrict;
            this.copies = copies;
        }
    }

    private static final class Observation {
        final Villager worker;
        final EmploymentData.Station station;
        final BlockPos home;
        int previousHunger = 7;
        long experience;
        long lastAction;
        String action = "hired";
        boolean ate;
        boolean returned;
        boolean homeAgain;
        boolean slept;
        boolean worked;
        boolean ascended;
        int consecutiveFullMealTicks;

        Observation(Villager worker, EmploymentData.Station station, BlockPos home, long now) {
            this.worker = worker;
            this.station = station;
            this.home = home;
            this.lastAction = now;
        }

        private void recordAction(String next, long now) {
            action = next;
            lastAction = now;
        }

        void observe(ServerLevel level, StringBuilder trace, long elapsed, int sampleInterval) {
            if (!worker.isAlive() || worker.isRemoved()) return;
            var data = ResidenceData.get(level);
            long now = level.getGameTime();
            int hunger = data.residentHunger(worker.getUUID());
            var progress = WorkforceData.get(level).progress(worker.getUUID(), station.profession.id());
            if (progress.xp() > experience) {
                experience = progress.xp();
                worked = true;
                recordAction("profession_xp", now);
            }
            if (hunger > previousHunger) {
                ate = true;
                recordAction("bite", now);
            }
            previousHunger = hunger;
            if (ate && !returned && !ResidentialMeals.eating(worker)
                    && !data.owner(worker.getUUID()).contains(worker.blockPosition())
                    && (station.profession == Profession.SOLDIER
                        ? worker.distanceToSqr(Vec3.atBottomCenterOf(station.pos.above())) < .35
                        : IndustrialWork.area(level, station).contains(worker.position()))) {
                returned = true;
                recordAction("at_post", now);
            }
            if (returned && !homeAgain && data.owner(worker.getUUID()).contains(worker.blockPosition())) {
                homeAgain = true;
                recordAction("at_home", now);
            }
            if (worker.isSleeping() && !slept) {
                slept = true;
                recordAction("bed", now);
            }
            var navigation = worker.getNavigation();
            ascended |= ResidentialLadderRoute.active(worker);
            boolean fullButEating = hunger == 16 && ResidentialMeals.eating(worker);
            consecutiveFullMealTicks = fullButEating ? consecutiveFullMealTicks + 1 : 0;
            check(consecutiveFullMealTicks < 2, station.profession + " retained a meal at 100% fullness "
                    + worker.getUUID() + " at " + worker.position());
            if (trace != null && elapsed % sampleInterval == 0) {
                var target = navigation.getTargetPos();
                var path = navigation.getPath();
                String owner = worker.isSleeping() ? "sleep" : ResidentialMeals.eating(worker) ? "meal"
                        : ResidentialMeals.ownsNavigation(worker) ? "delivery"
                        : ResidentialLadderRoute.active(worker) ? "ladder"
                        : Employment.fleeing(worker) ? "escape"
                        : worker.getPersistentData().contains("KCProfessionalReturn") ? "return_to_post"
                        : navigation.isDone() ? "no_route" : "walking";
                trace.append(String.format(Locale.ROOT,
                        "%d\t%d\t%s\t%s\t%d\t%d\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%d\t%d%n",
                        elapsed, level.getOverworldClockTime(), worker.getUUID(), station.profession.path,
                        progress.level(), hunger, home.toShortString(), station.pos.toShortString(),
                        worker.blockPosition().toShortString(), owner, target == null ? "-" : target.toShortString(),
                        path == null ? "-" : path.getNextNodeIndex() + "/" + path.getNodeCount(),
                        action, now - lastAction, experience));
            }
        }
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/resident_mixed_district_audit", maxTicks=3250)
    public static void mixed_district_observes_real_work_and_meal_handoffs(GameTestHelper h) {
        startDistrict(h, Scenario.PROFESSIONS, OBSERVATION_TICKS);
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=1000, environment="residenciasaldeoes:batch/dense_apiary_elevated_storm")
    public static void beekeeper_crosses_the_district_to_its_elevated_bed_during_thunder(GameTestHelper h) {
        var level = h.getLevel();
        var district = new IsolatedGameTestArea(h, new BlockPos(155648, 0, 155648));
        var origin = h.absolutePos(new BlockPos(8, 25, 8)).offset(district.offset);
        var offsets = List.of(new Vec3(1.05, 0, .14), new Vec3(1.14, 0, .88),
                new Vec3(1.82, 0, .18), new Vec3(1.97, 0, .84));
        for (int dx = -24; dx <= 144; dx += 8) {
            for (int dz = -26; dz <= 24; dz += 8) district.include(origin.offset(dx, 0, dz));
        }
        district.whenReady(h, () -> {
            var residents = new ArrayList<Observation>();
            for (int index = 0; index < offsets.size(); index++) {
                var base = origin.east(38 * index);
                layout(level, base, 5);
                var home = base.offset(4, 3, -4);
                var post = base.offset(-4, 0, 13);
                furnishHome(level, home);
                var resident = hire(h, level, home, post, Profession.BEEKEEPER);
                for (int x : new int[]{-2, 0, 2}) {
                    level.setBlockAndUpdate(post.offset(x, 1, -2), Blocks.BEEHIVE.defaultBlockState());
                }
                var hive = post.offset(0, 1, -2);
                // Stand above the gap with part of the worker's footprint supported by a hive.
                resident.worker.setPos(Vec3.atLowerCornerOf(hive.above()).add(offsets.get(index)));
                resident.worker.setOnGround(true);
                residents.add(resident);
            }
            br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 13200);
            level.getServer().setWeatherParameters(0, 10000, true, true);
            level.setRainLevel(1);
            level.setThunderLevel(1);
            h.startSequence().thenWaitUntil(() -> {
                for (var resident : residents) {
                    check(resident.worker.isSleeping() && resident.home.distSqr(resident.worker.blockPosition()) <= 18,
                            "Beekeeper has not reached the elevated bed from " + resident.worker.position()
                                    + " via " + resident.worker.getNavigation().getTargetPos());
                }
            }).thenExecute(() -> {
                level.getServer().setWeatherParameters(10000, 0, false, false);
                level.setRainLevel(0);
                level.setThunderLevel(0);
                residents.forEach(resident -> resident.worker.discard());
                district.release();
            }).thenSucceed();
        });
    }

    public static void prolongedDistrictObservation(GameTestHelper helper) {
        int days = Integer.parseInt(System.getenv("KRAFTCITY_AUDIT_DAYS"));
        if (days < 1 || days > 10) throw new IllegalArgumentException("Audit duration must be between 1 and 10 Minecraft days");
        var scenario = Scenario.valueOf(System.getenv().getOrDefault("KRAFTCITY_AUDIT_SCENARIO", "PROFESSIONS"));
        startDistrict(helper, scenario, days * 24_000);
    }

    private static void startDistrict(GameTestHelper h, Scenario scenario, int duration) {
        var level = h.getLevel();
        var district = new IsolatedGameTestArea(h, OFFSET);
        var origin = h.absolutePos(new BlockPos(8, 25, 8)).offset(OFFSET);
        for (int dx = -24; dx <= 144; dx += 8) {
            for (int dz = -27; dz <= 24; dz += 8) district.include(origin.offset(dx, 0, dz));
        }
        district.whenReady(h, () -> runDistrict(h, district, level, origin, scenario, duration));
    }

    private static void runDistrict(GameTestHelper h, IsolatedGameTestArea district, ServerLevel level, BlockPos origin,
                                    Scenario scenario, int duration) {
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 10650);
        level.getServer().setWeatherParameters(10000, 0, false, false);
        level.setRainLevel(0);
        level.setThunderLevel(0);
        var residents = new ArrayList<Observation>();
        for (int row = scenario.firstDistrict; row < scenario.lastDistrict; row++) {
            var base = origin.east(row * 38);
            layout(level, base, STOREYS[row]);
            for (int member = 0; member < CREWS.get(row).size(); member++) {
                int floor = STOREYS[row] == 1 ? 0 : member % STOREYS[row];
                if (member == 3) floor = STOREYS[row] - 1;
                var area = base.offset((member % 2) * 8 - 4, 3 * floor, (member / 2) * 8 - 4);
                var post = base.offset(-12 + 8 * member, 0, row == 3 ? 18 : 13);
                if (row == 1 && member == 0) post = base.offset(-6, 3, 7);
                if (row == 3 && member == 2) post = post.below(3);
                furnishHome(level, area);
                residents.add(hire(h, level, area, post, CREWS.get(row).get(member)));
                if (scenario.copies > 1) {
                    residents.add(hire(h, level, area, base.offset(-12 + 8 * member, 0, -18), CREWS.get(row).get(member)));
                }
            }
        }
        var collector = residents.stream().filter(resident -> resident.station.profession == Profession.COLLECTOR).findFirst().orElse(null);
        var guard = residents.stream().filter(resident -> resident.station.profession == Profession.SOLDIER).findFirst().orElse(null);
        if (collector != null) {
            var post = collector.station.pos;
            level.addFreshEntity(new ItemEntity(level, post.getX() + .5, post.getY() + 1.1,
                    post.getZ() - .5, new ItemStack(Items.BRICK)));
        }
        var reportPath = System.getenv("KRAFTCITY_AUDIT_OUTPUT");
        var perTick = reportPath == null ? null : new StringBuilder(
                "elapsed_tick\tday_time\tuuid\tprofession\tlevel\thunger\thome\tpost\tposition\tstate\tdestination\tnavigation\taction\tlast_action_ticks\txp\n");
        var tickTimes = reportPath == null ? null : new StringBuilder("elapsed_tick\tprocessing_ns\n");
        var server = level.getServer();
        long start = level.getGameTime();
        int sampleInterval = duration > OBSERVATION_TICKS ? 200 : 20;
        h.onEachTick(() -> {
            long elapsed = level.getGameTime() - start;
            if (tickTimes != null && elapsed > 1 && elapsed <= duration) {
                var samples = server.getTickTimesNanos();
                // The current tick is still being processed. Read the previous completed tick.
                long processingTime = samples[Math.floorMod(server.getTickCount() - 1, samples.length)];
                tickTimes.append(elapsed - 1).append('\t').append(processingTime).append('\n');
            }
            for (var resident : residents) resident.observe(level, perTick, elapsed, sampleInterval);
        });
        h.startSequence().thenIdle(duration).thenExecute(() -> {
            var summary = new StringBuilder("uuid\tprofession\tobserved_ticks\tworked\tate\treturned\thome_again\tslept\tladder\n");
            for (var resident : residents) {
                summary.append(resident.worker.getUUID()).append('\t').append(resident.station.profession.path).append('\t')
                        .append(level.getGameTime() - start).append('\t').append(resident.worked).append('\t')
                        .append(resident.ate).append('\t').append(resident.returned).append('\t')
                        .append(resident.homeAgain).append('\t').append(resident.slept).append('\t').append(resident.ascended).append('\n');
            }
            if (perTick != null) {
                try {
                    var dir = Files.createDirectories(duration == OBSERVATION_TICKS ? Path.of(reportPath)
                            : Path.of(reportPath).resolve(scenario.name().toLowerCase(Locale.ROOT)));
                    Files.writeString(dir.resolve("district-trace.tsv"), perTick);
                    Files.writeString(dir.resolve("district-residents.tsv"), summary);
                    Files.writeString(dir.resolve("district-tick-times.tsv"), tickTimes);
                } catch (IOException error) {
                    throw new GameTestAssertException(net.minecraft.network.chat.Component.literal("Could not save the district observation: " + error.getMessage()), 0);
                }
            }
            LogUtils.getLogger().info("Resident district observation\n{}", summary);
            if (collector != null) {
                check(collector.worked, "the ground-floor collector never collected its real item");
                check(collector.ate && collector.returned && collector.slept,
                        "the collector did not complete the meal, commute and bed cycle");
            }
            if (guard != null) {
                check(guard.ate && guard.returned, "the guard did not take the long staircase after the meal: "
                        + guard.worker.position() + " -> " + guard.station.pos.above());
            }
            if (scenario == Scenario.PROFESSIONS || scenario == Scenario.DENSE) {
                check(residents.stream().map(resident -> resident.station.profession).distinct().count() == Profession.values().length,
                        "district did not include all registered professions");
            }
            residents.forEach(resident -> {
                check(resident.worker.isAlive(), resident.station.profession + " did not survive the observation");
                check(EmploymentData.get(level).assigned(resident.worker.getUUID()) == resident.station,
                        resident.station.profession + " lost its assignment");
                resident.worker.discard();
            });
            district.release();
        }).thenSucceed();
    }

    private static void layout(ServerLevel level, BlockPos base, int storeys) {
        for (var cell : BlockPos.betweenClosed(base.offset(-17, 0, -21), base.offset(17, 0, 21))) {
            if (storeys == 10 && cell.getX() >= base.getX() + 2 && cell.getX() <= base.getX() + 6
                    && cell.getZ() >= base.getZ() + 13) continue;
            level.setBlock(cell, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        for (int floor = 1; floor <= storeys; floor++) {
            var platform = base.above(3 * floor);
            for (var cell : BlockPos.betweenClosed(platform.offset(-8, 0, -8), platform.offset(8, 0, 8)))
                level.setBlock(cell, Blocks.OAK_PLANKS.defaultBlockState(), Block.UPDATE_CLIENTS);
            if (storeys > 1) for (int z = -7; z <= 7; z++) {
                var landing = platform.offset(9, 0, z);
                level.setBlock(landing, Blocks.OAK_PLANKS.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        if (storeys == 2) {
            for (int step = 0; step < 3; step++) {
                var stairs = base.offset(12 - step, step, -5);
                level.setBlockAndUpdate(stairs, Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST));
            }
        }
        if (storeys >= 5) {
            for (var direction : List.of(Direction.EAST, Direction.WEST)) {
                for (int y = 1; y <= 3 * storeys; y++) {
                    var ladder = base.relative(direction, 9).above(y);
                    level.setBlock(ladder.relative(direction), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                    level.setBlockAndUpdate(ladder, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, direction.getOpposite()));
                }
            }
            var hatch = base.offset(9, 3 * storeys + 1, 0);
            level.setBlockAndUpdate(hatch, Blocks.OAK_TRAPDOOR.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.TrapDoorBlock.OPEN, true));
        }
        if (storeys == 10) {
            for (int x = 2; x <= 6; x++) for (int dz = 13; dz <= 21; dz++) {
                var bottom = base.offset(x, -3, dz);
                level.setBlockAndUpdate(bottom, Blocks.STONE.defaultBlockState());
                level.removeBlock(bottom.above(2), false);
                level.removeBlock(bottom.above(), false);
            }
            for (int step = 0; step < 3; step++) {
                var stairs = base.offset(4, -3 + step, 15 - step);
                level.setBlockAndUpdate(stairs, Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH));
            }
        }
        level.setBlockAndUpdate(base.offset(0, 1, 10), Blocks.OAK_FENCE_GATE.defaultBlockState()
                .setValue(FenceGateBlock.FACING, Direction.SOUTH));
        level.setBlockAndUpdate(base.offset(-1, 1, 10), Blocks.OAK_FENCE.defaultBlockState());
        level.setBlockAndUpdate(base.offset(1, 1, 10), Blocks.OAK_FENCE.defaultBlockState());
        for (int side = 0; side < 2; side++) {
            var chest = base.offset(8 + side, 1, 10);
            level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH));
        }
        for (int side = 0; side < 2; side++) {
            var chest = base.offset(8 + side, 1, 10);
            level.setBlock(chest, level.getBlockState(chest)
                    .setValue(ChestBlock.TYPE, side == 0 ? ChestType.LEFT : ChestType.RIGHT), Block.UPDATE_CLIENTS);
        }
    }

    private static void furnishHome(ServerLevel level, BlockPos home) {
        level.setBlockAndUpdate(home, ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
        ((ResidentialAnchorBlockEntity) level.getBlockEntity(home)).setDimensions(7, 3);
        var bed = home.offset(-2, 1, -2);
        var foot = Blocks.BED.pick(net.minecraft.world.item.DyeColor.RED).defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
        level.setBlockAndUpdate(bed.south(), foot);
        level.setBlockAndUpdate(bed, foot.setValue(BedBlock.PART, BedPart.HEAD));
        level.setBlockAndUpdate(bed.east(4).south(), foot);
        level.setBlockAndUpdate(bed.east(4), foot.setValue(BedBlock.PART, BedPart.HEAD));
        level.setBlockAndUpdate(home.offset(-2, 1, -3), Blocks.TORCH.defaultBlockState());
        var plate = home.offset(-2, 1, 1);
        var plateBlock = ResidenciasDosAldeoes.IRON_PLATE.get();
        level.setBlockAndUpdate(plate, plateBlock.defaultBlockState());
        IronPlateBlock.add(level, plate, IronPlateBlock.Food.CAKE, 1);
        level.setBlockAndUpdate(plate.north(), plateBlock.defaultBlockState());
        var door = home.offset(3, 1, 2);
        var state = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.WEST);
        level.setBlockAndUpdate(door, state);
        level.setBlockAndUpdate(door.above(), state.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
    }

    private static Observation hire(GameTestHelper h, ServerLevel level, BlockPos home, BlockPos post, Profession job) {
        var worker = IsolatedGameTestArea.spawnVillager(h,
                home.south().above().subtract(h.absolutePos(BlockPos.ZERO)).subtract(OFFSET), OFFSET);
        worker.setAge(0);
        check("ok".equals(ResidenceData.get(level).link(level, home, worker)), "home link: " + job);
        // The smoker is used from the block in front, at the same height as the smoker.
        if (job == Profession.GRILL_COOK) post = post.above();
        level.setBlockAndUpdate(post, WorkModule.PROFESSIONAL.get(job).get().defaultBlockState());
        var station = ((WorkBlockEntity) level.getBlockEntity(post)).station();
        var boss = WorkerActor.get(level, new GameProfile(UUID.randomUUID(), "DistrictAudit"));
        boss.setPos(Vec3.atBottomCenterOf(post.south().above()));
        station.setItem(EmploymentData.PAYMENT, new ItemStack(Items.EMERALD, 64));
        check("ok".equals(Employment.hire(boss, station, worker.getUUID(), job)), "hiring " + job);
        ResidenceData.get(level).setResidentHunger(worker.getUUID(), 7);
        if (job == Profession.SOLDIER) station.military.putString("mode", "GUARD");
        var storage = post.east(2).above();
        level.setBlockAndUpdate(storage.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(storage, job.ordinal() % 2 == 0 ? Blocks.BARREL.defaultBlockState() : Blocks.CHEST.defaultBlockState());
        if (job == Profession.BAKER || job == Profession.GRILL_COOK) {
            var stock = (BaseContainerBlockEntity) level.getBlockEntity(storage);
            stock.setItem(0, new ItemStack(job == Profession.BAKER ? Items.WHEAT : Items.BEEF, 64));
        }
        if (job == Profession.GRILL_COOK) station.setItem(0, new ItemStack(Items.BEEF, 16));
        if (job == Profession.BAKER) station.setItem(0, new ItemStack(Items.WHEAT, 21));
        return new Observation(worker, station, home, level.getGameTime());
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new GameTestAssertException(net.minecraft.network.chat.Component.literal(message), 0);
    }

    private ResidentDistrictGameTests() {}
}
