package br.com.kraftcity.persistence;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NumericTag;

public final class NbtTypes {
    private NbtTypes() {}

    public static boolean contains(CompoundTag data, String key, int expectedType) {
        var value = data.get(key);
        if (expectedType == 99) return value instanceof NumericTag;
        return value != null && value.getId() == expectedType;
    }
}
