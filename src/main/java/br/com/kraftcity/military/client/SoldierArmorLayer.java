package br.com.kraftcity.military.client;

import br.com.kraftcity.builder.client.BuilderArmsLayer;
import br.com.residenciasaldeoes.client.ResidentAppearanceModels;
import br.com.residenciasaldeoes.client.render.ResidentVillagerRenderState;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.npc.VillagerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.VillagerRenderState;
import net.minecraft.client.resources.model.EquipmentClientInfo;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.neoforged.neoforge.client.ClientHooks;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class SoldierArmorLayer extends RenderLayer<VillagerRenderState, VillagerModel> {
    private final HumanoidModel<HumanoidRenderState> sourcePose;
    private final ArmorModelSet<SoldierArmorModel> armorModels;
    private final EquipmentLayerRenderer equipmentRenderer;
    private enum Piece { STANDARD, WAIST, LEFT, RIGHT }

    public SoldierArmorLayer(RenderLayerParent<VillagerRenderState, VillagerModel> parent,
                             EntityRendererProvider.Context context) {
        super(parent);
        sourcePose = new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_ARMOR.get(EquipmentSlot.CHEST)));
        armorModels = ArmorModelSet.bake(ModelLayers.PLAYER_ARMOR, context.getModelSet(), SoldierArmorModel::new);
        equipmentRenderer = context.getEquipmentRenderer();
    }

    @Override
    public void submit(PoseStack poses, SubmitNodeCollector collector, int light, VillagerRenderState state,
                       float yaw, float pitch) {
        if (!(state instanceof ResidentVillagerRenderState soldier) || state.isInvisible || !soldier.soldier) return;
        if (soldier.steve) {
            var player = ResidentAppearanceModels.steveModel().playerModel();
            copy(sourcePose.head, player.head);
            copy(sourcePose.body, player.body);
            copy(sourcePose.leftLeg, player.leftLeg);
            copy(sourcePose.rightLeg, player.rightLeg);
            copy(sourcePose.leftArm, player.leftArm);
            copy(sourcePose.rightArm, player.rightArm);
            for (var slot : new EquipmentSlot[]{EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.HEAD}) {
                renderPiece(poses, collector, light, soldier, slot, Piece.STANDARD, false);
            }
            return;
        }

        var root = getParentModel().root();
        copy(sourcePose.head, root.getChild("head"));
        copy(sourcePose.body, root.getChild("body"));
        sourcePose.body.zScale = 1.3F;
        copy(sourcePose.leftLeg, root.getChild("left_leg"));
        copy(sourcePose.rightLeg, root.getChild("right_leg"));
        sourcePose.rightArm.loadPose(sourcePose.rightArm.getInitialPose());
        sourcePose.leftArm.loadPose(sourcePose.leftArm.getInitialPose());
        BuilderArmsLayer.poseArms(soldier.villager, sourcePose.rightArm, sourcePose.leftArm,
                state.walkAnimationPos, state.walkAnimationSpeed, state.ageInTicks, false);

        poses.pushPose();
        FreshVillagerParts.upperBody(root, poses);
        var torsoPose = sourcePose.body.storePose();
        sourcePose.body.loadPose(PartPose.ZERO);
        sourcePose.body.zScale = 1.3F;
        renderPiece(poses, collector, light, soldier, EquipmentSlot.CHEST, Piece.STANDARD, false);
        sourcePose.body.loadPose(torsoPose);
        poses.popPose();
        renderPiece(poses, collector, light, soldier, EquipmentSlot.LEGS, Piece.WAIST, false);
        renderLeg(poses, collector, light, soldier, root, Piece.LEFT);
        renderLeg(poses, collector, light, soldier, root, Piece.RIGHT);

        var head = FreshVillagerParts.head(root);
        poses.pushPose();
        if (head != null) head.transform(poses, true);
        renderPiece(poses, collector, light, soldier, EquipmentSlot.HEAD, Piece.STANDARD, head != null);
        poses.popPose();
    }

    private void renderLeg(PoseStack poses, SubmitNodeCollector collector, int light,
                           ResidentVillagerRenderState soldier, ModelPart root, Piece side) {
        var leg = FreshVillagerParts.leg(root, side == Piece.LEFT ? "left_leg" : "right_leg");
        poses.pushPose();
        if (leg != null) leg.transform(poses, false);
        renderPiece(poses, collector, light, soldier, EquipmentSlot.LEGS, side, leg != null);
        renderPiece(poses, collector, light, soldier, EquipmentSlot.FEET, side, leg != null);
        poses.popPose();
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void renderPiece(PoseStack poses, SubmitNodeCollector collector, int light, ResidentVillagerRenderState soldier,
                             EquipmentSlot slot, Piece piece, boolean aligned) {
        var stack = soldier.villager.getItemBySlot(slot);
        var equipment = stack.get(DataComponents.EQUIPPABLE);
        if (equipment == null || equipment.slot() != slot || equipment.assetId().isEmpty()) return;
        var pose = new ArmorPose(soldier, sourcePose, slot, piece, aligned);
        var vanillaModel = armorModels.get(slot);
        var type = slot == EquipmentSlot.LEGS
                ? EquipmentClientInfo.LayerType.HUMANOID_LEGGINGS : EquipmentClientInfo.LayerType.HUMANOID;
        var model = net.neoforged.neoforge.client.extensions.common.IClientItemExtensions.of(stack)
                .getGenericArmorModel(stack, type, vanillaModel);
        if (model != vanillaModel && (piece == Piece.LEFT || piece == Piece.RIGHT)) return;
        equipmentRenderer.renderLayers(type, equipment.assetId().orElseThrow(), model, pose, stack,
                poses, collector, light, soldier.outlineColor);
    }

    private static void copy(ModelPart target, ModelPart source) {
        target.loadPose(source.storePose());
    }

    private static final class ArmorPose extends HumanoidRenderState {
        final ResidentVillagerRenderState soldier;
        final EquipmentSlot slot;
        final Piece piece;
        final boolean aligned;
        final PartPose headPose, bodyPose, leftArmPose, rightArmPose, leftLegPose, rightLegPose;

        ArmorPose(ResidentVillagerRenderState soldier, HumanoidModel<?> source, EquipmentSlot slot, Piece piece, boolean aligned) {
            this.soldier = soldier;
            this.slot = slot;
            this.piece = piece;
            this.aligned = aligned;
            ageInTicks = soldier.ageInTicks;
            walkAnimationPos = soldier.walkAnimationPos;
            walkAnimationSpeed = soldier.walkAnimationSpeed;
            xRot = soldier.xRot;
            yRot = soldier.yRot;
            ageScale = soldier.ageScale;
            entityType = soldier.entityType;
            headPose = source.head.storePose();
            bodyPose = source.body.storePose();
            leftArmPose = source.leftArm.storePose();
            rightArmPose = source.rightArm.storePose();
            leftLegPose = source.leftLeg.storePose();
            rightLegPose = source.rightLeg.storePose();
        }
    }

    private static final class SoldierArmorModel extends HumanoidModel<HumanoidRenderState> {
        private SoldierArmorModel(ModelPart root) { super(root); }

        @Override
        public void setupAnim(HumanoidRenderState state) {
            if (!(state instanceof ArmorPose pose)) {
                super.setupAnim(state);
                return;
            }
            head.loadPose(pose.slot == EquipmentSlot.HEAD && pose.aligned ? PartPose.ZERO : pose.headPose);
            body.loadPose(pose.bodyPose);
            leftArm.loadPose(pose.leftArmPose);
            rightArm.loadPose(pose.rightArmPose);
            leftLeg.loadPose(pose.piece == Piece.LEFT && pose.aligned ? PartPose.ZERO : pose.leftLegPose);
            rightLeg.loadPose(pose.piece == Piece.RIGHT && pose.aligned ? PartPose.ZERO : pose.rightLegPose);
            if (!pose.soldier.steve) {
                if (pose.slot == EquipmentSlot.HEAD) {
                    offsetAlongPartY(head, -2.8F);
                    head.yScale = .86F;
                    head.zScale = .94F;
                }
                if (pose.slot == EquipmentSlot.LEGS || pose.slot == EquipmentSlot.FEET) {
                    float padding = pose.slot == EquipmentSlot.LEGS ? .5F : 1F;
                    fitLegHeight(leftLeg, padding);
                    fitLegHeight(rightLeg, padding);
                }
                if (pose.slot == EquipmentSlot.LEGS) body.zScale = leftLeg.zScale = rightLeg.zScale = 1.55F;
            }
            copy(hat, head);
            if (pose.slot == EquipmentSlot.LEGS || pose.slot == EquipmentSlot.FEET) {
                body.visible = pose.slot == EquipmentSlot.LEGS && (pose.piece == Piece.WAIST || pose.piece == Piece.STANDARD);
                leftLeg.visible = pose.piece == Piece.LEFT || pose.piece == Piece.STANDARD;
                rightLeg.visible = pose.piece == Piece.RIGHT || pose.piece == Piece.STANDARD;
            }
        }
    }

    private static void fitLegHeight(ModelPart leg, float padding) {
        leg.yScale *= 12.5F / (12F + 2F * padding);
        offsetAlongPartY(leg, padding * leg.yScale - .25F);
        leg.xScale *= 1.06F;
    }

    private static void offsetAlongPartY(ModelPart part, float distance) {
        var offset = new Vector3f(0, distance, 0).rotate(new Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot));
        part.x += offset.x();
        part.y += offset.y();
        part.z += offset.z();
    }
}
