package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.industry.WolfTrainerWork;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.wolf.Wolf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(TamableAnimal.class)
abstract class ProfessionalWolfLoadMixin {
    @Redirect(method = "readAdditionalSaveData", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/TamableAnimal;setTame(ZZ)V"))
    private void kraftcity$loadTamingWithoutReset(TamableAnimal animal, boolean tame, boolean applySideEffects) {
        // Forge data is already loaded here, before vanilla can replace the saved health attributes.
        if (!tame && animal instanceof Wolf wolf && WolfTrainerWork.restoreTaming(wolf)) return;
        animal.setTame(tame, applySideEffects);
    }
}
