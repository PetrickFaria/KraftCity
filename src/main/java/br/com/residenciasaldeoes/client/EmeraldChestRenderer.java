package br.com.residenciasaldeoes.client;

import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.block.EmeraldChestBlockEntity;
import br.com.residenciasaldeoes.block.EmeraldChestBodyBlock;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.phys.Vec3;

/** Draws the approved block body and rotates the separate lid around its hinge. */
public final class EmeraldChestRenderer implements BlockEntityRenderer<EmeraldChestBlockEntity, EmeraldChestRenderer.State> {

    public static final class State extends BlockEntityRenderState {
        private BlockState body;
        private BlockState lid;
        private Direction facing;
        private float openness;
    }

    public EmeraldChestRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(EmeraldChestBlockEntity entity, State state, float partial, Vec3 camera,
                                   ModelFeatureRenderer.CrumblingOverlay breakProgress) {
        BlockEntityRenderer.super.extractRenderState(entity,state,partial,camera,breakProgress);
        state.facing = entity.getBlockState().getValue(ChestBlock.FACING);
        float closed = 1F - entity.getOpenNess(partial);
        state.openness = 1F - closed * closed * closed;
        var body = ResidenciasDosAldeoes.EMERALD_CHEST_BODY.get().defaultBlockState()
                .setValue(EmeraldChestBodyBlock.FACING,Direction.NORTH)
                .setValue(EmeraldChestBodyBlock.LID,false);
        state.body = body;
        state.lid = body.setValue(EmeraldChestBodyBlock.LID,true);
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        pose.pushPose();
        try {
            pose.translate(.5,0,.5);
            float rotation=switch(state.facing){case EAST->90F;case SOUTH->180F;case WEST->270F;default->0F;};
            pose.mulPose(Axis.YP.rotationDegrees(-rotation));
            pose.translate(-.5,0,-.5);
            collector.submitBlock(pose,state.body,state.lightCoords,OverlayTexture.NO_OVERLAY,0);
            pose.translate(.5,13D/16D,15D/16D);
            pose.mulPose(Axis.XP.rotation(state.openness*((float)Math.PI/2F)));
            pose.translate(-.5,-13D/16D,-15D/16D);
            collector.submitBlock(pose,state.lid,state.lightCoords,OverlayTexture.NO_OVERLAY,0);
        } finally {
            pose.popPose();
        }
    }
}
