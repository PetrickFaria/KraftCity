package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.industry.WolfSleeping;
import br.com.kraftcity.industry.client.WolfEmfModel;
import net.minecraft.client.model.animal.wolf.WolfModel;
import net.minecraft.world.entity.animal.wolf.Wolf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WolfModel.class)
abstract class WolfRestEmfModelMixin {
    @Unique private int kraftcity$emfVariantBeforeRest=-1;

    @Inject(method="prepareMobModel(Lnet/minecraft/world/entity/animal/wolf/Wolf;FFF)V",at=@At("HEAD"))
    private void kraftcity$selectSittingModel(Wolf wolf,float swing,float amount,float partialTick,CallbackInfo callback){
        boolean resting=wolf instanceof WolfSleeping state&&state.kraftcity$isResting();
        if(!resting&&kraftcity$emfVariantBeforeRest<0)return;
        int previous=WolfEmfModel.select(this,resting,kraftcity$emfVariantBeforeRest);
        kraftcity$emfVariantBeforeRest=resting?previous:-1;
    }
}
