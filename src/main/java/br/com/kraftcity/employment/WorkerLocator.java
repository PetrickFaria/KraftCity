package br.com.kraftcity.employment;

import br.com.kraftcity.builder.BuilderMenu;
import br.com.kraftcity.core.ClientCallbacks;
import br.com.kraftcity.core.KraftNetworking;
import br.com.kraftcity.employment.client.WorkerLocatorView;
import br.com.kraftcity.military.SoldierMenu;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.TimeUnit;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

@EventBusSubscriber(modid = "residenciasaldeoes")
public final class WorkerLocator {
    public static final long DURATION = TimeUnit.SECONDS.toNanos(15);
    private static final int UPDATE_TICKS = 4;
    private static final Map<ServerPlayer,Map<UUID,Target>> SEARCHES = new WeakHashMap<>();

    private record Target(UUID station, long expires, Position last) {}

    private WorkerLocator() {}

    public record Select(int menu, UUID station, UUID member) implements CustomPacketPayload {
        static final Type<Select> TYPE = new Type<>(Identifier.fromNamespaceAndPath("residenciasaldeoes","employment/locate"));

        @Override public Type<Select> type() { return TYPE; }

        void encode(FriendlyByteBuf buffer) {
            buffer.writeVarInt(menu);
            buffer.writeUUID(station);
            buffer.writeBoolean(member != null);
            if (member != null) buffer.writeUUID(member);
        }

        static Select decode(FriendlyByteBuf buffer) {
            var menu = buffer.readVarInt();
            var station = buffer.readUUID();
            return new Select(menu,station,buffer.readBoolean() ? buffer.readUUID() : null);
        }

        void handle(IPayloadContext context) {
            var player = KraftNetworking.sender(context);
            if (player != null) select(player,this);
        }
    }

    public record Position(UUID worker, Identifier dimension, int entity, Vec3 feet, boolean restart)
            implements CustomPacketPayload {
        static final Type<Position> TYPE = new Type<>(Identifier.fromNamespaceAndPath("residenciasaldeoes","employment/located"));

        @Override public Type<Position> type() { return TYPE; }

        void encode(FriendlyByteBuf buffer) {
            buffer.writeUUID(worker);
            buffer.writeIdentifier(dimension);
            buffer.writeVarInt(entity);
            buffer.writeVec3(feet);
            buffer.writeBoolean(restart);
        }

        static Position decode(FriendlyByteBuf buffer) {
            return new Position(buffer.readUUID(),buffer.readIdentifier(),buffer.readVarInt(),
                    buffer.readVec3(),buffer.readBoolean());
        }

        void handle(IPayloadContext context) {
            ClientCallbacks.run(() -> WorkerLocatorView.receive(this));
        }
    }

    static void register(PayloadRegistrar registrar) {
        registrar.playToServer(Select.TYPE,StreamCodec.ofMember(Select::encode,Select::decode),Select::handle);
        registrar.playToClient(Position.TYPE,StreamCodec.ofMember(Position::encode,Position::decode),Position::handle);
    }

    private static EmploymentData.Station station(AbstractContainerMenu current, UUID id) {
        if (current instanceof WorkMenu work && !work.hiring && work.stationId.equals(id)) return work.station();
        if (current instanceof SoldierMenu soldier && soldier.stationId.equals(id)) return soldier.station();
        if (current instanceof BuilderMenu builder && builder.stationId.equals(id)) return builder.station();
        return null;
    }

    private static void select(ServerPlayer player, Select request) {
        var current = player.containerMenu;
        if (current.containerId != request.menu || !current.stillValid(player)) return;
        var post = station(current,request.station);
        if (post == null || !post.active) return;
        UUID worker = current instanceof BuilderMenu ? request.member : post.worker;
        if (!post.hasWorker(worker)) return;
        player.closeContainer();
        var position = position(player,post,worker);
        if (position == null) {
            player.displayClientMessage(Component.translatable("message.kraftcity.worker_location_unavailable"),true);
            return;
        }
        var targets = SEARCHES.computeIfAbsent(player,ignored -> new HashMap<>());
        targets.put(worker,new Target(post.id,System.nanoTime()+DURATION,position));
        PacketDistributor.sendToPlayer(player,new Position(worker,position.dimension,position.entity,position.feet,true));
    }

    private static Position position(ServerPlayer player, EmploymentData.Station post, UUID worker) {
        if (!player.level().dimension().equals(post.dimension)) return null;
        if (!(player.level().getEntity(worker) instanceof Villager resident) || !resident.isAlive()) return null;
        return new Position(worker,post.dimension.identifier(),resident.getId(),resident.position(),false);
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        if (SEARCHES.isEmpty() || event.getServer().getTickCount() % UPDATE_TICKS != 0) return;
        long now = System.nanoTime();
        for (var players = SEARCHES.entrySet().iterator(); players.hasNext();) {
            var entry = players.next();
            var player = entry.getKey();
            if (player.level().getServer() != event.getServer()) continue;
            var data = EmploymentData.get(player.level());
            var targets = entry.getValue();
            for (var tracking = targets.entrySet().iterator(); tracking.hasNext();) {
                var item = tracking.next();
                var target = item.getValue();
                if (now >= target.expires) {
                    tracking.remove();
                    continue;
                }
                var post = data.station(target.station);
                if (post == null || !post.active || !post.hasWorker(item.getKey())) {
                    tracking.remove();
                    continue;
                }
                var position = position(player,post,item.getKey());
                if (position != null && !position.equals(target.last)) {
                    PacketDistributor.sendToPlayer(player,position);
                    item.setValue(new Target(target.station,target.expires,position));
                }
            }
            if (targets.isEmpty()) players.remove();
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) SEARCHES.remove(player);
    }
}
