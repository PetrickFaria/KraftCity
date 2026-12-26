package br.com.kraftcity.employment;

import br.com.kraftcity.industry.IndustrialWork;
import br.com.kraftcity.military.Military;
import br.com.residenciasaldeoes.data.ResidenceData;
import com.mojang.logging.LogUtils;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Replays a player's return to unloaded districts in disposable copies of the audit saves. */
@EventBusSubscriber(modid = "residenciasaldeoes")
public final class BoundaryRecoveryProbe {
    private static final int TICKS = 24_000;
    private static final List<Resident> RESIDENTS = new ArrayList<>();
    private static final Set<UUID> MOVED = new HashSet<>();
    private static final Set<UUID> RETURNED = new HashSet<>();
    private static final Set<UUID> SLEPT_AT_HOME = new HashSet<>();
    private static long begin;

    private record Resident(String role, UUID id, BlockPos lastPosition) {}

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) throws Exception {
        if (!Boolean.getBoolean("kraftcity.audit.boundaryProbe")) return;
        var server = event.getServer();
        var level = server.overworld();
        if (begin == 0) {
            if (server.getTickCount() < 140) return;
            begin = level.getGameTime();
            for (var line : Files.readAllLines(Path.of("probe-residents.tsv"))) {
                var fields = line.split("\t");
                var saved = new BlockPos(Integer.parseInt(fields[2]), Integer.parseInt(fields[3]), Integer.parseInt(fields[4]));
                var id = UUID.fromString(fields[1]);
                var worker = level.getEntity(id);
                var lastPosition = worker == null ? saved : worker.blockPosition();
                var resident = new Resident(fields[0], id, lastPosition);
                RESIDENTS.add(resident);
                LogUtils.getLogger().info("BOUNDARY_PROBE_START role={} id={} pos={} loaded={} ticking={}",
                        resident.role, id, lastPosition, worker != null, level.isPositionEntityTicking(lastPosition));
            }
            for (var resident : RESIDENTS) {
                int chunkX = resident.lastPosition.getX() >> 4, chunkZ = resident.lastPosition.getZ() >> 4;
                for (int x = chunkX - 2; x <= chunkX + 2; x++) {
                    for (int z = chunkZ - 2; z <= chunkZ + 2; z++) level.setChunkForced(x, z, true);
                }
            }
            server.tickRateManager().requestGameToSprint(TICKS);
            return;
        }
        long elapsed = level.getGameTime() - begin;
        if (elapsed == 1 || elapsed == 20 || elapsed == 40 || elapsed == 60) {
            clearInitialThreats(level, elapsed);
        }
        if (elapsed % 20 == 0) {
            for (var resident : RESIDENTS) observe(level, resident, elapsed);
        }
        if (elapsed == TICKS) {
            for (var resident : RESIDENTS) {
                LogUtils.getLogger().info("BOUNDARY_PROBE_END role={} id={} moved={} returned={} sleptAtHome={}",
                        resident.role, resident.id, MOVED.contains(resident.id), RETURNED.contains(resident.id),
                        SLEPT_AT_HOME.contains(resident.id));
            }
            server.halt(false);
        }
    }

    private static void clearInitialThreats(ServerLevel level, long elapsed) {
        int removed = 0;
        for (var resident : RESIDENTS) {
            var area = AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(resident.lastPosition)).inflate(24);
            for (var hostile : level.getEntitiesOfClass(Mob.class, area, mob -> mob instanceof Enemy)) {
                hostile.discard();
                removed++;
            }
        }
        LogUtils.getLogger().info("BOUNDARY_PROBE_THREATS elapsed={} removed={}", elapsed, removed);
    }

    private static void observe(ServerLevel level, Resident resident, long elapsed) {
        if (elapsed == 20 || elapsed % 1200 == 0) {
            if (level.getEntity(resident.id) instanceof Villager worker) {
                var station = EmploymentData.get(level).assigned(resident.id);
                var mode = Military.military(station)
                        ? Military.mode(station) : null;
                LogUtils.getLogger().info("BOUNDARY_PROBE_STATE role={} elapsed={} pos={} ticking={} entityTick={} "
                        + "mode={} shift={} awake={} noAi={} target={} health={}", resident.role, elapsed,
                        worker.blockPosition(), level.isPositionEntityTicking(worker.blockPosition()), worker.tickCount,
                        mode, mode == null ? null : Military.shift(station), !worker.isSleeping(),
                        worker.isNoAi(), worker.getNavigation().getTargetPos(), worker.getHealth());
            } else {
                LogUtils.getLogger().info("BOUNDARY_PROBE_STATE role={} elapsed={} unloaded=true", resident.role, elapsed);
            }
        }
        if (!(level.getEntity(resident.id) instanceof Villager worker) || !worker.isAlive()
                || !level.isPositionEntityTicking(worker.blockPosition())) return;
        if (!resident.lastPosition.equals(worker.blockPosition()) && MOVED.add(resident.id)) {
            LogUtils.getLogger().info("BOUNDARY_PROBE_MOVEMENT role={} id={} elapsed={} pos={}",
                    resident.role, resident.id, elapsed, worker.blockPosition());
        }
        if (!MOVED.contains(resident.id)) return;
        var home = ResidenceData.get(level).owner(resident.id);
        boolean inHome = home != null && home.contains(worker.blockPosition());
        if (inHome && worker.getSleepingPos().filter(home::contains).isPresent()
                && SLEPT_AT_HOME.add(resident.id)) {
            LogUtils.getLogger().info("BOUNDARY_PROBE_SLEEP role={} id={} elapsed={} bed={}",
                    resident.role, resident.id, elapsed, worker.getSleepingPos().orElseThrow());
        }
        if (RETURNED.contains(resident.id)) return;
        var station = EmploymentData.get(level).assigned(resident.id);
        boolean inWork = station != null && IndustrialWork.area(level, station).contains(worker.position());
        if ((inHome || inWork) && RETURNED.add(resident.id)) {
            LogUtils.getLogger().info("BOUNDARY_PROBE_RETURN role={} id={} elapsed={} pos={} home={} work={}",
                    resident.role, resident.id, elapsed, worker.blockPosition(), inHome, inWork);
        }
    }

    private BoundaryRecoveryProbe() {}
}
