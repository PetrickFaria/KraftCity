package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.persistence.KraftEntityMetadata;
import br.com.kraftcity.employment.EmploymentConfig;
import br.com.kraftcity.industry.ApiaryWork;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BeehiveBlockEntity.class)
public abstract class ApiaryHiveCycleMixin {
    @Unique private static final String KRAFTCITY$ORIGINAL_MINIMUM="KCApiaryHiveMinimum";

    @ModifyVariable(method = "storeBee", at = @At("HEAD"), argsOnly = true)
    private BeehiveBlockEntity.Occupant kraftcity$shortenNectarVisit(BeehiveBlockEntity.Occupant occupant) {
        var hive = (BeehiveBlockEntity)(Object)this;
        if (!(hive.getLevel() instanceof ServerLevel level)) return occupant;
        var data = KraftEntityMetadata.storedData(occupant.entityData().getUnsafe());
        if (!ApiaryWork.reconcileStoredBond(level,data)) return occupant;
        ApiaryWork.recordHive(level,data,hive.getBlockPos());
        int vanilla = occupant.minTicksInHive();
        if (vanilla < 2400) return occupant;
        int shortened = EmploymentConfig.APIARY_HIVE_TICKS.get();
        if (shortened >= vanilla) return occupant;
        data.putInt(KRAFTCITY$ORIGINAL_MINIMUM,vanilla);
        return new BeehiveBlockEntity.Occupant(occupant.entityData(),occupant.ticksInHive(),shortened);
    }

    @Inject(method="tickOccupants",at=@At("HEAD"))
    private static void kraftcity$restoreWildOccupants(Level world,BlockPos pos,BlockState state,List<?> occupants,
            BlockPos flower,CallbackInfo callback) {
        if (!(world instanceof ServerLevel level)) return;
        for (var occupant : occupants) {
            var access = (ApiaryHiveOccupantAccessor)occupant;
            var saved = access.kraftcity$occupant();
            var data = KraftEntityMetadata.storedData(saved.entityData().getUnsafe());
            if (ApiaryWork.reconcileStoredBond(level,data)) {
                ApiaryWork.recordHive(level,data,pos);
                continue;
            }
            if (!data.contains(KRAFTCITY$ORIGINAL_MINIMUM)) continue;
            access.kraftcity$setOccupant(new BeehiveBlockEntity.Occupant(saved.entityData(),saved.ticksInHive(),
                    data.getIntOr(KRAFTCITY$ORIGINAL_MINIMUM,saved.minTicksInHive())));
            data.remove(KRAFTCITY$ORIGINAL_MINIMUM);
        }
    }

    @Inject(method="releaseOccupant",at=@At("HEAD"),cancellable=true)
    private static void kraftcity$retainOccupantForSafeCollection(Level world,BlockPos pos,BlockState state,
            BeehiveBlockEntity.Occupant occupant,List<?> released,BeehiveBlockEntity.BeeReleaseStatus status,BlockPos flower,
            CallbackInfoReturnable<Boolean> callback) {
        if (!(world instanceof ServerLevel level) || status == BeehiveBlockEntity.BeeReleaseStatus.EMERGENCY) return;
        var data = KraftEntityMetadata.storedData(occupant.entityData().getUnsafe());
        if (ApiaryWork.holdHiveOccupant(level,pos,data)) callback.setReturnValue(false);
    }

    @org.spongepowered.asm.mixin.injection.Redirect(method = "releaseOccupant", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
    private static boolean kraftcity$recordPollinationCooldown(Level world,Entity entity,Level source,BlockPos pos,
            BlockState state,BeehiveBlockEntity.Occupant occupant,List<?> released,
            BeehiveBlockEntity.BeeReleaseStatus status,BlockPos flower) {
        if (entity instanceof Bee bee && world instanceof ServerLevel level) {
            // Native release drops off the nectar between entity creation and registration.
            var data = bee.getPersistentData();
            int original = data.getIntOr(KRAFTCITY$ORIGINAL_MINIMUM,0);
            data.remove(KRAFTCITY$ORIGINAL_MINIMUM);
            if (original > 0 && !bee.hasNectar() && ApiaryWork.reconcileStoredBond(level,data)) {
                long cooldown = Math.max(0,original + 1L - occupant.ticksInHive());
                if (cooldown > 0) data.putLong(ApiaryWork.POLLINATE_AFTER,level.getGameTime()+cooldown);
            }
        }
        return world.addFreshEntity(entity);
    }
}
