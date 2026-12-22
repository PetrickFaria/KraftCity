package br.com.residenciasaldeoes.mixin;

import br.com.residenciasaldeoes.client.VillagerSkinTextures;
import br.com.residenciasaldeoes.client.render.ResidentVillagerRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererOpacityMixin {
    @SuppressWarnings("unchecked")
    @Inject(method = "getRenderType", at = @At("HEAD"), cancellable = true)
    private void kraftcity$selectResidentBase(LivingEntityRenderState state, boolean visible,
            boolean translucent, boolean glowing, CallbackInfoReturnable<RenderType> callback) {
        if (!visible || !(state instanceof ResidentVillagerRenderState resident)) return;
        if (resident.opacity < 100 || resident.completeSkin && VillagerSkinTextures.hasFractionalAlpha(resident.skin)) {
            var renderer = (LivingEntityRenderer<?, LivingEntityRenderState, ?>) (Object) this;
            callback.setReturnValue(RenderTypes.entityTranslucent(renderer.getTextureLocation(state)));
        }
    }

    @Inject(method = "getModelTint", at = @At("HEAD"), cancellable = true)
    private void kraftcity$tintResident(LivingEntityRenderState state, CallbackInfoReturnable<Integer> callback) {
        if (state instanceof ResidentVillagerRenderState resident) callback.setReturnValue(resident.tint());
    }
}
