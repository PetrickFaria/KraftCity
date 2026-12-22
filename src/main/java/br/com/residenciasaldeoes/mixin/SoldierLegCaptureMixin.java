package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.military.client.SoldierLegPoseCapture;
import br.com.residenciasaldeoes.client.render.ResidentVillagerRenderState;
import net.minecraft.client.model.npc.VillagerModel;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ModelFeatureRenderer.class)
public abstract class SoldierLegCaptureMixin {
    @Inject(method = "prepareModel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/model/Model;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
    private void kraftcity$begin(ModelFeatureRenderer.Submit<?> submit, CallbackInfo callback) {
        if (submit.state() instanceof ResidentVillagerRenderState soldier && soldier.soldier && !soldier.steve
                && submit.model() instanceof VillagerModel model) SoldierLegPoseCapture.begin(soldier.villager, model.root());
    }

    @Inject(method = "prepareModel", at = @At("RETURN"))
    private void kraftcity$end(ModelFeatureRenderer.Submit<?> submit, CallbackInfo callback) {
        if (submit.state() instanceof ResidentVillagerRenderState soldier && soldier.soldier && !soldier.steve
                && submit.model() instanceof VillagerModel) SoldierLegPoseCapture.end();
    }
}
