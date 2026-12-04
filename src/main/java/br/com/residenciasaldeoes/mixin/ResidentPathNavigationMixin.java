package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.employment.ResidentWorkplaceRoutes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PathNavigation.class)
abstract class ResidentPathNavigationMixin {
    @Shadow @Final protected Mob mob;
    @Shadow protected Path path;

    @Inject(method = "moveTo(Lnet/minecraft/world/level/pathfinder/Path;D)Z", at = @At("HEAD"), cancellable = true)
    private void kraftcity$checkResidentRoute(Path proposed, double speed, CallbackInfoReturnable<Boolean> callback) {
        if (proposed != null && mob instanceof Villager resident && resident.level instanceof ServerLevel level
                && !ResidentWorkplaceRoutes.canFollow(level, resident, proposed, false)) callback.setReturnValue(false);
        if(proposed!=null&&mob instanceof net.minecraft.world.entity.animal.Wolf wolf&&wolf.level instanceof ServerLevel level
                &&!br.com.kraftcity.industry.WolfTrainerWork.permitsPath(level,wolf,proposed))callback.setReturnValue(false);
    }

    @Inject(method = "shouldTargetNextNodeInDirection", at = @At("HEAD"), cancellable = true)
    private void kraftcity$keepResidentOutsideOnShortcuts(Vec3 position, CallbackInfoReturnable<Boolean> callback) {
        if (path != null && mob instanceof Villager resident && resident.level instanceof ServerLevel level
                && !ResidentWorkplaceRoutes.canFollow(level, resident, path, true)) callback.setReturnValue(false);
    }
}
