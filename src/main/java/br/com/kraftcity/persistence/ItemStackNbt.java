package br.com.kraftcity.persistence;

import com.mojang.serialization.Dynamic;
import com.mojang.serialization.DynamicOps;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

public final class ItemStackNbt {
    private static final int MINECRAFT_1_19_2_DATA_VERSION = 3120;

    private ItemStackNbt() {}

    public static CompoundTag write(ItemStack stack) {
        return write(serverOps(), stack);
    }

    public static ItemStack read(CompoundTag saved) {
        return read(serverOps(), saved);
    }

    public static CompoundTag write(DynamicOps<Tag> ops, ItemStack stack) {
        return (CompoundTag) ItemStack.OPTIONAL_CODEC.encodeStart(ops, stack).getOrThrow();
    }

    public static ItemStack read(DynamicOps<Tag> ops, CompoundTag saved) {
        if (!saved.contains("id")) return ItemStack.EMPTY;
        Tag data = saved;
        if (saved.contains("Count") || saved.contains("tag")) {
            if (saved.getIntOr("Count", 1) <= 0) return ItemStack.EMPTY;
            data = DataFixers.getDataFixer().update(References.ITEM_STACK, new Dynamic<>(NbtOps.INSTANCE, saved),
                    MINECRAFT_1_19_2_DATA_VERSION, SharedConstants.getCurrentVersion().dataVersion().version()).getValue();
        }
        return ItemStack.CODEC.parse(ops, data).getOrThrow();
    }

    public static DynamicOps<Tag> serverOps() {
        var server = ServerLifecycleHooks.getCurrentServer();
        return server == null ? NbtOps.INSTANCE : server.registryAccess().createSerializationContext(NbtOps.INSTANCE);
    }
}
