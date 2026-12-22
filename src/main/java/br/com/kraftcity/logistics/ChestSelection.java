package br.com.kraftcity.logistics;

import br.com.residenciasaldeoes.network.ModNetwork;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.common.util.Result;
import net.minecraftforge.eventbus.api.listener.Priority;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.event.network.CustomPayloadEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;

@Mod.EventBusSubscriber(modid="residenciasaldeoes")
public final class ChestSelection {
    private record Selection(UUID token, ServerLevel level, BiConsumer<ServerPlayer,BlockPos> bind) {}
    private static final Map<ServerPlayer,Selection> selections = new WeakHashMap<>();

    public static void begin(ServerPlayer player, BiConsumer<ServerPlayer,BlockPos> bind) {
        var selection = new Selection(UUID.randomUUID(), player.level(), bind);
        selections.put(player, selection);
        player.closeContainer();
        sendMode(player, selection.token());
        message(player, "Clique em um baú para vincular ou em qualquer outro lugar para cancelar.");
    }

    public static void cancel(ServerPlayer player) {
        if (selections.remove(player) != null) sendMode(player, null);
    }

    private static Selection take(ServerPlayer player, UUID token) {
        var selection = selections.get(player);
        if (selection == null || token != null && !token.equals(selection.token())) return null;
        cancel(player);
        return selection;
    }

    private static void finish(ServerPlayer player, Selection selection, BlockPos pos) {
        if (pos == null || selection.level() != player.level() || player.level().getBlockEntity(pos) == null) {
            message(player, "Seleção cancelada.");
            return;
        }
        selection.bind().accept(player, pos);
    }

    private static boolean permitted(PlayerInteractEvent.RightClickBlock event) {
        return event.getUseBlock() != Result.DENY
                && event.getUseItem() != Result.DENY;
    }

    @SubscribeEvent(priority=Priority.LOWEST)
    public static boolean selectBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND || !(event.getEntity() instanceof ServerPlayer player)) return false;
        var selection = take(player, null);
        if (selection == null) return false;
        boolean allowed = permitted(event);
        event.setCancellationResult(InteractionResult.SUCCESS);
        finish(player, selection, allowed ? event.getPos() : null);
        return true;
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) selections.remove(player);
    }

    @SubscribeEvent public static void changeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) cancel(player);
    }

    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) sendMode(player, null);
    }

    private static BlockHitResult visibleHit(ServerPlayer player, BlockHitResult target) {
        if (target == null || !player.level().hasChunkAt(target.getBlockPos())
                || !player.canInteractWith(target.getBlockPos(), .5)) return null;
        var origin = player.getEyePosition();
        var ray = target.getLocation().subtract(origin);
        double reach = player.blockInteractionRange() + .5;
        if (!Double.isFinite(ray.lengthSqr()) || ray.lengthSqr() > reach * reach) return null;
        var hit = player.level().clip(new ClipContext(origin, target.getLocation().add(ray.normalize().scale(.01)),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(target.getBlockPos()) ? hit : null;
    }

    private static void sendMode(ServerPlayer player, UUID token) {
        ModNetwork.CHANNEL.send(new Mode(token), PacketDistributor.PLAYER.with(player));
    }

    public static void register(int modeId, int clickId) {
        PlayerInteractEvent.RightClickBlock.BUS.addListener((event, cancelled) -> {
            if (cancelled && event.getHand() == InteractionHand.MAIN_HAND
                    && event.getEntity() instanceof ServerPlayer player) {
                var selection = take(player, null);
                if (selection != null) finish(player, selection, null);
            }
        });
        ModNetwork.CHANNEL.messageBuilder(Mode.class, modeId, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Mode::encode).decoder(Mode::decode).consumerMainThread(Mode::handle).add();
        ModNetwork.CHANNEL.messageBuilder(Click.class, clickId, NetworkDirection.PLAY_TO_SERVER)
                .encoder(Click::encode).decoder(Click::decode).consumerMainThread(Click::handle).add();
    }

    private record Mode(UUID token) {
        void encode(FriendlyByteBuf buffer) {
            buffer.writeBoolean(token != null);
            if (token != null) buffer.writeUUID(token);
        }
        static Mode decode(FriendlyByteBuf buffer) {
            return new Mode(buffer.readBoolean() ? buffer.readUUID() : null);
        }
        void handle(CustomPayloadEvent.Context context) {
            br.com.kraftcity.core.ClientCallbacks.run(() -> br.com.kraftcity.employment.client.ChestSelectionInput.setActive(token));
            context.setPacketHandled(true);
        }
    }

    public record Click(UUID token, BlockHitResult target) {
        void encode(FriendlyByteBuf buffer) {
            buffer.writeUUID(token);
            buffer.writeBoolean(target != null);
            if (target != null) buffer.writeBlockHitResult(target);
        }
        static Click decode(FriendlyByteBuf buffer) {
            return new Click(buffer.readUUID(), buffer.readBoolean() ? buffer.readBlockHitResult() : null);
        }
        void handle(CustomPayloadEvent.Context context) {
            var player = context.getSender();
            if (player != null) {
                var selection = take(player, token);
                if (selection != null) {
                    var hit = selection.level() == player.level() ? visibleHit(player, target) : null;
                    boolean allowed = false;
                    if (hit != null) {
                        var event = new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND,
                                hit.getBlockPos(), hit);
                        allowed = !PlayerInteractEvent.RightClickBlock.BUS.post(event) && permitted(event);
                    }
                    finish(player, selection, allowed ? hit.getBlockPos() : null);
                }
            }
            context.setPacketHandled(true);
        }
    }

    public static void message(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal(text), true);
    }

    private ChestSelection() {}
}
