package br.com.kraftcity.builder.client;

import br.com.kraftcity.builder.BuilderModule;
import br.com.kraftcity.builder.BuilderNetwork;
import br.com.kraftcity.builder.EngineerSelection;
import br.com.kraftcity.builder.EngineerSelection.Bounds;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Matrix4f;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;
import net.minecraft.util.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiComponent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "residenciasaldeoes", value = Dist.CLIENT)
public final class EngineerPaperClient {
    private static final UUID NO_STATION = new UUID(0, 0);
    private static final BufferBuilder FACES = new BufferBuilder(1024);
    private static final MultiBufferSource.BufferSource LINES = MultiBufferSource.immediate(new BufferBuilder(2048));
    private record Scroll(int sequence, Direction face, int steps) {}
    private static final Deque<Scroll> pending = new ArrayDeque<>();
    private static ClientLevel level;
    private static boolean holding, synced;
    private static BlockPos first;
    private static Bounds acknowledged, bounds;
    private static int nextSequence, baseDistance, distance;
    private static String error = "";
    private static long errorUntil;

    public static BlockPos firstCorner() { return first; }
    public static Bounds selectionBounds() { return bounds; }

    private static boolean holdsPaper(Minecraft mc) {
        return mc.player != null && !mc.player.isSpectator() && mc.player.getMainHandItem().is(BuilderModule.ENGINEER.get());
    }

    static void tick(Minecraft mc) {
        if (level != mc.level) {
            if (mc.screen instanceof EngineerSaveScreen) mc.setScreen(null);
            clear();
            level = mc.level;
        }
        boolean hasPaper = holdsPaper(mc);
        if (hasPaper && !holding) send(BuilderNetwork.ENGINEER_SYNC, "");
        holding = hasPaper;
    }

    static void clear() {
        pending.clear();
        level = null;
        first = null;
        acknowledged = bounds = null;
        synced = holding = false;
        nextSequence = 0;
        baseDistance = distance = EngineerSelection.DEFAULT_DISTANCE;
        error = "";
    }

    static void send(int op, String value) {
        if (Minecraft.getInstance().getConnection() != null)
            BuilderNetwork.CHANNEL.send(new BuilderNetwork.Command(-1, NO_STATION, op, value), net.minecraftforge.network.PacketDistributor.SERVER.noArg());
    }

    static void receive(Minecraft mc, CompoundTag message) {
        if (mc.player == null || mc.level == null) return;
        switch (message.getStringOr("type", "")) {
            case "engineer_selection" -> {
                if (!mc.level.dimension().identifier().toString().equals(message.getStringOr("dimension", ""))) return;
                if (level != mc.level) {
                    clear();
                    level = mc.level;
                }
                first = message.contains("a") ? BlockPos.of(message.getLongOr("a", 0L)) : null;
                acknowledged = first != null && message.contains("b")
                    ? EngineerSelection.between(first, BlockPos.of(message.getLongOr("b", 0L))) : null;
                baseDistance = EngineerSelection.distance(message.getIntOr("distance", 0));
                int ack = message.getIntOr("ack", 0);
                pending.removeIf(scroll -> scroll.sequence() <= ack);
                synced = true;
                error = message.getStringOr("error", "");
                errorUntil = Util.getMillis() + 2500;
                predict(mc);
            }
            case "engineer_name" -> {
                if (mc.screen == null && holdsPaper(mc)
                        && mc.level.dimension().identifier().toString().equals(message.getStringOr("dimension", "")))
                    mc.setScreen(new EngineerSaveScreen(message.read("token", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(),
                        BlockPos.of(message.getLongOr("size", 0L)), message.getLongOr("volume", 0L)));
            }
            case "engineer_result" -> {
                if (mc.screen instanceof EngineerSaveScreen screen)
                    screen.result(message.read("token", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(), message.getBooleanOr("saved", false), message.getStringOr("error", ""));
            }
            default -> {}
        }
    }

    private static void predict(Minecraft mc) {
        bounds = acknowledged;
        distance = baseDistance;
        for (var scroll : pending) {
            if (bounds == null && scroll.face() == null) distance = EngineerSelection.distance(distance + scroll.steps());
            if (bounds == null || scroll.face() == null) continue;
            for (int i = 0; i < Math.abs(scroll.steps()); i++) {
                var next = bounds.moveFace(scroll.face(), Integer.signum(scroll.steps()));
                if (!EngineerSelection.geometryError(mc.level, next, mc.player.position()).isEmpty()) break;
                bounds = next;
            }
        }
    }

    private static BlockPos aimedBlock(Minecraft mc) {
        HitResult hit = mc.hitResult;
        if (hit != null && hit.getType() == HitResult.Type.ENTITY)
            hit = mc.player.pick(mc.player.blockInteractionRange(), 1, false);
        return hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK
            ? block.getBlockPos() : null;
    }

    @SubscribeEvent public static void useOverEntity(InputEvent.InteractionKeyMappingTriggered event) {
        var mc = Minecraft.getInstance();
        if (!event.isUseItem() || event.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND
                || !holdsPaper(mc) || mc.screen != null || mc.hitResult == null
                || mc.hitResult.getType() != HitResult.Type.ENTITY) return;
        event.setCanceled(true);
        event.setSwingHand(false);
        send(BuilderNetwork.ENGINEER_USE, "");
    }

    private static BlockPos cursor(Minecraft mc,float partialTick) {
        var block=aimedBlock(mc);
        return block!=null?block:EngineerSelection.inAir(mc.player.getEyePosition(partialTick),
                mc.player.getViewVector(partialTick),distance);
    }

    public static Bounds displayedBounds(Minecraft mc,float partialTick) {
        if (!holdsPaper(mc) || !synced || level != mc.level) return null;
        if (bounds != null) return bounds;
        if (first == null) return null;
        var preview=EngineerSelection.between(first,cursor(mc,partialTick));
        return EngineerSelection.geometryError(mc.level,preview,mc.player.position()).isEmpty()?preview:null;
    }

    private static Direction aimedFace(Minecraft mc, float partialTick) {
        return bounds == null ? null : bounds.aimedFace(mc.player.getEyePosition(partialTick), mc.player.getViewVector(partialTick));
    }

    @SubscribeEvent public static void scroll(InputEvent.MouseScrollingEvent event) {
        var mc = Minecraft.getInstance();
        double delta = event.getScrollDelta();
        if (mc.screen != null || !mc.mouseHandler.isMouseGrabbed() || !holdsPaper(mc) || !synced
                || !Screen.hasControlDown() || delta == 0) return;
        var face = aimedFace(mc, 1);
        if (bounds != null ? face == null : aimedBlock(mc) != null) return;
        event.setCanceled(true);
        if (pending.size() >= 32) return;
        int steps = (delta > 0 ? 1 : -1) * Math.max(1, Math.min(8, (int) Math.abs(delta)));
        var scroll = new Scroll(++nextSequence, face, steps);
        pending.add(scroll);
        predict(mc);
        send(BuilderNetwork.ENGINEER_SCROLL, scroll.sequence() + "," + (face == null ? -1 : face.ordinal()) + "," + steps);
    }

    @SubscribeEvent public static void overlay(RenderGuiOverlayEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (!event.getOverlay().id().equals(VanillaGuiOverlay.HOTBAR.id()) || mc.screen != null
                || mc.options.hideGui || !holdsPaper(mc) || !synced) return;
        boolean air = aimedBlock(mc) == null;
        var visible=displayedBounds(mc,1);
        String corner=(first == null ? "Primeiro canto" : "Segundo canto")+(air ? " · " + distance + " blocos" : "");
        String line=bounds!=null?dimensions(bounds.size()):visible==null?corner:dimensions(visible.size())+" · "+corner;
        String hint = bounds != null ? "Ctrl + rolagem ajusta a face · clique direito para nomear"
            : air ? "Ctrl + rolagem ajusta a distância · clique direito para marcar" : "Clique direito para marcar o canto";
        if (!error.isEmpty() && Util.getMillis() < errorUntil) hint = error;
        drawHint(event, line, 12, 0xFFFFDC98);
        drawHint(event, hint, 24, 0xFFF6E2B8);
    }

    static String dimensions(BlockPos size) {
        return size.getX() + " × " + size.getY() + " × " + size.getZ() + " blocos";
    }

    private static void drawHint(RenderGuiOverlayEvent.Post event, String line, int y, int color) {
        var mc = Minecraft.getInstance();
        int width = event.getWindow().getGuiScaledWidth();
        line = br.com.kraftcity.client.gui.KraftGui.fit(mc.font, line, width - 16);
        int pixels = mc.font.width(line);
        int x = (width - pixels) / 2;
        var pose = event.getPoseStack();
        GuiComponent.fill(pose, x - 4, y - 2, x + pixels + 4, y + 9, 0xAF292118);
        mc.font.drawShadow(pose, line, x, y, color);
    }

    static void render(Minecraft mc, RenderLevelStageEvent event) {
        if (!holdsPaper(mc) || !synced || level != mc.level) return;
        var camera = event.getCamera().getPosition();
        var pose = event.getPoseStack();
        if (bounds==null && mc.screen!=null) return;
        float partial=event.getPartialTick();
        var visible=displayedBounds(mc,partial);
        if (visible!=null) {
            var box=visible.box().inflate(.005);
            if (event.getFrustum().isVisible(box)) {
                var local=box.move(camera.reverse());
                var active=mc.screen==null?aimedFace(mc,partial):null;
                drawFaces(pose.last().pose(),local,active);
                LevelRenderer.renderLineBox(pose,LINES.getBuffer(RenderType.lines()),local,.98F,.72F,.29F,.95F);
            }
        }
        if (bounds==null) {
            var point=cursor(mc,partial);
            var lines=LINES.getBuffer(RenderType.lines());
            if (first!=null)
                LevelRenderer.renderLineBox(pose,lines,AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(first)).inflate(.015).move(camera.reverse()),.94F,.72F,.29F,.95F);
            if (!point.equals(first))
                LevelRenderer.renderLineBox(pose,lines,AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(point)).inflate(.009).move(camera.reverse()),.47F,.94F,.85F,.85F);
        }
        LINES.endBatch();
    }

    private static void drawFaces(Matrix4f transform, AABB box, Direction active) {
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        try {
            FACES.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            float x = (float) box.minX, y = (float) box.minY, z = (float) box.minZ;
            float X = (float) box.maxX, Y = (float) box.maxY, Z = (float) box.maxZ;
            face(transform, active == Direction.WEST,  x,y,z, x,Y,z, x,Y,Z, x,y,Z);
            face(transform, active == Direction.EAST,  X,y,Z, X,Y,Z, X,Y,z, X,y,z);
            face(transform, active == Direction.DOWN,  x,y,Z, X,y,Z, X,y,z, x,y,z);
            face(transform, active == Direction.UP,    x,Y,z, X,Y,z, X,Y,Z, x,Y,Z);
            face(transform, active == Direction.NORTH, X,y,z, X,Y,z, x,Y,z, x,y,z);
            face(transform, active == Direction.SOUTH, x,y,Z, x,Y,Z, X,Y,Z, X,y,Z);
            BufferUploader.drawWithShader(FACES.end());
        } finally {
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
        }
    }

    private static void face(Matrix4f transform, boolean active, float... coordinates) {
        VertexConsumer vertices = FACES;
        for (int i = 0; i < coordinates.length; i += 3)
            vertices.vertex(transform, coordinates[i], coordinates[i + 1], coordinates[i + 2])
                .color(active ? 255 : 226, active ? 199 : 157, active ? 80 : 60, active ? 81 : 26).endVertex();
    }

    private EngineerPaperClient() {}
}
