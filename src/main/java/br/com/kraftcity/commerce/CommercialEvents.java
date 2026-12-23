package br.com.kraftcity.commerce;

import br.com.kraftcity.employment.EmploymentData;
import net.neoforged.neoforge.event.CommandEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

public final class CommercialEvents {
    @SubscribeEvent public void tick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post e){
        var server=ServerLifecycleHooks.getCurrentServer();if(server==null)return;
        for (var level : server.getAllLevels()) BakerShift.observe(level);
        for (var station : EmploymentData.get(server.overworld()).stations()) {
            if (!CommercialWork.commercial(station)) continue;
            var level = server.getLevel(station.dimension);
            if (level != null) CommercialWork.tick(level, station);
        }
    }
    @SubscribeEvent public void beforeTimeCommand(CommandEvent event) {
        var command = event.getParseResults().getReader().getString().stripLeading();
        if (!(command.startsWith("time ") || command.startsWith("/time "))) return;
        for (var level : event.getParseResults().getContext().getSource().getServer().getAllLevels()) BakerShift.observe(level);
    }

    @SubscribeEvent public void recipes(net.neoforged.neoforge.event.OnDatapackSyncEvent e){CommercialRecipes.invalidate();}
    @SubscribeEvent public void stop(ServerStoppedEvent e){CommercialWork.clearSamples();CommercialRecipes.invalidate();}
}
