package br.com.kraftcity.builder;

import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

public final class BuilderEvents {
    @SubscribeEvent public void tick(TickEvent.ServerTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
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
}
