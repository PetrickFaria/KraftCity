package br.com.kraftcity.builder.client;

import br.com.kraftcity.employment.client.WorkerPose;
import br.com.kraftcity.employment.client.WorkerTextures;
import br.com.kraftcity.military.client.FreshVillagerParts;
import br.com.residenciasaldeoes.client.VillagerSkinTextures;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import br.com.residenciasaldeoes.client.render.ResidentVillagerRenderState;
import br.com.residenciasaldeoes.mixin.ItemLayerTransformAccessor;
import br.com.residenciasaldeoes.mixin.ItemRenderStateAccessor;
import net.minecraft.client.renderer.entity.state.VillagerRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.npc.VillagerModel;
import net.minecraft.client.model.geom.*;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.VillagerRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Items;

public final class BuilderArmsLayer extends RenderLayer<VillagerRenderState,VillagerModel> {
    private static final ItemDisplayContext HAND=ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
    private final VillagerRenderer renderer;
    private final ModelPart root;
    private static boolean reportedHoe,reportedBack;

    public BuilderArmsLayer(VillagerRenderer renderer){
        super(renderer);
        this.renderer = renderer;
        var mesh=new MeshDefinition();
        var parts=mesh.getRoot();
        parts.addOrReplaceChild("right",CubeListBuilder.create().texOffs(44,22).addBox(-3,-2,-2,4,12,4),PartPose.offset(-5,2,0));
        parts.addOrReplaceChild("left",CubeListBuilder.create().texOffs(44,22).mirror().addBox(-1,-2,-2,4,12,4),PartPose.offset(5,2,0));
        root=LayerDefinition.create(mesh,64,64).bakeRoot();
    }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector collector, int light, VillagerRenderState state,
                       float yaw, float pitch) {
        if (!(state instanceof ResidentVillagerRenderState resident) || state.isInvisible) return;
        var worker = resident.villager;
        var model = getParentModel();
        pose.pushPose();
        if (resident.soldier) {
            // Armor, held items and stowed gear share the animated torso frame.
            FreshVillagerParts.upperBody(model.root(), pose);
            renderBack(pose, collector, light, resident, null, 3.5F);
        } else {
            model.root().translateAndRotate(pose);
            renderBack(pose, collector, light, resident, model.root().getChild("body"), 3.5F);
        }
        if (!resident.building && !resident.workArms) {
            pose.popPose();
            return;
        }
        var right = root.getChild("right");
        var left = root.getChild("left");
        poseArms(worker, right, left, state.walkAnimationPos, state.walkAnimationSpeed, state.ageInTicks, resident.building);
        var texture = resident.skin == null ? renderer.getTextureLocation(state) : resident.skin;
        var villagerType = worker.getVillagerData().type().unwrapKey().orElseThrow().identifier();
        var robe = net.minecraft.resources.Identifier.fromNamespaceAndPath(villagerType.getNamespace(),
                "textures/entity/villager/type/" + villagerType.getPath() + ".png");
        var sleeves = WorkerTextures.arms(texture, robe);
        var pass = RenderTypes.entityTranslucent(sleeves);
        for (var arm : new ModelPart[]{right, left}) {
            var armPose = arm.storePose();
            collector.submitCustomGeometry(pose, pass, (placement, output) -> {
                var previous = arm.storePose();
                arm.loadPose(armPose);
                var poses = new PoseStack();
                poses.last().set(placement);
                arm.render(poses, output, light, OverlayTexture.NO_OVERLAY, resident.tint());
                arm.loadPose(previous);
            });
        }
        if (WorkerPose.active(worker) || WorkerPose.mountedKnight(worker)) {
            renderTool(pose, collector, light, resident, right);
            if (resident.soldier) renderShield(pose, collector, light, resident, left);
        }
        pose.popPose();
    }

    public static void poseArms(Villager worker,ModelPart right,ModelPart left,float stride,float amount,float age,boolean building){
        if(WorkerPose.profession(worker)==br.com.kraftcity.employment.Profession.AQUARIST){
            WorkerPose.aquaristArms(worker,right,left,age);
            return;
        }
        float action=WorkerPose.action(worker,age);
        float cycle=building?Mth.sin(age*.55F)*.8F:WorkerPose.walking(stride,amount)*(1-action);
        right.xRot=building?-.9F+cycle:WorkerPose.rightArmPitch(worker,age,cycle,action);
        left.xRot=building?-.9F-cycle:-cycle;
        right.yRot=left.yRot=0;
        right.zRot=left.zRot=0;
        WorkerPose.produce(worker,right,left,age);
        WorkerPose.militaryArms(worker,right,left,age);
        WorkerPose.aim(worker,right,left);
    }

    public static void renderBack(PoseStack pose, SubmitNodeCollector collector, int light,
                                  ResidentVillagerRenderState state, ModelPart body, float rearPixels) {
        var item = WorkerPose.stowed(state.villager);
        if (item.isEmpty() || state.villager.isSleeping() || state.isInvisible) return;
        var handModel = resolve(item, state, HAND);
        if (handModel.isEmpty()) return;
        var scale = firstLayer(handModel).kraftcity$itemTransform().scale();
        var model = resolve(item, state, ItemDisplayContext.NONE);
        pose.pushPose();
        if (body != null) body.translateAndRotate(pose);
        pose.translate(0, .43, (rearPixels + .25 + .5 * Math.abs(scale.z())) / 16);
        pose.mulPose(Axis.ZP.rotationDegrees(32));
        pose.scale(scale.x(), scale.y(), scale.z());
        if (item.is(Items.TRIDENT)) pose.translate(.5, .5 + 23.0 / 32, .5);
        model.submit(pose, collector, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
        pose.popPose();
        if (Boolean.getBoolean("residencias.visualCheck") && !reportedBack) {
            reportedBack = true;
            System.out.println("WORKER_STOWED_TOOL_RENDERED");
        }
    }

    public static void renderShield(PoseStack pose, SubmitNodeCollector collector, int light,
                                    ResidentVillagerRenderState state, ModelPart arm) {
        var worker = state.villager;
        var stack = worker.getOffhandItem();
        if (stack.isEmpty()) return;
        var weapon = worker.getMainHandItem().getItem();
        if (worker.isUsingItem() && worker.getUsedItemHand() == net.minecraft.world.InteractionHand.MAIN_HAND
                && (weapon instanceof net.minecraft.world.item.BowItem || weapon instanceof net.minecraft.world.item.CrossbowItem)) return;
        pose.pushPose();
        arm.translateAndRotate(pose);
        pose.translate(1.0 / 16, 9.0 / 16, 0);
        pose.mulPose(Axis.XP.rotationDegrees(-90));
        pose.mulPose(Axis.YP.rotationDegrees(180));
        resolve(stack, state, ItemDisplayContext.THIRD_PERSON_LEFT_HAND).submit(
                pose, collector, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
        pose.popPose();
    }

    public static void renderTool(PoseStack pose, SubmitNodeCollector collector, int light,
                                  ResidentVillagerRenderState state, ModelPart arm) {
        var item = state.villager.getMainHandItem();
        if (item.isEmpty()) return;
        var model = resolve(item, state, HAND);
        if (model.isEmpty()) return;
        pose.pushPose();
        arm.translateAndRotate(pose);
        pose.translate(-1.0 / 16, 9.0 / 16, 0);
        if (item.is(net.minecraft.tags.ItemTags.SPEARS) && WorkerPose.mountedKnight(state.villager))
            pose.mulPose(Axis.XP.rotation(WorkerPose.mountedSpearWrist(state.villager,arm.xRot,state.ageInTicks)));
        pose.mulPose(Axis.XP.rotationDegrees(-90));
        pose.mulPose(Axis.YP.rotationDegrees(180));
        if (br.com.kraftcity.industry.IndustrialWork.isFarmerHoeDisplay(item))
            reportHoe();
        if (item.getItem() instanceof net.minecraft.world.item.FishingRodItem)
            br.com.kraftcity.industry.client.FishingLines.recordRodTip(pose, state.villager, firstLayer(model).kraftcity$itemTransform());
        model.submit(pose, collector, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
        pose.popPose();
    }

    public static void reportHoe() {
        if (Boolean.getBoolean("residencias.visualCheck") && !reportedHoe) {
            reportedHoe = true;
            System.out.println("FARMER_HELD_HOE_RENDERED_AT_NORMAL_SCALE");
        }
    }

    private static ItemStackRenderState resolve(ItemStack item, ResidentVillagerRenderState state, ItemDisplayContext display) {
        var model = new ItemStackRenderState();
        Minecraft.getInstance().getItemModelResolver().updateForLiving(model, item, display, state.villager);
        return model;
    }

    private static ItemLayerTransformAccessor firstLayer(ItemStackRenderState state) {
        return (ItemLayerTransformAccessor) (Object) ((ItemRenderStateAccessor) state).kraftcity$firstLayer();
    }
}
