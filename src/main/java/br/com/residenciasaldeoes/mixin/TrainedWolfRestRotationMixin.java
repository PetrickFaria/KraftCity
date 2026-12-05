package br.com.residenciasaldeoes.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Vector3f;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.animal.Wolf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
abstract class TrainedWolfRestRotationMixin {
    @Inject(method = "setupRotations", at = @At("HEAD"), cancellable = true)
    private void kraftcity$keepGroundRestHorizontal(LivingEntity entity, PoseStack poses, float age, float bodyYaw,
                                                     float partialTick, CallbackInfo info) {
        if (entity instanceof Wolf wolf && wolf.isTame() && wolf.getOwnerUUID() == null && wolf.hasPose(Pose.SLEEPING)) {
            // The wolf model already lowers and folds the body. Skip the bed rotation for this ground pose.
            poses.mulPose(Vector3f.YP.rotationDegrees(180F - bodyYaw));
            info.cancel();
        }
    }
}
