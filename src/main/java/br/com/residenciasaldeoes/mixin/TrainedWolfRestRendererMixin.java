package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.industry.client.TrainedWolfEyesLayer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.WolfModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.WolfRenderer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraftforge.fml.ModList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WolfRenderer.class)
abstract class TrainedWolfRestRendererMixin extends MobRenderer<Wolf, WolfModel<Wolf>> {
    @Unique private WolfModel<Wolf> kraftcity$groundRestModel;
    @Unique private WolfModel<Wolf> kraftcity$previousWolfModel;

    protected TrainedWolfRestRendererMixin(EntityRendererProvider.Context context, WolfModel<Wolf> model, float shadow) {
        super(context, model, shadow);
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void kraftcity$addClosedEyes(EntityRendererProvider.Context context, CallbackInfo info) {
        addLayer(new TrainedWolfEyesLayer(this));
    }

    @Inject(method = "render(Lnet/minecraft/world/entity/animal/Wolf;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"))
    private void kraftcity$useRestModelWithEmf(Wolf wolf, float yaw, float partialTick, PoseStack poses,
                                               MultiBufferSource buffers, int light, CallbackInfo info) {
        if (!wolf.hasPose(Pose.SLEEPING) || !wolf.isTame() || wolf.getOwnerUUID() != null
                || !ModList.get().isLoaded("entity_model_features")) return;
        // EMF can overwrite the vanilla part poses while it renders a custom wolf rig.
        // Bake the ground-rest geometry directly, leaving the renderer's textures and layers in place.
        if (kraftcity$groundRestModel == null) kraftcity$groundRestModel = new WolfModel<>(WolfModel.createBodyLayer().bakeRoot());
        kraftcity$previousWolfModel = model;
        model = kraftcity$groundRestModel;
    }

    @Inject(method = "render(Lnet/minecraft/world/entity/animal/Wolf;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("RETURN"))
    private void kraftcity$restoreWolfModel(Wolf wolf, float yaw, float partialTick, PoseStack poses,
                                             MultiBufferSource buffers, int light, CallbackInfo info) {
        if (kraftcity$previousWolfModel == null) return;
        model = kraftcity$previousWolfModel;
        kraftcity$previousWolfModel = null;
    }
}
