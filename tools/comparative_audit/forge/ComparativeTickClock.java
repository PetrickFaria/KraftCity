package br.com.residenciasaldeoes.mixin;

import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(MinecraftServer.class)
abstract class ComparativeTickClock {
    @ModifyConstant(method="runServer", constant={
        @Constant(longValue=50L, ordinal=2), @Constant(longValue=50L, ordinal=3)})
    private long shortenAuditWait(long original) {
        return Boolean.getBoolean("kraftcity.comparative.sprint") ? 1L : original;
    }
}
