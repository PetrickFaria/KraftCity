package br.com.residenciasaldeoes.mixin;

import br.com.residenciasaldeoes.client.ResidentOpacity;
import br.com.residenciasaldeoes.client.ResidentSkinRenderType;
import br.com.residenciasaldeoes.client.VillagerSkinTextures;
import br.com.residenciasaldeoes.client.ResidentAppearanceModels;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Scopes the render override to the current resident villager only. */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererOpacityMixin {
    /** Selects the PNG blend pass without changing the resident's model or opacity scope. */
    @SuppressWarnings("unchecked")
    @Inject(method = "getRenderType", at = @At("HEAD"), cancellable = true)
    private void residenciasaldeoes$selectResidentBase(LivingEntity entity, boolean bodyVisible,
            boolean translucent, boolean glowing, CallbackInfoReturnable<RenderType> cir) {
        if (!bodyVisible || translucent || !(entity instanceof Villager villager)) return;
        if (VillagerSkinTextures.isComplete(villager.getUUID())) {
            var texture = VillagerSkinTextures.get(villager.getUUID());
            if (VillagerSkinTextures.hasFractionalAlpha(texture)) {
                cir.setReturnValue(ResidentSkinRenderType.blended(texture));
                return;
            }
        }
        if (!glowing && ResidentAppearanceModels.usesSteve(villager) && ResidentOpacity.renderingPercent() < 100) {
            // EntityRenderer declares this abstract method; the mixin target inherits it.
            Identifier texture = ((EntityRenderer<LivingEntity>) (Object) this).getTextureLocation(entity);
            cir.setReturnValue(RenderType.entityTranslucent(texture));
        }
    }

    @Inject(method = "render", at = @At("HEAD"))
    private void residenciasaldeoes$beginOpacityRender(LivingEntity entity, float yaw, float partialTick,
            com.mojang.blaze3d.vertex.PoseStack poses,
            net.minecraft.client.renderer.MultiBufferSource buffers, int packedLight, CallbackInfo ci) {
        ResidentOpacity.beginRender(entity);
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void residenciasaldeoes$endOpacityRender(LivingEntity entity, float yaw, float partialTick,
            com.mojang.blaze3d.vertex.PoseStack poses,
            net.minecraft.client.renderer.MultiBufferSource buffers, int packedLight, CallbackInfo ci) {
        ResidentOpacity.endRender();
    }
}
