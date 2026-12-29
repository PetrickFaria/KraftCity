package br.com.kraftcity.military;

import br.com.kraftcity.employment.EmploymentData;
import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.storage.loot.LootTable;

/** Indexes declared drops, without rolling loot or executing arbitrary loot functions. */
final class MilitaryLootTables {
    private static final Map<MinecraftServer, Index> INDEXES = new WeakHashMap<>();

    private static final class Index {
        final Object generation;
        final Map<Item, Set<EntityType<?>>> typesByItem = new HashMap<>();

        Index(ServerLevel level) {
            var server = level.getServer();
            generation = server.getResourceManager();
            for (var type : BuiltInRegistries.ENTITY_TYPE) {
                var drops = new HashSet<Item>();
                var seen = new HashSet<Identifier>();
                type.getDefaultLootTable().ifPresent(key -> collectTable(level, key.identifier(), seen, drops));
                var id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
                if (id != null) addTag(Identifier.fromNamespaceAndPath("kraftcity",
                        "military_drops/" + id.getNamespace() + "/" + id.getPath()), drops);
                for (var drop : drops) observe(drop, type);
            }
        }

        void observe(Item item, EntityType<?> type) {
            typesByItem.computeIfAbsent(item, unused -> new HashSet<>()).add(type);
        }
    }

    private static Index get(ServerLevel level) {
        var server = level.getServer();
        var index = INDEXES.get(server);
        if (index == null || index.generation != server.getResourceManager()) {
            index = new Index(level);
            INDEXES.put(server, index);
        }
        return index;
    }

    static boolean matches(ServerLevel level, EmploymentData.Station station, Item item) {
        var types = get(level).typesByItem.get(item);
        return types != null && types.stream().anyMatch(type -> Military.selected(station, type));
    }

    private static void collectTable(ServerLevel level, Identifier id, Set<Identifier> seen, Set<Item> found) {
        if (!seen.add(id)) return;
        var key = ResourceKey.create(Registries.LOOT_TABLE, id);
        var table = level.getServer().reloadableRegistries().getLootTable(key);
        LootTable.DIRECT_CODEC.encodeStart(level.registryAccess().createSerializationContext(JsonOps.INSTANCE), table)
                .result().ifPresent(json -> collect(level, json, seen, found));
    }

    private static void collect(ServerLevel level, JsonElement element, Set<Identifier> seen, Set<Item> found) {
        if (element.isJsonArray()) {
            for (var entry : element.getAsJsonArray()) collect(level, entry, seen, found);
            return;
        }
        if (!element.isJsonObject()) return;
        var entry = element.getAsJsonObject();
        if (entry.has("type") && entry.get("type").isJsonPrimitive()) {
            var type = Identifier.tryParse(entry.get("type").getAsString());
            if (type != null && type.getNamespace().equals("minecraft")) {
                if (type.getPath().equals("loot_table") && entry.get("value") instanceof com.google.gson.JsonPrimitive reference) {
                    var id = Identifier.tryParse(reference.getAsString());
                    if (id != null) collectTable(level, id, seen, found);
                }
                if (entry.get("name") instanceof com.google.gson.JsonPrimitive name) {
                    var id = Identifier.tryParse(name.getAsString());
                    if (id != null && type.getPath().equals("item")) BuiltInRegistries.ITEM.getOptional(id).ifPresent(found::add);
                    if (id != null && type.getPath().equals("tag")) addTag(id, found);
                }
            }
        }
        for (var nested : entry.entrySet()) collect(level, nested.getValue(), seen, found);
    }

    private static void addTag(Identifier tag, Set<Item> found) {
        BuiltInRegistries.ITEM.getTagOrEmpty(TagKey.create(Registries.ITEM, tag)).forEach(holder -> found.add(holder.value()));
    }
}
