package br.com.kraftcity.builder.client;

import br.com.kraftcity.KraftCity;
import net.minecraft.resources.Identifier;
import net.minecraftforge.client.event.AddGuiOverlayLayersEvent;
import net.minecraftforge.client.gui.overlay.ForgeLayeredDraw;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraft.client.renderer.entity.VillagerRenderer;
import net.minecraft.world.entity.EntityType;

@Mod.EventBusSubscriber(modid="residenciasaldeoes",value=Dist.CLIENT)
public final class BuilderClientSetup {
    @SubscribeEvent
    public static void overlay(AddGuiOverlayLayersEvent event){
        event.getLayeredDraw().addAbove(ForgeLayeredDraw.HOTBAR_AND_DECOS,
                Identifier.fromNamespaceAndPath(KraftCity.MOD_ID,"builder_hints"),
                ForgeLayeredDraw.ITEM_HOTBAR,(graphics,delta)->{
                    BuilderClient.overlay(graphics);
                    EngineerPaperClient.overlay(graphics);
                    PaperProjectionClient.overlay(graphics);
                });
    }
    @SubscribeEvent public static void keys(RegisterKeyMappingsEvent event){event.register(BuilderClient.EDIT_PLACEMENT);}
    @SubscribeEvent public static void layers(EntityRenderersEvent.AddLayers e){VillagerRenderer renderer=e.getEntityRenderer(net.minecraft.world.entity.EntityTypes.VILLAGER);if(renderer!=null)renderer.addLayer(new BuilderArmsLayer(renderer));}
}
