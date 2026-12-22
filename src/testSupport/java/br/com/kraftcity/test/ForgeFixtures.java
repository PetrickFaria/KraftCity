package br.com.kraftcity.test;

import br.com.kraftcity.compat.WorkerActor;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.clock.WorldClocks;

/** Common server fixtures used by the world and client regression suites. */
public final class ForgeFixtures {
    private static final GameProfile WORKER = new GameProfile(
            UUID.fromString("6b180d93-cf1e-4a57-91b9-050fd991890e"), "[KraftCity]");

    private ForgeFixtures() {}

    public static void setDayTime(ServerLevel level, long ticks) {
        var clock = level.registryAccess().lookupOrThrow(Registries.WORLD_CLOCK).getOrThrow(WorldClocks.OVERWORLD);
        level.clockManager().setTotalTicks(clock, ticks);
    }

    public static WorkerActor actor(ServerLevel level) {
        return WorkerActor.get(level, WORKER);
    }
}
