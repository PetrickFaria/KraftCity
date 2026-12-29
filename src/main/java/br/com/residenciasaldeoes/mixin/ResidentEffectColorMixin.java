package br.com.residenciasaldeoes.mixin;

import br.com.residenciasaldeoes.FullnessRegeneration;
import java.util.List;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(LivingEntity.class)
public abstract class ResidentEffectColorMixin implements FullnessRegeneration.ParticleColor {
    @Shadow @Final private static EntityDataAccessor<List<ParticleOptions>> DATA_EFFECT_PARTICLES;

    @Override
    public boolean kraftcity$hasFullnessHeart() {
        return ((LivingEntity) (Object) this).getEntityData().get(DATA_EFFECT_PARTICLES)
                .contains(br.com.residenciasaldeoes.ResidenciasDosAldeoes.FULLNESS_HEART.get());
    }

    @Override
    public int kraftcity$particleColor() {
        var entity = (LivingEntity) (Object) this;
        for (var particle : entity.getEntityData().get(DATA_EFFECT_PARTICLES)) {
            if (particle instanceof ColorParticleOption color && color.getType() == ParticleTypes.ENTITY_EFFECT) {
                return ARGB.colorFromFloat(1, color.getRed(), color.getGreen(), color.getBlue()) & 0xffffff;
            }
        }
        return 0;
    }
}
