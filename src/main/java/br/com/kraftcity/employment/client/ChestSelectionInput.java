package br.com.kraftcity.employment.client;

import br.com.kraftcity.logistics.ChestSelection;
import br.com.residenciasaldeoes.network.ModNetwork;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered.Attack;
import net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered.PickBlock;
import net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered.UseItem;
import net.minecraftforge.eventbus.api.listener.Priority;

public final class ChestSelectionInput {
    private static UUID active;
    private static int suppressedOffhandTick = -1;

    public static void setActive(UUID token) {
        active = token;
        suppressedOffhandTick = -1;
    }

    public static void registerInput() {
        ClientPlayerNetworkEvent.LoggingOut.BUS.addListener(event -> setActive(null));
        InputEvent.MouseButton.Pre.BUS.addListener(Priority.HIGHEST, ChestSelectionInput::mouse);
        InputEvent.MouseButton.Pre.BUS.addListener((input,cancelled) -> {
            if(cancelled&&isSelectionMouse(input))select(false);
        });
        Attack.BUS.addListener(Priority.HIGHEST, ChestSelectionInput::click);
        PickBlock.BUS.addListener(Priority.HIGHEST, ChestSelectionInput::click);
        UseItem.BUS.addListener(Priority.HIGHEST, ChestSelectionInput::click);
        Attack.BUS.addListener(ChestSelectionInput::cancelSuppressedClick);
        PickBlock.BUS.addListener(ChestSelectionInput::cancelSuppressedClick);
        UseItem.BUS.addListener(ChestSelectionInput::cancelSuppressedClick);
    }

    private static boolean isSelectionMouse(InputEvent.MouseButton.Pre event) {
        var minecraft = Minecraft.getInstance();
        if(active==null||event.getAction()!=InputConstants.PRESS||minecraft.gui.screen()!=null||minecraft.player==null)
            return false;
        var mouse = new MouseButtonEvent(0,0,event.getInfo());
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
        if(event instanceof UseItem)suppressedOffhandTick=player.tickCount;
        if(!(event instanceof PickBlock))event.setSwingHand(false);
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
        ModNetwork.CHANNEL.send(new ChestSelection.Click(token,hit),net.minecraftforge.network.PacketDistributor.SERVER.noArg());
    }

    private ChestSelectionInput() {}
}
