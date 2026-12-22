package br.com.kraftcity.persistence;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;

public interface KraftBlockMetadata {
    CompoundTag kraftcity$metadata();

    static CompoundTag get(BlockEntity entity) {
        return ((KraftBlockMetadata) entity).kraftcity$metadata();
    }
}
