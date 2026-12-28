package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.employment.client.WorkerPose;
import br.com.residenciasaldeoes.client.render.ResidentVillagerRenderState;
import net.minecraft.client.model.npc.VillagerModel;
import net.minecraft.client.renderer.entity.state.VillagerRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(VillagerModel.class)
public abstract class BuilderVillagerArmsMixin {
    @Unique private boolean kraftcity$restoreArms;
    @Unique private boolean kraftcity$priorVisibility;

    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/VillagerRenderState;)V", at = @At("HEAD"))
    private void kraftcity$restorePose(VillagerRenderState state, CallbackInfo callback) {
        if (!kraftcity$restoreArms) return;
        ((VillagerModel)(Object)this).root().getChild("arms").visible = kraftcity$priorVisibility;
        kraftcity$restoreArms = false;
    }

    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/VillagerRenderState;)V", at = @At("TAIL"))
    private void kraftcity$pose(VillagerRenderState state, CallbackInfo callback) {
        if (!(state instanceof ResidentVillagerRenderState resident) || !(resident.workArms || resident.building)) return;
        var root = ((VillagerModel)(Object)this).root();
        var arms = root.getChild("arms");
        kraftcity$priorVisibility = arms.visible;
        kraftcity$restoreArms = true;
        arms.visible = false;
        if (resident.mountedRear>0 && root.hasChild("right_leg") && root.hasChild("left_leg"))
            WorkerPose.ridingLegs(root.getChild("right_leg"),root.getChild("left_leg"),resident.mountedRear);
        root.getChild("body").xRot += .27F * WorkerPose.action(resident.villager, state.ageInTicks);
    }
}
