package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.industry.WolfTrainerWork;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.wolf.Wolf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Wolf.class)
abstract class TrainedWolfBiteMixin {
    @Inject(method="doHurtTarget",at=@At("HEAD"),cancellable=true)
    private void kraftcity$territorialBite(Entity target,CallbackInfoReturnable<Boolean> callback){
        var handled=WolfTrainerWork.territorialBite((Wolf)(Object)this,target);
        if(handled!=null)callback.setReturnValue(handled);
    }
}
