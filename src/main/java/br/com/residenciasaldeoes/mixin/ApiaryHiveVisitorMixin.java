package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.industry.ApiaryWork;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.bee.Bee;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Bee.class)
abstract class ApiaryHiveVisitorMixin {
    @Unique private BlockPos kraftcity$observedHive;

    @Inject(method="tick",at=@At("TAIL"))
    private void kraftcity$trackHiveChange(CallbackInfo callback) {
        var bee=(Bee)(Object)this;
        if(!(bee.level() instanceof ServerLevel level)||Objects.equals(kraftcity$observedHive,bee.getHivePos()))return;
        kraftcity$observedHive=bee.getHivePos();
        ApiaryWork.observeHiveVisitor(level,bee);
    }
}
