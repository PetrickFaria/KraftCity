package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.client.WorldPreviews;
import br.com.kraftcity.industry.client.FishingLines;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
abstract class WorldPreviewsMixin {
    @Inject(method = "submitFeatures", at = @At("HEAD"))
    private void kraftcity$prepareFishingLines(LevelRenderState state, SubmitNodeCollector collector,
                                             boolean outline, CallbackInfo callback) {
        FishingLines.beginWorldFrame();
    }

    @Inject(method="submitFeatures",at=@At(value="INVOKE",
            target="Lnet/minecraft/client/renderer/LevelRenderer;finalizeGizmoCollection()V"))
    private void kraftcity$extractWorldPreviews(LevelRenderState state,SubmitNodeCollector collector,
                                               boolean outline,CallbackInfo callback){
        try(var scope=((LevelRenderer)(Object)this).collectPerFrameRenderThreadGizmos()){
            WorldPreviews.extract(state.cameraRenderState);
            FishingLines.submit(state.cameraRenderState, collector);
            br.com.kraftcity.builder.client.BuilderClient.extract(state,collector);
        }
    }
}
