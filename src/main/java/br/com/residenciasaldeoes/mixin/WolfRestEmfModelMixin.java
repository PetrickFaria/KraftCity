package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.industry.client.WolfEmfModel;
import net.minecraft.client.model.animal.wolf.WolfModel;
import net.minecraft.client.renderer.entity.state.WolfRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WolfModel.class)
abstract class WolfRestEmfModelMixin {
    @Unique private int kraftcity$emfVariantBeforeRest=-1;

    @Inject(method="setupAnim(Lnet/minecraft/client/renderer/entity/state/WolfRenderState;)V",at=@At("HEAD"))
    private void kraftcity$selectSittingModel(WolfRenderState state,CallbackInfo callback){
        boolean resting=state instanceof WolfEmfModel.RestState rest&&rest.resting;
        if(!resting&&kraftcity$emfVariantBeforeRest<0)return;
        int previous=WolfEmfModel.select(this,resting,kraftcity$emfVariantBeforeRest);
        kraftcity$emfVariantBeforeRest=resting?previous:-1;
    }
}
