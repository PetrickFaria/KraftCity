package br.com.residenciasaldeoes.test;

import net.neoforged.fml.common.EventBusSubscriber;

import com.mojang.serialization.MapCodec;
import br.com.residenciasaldeoes.block.EmeraldChestBlockEntity;
import br.com.residenciasaldeoes.data.ResidenceData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.npc.villager.Villager;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = "residenciasaldeoes")
public final class ResidentialTestEnvironment implements TestEnvironmentDefinition {
    private static final MapCodec<ResidentialTestEnvironment> CODEC = MapCodec.unit(ResidentialTestEnvironment::new);

    private ResidentialTestEnvironment() {}

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(Registries.TEST_ENVIRONMENT_DEFINITION_TYPE,
                Identifier.fromNamespaceAndPath("residenciasaldeoes", "clear_residence_fixture"), () -> CODEC);
    }

    @Override
    public void setup(ServerLevel level) {
        clearFixtureWorld(level);
    }

    static void clearFixtureWorld(net.minecraft.server.level.ServerLevel level){
        // Weather is shared by the whole GameTest server world, not by each
        // template. Isolate rain fixtures so later bed tests run under clear skies.
        level.setWeatherParameters(0,0,false,false);
        level.setRainLevel(0.0F);
        // The preceding drop test intentionally spawns a skeleton; it must not
        // follow and attack residents in subsequent navigation fixtures.
        java.util.List<net.minecraft.world.entity.Entity> stale=new java.util.ArrayList<>();
        level.getAllEntities().forEach(stale::add);
        for(var entity:stale)
            if(entity instanceof net.minecraft.world.entity.LivingEntity && !(entity instanceof net.minecraft.world.entity.player.Player))entity.discard();
        var data=ResidenceData.get(level);
        for(var home:new java.util.ArrayList<>(data.homes())){
            if(!home.dimension.equals(level.dimension()))continue;
            for(var id:new java.util.ArrayList<>(home.residents))if(level.getEntity(id) instanceof Villager resident)resident.discard();
            data.unlinkAll(level,home.dimension,home.pos);
        }
        for(BlockPos pos:br.com.residenciasaldeoes.data.EmeraldChestIndex.registeredPositions(level)){
            if(level.hasChunkAt(pos)&&level.getBlockEntity(pos) instanceof EmeraldChestBlockEntity chest){chest.clearContent();level.removeBlock(pos,false);}
            br.com.residenciasaldeoes.data.EmeraldChestIndex.unregister(level,pos);
        }
    }

    @Override
    public void teardown(ServerLevel level) {}

    @Override
    public MapCodec<ResidentialTestEnvironment> codec() {
        return CODEC;
    }
}
