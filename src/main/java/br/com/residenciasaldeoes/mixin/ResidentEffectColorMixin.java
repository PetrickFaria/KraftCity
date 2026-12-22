package br.com.residenciasaldeoes.mixin;

import br.com.residenciasaldeoes.FullnessRegeneration;
import java.util.Collection;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.alchemy.PotionUtils;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(LivingEntity.class)
public abstract class ResidentEffectColorMixin implements FullnessRegeneration.ParticleColor {
    @Shadow @Final private static EntityDataAccessor<Integer> DATA_EFFECT_COLOR_ID;

    @Override
    public int kraftcity$particleColor() {
        return ((LivingEntity) (Object) this).getEntityData().get(DATA_EFFECT_COLOR_ID);
    }

    @Redirect(method = "updateInvisibilityStatus", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/alchemy/PotionUtils;getColor(Ljava/util/Collection;)I"))
    private int kraftcity$fullnessParticleColor(Collection<MobEffectInstance> effects) {
        if (!((Object) this instanceof Villager resident)) return PotionUtils.getColor(effects);
        var regeneration = resident.getEffect(MobEffects.REGENERATION);
        if (regeneration == null || !regeneration.isVisible()
                || !((FullnessRegeneration) regeneration).kraftcity$isFullnessRegeneration()) {
            return PotionUtils.getColor(effects);
        }

        // The result feeds the vanilla renderer and preserves the weight of every other visible effect.
        int red = 0, green = 0, blue = 0, weight = 0;
        for (var effect : effects) {
            if (!effect.isVisible()) continue;
            int color = effect == regeneration ? FullnessRegeneration.PARTICLE_COLOR : effect.getEffect().getColor();
            int strength = effect.getAmplifier() + 1;
            red += ((color >> 16) & 255) * strength;
            green += ((color >> 8) & 255) * strength;
            blue += (color & 255) * strength;
            weight += strength;
        }
        return (red / weight << 16) | (green / weight << 8) | blue / weight;
    }
}
