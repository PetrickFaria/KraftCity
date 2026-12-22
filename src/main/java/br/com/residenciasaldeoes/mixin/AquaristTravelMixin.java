package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.aquarium.AquaristWork;
import br.com.kraftcity.aquarium.AquariumAnimals;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class AquaristTravelMixin {
    @Inject(method = "travel", at = @At("HEAD"), cancellable = true)
    private void kraftcity$swimAtAquarium(Vec3 input, CallbackInfo ci) {
        if ((Object)this instanceof Villager worker && AquaristWork.travel(worker)) ci.cancel();
    }

    @Inject(method = "canAttack(Lnet/minecraft/world/entity/LivingEntity;)Z", at = @At("HEAD"), cancellable = true)
    private void kraftcity$protectAquariumCompanions(LivingEntity target, CallbackInfoReturnable<Boolean> cir) {
        if (AquariumAnimals.protects((LivingEntity)(Object)this, target)) cir.setReturnValue(false);
    }
}
