package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.logistics.DiscardLids;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.ContainerOpenersCounter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.world.entity.player.Player;

@Mixin(ContainerOpenersCounter.class)
public abstract class DiscardOpenerCounterMixin implements DiscardLids.WorkerOpener {
    @Shadow public abstract void incrementOpeners(Player player, Level level, BlockPos pos, BlockState state);
    @Shadow public abstract void decrementOpeners(Player player, Level level, BlockPos pos, BlockState state);
    @Unique private boolean kraftcity$workerOpen;

    @Override
    public void kraftcity$setWorkerOpen(Level level, BlockPos pos, BlockState state, boolean open) {
        if(kraftcity$workerOpen==open)return;
        kraftcity$workerOpen=open;
        if(open)incrementOpeners(null,level,pos,state);
        else decrementOpeners(null,level,pos,state);
    }

    @Inject(method="getOpenCount(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)I",
            at=@At("RETURN"),cancellable=true)
    private void kraftcity$countWorkers(Level level,BlockPos pos,CallbackInfoReturnable<Integer> result){
        if(kraftcity$workerOpen)result.setReturnValue(result.getReturnValueI()+1);
    }
}
