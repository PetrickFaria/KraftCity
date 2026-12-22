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
import net.minecraft.world.entity.LivingEntity;
import java.util.List;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ContainerOpenersCounter.class)
public abstract class DiscardOpenerCounterMixin implements DiscardLids.WorkerOpener {
    @Shadow public abstract void incrementOpeners(LivingEntity player, Level level, BlockPos pos, BlockState state, double interactionRange);
    @Shadow public abstract void decrementOpeners(LivingEntity player, Level level, BlockPos pos, BlockState state);
    @Unique private boolean kraftcity$workerOpen;

    @Override
    public void kraftcity$setWorkerOpen(Level level, BlockPos pos, BlockState state, boolean open) {
        if(kraftcity$workerOpen==open)return;
        kraftcity$workerOpen=open;
        if(open)incrementOpeners(null,level,pos,state,0);
        else decrementOpeners(null,level,pos,state);
    }

    @Redirect(method = "recheckOpeners", at = @At(value = "INVOKE", target = "Ljava/util/List;size()I"))
    private int kraftcity$countWorkers(List<?> openers) {
        return openers.size() + (kraftcity$workerOpen ? 1 : 0);
    }
}
