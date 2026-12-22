package br.com.kraftcity.industry.client;

import br.com.residenciasaldeoes.mixin.ItemLayerTransformAccessor;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

public final class FishingLines {
    private record Line(UUID worker,BlockPos hook,float x,float z,long expires,boolean bite) {}
    private static final Map<Integer,Line> LINES=new HashMap<>();
    private static final Map<Integer,Vec3> ROD_TIPS=new HashMap<>();
    private static ClientLevel dimension;
    private static boolean capturingRods;
    private static final Identifier BOBBER = Identifier.withDefaultNamespace("textures/entity/fishing/fishing_hook.png");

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

    public static void beginWorldFrame() {
        level(Minecraft.getInstance().level);
        ROD_TIPS.clear();
        capturingRods = dimension != null && !LINES.isEmpty() && !WorkPreview.isOculusShadowPass();
    }

    public static void recordRodTip(PoseStack pose, Villager worker, ItemLayerTransformAccessor layer) {
        if (!capturingRods || !casting(worker)) return;
        pose.pushPose();
        layer.kraftcity$applyTransform(pose.last());
        var tip = new Vector3f(14.5F / 16 - .5F, 14.5F / 16 - .5F, 0);
        pose.last().pose().transformPosition(tip);
        pose.popPose();
        ROD_TIPS.put(worker.getId(), new Vec3(tip.x(), tip.y(), tip.z()));
    }

    public static void submit(CameraRenderState camera, SubmitNodeCollector collector) {
        if (!capturingRods) return;
        capturingRods = false;
        var world = dimension;
        var minecraft = Minecraft.getInstance();
        float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        float width = minecraft.gameRenderer.gameRenderState().windowRenderState.appropriateLineWidth;
        LINES.entrySet().removeIf(entry -> world.getGameTime() >= entry.getValue().expires);
        for (var entry : LINES.entrySet()) {
            var line = entry.getValue();
            if (!(world.getEntity(entry.getKey()) instanceof Villager worker) || !worker.getUUID().equals(line.worker)
                    || !(worker.getMainHandItem().getItem() instanceof FishingRodItem)) continue;
            var fluid = world.getFluidState(line.hook);
            if (!fluid.is(FluidTags.WATER)) continue;
            double bob = Math.sin((world.getGameTime() + partialTick) * (line.bite ? 1.4 : .17)) * (line.bite ? .085 : .015);
            double surface = fluid.getHeight(world, line.hook);
            var hook = new Vec3(line.hook.getX() + line.x, line.hook.getY() + surface + .025 + bob, line.hook.getZ() + line.z);
            var rodTip = ROD_TIPS.get(entry.getKey());
            if (rodTip != null) {
                var tip = camera.pos.add(rodTip);
                var vertical = new Vec3(tip.x, hook.y, tip.z);
                if (vertical.distanceToSqr(hook) < .22 * .22
                        && BlockPos.containing(vertical.x, line.hook.getY(), vertical.z).equals(line.hook)
                        && clearPath(world, worker, tip, vertical)) hook = vertical;
                if (clearPath(world, worker, tip, hook)) {
                    var end = hook.subtract(camera.pos);
                    var delta = end.subtract(rodTip).normalize();
                    collector.submitCustomGeometry(new PoseStack(), RenderTypes.lines(), (pose, vertices) -> {
                        vertices.addVertex(pose, (float) rodTip.x, (float) rodTip.y, (float) rodTip.z)
                                .setColor(35, 31, 26, 220).setNormal((float) delta.x, (float) delta.y, (float) delta.z).setLineWidth(width);
                        vertices.addVertex(pose, (float) end.x, (float) end.y, (float) end.z)
                                .setColor(35, 31, 26, 220).setNormal((float) delta.x, (float) delta.y, (float) delta.z).setLineWidth(width);
                    });
                }
            }
            renderBobber(collector, camera, hook.subtract(camera.pos), net.minecraft.util.LightCoordsUtil.getLightCoords(world, line.hook));
        }
    }

    private static boolean clearPath(ClientLevel world, Villager worker, Vec3 tip, Vec3 hook) {
        var hit = world.clip(new net.minecraft.world.level.ClipContext(tip, hook,
                net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, worker));
        return hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS;
    }

    private static void renderBobber(SubmitNodeCollector collector, CameraRenderState camera, Vec3 hook, int light) {
        var pose = new PoseStack();
        pose.translate(hook.x, hook.y, hook.z);
        pose.rotate(camera.orientation);
        pose.scale(.5F, .5F, .5F);
        collector.submitCustomGeometry(pose, RenderTypes.entityCutoutCull(BOBBER), (point, vertices) -> {
            for (int corner = 0; corner < 4; corner++) {
                int x = corner == 1 || corner == 2 ? 1 : 0;
                int y = corner >= 2 ? 1 : 0;
                vertices.addVertex(point, x - .5F, y - .5F, 0).setColor(-1)
                        .setUv(x, 1 - y).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                        .setNormal(point, 0, 1, 0);
            }
        });
    }

    private FishingLines() {}
}
