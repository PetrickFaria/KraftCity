package br.com.kraftcity.industry.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.WolfModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.animal.Wolf;

public final class TrainedWolfEyesLayer extends RenderLayer<Wolf,WolfModel<Wolf>> {
    private static final ResourceLocation CLOSED_EYES =
            new ResourceLocation("residenciasaldeoes", "textures/entity/trained_wolf_closed_eyes.png");

    public TrainedWolfEyesLayer(RenderLayerParent<Wolf,WolfModel<Wolf>> parent) {
        super(parent);
    }

    @Override public void render(PoseStack poses, MultiBufferSource buffers, int light, Wolf wolf,
            float swing, float speed, float partialTick, float age, float yaw, float pitch) {
        if (!wolf.hasPose(Pose.SLEEPING) || !wolf.isTame() || wolf.getOwnerUUID()!=null || wolf.isInvisible()) return;
        var eyes = buffers.getBuffer(RenderType.entityCutoutNoCull(CLOSED_EYES));
        getParentModel().renderToBuffer(poses, eyes, light, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
    }
}
