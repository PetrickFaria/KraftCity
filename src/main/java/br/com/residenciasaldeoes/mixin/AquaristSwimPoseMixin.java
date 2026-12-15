package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.employment.client.WorkerPose;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Vector3f;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
public abstract class AquaristSwimPoseMixin {
    @Inject(method = "setupRotations", at = @At("RETURN"))
    private void kraftcity$swimmingAquarist(LivingEntity entity, PoseStack pose, float age, float yaw,
                                           float partial, CallbackInfo ci) {
        if (!(entity instanceof Villager worker) || !WorkerPose.aquaristSwimming(worker)) return;
        pose.translate(0, .55, 0);
        pose.mulPose(Vector3f.XP.rotationDegrees(-76));
        pose.translate(0, -.95, 0);
    }
}
