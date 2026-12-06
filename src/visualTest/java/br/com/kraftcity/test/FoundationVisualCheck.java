package br.com.kraftcity.test;

import br.com.kraftcity.workforce.*;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.VillagerResidenceEvents;
import br.com.residenciasaldeoes.client.AnchorScreen;
import br.com.residenciasaldeoes.block.IronPlateBlock;
import br.com.residenciasaldeoes.block.IronPlateBlock.Food;
import br.com.residenciasaldeoes.client.ResidencePreview;
import br.com.residenciasaldeoes.network.ModNetwork;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Additional test-only scenes; never packaged in the installable JAR. */
public final class FoundationVisualCheck {
    private static final BlockPos FIRST = new BlockPos(30, -58, 8);
    private static final BlockPos SECOND = new BlockPos(40, -58, 8);
    private static final UUID WORKER = UUID.nameUUIDFromBytes("kraftcity-foundation-visual".getBytes(StandardCharsets.UTF_8));
    private static final BlockPos PLATES = new BlockPos(32, -58, 17);
    private static final BlockPos SERVINGS = new BlockPos(28, -58, 20);
    private static final List<Food> FOODS = List.of(Food.EMPTY, Food.BREAD, Food.ROAST, Food.CAKE);
    private static final List<Integer> PORTIONS = List.of(0, 3, 7, 4);
    private static int paletteDelay;
    private static ItemStack heldBeforeServingCapture=ItemStack.EMPTY;
    private FoundationVisualCheck() {}

    private static void open(ServerPlayer player, BlockPos pos) {
        var level = player.getLevel();
        player.teleportTo(level, pos.getX()+.5, -58, 10.5, 180F, 20F);
        ResidenciasDosAldeoes.ANCHOR.get().use(level.getBlockState(pos), level, pos, player,
                InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
    }

    private static void toggle(Minecraft mc) {
        if (!(mc.screen instanceof AnchorScreen)) throw new IllegalStateException("Preview GUI did not open");
        PaletteVisualCheck.limits(mc.screen).onPress();
    }

    @SuppressWarnings("unchecked")
    private static List<ModNetwork.PreviewEntry> previews() {
        try {
            var field = ResidencePreview.class.getDeclaredField("entries");
            field.setAccessible(true);
            return (List<ModNetwork.PreviewEntry>) field.get(null);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    public static void tick(Minecraft mc, int elapsedTicks) {
        int ticks = elapsedTicks - paletteDelay;
        var server = mc.getSingleplayerServer();
        var uuid = mc.player.getUUID();
        if (ticks == 590) server.execute(() -> {
            var level = server.overworld();
            for (int x=26; x<=44; x++) for (int z=4; z<=25; z++) level.setBlock(new BlockPos(x,-59,z), Blocks.STONE.defaultBlockState(), 3);
            for (BlockPos pos : List.of(FIRST, SECOND)) {
                level.setBlock(pos, ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState(), 3);
                ((br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity) level.getBlockEntity(pos)).setSize(5);
            }
            for (int i = 0; i < FOODS.size(); i++) {
                var plate = PLATES.east(2*i);
                level.setBlockAndUpdate(plate, ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState()
                        .setValue(IronPlateBlock.FOOD, FOODS.get(i)).setValue(IronPlateBlock.PORTIONS, PORTIONS.get(i)));
            }
            for (int servings=0;servings<=IronPlateBlock.CAPACITY;servings++) {
                for (var food : List.of(Food.BREAD,Food.ROAST)) {
                    var plate=SERVINGS.east(servings*2).south(food==Food.ROAST?3:0);
                    level.setBlockAndUpdate(plate,ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState()
                            .setValue(IronPlateBlock.FOOD,servings==0?Food.EMPTY:food)
                            .setValue(IronPlateBlock.PORTIONS,servings));
                }
            }
            WorkforceData.get(level).put(new WorkerRecord(WORKER, Optional.empty(), 0,
                    Optional.empty(), Optional.empty(), List.of(new ItemStack(Items.EMERALD, 3))));
            open(server.getPlayerList().getPlayer(uuid), FIRST);
        });
        if (ticks == 605 && !PaletteVisualCheck.captureReady(mc,"residential-off",0x174C2E)) {
            paletteDelay++;
            return;
        }
        if (ticks == 610) toggle(mc);
        if (ticks == 617 && (!previews().stream().anyMatch(entry -> entry.pos().equals(FIRST) && entry.permanent())
                || !PaletteVisualCheck.captureReady(mc,"residential-on",0x367A4A))) {
            if (++paletteDelay >= 100) throw new IllegalStateException("Residential palette synchronization timed out");
            return;
        }
        if (ticks == 620) {
            mc.player.closeContainer();
        }
        if (ticks == 630) server.execute(() -> open(server.getPlayerList().getPlayer(uuid), SECOND));
        if (ticks == 640) toggle(mc);
        if (ticks == 650) {
            mc.player.closeContainer();
            server.execute(() -> server.getPlayerList().getPlayer(uuid).teleportTo(server.overworld(),35.5,-54,22.5,180F,25F));
        }
        if (ticks == 680) {
            long visible = previews().stream().filter(e -> (e.pos().equals(FIRST)||e.pos().equals(SECOND)) && e.permanent()).count();
            if (visible != 2) throw new IllegalStateException("Both residence limits were not synchronized");
            Screenshot.grab(new File("../build"), "visual-kraftcity-limits-two.png", mc.getMainRenderTarget(), message -> {});
            server.execute(() -> {
                server.overworld().removeBlock(FIRST, false);
                VillagerResidenceEvents.syncPreviews(server.getPlayerList().getPlayer(uuid));
            });
        }
        if (ticks == 710) {
            if (previews().stream().anyMatch(e -> e.pos().equals(FIRST))) throw new IllegalStateException("Removed residence left a ghost preview");
            Screenshot.grab(new File("../build"), "visual-kraftcity-limits-removed.png", mc.getMainRenderTarget(), message -> {});
            server.execute(() -> open(server.getPlayerList().getPlayer(uuid), SECOND));
        }
        if (ticks == 730) toggle(mc);
        if (ticks == 735) {
            if (br.com.kraftcity.employment.client.LimitRenderer.mode(SECOND)
                    != br.com.kraftcity.logistics.LimitViews.Mode.DETECTION
                    || !PaletteVisualCheck.captureReady(mc,"residential-detection",0xC8CCD2)) {
                if (++paletteDelay >= 100) throw new IllegalStateException("Detection did not synchronize");
                return;
            }
            toggle(mc);
        }
        if (ticks == 740) {
            mc.player.closeContainer();
            server.execute(() -> server.getPlayerList().getPlayer(uuid).teleportTo(server.overworld(),35.5,-54,22.5,180F,25F));
        }
        if (ticks == 749) server.execute(() ->
                server.getPlayerList().getPlayer(uuid).teleportTo(server.overworld(),35.5,-56.8,21.5,180F,38F));
        if (ticks == 756) {
            for (int i = 0; i < FOODS.size(); i++) {
                var state = mc.level.getBlockState(PLATES.east(2*i));
                if (!state.is(ResidenciasDosAldeoes.IRON_PLATE.get()) || IronPlateBlock.food(state) != FOODS.get(i)
                        || state.getValue(IronPlateBlock.PORTIONS) != PORTIONS.get(i))
                    throw new IllegalStateException("Iron plate state did not reach the client");
            }
            Screenshot.grab(new File("../build"), "visual-iron-plate-foods.png", mc.getMainRenderTarget(), message -> {});
            System.out.println("IRON_PLATE_MODELS_PASSED");
        }
        if (ticks == 762) server.execute(() -> {
            var level=server.overworld();
            level.setBlockAndUpdate(new BlockPos(35,-51,28),Blocks.STONE.defaultBlockState());
            var player=server.getPlayerList().getPlayer(uuid);
            heldBeforeServingCapture=player.getMainHandItem().copy();
            player.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
            player.teleportTo(level,35.5,-50,28.5,180F,54F);
        });
        if (ticks == 780) {
            for (int servings=0;servings<=IronPlateBlock.CAPACITY;servings++) {
                for (var food : List.of(Food.BREAD,Food.ROAST)) {
                    var plate=SERVINGS.east(servings*2).south(food==Food.ROAST?3:0);
                    var state=mc.level.getBlockState(plate);
                    if (!state.is(ResidenciasDosAldeoes.IRON_PLATE.get()) || state.getValue(IronPlateBlock.PORTIONS)!=servings
                            || IronPlateBlock.food(state)!=(servings==0?Food.EMPTY:food))
                        throw new IllegalStateException("Plate progression missing on client at "+plate);
                }
            }
            if (!IndustryVisualCheck.captureReady("visual-iron-plate-serving-progression.png")) {
                paletteDelay++;
                return;
            }
            System.out.println("IRON_PLATE_SERVING_PROGRESSION_PASSED");
        }
        if (ticks == 784) server.execute(() -> {
            var player=server.getPlayerList().getPlayer(uuid);
            player.setItemInHand(InteractionHand.MAIN_HAND,heldBeforeServingCapture);
            player.teleportTo(server.overworld(),35.5,-54,22.5,180F,25F);
        });
        if (ticks == 795) {
            if (previews().stream().noneMatch(e -> e.pos().equals(SECOND) && !e.permanent())
                    || br.com.kraftcity.employment.client.LimitRenderer.mode(SECOND) != br.com.kraftcity.logistics.LimitViews.Mode.OFF) throw new IllegalStateException("Limits toggle did not synchronize");
            Screenshot.grab(new File("../build"), "visual-kraftcity-limits-off.png", mc.getMainRenderTarget(), message -> {});
            System.out.println("KRAFTCITY_LIMITS_TOGGLE_AND_REMOVAL_PASSED");
        }
        if(ticks>=795)EmploymentVisualCheck.tick(mc,ticks-25);
    }

    public static void verifyRestore(net.minecraft.server.level.ServerLevel level) {
        var worker = WorkforceData.get(level).worker(WORKER).orElseThrow(() -> new IllegalStateException("Worker lost on process restart"));
        if (worker.level()!=0 || worker.profession().isPresent() || worker.inventory().size()!=1
                || !worker.inventory().get(0).is(Items.EMERALD) || worker.inventory().get(0).getCount()!=3) {
            throw new IllegalStateException("Workforce inventory/state changed on process restart");
        }
        System.out.println("WORKFORCE_WORLD_RESTART_PASSED");
        for (int i = 0; i < FOODS.size(); i++) {
            var state = level.getBlockState(PLATES.east(2*i));
            if (!state.is(ResidenciasDosAldeoes.IRON_PLATE.get()) || IronPlateBlock.food(state) != FOODS.get(i)
                    || state.getValue(IronPlateBlock.PORTIONS) != PORTIONS.get(i))
                throw new IllegalStateException("Iron plate servings changed after restarting Forge");
        }
        System.out.println("IRON_PLATES_WORLD_RESTART_PASSED");
    }
}
