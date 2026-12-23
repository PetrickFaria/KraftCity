package br.com.residenciasaldeoes.client;

import com.mojang.blaze3d.vertex.PoseStack;
import br.com.residenciasaldeoes.client.render.ResidentVillagerRenderState;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.npc.VillagerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.VillagerRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.layers.VillagerProfessionLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.client.renderer.entity.VillagerRenderer;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.util.List;

/** Applies a resident PNG to the original villager model and selects the vanilla outfit policy. */
public final class VillagerSkinLayer extends RenderLayer<VillagerRenderState, VillagerModel> {
    private static final Logger LOGGER = LogUtils.getLogger();
    private final boolean completeOverlay;

    public VillagerSkinLayer(RenderLayerParent<VillagerRenderState, VillagerModel> parent, boolean completeOverlay) {
        super(parent);
        this.completeOverlay = completeOverlay;
    }

    /** Forge's hook appends layers; place this before the outfit layer for Skin Parcial. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void installBeforeVanillaLayers(VillagerRenderer renderer) {
        VillagerSkinLayer partialLayer = new VillagerSkinLayer(renderer, false);
        VillagerSkinLayer completeOverlay = new VillagerSkinLayer(renderer, true);
        if (!renderer.addLayer(partialLayer)) return;
        if (!renderer.addLayer(completeOverlay)) {
            LOGGER.warn("Could not add the final villager accessory pass; complete skins still use the base-texture replacement, but package accessories may not render.");
            return;
        }
        for (Class<?> type = renderer.getClass(); type != null; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (!List.class.isAssignableFrom(field.getType())) continue;
                try {
                    field.setAccessible(true);
                    Object value = field.get(renderer);
                    if (value instanceof List list && list.contains(partialLayer) && list.contains(completeOverlay)) {
                        // Build the replacement first. The previous implementation removed
                        // the skin layer before attempting a reflective list.set; if that
                        // mutation failed, the custom layer silently disappeared.
                        List<Object> replacement = new java.util.ArrayList<>(list);
                        replacement.remove(partialLayer);
                        replacement.remove(completeOverlay);
                        int wrapped = 0;
                        for (int i = 0; i < replacement.size(); i++) {
                            Object current = replacement.get(i);
                            if (current instanceof VillagerProfessionLayer<?, ?>) {
                                replacement.set(i, new ModeAwareProfessionLayer(renderer, (RenderLayer<VillagerRenderState, VillagerModel>) current));
                                wrapped++;
                            }
                        }
                        // Partial mode is painted before vanilla clothing. Complete mode
                        // uses the renderer's base texture directly; this final pass is
                        // reserved for wardrobe geometry that should sit above that texture.
                        replacement.add(0, partialLayer);
                        replacement.add(completeOverlay);
                        list.clear();
                        list.addAll(replacement);
                        if (wrapped == 0) LOGGER.warn("VillagerProfessionLayer was not found; complete skins cannot suppress vanilla biome/profession clothing on this renderer.");
                        else LOGGER.info("Skin do aldeão instalada; textura base e acessórios usam passes separados; {} camada(s) vanilla respeitam Skin Completa/Parcial.", wrapped);
                        return;
                    }
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                    // Continue through the renderer hierarchy; never replace the renderer/model.
                }
            }
        }
        LOGGER.warn("Could not place villager skin layers; complete skins still replace the base texture, but package accessories or partial ordering may be affected.");
    }

    @Override
    public void submit(PoseStack poses, SubmitNodeCollector collector, int light, VillagerRenderState state,
                       float yaw, float pitch) {
        if (!(state instanceof ResidentVillagerRenderState resident) || resident.skin == null || state.isInvisible) return;
        if (completeOverlay != resident.completeSkin) return;
        var model = (EntityModel<?>) getParentModel();
        if (!completeOverlay) {
            if (model instanceof SteveVillagerModel steve) {
                collector.submitModel(steve, state, poses, RenderTypes.entityTranslucent(resident.skin),
                        light, OverlayTexture.NO_OVERLAY, resident.tint(), null, 0, null);
            } else {
                collector.submitModel((VillagerModel) model, state, poses, RenderTypes.entityTranslucent(resident.skin),
                        light, OverlayTexture.NO_OVERLAY, resident.tint(), null, 0, null);
            }
        }
        if (!(model instanceof VillagerModel villager)) return;
        var id = resident.villager.getUUID();
        renderPieces(poses, collector, light, resident, villager, VillagerSkinTextures.outerParts(id));
        renderPieces(poses, collector, light, resident, villager, VillagerSkinTextures.accessories(id));
    }

    private static void renderPieces(PoseStack poses, SubmitNodeCollector collector, int light,
                                     ResidentVillagerRenderState resident, VillagerModel model,
                                     List<VillagerSkinTextures.PreparedPart> parts) {
        for (var piece : parts) {
            Identifier texture = VillagerSkinTextures.extraTexture(resident.villager.getUUID(), piece.texture());
            if (texture == null) continue;
            var root = model.root();
            var anchor = switch (piece.anchor()) {
                case "HEAD" -> model.getHead();
                case "BODY" -> root.getChild("body");
                case "ARMS" -> root.getChild("arms");
                case "RIGHT_LEG" -> root.getChild("right_leg");
                case "LEFT_LEG" -> root.getChild("left_leg");
                default -> null;
            };
            if (anchor == null) continue;
            poses.pushPose();
            anchor.translateAndRotate(poses);
            collector.submitModelPart(piece.model(), poses, RenderTypes.entityTranslucent(texture),
                    light, OverlayTexture.NO_OVERLAY, null, resident.tint(), null);
            poses.popPose();
        }
    }

    private static final class ModeAwareProfessionLayer extends RenderLayer<VillagerRenderState, VillagerModel> {
        private final RenderLayer<VillagerRenderState, VillagerModel> delegate;

        private ModeAwareProfessionLayer(RenderLayerParent<VillagerRenderState, VillagerModel> parent,
                                         RenderLayer<VillagerRenderState, VillagerModel> delegate) {
            super(parent);
            this.delegate = delegate;
        }

        @Override
        public void submit(PoseStack poses, SubmitNodeCollector collector, int light, VillagerRenderState state,
                           float yaw, float pitch) {
            if (state instanceof ResidentVillagerRenderState resident && (resident.steve || resident.completeSkin)) return;
            delegate.submit(poses, collector, light, state, yaw, pitch);
        }
    }
}
