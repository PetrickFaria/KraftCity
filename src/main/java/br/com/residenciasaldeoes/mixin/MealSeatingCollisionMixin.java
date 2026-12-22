package br.com.residenciasaldeoes.mixin;

import br.com.residenciasaldeoes.ResidentialMeals;
import br.com.residenciasaldeoes.ResidentPassage;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
abstract class MealSeatingCollisionMixin {
    @Inject(method="push(Lnet/minecraft/world/entity/Entity;)V",at=@At("HEAD"),cancellable=true)
    private void kraftcity$keepMealSeats(Entity other,CallbackInfo callback) {
        if(!((Object)this instanceof Villager resident)||!(other instanceof Villager visitor))return;
        if(ResidentialMeals.seated(resident)||ResidentialMeals.seated(visitor)
                ||resident.level() instanceof ServerLevel level&&ResidentPassage.yieldPush(level,resident,visitor))
            callback.cancel();
    }
}
