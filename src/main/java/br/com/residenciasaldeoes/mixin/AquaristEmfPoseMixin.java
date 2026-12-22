package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.client.WorkerPose;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "traben.entity_model_features.models.animation.EMFAnimationEntityContext", remap = false)
public abstract class AquaristEmfPoseMixin {
    @Unique private static boolean kraftcity$usesAquaticPose;

    @Inject(method = "newEntity", at = @At("HEAD"), require = 0)
    private static void kraftcity$selectAquaticPose(@Coerce Object entity, CallbackInfo callback) {
        kraftcity$usesAquaticPose = entity instanceof Villager worker
                && WorkerPose.active(worker) && WorkerPose.profession(worker) == Profession.AQUARIST;
    }

    @Inject(method = "isInWater", at = @At("HEAD"), cancellable = true, require = 0)
    private static void kraftcity$avoidSecondSwimPose(CallbackInfoReturnable<Boolean> callback) {
        // Fresh Animations lowers the model to mimic a vanilla villager bobbing in deep water.
        // The aquarist already has a world position and a whole-body pose for aquatic work.
        if (kraftcity$usesAquaticPose) callback.setReturnValue(false);
    }
}
