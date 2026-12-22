package br.com.residenciasaldeoes.mixin;

import net.minecraft.world.entity.ai.control.StandardLookControl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(StandardLookControl.class)
public interface MealLookControlAccessor {
    @Accessor("lookAtCooldown")
    void kraftcity$setLookAtCooldown(int ticks);
}
