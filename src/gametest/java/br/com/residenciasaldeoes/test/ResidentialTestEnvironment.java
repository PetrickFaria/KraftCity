package br.com.residenciasaldeoes.test;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Unit;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegisterEvent;

@Mod.EventBusSubscriber(modid = "residenciasaldeoes")
public final class ResidentialTestEnvironment implements TestEnvironmentDefinition<Unit> {
    private static final MapCodec<ResidentialTestEnvironment> CODEC = MapCodec.unit(new ResidentialTestEnvironment());

    private ResidentialTestEnvironment() {}

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(Registries.TEST_ENVIRONMENT_DEFINITION_TYPE,
                Identifier.fromNamespaceAndPath("residenciasaldeoes", "clear_residence_fixture"), () -> CODEC);
    }

    @Override
    public Unit setup(ServerLevel level) {
        ResidenceGameTests.clearFixtureWorld(level);
        return Unit.INSTANCE;
    }

    @Override
    public void teardown(ServerLevel level, Unit previous) {}

    @Override
    public MapCodec<ResidentialTestEnvironment> codec() {
        return CODEC;
    }
}
