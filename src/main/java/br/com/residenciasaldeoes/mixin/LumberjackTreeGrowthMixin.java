package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.industry.LumberjackPlantings;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.grower.AbstractTreeGrower;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractTreeGrower.class)
abstract class LumberjackTreeGrowthMixin {
    @Inject(method="growTree",at=@At("RETURN"))
    private void kraftcity$grew(ServerLevel level,ChunkGenerator generator,BlockPos pos,BlockState state,
            RandomSource random,CallbackInfoReturnable<Boolean> result){
        if(result.getReturnValue())LumberjackPlantings.grew(level,state,List.of(pos));
    }
}
