package br.com.kraftcity.persistence;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.storage.LevelResource;

public final class KraftSavedData {
    private KraftSavedData() {}

    public static <T extends SavedData> SavedDataType<T> type(String name, Supplier<T> create,
            Function<CompoundTag, T> read, BiFunction<T, CompoundTag, CompoundTag> write) {
        return new SavedDataType<>(Identifier.fromNamespaceAndPath("residenciasaldeoes", name), create,
                CompoundTag.CODEC.xmap(read, data -> write.apply(data, new CompoundTag())), null);
    }

    @FunctionalInterface
    public interface RegistryWriter<T> {
        CompoundTag write(T data, CompoundTag destination, DynamicOps<Tag> ops);
    }

    public static <T extends SavedData> SavedDataType<T> registryType(String name, Supplier<T> create,
            BiFunction<CompoundTag, DynamicOps<Tag>, T> read, RegistryWriter<T> write) {
        Codec<T> codec = new Codec<>() {
            @Override
            public <V> DataResult<Pair<T, V>> decode(DynamicOps<V> ops, V input) {
                return CompoundTag.CODEC.decode(ops, input).map(pair -> pair.mapFirst(tag -> read.apply(tag, nbtOps(ops))));
            }

            @Override
            public <V> DataResult<V> encode(T data, DynamicOps<V> ops, V prefix) {
                return CompoundTag.CODEC.encode(write.write(data, new CompoundTag(), nbtOps(ops)), ops, prefix);
            }
        };
        return new SavedDataType<>(Identifier.fromNamespaceAndPath("residenciasaldeoes", name), create, codec, null);
    }

    private static DynamicOps<Tag> nbtOps(DynamicOps<?> ops) {
        return ops instanceof RegistryOps<?> registryOps ? registryOps.withParent(NbtOps.INSTANCE) : NbtOps.INSTANCE;
    }

    public static <T extends SavedData> T get(ServerLevel level, SavedDataType<T> type) {
        var storage = level.getDataStorage();
        T current = storage.get(type);
        if (current != null) return current;

        Path root = level.getServer().getWorldPath(LevelResource.ROOT);
        Path currentDirectory = DimensionType.getStorageFolder(level.dimension(), root).resolve("data");
        Path currentFile = type.id().withSuffix(".dat").resolveAgainst(currentDirectory);
        if (Files.exists(currentFile)) {
            throw new IllegalStateException("Could not read existing KraftCity data: " + currentFile);
        }

        var filename = type.id().getPath() + ".dat";
        var candidates = legacyFiles(level, root, currentDirectory, filename).stream()
                .filter(Files::exists).distinct().toList();
        if (candidates.isEmpty()) return storage.computeIfAbsent(type);
        if (candidates.size() > 1) {
            throw new IllegalStateException("Multiple files contain legacy KraftCity data for " + type.id() + ": " + candidates);
        }

        Path legacyFile = candidates.getFirst();
        try {
            var rootTag = storage.readTagFromDisk(legacyFile, null, SharedConstants.getCurrentVersion().dataVersion().version());
            var data = rootTag.getCompound("data").orElseThrow();
            var migrated = type.codec().parse(level.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE), data)
                    .getOrThrow();
            storage.set(type, migrated);
            return migrated;
        } catch (IOException | RuntimeException failure) {
            throw new IllegalStateException("Could not migrate KraftCity data: " + legacyFile, failure);
        }
    }

    private static List<Path> legacyFiles(ServerLevel level, Path root, Path currentDirectory, String filename) {
        var candidates = new ArrayList<Path>();
        candidates.add(currentDirectory.resolve("minecraft").resolve(filename));
        candidates.add(currentDirectory.resolve(filename));
        var dimension = level.dimension();
        if (dimension.equals(Level.OVERWORLD)) candidates.add(root.resolve("data").resolve(filename));
        if (dimension.equals(Level.NETHER)) candidates.add(root.resolve("DIM-1/data").resolve(filename));
        if (dimension.equals(Level.END)) candidates.add(root.resolve("DIM1/data").resolve(filename));
        return candidates;
    }
}
