package br.com.kraftcity.logistics;

import net.neoforged.neoforge.network.PacketDistributor;

import net.neoforged.neoforge.network.handling.IPayloadContext;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import br.com.kraftcity.builder.BuilderMenu;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.WorkBlockEntity;
import br.com.kraftcity.employment.WorkMenu;
import br.com.kraftcity.industry.IndustryNetwork;
import br.com.kraftcity.military.SoldierMenu;
import br.com.residenciasaldeoes.VillagerResidenceEvents;
import br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity;
import br.com.residenciasaldeoes.data.ResidenceData;
import br.com.residenciasaldeoes.menu.AnchorMenu;
import br.com.residenciasaldeoes.network.ModNetwork;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

public final class LimitViews {
    public enum Mode {
        OFF, AREA, DETECTION;

        public static Mode read(int value) {
            return switch (value) {
                case 1 -> AREA;
                case 2 -> DETECTION;
                default -> OFF;
            };
        }

        public Mode next() {
            return switch (this) {
                case OFF -> AREA;
                case AREA -> DETECTION;
                case DETECTION -> OFF;
            };
        }
    }

    public enum System {
        RESIDENTIAL, INDUSTRIAL, COMMERCIAL, MILITARY, BUILDER
    }

    public record Entry(BlockPos pos, System system, Mode mode) {}
    private static final String WORK_MODE = "limit_view";

    private static System system(EmploymentData.Station station) {
        return switch (station.sector) {
            case COMMERCIAL -> System.COMMERCIAL;
            case MILITARY -> System.MILITARY;
            case BUILDER -> System.BUILDER;
            default -> System.INDUSTRIAL;
        };
    }

    public static Mode mode(EmploymentData.Station station) {
        if (station.industry.contains(WORK_MODE)) return Mode.read(station.industry.getIntOr(WORK_MODE, 0));
        return station.industry.getBooleanOr("preview", true) ? Mode.AREA : Mode.OFF;
    }

    public static void set(EmploymentData.Station station, Mode mode) {
        station.industry.putInt(WORK_MODE, mode.ordinal());
        station.industry.putBoolean("preview", mode == Mode.AREA);
        station.setChanged();
    }

    public static void sync(ServerPlayer player) {
        var level = player.level();
        var entries = new ArrayList<Entry>();
        for (var home : ResidenceData.get(level).homes()) {
            if (!home.dimension.equals(level.dimension()) || !level.hasChunkAt(home.pos)) continue;
            var mode = ModNetwork.previewMode(player, home.dimension.identifier(), home.pos);
            if (mode != Mode.OFF) entries.add(new Entry(home.pos, System.RESIDENTIAL, mode));
        }
        for (var station : EmploymentData.get(level).stations()) {
            if (!station.at(level, station.pos) || !level.hasChunkAt(station.pos)
                    || !(level.getBlockEntity(station.pos) instanceof WorkBlockEntity block)
                    || !station.id.equals(block.identity())) continue;
            var mode = mode(station);
            if (mode != Mode.OFF) entries.add(new Entry(station.pos, system(station), mode));
        }
        PacketDistributor.sendToPlayer(player, new Snapshot(level.dimension().identifier(),
                List.copyOf(entries.subList(0, Math.min(entries.size(), 4096)))));
    }

    public record Cycle(BlockPos pos) implements CustomPacketPayload {
        public static final Type<Cycle> TYPE = new Type<>(Identifier.fromNamespaceAndPath("residenciasaldeoes", "residential/cycle"));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

        public void encode(FriendlyByteBuf buf) { buf.writeBlockPos(pos); }
        public static Cycle decode(FriendlyByteBuf buf) { return new Cycle(buf.readBlockPos()); }
        public void handle(IPayloadContext context) {
            var ctx = context;
            var player = br.com.kraftcity.core.KraftNetworking.sender(ctx);
            if (player != null && player.containerMenu.stillValid(player)) {
                var menu = player.containerMenu;
                var level = player.level();
                if (menu instanceof AnchorMenu anchor && anchor.workResident() == null && pos.equals(anchor.getPos())
                        && level.getBlockEntity(pos) instanceof ResidentialAnchorBlockEntity) {
                    var dimension = level.dimension().identifier();
                    ModNetwork.setPreviewMode(player, dimension, pos, ModNetwork.previewMode(player, dimension, pos).next());
                    VillagerResidenceEvents.syncPreviews(player);

                    return;
                } else if (menu instanceof WorkMenu work && pos.equals(work.pos)
                        || menu instanceof SoldierMenu soldier && pos.equals(soldier.pos)
                        || menu instanceof BuilderMenu builder && pos.equals(builder.pos)) {
                    if (level.getBlockEntity(pos) instanceof WorkBlockEntity block) {
                        var station = EmploymentData.get(level).station(block.identity());
                        if (station != null && station.at(level, pos)) {
                            set(station, mode(station).next());
                            IndustryNetwork.sendBounds(player);
                        }
                    }
                }
                sync(player);
            }

        }
    }

    public record Snapshot(Identifier dimension, List<Entry> entries) implements CustomPacketPayload {
        public static final Type<Snapshot> TYPE = new Type<>(Identifier.fromNamespaceAndPath("residenciasaldeoes", "residential/snapshot"));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

        public void encode(FriendlyByteBuf buf) {
            buf.writeIdentifier(dimension);
            buf.writeVarInt(entries.size());
            for (var entry : entries) {
                buf.writeBlockPos(entry.pos);
                buf.writeEnum(entry.system);
                buf.writeEnum(entry.mode);
            }
        }

        public static Snapshot decode(FriendlyByteBuf buf) {
            var dimension = buf.readIdentifier();
            int count = buf.readVarInt();
            if (count < 0 || count > 4096) throw new IllegalArgumentException("Invalid limit view count");
            var entries = new ArrayList<Entry>(count);
            for (int index = 0; index < count; index++) {
                entries.add(new Entry(buf.readBlockPos(), buf.readEnum(System.class), buf.readEnum(Mode.class)));
            }
            return new Snapshot(dimension, List.copyOf(entries));
        }

        public void handle(IPayloadContext context) {
            br.com.kraftcity.core.ClientCallbacks.run(() ->
                    br.com.kraftcity.employment.client.LimitRenderer.receive(dimension, entries));

        }
    }

    private LimitViews() {}
}
