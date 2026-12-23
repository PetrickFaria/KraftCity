package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.aquarium.AquariumBuckets;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BucketItem.class)
public abstract class AquariumBucketUseMixin {
    @Inject(method = "emptyContents(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;"
            + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/BlockHitResult;Lnet/minecraft/world/item/ItemStack;)Z",
            at = @At("HEAD"), cancellable = true, remap = false)
    private void kraftcity$checkAquariumBucket(LivingEntity player, Level world, BlockPos position, BlockHitResult hit,
                                              @Nullable ItemStack stack, CallbackInfoReturnable<Boolean> callback) {
        if (stack != null && (AquariumBuckets.isBound(stack)
                || world instanceof ServerLevel level && !AquariumBuckets.canEmpty(level, stack))) {
            callback.setReturnValue(false);
        }
    }
}
