package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.military.MilitaryStrike;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Villager.class)
public abstract class MilitaryStrikeEventMixin implements MilitaryStrike.Visual {
    @Unique private int kraftcity$militaryStrikeStart = -MilitaryStrike.DURATION - 1;
    @Unique private float kraftcity$militaryStrikePitch;

    @Inject(method = "handleEntityEvent", at = @At("HEAD"))
    private void kraftcity$displayStrike(byte event, CallbackInfo info) {
        if (event == MilitaryStrike.MAIN_HAND) kraftcity$startAimedStrike(0);
    }

    @Override
    public void kraftcity$startAimedStrike(float pitch) {
        kraftcity$militaryStrikeStart = ((Villager)(Object)this).tickCount;
        kraftcity$militaryStrikePitch = pitch;
    }

    @Override
    public float kraftcity$militaryStrikePitch() {
        return kraftcity$militaryStrikePitch;
    }

    @Override
    public float kraftcity$militaryStrikeAge(float partialTick) {
        float age = ((Villager) (Object) this).tickCount - kraftcity$militaryStrikeStart + partialTick;
        return age < MilitaryStrike.DURATION ? age : -1;
    }
}
