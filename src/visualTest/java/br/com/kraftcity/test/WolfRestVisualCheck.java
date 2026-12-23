package br.com.kraftcity.test;

import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.WorkBlock;
import br.com.kraftcity.employment.WorkBlockEntity;
import br.com.kraftcity.employment.WorkModule;
import br.com.kraftcity.industry.IndustrialRules;
import br.com.kraftcity.industry.WolfSleeping;
import br.com.kraftcity.workforce.WorkforceData;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity;
import br.com.residenciasaldeoes.data.ResidenceData;
import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Vector4f;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.WolfRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

final class WolfRestVisualCheck {
    private static final BlockPos POST=new BlockPos(243,-58,-120);
    private static final Set<BlockPos> REST=Set.of(POST.offset(-2,1,-2),POST.offset(0,1,-2),
        POST.offset(2,1,-2),POST.offset(0,1,2));
    private static int frames;
    private static final String CAPTURE="visual-wolf-rest-four-blue-squares.png";

    private WolfRestVisualCheck() {}

    static boolean tick(Minecraft mc) {
        if(frames++==0){
            UUID player=mc.player.getUUID();
            var server=mc.getSingleplayerServer();
            server.execute(()->setup(server.getPlayerList().getPlayer(player)));
        }
        if(frames>440)throw new IllegalStateException("Managed wolves did not reach the blue squares in the Forge client");
        var area=net.minecraft.world.phys.AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(POST)).inflate(7);
        var wolves=mc.level.getEntitiesOfClass(Wolf.class,area,wolf->
            wolf.isInSittingPose()&&wolf.getPose()==Pose.STANDING&&wolf.isTame()
                &&((WolfSleeping)wolf).kraftcity$isResting()
                &&br.com.kraftcity.test.ForgeFixtures.ownerId(wolf)==null&&REST.contains(wolf.blockPosition())
                &&facesFront(wolf.yBodyRot)&&facesFront(wolf.yBodyRotO));
        if(wolves.stream().map(Wolf::blockPosition).distinct().count()!=4)return false;
        if(!IndustryVisualCheck.captureReady(CAPTURE))return false;
        verifyGroundRotation(mc,wolves.get(0));
        verifySleepingModel(mc,wolves.get(0));
        System.out.println("WOLF_BLUE_SQUARES_AND_REST_POSE_PASSED");
        return true;
    }

    private static boolean facesFront(float yaw){
        return Math.abs(net.minecraft.util.Mth.wrapDegrees(yaw-Direction.NORTH.toYRot()))<1;
    }

    private static void verifyGroundRotation(Minecraft mc,Wolf wolf){
        var poses=new PoseStack();
        var renderer=(WolfRenderer)mc.getEntityRenderDispatcher().getRenderer(wolf);
        var state=wolfState(renderer,wolf);
        try{
            var rotation=LivingEntityRenderer.class.getDeclaredMethod("setupRotations",LivingEntityRenderState.class,
                PoseStack.class,float.class,float.class);
            rotation.setAccessible(true);
            rotation.invoke(renderer,state,poses,state.bodyRot,state.scale);
        }catch(ReflectiveOperationException error){
            throw new IllegalStateException("Could not inspect the rendered wolf pose",error);
        }
        var up=new Vector4f(0,1,0,0);
        poses.last().pose().transform(up);
        if(Math.abs(up.y()-1)>.001)throw new IllegalStateException("A professional wolf was rotated as if it slept in a bed");
        System.out.println("WOLF_GROUND_REST_ROTATION_PASSED");
    }

    private static void verifySleepingModel(Minecraft mc,Wolf wolf){
        var renderer=(WolfRenderer)mc.getEntityRenderDispatcher().getRenderer(wolf);
        var model=renderer.getModel();
        if(!renderer.getTextureLocation(wolfState(renderer, wolf)).getPath().startsWith("sleeping_wolf/"))
            throw new IllegalStateException("Sleeping wolf has no closed-eye texture");
        var regular=net.minecraft.world.entity.EntityType.WOLF.create(mc.level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        regular.setId(-951);
        regular.setTame(true, true);
        regular.setInSittingPose(true);
        var restingState=wolfState(renderer,wolf);
        var sittingState=wolfState(renderer,regular);
        // Compare the sitting posture independently of gaze, wagging and shaking.
        sittingState.xRot=restingState.xRot;
        sittingState.yRot=restingState.yRot;
        sittingState.tailAngle=restingState.tailAngle;
        sittingState.walkAnimationPos=restingState.walkAnimationPos;
        sittingState.walkAnimationSpeed=restingState.walkAnimationSpeed;
        sittingState.shakeAnim=restingState.shakeAnim;
        sittingState.headRollAngle=restingState.headRollAngle;
        var resting=modelPose(model,restingState);
        var sitting=modelPose(model,sittingState);
        if(!java.util.Arrays.equals(resting,sitting))
            throw new IllegalStateException("The resting wolf differs from the vanilla sitting pose at component "
                +java.util.Arrays.mismatch(resting,sitting));
        if(renderer.getTextureLocation(sittingState).getPath().startsWith("sleeping_wolf/"))
            throw new IllegalStateException("The daytime wolf has closed eyes");
        sittingState.isSitting=false;
        if(java.util.Arrays.equals(resting,modelPose(model,sittingState)))
            throw new IllegalStateException("The sitting pose leaked into a standing wolf");
        System.out.println("WOLF_VANILLA_SIT_CLOSED_EYES_AND_VANILLA_RESET_PASSED");
    }

    private static net.minecraft.client.renderer.entity.state.WolfRenderState wolfState(WolfRenderer renderer, Wolf wolf) {
        var state = renderer.createRenderState();
        renderer.extractRenderState(wolf, state, 0);
        return state;
    }

    private static float[] modelPose(net.minecraft.client.model.animal.wolf.WolfModel model,
            net.minecraft.client.renderer.entity.state.WolfRenderState state) {
        model.setupAnim(state);
        var names=java.util.List.of("head","body","upper_body","tail","right_hind_leg","left_hind_leg","right_front_leg","left_front_leg");
        var pose=new float[names.size()*6];
        int index=0;
        for(var name:names){
            var part=model.root().getChild(name);
            pose[index++]=part.x; pose[index++]=part.y; pose[index++]=part.z;
            pose[index++]=part.xRot; pose[index++]=part.yRot; pose[index++]=part.zRot;
        }
        return pose;
    }

    private static void setup(ServerPlayer player) {
        var level=player.level();
        player.teleportTo(level,POST.getX()+.5,POST.getY()+9,POST.getZ()-9.5, java.util.Set.of(),0,32, true);
        for(var cell:BlockPos.betweenClosed(POST.offset(-8,0,-10),POST.offset(15,0,8))){
            level.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
            for(int y=1;y<=3;y++)level.removeBlock(cell.above(y),false);
        }
        for(var spot:REST)level.setBlockAndUpdate(spot.below(),br.com.kraftcity.test.ForgeFixtures.concrete(net.minecraft.world.item.DyeColor.LIGHT_BLUE).defaultBlockState());
        for(var light:BlockPos.betweenClosed(POST.west(7).above(),POST.east(7).above())){
            if(light.getX()%3==0)level.setBlockAndUpdate(light,Blocks.TORCH.defaultBlockState());
        }
        var home=POST.south(5);
        level.setBlockAndUpdate(home,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
        ((ResidentialAnchorBlockEntity)level.getBlockEntity(home)).setDimensions(11, 11);
        level.setBlockAndUpdate(POST,WorkModule.INDUSTRIAL.get().defaultBlockState());
        var station=((WorkBlockEntity)level.getBlockEntity(POST)).station();
        var trainer=net.minecraft.world.entity.EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        trainer.setNoAi(true);
        trainer.setAge(0);
        trainer.setPos(Vec3.atBottomCenterOf(POST.south().above()));
        level.addFreshEntity(trainer);
        if(!ResidenceData.get(level).link(level,home,trainer).equals("ok"))throw new IllegalStateException("Trainer residence");
        station.setItem(31,new ItemStack(Items.EMERALD,30));
        // Temporarily put the player in reach of the post for the real hiring action.
        player.teleportTo(level,POST.getX()+.5,POST.getY()+1,POST.getZ()-1.5, java.util.Set.of(),0,0, true);
        if(!Employment.hire(player,station,trainer.getUUID(),Profession.WOLF_TRAINER).equals("ok"))
            throw new IllegalStateException("Trainer hire");
        level.setBlockAndUpdate(POST,level.getBlockState(POST).setValue(WorkBlock.FACING,Direction.NORTH));
        WorkforceData.get(level).setProgress(trainer.getUUID(),Profession.WOLF_TRAINER.id(),4,75);
        if(!IndustrialRules.selectSize(level,station,7))throw new IllegalStateException("Trainer 7×7 area");
        for(int index=0;index<4;index++){
            var wolf=net.minecraft.world.entity.EntityType.WOLF.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            wolf.setPos(Vec3.atBottomCenterOf(POST.offset(10,1,index-2)));
            wolf.setTame(true, true);
            wolf.setPersistenceRequired();
            wolf.getPersistentData().store("KraftCityCaretaker",net.minecraft.core.UUIDUtil.CODEC, trainer.getUUID());
            level.addFreshEntity(wolf);
        }
        player.teleportTo(level,POST.getX()+.5,POST.getY()+9,POST.getZ()-9.5, java.util.Set.of(),0,32, true);
    }

    static void verifyRestore(ServerLevel level) {
        var post=EmploymentData.get(level).stations().stream()
            .filter(station->station.pos.equals(POST)&&station.profession==Profession.WOLF_TRAINER).findFirst().orElseThrow();
        var herd=post.industry.getListOrEmpty("butcher_herd");
        if(herd.size()!=4||herd.stream().anyMatch(tag->!((net.minecraft.nbt.CompoundTag)tag).getBooleanOr("linked_wolf", false)))
            throw new IllegalStateException("The second JVM lost four linked wolves");
        System.out.println("WOLF_REST_LINKS_WORLD_RESTART_PASSED");
    }
}
