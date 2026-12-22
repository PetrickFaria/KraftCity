package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.employment.WorkerConversion;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Mob.class)
public abstract class WorkerConversionMixin {
    @Redirect(method="convertTo",at=@At(value="INVOKE",target="Lnet/minecraft/server/level/ServerLevel;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
    private boolean kraftcity$addConverted(ServerLevel level,Entity outcome){
        return WorkerConversion.addOutcome(level,(Mob)(Object)this,outcome);
    }
}
