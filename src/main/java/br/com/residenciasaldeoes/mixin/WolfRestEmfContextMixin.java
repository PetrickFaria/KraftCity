package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.industry.client.SleepingWolfTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets="traben.entity_model_features.models.animation.EMFAnimationEntityContext",remap=false)
abstract class WolfRestEmfContextMixin {
    @Inject(method="newEntity",at=@At("HEAD"),require=0)
    private static void kraftcity$selectRestingWolf(@Coerce Object entity,CallbackInfo callback){
        SleepingWolfTexture.emfEntity(entity);
    }
}
