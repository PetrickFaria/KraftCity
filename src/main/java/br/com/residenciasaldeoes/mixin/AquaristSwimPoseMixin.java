package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.employment.client.WorkerPose;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Vector3f;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
public abstract class AquaristSwimPoseMixin {
    @Inject(method = "setupRotations", at = @At("RETURN"))
    private void kraftcity$swimmingAquarist(LivingEntity entity, PoseStack pose, float age, float yaw,
                                           float partial, CallbackInfo ci) {
        if (!(entity instanceof Villager worker)) return;
        float angle = WorkerPose.aquaristTilt(worker, partial);
        if (angle == 0) return;
        // Pivot around the torso so the base, head, and texture layers share the same transform.
        pose.translate(0, .8, 0);
        pose.mulPose(Vector3f.XP.rotationDegrees(angle));
        pose.translate(0, -.8, 0);
    }
}
