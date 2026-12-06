package br.com.kraftcity.employment.client;

import br.com.kraftcity.industry.client.WorkPreview;
import br.com.kraftcity.logistics.LimitViews.Entry;
import br.com.kraftcity.logistics.LimitViews.Mode;
import br.com.kraftcity.logistics.LimitViews.System;
import br.com.kraftcity.logistics.ProfessionalSupply;
import com.mojang.blaze3d.vertex.BufferBuilder;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="residenciasaldeoes", value=Dist.CLIENT)
public final class LimitRenderer {
    private static final Map<BlockPos, Entry> ENTRIES = new HashMap<>();
    private static final BufferBuilder BUFFER = new BufferBuilder(2048);
    private static ResourceLocation dimension;

    public static void receive(ResourceLocation world, List<Entry> entries) {
        dimension = world;
        ENTRIES.clear();
        for (var entry : entries) ENTRIES.put(entry.pos(), entry);
    }

    public static Mode mode(BlockPos pos) {
        var level = Minecraft.getInstance().level;
        var entry = ENTRIES.get(pos);
        return entry != null && level != null && level.dimension().location().equals(dimension) ? entry.mode() : Mode.OFF;
    }

    public static List<BlockPos> shown(System system) {
        return ENTRIES.values().stream().filter(entry -> entry.system() == system && mode(entry.pos()) == Mode.AREA)
                .map(Entry::pos).toList();
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        ENTRIES.clear();
        dimension = null;
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        var level = Minecraft.getInstance().level;
        if (level == null || !level.dimension().location().equals(dimension)
                || event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS
                || WorkPreview.isOculusShadowPass()) return;
        var pose = event.getPoseStack();
        var camera = event.getCamera().getPosition();
        var buffers = MultiBufferSource.immediate(BUFFER);
        pose.pushPose();
        pose.translate(-camera.x, -camera.y, -camera.z);
        for (var entry : ENTRIES.values()) {
            if (entry.mode() != Mode.DETECTION) continue;
            var box = ProfessionalSupply.detectionBounds(entry.pos(), level);
            if (event.getFrustum().isVisible(box)) {
                LevelRenderer.renderLineBox(pose, buffers.getBuffer(RenderType.lines()), box, .93F, .96F, 1F, .95F);
                // A horizontal cross section at the origin makes the same perimeter visible from the ground.
                double y = entry.pos().getY() + 1.01;
                LevelRenderer.renderLineBox(pose, buffers.getBuffer(RenderType.lines()),
                        box.minX, y, box.minZ, box.maxX, y + .01, box.maxZ, .93F, .96F, 1F, .9F);
            }
        }
        pose.popPose();
        buffers.endBatch(RenderType.lines());
    }

    private LimitRenderer() {}
}
