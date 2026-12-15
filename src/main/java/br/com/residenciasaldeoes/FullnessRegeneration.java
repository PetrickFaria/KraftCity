package br.com.residenciasaldeoes;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

public interface FullnessRegeneration {
    int PARTICLE_COLOR = 0x55CD58;

    boolean kraftcity$isFullnessRegeneration();

    void kraftcity$setFullnessRegeneration(boolean fullnessRegeneration);

    interface ParticleColor {
        int kraftcity$particleColor();
    }

    static MobEffectInstance create() {
        var effect = new MobEffectInstance(MobEffects.REGENERATION, 300);
        ((FullnessRegeneration) effect).kraftcity$setFullnessRegeneration(true);
        return effect;
    }
}
