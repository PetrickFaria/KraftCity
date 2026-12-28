package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.military.MilitaryMount;
import br.com.residenciasaldeoes.data.ResidenceData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Slime.class)
abstract class ResidentSlimeContactMixin {
    @Shadow protected abstract boolean isDealsDamage();
    @Shadow protected abstract void dealDamage(LivingEntity target);

    @Inject(method = "push", at = @At("TAIL"))
    private void kraftcity$contactWithResidents(Entity entity, CallbackInfo callback) {
        var slime = (Slime)(Object)this;
        if (slime.getType()!=net.minecraft.world.entity.EntityType.SLIME
                || !(slime.level() instanceof ServerLevel level) || !isDealsDamage()) return;
        if (entity instanceof Villager resident && ResidenceData.get(level).owner(resident.getUUID()) != null) {
            dealDamage(resident);
        } else if (entity instanceof Horse horse && horse.getFirstPassenger() instanceof Villager rider
                && MilitaryMount.controlsResident(rider)) {
            dealDamage(horse);
        }
    }
}
