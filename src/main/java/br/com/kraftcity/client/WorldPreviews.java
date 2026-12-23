package br.com.kraftcity.client;

import br.com.kraftcity.employment.client.LimitRenderer;
import br.com.kraftcity.industry.client.WorkPreview;
import br.com.kraftcity.military.client.MilitaryPreview;
import br.com.residenciasaldeoes.client.ResidencePreview;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.AABB;

/** Emits the mod's world-space overlays into Minecraft's per-frame gizmo collection. */
public final class WorldPreviews {
    private WorldPreviews() {}

    public static void extract(CameraRenderState camera, net.minecraft.client.renderer.culling.Frustum frustum) {
        if(WorkPreview.isOculusShadowPass())return;
        LimitRenderer.extract(frustum);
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
