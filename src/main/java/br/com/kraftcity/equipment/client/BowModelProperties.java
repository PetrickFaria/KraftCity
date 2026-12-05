package br.com.kraftcity.equipment.client;

import br.com.kraftcity.KraftCity;
import br.com.kraftcity.equipment.MaterialEquipment;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = KraftCity.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class BowModelProperties {
    @SubscribeEvent
    public static void register(FMLClientSetupEvent event) {
        event.enqueueWork(() -> MaterialEquipment.BOWS.forEach(entry -> {
            var bow = entry.get();
            ItemProperties.register(bow, new ResourceLocation("pull"),
                (stack, level, entity, seed) -> entity != null && entity.getUseItem() == stack
                    ? (stack.getUseDuration() - entity.getUseItemRemainingTicks()) / 20.0F : 0);
            ItemProperties.register(bow, new ResourceLocation("pulling"),
                (stack, level, entity, seed) -> entity != null && entity.isUsingItem() && entity.getUseItem() == stack
                    ? 1 : 0);
        }));
    }

    private BowModelProperties() {}
}
