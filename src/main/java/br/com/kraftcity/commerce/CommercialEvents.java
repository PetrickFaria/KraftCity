package br.com.kraftcity.commerce;

import br.com.kraftcity.employment.EmploymentData;
import net.minecraftforge.event.CommandEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.server.ServerLifecycleHooks;

public final class CommercialEvents {
    @SubscribeEvent public void tick(TickEvent.ServerTickEvent e){
        var server=ServerLifecycleHooks.getCurrentServer();if(server==null||e.phase!=TickEvent.Phase.END)return;
        for (var level : server.getAllLevels()) BakerShift.observe(level);
        for (var station : EmploymentData.get(server.overworld()).stations()) {
            if (!CommercialWork.commercial(station)) continue;
            var level = server.getLevel(station.dimension);
            if (level != null) CommercialWork.tick(level, station);
        }
    }
    @SubscribeEvent public void beforeTimeCommand(CommandEvent event) {
        var command = event.getParseResults().getContext();
        if (command.getNodes().isEmpty() || !command.getNodes().get(0).getNode().getName().equals("time")) return;
        for (var level : command.getSource().getServer().getAllLevels()) BakerShift.observe(level);
    }

    @SubscribeEvent public void recipes(net.minecraftforge.event.OnDatapackSyncEvent e){CommercialRecipes.invalidate();}
    @SubscribeEvent public void stop(ServerStoppedEvent e){CommercialWork.clearSamples();CommercialRecipes.invalidate();}
}
