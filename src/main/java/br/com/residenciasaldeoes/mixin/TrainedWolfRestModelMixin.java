package br.com.residenciasaldeoes.mixin;

import net.minecraft.client.model.WolfModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.animal.Wolf;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WolfModel.class)
abstract class TrainedWolfRestModelMixin {
    @Shadow @Final private ModelPart head;
    @Shadow @Final private ModelPart realHead;
    @Shadow @Final private ModelPart body;
    @Shadow @Final private ModelPart upperBody;
    @Shadow @Final private ModelPart tail;
    @Shadow @Final private ModelPart realTail;
    @Shadow @Final private ModelPart rightHindLeg;
    @Shadow @Final private ModelPart leftHindLeg;
    @Shadow @Final private ModelPart rightFrontLeg;
    @Shadow @Final private ModelPart leftFrontLeg;
    @Unique private PartPose[] kraftcity$awakePose;

    @Inject(method = "prepareMobModel(Lnet/minecraft/world/entity/animal/Wolf;FFF)V", at = @At("HEAD"))
    private void kraftcity$restoreAwakePose(Wolf wolf, float swing, float speed, float partialTick, CallbackInfo info) {
        if (kraftcity$awakePose == null) return;
        var parts = kraftcity$parts();
        for (int i = 0; i < parts.length; i++) parts[i].loadPose(kraftcity$awakePose[i]);
        kraftcity$awakePose = null;
    }

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/animal/Wolf;FFFFF)V", at = @At("RETURN"))
    private void kraftcity$poseRestingWolf(Wolf wolf, float swing, float speed, float age, float yaw, float pitch,
                                         CallbackInfo info) {
        if (wolf.getPose() != Pose.SLEEPING || wolf.getOwnerUUID() != null || !wolf.isTame()) return;
        var parts = kraftcity$parts();
        kraftcity$awakePose = new PartPose[parts.length];
        for (int i = 0; i < parts.length; i++) kraftcity$awakePose[i] = parts[i].storePose();
        // The standing rig uses Y=24 as the ground plane. Keep every folded part above it.
        head.y = 20.8F;
        head.xRot = .025F;
        head.yRot = 0;
        realHead.zRot = 0;
        body.y = 20.9F;
        body.xRot = (float)Math.PI/2;
        body.zRot = 0;
        upperBody.y = 20.9F;
        upperBody.xRot = (float)Math.PI/2;
        upperBody.zRot = 0;
        tail.y = 21.2F;
        tail.xRot = -(float)Math.PI/2;
        tail.yRot = 0;
        realTail.zRot = 0;
        kraftcity$tuckLeg(rightHindLeg);
        kraftcity$tuckLeg(leftHindLeg);
        kraftcity$tuckLeg(rightFrontLeg);
        kraftcity$tuckLeg(leftFrontLeg);
    }

    @Unique private ModelPart[] kraftcity$parts() {
        return new ModelPart[]{head, realHead, body, upperBody, tail, realTail, rightHindLeg, leftHindLeg, rightFrontLeg, leftFrontLeg};
    }

    @Unique private static void kraftcity$tuckLeg(ModelPart leg) {
        leg.y = 22.95F;
        leg.xRot = -(float)Math.PI/2;
    }
}
