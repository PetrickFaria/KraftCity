package br.com.kraftcity.builder;

import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.minecraft.server.level.ServerPlayer;

public final class BuilderEvents {
    @SubscribeEvent public void tick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event){

        var server=event.getServer();
        BuilderWork.tick(server.overworld());
        BlueprintLibrary.tickCaptures(server);
        BuilderDrafts.tick(server);
        if(server.getTickCount()%10==0){
            for(var level:server.getAllLevels())BuilderNetwork.works(level);
        }
    }

    @SubscribeEvent public void stop(ServerStoppedEvent event){
        BuilderWork.stop();
        BuilderNetwork.stop();
        BlueprintLibrary.stop();
    }

    @SubscribeEvent public void changeDimension(PlayerEvent.PlayerChangedDimensionEvent event){
        if(event.getEntity() instanceof ServerPlayer player)EngineerPaper.endSession(player);
    }

    @SubscribeEvent public void logout(PlayerEvent.PlayerLoggedOutEvent event){
        if(event.getEntity() instanceof ServerPlayer player)EngineerPaper.endSession(player);
    }
}
