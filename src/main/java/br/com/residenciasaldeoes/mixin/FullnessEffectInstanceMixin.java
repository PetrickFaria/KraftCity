package br.com.residenciasaldeoes.mixin;

import br.com.residenciasaldeoes.FullnessRegeneration;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MobEffectInstance.class)
public abstract class FullnessEffectInstanceMixin implements FullnessRegeneration {
    @Unique private static final String FULLNESS_REGENERATION = "KraftCityFullnessRegeneration";
    @Unique private boolean kraftcity$fullnessRegeneration;

    @Override
    public boolean kraftcity$isFullnessRegeneration() {
        return kraftcity$fullnessRegeneration;
    }

    @Override
    public void kraftcity$setFullnessRegeneration(boolean fullnessRegeneration) {
        kraftcity$fullnessRegeneration = fullnessRegeneration;
    }

    // Vanilla copies these details when saving an overridden effect and when restoring it.
    @Inject(method = "setDetailsFrom", at = @At("RETURN"))
    private void kraftcity$copyFullness(MobEffectInstance source, CallbackInfo ci) {
        kraftcity$fullnessRegeneration = ((FullnessRegeneration) source).kraftcity$isFullnessRegeneration();
    }

    // Follow the source that supplies the active duration, including ordinary regeneration replacing it.
    @Inject(method = "update", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD,
            target = "Lnet/minecraft/world/effect/MobEffectInstance;duration:I", shift = At.Shift.AFTER))
    private void kraftcity$updateFullness(MobEffectInstance source, CallbackInfoReturnable<Boolean> cir) {
        kraftcity$fullnessRegeneration = ((FullnessRegeneration) source).kraftcity$isFullnessRegeneration();
    }

    @Inject(method = "writeDetailsTo", at = @At("RETURN"))
    private void kraftcity$saveFullness(CompoundTag tag, CallbackInfo ci) {
        if (kraftcity$fullnessRegeneration) tag.putBoolean(FULLNESS_REGENERATION, true);
    }

    @Inject(method = "loadSpecifiedEffect", at = @At("RETURN"))
    private static void kraftcity$loadFullness(MobEffect effect, CompoundTag tag,
                                               CallbackInfoReturnable<MobEffectInstance> cir) {
        if (effect == MobEffects.REGENERATION && tag.getBooleanOr(FULLNESS_REGENERATION, false)) {
            ((FullnessRegeneration) cir.getReturnValue()).kraftcity$setFullnessRegeneration(true);
        }
    }
}
