package br.com.residenciasaldeoes.client;

import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.data.SkinDirectory;
import net.minecraft.client.renderer.entity.VillagerRenderer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid=ResidenciasDosAldeoes.MODID,value=Dist.CLIENT)
public final class ClientSetup {
    private ClientSetup(){}
    @SubscribeEvent public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(SkinDirectory::prepare);
        br.com.kraftcity.employment.client.ChestSelectionInput.registerInput();
    }
    @SubscribeEvent public static void registerModelLayers(EntityRenderersEvent.RegisterLayerDefinitions event){event.registerLayerDefinition(ResidentAppearanceModels.STEVE_LAYER,SteveVillagerModel::createLayer);}
    @SubscribeEvent public static void addVillagerSkinLayer(EntityRenderersEvent.AddLayers event){VillagerRenderer renderer=event.getEntityRenderer(net.minecraft.world.entity.EntityTypes.VILLAGER);if(renderer!=null){
        VillagerSkinLayer.installBeforeVanillaLayers(renderer);
        renderer.addLayer(new br.com.kraftcity.military.client.SoldierArmorLayer(renderer,event.getContext()));
    }}
}
