package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.builder.BuilderSafety;
import br.com.kraftcity.employment.ResidentWorkplaceRoutes;
import br.com.kraftcity.industry.WolfTerritory;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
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
    @Shadow protected double speedModifier;

    @Inject(method = "tick", at = @At("HEAD"))
    private void kraftcity$replanAtNewConstruction(CallbackInfo callback) {
        if (path == null || path.isDone() || !(mob instanceof Villager resident)
                || !(mob.level() instanceof ServerLevel level)) return;
        var from = resident.position();
        var to = path.getNextEntityPos(resident);
        var areas = BuilderSafety.routingAreas(level,resident,new AABB(from,to).inflate(2));
        if (ResidentWorkplaceRoutes.canStep(areas,from,to)) return;
        var navigation = (PathNavigation)(Object)this;
        var destination = path.getTarget();
        navigation.stop();
        var retry = navigation.createPath(destination,0);
        if (retry != null && retry.canReach()) navigation.moveTo(retry,speedModifier);
    }

    @Inject(method = "moveTo(Lnet/minecraft/world/level/pathfinder/Path;D)Z", at = @At("HEAD"), cancellable = true)
    private void kraftcity$checkResidentRoute(Path proposed, double speed, CallbackInfoReturnable<Boolean> callback) {
        if(!WolfTerritory.permitsPath(mob,proposed)){
            callback.setReturnValue(false);
            return;
        }
        if (proposed != null && mob instanceof Villager resident && resident.level() instanceof ServerLevel level
                && !ResidentWorkplaceRoutes.canFollow(level, resident, proposed, false)) callback.setReturnValue(false);
        if(proposed!=null&&mob instanceof net.minecraft.world.entity.animal.wolf.Wolf wolf&&wolf.level() instanceof ServerLevel level
                &&!br.com.kraftcity.industry.WolfTrainerWork.permitsPath(level,wolf,proposed))callback.setReturnValue(false);
    }

    @Inject(method = "shouldTargetNextNodeInDirection", at = @At("HEAD"), cancellable = true)
    private void kraftcity$keepResidentOutsideOnShortcuts(Vec3 position, CallbackInfoReturnable<Boolean> callback) {
        if(!WolfTerritory.permitsPath(mob,path)){
            callback.setReturnValue(false);
            return;
        }
        if (path != null && mob instanceof Villager resident && resident.level() instanceof ServerLevel level
                && !ResidentWorkplaceRoutes.canFollow(level, resident, path, true)) callback.setReturnValue(false);
    }
}
