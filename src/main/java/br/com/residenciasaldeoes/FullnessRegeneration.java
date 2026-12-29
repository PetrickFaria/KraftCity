package br.com.residenciasaldeoes;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

public interface FullnessRegeneration {
    boolean kraftcity$isFullnessRegeneration();

    void kraftcity$setFullnessRegeneration(boolean fullnessRegeneration);

    interface ParticleColor {
        int kraftcity$particleColor();
        boolean kraftcity$hasFullnessHeart();
    }

    static MobEffectInstance create() {
        var effect = new MobEffectInstance(MobEffects.REGENERATION, 300);
        ((FullnessRegeneration) effect).kraftcity$setFullnessRegeneration(true);
        return effect;
    }
}
