package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.employment.ResidentialRoutes;
import br.com.kraftcity.employment.ResidentWorkplaceRoutes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LandRandomPos.class)
public abstract class WorkerLandStrollMixin {
    @Inject(method = "getPos(Lnet/minecraft/world/entity/PathfinderMob;II)Lnet/minecraft/world/phys/Vec3;",
        at = @At("HEAD"), cancellable = true)
    private static void kraftcity$preferExteriorStroll(PathfinderMob mob, int horizontal, int vertical,
            CallbackInfoReturnable<Vec3> callback) {
        if (!(mob instanceof Villager worker) || !(worker.level() instanceof ServerLevel level)) return;
        var exclusions = ResidentWorkplaceRoutes.exclusions(level, worker);
        if (!exclusions.isEmpty()) {
            callback.setReturnValue(LandRandomPos.getPos(mob, horizontal, vertical, pos ->
                ResidentWorkplaceRoutes.canPlan(level, worker, pos, exclusions)
                    ? mob.getWalkTargetValue(pos) : Double.NEGATIVE_INFINITY));
        } else if (ResidentialRoutes.prefersExterior(level, worker)) {
            callback.setReturnValue(LandRandomPos.getPos(mob, horizontal, vertical, pos ->
                ResidentialRoutes.inside(level, pos) ? Double.NEGATIVE_INFINITY : mob.getWalkTargetValue(pos)));
        }
    }
}
