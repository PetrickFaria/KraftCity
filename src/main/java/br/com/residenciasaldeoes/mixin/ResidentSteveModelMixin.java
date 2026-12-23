package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.military.client.SoldierArmorLayer;
import br.com.residenciasaldeoes.client.ResidentAppearanceModels;
import br.com.residenciasaldeoes.client.SteveWorkerToolLayer;
import br.com.residenciasaldeoes.client.VillagerSkinLayer;
import br.com.residenciasaldeoes.client.render.ResidentVillagerRenderState;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.entity.state.VillagerRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

@Mixin(LivingEntityRenderer.class)
public abstract class ResidentSteveModelMixin implements RenderLayerParent<VillagerRenderState, EntityModel<VillagerRenderState>> {
    @Shadow protected EntityModel<VillagerRenderState> model;
    @Shadow @Final @Mutable protected List<RenderLayer<?, ?>> layers;
    @Unique private final ArrayDeque<EntityModel<VillagerRenderState>> kraftcity$models = new ArrayDeque<>();
    @Unique private final ArrayDeque<List<RenderLayer<?, ?>>> kraftcity$layers = new ArrayDeque<>();
    @Unique private SteveWorkerToolLayer kraftcity$steveTool;

    @Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At("HEAD"))
    private void kraftcity$useSteveModel(LivingEntityRenderState state, PoseStack pose, SubmitNodeCollector collector,
                                        CameraRenderState camera, CallbackInfo callback) {
        if (!(state instanceof ResidentVillagerRenderState resident)) return;
        kraftcity$models.addLast(model);
        kraftcity$layers.addLast(layers);
        model = kraftcity$models.getFirst();
        layers = kraftcity$layers.getFirst();
        if (!resident.steve) return;
        model = ResidentAppearanceModels.steveModel();
        var compatible = new ArrayList<RenderLayer<?, ?>>();
        for (var layer : layers) {
            if (layer instanceof VillagerSkinLayer || layer instanceof SoldierArmorLayer) compatible.add(layer);
        }
        if (kraftcity$steveTool == null) kraftcity$steveTool = new SteveWorkerToolLayer(this);
        compatible.add(kraftcity$steveTool);
        layers = compatible;
    }

    @Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At("RETURN"))
    private void kraftcity$restoreVillagerModel(LivingEntityRenderState state, PoseStack pose, SubmitNodeCollector collector,
                                               CameraRenderState camera, CallbackInfo callback) {
        if (!(state instanceof ResidentVillagerRenderState)) return;
        model = kraftcity$models.removeLast();
        layers = kraftcity$layers.removeLast();
    }
}
