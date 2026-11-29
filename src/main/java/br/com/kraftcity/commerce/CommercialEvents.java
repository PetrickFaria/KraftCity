package br.com.kraftcity.commerce;

import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import net.minecraftforge.event.CommandEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.server.ServerLifecycleHooks;

public final class CommercialEvents {
    private int cursor;
    @SubscribeEvent public void tick(TickEvent.ServerTickEvent e){
        var server=ServerLifecycleHooks.getCurrentServer();if(server==null||e.phase!=TickEvent.Phase.END)return;
        for (var level : server.getAllLevels()) BakerShift.observe(level);
        var list = new java.util.ArrayList<EmploymentData.Station>();
        for (var station : EmploymentData.get(server.overworld()).stations()) {
            if (!CommercialWork.commercial(station)) continue;
            if (station.profession == Profession.BAKER) {
                var level = server.getLevel(station.dimension);
                if (level != null) CommercialWork.tick(level, station);
            } else list.add(station);
        }
        for(int i=0;i<Math.min(8,list.size());i++){var s=list.get(Math.floorMod(cursor++,list.size()));var l=server.getLevel(s.dimension);if(l!=null)CommercialWork.tick(l,s);}
    }
    @SubscribeEvent public void beforeTimeCommand(CommandEvent event) {
        var command = event.getParseResults().getContext();
        if (command.getNodes().isEmpty() || !command.getNodes().get(0).getNode().getName().equals("time")) return;
        for (var level : command.getSource().getServer().getAllLevels()) BakerShift.observe(level);
    }

    @SubscribeEvent public void recipes(net.minecraftforge.event.OnDatapackSyncEvent e){CommercialRecipes.invalidate();}
    @SubscribeEvent public void stop(ServerStoppedEvent e){cursor=0;CommercialWork.clearSamples();CommercialRecipes.invalidate();}
}
