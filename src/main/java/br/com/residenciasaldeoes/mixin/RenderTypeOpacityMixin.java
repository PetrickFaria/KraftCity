package br.com.residenciasaldeoes.mixin;

import br.com.residenciasaldeoes.client.ResidentOpacity;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Replaces cutout entity passes with translucent passes only while a resident is drawn. */
@Mixin(RenderType.class)
public abstract class RenderTypeOpacityMixin {
    @Inject(method = "entityCutout(Lnet/minecraft/resources/Identifier;)Lnet/minecraft/client/renderer/rendertype/RenderType;", at = @At("HEAD"), cancellable = true)
    private static void residenciasaldeoes$translucentCutout(Identifier texture,
            CallbackInfoReturnable<RenderType> cir) {
        if (ResidentOpacity.renderingPercent() < 100) cir.setReturnValue(RenderType.entityTranslucent(texture));
    }

    @Inject(method = "entityCutoutNoCull(Lnet/minecraft/resources/Identifier;)Lnet/minecraft/client/renderer/rendertype/RenderType;", at = @At("HEAD"), cancellable = true)
    private static void residenciasaldeoes$translucentCutoutNoCull(Identifier texture,
            CallbackInfoReturnable<RenderType> cir) {
        if (ResidentOpacity.renderingPercent() < 100) cir.setReturnValue(RenderType.entityTranslucent(texture));
    }
    @Inject(method = "entityCutoutNoCull(Lnet/minecraft/resources/Identifier;Z)Lnet/minecraft/client/renderer/rendertype/RenderType;",
            at = @At("HEAD"), cancellable = true)
    private static void residenciasaldeoes$translucentOutlinedCutout(Identifier texture, boolean outline,
            CallbackInfoReturnable<RenderType> cir) {
        if (ResidentOpacity.renderingPercent() < 100) cir.setReturnValue(RenderType.entityTranslucent(texture, outline));
    }

}
