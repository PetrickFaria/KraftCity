package br.com.residenciasaldeoes.client;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Client mirror of per-resident opacity, plus temporary skin-preview values. */
public final class ResidentOpacity {
    private static final Map<UUID, Integer> VALUES = new ConcurrentHashMap<>();
    private static final ThreadLocal<Integer> RENDERING = new ThreadLocal<>();
    private static final ThreadLocal<Integer> PREVIEW_RENDERING = new ThreadLocal<>();
    private static final ThreadLocal<Integer> NAME_TAG_DEPTH = ThreadLocal.withInitial(() -> 0);
    private static final ThreadLocal<Boolean> PREVIEW_ALPHA_OVERRIDE = ThreadLocal.withInitial(() -> false);
    private static final ThreadLocal<Boolean> PART_ALPHA = new ThreadLocal<>();

    private ResidentOpacity() {}

    public static int get(UUID id) { return VALUES.getOrDefault(id, 100); }
    public static void set(UUID id, int value) {
        if (id != null) VALUES.put(id, Math.max(0, Math.min(100, value)));
    }
    public static void clear(UUID id) { if (id != null) VALUES.remove(id); }
    public static void clearAll() { VALUES.clear(); RENDERING.remove(); PREVIEW_RENDERING.remove(); NAME_TAG_DEPTH.remove(); PREVIEW_ALPHA_OVERRIDE.remove(); PART_ALPHA.remove(); }

    public static void beginRender(net.minecraft.world.entity.Entity entity) {
        RENDERING.remove();
        if (entity instanceof net.minecraft.world.entity.npc.villager.Villager villager) {
            int opacity = get(villager.getUUID());
            if (opacity < 100) RENDERING.set(opacity);
        }
    }
    public static void endRender() { RENDERING.remove(); }
    /** Explicit render scope for the temporary villager drawn by the skin customizer. */
    public static void beginPreviewRender(net.minecraft.world.entity.Entity entity) {
        PREVIEW_RENDERING.set(entity instanceof net.minecraft.world.entity.npc.villager.Villager villager ? get(villager.getUUID()) : 100);
    }
    public static boolean isPreviewRendering() { return PREVIEW_RENDERING.get() != null; }
    public static void endPreviewRender() { PREVIEW_RENDERING.remove(); }
    /** Keep Minecraft's name-tag pass independent from the resident model opacity. */
    public static void beginNameTag() { NAME_TAG_DEPTH.set(NAME_TAG_DEPTH.get() + 1); }
    public static void endNameTag() {
        int depth = NAME_TAG_DEPTH.get() - 1;
        if (depth <= 0) NAME_TAG_DEPTH.remove(); else NAME_TAG_DEPTH.set(depth);
    }
    public static boolean renderingNameTag(){return NAME_TAG_DEPTH.get()>0;}
    public static void beginPreviewAlphaOverride(){PREVIEW_ALPHA_OVERRIDE.set(true);}
    public static void endPreviewAlphaOverride(){PREVIEW_ALPHA_OVERRIDE.remove();}
    public static boolean hasPreviewAlphaOverride(){return PREVIEW_ALPHA_OVERRIDE.get();}
    public static boolean hasPartAlpha() { return PART_ALPHA.get() != null; }
    public static void beginPartAlpha() { PART_ALPHA.set(true); }
    public static void endPartAlpha() { PART_ALPHA.remove(); }
    public static int renderingPercent() {
        if (renderingNameTag()) return 100;
        Integer preview = PREVIEW_RENDERING.get();
        if (preview != null) return preview;
        Integer value = RENDERING.get();
        return value == null ? 100 : value;
    }
    public static float multiplyAlpha(float alpha) {
        return alpha * (renderingPercent() / 100.0F);
    }
}
