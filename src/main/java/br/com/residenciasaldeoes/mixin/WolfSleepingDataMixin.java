package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.industry.WolfSleeping;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.animal.wolf.Wolf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Wolf.class)
abstract class WolfSleepingDataMixin implements WolfSleeping {
    @Unique
    private static final EntityDataAccessor<Boolean> kraftcity$resting =
            SynchedEntityData.defineId(Wolf.class, EntityDataSerializers.BOOLEAN);

    @Inject(method="defineSynchedData", at=@At("TAIL"))
    private void kraftcity$defineResting(SynchedEntityData.Builder data, CallbackInfo ci) {
        data.define(kraftcity$resting, false);
    }

    @Override public boolean kraftcity$isResting() {
        return ((Wolf)(Object)this).getEntityData().get(kraftcity$resting);
    }

    @Override public void kraftcity$setResting(boolean resting) {
        ((Wolf)(Object)this).getEntityData().set(kraftcity$resting, resting);
    }
}
