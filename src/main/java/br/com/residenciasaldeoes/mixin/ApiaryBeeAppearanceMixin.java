package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.industry.ApiaryBeeAppearance;
import br.com.kraftcity.industry.ApiaryWork;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import br.com.kraftcity.core.AnimalAppearanceData;
import net.minecraft.world.entity.animal.bee.Bee;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Bee.class)
abstract class ApiaryBeeAppearanceMixin implements ApiaryBeeAppearance {
    @Shadow BlockPos hivePos;

    @Inject(method="customServerAiStep",at=@At("HEAD"))
    private void kraftcity$forgetHiveOutsideSelection(CallbackInfo callback){
        var bee=(Bee)(Object)this;
        if(hivePos!=null&&bee.level() instanceof ServerLevel level&&!ApiaryWork.canKeepHive(level,bee,hivePos))hivePos=null;
    }

    @Inject(method="doesHiveHaveSpace",at=@At("HEAD"),cancellable=true)
    private void kraftcity$discoverOnlyManagedHives(BlockPos pos,CallbackInfoReturnable<Boolean> callback){
        var bee=(Bee)(Object)this;
        if(bee.level() instanceof ServerLevel level&&!ApiaryWork.canDiscoverHive(level,bee,pos))callback.setReturnValue(false);
    }

    @Override public boolean kraftcity$isBonded(){
        return AnimalAppearanceData.isSet((Bee)(Object)this, AnimalAppearanceData.BONDED_BEE.get());
    }

    @Override public void kraftcity$setBonded(boolean bonded){
        AnimalAppearanceData.update((Bee)(Object)this, AnimalAppearanceData.BONDED_BEE.get(), bonded);
    }
}
