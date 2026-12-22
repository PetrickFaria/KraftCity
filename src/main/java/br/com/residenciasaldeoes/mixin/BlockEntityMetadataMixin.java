package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.persistence.KraftBlockMetadata;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockEntity.class)
abstract class BlockEntityMetadataMixin implements KraftBlockMetadata {
    @Unique
    private static final String KRAFTCITY_METADATA = "residenciasaldeoes:metadata";
    @Unique
    private CompoundTag kraftcity$metadata;

    @Override
    public CompoundTag kraftcity$metadata() {
        if (kraftcity$metadata == null) kraftcity$metadata = new CompoundTag();
        return kraftcity$metadata;
    }

    @Inject(method = {"loadWithComponents", "loadCustomOnly"}, at = @At("HEAD"))
    private void kraftcity$readMetadata(ValueInput input, CallbackInfo callback) {
        // Forge used to serialize custom block entity data as ForgeData.
        kraftcity$metadata = input.read(KRAFTCITY_METADATA, CompoundTag.CODEC)
                .or(() -> input.read("ForgeData", CompoundTag.CODEC)).orElse(null);
    }

    @Inject(method = {"saveWithoutMetadata(Lnet/minecraft/world/level/storage/ValueOutput;)V",
            "saveCustomOnly(Lnet/minecraft/world/level/storage/ValueOutput;)V"}, at = @At("TAIL"))
    private void kraftcity$saveMetadata(ValueOutput output, CallbackInfo callback) {
        if (kraftcity$metadata != null && !kraftcity$metadata.isEmpty()) {
            output.store(KRAFTCITY_METADATA, CompoundTag.CODEC, kraftcity$metadata);
        }
    }
}
