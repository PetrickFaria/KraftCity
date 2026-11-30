package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(WalkNodeEvaluator.class)
abstract class WorkerGatePathMixin extends NodeEvaluator {
    @Inject(method="getBlockPathType(Lnet/minecraft/world/level/BlockGetter;III)Lnet/minecraft/world/level/pathfinder/BlockPathTypes;",
            at=@At("RETURN"),cancellable=true)
    private void kraftcity$closedGate(BlockGetter level,int x,int y,int z,CallbackInfoReturnable<BlockPathTypes> callback){
        if(!(mob instanceof Villager worker))return;
        var pos=new BlockPos(x,y,z);
        if(callback.getReturnValue()==BlockPathTypes.FENCE&&Employment.active(worker)
                &&level.getBlockState(pos).getBlock() instanceof FenceGateBlock){
            callback.setReturnValue(BlockPathTypes.WALKABLE_DOOR);
            return;
        }
        if(callback.getReturnValue()!=BlockPathTypes.WALKABLE||!(worker.level instanceof ServerLevel world))return;
        var support=level.getBlockState(pos.below());
        // A closed gate uses a separate walkable path type above. Keep both cells
        // available to its existing open-and-close logic.
        if(support.getBlock() instanceof FenceGateBlock
                ||!support.is(BlockTags.FENCES)&&!(support.getBlock() instanceof FenceBlock))return;
        var station=EmploymentData.get(world).assigned(worker.getUUID());
        // The nominal block above a rail intersects its 1.5-block collision shape.
        // Reject it during search so a real stair route remains eligible.
        if(station!=null&&station.profession==Profession.BAKER)callback.setReturnValue(BlockPathTypes.BLOCKED);
    }
}
