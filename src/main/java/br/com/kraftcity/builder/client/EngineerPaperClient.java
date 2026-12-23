package br.com.kraftcity.builder.client;

import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import net.neoforged.fml.common.EventBusSubscriber;

import br.com.kraftcity.builder.BuilderModule;
import br.com.kraftcity.builder.BuilderNetwork;
import br.com.kraftcity.builder.EngineerSelection;
import br.com.kraftcity.builder.EngineerSelection.Bounds;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;
import net.minecraft.util.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.bus.api.SubscribeEvent;

@EventBusSubscriber(modid = "residenciasaldeoes", value = Dist.CLIENT)
public final class EngineerPaperClient {
    private static final UUID NO_STATION = new UUID(0, 0);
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
            ClientPacketDistributor.sendToServer(new BuilderNetwork.Command(-1, NO_STATION, op, value));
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

    @SubscribeEvent public static void onNeoUseOverEntity(InputEvent.InteractionKeyMappingTriggered event) {
        if (useOverEntity(event)) event.setCanceled(true);
    }

    public static boolean useOverEntity(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem()) return false;
        var mc = Minecraft.getInstance();
        if (event.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND
                || !holdsPaper(mc) || mc.screen != null || mc.hitResult == null
                || mc.hitResult.getType() != HitResult.Type.ENTITY) return false;

        event.setSwingHand(false);
        send(BuilderNetwork.ENGINEER_USE, "");
        return true;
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

    @SubscribeEvent public static void onNeoScroll(InputEvent.MouseScrollingEvent event) {
        if (scroll(event)) event.setCanceled(true);
    }

    public static boolean scroll(InputEvent.MouseScrollingEvent event) {
        var mc = Minecraft.getInstance();
        double delta = event.getScrollDeltaY();
        if (mc.screen != null || !mc.mouseHandler.isMouseGrabbed() || !holdsPaper(mc) || !synced
                || !Minecraft.getInstance().hasControlDown() || delta == 0) return false;
        var face = aimedFace(mc, 1);
        if (bounds != null ? face == null : aimedBlock(mc) != null) return false;

        if (pending.size() >= 32) return true;
        int steps = (delta > 0 ? 1 : -1) * Math.max(1, Math.min(8, (int) Math.abs(delta)));
        var scroll = new Scroll(++nextSequence, face, steps);
        pending.add(scroll);
        predict(mc);
        send(BuilderNetwork.ENGINEER_SCROLL, scroll.sequence() + "," + (face == null ? -1 : face.ordinal()) + "," + steps);
        return true;
    }

    static void overlay(GuiGraphics graphics) {
        var mc = Minecraft.getInstance();
        if (mc.screen != null || !holdsPaper(mc) || !synced) return;
        boolean air = aimedBlock(mc) == null;
        var visible=displayedBounds(mc,1);
        String corner=(first == null ? "Primeiro canto" : "Segundo canto")+(air ? " · " + distance + " blocos" : "");
        String line=bounds!=null?dimensions(bounds.size()):visible==null?corner:dimensions(visible.size())+" · "+corner;
        String hint = bounds != null ? "Ctrl + rolagem ajusta a face · clique direito para nomear"
            : air ? "Ctrl + rolagem ajusta a distância · clique direito para marcar" : "Clique direito para marcar o canto";
        if (!error.isEmpty() && Util.getMillis() < errorUntil) hint = error;
        drawHint(graphics, line, 12, 0xFFFFDC98);
        drawHint(graphics, hint, 24, 0xFFF6E2B8);
    }

    static String dimensions(BlockPos size) {
        return size.getX() + " × " + size.getY() + " × " + size.getZ() + " blocos";
    }

    private static void drawHint(GuiGraphics graphics, String line, int y, int color) {
        var mc = Minecraft.getInstance();
        int width = graphics.guiWidth();
        line = br.com.kraftcity.client.gui.KraftGui.fit(mc.font, line, width - 16);
        int pixels = mc.font.width(line);
        int x = (width - pixels) / 2;
        graphics.fill(x - 4, y - 2, x + pixels + 4, y + 9, 0xAF292118);
        graphics.drawString(mc.font, line, x, y, color);
    }

    static void extract(Minecraft mc, net.minecraft.client.renderer.culling.Frustum frustum, float partial) {
        if(!holdsPaper(mc)||!synced||level!=mc.level||bounds==null&&mc.screen!=null)return;
        var visible=displayedBounds(mc,partial);
        if(visible!=null){
            var box=visible.box().inflate(.005);
            if(frustum.isVisible(box)){
                br.com.kraftcity.client.WorldPreviews.box(box,.98F,.72F,.29F,.95F,.10F,1F);
                var active=mc.screen==null?aimedFace(mc,partial):null;
                if(active!=null)highlightFace(box,active);
            }
        }
        if(bounds==null){
            var point=cursor(mc,partial);
            if(first!=null)br.com.kraftcity.client.WorldPreviews.box(unit(first).inflate(.015),.94F,.72F,.29F,.95F,0F,1F);
            if(!point.equals(first))br.com.kraftcity.client.WorldPreviews.box(unit(point).inflate(.009),.47F,.94F,.85F,.85F,0F,1F);
        }
    }

    private static void highlightFace(AABB box,Direction side){
        var plane=switch(side){
            case WEST -> box.setMaxX(box.minX);
            case EAST -> box.setMinX(box.maxX);
            case DOWN -> box.setMaxY(box.minY);
            case UP -> box.setMinY(box.maxY);
            case NORTH -> box.setMaxZ(box.minZ);
            case SOUTH -> box.setMinZ(box.maxZ);
        };
        net.minecraft.gizmos.Gizmos.rect(new net.minecraft.world.phys.Vec3(plane.minX,plane.minY,plane.minZ),
                new net.minecraft.world.phys.Vec3(plane.maxX,plane.maxY,plane.maxZ),side,
                net.minecraft.gizmos.GizmoStyle.fill(0x37FFC750));
    }

    private static AABB unit(BlockPos at){
        return AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(at));
    }

    private EngineerPaperClient() {}
}
