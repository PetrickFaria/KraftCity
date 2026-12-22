package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.military.Military;
import br.com.residenciasaldeoes.VillagerResidenceEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.WakeUp;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(WakeUp.class)
abstract class ResidentWakeUpMixin {
    @Inject(method="checkExtraStartConditions(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;)Z",
        at=@At("RETURN"),cancellable=true)
    private void kraftcity$respectMilitaryRest(ServerLevel level,LivingEntity entity,CallbackInfoReturnable<Boolean> result){
        if(result.getReturnValue()&&entity instanceof Villager soldier&&Military.isSoldier(soldier)
                &&VillagerResidenceEvents.ownsWorkerRest(soldier)
                &&VillagerResidenceEvents.usesResidentialSleepHealing(level,soldier))result.setReturnValue(false);
    }
}
