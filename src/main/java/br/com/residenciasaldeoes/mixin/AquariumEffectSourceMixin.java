package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.aquarium.AquariumAnimals;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
abstract class AquariumEffectSourceMixin {
    @Inject(method="addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z",
            at=@At("HEAD"),cancellable=true)
    private void kraftcity$protectFromLinkedAquaticEffects(MobEffectInstance effect,Entity source,CallbackInfoReturnable<Boolean> callback){
        if(source instanceof Mob animal&&effect.getEffect().value().getCategory()==MobEffectCategory.HARMFUL
                &&AquariumAnimals.protects(animal,(LivingEntity)(Object)this))callback.setReturnValue(false);
    }
}
