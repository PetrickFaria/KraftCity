package br.com.residenciasaldeoes.client;

import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.network.ModNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=ResidenciasDosAldeoes.MODID,value=Dist.CLIENT)
public final class ResidentRegistrationInput {
    private static boolean active;

    private ResidentRegistrationInput(){}

    public static void active(boolean enabled){active=enabled;}

    @SubscribeEvent public static boolean use(InputEvent.InteractionKeyMappingTriggered.UseItem event){
        if(!active||event.getHand()!=net.minecraft.world.InteractionHand.MAIN_HAND)return false;
        if(Minecraft.getInstance().hitResult instanceof EntityHitResult hit&&hit.getEntity() instanceof Villager)return false;
        // A use in empty space with an empty hand has no vanilla packet.
        event.setSwingHand(false);
        active=false;
        ModNetwork.CHANNEL.send(new ModNetwork.CancelRegistration(), net.minecraftforge.network.PacketDistributor.SERVER.noArg());
        return true;
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event){active=false;}
}
