package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.builder.BuilderSafety;
import br.com.kraftcity.employment.ResidentialRoutes;
import br.com.kraftcity.employment.ResidentWorkplaceRoutes;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PathFinder.class)
public abstract class ResidentialPathFinderMixin {
    @Unique private ServerLevel kraftcity$residentialCostLevel;
    @Unique private boolean kraftcity$planningForResident;
    @Unique private List<AABB> kraftcity$restrictedAreas = List.of();

    @Shadow public abstract Path findPath(PathNavigationRegion region, Mob mob, Set<BlockPos> targets,
                                         float range, int accuracy, float visitLimit);

    @Inject(method = "findPath(Lnet/minecraft/world/level/PathNavigationRegion;Lnet/minecraft/world/entity/Mob;Ljava/util/Set;FIF)Lnet/minecraft/world/level/pathfinder/Path;",
        at = @At("HEAD"), cancellable = true)
    private void kraftcity$routeResident(PathNavigationRegion region, Mob mob, Set<BlockPos> targets,
            float range, int accuracy, float visitLimit, CallbackInfoReturnable<Path> callback) {
        if (kraftcity$planningForResident || !(mob instanceof Villager resident)
                || !(resident.level() instanceof ServerLevel level)) return;
        var search = AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(resident.blockPosition())).inflate(range + 2);
        var sites = BuilderSafety.routingAreas(level, resident, search);
        var exclusions = ResidentWorkplaceRoutes.exclusions(level, resident);
        if (sites.isEmpty() && exclusions.isEmpty()) return;
        var allowed = new LinkedHashSet<BlockPos>();
        for (var target : targets) {
            if (!ResidentWorkplaceRoutes.blocked(sites,target)
                    && ResidentWorkplaceRoutes.canPlan(level, resident, target, exclusions)) allowed.add(target);
        }
        var nearby = new ArrayList<>(sites);
        exclusions.stream().filter(search::intersects).forEach(nearby::add);
        if (nearby.isEmpty() && allowed.size() == targets.size()) return;
        kraftcity$planningForResident = true;
        try {
            kraftcity$restrictedAreas = nearby;
            Path path = allowed.isEmpty() ? null : findPath(region, mob, allowed, range, accuracy, visitLimit);
            if (path != null && path.canReach()) {
                callback.setReturnValue(path);
                return;
            }
            var home = new LinkedHashSet<BlockPos>();
            for (var target : targets) {
                if (!ResidentWorkplaceRoutes.blocked(sites,target)
                        && ResidentWorkplaceRoutes.residentialDestination(level, resident, target)) home.add(target);
            }
            kraftcity$restrictedAreas = sites;
            path = home.isEmpty() ? null : findPath(region, mob, home, range, accuracy, visitLimit);
            if (path != null) {
                ResidentWorkplaceRoutes.authorizeResidentialTransit(path);
                callback.setReturnValue(path);
            } else callback.setReturnValue(null);
        } finally {
            kraftcity$restrictedAreas = List.of();
            kraftcity$planningForResident = false;
        }
    }

    @Inject(method = "findPath(Lnet/minecraft/world/level/PathNavigationRegion;Lnet/minecraft/world/entity/Mob;Ljava/util/Set;FIF)Lnet/minecraft/world/level/pathfinder/Path;",
        at = @At("RETURN"), cancellable = true)
    private void kraftcity$preferExterior(PathNavigationRegion region, Mob mob, Set<BlockPos> targets,
            float range, int accuracy, float visitLimit, CallbackInfoReturnable<Path> callback) {
        Path direct = callback.getReturnValue();
        if (kraftcity$residentialCostLevel != null || direct == null || !direct.canReach() || direct.getNodeCount() < 3
                || !(mob instanceof Villager worker) || !(worker.level() instanceof ServerLevel level)
                || !ResidentialRoutes.prefersExterior(level, worker)) return;
        int exposure = ResidentialRoutes.exposure(level, direct);
        if (exposure == 0 || exposure == direct.getNodeCount() - 1
                && ResidentialRoutes.inside(level, direct.getNode(0).asBlockPos())) return;

        // Compare routes to the same destination. The caller's path limits and movement rules still apply.
        kraftcity$residentialCostLevel = level;
        try {
            Path alternative = findPath(region, mob, Set.of(direct.getTarget()), range, accuracy, visitLimit);
            if (alternative != null && alternative.canReach()
                    && ResidentialRoutes.reasonableDetour(level, worker, direct, alternative)
                    && ResidentialRoutes.exposure(level, alternative) < exposure) {
                callback.setReturnValue(alternative);
            }
        } finally {
            kraftcity$residentialCostLevel = null;
        }
    }

    @Redirect(method = "findPath(Lnet/minecraft/util/profiling/ProfilerFiller;Lnet/minecraft/world/level/pathfinder/Node;Ljava/util/Map;FIF)Lnet/minecraft/world/level/pathfinder/Path;",
        at = @At(value = "FIELD", target = "Lnet/minecraft/world/level/pathfinder/Node;costMalus:F"))
    private float kraftcity$residentialCost(Node node) {
        return node.costMalus + (kraftcity$residentialCostLevel != null
            && ResidentialRoutes.inside(kraftcity$residentialCostLevel, node.asBlockPos()) ? 9F : 0F);
    }

    @Redirect(method = "findPath(Lnet/minecraft/util/profiling/ProfilerFiller;Lnet/minecraft/world/level/pathfinder/Node;Ljava/util/Map;FIF)Lnet/minecraft/world/level/pathfinder/Path;",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/pathfinder/NodeEvaluator;getNeighbors([Lnet/minecraft/world/level/pathfinder/Node;Lnet/minecraft/world/level/pathfinder/Node;)I"))
    private int kraftcity$allowedNeighbors(NodeEvaluator evaluator, Node[] neighbors, Node current) {
        int count = evaluator.getNeighbors(neighbors, current);
        if (kraftcity$restrictedAreas.isEmpty()) return count;
        int available = 0;
        var from = new Vec3(current.x + .5, current.y + .125, current.z + .5);
        for (int index = 0; index < count; index++) {
            var node = neighbors[index];
            var to = new Vec3(node.x + .5, node.y + .125, node.z + .5);
            if (ResidentWorkplaceRoutes.canStep(kraftcity$restrictedAreas, from, to)) neighbors[available++] = node;
        }
        return available;
    }
}
