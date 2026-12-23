package br.com.kraftcity.test;

import net.minecraft.core.registries.BuiltInRegistries;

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
    private static final BlockPos FRACTIONAL_ROAST = PLATES.west(2);
    private static final BlockPos SERVINGS = new BlockPos(28, -58, 20);
    private static final List<Food> FOODS = List.of(Food.EMPTY, Food.BREAD, Food.ROAST, Food.CAKE);
    private static final List<Integer> PORTIONS = List.of(0, 3, 7, 4);
    private static final List<String> WOODS=List.of("oak","spruce","birch","jungle","acacia","dark_oak","mangrove","crimson","warped");
    private static final BlockPos STUMPS=new BlockPos(27,-58,30);
    private static int paletteDelay;
    private static int offSyncWait;
    private static ItemStack heldBeforeServingCapture=ItemStack.EMPTY;
    private FoundationVisualCheck() {}

    private static void open(ServerPlayer player, BlockPos pos) {
        var level = player.level();
        player.teleportTo(level, pos.getX()+.5, -58, 10.5, java.util.Set.of(), 180F, 20F, true);
        br.com.kraftcity.test.ForgeFixtures.useBlock(level.getBlockState(pos), level, pos, player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
    }

    private static void toggle(Minecraft mc) {
        if (!(mc.screen instanceof AnchorScreen)) throw new IllegalStateException("Preview GUI did not open");
        PaletteVisualCheck.limits(mc.screen).onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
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
                ((br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity) level.getBlockEntity(pos)).setDimensions(5, 5);
            }
            for (int i = 0; i < FOODS.size(); i++) {
                var plate = PLATES.east(2*i);
                level.setBlockAndUpdate(plate, ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState()
                        .setValue(IronPlateBlock.FOOD, FOODS.get(i)).setValue(IronPlateBlock.PORTIONS, PORTIONS.get(i)));
            }
            for (int servings=0;servings<=IronPlateBlock.CAPACITY;servings++) {
                for (var food : List.of(Food.BREAD,Food.ROAST)) {
                    var plate=SERVINGS.east(servings*2).south(food==Food.ROAST?3:0);
                    level.setBlockAndUpdate(plate, ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
                    if (servings > 0) {
                        IronPlateBlock.add(level, plate, food, food.itemsPerPlate());
                        for (int removed = servings; removed < IronPlateBlock.CAPACITY; removed++) {
                            IronPlateBlock.take(level, plate);
                        }
                    }
                }
            }
            level.setBlockAndUpdate(FRACTIONAL_ROAST, ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
            IronPlateBlock.add(level, FRACTIONAL_ROAST, Food.ROAST, 1);
            IronPlateBlock.take(level, FRACTIONAL_ROAST);
            for(int i=0;i<WOODS.size();i++){
                var stump=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.fromNamespaceAndPath("residenciasaldeoes",WOODS.get(i)+"_stump"));
                var post=STUMPS.east(i*2);
                var table=post.south(3);
                level.setBlockAndUpdate(post.below(),Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(table.below(),Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(post,stump.defaultBlockState());
                level.setBlockAndUpdate(table,stump.defaultBlockState().setValue(br.com.residenciasaldeoes.block.StumpBlock.TABLE,true));
                if(i%2==0){
                    int portions=switch(i){case 0->7;case 2->4;case 4->1;default->0;};
                    level.setBlockAndUpdate(table.above(),ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState()
                            .setValue(IronPlateBlock.FOOD,portions==0?Food.EMPTY:Food.CAKE)
                            .setValue(IronPlateBlock.PORTIONS,portions));
                }
            }
            WorkforceData.get(level).put(new WorkerRecord(WORKER, Optional.empty(), 0,
                    Optional.empty(), Optional.empty(), List.of(new ItemStack(Items.EMERALD, 3))));
            open(server.getPlayerList().getPlayer(uuid), FIRST);
        });
        if (ticks == 600) {
            if (previews().stream().filter(entry -> (entry.pos().equals(FIRST) || entry.pos().equals(SECOND))
                    && entry.permanent()).count() != 2) {
                if (++paletteDelay >= 100) throw new IllegalStateException("New homes did not show area limits");
                return;
            }
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(uuid);
                for (var pos : List.of(FIRST, SECOND))
                    ModNetwork.setPreviewMode(player, player.level().dimension().identifier(), pos,
                            br.com.kraftcity.logistics.LimitViews.Mode.OFF);
                VillagerResidenceEvents.syncPreviews(player);
            });
        }
        if (ticks == 605 && (br.com.kraftcity.employment.client.LimitRenderer.mode(FIRST)
                != br.com.kraftcity.logistics.LimitViews.Mode.OFF
                || !PaletteVisualCheck.captureReady(mc,"residential-off",0x174C2E))) {
            if (++paletteDelay >= 100) throw new IllegalStateException("Residential off choice did not synchronize");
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
            server.execute(() -> server.getPlayerList().getPlayer(uuid).teleportTo(server.overworld(),35.5,-54,22.5, java.util.Set.of(),180F,25F, true));
        }
        if (ticks == 680) {
            long visible = previews().stream().filter(e -> (e.pos().equals(FIRST)||e.pos().equals(SECOND)) && e.permanent()).count();
            if (visible != 2) throw new IllegalStateException("Both residence limits were not synchronized");
            Screenshot.grab(new File("../build"), "visual-kraftcity-limits-two.png", mc.getMainRenderTarget(), 1, message -> {});
            server.execute(() -> {
                server.overworld().removeBlock(FIRST, false);
                VillagerResidenceEvents.syncPreviews(server.getPlayerList().getPlayer(uuid));
            });
        }
        if (ticks == 710) {
            if (previews().stream().anyMatch(e -> e.pos().equals(FIRST))) throw new IllegalStateException("Removed residence left a ghost preview");
            Screenshot.grab(new File("../build"), "visual-kraftcity-limits-removed.png", mc.getMainRenderTarget(), 1, message -> {});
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
        if (ticks == 736) {
            if (previews().stream().noneMatch(e -> e.pos().equals(SECOND) && !e.permanent())
                    || br.com.kraftcity.employment.client.LimitRenderer.mode(SECOND) != br.com.kraftcity.logistics.LimitViews.Mode.OFF) {
                if (++offSyncWait >= 100) throw new IllegalStateException("Limits toggle did not synchronize");
                paletteDelay++;
                return;
            }
        }
        if (ticks == 740) {
            mc.player.closeContainer();
            server.execute(() -> server.getPlayerList().getPlayer(uuid).teleportTo(server.overworld(),35.5,-54,22.5, java.util.Set.of(),180F,25F, true));
        }
        if (ticks == 749) server.execute(() ->
                server.getPlayerList().getPlayer(uuid).teleportTo(server.overworld(),35.5,-56.8,21.5, java.util.Set.of(),180F,38F, true));
        if (ticks == 756) {
            for (int i = 0; i < FOODS.size(); i++) {
                var state = mc.level.getBlockState(PLATES.east(2*i));
                if (!state.is(ResidenciasDosAldeoes.IRON_PLATE.get()) || IronPlateBlock.food(state) != FOODS.get(i)
                        || state.getValue(IronPlateBlock.PORTIONS) != PORTIONS.get(i))
                    throw new IllegalStateException("Iron plate state did not reach the client");
            }
            Screenshot.grab(new File("../build"), "visual-iron-plate-foods.png", mc.getMainRenderTarget(), 1, message -> {});
            System.out.println("IRON_PLATE_MODELS_PASSED");
        }
        if (ticks == 762) server.execute(() -> {
            var level=server.overworld();
            level.setBlockAndUpdate(new BlockPos(35,-51,28),Blocks.STONE.defaultBlockState());
            var player=server.getPlayerList().getPlayer(uuid);
            heldBeforeServingCapture=player.getMainHandItem().copy();
            player.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
            player.teleportTo(level,35.5,-50,28.5, java.util.Set.of(),180F,54F, true);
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
            var level=server.overworld();
            level.setBlockAndUpdate(new BlockPos(36,-53,41),Blocks.STONE.defaultBlockState());
            player.teleportTo(level,36.5,-52,41.5, java.util.Set.of(),180F,35F, true);
        });
        if (ticks == 804) {
            var middle=STUMPS.east(4).south(3).above();
            var state=mc.level.getBlockState(middle);
            if (!state.is(ResidenciasDosAldeoes.IRON_PLATE.get())||state.getValue(IronPlateBlock.PORTIONS)!=4
                    ||!IndustryVisualCheck.captureReady("visual-short-stumps-and-cake.png")) {
                paletteDelay++;
                return;
            }
            System.out.println("SHORT_STUMPS_AND_REDUCED_CAKE_RENDERED");
        }
        if (ticks == 810) server.execute(() -> {
            var player=server.getPlayerList().getPlayer(uuid);
            player.setItemInHand(InteractionHand.MAIN_HAND,heldBeforeServingCapture);
            player.teleportTo(server.overworld(),35.5,-54,22.5, java.util.Set.of(),180F,25F, true);
        });
        if (ticks == 830) {
            if (br.com.kraftcity.employment.client.LimitRenderer.mode(SECOND) != br.com.kraftcity.logistics.LimitViews.Mode.OFF)
                throw new IllegalStateException("Limits did not remain off");
            Screenshot.grab(new File("../build"), "visual-kraftcity-limits-off.png", mc.getMainRenderTarget(), 1, message -> {});
            System.out.println("KRAFTCITY_LIMITS_TOGGLE_AND_REMOVAL_PASSED");
        }
        if(ticks>=830)EmploymentVisualCheck.tick(mc,ticks-60);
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
        for(int i=0;i<WOODS.size();i++){
            var post=STUMPS.east(2*i);
            var shortPost=level.getBlockState(post);
            var table=level.getBlockState(post.south(3));
            if(!(shortPost.getBlock() instanceof br.com.residenciasaldeoes.block.StumpBlock)
                    ||!table.is(shortPost.getBlock())||!br.com.residenciasaldeoes.block.StumpBlock.isTable(table)
                    ||!net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(shortPost.getBlock()).getPath().equals(WOODS.get(i)+"_stump"))
                throw new IllegalStateException("Stump or table composition changed after reopening");
        }
        var cake=level.getBlockState(STUMPS.south(3).above());
        if(IronPlateBlock.food(cake)!=Food.CAKE||cake.getValue(IronPlateBlock.PORTIONS)!=7)
            throw new IllegalStateException("Cake with table vanished after re-opening");
        System.out.println("SHORT_STUMPS_AND_CAKE_WORLD_RESTART_PASSED");
        if (IronPlateBlock.bites(level.getBlockState(FRACTIONAL_ROAST)) != 0
                || IronPlateBlock.needed(level.getBlockState(FRACTIONAL_ROAST), Food.ROAST) != 4
                || IronPlateBlock.add(level, FRACTIONAL_ROAST, Food.ROAST, 4) != 4
                || IronPlateBlock.bites(level.getBlockState(FRACTIONAL_ROAST)) != 6)
            throw new IllegalStateException("Fractional roast changed after restarting Forge");
        for (int bite = 0; bite < 6; bite++) {
            if (IronPlateBlock.take(level, FRACTIONAL_ROAST) != Food.ROAST)
                throw new IllegalStateException("Restart removed a paid roast bite");
        }
        if (IronPlateBlock.take(level, FRACTIONAL_ROAST) != Food.EMPTY
                || IronPlateBlock.needed(level.getBlockState(FRACTIONAL_ROAST), Food.BREAD) != 7)
            throw new IllegalStateException("Restart created extra roast credit");
        System.out.println("FRACTIONAL_ROAST_WORLD_RESTART_PASSED");
        System.out.println("IRON_PLATES_WORLD_RESTART_PASSED");
    }
}
