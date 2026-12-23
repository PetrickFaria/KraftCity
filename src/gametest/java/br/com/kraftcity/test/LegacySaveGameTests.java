package br.com.kraftcity.test;

import br.com.kraftcity.persistence.ItemStackNbt;
import br.com.kraftcity.persistence.KraftSavedData;
import java.nio.file.Files;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.level.storage.LevelResource;

public final class LegacySaveGameTests {
    private static final class InventoryData extends SavedData {
        private final ItemStack item;

        private InventoryData(ItemStack item) {
            this.item = item;
        }
    }

    @GameTest(structure = "residenciasaldeoes:empty", maxTicks = 40, environment = "residenciasaldeoes:batch/legacy_save")
    public static void legacy_inventory_migrates_and_reopens(GameTestHelper test) throws Exception {
        var level = test.getLevel();
        var server = level.getServer();
        String name = "legacy_fixture_" + UUID.randomUUID().toString().replace("-", "");
        var world = server.getWorldPath(LevelResource.ROOT);
        var dataFolder = DimensionType.getStorageFolder(level.dimension(), world).resolve("data");
        var legacyFile = dataFolder.resolve(name + ".dat");
        var type = KraftSavedData.registryType(name, () -> new InventoryData(ItemStack.EMPTY),
                (tag, ops) -> new InventoryData(ItemStackNbt.read(ops, tag.getCompoundOrEmpty("item"))),
                (data, tag, ops) -> {
                    tag.put("item", ItemStackNbt.write(ops, data.item));
                    return tag;
                });

        var item = new CompoundTag();
        item.putString("id", "minecraft:diamond_pickaxe");
        item.putByte("Count", (byte) 1);
        var legacyComponents = new CompoundTag();
        legacyComponents.putInt("Damage", 42);
        item.put("tag", legacyComponents);
        var inventory = new CompoundTag();
        inventory.put("item", item);
        var saved = new CompoundTag();
        saved.put("data", inventory);
        saved.putInt("DataVersion", 3120);
        Files.createDirectories(dataFolder);
        NbtIo.writeCompressed(saved, legacyFile);

        var migrated = KraftSavedData.get(level, type);
        test.assertTrue(migrated.item.is(Items.DIAMOND_PICKAXE) && migrated.item.getDamageValue() == 42,
                "Legacy inventory lost the item or its durability");
        level.getDataStorage().saveAndJoin();
        test.assertTrue(Files.exists(legacyFile), "Migration removed the legacy data file");
        try (var reopened = new DimensionDataStorage(level, dataFolder, server.getFixerUpper(), level.registryAccess())) {
            var current = reopened.get(type);
            test.assertTrue(current != null && ItemStack.matches(current.item, migrated.item),
                    "Reopening the NeoForge data file changed the migrated item");
        }
        test.succeed();
    }
}
