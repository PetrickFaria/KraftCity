package br.com.residenciasaldeoes.mixin;

import net.minecraft.world.entity.animal.cow.MushroomCow;
import net.minecraft.world.item.component.SuspiciousStewEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(MushroomCow.class)
public interface MushroomStewAccessor {
    @Accessor("stewEffects") SuspiciousStewEffects kraftCity$getStewEffects();
    @Accessor("stewEffects") void kraftCity$setStewEffects(SuspiciousStewEffects effects);
}
