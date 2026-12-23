package br.com.kraftcity.employment.client;

import net.neoforged.fml.common.EventBusSubscriber;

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
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.bus.api.SubscribeEvent;

@EventBusSubscriber(modid="residenciasaldeoes", value=Dist.CLIENT)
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
            if (entry.mode() == Mode.DETECTION) {
                var box = ProfessionalSupply.detectionBounds(entry.pos());
                if (frustum.isVisible(box)) br.com.kraftcity.client.WorldPreviews.box(box,.93F,.96F,1F,.95F,0F,1F);
            } else if (entry.mode() == Mode.AREA && (entry.system() == System.BUILDER
                    || (entry.system() == System.INDUSTRIAL || entry.system() == System.COMMERCIAL)
                    && level.getBlockState(entry.pos()).getBlock() instanceof br.com.kraftcity.employment.WorkBlock work
                    && work.profession == null)) {
                // Posts without a defined work area can still show their own footprint.
                var box = new net.minecraft.world.phys.AABB(entry.pos()).inflate(.015);
                if (!frustum.isVisible(box)) continue;
                switch (entry.system()) {
                    case BUILDER -> br.com.kraftcity.client.WorldPreviews.box(box,.3F,.65F,1F,.8F,0F,1F);
                    case INDUSTRIAL -> br.com.kraftcity.client.WorldPreviews.box(box,.12F,.42F,1F,.95F,0F,2F);
                    case COMMERCIAL -> br.com.kraftcity.client.WorldPreviews.box(box,1F,.84F,.18F,.95F,0F,2F);
                    default -> { }
                }
            }
        }
    }

    private LimitRenderer() {}
}
