package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.employment.ResidentialRoutes;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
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

    @Shadow public abstract Path findPath(PathNavigationRegion region, Mob mob, Set<BlockPos> targets,
                                         float range, int accuracy, float visitLimit);

    @Inject(method = "findPath(Lnet/minecraft/world/level/PathNavigationRegion;Lnet/minecraft/world/entity/Mob;Ljava/util/Set;FIF)Lnet/minecraft/world/level/pathfinder/Path;",
        at = @At("RETURN"), cancellable = true)
    private void kraftcity$preferExterior(PathNavigationRegion region, Mob mob, Set<BlockPos> targets,
            float range, int accuracy, float visitLimit, CallbackInfoReturnable<Path> callback) {
        Path direct = callback.getReturnValue();
        if (kraftcity$residentialCostLevel != null || direct == null || !direct.canReach() || direct.getNodeCount() < 3
                || !(mob instanceof Villager worker) || !(worker.level instanceof ServerLevel level)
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
}
