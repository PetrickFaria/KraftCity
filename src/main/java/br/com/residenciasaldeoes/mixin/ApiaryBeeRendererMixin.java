package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.industry.client.ApiaryBeeEyes;
import net.minecraft.client.renderer.entity.BeeRenderer;
import net.minecraft.client.renderer.entity.state.BeeRenderState;
import net.minecraft.world.entity.animal.bee.Bee;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BeeRenderer.class)
abstract class ApiaryBeeRendererMixin {
    @Inject(method = "createRenderState()Lnet/minecraft/client/renderer/entity/state/BeeRenderState;",
            at = @At("HEAD"), cancellable = true)
    private void kraftcity$createBeeState(CallbackInfoReturnable<BeeRenderState> callback) {
        callback.setReturnValue(new ApiaryBeeEyes.RenderState());
    }

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/animal/bee/Bee;Lnet/minecraft/client/renderer/entity/state/BeeRenderState;F)V",
            at = @At("TAIL"))
    private void kraftcity$extractBee(Bee bee, BeeRenderState state, float partialTick, CallbackInfo callback) {
        if (state instanceof ApiaryBeeEyes.RenderState residentState) residentState.bee = bee;
    }
}
