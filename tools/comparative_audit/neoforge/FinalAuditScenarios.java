package br.com.kraftcity.employment;

import br.com.kraftcity.compat.WorkerActor;
import br.com.kraftcity.military.Military;
import br.com.residenciasaldeoes.data.ResidenceData;
import net.minecraft.world.level.block.BedBlock;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.block.IronPlateBlock;
import br.com.residenciasaldeoes.block.IronPlateBlock.Food;
import br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;

/** Physical housing and deliberate interruptions for the final city audit only. */
final class FinalAuditScenarios {
    private static final int STREET_Y = 64;
    private static final GameProfile FIXTURE_BUILDER =
        new GameProfile(UUID.fromString("88830601-5f0e-421a-a051-d1b679e54744"), "AuditBuilder");
    private static final Food[] FOODS = { Food.BREAD, Food.ROAST, Food.CAKE };
    private static final BlockPos PUBLIC_PLATE = new BlockPos(99, 65, 55);
    private static final BlockPos RELOCATED_PLATE = PUBLIC_PLATE.south();

    private FinalAuditScenarios() {}

    static int height(int layout) {
        return switch (layout) {
            case 1, 2, 6 -> 4;
            case 3, 5 -> 8;
            case 4 -> 12;
            default -> 0;
        };
    }

    static BlockPos home(ServerLevel level, BlockPos anchor, int layout, boolean urban, int index, int cohort) {
        int upperFloor = anchor.getY();
        int lowerFloor = layout == 6 ? STREET_Y - 4 : STREET_Y;
        Block floor = urban ? Blocks.OAK_PLANKS : Blocks.SMOOTH_STONE;
        Block walls = urban ? Blocks.STRIPPED_SPRUCE_WOOD : Blocks.SMOOTH_STONE;
        for (int y = lowerFloor; y <= upperFloor; y += 4) {
            var center = anchor.atY(y);
            fill(level, center.offset(-4, 0, -3), center.offset(4, 0, 3), floor);
            fill(level, center.offset(-4, 1, -3), center.offset(4, 3, 3), Blocks.AIR);
            for (int height = 1; height <= 3; height++) {
                var row = center.above(height);
                fill(level, row.offset(-4, 0, -3), row.offset(4, 0, -3), walls);
                if (urban || layout == 6 || (layout & 1) != 0) {
                    fill(level, row.offset(-4, 0, 3), row.offset(4, 0, 3), walls);
                    fill(level, row.offset(-4, 0, -2), row.offset(-4, 0, 2), walls);
                    fill(level, row.offset(4, 0, -2), row.offset(4, 0, 2), walls);
                }
            }
            fill(level, center.offset(-3, 1, 2), center.offset(3, 1, 2), Blocks.AIR);
        }
        door(level, anchor.atY(STREET_Y + 1).north(3), Direction.NORTH);
        if (layout == 0 || layout == 7) {
            door(level, anchor.atY(STREET_Y + 1).south(3), Direction.SOUTH);
        }
        if (layout == 7) {
            var entrance = anchor.atY(STREET_Y + 1).north(3);
            door(level, entrance.east(), Direction.NORTH);
            level.setBlockAndUpdate(entrance.north(2), Blocks.OAK_FENCE_GATE.defaultBlockState()
                .setValue(FenceGateBlock.FACING, Direction.NORTH));
            for (int x : new int[]{-1, 1}) level.setBlockAndUpdate(entrance.north(2).east(x), Blocks.OAK_FENCE.defaultBlockState());
        }
        for (int y = lowerFloor; y < upperFloor; y += 4) {
            if (layout == 2 || layout == 4 || layout == 5 && y > STREET_Y || layout == 6 && y < STREET_Y) {
                ladders(level, anchor.offset(-3, 0, 2), y, y + 4);
            } else {
                stairwell(level, anchor, y, ((y - lowerFloor) / 4 & 1) == 0);
            }
        }
        if (urban || layout == 4) {
            fill(level, anchor.offset(-4, 4, -3), anchor.offset(4, 4, 3), Blocks.SPRUCE_PLANKS);
            if (layout == 4) ladders(level, anchor.offset(-3, 0, 2), upperFloor, upperFloor + 4);
        }

        level.setBlockAndUpdate(anchor, ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
        ((ResidentialAnchorBlockEntity) level.getBlockEntity(anchor)).setDimensions(9, 8);
        var bed = anchor.east().above();
        ComparativeCityAudit.placeBed(level, bed, Direction.EAST);
        int surface = Math.floorMod(index + 3 * cohort, 8);
        var plate = switch (surface) {
            case 0 -> anchor.offset(2, 1, 1);
            case 1 -> anchor.offset(3, 1, 2);
            case 2 -> anchor.offset(2, 1, 2);
            case 3 -> anchor.offset(3, 1, 0);
            case 4, 5, 6 -> anchor.offset(-2, 2, 1);
            default -> anchor.offset(1, 1, -1);
        };
        if (surface == 4 || surface == 5) {
            var slabType = surface == 4 ? SlabType.BOTTOM : SlabType.TOP;
            level.setBlockAndUpdate(plate.below(), Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, slabType));
        } else if (surface == 6) {
            level.setBlockAndUpdate(plate.below(), Blocks.STONE.defaultBlockState());
        }
        plate(level, plate, FOODS[(index + cohort) % FOODS.length]);
        if (urban) {
            level.setBlockAndUpdate(anchor.offset(3, 1, -1), Blocks.BARREL.defaultBlockState());
            level.setBlockAndUpdate(anchor.atY(STREET_Y + 1).offset(-3, 0, -4), Blocks.LANTERN.defaultBlockState());
        }
        return bed;
    }

    private static void stairwell(ServerLevel level, BlockPos anchor, int y, boolean eastbound) {
        Direction direction = eastbound ? Direction.EAST : Direction.WEST;
        int first = eastbound ? -3 : 3;
        // The first tread still needs an open shaft on the floor above it.
        // The next two cells are already cleared by the tread headroom below.
        level.setBlockAndUpdate(anchor.offset(first, 0, -2).atY(y + 4), Blocks.AIR.defaultBlockState());
        for (int step = 0; step < 4; step++) {
            var stair = anchor.offset(first + direction.getStepX() * step, 0, -2).atY(y + step + 1);
            level.setBlockAndUpdate(stair.above(), Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(stair.above(2), Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(stair, Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, direction));
        }
    }

    private static void ladders(ServerLevel level, BlockPos shaft, int from, int to) {
        for (int y = from + 1; y <= to; y++) {
            var rung = shaft.atY(y);
            level.setBlockAndUpdate(rung.west(), Blocks.SPRUCE_PLANKS.defaultBlockState());
            level.setBlockAndUpdate(rung, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.EAST));
        }
    }

    private static void door(ServerLevel level, BlockPos pos, Direction direction) {
        var door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, direction);
        level.setBlockAndUpdate(pos, door);
        level.setBlockAndUpdate(pos.above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
    }

    private static void fill(ServerLevel level, BlockPos min, BlockPos max, Block block) {
        for (var pos : BlockPos.betweenClosed(min, max)) level.setBlockAndUpdate(pos, block.defaultBlockState());
    }

    static void plate(ServerLevel level, BlockPos pos, Food food) {
        var actor = WorkerActor.get(level, FIXTURE_BUILDER);
        var plate = ResidenciasDosAldeoes.IRON_PLATE.get();
        actor.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(plate));
        var support = pos.below();
        var hit = new BlockHitResult(Vec3.atCenterOf(support), Direction.UP, support, false);
        var context = new BlockPlaceContext(new UseOnContext(actor, InteractionHand.MAIN_HAND, hit));
        var state = plate.getStateForPlacement(context);
        if (state == null || !state.canSurvive(level, pos)) {
            LogUtils.getLogger().info("FINAL_AUDIT_PLATE_SUPPORT pos={} support={} supported=false", pos, level.getBlockState(support));
            return;
        }
        level.setBlockAndUpdate(pos, state);
        int items = switch (food) {
            case CAKE -> 1;
            case ROAST -> 5;
            default -> 7;
        };
        IronPlateBlock.add(level, pos, food, items);
    }

    static void military(EmploymentData.Station station, int cohort, boolean archer) {
        var modes = Military.Mode.values();
        var shifts = Military.Shift.values();
        station.military.putString("mode", modes[(cohort + (archer ? 1 : 0)) % modes.length].name());
        station.military.putString("shift", shifts[cohort % shifts.length].name());
    }

    static void publicWorks(ServerLevel level) {
        for (int x = 15; x <= 305; x += 25) {
            var road = new BlockPos(x, STREET_Y, 26);
            fill(level, road.north(10), road.south(11), Blocks.GRAVEL);
            fill(level, road.east().north(10), road.east(2).south(11), Blocks.GRAVEL);
            fill(level, road.offset(-2, 1, -7), road.offset(-2, 1, 6), Blocks.MOSSY_COBBLESTONE_WALL);
        }
        for (int lane = -2; lane <= 2; lane++) {
            var west = new BlockPos(92, STREET_Y, 44 + lane);
            fill(level, west, west.east(18), Blocks.AIR);
            fill(level, west.below(), west.east(18).below(), Blocks.WATER);
            if (lane == 0 || lane == 1) fill(level, west, west.east(18), Blocks.SPRUCE_PLANKS);
        }
        for (int i = 0; i < 6; i++) {
            var base = new BlockPos(86 + i, STREET_Y + 1, 60);
            fill(level, base, base.above(Math.min(i, 5 - i)), Blocks.GRASS_BLOCK);
        }
    }

    private static void retryLowerSlabPlacement(ServerLevel level) {
        for (var residence : ResidenceData.get(level).homes()) {
            var pos = residence.pos.offset(-2, 2, 1);
            var support = level.getBlockState(pos.below());
            if (support.getBlock() instanceof SlabBlock && support.getValue(SlabBlock.TYPE) == SlabType.BOTTOM
                && level.isEmptyBlock(pos)) plate(level, pos, Food.BREAD);
        }
    }

    private static void rotateMilitary(ServerLevel level, long day) {
        var modes = Military.Mode.values();
        var shifts = Military.Shift.values();
        for (var station : EmploymentData.get(level).stations()) {
            if (station.profession != Profession.SOLDIER) continue;
            int variant = Math.floorMod(station.pos.getX() / 100 + (int) (day / 3), modes.length);
            station.military.putString("mode", modes[variant].name());
            station.military.putString("shift", shifts[(int) (day % shifts.length)].name());
            station.setChanged();
        }
        LogUtils.getLogger().info("FINAL_AUDIT_EVENT day={} military settings rotated", day);
    }

    private static void moveBed(ServerLevel level, long day) {
        var from = new BlockPos(98, 65, 58);
        var to = new BlockPos(98, 65, 55);
        var state = level.getBlockState(from);
        if (!(state.getBlock() instanceof BedBlock) || state.getValue(BedBlock.OCCUPIED)
            || !level.isEmptyBlock(to) || !level.isEmptyBlock(to.south())) return;
        level.setBlockAndUpdate(from.south(), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(from, Blocks.AIR.defaultBlockState());
        ComparativeCityAudit.placeBed(level, to, Direction.SOUTH);
        LogUtils.getLogger().info("FINAL_AUDIT_EVENT day={} movedBed={} to={}", day, from, to);
    }

    private static void setDistrictLoaded(ServerLevel level, long day, boolean load) {
        for (int x = 16; x <= 21; x++) for (int z = 4; z <= 7; z++) level.setChunkForced(x, z, load);
        LogUtils.getLogger().info("FINAL_AUDIT_EVENT day={} districtTickets={}", day, load);
    }

    static void events(ServerLevel level, long time, long day, boolean urban) {
        if (time == 250 && day == 0) retryLowerSlabPlacement(level);
        if (time == 1000) rotateMilitary(level, day);
        if (time == 5500 && day == 3) moveBed(level, day);
        if (time == 3600 && day % 5 == 4) setDistrictLoaded(level, day, false);
        if (time == 4100 && day % 5 == 4) {
            var representative = new BlockPos(19 * 16 + 8, STREET_Y, 6 * 16 + 8);
            LogUtils.getLogger().info("FINAL_AUDIT_CHUNK day={} entityTicking={}", day, level.isPositionEntityTicking(representative));
        }
        if (time == 4300 && day % 5 == 4) setDistrictLoaded(level, day, true);
        if (time == 6500 && day % 4 == 2) {
            level.setBlockAndUpdate(PUBLIC_PLATE, Blocks.AIR.defaultBlockState());
            plate(level, RELOCATED_PLATE, Food.CAKE);
            LogUtils.getLogger().info("FINAL_AUDIT_EVENT day={} movedPlate={} to={}", day, PUBLIC_PLATE, RELOCATED_PLATE);
        }
        if (time == 1500 && day % 4 == 3) {
            level.setBlockAndUpdate(RELOCATED_PLATE, Blocks.AIR.defaultBlockState());
            plate(level, PUBLIC_PLATE, Food.ROAST);
        }
        if (time == 5600 && day % 5 == 2) {
            for (var station : EmploymentData.get(level).stations()) {
                if (station.profession != Profession.LUMBERJACK) continue;
                var tool = station.getItem(EmploymentData.TOOL);
                if (!tool.isEmpty()) {
                    station.industry.store("audit_tool", ItemStack.CODEC, tool.copy());
                    station.setItem(EmploymentData.TOOL, ItemStack.EMPTY);
                }
            }
        }
        if (time == 7000 && day % 5 == 2) {
            for (var station : EmploymentData.get(level).stations()) {
                if (!station.industry.contains("audit_tool")) continue;
                var saved = station.industry.read("audit_tool", ItemStack.CODEC).orElse(ItemStack.EMPTY);
                if (station.getItem(EmploymentData.TOOL).isEmpty()) station.setItem(EmploymentData.TOOL, saved);
                station.industry.remove("audit_tool");
            }
        }
        if (urban && time == 5000 && day % 3 == 1)
            level.setBlockAndUpdate(new BlockPos(101, STREET_Y + 1, 44), Blocks.STONE.defaultBlockState());
        if (urban && time == 7400 && day % 3 == 1)
            level.setBlockAndUpdate(new BlockPos(101, STREET_Y + 1, 44), Blocks.AIR.defaultBlockState());
    }
}
