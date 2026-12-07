package br.com.residenciasaldeoes.mixin;

import br.com.residenciasaldeoes.ResidentialMeals;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
abstract class MealSeatingCollisionMixin {
    @Inject(method="push(Lnet/minecraft/world/entity/Entity;)V",at=@At("HEAD"),cancellable=true)
    private void kraftcity$keepMealSeats(Entity other,CallbackInfo callback) {
        if((Object)this instanceof Villager resident&&other instanceof Villager visitor
                &&(ResidentialMeals.seated(resident)||ResidentialMeals.seated(visitor)))callback.cancel();
    }
}
