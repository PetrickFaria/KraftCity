package br.com.kraftcity.persistence;

import net.minecraft.nbt.CompoundTag;

public final class KraftEntityMetadata {
    public static final String NATIVE_KEY = "NeoForgeData";
    public static final String FORGE_KEY = "ForgeData";

    private KraftEntityMetadata() {
    }

    /** Normalizes metadata in contained entities, such as hive occupants and filled buckets. */
    public static CompoundTag storedData(CompoundTag entityTag) {
        var current = entityTag.getCompoundOrEmpty(NATIVE_KEY);
        var legacy = entityTag.getCompound(FORGE_KEY);
        if (legacy.isEmpty()) return current;
        var migrated = legacy.get().copy().merge(current);
        entityTag.put(NATIVE_KEY, migrated);
        entityTag.remove(FORGE_KEY);
        return migrated;
    }
}
