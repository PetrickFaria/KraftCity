package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.builder.client.BuilderClient;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.client.WorkerPose;
import br.com.residenciasaldeoes.client.render.ResidentVillagerRenderState;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
abstract class ResidentNameTagMixin {
    @Inject(method = "submitNameTag", at = @At("TAIL"))
    private void kraftcity$submitProfession(EntityRenderState state, PoseStack poses,
                                             SubmitNodeCollector collector, CameraRenderState camera,
                                             CallbackInfo callback) {
        if (!(state instanceof ResidentVillagerRenderState resident) || resident.villager == null
                || state.nameTag == null || state.nameTagAttachment == null) return;
        var profession = WorkerPose.profession(resident.villager);
        if (profession == null) return;

        int line = 10;
        collector.submitNameTag(poses, state.nameTagAttachment, line,
                Component.literal("(" + WorkerPose.professionLabel(resident.villager, profession) + ")"), !state.isDiscrete,
                state.lightCoords, state.distanceToCameraSq, camera);
        if (profession == Profession.BUILDER) {
            var missing = BuilderClient.missing(resident.villager);
            if (missing != null) collector.submitNameTag(poses, state.nameTagAttachment, line - 21,
                    missing.copy().withColor(0xFFD68A), !state.isDiscrete, state.lightCoords,
                    state.distanceToCameraSq, camera);
        }
    }
}
