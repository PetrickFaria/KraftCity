package br.com.kraftcity.industry.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="residenciasaldeoes",value=Dist.CLIENT)
public final class FishingLines {
    private record Line(UUID worker,BlockPos hook,long expires,boolean bite) {}
    private static final Map<Integer,Line> LINES=new HashMap<>();
    private static ClientLevel dimension;
    private static final MultiBufferSource.BufferSource BUFFER=MultiBufferSource.immediate(new BufferBuilder(1024));

    private static void level(ClientLevel current) {
        if(current==dimension)return;
        dimension=current;
        LINES.clear();
    }

    public static void receive(int entity,UUID worker,BlockPos hook,boolean bite,int timeout) {
        var world=Minecraft.getInstance().level;
        level(world);
        if(timeout<=0){LINES.remove(entity);return;}
        if(world!=null)LINES.put(entity,new Line(worker,hook,world.getGameTime()+timeout,bite));
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS||WorkPreview.isOculusShadowPass())return;
        var world=Minecraft.getInstance().level;
        level(world);
        if(world==null||LINES.isEmpty())return;
        var pose=event.getPoseStack();
        var camera=event.getCamera().getPosition();
        pose.pushPose();
        pose.translate(-camera.x,-camera.y,-camera.z);
        var mesh=pose.last();
        var vertices=BUFFER.getBuffer(RenderType.lines());
        LINES.entrySet().removeIf(entry->world.getGameTime()>=entry.getValue().expires);
        for(var entry:LINES.entrySet()){
            var line=entry.getValue();
            if(!(world.getEntity(entry.getKey()) instanceof Villager worker)||!worker.getUUID().equals(line.worker)
                    ||!(worker.getMainHandItem().getItem() instanceof FishingRodItem))continue;
            var feet=worker.getPosition(event.getPartialTick());
            double yaw=Math.toRadians(Mth.rotLerp(event.getPartialTick(),worker.yBodyRotO,worker.yBodyRot));
            var tip=feet.add(-Math.sin(yaw)*.48-Math.cos(yaw)*.27,worker.getEyeHeight()+.17,
                    Math.cos(yaw)*.48-Math.sin(yaw)*.27);
            double bob=Math.sin((world.getGameTime()+event.getPartialTick())*(line.bite?1.4:.17))*(line.bite?.12:.025);
            double surface=world.getFluidState(line.hook).getHeight(world,line.hook);
            var hook=Vec3.atBottomCenterOf(line.hook).add(0,surface+.02+bob,0);
            var delta=hook.subtract(tip).normalize();
            for(var point:new Vec3[]{tip,hook}){
                vertices.vertex(mesh.pose(),(float)point.x,(float)point.y,(float)point.z)
                        .color(35,31,26,220).normal(mesh.normal(),(float)delta.x,(float)delta.y,(float)delta.z).endVertex();
            }
            var box=new net.minecraft.world.phys.AABB(hook,hook).inflate(.055,.035,.055);
            net.minecraft.client.renderer.LevelRenderer.renderLineBox(pose,vertices,box,.92F,.25F,.19F,1F);
        }
        pose.popPose();
        BUFFER.endBatch(RenderType.lines());
    }

    private FishingLines() {}
}
