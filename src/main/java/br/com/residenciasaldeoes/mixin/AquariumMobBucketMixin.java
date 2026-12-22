package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.aquarium.AquariumBuckets;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MobBucketItem;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MobBucketItem.class)
public abstract class AquariumMobBucketMixin {
    @Inject(method = "checkExtraContent", at = @At("HEAD"), cancellable = true)
    private void kraftcity$restoreCapturedAnimal(LivingEntity player, Level world, ItemStack stack, BlockPos pos, CallbackInfo callback) {
        if (world instanceof ServerLevel level && AquariumBuckets.emptyCapturedVanilla(level, stack, pos)) callback.cancel();
    }
}
