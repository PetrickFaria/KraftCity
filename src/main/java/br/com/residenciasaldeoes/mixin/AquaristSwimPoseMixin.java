package br.com.residenciasaldeoes.mixin;

import br.com.residenciasaldeoes.client.render.ResidentVillagerRenderState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
public abstract class AquaristSwimPoseMixin {
    @Inject(method = "setupRotations", at = @At("RETURN"))
    private void kraftcity$swimmingAquarist(LivingEntityRenderState state, PoseStack pose, float bodyYaw,
                                           float scale, CallbackInfo callback) {
        if (!(state instanceof ResidentVillagerRenderState resident) || resident.swimTilt == 0) return;
        pose.translate(0, .8, 0);
        pose.mulPose(Axis.XP.rotationDegrees(resident.swimTilt));
        pose.translate(0, -.8, 0);
    }
}
