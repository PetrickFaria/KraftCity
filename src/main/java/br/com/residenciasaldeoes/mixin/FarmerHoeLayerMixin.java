package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.builder.client.BuilderArmsLayer;
import br.com.kraftcity.employment.client.WorkerPose;
import br.com.kraftcity.industry.IndustrialWork;
import br.com.residenciasaldeoes.client.render.ResidentVillagerRenderState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.CrossedArmsItemLayer;
import net.minecraft.client.renderer.entity.state.HoldingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CrossedArmsItemLayer.class)
public abstract class FarmerHoeLayerMixin {
    @Inject(method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/HoldingEntityRenderState;FF)V",
            at = @At("HEAD"), cancellable = true)
    private void kraftcity$useActiveWorkerArm(PoseStack pose, SubmitNodeCollector collector, int light,
                                             HoldingEntityRenderState state, float yaw, float pitch, CallbackInfo callback) {
        if (!(state instanceof ResidentVillagerRenderState resident)) return;
        var worker = resident.villager;
        if (WorkerPose.mountedKnight(worker) || WorkerPose.active(worker) || !WorkerPose.stowed(worker).isEmpty()
                || worker.isSleeping() && IndustrialWork.isFarmerHoeDisplay(worker.getMainHandItem())) {
            callback.cancel();
        }
    }

    @Inject(method = "applyTranslation", at = @At("TAIL"))
    private void kraftcity$farmerHoe(HoldingEntityRenderState state, PoseStack pose, CallbackInfo callback) {
        if (!(state instanceof ResidentVillagerRenderState resident)) return;
        var worker = resident.villager;
        var stack = worker.getMainHandItem();
        if (IndustrialWork.isFarmerHoeDisplay(stack)) {
            pose.translate(.05, 0, -.12);
            pose.mulPose(Axis.ZP.rotationDegrees(-12));
            pose.mulPose(Axis.XP.rotationDegrees(30 * (float) Math.sin(Math.PI * worker.getAttackAnim(state.ageInTicks - worker.tickCount))));
            BuilderArmsLayer.reportHoe();
        }
    }
}
