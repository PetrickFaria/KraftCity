package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.persistence.KraftEntityMetadata;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.storage.ValueInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
abstract class EntityMetadataMigrationMixin {
    @Shadow private CompoundTag persistentData;

    @Inject(method = "load", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;readAdditionalSaveData(Lnet/minecraft/world/level/storage/ValueInput;)V"))
    private void kraftcity$migrateForgeData(ValueInput input, CallbackInfo callback) {
        input.read(KraftEntityMetadata.FORGE_KEY, CompoundTag.CODEC).ifPresent(legacy ->
                persistentData = persistentData == null ? legacy.copy() : legacy.copy().merge(persistentData));
    }
}
