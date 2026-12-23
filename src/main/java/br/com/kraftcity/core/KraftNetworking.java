package br.com.kraftcity.core;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public final class KraftNetworking {
    private KraftNetworking() {}

    public static ServerPlayer sender(IPayloadContext context) {
        return context.player() instanceof ServerPlayer player ? player : null;
    }
}
