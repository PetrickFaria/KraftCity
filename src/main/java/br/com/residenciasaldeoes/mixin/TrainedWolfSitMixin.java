package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.industry.WolfTrainerWork;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.goal.SitWhenOrderedToGoal;
import net.minecraft.world.entity.animal.wolf.Wolf;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SitWhenOrderedToGoal.class)
abstract class TrainedWolfSitMixin {
    @Shadow @Final private TamableAnimal mob;

    @Inject(method="canUse",at=@At("HEAD"),cancellable=true)
    private void kraftcity$respectActualSitOrder(CallbackInfoReturnable<Boolean> callback){
        // Vanilla also starts this goal for tamed animals whose vanilla owner is absent.
        // KraftCity owns their rest while employed and while they wait for a new trainer.
        if(mob instanceof Wolf wolf&&wolf.level() instanceof ServerLevel&&!wolf.isOrderedToSit()
                &&WolfTrainerWork.hasProfessionalBond(wolf))callback.setReturnValue(false);
    }
}
