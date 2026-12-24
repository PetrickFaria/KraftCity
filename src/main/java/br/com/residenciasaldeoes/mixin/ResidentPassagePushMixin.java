package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.employment.ResidentTraffic;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
abstract class ResidentPassagePushMixin {
    @Inject(method = "push(Lnet/minecraft/world/entity/Entity;)V", at = @At("HEAD"), cancellable = true)
    private void kraftcity$shareNarrowPassage(Entity other, CallbackInfo callback) {
        if (ResidentTraffic.sharesPassage((Entity) (Object) this, other)) callback.cancel();
    }
}
