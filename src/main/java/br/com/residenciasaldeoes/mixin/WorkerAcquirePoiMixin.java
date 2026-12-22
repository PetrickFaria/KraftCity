package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.employment.WorkerPoiAcquisition;
import java.util.Optional;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.AcquirePoi;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AcquirePoi.class)
public abstract class WorkerAcquirePoiMixin {
    @Inject(method = "create(Ljava/util/function/Predicate;Lnet/minecraft/world/entity/ai/memory/MemoryModuleType;Lnet/minecraft/world/entity/ai/memory/MemoryModuleType;ZLjava/util/Optional;Ljava/util/function/BiPredicate;)Lnet/minecraft/world/entity/ai/behavior/BehaviorControl;",
            at = @At("RETURN"), cancellable = true)
    private static void kraftcity$filterWorkPoi(Predicate<Holder<PoiType>> type, MemoryModuleType<GlobalPos> validate,
            MemoryModuleType<GlobalPos> acquire, boolean onlyAdults, Optional<Byte> event,
            BiPredicate<ServerLevel, BlockPos> allowed, CallbackInfoReturnable<BehaviorControl<PathfinderMob>> callback) {
        if (acquire == MemoryModuleType.JOB_SITE || acquire == MemoryModuleType.POTENTIAL_JOB_SITE) {
            callback.setReturnValue(new WorkerPoiAcquisition(callback.getReturnValue()));
        }
    }
}
