package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.employment.WorkerGates;
import br.com.kraftcity.industry.FarmerLogistics;
import br.com.kraftcity.industry.WolfTerritory;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(WalkNodeEvaluator.class)
abstract class WorkerGatePathMixin extends NodeEvaluator {
    @Redirect(method="tryFindFirstGroundNodeBelow",at=@At(value="INVOKE",
            target="Lnet/minecraft/world/entity/Mob;getMaxFallDistance()I"))
    private int kraftcity$reversibleMiningDrop(Mob worker) {
        int limit=worker.getMaxFallDistance();
        return FarmerLogistics.planningMiningPath(worker)?Math.min(limit,1):limit;
    }

    @Inject(method="getNeighbors",at=@At("RETURN"),cancellable=true)
    private void kraftcity$keepDockDescentsWalkable(Node[] neighbors,Node current,CallbackInfoReturnable<Integer> callback){
        if(!FarmerLogistics.planningDockPath(mob))return;
        // Keep the whole staircase in the search when a shorter route would jump off its side.
        int count=callback.getReturnValue();
        int available=0;
        for(int index=0;index<count;index++){
            var neighbor=neighbors[index];
            if(current.y-neighbor.y<=1)neighbors[available++]=neighbor;
        }
        callback.setReturnValue(available);
    }

    @Inject(method="getPathType(Lnet/minecraft/world/level/pathfinder/PathfindingContext;III)Lnet/minecraft/world/level/pathfinder/PathType;",
            at=@At("RETURN"),cancellable=true)
    private void kraftcity$closedGate(PathfindingContext context,int x,int y,int z,CallbackInfoReturnable<PathType> callback){
        var level=context.level();
        if (br.com.kraftcity.employment.ResidentTraffic.blocks(mob, x, y, z)) {
            callback.setReturnValue(PathType.BLOCKED);
            return;
        }
        if(WolfTerritory.blocksStep(mob,x,y,z)){
            callback.setReturnValue(PathType.BLOCKED);
            return;
        }
        if(!(mob instanceof Villager)&&!(mob instanceof Wolf))return;
        if(!(mob.level() instanceof ServerLevel world))return;
        var pos=new BlockPos(x,y,z);
        if(mob instanceof Wolf wolf
                &&callback.getReturnValue()==PathType.FENCE
                &&level.getBlockState(pos).getBlock() instanceof FenceGateBlock
                &&br.com.kraftcity.industry.WolfTrainerWork.canCrossGate(world,wolf,pos)){
            callback.setReturnValue(PathType.WALKABLE_DOOR);
        }
        if(!(mob instanceof Villager worker))return;
        if(br.com.residenciasaldeoes.ResidentialMeals.blocksMealStep(world,worker,pos)){
            callback.setReturnValue(PathType.BLOCKED);
            return;
        }
        if(callback.getReturnValue()==PathType.FENCE
                &&level.getBlockState(pos).getBlock() instanceof FenceGateBlock&&WorkerGates.manages(world,worker)){
            callback.setReturnValue(PathType.WALKABLE_DOOR);
            return;
        }
        if(callback.getReturnValue()!=PathType.WALKABLE)return;
        var support=level.getBlockState(pos.below());
        var state=level.getBlockState(pos);
        // Some modded containers advertise a walkable cell despite their collision
        // shape, or offer a nominal step with no full top surface.
        if((state.hasBlockEntity()&&!state.getCollisionShape(level,pos).isEmpty()
                ||support.hasBlockEntity()&&!support.isFaceSturdy(level,pos.below(),net.minecraft.core.Direction.UP))
                &&WorkerGates.manages(world,worker)){
            callback.setReturnValue(PathType.BLOCKED);
            return;
        }
        // A closed gate uses a separate walkable path type above. Keep both cells
        // available to its existing open-and-close logic.
        if(support.getBlock() instanceof FenceGateBlock
                ||!support.is(BlockTags.FENCES)&&!(support.getBlock() instanceof FenceBlock))return;
        // The nominal block above a rail intersects its 1.5-block collision shape.
        // Reject it during search so a real stair route remains eligible.
        if(WorkerGates.manages(world,worker))callback.setReturnValue(PathType.BLOCKED);
    }
}
