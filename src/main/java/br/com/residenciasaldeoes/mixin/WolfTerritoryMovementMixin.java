package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.industry.WolfTerritory;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Entity.class)
abstract class WolfTerritoryMovementMixin {
    @ModifyVariable(method="move",at=@At("HEAD"),argsOnly=true)
    private Vec3 kraftcity$respectWolfTerritories(Vec3 movement){
        return (Object)this instanceof Mob mob?WolfTerritory.limitMovement(mob,movement):movement;
    }
}
