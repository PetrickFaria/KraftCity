package br.com.kraftcity.employment.client;

import net.neoforged.fml.common.EventBusSubscriber;

import br.com.kraftcity.KraftCity;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.AbstractTexture;
import br.com.kraftcity.client.GeneratedTextures;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.AddClientReloadListenersEvent;
import net.neoforged.bus.api.SubscribeEvent;

@EventBusSubscriber(modid=KraftCity.MOD_ID,value=Dist.CLIENT)
public final class WorkerTextures {
    private static final Identifier XP_BACKGROUND=Identifier.withDefaultNamespace("hud/experience_bar_background");
    private static final Identifier XP_PROGRESS=Identifier.withDefaultNamespace("hud/experience_bar_progress");
    public static final int XP_WIDTH=182, XP_Y=22;
    public static final Identifier DEFAULT_ROBE=Identifier.parse("textures/entity/villager/type/plains.png");
    private static final Map<ArmSource,ArmTexture> ARMS=new LinkedHashMap<>(32,.75F,true);
    private static int serial;

    private record ArmSource(Identifier skin,Identifier robe) {}
    private record ArmTexture(AbstractTexture source,Identifier generated) {}

    @SubscribeEvent
    public static void reload(AddClientReloadListenersEvent event){
        event.addListener(Identifier.fromNamespaceAndPath(KraftCity.MOD_ID, "worker_textures"), (ResourceManagerReloadListener)resources->{
            ARMS.values().forEach(arms->GeneratedTextures.release(arms.generated));
            ARMS.clear();
        });
    }

    public static void drawExperience(GuiGraphics graphics,int x,int y,int progress){
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED,XP_BACKGROUND,x,y,XP_WIDTH,5);
        int visible=Math.min(progress,XP_WIDTH);
        if(visible>0){
            graphics.enableScissor(x,y,x+visible,y+5);
            try{
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED,XP_PROGRESS,x,y,XP_WIDTH,5,br.com.kraftcity.client.gui.KraftGui.ACCENT);
            }finally{
                graphics.disableScissor();
            }
        }
    }

    public static Identifier arms(Identifier skin,Identifier robe){
        var mc=Minecraft.getInstance();
        var textures=mc.getTextureManager();
        var source=textures.getTexture(skin);
        var key=new ArmSource(skin,robe);
        var previous=ARMS.get(key);
        if(previous!=null&&previous.source==source)return previous.generated;
        try{
            NativeImage sleeve;
            var pixels=GeneratedTextures.pixels(skin);
            if(pixels!=null){
                sleeve=customSleeves(pixels);
            }else {
                var garment=mc.getResourceManager().getResource(robe).isPresent()?robe:DEFAULT_ROBE;
                try(var input=mc.getResourceManager().open(skin);var original=NativeImage.read(input);
                    var robeFile=mc.getResourceManager().open(garment);var fabric=NativeImage.read(robeFile)){
                    sleeve=sleeves(original,fabric);
                }
            }
            if(previous!=null)GeneratedTextures.release(previous.generated);
            if(ARMS.size()>=128&&previous==null){
                var iterator=ARMS.values().iterator();
                var oldest=iterator.next();
                iterator.remove();
                GeneratedTextures.release(oldest.generated);
            }
            var resource=Identifier.fromNamespaceAndPath(KraftCity.MOD_ID,"worker_arms/"+serial++);
            try {
                GeneratedTextures.register(resource,sleeve);
            } catch (RuntimeException failure) {
                sleeve.close();
                throw failure;
            }
            ARMS.put(key,new ArmTexture(source,resource));
            return resource;
        }catch(IOException failure){
            return skin;
        }
    }

    private static NativeImage customSleeves(NativeImage source){
        int scale=source.getWidth()/64;
        var result=new NativeImage(source.getWidth(),source.getHeight(),true);
        // Vanilla's crossed-arm sleeves are 4×8×4 cuboids at UV (44,22).
        // Extend the upper sleeve to fit the straight pose; preserve the cap and the
        // lower four rows at their original scale so cuffs and glove trim keep their shape.
        for(int y=22*scale;y<38*scale;y++){
            int sourceY=y;
            if(y>=34*scale)sourceY=y-4*scale;
            else if(y>=26*scale)sourceY=26*scale+(y-26*scale)/2;
            for(int x=44*scale;x<60*scale;x++){
                result.setPixelABGR(x,y,br.com.kraftcity.client.GeneratedTextures.pixelAbgr(source, x,sourceY));
            }
        }
        return result;
    }

    private static NativeImage sleeves(NativeImage source,NativeImage fabric){
        var result=new NativeImage(64,64,true);
        int skin=findOpaque(source,8,8,16,12);
        if(skin==0)skin=findOpaque(source,0,0,32,18);
        if(skin==0)skin=0xFF7A9DB8;
        for(int y=22;y<38;y++)for(int x=44;x<60;x++){
            int row=y<26&&x>=52&&x<56?11:y-26;
            int column=(x-44)%4,yOffset=Math.max(0,row);
            int pixel;
            if(row<7){
                int biome=sample(fabric,24+column,29+yOffset%4,sample(fabric,29,31,0xFF36605E));
                pixel=sample(source,8+column,46+yOffset,biome);
            }else pixel=sample(source,10+column,9+((row-7)%2),skin);
            result.setPixelABGR(x,y,pixel|0xFF000000);
        }
        return result;
    }

    private static int findOpaque(NativeImage source,int x0,int y0,int x1,int y1){
        for(int y=y0;y<y1;y++)for(int x=x0;x<x1;x++){
            int pixel=sample(source,x,y,0);
            if(pixel!=0)return pixel;
        }
        return 0;
    }

    private static int sample(NativeImage source,int x,int y,int fallback){
        int pixel=br.com.kraftcity.client.GeneratedTextures.pixelAbgr(source, x*source.getWidth()/64,y*source.getHeight()/64);
        return (pixel>>>24)==255?pixel:fallback;
    }

    private WorkerTextures(){}
}
