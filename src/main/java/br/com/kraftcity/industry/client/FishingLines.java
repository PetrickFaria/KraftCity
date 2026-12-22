package br.com.kraftcity.industry.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Vector3f;
import com.mojang.math.Vector4f;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.resources.model.cuboid.ItemTransforms;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="residenciasaldeoes",value=Dist.CLIENT)
public final class FishingLines {
    private record Line(UUID worker,BlockPos hook,float x,float z,long expires,boolean bite) {}
    private static final Map<Integer,Line> LINES=new HashMap<>();
    private static final Map<Integer,Vector4f> ROD_TIPS=new HashMap<>();
    private static ClientLevel dimension;
    private static boolean capturingRods;
    private static final RenderType BOBBER=RenderType.entityCutout(Identifier.parse("textures/entity/fishing_hook.png"));
    private static final MultiBufferSource.BufferSource BUFFER=MultiBufferSource.immediateWithBuffers(
            Map.of(RenderType.lines(),new BufferBuilder(1024),BOBBER,new BufferBuilder(1024)),new BufferBuilder(256));

    private static void level(ClientLevel current) {
        if(current==dimension)return;
        dimension=current;
        LINES.clear();
        ROD_TIPS.clear();
        capturingRods=false;
    }

    public static void receive(int entity,UUID worker,BlockPos hook,float x,float z,boolean bite,int timeout) {
        var world=Minecraft.getInstance().level;
        level(world);
        if(timeout<=0){LINES.remove(entity);return;}
        if(world!=null)LINES.put(entity,new Line(worker,hook,x,z,world.getGameTime()+timeout,bite));
    }

    public static boolean casting(Villager worker) {
        var line=LINES.get(worker.getId());
        return line!=null&&line.worker.equals(worker.getUUID())&&worker.level().getGameTime()<line.expires;
    }

    public static boolean biting(Villager worker) {
        return casting(worker)&&LINES.get(worker.getId()).bite;
    }

    public static void recordRodTip(PoseStack pose,Villager worker,ItemStack item,ItemTransforms.TransformType transform) {
        if(!capturingRods||!(item.getItem() instanceof FishingRodItem)||!casting(worker))return;
        var renderer=Minecraft.getInstance().getItemRenderer();
        var model=renderer.getModel(item,worker.level(),worker,worker.getId()+transform.ordinal());
        pose.pushPose();
        ForgeHooksClient.handleCameraTransforms(pose,model,transform,false);
        pose.translate(-.5,-.5,-.5);
        // The tip occupies the upper-right pixel of the 16×16 rod sprite.
        var tip=new Vector4f(14.5F/16,14.5F/16,.5F,1);
        tip.transform(pose.last().pose());
        pose.popPose();
        ROD_TIPS.put(worker.getId(),tip);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        var stage=event.getStage();
        if(stage!=RenderLevelStageEvent.Stage.AFTER_SKY&&stage!=RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS)return;
        if(WorkPreview.isOculusShadowPass())return;
        var world=Minecraft.getInstance().level;
        level(world);
        if(stage==RenderLevelStageEvent.Stage.AFTER_SKY){
            ROD_TIPS.clear();
            capturingRods=true;
            return;
        }
        capturingRods=false;
        if(world==null||LINES.isEmpty())return;
        var pose=event.getPoseStack();
        var camera=event.getCamera().getPosition();
        var fromRenderSpace=pose.last().pose().copy();
        if(!fromRenderSpace.invert())return;
        pose.pushPose();
        pose.translate(-camera.x,-camera.y,-camera.z);
        var mesh=pose.last();
        var vertices=BUFFER.getBuffer(RenderType.lines());
        LINES.entrySet().removeIf(entry->world.getGameTime()>=entry.getValue().expires);
        for(var entry:LINES.entrySet()){
            var line=entry.getValue();
            if(!(world.getEntity(entry.getKey()) instanceof Villager worker)||!worker.getUUID().equals(line.worker)
                    ||!(worker.getMainHandItem().getItem() instanceof FishingRodItem))continue;
            var fluid=world.getFluidState(line.hook);
            if(!fluid.is(FluidTags.WATER))continue;
            double bob=Math.sin((world.getGameTime()+event.getPartialTick())*(line.bite?1.4:.17))*(line.bite?.085:.015);
            double surface=fluid.getHeight(world,line.hook);
            var hook=new Vec3(line.hook.getX()+line.x,line.hook.getY()+surface+.025+bob,line.hook.getZ()+line.z);
            var rodTip=ROD_TIPS.get(entry.getKey());
            if(rodTip!=null){
                var fromCamera=new Vector4f(rodTip.x(),rodTip.y(),rodTip.z(),rodTip.w());
                fromCamera.transform(fromRenderSpace);
                var tip=camera.add(fromCamera.x(),fromCamera.y(),fromCamera.z());
                double dx=tip.x-hook.x,dz=tip.z-hook.z;
                var vertical=new Vec3(tip.x,hook.y,tip.z);
                if(dx*dx+dz*dz<.22*.22&&new BlockPos(vertical.x,line.hook.getY(),vertical.z).equals(line.hook)
                        &&clearPath(world,worker,tip,vertical))hook=vertical;
                if(clearPath(world,worker,tip,hook)){
                    var delta=hook.subtract(tip).normalize();
                    for(var point:new Vec3[]{tip,hook}){
                        vertices.vertex(mesh.pose(),(float)point.x,(float)point.y,(float)point.z)
                                .color(35,31,26,220).normal(mesh.normal(),(float)delta.x,(float)delta.y,(float)delta.z).endVertex();
                    }
                }
            }
            renderBobber(pose,hook,LevelRenderer.getLightColor(world,line.hook));
        }
        pose.popPose();
        BUFFER.endBatch();
    }

    private static boolean clearPath(ClientLevel world,Villager worker,Vec3 tip,Vec3 hook) {
        var hit=world.clip(new net.minecraft.world.level.ClipContext(tip,hook,
                net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,worker));
        return hit.getType()==net.minecraft.world.phys.HitResult.Type.MISS;
    }

    private static void renderBobber(PoseStack pose,Vec3 hook,int light) {
        // Vanilla FishingHookRenderer uses a half-block billboard with a transparent bobber sprite.
        pose.pushPose();
        pose.translate(hook.x,hook.y,hook.z);
        pose.mulPose(Minecraft.getInstance().getEntityRenderDispatcher().cameraOrientation());
        pose.mulPose(Vector3f.YP.rotationDegrees(180));
        var point=pose.last();
        var vertices=BUFFER.getBuffer(BOBBER);
        for(int corner=0;corner<4;corner++){
            int x=corner==1||corner==2?1:0;
            int y=corner>=2?1:0;
            vertices.vertex(point.pose(),(x-.5F)*.5F,(y-.5F)*.5F,0).color(255,255,255,255)
                    .uv(x,1-y).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                    .normal(point.normal(),0,1,0).endVertex();
        }
        pose.popPose();
    }

    private FishingLines() {}
}
