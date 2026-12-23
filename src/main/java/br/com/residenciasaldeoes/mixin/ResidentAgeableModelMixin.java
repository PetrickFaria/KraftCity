package br.com.residenciasaldeoes.mixin;

import br.com.residenciasaldeoes.client.render.ResidentVillagerRenderState;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.AgeableMobRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(AgeableMobRenderer.class)
abstract class ResidentAgeableModelMixin extends MobRenderer<Mob, LivingEntityRenderState, EntityModel<LivingEntityRenderState>> {
    protected ResidentAgeableModelMixin(EntityRendererProvider.Context context, EntityModel<LivingEntityRenderState> model, float shadow) {
        super(context, model, shadow);
    }

    @WrapMethod(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V")
    private void kraftcity$preserveOuterModel(LivingEntityRenderState state, PoseStack pose,
            SubmitNodeCollector collector, CameraRenderState camera, Operation<Void> render) {
        if (!(state instanceof ResidentVillagerRenderState)) {
            render.call(state, pose, collector, camera);
            return;
        }
        // The vanilla age selector runs before LivingEntityRenderer, including in nested renders.
        var previous = model;
        try {
            render.call(state, pose, collector, camera);
        } finally {
            model = previous;
        }
    }
}
