package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.client.WorkerPose;
import java.lang.reflect.Method;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "traben.entity_model_features.models.animation.math.EMFMath", remap = false)
public abstract class AquaristEmfPoseMixin {
    @Unique private static final Method KRAFTCITY_CURRENT_EMF_ENTITY = kraftcity$findEntityAccessor();

    @Unique
    private static Method kraftcity$findEntityAccessor() {
        try {
            return Class.forName("traben.entity_model_features.EMFAnimationApi").getMethod("getCurrentEntity");
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            return null;
        }
    }

    @Inject(method = "isInWater", at = @At("HEAD"), cancellable = true, require = 0)
    private static void kraftcity$avoidSecondSwimPose(CallbackInfoReturnable<Boolean> callback) {
        if (KRAFTCITY_CURRENT_EMF_ENTITY == null) return;
        try {
            // The aquarist already has a world position and a whole-body swimming pose.
            if (KRAFTCITY_CURRENT_EMF_ENTITY.invoke(null) instanceof Villager worker
                    && WorkerPose.active(worker) && WorkerPose.profession(worker) == Profession.AQUARIST) {
                callback.setReturnValue(false);
            }
        } catch (ReflectiveOperationException ignored) {
            // EMF remains responsible for its regular water animation when its API is unavailable.
        }
    }
}
