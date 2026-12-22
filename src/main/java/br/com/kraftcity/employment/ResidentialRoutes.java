package br.com.kraftcity.employment;

import br.com.kraftcity.industry.IndustrialWork;
import br.com.kraftcity.military.Military;
import br.com.residenciasaldeoes.VillagerResidenceEvents;
import br.com.residenciasaldeoes.data.ResidenceData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class ResidentialRoutes {
    private ResidentialRoutes() {}

    public static boolean prefersExterior(ServerLevel level, Villager worker) {
        if(br.com.residenciasaldeoes.ResidentialMeals.ownsNavigation(worker))return false;
        if (worker.isSleeping() || worker.isInWater() || worker.getTarget() != null || Employment.fleeing(worker)) return false;
        var station = EmploymentData.get(level).assigned(worker.getUUID());
        if (station == null) return false;
        if (Military.military(station)) return Military.onDuty(level, station) && !station.military.read("target", net.minecraft.core.UUIDUtil.CODEC).isPresent();
        var state = worker.getPersistentData();
        return IndustrialWork.day(level) && !VillagerResidenceEvents.ownsWorkerRest(worker)
            && !state.getBooleanOr("residenciasaldeoes_home_return_active", false)
            && !state.getBooleanOr("residenciasaldeoes_home_return_forced", false)
            && !state.contains("residenciasaldeoes_night_door_task")
            && !state.contains("residenciasaldeoes_emerald_transfer");
    }

    public static boolean inside(ServerLevel level, BlockPos feet) {
        return ResidenceData.get(level).residentialAt(level.dimension(), feet);
    }

    public static int exposure(ServerLevel level, Path path) {
        int count = 0;
        for (int i = 1; i < path.getNodeCount(); i++) {
            if (inside(level, path.getNode(i).asBlockPos())) count++;
        }
        return count;
    }

    public static boolean entersResidence(ServerLevel level, BlockPos start, Path path) {
        boolean inside = inside(level, start);
        for (int i = path.getNextNodeIndex(); i < path.getNodeCount(); i++) {
            boolean next = inside(level, path.getNode(i).asBlockPos());
            if (next && !inside) return true;
            inside = next;
        }
        return false;
    }

    private static float length(Path path) {
        float length = 0;
        for (int i = 1; i < path.getNodeCount(); i++) {
            length += path.getNode(i - 1).distanceTo(path.getNode(i));
        }
        return length;
    }

    private static boolean within(Path path, AABB bounds) {
        for (int i = 0; i < path.getNodeCount(); i++) {
            if (!bounds.contains(Vec3.atBottomCenterOf(path.getNode(i).asBlockPos()))) return false;
        }
        return true;
    }

    private static float terrainCost(Path path) {
        float cost = 0;
        for (int i = 1; i < path.getNodeCount(); i++) cost += Math.max(0, path.getNode(i).costMalus);
        return cost;
    }

    public static boolean reasonableDetour(ServerLevel level, Villager worker, Path direct, Path alternative) {
        float distance = length(direct);
        if (length(alternative) > distance + Math.min(8, distance * .4F)
                || terrainCost(alternative) > terrainCost(direct)) return false;
        var station = EmploymentData.get(level).assigned(worker.getUUID());
        if (station == null) return false;
        if (Military.military(station)) {
            return within(alternative, Military.areaBounds(station.pos));
        }
        if (IndustrialWork.industrial(station)) {
            var area = IndustrialWork.area(level, station);
            return !within(direct, area) || within(alternative, area);
        }
        return true;
    }
}
