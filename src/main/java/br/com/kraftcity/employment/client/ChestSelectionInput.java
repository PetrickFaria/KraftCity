package br.com.kraftcity.employment.client;

import br.com.kraftcity.logistics.ChestSelection;
import br.com.residenciasaldeoes.network.ModNetwork;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.eventbus.api.listener.Priority;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid="residenciasaldeoes",value=Dist.CLIENT)
public final class ChestSelectionInput {
    private static UUID active;

    public static void setActive(UUID token) {
        active = token;
    }

    @SubscribeEvent(priority=Priority.HIGHEST, receiveCanceled=true)
    public static void mouse(InputEvent.MouseButton.Pre event) {
        if (active == null || event.getAction() != GLFW.GLFW_PRESS) return;
        var minecraft = Minecraft.getInstance();
        if (minecraft.screen != null || minecraft.player == null) return;
        int button = event.getButton();
        var options = minecraft.options;
        if (!options.keyAttack.matchesMouse(button) && !options.keyUse.matchesMouse(button)
                && !options.keyPickItem.matchesMouse(button)) return;
        select(!event.isCanceled());
        event.setCanceled(true);
    }

    @SubscribeEvent(priority=Priority.HIGHEST, receiveCanceled=true)
    public static void click(InputEvent.InteractionKeyMappingTriggered event) {
        if (active == null || event.getHand() != InteractionHand.MAIN_HAND) return;
        select(!event.isCanceled());
        event.setSwingHand(false);
        event.setCanceled(true);
        // A selection key can also be mapped to the keyboard.
        event.getKeyMapping().setDown(false);
    }

    private static void select(boolean allowed) {
        var token = active;
        active = null;
        var target = Minecraft.getInstance().hitResult;
        var hit = allowed && target instanceof BlockHitResult block && target.getType() == HitResult.Type.BLOCK
                ? block : null;
        ModNetwork.CHANNEL.send(new ChestSelection.Click(token, hit), net.minecraftforge.network.PacketDistributor.SERVER.noArg());
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        active = null;
    }

    private ChestSelectionInput() {}
}
