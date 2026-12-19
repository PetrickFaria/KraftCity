package br.com.kraftcity.logistics;

import br.com.residenciasaldeoes.network.ModNetwork;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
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
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

@Mod.EventBusSubscriber(modid="residenciasaldeoes")
public final class ChestSelection {
    private record Selection(UUID token, ServerLevel level, BiConsumer<ServerPlayer,BlockPos> bind) {}
    private static final Map<ServerPlayer,Selection> selections = new WeakHashMap<>();

    public static void begin(ServerPlayer player, BiConsumer<ServerPlayer,BlockPos> bind) {
        var selection = new Selection(UUID.randomUUID(), player.getLevel(), bind);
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
        if (pos == null || selection.level() != player.getLevel() || player.getLevel().getBlockEntity(pos) == null) {
            message(player, "Seleção cancelada.");
            return;
        }
        selection.bind().accept(player, pos);
    }

    private static boolean permitted(PlayerInteractEvent.RightClickBlock event) {
        return !event.isCanceled() && event.getUseBlock() != Event.Result.DENY
                && event.getUseItem() != Event.Result.DENY;
    }

    @SubscribeEvent(priority=EventPriority.LOWEST, receiveCanceled=true)
    public static void selectBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND || !(event.getEntity() instanceof ServerPlayer player)) return;
        var selection = take(player, null);
        if (selection == null) return;
        boolean allowed = permitted(event);
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        finish(player, selection, allowed ? event.getPos() : null);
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
        if (target == null || !player.getLevel().hasChunkAt(target.getBlockPos())
                || !player.canInteractWith(target.getBlockPos(), .5)) return null;
        var origin = player.getEyePosition();
        var ray = target.getLocation().subtract(origin);
        double reach = player.getReachDistance() + .5;
        if (!Double.isFinite(ray.lengthSqr()) || ray.lengthSqr() > reach * reach) return null;
        var hit = player.getLevel().clip(new ClipContext(origin, target.getLocation().add(ray.normalize().scale(.01)),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(target.getBlockPos()) ? hit : null;
    }

    private static void sendMode(ServerPlayer player, UUID token) {
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Mode(token));
    }

    public static void register(int modeId, int clickId) {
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
        void handle(Supplier<NetworkEvent.Context> context) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> br.com.kraftcity.employment.client.ChestSelectionInput.setActive(token));
            context.get().setPacketHandled(true);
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
        void handle(Supplier<NetworkEvent.Context> context) {
            var player = context.get().getSender();
            if (player != null) {
                var selection = take(player, token);
                if (selection != null) {
                    var hit = selection.level() == player.getLevel() ? visibleHit(player, target) : null;
                    boolean allowed = hit != null && permitted(ForgeHooks.onRightClickBlock(
                            player, InteractionHand.MAIN_HAND, hit.getBlockPos(), hit));
                    finish(player, selection, allowed ? hit.getBlockPos() : null);
                }
            }
            context.get().setPacketHandled(true);
        }
    }

    public static void message(ServerPlayer player, String text) {
        player.displayClientMessage(Component.literal(text), true);
    }

    private ChestSelection() {}
}
