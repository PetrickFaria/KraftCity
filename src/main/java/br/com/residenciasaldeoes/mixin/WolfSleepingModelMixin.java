package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.industry.WolfSleeping;
import net.minecraft.client.model.WolfModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.world.entity.animal.Wolf;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WolfModel.class)
abstract class WolfSleepingModelMixin {
    @Shadow @Final private ModelPart head;
    @Shadow @Final private ModelPart realHead;
    @Shadow @Final private ModelPart body;
    @Shadow @Final private ModelPart upperBody;
    @Shadow @Final private ModelPart rightHindLeg;
    @Shadow @Final private ModelPart leftHindLeg;
    @Shadow @Final private ModelPart rightFrontLeg;
    @Shadow @Final private ModelPart leftFrontLeg;
    @Shadow @Final private ModelPart tail;
    @Shadow @Final private ModelPart realTail;
    @Unique private ModelPart[] kraftcity$parts;
    @Unique private PartPose[] kraftcity$awakePose;

    @Inject(method="prepareMobModel(Lnet/minecraft/world/entity/animal/Wolf;FFF)V", at=@At("HEAD"))
    private void kraftcity$restorePose(Wolf wolf, float walk, float amount, float partialTick, CallbackInfo ci) {
        if (kraftcity$awakePose == null) return;
        for (int i = 0; i < kraftcity$parts.length; i++) kraftcity$parts[i].loadPose(kraftcity$awakePose[i]);
        kraftcity$awakePose = null;
    }

    @Inject(method="setupAnim(Lnet/minecraft/world/entity/animal/Wolf;FFFFF)V", at=@At("TAIL"))
    private void kraftcity$restingPose(Wolf wolf, float walk, float amount, float age, float yaw, float pitch, CallbackInfo ci) {
        if (!(wolf instanceof WolfSleeping resting) || !resting.kraftcity$isResting()) return;
        if (kraftcity$parts == null) {
            kraftcity$parts = new ModelPart[]{head, realHead, body, upperBody, rightHindLeg, leftHindLeg,
                    rightFrontLeg, leftFrontLeg, tail, realTail};
        }
        if (kraftcity$awakePose == null) {
            kraftcity$awakePose = new PartPose[kraftcity$parts.length];
            for (int i = 0; i < kraftcity$parts.length; i++) kraftcity$awakePose[i] = kraftcity$parts[i].storePose();
        }
        float quarterTurn = (float)(Math.PI / 2);
        head.loadPose(PartPose.offset(-1, 20, -7));
        realHead.loadPose(PartPose.ZERO);
        body.loadPose(PartPose.offsetAndRotation(0, 20, 2, quarterTurn, 0, 0));
        upperBody.loadPose(PartPose.offsetAndRotation(-1, 20, -3, quarterTurn, 0, 0));
        rightHindLeg.loadPose(PartPose.offsetAndRotation(-3, 23, 7, -quarterTurn, 0, 0));
        leftHindLeg.loadPose(PartPose.offsetAndRotation(1, 23, 7, -quarterTurn, 0, 0));
        rightFrontLeg.loadPose(PartPose.offsetAndRotation(-3, 23, -4, -quarterTurn, 0, 0));
        leftFrontLeg.loadPose(PartPose.offsetAndRotation(1, 23, -4, -quarterTurn, 0, 0));
        tail.loadPose(PartPose.offsetAndRotation(-1, 21, 8, 1.32F, 0, .25F));
        realTail.loadPose(PartPose.ZERO);
    }
}
