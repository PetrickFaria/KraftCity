package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.military.HorseStrike;
import net.minecraft.client.renderer.entity.AbstractHorseRenderer;
import net.minecraft.client.renderer.entity.state.EquineRenderState;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractHorseRenderer.class)
public abstract class EquineStrikeRenderMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/animal/equine/AbstractHorse;Lnet/minecraft/client/renderer/entity/state/EquineRenderState;F)V",
            at = @At("RETURN"))
    private void kraftcity$captureStrike(AbstractHorse horse, EquineRenderState state, float partialTick, CallbackInfo info) {
        ((HorseStrike.RenderState) state).kraftcity$setStrikeAge(((HorseStrike.Visual) horse).kraftcity$strikeAge(partialTick));
    }
}
