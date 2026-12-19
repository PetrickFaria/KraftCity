package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.industry.client.SleepingWolfTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Pseudo
@Mixin(targets="traben.entity_model_features.models.EMFModelPartRoot",remap=false)
abstract class WolfRestEmfModelMixin {
    @ModifyArg(method="doVariantCheck",at=@At(value="INVOKE",
            target="Ltraben/entity_model_features/models/EMFModelPartRoot;setVariantStateTo(I)V"),index=0,require=0)
    private int kraftcity$useVanillaSittingModel(int variant){
        return SleepingWolfTexture.emfResting()?0:variant;
    }
}
