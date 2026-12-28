package br.com.kraftcity.employment.client;

import br.com.kraftcity.employment.WorkerLocator;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

@EventBusSubscriber(modid = "residenciasaldeoes", value = Dist.CLIENT)
public final class WorkerLocatorView {
    private static final long POSITION_BLEND = TimeUnit.MILLISECONDS.toNanos(200);
    private static final Map<UUID,Beam> BEAMS = new HashMap<>();

    private record Beam(Identifier dimension, int entity, Vec3 previous, Vec3 latest, long updated, long expires) {
        Vec3 position(long now) {
            return previous.lerp(latest,Math.clamp((double)(now-updated)/POSITION_BLEND,0,1));
        }
    }

    private WorkerLocatorView() {}

    public static void receive(WorkerLocator.Position packet) {
        long now = System.nanoTime();
        var before = BEAMS.get(packet.worker());
        if (!packet.restart() && (before == null || now >= before.expires)) return;
        long expires = packet.restart() ? now + WorkerLocator.DURATION : before.expires;
        var previous = before != null && before.dimension.equals(packet.dimension())
                ? before.position(now) : packet.feet();
        BEAMS.put(packet.worker(),new Beam(packet.dimension(),packet.entity(),previous,packet.feet(),now,expires));
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        BEAMS.clear();
    }

    public static void extract(Frustum frustum) {
        if (BEAMS.isEmpty()) return;
        var client = Minecraft.getInstance();
        var level = client.level;
        if (level == null) {
            BEAMS.clear();
            return;
        }
        long now = System.nanoTime();
        float partialTick = client.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        for (var iterator = BEAMS.entrySet().iterator(); iterator.hasNext();) {
            var entry = iterator.next();
            var beam = entry.getValue();
            if (now >= beam.expires || !level.dimension().identifier().equals(beam.dimension)) {
                iterator.remove();
                continue;
            }
            var entity = level.getEntity(beam.entity);
            var start = entity instanceof Villager worker && worker.getUUID().equals(entry.getKey())
                    ? worker.getPosition(partialTick).add(0,worker.getBbHeight()+.1,0)
                    : beam.position(now).add(0,2.05,0);
            double top = Math.max(start.y+96,level.getMaxY()+16);
            var halo = shaft(start,top,.25);
            if (!frustum.isVisible(halo)) continue;
            Gizmos.cuboid(halo,GizmoStyle.fill(0x2865FF57)).setAlwaysOnTop();
            Gizmos.cuboid(shaft(start,top,.16),GizmoStyle.fill(0x703BEF39)).setAlwaysOnTop();
            Gizmos.cuboid(shaft(start,top,.065),GizmoStyle.fill(0xC0B8FF74)).setAlwaysOnTop();
        }
    }

    private static AABB shaft(Vec3 start, double top, double half) {
        return new AABB(start.x-half,start.y,start.z-half,start.x+half,top,start.z+half);
    }
}
