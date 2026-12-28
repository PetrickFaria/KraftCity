package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.military.HorseStrike;
import net.minecraft.client.model.animal.equine.AbstractEquineModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.EquineRenderState;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractEquineModel.class)
public abstract class EquineStrikeModelMixin {
    @Shadow @Final private ModelPart leftFrontLeg;
    @Shadow @Final private ModelPart rightFrontLeg;

    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/EquineRenderState;)V", at = @At("RETURN"))
    private void kraftcity$kick(EquineRenderState state, CallbackInfo info) {
        float age = ((HorseStrike.RenderState) state).kraftcity$strikeAge();
        if (age < 0) return;
        float push = age < HorseStrike.IMPACT
                ? Mth.clamp((age - 4) / (HorseStrike.IMPACT - 4), 0, 1)
                : Mth.clamp((HorseStrike.DURATION - age) / (HorseStrike.DURATION - HorseStrike.IMPACT), 0, 1);
        float rear = state.standAnimation;
        leftFrontLeg.xRot = Mth.lerp(rear, leftFrontLeg.xRot, -.95F - 1.02F * push);
        rightFrontLeg.xRot = Mth.lerp(rear, rightFrontLeg.xRot, -1.08F - .86F * push);
        leftFrontLeg.z -= rear * push * 1.6F;
        rightFrontLeg.z -= rear * push * 1.6F;
    }
}
