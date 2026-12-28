package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.military.HorseStrike;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractHorse.class)
public abstract class HorseStrikeEventMixin implements HorseStrike.Visual {
    @Unique private int kraftcity$strikeStart = -HorseStrike.DURATION - 1;

    @Inject(method = "handleEntityEvent", at = @At("HEAD"))
    private void kraftcity$startStrike(byte event, CallbackInfo info) {
        if (event == HorseStrike.START) kraftcity$strikeStart = ((AbstractHorse) (Object) this).tickCount;
    }

    @Override
    public float kraftcity$strikeAge(float partialTick) {
        float age = ((AbstractHorse) (Object) this).tickCount - kraftcity$strikeStart + partialTick;
        return age >= HorseStrike.DURATION ? -1 : age;
    }
}
