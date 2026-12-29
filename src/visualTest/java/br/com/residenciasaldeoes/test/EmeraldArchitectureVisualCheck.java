package br.com.residenciasaldeoes.test;

import br.com.kraftcity.test.VisualFrameProbe;
import br.com.kraftcity.test.VisualTestInput;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.File;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;

final class EmeraldArchitectureVisualCheck {
    private record View(String label, double x, double y, double z) {}
    // The converter faces north, with east on the block's right.
    private static final View[] VIEWS = {
        new View("frente", 0, .02, -2.45), new View("costas", 0, .02, 2.45),
        new View("direita", 2.45, .02, 0), new View("esquerda", -2.45, .02, 0),
        new View("topo", 0, 3.3, -.10), new View("isometrica", 2.12, 1.88, -2.32),
    };
    private static final BlockPos[] POSITIONS = {new BlockPos(8, -56, 4), new BlockPos(8, -56, 12)};
    private static final String[] LABELS = {"residencial", "conversor"};
    private static final VisualFrameProbe FRAMES = new VisualFrameProbe();
    private static boolean ready;
    private static int step;
    private static int settled;
    private static int waitTicks;
    private static Vec3 feet;
    private static float yaw;
    private static float pitch;

    private EmeraldArchitectureVisualCheck() {}

    static void tick(Minecraft client) {
        if (client.getOverlay() != null || client.screen != null && !(client.screen instanceof InventoryScreen)) return;
        if (++waitTicks > 1000) throw new IllegalStateException("Emerald block pictures did not complete at step " + step);
        var server = client.getSingleplayerServer();
        var playerId = client.player.getUUID();
        if (!ready) {
            ready = true;
            client.options.fov().set(42);
            VisualTestInput.setHudHidden(client, true);
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(playerId);
                var world = player.level();
                world.getGameRules().set(GameRules.SPAWN_MOBS, false, server);
                world.setDayTime(5700);
                world.setWeatherParameters(100000, 0, false, false);
                player.setGameMode(GameType.SPECTATOR);
                for (var stand : POSITIONS) {
                    for (var block : BlockPos.betweenClosed(stand.offset(-4, -1, -4), stand.offset(4, -1, 4))) {
                        world.setBlockAndUpdate(block, Blocks.SMOOTH_STONE.defaultBlockState());
                    }
                }
                world.setBlockAndUpdate(POSITIONS[0], ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState()
                        .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
                world.setBlockAndUpdate(POSITIONS[1], ResidenciasDosAldeoes.EMERALD_CHEST.get().defaultBlockState()
                        .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
                player.getInventory().setItem(9, new ItemStack(ResidenciasDosAldeoes.ANCHOR.get()));
                player.getInventory().setItem(10, new ItemStack(ResidenciasDosAldeoes.EMERALD_CHEST.get()));
                player.getInventory().setItem(11, new ItemStack(ResidenciasDosAldeoes.REINFORCED_DOOR.get()));
            });
            return;
        }
        if (step < VIEWS.length * POSITIONS.length) {
            var view = VIEWS[step % VIEWS.length];
            var block = step / VIEWS.length;
            if (feet == null) {
                var focus = Vec3.atCenterOf(POSITIONS[block]);
                feet = focus.add(view.x(), view.y() - client.player.getEyeHeight(), view.z());
                yaw = (float) Math.toDegrees(Math.atan2(view.x(), -view.z()));
                pitch = (float) Math.toDegrees(Math.atan2(view.y(), Math.hypot(view.x(), view.z())));
                var destination = feet;
                var heading = yaw;
                var tilt = pitch;
                server.execute(() -> relocate(server.getPlayerList().getPlayer(playerId), destination, heading, tilt));
                return;
            }
            if (client.player.position().distanceToSqr(feet) > .02
                    || Math.abs(net.minecraft.util.Mth.wrapDegrees(client.player.getYRot() - yaw)) > 1
                    || Math.abs(client.player.getXRot() - pitch) > 1
                    || !client.level.getBlockState(POSITIONS[block]).is(block == 0 ? ResidenciasDosAldeoes.ANCHOR.get()
                            : ResidenciasDosAldeoes.EMERALD_CHEST.get())) {
                settled = 0;
                return;
            }
            if (++settled < 12) return;
            var label = LABELS[block] + "-" + view.label();
            if (!FRAMES.check(client, frame -> {
                if (!containsBlockPalette(frame)) return false;
                VisualFrameProbe.save(frame, captureName(label));
                return true;
            })) return;
            step++;
            feet = null;
            settled = 0;
            return;
        }
        if (step == VIEWS.length * POSITIONS.length) {
            VisualTestInput.setHudHidden(client, false);
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(playerId);
                player.setGameMode(GameType.SURVIVAL);
                relocate(player, Vec3.atBottomCenterOf(POSITIONS[0].north(3)), 0, 12);
                player.inventoryMenu.broadcastChanges();
            });
            step++;
            return;
        }
        if (!(client.screen instanceof InventoryScreen)) {
            if (!client.player.getInventory().getItem(9).is(ResidenciasDosAldeoes.ANCHOR.get().asItem())
                    || !client.player.getInventory().getItem(10).is(ResidenciasDosAldeoes.EMERALD_CHEST.get().asItem())) return;
            client.setScreen(new InventoryScreen(client.player));
            return;
        }
        if (++settled == 10) capture(client, "inventario");
        if (settled >= 22) {
            System.out.println("EMERALD_ARCHITECTURE_CLIENT_PASSED 13 captures");
            client.stop();
        }
    }

    private static void relocate(ServerPlayer player, Vec3 destination, float yaw, float pitch) {
        player.teleportTo(player.level(), destination.x, destination.y, destination.z, Set.of(), yaw, pitch, true);
    }

    private static void capture(Minecraft client, String label) {
        Screenshot.grab(new File("../build"), captureName(label), client.getMainRenderTarget(), 1, message -> {});
    }

    private static String captureName(String label) {
        return System.getProperty("kraftcity.emeraldArchitecture") + "-" + label + ".png";
    }

    private static boolean containsBlockPalette(NativeImage frame) {
        int emerald = 0;
        int gold = 0;
        int samples = 0;
        var width = frame.getWidth();
        var height = frame.getHeight();
        for (int y = height * 3 / 10; y < height * 7 / 10; y += 6) {
            for (int x = width * 3 / 8; x < width * 5 / 8; x += 6) {
                int pixel = frame.getPixel(x, y);
                int red = net.minecraft.util.ARGB.red(pixel);
                int green = net.minecraft.util.ARGB.green(pixel);
                int blue = net.minecraft.util.ARGB.blue(pixel);
                if (green > red + 12 && blue > red + 6 && green >= blue) emerald++;
                if (red > green + 7 && green > blue + 13) gold++;
                samples++;
            }
        }
        return emerald * 20 >= samples && gold * 20 >= samples;
    }
}
