package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.industry.WolfSleeping;
import br.com.kraftcity.industry.client.SleepingWolfTexture;
import net.minecraft.client.renderer.entity.WolfRenderer;
import br.com.kraftcity.industry.client.WolfEmfModel;
import net.minecraft.client.renderer.entity.state.WolfRenderState;
import net.minecraft.world.entity.animal.wolf.Wolf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(WolfRenderer.class)
abstract class WolfSleepingTextureMixin {
    @Inject(method = "createRenderState()Lnet/minecraft/client/renderer/entity/state/WolfRenderState;",
            at = @At("HEAD"), cancellable = true)
    private void kraftcity$createWolfState(CallbackInfoReturnable<WolfRenderState> callback) {
        callback.setReturnValue(new WolfEmfModel.RestState());
    }

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/animal/wolf/Wolf;Lnet/minecraft/client/renderer/entity/state/WolfRenderState;F)V",
            at = @At("TAIL"))
    private void kraftcity$closeEyes(Wolf wolf, WolfRenderState state, float partialTick, CallbackInfo callback) {
        if (!(state instanceof WolfEmfModel.RestState rest)) return;
        rest.resting = wolf instanceof WolfSleeping sleeping && sleeping.kraftcity$isResting();
        if (rest.resting) state.texture = SleepingWolfTexture.get(wolf,state.texture);
    }
}
