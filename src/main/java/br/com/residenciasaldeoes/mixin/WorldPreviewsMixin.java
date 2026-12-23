package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.builder.client.BuilderClient;
import br.com.kraftcity.client.WorldPreviews;
import br.com.kraftcity.industry.client.FishingLines;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.state.LevelRenderState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelRenderer.class)
abstract class WorldPreviewsMixin {
    @Unique private Frustum kraftcity$frameFrustum;

    @Inject(method = "prepareCullFrustum", at = @At("RETURN"))
    private void kraftcity$storeFrustum(Matrix4f view, Matrix4f projection, Vec3 camera,
                                       CallbackInfoReturnable<Frustum> callback) {
        kraftcity$frameFrustum = callback.getReturnValue();
    }

    @Inject(method = "submitEntities", at = @At("HEAD"))
    private void kraftcity$prepareFishingLines(PoseStack pose, LevelRenderState state,
                                               SubmitNodeCollector collector, CallbackInfo callback) {
        FishingLines.beginWorldFrame();
    }

    @Inject(method = "submitBlockEntities", at = @At("TAIL"))
    private void kraftcity$extractWorldPreviews(PoseStack pose, LevelRenderState state,
                                               SubmitNodeStorage collector, CallbackInfo callback) {
        if (kraftcity$frameFrustum == null) return;
        try (var scope = ((LevelRenderer) (Object) this).collectPerFrameGizmos()) {
            WorldPreviews.extract(state.cameraRenderState, kraftcity$frameFrustum);
            FishingLines.submit(state.cameraRenderState, collector);
            BuilderClient.extract(state, collector, kraftcity$frameFrustum);
        }
    }
}
