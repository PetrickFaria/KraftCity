package br.com.residenciasaldeoes.client;

import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import net.neoforged.fml.common.EventBusSubscriber;

import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.network.ModNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.bus.api.SubscribeEvent;

@EventBusSubscriber(modid=ResidenciasDosAldeoes.MODID,value=Dist.CLIENT)
public final class ResidentRegistrationInput {
    private static boolean active;

    private ResidentRegistrationInput(){}

    public static void active(boolean enabled){active=enabled;}

    @SubscribeEvent public static void onNeoUse(InputEvent.InteractionKeyMappingTriggered event) {
        if (use(event)) event.setCanceled(true);
    }

    public static boolean use(InputEvent.InteractionKeyMappingTriggered event){
        if (!event.isUseItem()) return false;
        if(!active||event.getHand()!=net.minecraft.world.InteractionHand.MAIN_HAND)return false;
        if(Minecraft.getInstance().hitResult instanceof EntityHitResult hit&&hit.getEntity() instanceof Villager)return false;
        // A use in empty space with an empty hand has no vanilla packet.
        event.setSwingHand(false);
        active=false;
        ClientPacketDistributor.sendToServer(new ModNetwork.CancelRegistration());
        return true;
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event){active=false;}
}
