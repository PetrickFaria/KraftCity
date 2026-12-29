package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.builder.BuilderWork;
import br.com.kraftcity.commerce.CommercialWork;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.ResidentTraffic;
import br.com.kraftcity.employment.ResidentialLadderRoute;
import br.com.kraftcity.industry.IndustrialWork;
import br.com.kraftcity.military.MilitaryMount;
import br.com.residenciasaldeoes.ResidentialMeals;
import br.com.residenciasaldeoes.VillagerResidenceEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PathNavigation.class)
abstract class WorkerWaypointNavigationMixin {
    @Shadow @Final protected Mob mob;
    @Shadow protected Path path;
    @Shadow protected double speedModifier;
    @Shadow protected float maxDistanceToWaypoint;
    @Unique private boolean kraftcity$centeredWaypoint;

    @Inject(method="tick",at=@At("HEAD"))
    private void kraftcity$retryOccupiedPassage(CallbackInfo callback) {
        if (mob instanceof Villager resident && resident.level() instanceof ServerLevel level)
            ResidentTraffic.retry(level, resident, (PathNavigation)(Object)this, path, speedModifier);
    }

    @Inject(method="followThePath",at=@At(value="FIELD",
            target="Lnet/minecraft/world/entity/ai/navigation/PathNavigation;maxDistanceToWaypoint:F",
            opcode=org.objectweb.asm.Opcodes.PUTFIELD,shift=At.Shift.AFTER))
    private void kraftcity$centerNarrowPassages(CallbackInfo callback) {
        kraftcity$centeredWaypoint=kraftcity$needsCenteredWaypoint();
        if(kraftcity$centeredWaypoint)maxDistanceToWaypoint=mob instanceof Wolf ? .18F : .22F;
    }

    @Inject(method="shouldTargetNextNodeInDirection",at=@At("HEAD"),cancellable=true)
    private void kraftcity$keepStairWaypoint(Vec3 position,CallbackInfoReturnable<Boolean> callback) {
        // Wide mounted paths cannot skip a corner that their bodies still have to clear.
        if(kraftcity$centeredWaypoint || mob instanceof Horse horse && MilitaryMount.bound(horse))callback.setReturnValue(false);
    }

    @Unique
    private boolean kraftcity$needsCenteredWaypoint() {
        if (!(mob.level() instanceof ServerLevel level) || path == null || path.isDone()) return false;
        int next=path.getNextNodeIndex();
        if (mob instanceof Wolf wolf) {
            for (int index = Math.max(0, next - 1); index < Math.min(path.getNodeCount(), next + 2); index++) {
                var node = path.getNode(index).asBlockPos();
                if (level.getBlockState(node).getBlock() instanceof FenceGateBlock
                        && br.com.kraftcity.industry.WolfTrainerWork.canCrossGate(level, wolf, node)) return true;
            }
            return false;
        }
        if (!(mob instanceof Villager worker)) return false;
        for (int i = Math.max(0, next - 1); i < Math.min(path.getNodeCount(), next + 2); i++) {
            var cell = path.getNode(i).asBlockPos();
            if ((kraftcity$isDoorway(level, cell) || kraftcity$isDoorway(level, cell.below()))
                    && br.com.kraftcity.employment.WorkerGates.manages(level, worker)) return true;
        }
        if (VillagerResidenceEvents.returningFromWork(worker)) {
            int y = path.getNode(next).y;
            if (y != worker.getBlockY() || next + 1 < path.getNodeCount() && path.getNode(next + 1).y != y) {
                // Keep the takeoff and landing nodes long enough for MoveControl to jump.
                return true;
            }
        }
        // A shortcut between safe nodes can still cut through another animal.
        if (br.com.kraftcity.industry.FarmerLogistics.walkingLivestockRoute(worker, path)) return true;
        if(next==path.getNodeCount()-1){
            if(VillagerResidenceEvents.returningFromWork(worker)
                    ||ResidentialLadderRoute.approachingLanding(worker,path.getTarget()))return true;
            var station=EmploymentData.get(level).assigned(worker.getUUID());
            // These tasks finish at a work cell. An offset reach check can skip
            // the last step while the villager still stands beside that cell.
            if (station != null) {
                var profession = station.profession;
                if (profession == Profession.SOLDIER
                        || profession == Profession.BAKER && CommercialWork.ownsNavigation(worker)
                        || profession == Profession.BUILDER && BuilderWork.ownsNavigation(worker)
                        || profession == Profession.FARMER && IndustrialWork.ownsNavigation(worker)) {
                    return true;
                }
            }
        }
        if(ResidentialMeals.eating(worker)){
            if(next>=path.getNodeCount()-1)return true;
            for(int i=Math.max(0,next-1);i<Math.min(path.getNodeCount(),next+2);i++){
                var waypoint=path.getNode(i).asBlockPos();
                if(kraftcity$isDoorway(level,waypoint)||kraftcity$isDoorway(level,waypoint.below()))return true;
            }
        }
        boolean nearStairs=false;
        for(int i=Math.max(0,next-1);i<Math.min(path.getNodeCount(),next+2);i++){
            BlockPos node=path.getNode(i).asBlockPos();
            if(kraftcity$isStair(level,node)||kraftcity$isStair(level,node.below())){
                nearStairs=true;
                break;
            }
        }
        if(!nearStairs)return false;
        if(VillagerResidenceEvents.returningFromWork(worker))return true;
        var station=EmploymentData.get(level).assigned(worker.getUUID());
        return station!=null&&(station.profession==Profession.BAKER&&CommercialWork.ownsNavigation(worker)
                ||station.profession==Profession.BEEKEEPER&&(ResidentialLadderRoute.walkingOut(worker,station.pos.above())
                    ||ResidentialMeals.eating(worker))
                ||(station.profession==Profession.FISHERMAN||station.profession==Profession.MINER)
                        &&IndustrialWork.ownsNavigation(worker));
    }
    @Unique
    private static boolean kraftcity$isStair(ServerLevel level,BlockPos pos) {
        var state=level.getBlockState(pos);
        return state.is(BlockTags.STAIRS)||state.getBlock() instanceof net.minecraft.world.level.block.StairBlock;
    }

    @Unique
    private static boolean kraftcity$isDoorway(ServerLevel level,BlockPos pos) {
        var block=level.getBlockState(pos).getBlock();
        return block instanceof DoorBlock||block instanceof FenceGateBlock;
    }

}
