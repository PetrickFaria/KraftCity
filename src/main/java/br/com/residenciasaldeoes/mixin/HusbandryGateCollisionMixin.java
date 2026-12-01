package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.industry.ButcherWork;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockBehaviour.BlockStateBase.class)
abstract class HusbandryGateCollisionMixin {
    @Inject(method="getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;",at=@At("HEAD"),cancellable=true)
    private void kraftcity$checkHusbandryAdmission(BlockGetter getter, BlockPos pos,
                                                  CollisionContext context, CallbackInfoReturnable<VoxelShape> result) {
        var state=(BlockState)(Object)this;
        if(state.getBlock() instanceof FenceGateBlock&&state.getValue(FenceGateBlock.OPEN)&&getter instanceof ServerLevel level
                &&context instanceof EntityCollisionContext entity&&entity.getEntity() instanceof Animal animal
                &&ButcherWork.blocksGateEntry(level,pos,animal)) {
            result.setReturnValue(state.setValue(FenceGateBlock.OPEN,false).getCollisionShape(getter,pos,context));
        }
    }
}
