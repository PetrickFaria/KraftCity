package br.com.kraftcity.industry.client;

import br.com.kraftcity.industry.IndustryNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.ModList;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.MultiBufferSource;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Matrix4f;
import net.minecraft.world.phys.AABB;
import java.util.List;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.renderer.RenderStateShard;

@Mod.EventBusSubscriber(modid="residenciasaldeoes",value=Dist.CLIENT)
public final class WorkPreview {
    private static final RenderType FILL = RenderType.create("residenciasaldeoes:industry_preview_fill",
            DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 256, false, true,
            PreviewRenderStates.fill());
    private static final class PreviewRenderStates extends RenderStateShard {
        private PreviewRenderStates() { super("industry_preview", () -> {}, () -> {}); }
        private static RenderType.CompositeState fill() {
            return RenderType.CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER)
                    .setTextureState(NO_TEXTURE)
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setCullState(NO_CULL)
                    .setLightmapState(NO_LIGHTMAP)
                    .setOverlayState(NO_OVERLAY)
                    .setWriteMaskState(COLOR_WRITE)
                    .createCompositeState(false);
        }
    }
    private static List<IndustryNetwork.Bound> entries=List.of();
    private WorkPreview(){}
    public static void set(List<IndustryNetwork.Bound> next){entries=List.copyOf(next);}
    static boolean shouldRender(boolean permanentEnabled,boolean playerInside){return permanentEnabled||playerInside;}
    @SubscribeEvent public static void render(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS||entries.isEmpty()||isOculusShadowPass())return;
        Minecraft mc=Minecraft.getInstance();if(mc.level==null||mc.player==null)return;
        // Separate private per-frame sources keep position/color fill vertices isolated
        // from line vertices. A shared BufferSource reuses one BufferBuilder across
        // RenderTypes, invalidating a retained consumer when the type switches.
        // Private buffers also remain isolated from the world renderer and listeners.
        MultiBufferSource.BufferSource fillBuffers=MultiBufferSource.immediate(new BufferBuilder(4096));
        MultiBufferSource.BufferSource lineBuffers=MultiBufferSource.immediate(new BufferBuilder(4096));
        var pose=event.getPoseStack();var cam=event.getCamera().getPosition();
        RenderSystem.depthMask(false);
        VertexConsumer fill=null;
        for(var e:entries){
            if(!mc.level.dimension().identifier().equals(e.dimension()))continue;
            BlockPos pos=e.pos();int r=e.size()/2;
            double renderDistance=mc.options.renderDistance().get()*16.0+16.0;
            if(cam.distanceToSqr(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)>renderDistance*renderDistance)continue;
            pose.pushPose();
            pose.translate(pos.getX()-cam.x,pos.getY()-cam.y,pos.getZ()-cam.z);
            // Local bounds and a private pose scope prevent one residence from
            // inheriting another entry's world/camera transform.
            AABB box=e.aquarist()?br.com.kraftcity.aquarium.AquaristWork.bounds(BlockPos.ZERO):e.miner()?br.com.kraftcity.industry.MinerWork.circulation(BlockPos.ZERO):e.fisherman()?br.com.kraftcity.industry.FishermanWork.bounds(BlockPos.ZERO):e.baker()?br.com.kraftcity.commerce.CommercialWork.area(BlockPos.ZERO,e.grill()):e.collector()?br.com.kraftcity.industry.LumberjackWork.collectorBounds(BlockPos.ZERO,e.size()):e.lumberjack()?br.com.kraftcity.industry.LumberjackWork.bounds(BlockPos.ZERO,e.size()):e.farmer()?new AABB(-r,1,-r,r+1,br.com.kraftcity.industry.FarmerWork.HEIGHT+1,r+1):e.apiary()?br.com.kraftcity.industry.IndustrialRules.apiaryBounds(BlockPos.ZERO,e.size()):e.butcher()?br.com.kraftcity.industry.IndustrialRules.butcherBounds(BlockPos.ZERO,e.size()):new AABB(-r,-2,-r,r+1,3,r+1);
            double playerX=mc.player.getX()-pos.getX(),playerY=mc.player.getY()-pos.getY(),playerZ=mc.player.getZ()-pos.getZ();
            boolean playerInside=playerX>=box.minX&&playerX<box.maxX&&playerY>=box.minY&&playerY<box.maxY&&playerZ>=box.minZ&&playerZ<box.maxZ;
            if(shouldRender(true,playerInside)){
                if(fill==null)fill=fillBuffers.getBuffer(FILL);
                var matrix=pose.last().pose();float alpha=0.035F;
                float red=e.baker()?1F:0.12F, green=e.baker()?.84F:.42F, blue=e.baker()?.18F:1F;
                planeXZ(fill,matrix,box.minY,box.minX,box.maxX,box.minZ,box.maxZ,alpha,red,green,blue);planeXZ(fill,matrix,box.maxY,box.minX,box.maxX,box.minZ,box.maxZ,alpha,red,green,blue);
                planeYZ(fill,matrix,box.minX,box.minY,box.maxY,box.minZ,box.maxZ,alpha,red,green,blue);planeYZ(fill,matrix,box.maxX,box.minY,box.maxY,box.minZ,box.maxZ,alpha,red,green,blue);
                planeXY(fill,matrix,box.minZ,box.minX,box.maxX,box.minY,box.maxY,alpha,red,green,blue);planeXY(fill,matrix,box.maxZ,box.minX,box.maxX,box.minY,box.maxY,alpha,red,green,blue);
                LevelRenderer.renderLineBox(pose,lineBuffers.getBuffer(RenderType.lines()),box,red,green,blue,0.95F);
                if(e.aquarist()) LevelRenderer.renderLineBox(pose,lineBuffers.getBuffer(RenderType.lines()),
                        br.com.kraftcity.aquarium.AquariumAnimals.territory(BlockPos.ZERO),.27F,.79F,.76F,.65F);
            }
            pose.popPose();
        }
        if(fill!=null)fillBuffers.endBatch(FILL);
        RenderSystem.depthMask(false);RenderSystem.lineWidth(3.0F);
        lineBuffers.endBatch(RenderType.lines());
        RenderSystem.depthMask(true);RenderSystem.lineWidth(1.0F);
    }
    public static boolean isOculusShadowPass(){
        if(!ModList.get().isLoaded("oculus"))return false;
        try{
            Class<?> state=Class.forName("net.coderbot.iris.shadows.ShadowRenderingState",false,WorkPreview.class.getClassLoader());
            return (Boolean)state.getMethod("areShadowsCurrentlyBeingRendered").invoke(null);
        }catch(ReflectiveOperationException|LinkageError unavailable){
            // If Oculus is present but its shadow state cannot be queried, fail closed:
            // do not submit preview vertices into an unknown shader vertex format.
            return true;
        }
    }
    private static void planeXZ(com.mojang.blaze3d.vertex.VertexConsumer o,Matrix4f m,double y,double x0,double x1,double z0,double z1,float a,float r,float g,float b){vertex(o,m,x0,y,z0,a,r,g,b);vertex(o,m,x1,y,z0,a,r,g,b);vertex(o,m,x1,y,z1,a,r,g,b);vertex(o,m,x0,y,z1,a,r,g,b);}
    private static void planeYZ(com.mojang.blaze3d.vertex.VertexConsumer o,Matrix4f m,double x,double y0,double y1,double z0,double z1,float a,float r,float g,float b){vertex(o,m,x,y0,z0,a,r,g,b);vertex(o,m,x,y1,z0,a,r,g,b);vertex(o,m,x,y1,z1,a,r,g,b);vertex(o,m,x,y0,z1,a,r,g,b);}
    private static void planeXY(com.mojang.blaze3d.vertex.VertexConsumer o,Matrix4f m,double z,double x0,double x1,double y0,double y1,float a,float r,float g,float b){vertex(o,m,x0,y0,z,a,r,g,b);vertex(o,m,x1,y0,z,a,r,g,b);vertex(o,m,x1,y1,z,a,r,g,b);vertex(o,m,x0,y1,z,a,r,g,b);}
    private static void vertex(com.mojang.blaze3d.vertex.VertexConsumer out,Matrix4f pose,double x,double y,double z,float a,float r,float g,float b){out.vertex(pose,(float)x,(float)y,(float)z).color(r,g,b,a).endVertex();}
}
