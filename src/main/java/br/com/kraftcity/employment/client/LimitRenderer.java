package br.com.kraftcity.employment.client;

import br.com.kraftcity.logistics.LimitViews.Entry;
import br.com.kraftcity.logistics.LimitViews.Mode;
import br.com.kraftcity.logistics.LimitViews.System;
import br.com.kraftcity.logistics.ProfessionalSupply;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="residenciasaldeoes", value=Dist.CLIENT)
public final class LimitRenderer {
    private static final Map<BlockPos, Entry> ENTRIES = new HashMap<>();
    private static Identifier dimension;

    public static void receive(Identifier world, List<Entry> entries) {
        dimension = world;
        ENTRIES.clear();
        for (var entry : entries) ENTRIES.put(entry.pos(), entry);
    }

    public static Mode mode(BlockPos pos) {
        var level = Minecraft.getInstance().level;
        var entry = ENTRIES.get(pos);
        return entry != null && level != null && level.dimension().identifier().equals(dimension) ? entry.mode() : Mode.OFF;
    }

    public static List<BlockPos> shown(System system) {
        return ENTRIES.values().stream().filter(entry -> entry.system() == system && mode(entry.pos()) == Mode.AREA)
                .map(Entry::pos).toList();
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        ENTRIES.clear();
        dimension = null;
    }

    public static void extract(net.minecraft.client.renderer.culling.Frustum frustum) {
        var level=Minecraft.getInstance().level;
        if(level==null||!level.dimension().identifier().equals(dimension))return;
        for(var entry:ENTRIES.values()){
            if(entry.mode()!=Mode.DETECTION)continue;
            var box=ProfessionalSupply.detectionBounds(entry.pos());
            if(frustum.isVisible(box)){
                br.com.kraftcity.client.WorldPreviews.box(box,.93F,.96F,1F,.95F,0F,1F);
            }
        }
    }

    private LimitRenderer() {}
}
