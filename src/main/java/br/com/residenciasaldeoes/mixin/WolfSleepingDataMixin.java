package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.industry.WolfSleeping;
import br.com.kraftcity.core.AnimalAppearanceData;
import net.minecraft.world.entity.animal.wolf.Wolf;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Wolf.class)
abstract class WolfSleepingDataMixin implements WolfSleeping {
    @Override public boolean kraftcity$isResting() {
        return AnimalAppearanceData.isSet((Wolf)(Object)this, AnimalAppearanceData.RESTING_WOLF.get());
    }

    @Override public void kraftcity$setResting(boolean resting) {
        AnimalAppearanceData.update((Wolf)(Object)this, AnimalAppearanceData.RESTING_WOLF.get(), resting);
    }
}
