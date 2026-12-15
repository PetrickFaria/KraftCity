package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.aquarium.AquariumAnimals;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Entity.class)
public abstract class AquariumMovementMixin {
    @ModifyVariable(method = "move", at = @At("HEAD"), argsOnly = true)
    private Vec3 kraftcity$stayInAquarium(Vec3 motion) {
        return AquariumAnimals.keepInWater((Entity)(Object)this, motion);
    }

    @ModifyVariable(method = "move", ordinal = 1, at = @At(value = "INVOKE_ASSIGN",
            target = "Lnet/minecraft/world/entity/Entity;collide(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 kraftcity$keepVanillaStepInWater(Vec3 motion) {
        return AquariumAnimals.keepResolvedMovementInAquarium((Entity)(Object)this, motion);
    }
}
