package br.com.kraftcity.client;

import br.com.kraftcity.employment.client.LimitRenderer;
import br.com.kraftcity.employment.client.WorkerLocatorView;
import br.com.kraftcity.industry.client.WorkPreview;
import br.com.kraftcity.military.client.MilitaryPreview;
import br.com.residenciasaldeoes.client.ResidencePreview;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.AABB;

/** Emits the mod's world-space overlays into Minecraft's per-frame gizmo collection. */
@EventBusSubscriber(modid = "residenciasaldeoes", value = Dist.CLIENT)
public final class WorldPreviews {
    private WorldPreviews() {}

    @SubscribeEvent
    public static void registerIrisGizmoPipeline(RegisterRenderPipelinesEvent event) {
        // The filled parts of the vanilla gizmos also need an Iris program when a shader pack is active.
        ShaderPasses.registerPositionColorPipeline(RenderPipelines.DEBUG_FILLED_BOX);
    }

    public static void extract(CameraRenderState camera, net.minecraft.client.renderer.culling.Frustum frustum) {
        if(ShaderPasses.isShadowPass())return;
        LimitRenderer.extract(frustum);
        WorkerLocatorView.extract(frustum);
        WorkPreview.extract(camera.pos);
        MilitaryPreview.extract(camera.pos);
        ResidencePreview.extract(camera.pos);
    }

    public static void box(AABB box,float red,float green,float blue,float alpha,float fillAlpha,float width){
        int stroke=ARGB.colorFromFloat(alpha,red,green,blue);
        int fill=ARGB.colorFromFloat(fillAlpha,red,green,blue);
        Gizmos.cuboid(box,GizmoStyle.strokeAndFill(stroke,width,fill));
    }
}
