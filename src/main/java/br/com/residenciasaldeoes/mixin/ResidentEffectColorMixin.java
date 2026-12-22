package br.com.residenciasaldeoes.mixin;

import br.com.residenciasaldeoes.FullnessRegeneration;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.util.ARGB;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(LivingEntity.class)
public abstract class ResidentEffectColorMixin implements FullnessRegeneration.ParticleColor {
    @Shadow @Final private static EntityDataAccessor<List<ParticleOptions>> DATA_EFFECT_PARTICLES;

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

    @Redirect(method = "updateSynchronizedMobEffectParticles", at = @At(value = "INVOKE",
            target = "Ljava/util/stream/Stream;map(Ljava/util/function/Function;)Ljava/util/stream/Stream;"))
    private Stream<ParticleOptions> kraftcity$fullnessParticleColor(Stream<MobEffectInstance> effects,
                                                                    Function<MobEffectInstance, ParticleOptions> vanilla) {
        if (!((Object) this instanceof Villager)) return effects.map(vanilla);
        return effects.map(effect -> effect.getEffect().is(MobEffects.REGENERATION)
                && ((FullnessRegeneration) effect).kraftcity$isFullnessRegeneration()
                    ? ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, ARGB.opaque(FullnessRegeneration.PARTICLE_COLOR))
                    : vanilla.apply(effect));
    }
}
