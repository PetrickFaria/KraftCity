package br.com.kraftcity.industry.client;

import net.neoforged.fml.common.EventBusSubscriber;

import br.com.kraftcity.KraftCity;
import br.com.kraftcity.industry.IndustrialTools;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.util.List;
import net.minecraft.resources.Identifier;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import com.mojang.serialization.MapCodec;
import net.minecraft.server.packs.resources.ResourceManager;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.RegisterSpriteSourcesEvent;
import net.neoforged.bus.api.SubscribeEvent;

@EventBusSubscriber(modid=KraftCity.MOD_ID,value=Dist.CLIENT)
public final class ToolColors {
    private static final int[] COLORS={0xAC7948,0xDFDFDF,0xFFD850,0x48E88C,0x65DAF5,0x545361,0x949494};
    @SubscribeEvent
    public static void register(RegisterSpriteSourcesEvent event) {
        event.register(Identifier.fromNamespaceAndPath(KraftCity.MOD_ID, "material_tool"), MaterialSprite.CODEC);
    }

    private record MaterialSprite(Identifier resource) implements SpriteSource {
        private static final MapCodec<MaterialSprite> CODEC =
                Identifier.CODEC.fieldOf("resource").xmap(MaterialSprite::new, MaterialSprite::resource);

        @Override public MapCodec<MaterialSprite> codec() { return CODEC; }

        @Override
        public void run(ResourceManager resources, Output output) {
            resources.getResource(TEXTURE_ID_CONVERTER.idToFile(resource)).ifPresent(texture ->
                    output.add(resource, loader -> {
                        var contents = loader.loadSprite(resource, texture);
                        if (contents == null) return null;
                        try {
                            recolor(resources, resource, contents.getOriginalImage());
                            return contents;
                        } catch (RuntimeException problem) {
                            contents.close();
                            throw problem;
                        }
                    }));
        }
    }

    private static void recolor(ResourceManager resources,Identifier sprite,NativeImage output){
        String name=sprite.getPath().substring("item/".length());
        int separator=name.indexOf('_');
        String material=name.substring(0,separator);
        String tool=name.substring(separator+1);
        int tier=java.util.Arrays.asList(IndustrialTools.NAMES).indexOf(material);
        boolean rod=tool.startsWith("fishing_rod");
        boolean shears=tool.equals("shears");
        String source=rod||shears?tool:"diamond_"+tool;
        // Use the installed texture's original alpha and geometry, and keep the iron handle pixels verbatim.
        try(var original=readVanilla(resources,source);
            var iron=rod||shears?null:readVanilla(resources,"iron_"+tool)){
            for(int y=0;y<output.getHeight();y++){
                for(int x=0;x<output.getWidth();x++){
                    int pixel=sample(original,output,x,y);
                    int red=pixel&255,green=(pixel>>>8)&255,blue=(pixel>>>16)&255;
                    boolean brown=red>green&&green>blue;
                    if(rod&&brown)pixel=shade(pixel,COLORS[tier],red,137);
                    if(shears&&red==green&&green==blue&&red>66)pixel=shade(pixel,COLORS[tier],red,213);
                    if(iron!=null)pixel=brown?(pixel&0xFF000000)|(sample(iron,output,x,y)&0xFFFFFF)
                        :multiply(pixel,COLORS[tier]);
                    output.setPixelABGR(x,y,pixel);
                }
            }
        }catch(IOException error){
            throw new IllegalStateException("Unable to load vanilla texture for "+sprite,error);
        }
    }

    private static NativeImage readVanilla(ResourceManager resources,String name)throws IOException{
        try(var in=resources.open(Identifier.fromNamespaceAndPath("minecraft","textures/item/"+name+".png"))){
            return NativeImage.read(in);
        }
    }

    private static int sample(NativeImage image,NativeImage target,int x,int y){
        return br.com.kraftcity.client.GeneratedTextures.pixelAbgr(image, x*image.getWidth()/target.getWidth(),y*image.getHeight()/target.getHeight());
    }

    private static int multiply(int pixel,int rgb){
        int red=(pixel&255)*((rgb>>>16)&255)/255;
        int green=((pixel>>>8)&255)*((rgb>>>8)&255)/255;
        int blue=((pixel>>>16)&255)*(rgb&255)/255;
        return (pixel&0xFF000000)|(blue<<16)|(green<<8)|red;
    }

    private static int shade(int pixel,int rgb,int tone,int maximum){
        int r=Math.min(255,((rgb>>>16)&255)*tone/maximum);
        int g=Math.min(255,((rgb>>>8)&255)*tone/maximum);
        int b=Math.min(255,(rgb&255)*tone/maximum);
        return (pixel&0xFF000000)|(b<<16)|(g<<8)|r;
    }

}
