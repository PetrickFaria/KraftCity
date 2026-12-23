package br.com.residenciasaldeoes.client;

import net.neoforged.fml.common.EventBusSubscriber;

import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.data.SkinDirectory;
import net.minecraft.client.renderer.entity.VillagerRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

@EventBusSubscriber(modid=ResidenciasDosAldeoes.MODID,value=Dist.CLIENT)
public final class ClientSetup {
    private ClientSetup(){}
    @SubscribeEvent public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(SkinDirectory::prepare);
        br.com.kraftcity.employment.client.ChestSelectionInput.registerInput();
    }
    @SubscribeEvent public static void registerModelLayers(EntityRenderersEvent.RegisterLayerDefinitions event){event.registerLayerDefinition(ResidentAppearanceModels.STEVE_LAYER,SteveVillagerModel::createLayer);}
    @SubscribeEvent public static void addVillagerSkinLayer(EntityRenderersEvent.AddLayers event){VillagerRenderer renderer=event.getRenderer(net.minecraft.world.entity.EntityType.VILLAGER);if(renderer!=null){
        VillagerSkinLayer.installBeforeVanillaLayers(renderer);
        renderer.addLayer(new br.com.kraftcity.military.client.SoldierArmorLayer(renderer,event.getContext()));
    }}
}
