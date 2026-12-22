package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.industry.WolfTrainerWork;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.wolf.Wolf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Mob.class)
abstract class TrainedWolfBiteMixin {
    @Inject(method="doHurtTarget",at=@At("HEAD"),cancellable=true)
    private void kraftcity$territorialBite(ServerLevel level, Entity target,CallbackInfoReturnable<Boolean> callback){
        if (!((Object)this instanceof Wolf wolf)) return;
        var handled=WolfTrainerWork.territorialBite(wolf,target);
        if(handled!=null)callback.setReturnValue(handled);
    }
}
