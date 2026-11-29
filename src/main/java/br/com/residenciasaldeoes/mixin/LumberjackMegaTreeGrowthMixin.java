package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.industry.LumberjackPlantings;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.grower.AbstractMegaTreeGrower;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractMegaTreeGrower.class)
abstract class LumberjackMegaTreeGrowthMixin {
    @Inject(method="placeMega",at=@At("RETURN"))
    private void kraftcity$grew(ServerLevel level,ChunkGenerator generator,BlockPos pos,BlockState state,
            RandomSource random,int x,int z,CallbackInfoReturnable<Boolean> result){
        if(!result.getReturnValue())return;
        var corner=pos.offset(x,0,z);
        LumberjackPlantings.grew(level,state,List.of(corner,corner.east(),corner.south(),corner.south().east()));
    }
}
