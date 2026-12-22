package br.com.residenciasaldeoes.client;

import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.block.EmeraldChestBlockEntity;
import br.com.residenciasaldeoes.block.EmeraldChestBodyBlock;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.phys.Vec3;

/** Draws the approved block body and rotates the separate lid around its hinge. */
public final class EmeraldChestRenderer implements BlockEntityRenderer<EmeraldChestBlockEntity, EmeraldChestRenderer.State> {
    private final BlockModelResolver models;

    public static final class State extends BlockEntityRenderState {
        private final BlockModelRenderState body = new BlockModelRenderState();
        private final BlockModelRenderState lid = new BlockModelRenderState();
        private Direction facing;
        private float openness;
    }

    public EmeraldChestRenderer(BlockEntityRendererProvider.Context context) {
        models = context.blockModelResolver();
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
        models.update(state.body,body,BlockDisplayContext.create());
        models.update(state.lid,body.setValue(EmeraldChestBodyBlock.LID,true),BlockDisplayContext.create());
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        pose.pushPose();
        try {
            pose.translate(.5,0,.5);
            float rotation=switch(state.facing){case EAST->90F;case SOUTH->180F;case WEST->270F;default->0F;};
            pose.rotate(Axis.YP.rotationDegrees(-rotation));
            pose.translate(-.5,0,-.5);
            state.body.submit(pose,collector,state.lightCoords,OverlayTexture.NO_OVERLAY,0);
            pose.translate(.5,13D/16D,15D/16D);
            pose.rotate(Axis.XP.rotation(state.openness*((float)Math.PI/2F)));
            pose.translate(-.5,-13D/16D,-15D/16D);
            state.lid.submit(pose,collector,state.lightCoords,OverlayTexture.NO_OVERLAY,0);
        } finally {
            pose.popPose();
        }
    }
}
