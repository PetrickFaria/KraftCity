package br.com.kraftcity.employment.client;

import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import br.com.kraftcity.logistics.ChestSelection;
import br.com.residenciasaldeoes.network.ModNetwork;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.bus.api.EventPriority;

public final class ChestSelectionInput {
    private static UUID active;
    private static int suppressedOffhandTick = -1;

    public static void setActive(UUID token) {
        active = token;
        suppressedOffhandTick = -1;
    }

    public static void registerInput() {
        var eventBus = net.neoforged.neoforge.common.NeoForge.EVENT_BUS;
        eventBus.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> setActive(null));
        eventBus.addListener(EventPriority.HIGHEST, InputEvent.MouseButton.Pre.class, event -> {
            if (mouse(event)) event.setCanceled(true);
        });
        eventBus.addListener(EventPriority.NORMAL, true, InputEvent.MouseButton.Pre.class, event -> {
            if (event.isCanceled() && isSelectionMouse(event)) select(false);
        });
        eventBus.addListener(EventPriority.HIGHEST, InputEvent.InteractionKeyMappingTriggered.class, event -> {
            if (click(event)) event.setCanceled(true);
        });
        eventBus.addListener(EventPriority.NORMAL, true, InputEvent.InteractionKeyMappingTriggered.class,
                event -> cancelSuppressedClick(event, event.isCanceled()));
    }

    private static boolean isSelectionMouse(InputEvent.MouseButton.Pre event) {
        var minecraft = Minecraft.getInstance();
        if(active==null||event.getAction()!=InputConstants.PRESS||minecraft.screen!=null||minecraft.player==null)
            return false;
        var mouse = new MouseButtonEvent(0,0,event.getMouseButtonInfo());
        var options = minecraft.options;
        return options.keyAttack.matchesMouse(mouse)||options.keyUse.matchesMouse(mouse)||options.keyPickItem.matchesMouse(mouse);
    }

    private static boolean mouse(InputEvent.MouseButton.Pre event) {
        if(!isSelectionMouse(event))return false;
        select(true);
        return true;
    }

    private static boolean click(InputEvent.InteractionKeyMappingTriggered event) {
        var player = Minecraft.getInstance().player;
        if(player==null)return false;
        if(event.getHand()==InteractionHand.OFF_HAND&&suppressedOffhandTick==player.tickCount){
            suppressedOffhandTick=-1;
            event.setSwingHand(false);
            return true;
        }
        if(active==null||event.getHand()!=InteractionHand.MAIN_HAND)return false;
        select(true);
        if(event.isUseItem())suppressedOffhandTick=player.tickCount;
        if(!event.isPickBlock())event.setSwingHand(false);
        event.getKeyMapping().setDown(false);
        return true;
    }

    private static void cancelSuppressedClick(InputEvent.InteractionKeyMappingTriggered event,boolean cancelled) {
        if(cancelled&&active!=null&&event.getHand()==InteractionHand.MAIN_HAND)select(false);
    }

    private static void select(boolean allowed) {
        var token = active;
        active = null;
        var target = Minecraft.getInstance().hitResult;
        var hit = allowed&&target instanceof BlockHitResult block&&target.getType()==HitResult.Type.BLOCK ? block : null;
        ClientPacketDistributor.sendToServer(new ChestSelection.Click(token,hit));
    }

    private ChestSelectionInput() {}
}
