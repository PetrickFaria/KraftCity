package br.com.residenciasaldeoes.client;

import br.com.kraftcity.builder.client.BuilderArmsLayer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import br.com.residenciasaldeoes.client.render.ResidentVillagerRenderState;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.VillagerRenderState;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import br.com.kraftcity.employment.client.WorkerPose;

public final class SteveWorkerToolLayer extends RenderLayer<VillagerRenderState,EntityModel<VillagerRenderState>> {
    public SteveWorkerToolLayer(RenderLayerParent<VillagerRenderState,EntityModel<VillagerRenderState>> parent){super(parent);}

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector collector, int light, VillagerRenderState state,
                       float yaw, float pitch) {
        if (!(state instanceof ResidentVillagerRenderState resident) || !(getParentModel() instanceof SteveVillagerModel steve)
                || state.isInvisible) return;
        var model = steve.playerModel();
        if (WorkerPose.active(resident.villager) || WorkerPose.mountedKnight(resident.villager)) {
            BuilderArmsLayer.renderTool(pose, collector, light, resident, model.rightArm);
            if (resident.soldier) BuilderArmsLayer.renderShield(pose, collector, light, resident, model.leftArm);
        } else BuilderArmsLayer.renderBack(pose, collector, light, resident, model.body, model.jacket.visible ? 2.25F : 2F);
    }
}
