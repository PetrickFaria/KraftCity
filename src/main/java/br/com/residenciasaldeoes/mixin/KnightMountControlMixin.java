package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.military.MilitaryMount;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Mob.class)
public abstract class KnightMountControlMixin {
    @Inject(method = "getControllingPassenger", at = @At("HEAD"), cancellable = true)
    private void kraftcity$keepHorseNavigationIndependent(CallbackInfoReturnable<LivingEntity> callback) {
        if ((Object) this instanceof Horse horse && horse.getFirstPassenger() instanceof Villager rider
                && MilitaryMount.controlsResident(rider)) callback.setReturnValue(null);
    }
}
