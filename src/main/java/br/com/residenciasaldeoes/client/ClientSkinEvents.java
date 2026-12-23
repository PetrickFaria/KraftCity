package br.com.residenciasaldeoes.client;

import net.neoforged.fml.common.EventBusSubscriber;

import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.bus.api.SubscribeEvent;

/** Client-only Forge-bus events. Kept separate from mod lifecycle/model registration events. */
@EventBusSubscriber(modid = ResidenciasDosAldeoes.MODID, value = Dist.CLIENT)
public final class ClientSkinEvents {
    private ClientSkinEvents() {}

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        VillagerSkinTextures.clearAll();
        ResidentOpacity.clearAll();
    }
}
