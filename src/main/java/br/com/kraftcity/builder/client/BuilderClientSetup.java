package br.com.kraftcity.builder.client;

import net.neoforged.fml.common.EventBusSubscriber;

import br.com.kraftcity.KraftCity;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.minecraft.client.renderer.entity.VillagerRenderer;
import net.minecraft.world.entity.EntityType;

@EventBusSubscriber(modid="residenciasaldeoes",value=Dist.CLIENT)
public final class BuilderClientSetup {
    @SubscribeEvent
    public static void overlay(RegisterGuiLayersEvent event){
        event.registerAbove(VanillaGuiLayers.HOTBAR,
                Identifier.fromNamespaceAndPath(KraftCity.MOD_ID,"builder_hints"), (graphics,delta)->{
                    BuilderClient.overlay(graphics);
                    EngineerPaperClient.overlay(graphics);
                    PaperProjectionClient.overlay(graphics);
                });
    }
    @SubscribeEvent public static void keys(RegisterKeyMappingsEvent event){event.register(BuilderClient.EDIT_PLACEMENT);}
    @SubscribeEvent public static void layers(EntityRenderersEvent.AddLayers e){VillagerRenderer renderer=e.getRenderer(net.minecraft.world.entity.EntityType.VILLAGER);if(renderer!=null)renderer.addLayer(new BuilderArmsLayer(renderer));}
}
