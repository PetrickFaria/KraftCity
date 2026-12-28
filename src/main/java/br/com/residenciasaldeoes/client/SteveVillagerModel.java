package br.com.residenciasaldeoes.client;

import br.com.kraftcity.builder.client.BuilderArmsLayer;
import br.com.kraftcity.employment.client.WorkerPose;
import br.com.residenciasaldeoes.client.render.ResidentVillagerRenderState;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.VillagerRenderState;

/** Classic player geometry animated from the resident's native villager render state. */
public final class SteveVillagerModel extends EntityModel<VillagerRenderState> {
    private final PlayerModel playerModel;
    private final AvatarRenderState pose = new AvatarRenderState();

    public SteveVillagerModel(ModelPart root) {
        super(root);
        playerModel = new PlayerModel(root, false);
        pose.showHat = pose.showJacket = true;
        pose.showLeftSleeve = pose.showRightSleeve = true;
        pose.showLeftPants = pose.showRightPants = true;
    }

    public PlayerModel playerModel() { return playerModel; }

    @Override
    public void setupAnim(VillagerRenderState state) {
        pose.ageInTicks = state.ageInTicks;
        pose.isBaby = state.isBaby;
        pose.xRot = state.xRot;
        pose.yRot = state.yRot;
        pose.walkAnimationPos = state.walkAnimationPos;
        pose.walkAnimationSpeed = state.walkAnimationSpeed;
        pose.ageScale = state.ageScale;
        pose.isPassenger = state instanceof ResidentVillagerRenderState mounted
                && mounted.villager != null && WorkerPose.mountedKnight(mounted.villager);
        playerModel.setupAnim(pose);
        if (!(state instanceof ResidentVillagerRenderState resident) || resident.villager == null
                || !(resident.building || resident.workArms)) return;
        var right = playerModel.rightArm;
        var left = playerModel.leftArm;
        BuilderArmsLayer.poseArms(resident.villager, right, left, state.walkAnimationPos,
                state.walkAnimationSpeed, state.ageInTicks, resident.building);
        if (resident.mountedRear>0) {
            WorkerPose.ridingLegs(playerModel.rightLeg,playerModel.leftLeg,resident.mountedRear);
            playerModel.rightPants.loadPose(playerModel.rightLeg.storePose());
            playerModel.leftPants.loadPose(playerModel.leftLeg.storePose());
        }
        playerModel.body.xRot += .27F * WorkerPose.action(resident.villager, state.ageInTicks);
        playerModel.jacket.loadPose(playerModel.body.storePose());
        playerModel.rightSleeve.loadPose(right.storePose());
        playerModel.leftSleeve.loadPose(left.storePose());
    }

    public static LayerDefinition createLayer() {
        return LayerDefinition.create(PlayerModel.createMesh(new CubeDeformation(0.0F), false), 64, 64);
    }
}
