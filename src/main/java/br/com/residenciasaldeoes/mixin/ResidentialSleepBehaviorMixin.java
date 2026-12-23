package br.com.residenciasaldeoes.mixin;

import br.com.residenciasaldeoes.data.ResidenceData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.SleepInBed;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SleepInBed.class)
abstract class ResidentialSleepBehaviorMixin {
    @Inject(method = "checkExtraStartConditions", at = @At("HEAD"), cancellable = true)
    private void kraftcity$letLinkedResidentsWalkOntoTheirBeds(ServerLevel level, LivingEntity entity,
                                                               CallbackInfoReturnable<Boolean> callback) {
        if (entity instanceof Villager resident && ResidenceData.get(level).owner(resident.getUUID()) != null) {
            callback.setReturnValue(false);
        }
    }
}
