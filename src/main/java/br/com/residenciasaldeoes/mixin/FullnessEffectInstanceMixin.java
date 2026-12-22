package br.com.residenciasaldeoes.mixin;

import br.com.residenciasaldeoes.FullnessRegeneration;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.DynamicOps;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import net.minecraft.world.effect.MobEffectInstance;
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

    @Shadow @Final @Mutable public static Codec<MobEffectInstance> CODEC;
    @Shadow private MobEffectInstance hiddenEffect;

    @Inject(method = "<clinit>", at = @At("TAIL"))
    private static void kraftcity$addPersistence(CallbackInfo callback) {
        var vanilla = CODEC;
        CODEC = new Codec<>() {
            @Override
            public <T> DataResult<Pair<MobEffectInstance, T>> decode(DynamicOps<T> ops, T input) {
                return vanilla.decode(ops, input).map(pair -> {
                    kraftcity$readMarkers(pair.getFirst(), new Dynamic<>(ops, input));
                    return pair;
                });
            }

            @Override
            public <T> DataResult<T> encode(MobEffectInstance effect, DynamicOps<T> ops, T prefix) {
                return vanilla.encode(effect, ops, prefix)
                        .map(encoded -> kraftcity$writeMarkers(effect, new Dynamic<>(ops, encoded)).getValue());
            }
        };
    }

    @Unique private static void kraftcity$readMarkers(MobEffectInstance effect, Dynamic<?> data) {
        var state = (FullnessEffectInstanceMixin)(Object)effect;
        state.kraftcity$fullnessRegeneration = data.get(FULLNESS_REGENERATION).asBoolean(false);
        if (state.hiddenEffect != null) {
            data.get("hidden_effect").result().ifPresent(hidden -> kraftcity$readMarkers(state.hiddenEffect, hidden));
        }
    }

    @Unique private static <T> Dynamic<T> kraftcity$writeMarkers(MobEffectInstance effect, Dynamic<T> data) {
        var state = (FullnessEffectInstanceMixin)(Object)effect;
        if (state.kraftcity$fullnessRegeneration) {
            data = data.set(FULLNESS_REGENERATION, data.createBoolean(true));
        }
        if (state.hiddenEffect != null) {
            data = data.update("hidden_effect", hidden -> kraftcity$writeMarkers(state.hiddenEffect, hidden));
        }
        return data;
    }
}
