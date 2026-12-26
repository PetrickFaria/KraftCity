package br.com.kraftcity.test;

import com.mojang.logging.LogUtils;
import java.io.File;
import java.util.Arrays;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

/** Replay fixed camera views in a saved city on the real graphical NeoForge client. */
@EventBusSubscriber(modid = "residenciasaldeoes", value = net.neoforged.api.distmarker.Dist.CLIENT)
public final class FinalCityVisualAudit {
    private static final String WORLD = System.getProperty("kraftcity.auditCityClient", "");
    private static final String LABEL = System.getProperty("kraftcity.auditCityLabel", "local");
    private static final int WARMUP = 25;
    private static final int SAMPLES = 60;
    private static final Camera[] VIEWS = {
        new Camera("single-door", 101.5, 67, 46.5, 0, 14),
        new Camera("single-door-high", 111.5, 73, 59.5, 121, 32),
        new Camera("apartments", 132.5, 74, 36.5, 0, 15),
        new Camera("workshops", 221.5, 70, 76.5, 0, 15),
        new Camera("construction-near", 285.5, 68, 54.5, 166, 10),
        new Camera("construction-far", 296.5, 73, 68.5, 152, 14),
    };
    private static final long[] INTERVALS = new long[SAMPLES];
    private static int view, frames, wait;
    private static long previousFrame;
    private static boolean opened, capturing, finished;
    private static volatile boolean positioned;
    private record Camera(String name, double x, double y, double z, float yaw, float pitch) {}

    private FinalCityVisualAudit() {}

    public static boolean enabled() {
        return !WORLD.isEmpty();
    }

    public static void tick(Minecraft mc) {
        if (!opened && mc.screen instanceof TitleScreen title) {
            opened = true;
            mc.createWorldOpenFlows().openWorld(WORLD, () -> mc.setScreen(title));
        }
        if (mc.player == null || mc.getSingleplayerServer() == null || finished) return;
        if (view == VIEWS.length) {
            finished = true;
            LogUtils.getLogger().info("FINAL_AUDIT_CLIENT_END label={} world={} views={} sodium={} iris={} emf={} etf={} shaderActive={} packs={}",
                LABEL, WORLD, view, ModList.get().isLoaded("sodium"), ModList.get().isLoaded("iris"),
                ModList.get().isLoaded("entity_model_features"), ModList.get().isLoaded("entity_texture_features"),
                shaderActive(), mc.getResourcePackRepository().getSelectedIds());
            mc.stop();
            return;
        }
        if (capturing) return;
        var camera = VIEWS[view];
        if (wait++ == 0) {
            positioned = false;
            var playerId = mc.player.getUUID();
            var server = mc.getSingleplayerServer();
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(playerId);
                player.setGameMode(net.minecraft.world.level.GameType.SPECTATOR);
                player.teleportTo(player.level(), camera.x, camera.y, camera.z, Set.of(), camera.yaw, camera.pitch, true);
                positioned = true;
            });
        }
        var destination = BlockPos.containing(camera.x, camera.y, camera.z);
        if (wait >= 40 && positioned && mc.player.distanceToSqr(camera.x, camera.y, camera.z) < .001
                && mc.level != null && mc.level.hasChunkAt(destination)) {
            LogUtils.getLogger().info("FINAL_AUDIT_CAMERA_READY label={} view={}", LABEL, camera.name);
            capturing = true;
            frames = 0;
            previousFrame = 0;
        } else if (wait > 500) {
            throw new IllegalStateException("Audit camera " + camera.name + " did not load at " + destination
                + ". Client position " + mc.player.position() + ", teleport processed " + positioned);
        }
    }

    private static boolean shaderActive() {
        if (!ModList.get().isLoaded("iris")) return false;
        try {
            var api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            var instance = api.getMethod("getInstance").invoke(null);
            return (Boolean) api.getMethod("isShaderPackInUse").invoke(instance);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Could not verify the active shader pack", error);
        }
    }

    @SubscribeEvent
    public static void capture(RenderFrameEvent.Post event) {
        if (!capturing || finished) return;
        long now = System.nanoTime();
        int at = frames++ - WARMUP;
        if (at >= 0) INTERVALS[at] = now - previousFrame;
        previousFrame = now;
        if (at != SAMPLES - 1) return;
        var client = Minecraft.getInstance();
        String name = VIEWS[view].name;
        long total = Arrays.stream(INTERVALS).sum();
        var sorted = INTERVALS.clone();
        Arrays.sort(sorted);
        LogUtils.getLogger().info("FINAL_AUDIT_FRAME label={} view={} frames={} fps={} p95Ms={}",
            LABEL, name, SAMPLES, SAMPLES * 1e9 / total, sorted[(int) Math.ceil(SAMPLES * .95) - 1] / 1e6);
        Screenshot.grab(new File("../build"), "audit-" + LABEL + "-" + name + ".png", client.getMainRenderTarget(), 1, message -> {});
        capturing = false;
        wait = 0;
        view++;
    }
}
