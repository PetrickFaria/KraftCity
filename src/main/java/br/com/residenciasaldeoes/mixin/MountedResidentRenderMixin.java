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
public abstract class MountedResidentRenderMixin {
    @Inject(method = "setupRotations", at = @At("RETURN"))
    private void kraftcity$leanWithMount(LivingEntityRenderState state, PoseStack pose, float yaw,
                                       float scale, CallbackInfo info) {
        if (state instanceof ResidentVillagerRenderState resident && resident.mountedRear > 0) {
            pose.translate(0, .2, 0);
            pose.mulPose(Axis.XP.rotationDegrees(-18 * resident.mountedRear));
            pose.translate(0, -.2, 0);
        }
    }
}
