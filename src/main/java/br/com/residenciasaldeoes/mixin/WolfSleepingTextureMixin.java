package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.industry.WolfSleeping;
import br.com.kraftcity.industry.client.SleepingWolfTexture;
import net.minecraft.client.renderer.entity.WolfRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.animal.Wolf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(WolfRenderer.class)
abstract class WolfSleepingTextureMixin {
    @Inject(method="getTextureLocation(Lnet/minecraft/world/entity/animal/Wolf;)Lnet/minecraft/resources/ResourceLocation;",
            at=@At("RETURN"), cancellable=true)
    private void kraftcity$closeEyes(Wolf wolf, CallbackInfoReturnable<ResourceLocation> cir) {
        if (wolf instanceof WolfSleeping sleeping && sleeping.kraftcity$isResting()) {
            cir.setReturnValue(SleepingWolfTexture.get(wolf,cir.getReturnValue()));
        }
    }
}
