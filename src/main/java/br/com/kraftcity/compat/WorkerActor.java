package br.com.kraftcity.compat;

import com.mojang.authlib.GameProfile;
import io.netty.channel.ChannelFutureListener;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.stats.Stat;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Supplies a worker's identity to the ordinary server-side interaction and protection hooks. */
@Mod.EventBusSubscriber(modid = "residenciasaldeoes")
public final class WorkerActor extends ServerPlayer {
    private static final Map<ServerLevel, Map<GameProfile, WorkerActor>> BY_LEVEL = new HashMap<>();

    private WorkerActor(ServerLevel level, GameProfile profile) {
        super(level.getServer(), level, profile, ClientInformation.createDefault());
        this.connection = new ServerGamePacketListenerImpl(level.getServer(), new net.minecraft.network.Connection(PacketFlow.SERVERBOUND),
                this, CommonListenerCookie.createInitial(profile, false)) {
            @Override public void send(Packet<?> packet) {}
            @Override public void send(Packet<?> packet, ChannelFutureListener listener) {}
        };
        // Vanilla rebinds the UUID's advancement tracker in ServerPlayer's constructor.
        // Placement needs the owner's identity for protection hooks, while rewards
        // such as recipe unlocks must still go to the connected owner.
        var connectedOwner = level.getServer().getPlayerList().getPlayer(profile.id());
        if (connectedOwner != null) connectedOwner.getAdvancements().setPlayer(connectedOwner);
    }

    public static WorkerActor get(ServerLevel level, GameProfile profile) {
        return BY_LEVEL.computeIfAbsent(level, ignored -> new HashMap<>())
                .computeIfAbsent(profile, key -> new WorkerActor(level, key));
    }

    @SubscribeEvent
    public static void releaseActors(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) BY_LEVEL.remove(level);
    }

    @Override public void sendSystemMessage(Component message, boolean actionBar) {}
    @Override public void awardStat(Stat<?> stat, int amount) {}
    @Override public boolean isInvulnerableTo(ServerLevel level, DamageSource source) { return true; }
    @Override public boolean canHarmPlayer(Player player) { return false; }
    @Override public void die(DamageSource source) {}
    @Override public void tick() {}
}
