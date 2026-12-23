package br.com.kraftcity.test;

import br.com.kraftcity.compat.BlockInteraction;
import br.com.kraftcity.compat.WorkerActor;
import br.com.kraftcity.persistence.KraftSavedData;
import br.com.kraftcity.persistence.ItemMetadata;
import br.com.kraftcity.persistence.ItemStackNbt;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.item.Items;
import com.mojang.authlib.GameProfile;
import java.nio.file.Files;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock;
import br.com.kraftcity.test.GameTest;

public final class PortPersistenceGameTests {
    private PortPersistenceGameTests() {}

    @GameTest(structure = "residenciasaldeoes:empty", maxTicks = 120, environment = "residenciasaldeoes:batch/port-persistence")
    public static void migratesLegacyChestBinding(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(BlockPos.ZERO);
        var chest = net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState();
        var original = new CompoundTag();
        original.putString("id", "minecraft:chest");
        UUID binding = UUID.randomUUID();
        var oldData = new CompoundTag();
        oldData.store("KraftCityDiscardIdentity", net.minecraft.core.UUIDUtil.CODEC, binding);
        original.put("ForgeData", oldData);
        var tile = net.minecraft.world.level.block.entity.BlockEntity.loadStatic(pos, chest, original, level.registryAccess());
        var storage = br.com.kraftcity.persistence.KraftBlockMetadata.get(tile);
        if (!storage.read("KraftCityDiscardIdentity", net.minecraft.core.UUIDUtil.CODEC).filter(binding::equals).isPresent()) {
            throw new IllegalStateException("Legacy chest identity was lost");
        }
        var saved = tile.saveWithFullMetadata(level.registryAccess());
        var reloaded = net.minecraft.world.level.block.entity.BlockEntity.loadStatic(pos, chest, saved, level.registryAccess());
        var restored = br.com.kraftcity.persistence.KraftBlockMetadata.get(reloaded);
        if (!restored.read("KraftCityDiscardIdentity", net.minecraft.core.UUIDUtil.CODEC).filter(binding::equals).isPresent()) {
            throw new IllegalStateException("Chest identity was lost after saving");
        }
        helper.succeed();
    }

    @GameTest(structure = "residenciasaldeoes:empty", maxTicks = 120, environment = "residenciasaldeoes:batch/port-persistence")
    public static void migratesLegacyEntityMetadata(GameTestHelper helper) {
        var level = helper.getLevel();
        var legacy = new CompoundTag();
        var bond = UUID.randomUUID();
        legacy.store("KCApiaryBee", net.minecraft.core.UUIDUtil.CODEC, bond);
        legacy.putInt("KCApiaryHiveMinimum", 2400);
        var current = new CompoundTag();
        current.putInt("KCApiaryHiveMinimum", 600);
        var input = new CompoundTag();
        input.put("ForgeData", legacy);
        input.put("NeoForgeData", current);

        var bee = net.minecraft.world.entity.EntityType.BEE.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        var reporter = net.minecraft.util.ProblemReporter.DISCARDING;
        bee.load(net.minecraft.world.level.storage.TagValueInput.create(reporter, level.registryAccess(), input));
        var nativeData = bee.getPersistentData();
        helper.assertValueEqual(nativeData.read("KCApiaryBee", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(),
                bond, "Forge bee bond was preserved");
        helper.assertValueEqual(nativeData.getIntOr("KCApiaryHiveMinimum", 0), 600,
                "Current NeoForge value takes precedence");
        var stored = net.minecraft.world.level.block.entity.BeehiveBlockEntity.Occupant.of(bee).entityData().copyTagWithoutId();
        helper.assertTrue(stored.getCompound("NeoForgeData").orElseThrow().equals(nativeData)
                && !stored.contains("ForgeData"), "Nesting keeps the migrated bee metadata");
        helper.succeed();
    }

    private static final class AuditData extends SavedData {
        int amount;
    }

    @GameTest(structure = "residenciasaldeoes:empty", maxTicks = 120, environment = "residenciasaldeoes:batch/port-persistence")
    public static void migratesDamagedAndNamedStack(GameTestHelper helper) {
        var ops = helper.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE);
        var saved = new CompoundTag();
        saved.putString("id", "minecraft:iron_sword");
        saved.putByte("Count", (byte) 1);
        var custom = new CompoundTag();
        custom.putInt("Damage", 31);
        UUID paper = UUID.randomUUID();
        custom.store("KraftCityTestMarker", net.minecraft.core.UUIDUtil.CODEC, paper);
        custom.put("display", new CompoundTag());
        custom.getCompoundOrEmpty("display").putString("Name", "{\"text\":\"Diamante teste\"}");
        saved.put("tag", custom);
        var item = ItemStackNbt.read(ops, saved);
        for (int roundTrip = 0; roundTrip < 2; roundTrip++) {
            if (!item.is(Items.IRON_SWORD) || item.getCount() != 1 || item.getDamageValue() != 31
                    || !item.getHoverName().getString().equals("Diamante teste")
                    || !ItemMetadata.copy(item).read("KraftCityTestMarker", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(paper))
                throw new IllegalStateException("Legacy item payload did not survive");
            item = ItemStackNbt.read(ops, ItemStackNbt.write(ops, item));
        }
        if (!ItemStackNbt.read(ops, ItemStackNbt.write(ops, net.minecraft.world.item.ItemStack.EMPTY)).isEmpty())
            throw new IllegalStateException("Empty stack changed");
        helper.succeed();
    }

    @GameTest(structure = "residenciasaldeoes:empty", maxTicks = 120, environment = "residenciasaldeoes:batch/port-persistence")
    public static void workerActorKeepsForgeProtection(GameTestHelper helper) {
        var level = helper.getLevel();
        var profile = new GameProfile(UUID.randomUUID(), "KCWorker");
        var actor = WorkerActor.get(level, profile);
        if (actor != WorkerActor.get(level, profile) || level.getEntity(actor.getUUID()) != null)
            throw new IllegalStateException("Actor must be reusable and absent from the world entity list");
        var pos = helper.absolutePos(BlockPos.ZERO);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        if (!BlockInteraction.canUseBlock(actor, InteractionHand.MAIN_HAND, pos, hit))
            throw new IllegalStateException("An ordinary interaction was denied");
        var listener = br.com.kraftcity.test.ForgeFixtures.veto(RightClickBlock.class, event -> event.getEntity() == actor);
        try {
            if (BlockInteraction.canUseBlock(actor, InteractionHand.MAIN_HAND, pos, hit))
                throw new IllegalStateException("Forge cancellation was ignored");
        } finally {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(listener);
        }
        helper.succeed();
    }

    @GameTest(structure = "residenciasaldeoes:empty", maxTicks = 120, environment = "residenciasaldeoes:batch/port-persistence")
    public static void movesLegacyRecordWithoutDeletingOriginal(GameTestHelper helper) {
        try {
            verifyLegacyRecordMigration(helper);
        } catch (java.io.IOException error) {
            throw new IllegalStateException("Could not verify the legacy data files", error);
        }
    }

    private static void verifyLegacyRecordMigration(GameTestHelper helper) throws java.io.IOException {
        var level = helper.getLevel();
        var id = "port_verify_" + UUID.randomUUID().toString().replace('-', '_');
        var type = KraftSavedData.type(id, AuditData::new, data -> {
            var audit = new AuditData();
            audit.amount = data.getIntOr("amount", 0);
            return audit;
        }, (data, tag) -> { tag.putInt("amount", data.amount); return tag; });
        var root = level.getServer().getWorldPath(LevelResource.ROOT);
        var oldFile = root.resolve("data").resolve(id + ".dat");
        Files.createDirectories(oldFile.getParent());
        var old = new CompoundTag();
        var contents = new CompoundTag();
        contents.putInt("amount", 73);
        old.put("data", contents);
        NbtIo.writeCompressed(old, oldFile);
        var migrated = KraftSavedData.get(level, type);
        if (migrated.amount != 73) throw new IllegalStateException("Missing legacy amount");
        level.getDataStorage().saveAndJoin();
        var newFile = DimensionType.getStorageFolder(level.dimension(), root).resolve("data").resolve(type.id() + ".dat");
        if (!Files.isRegularFile(oldFile) || !Files.isRegularFile(newFile)) throw new IllegalStateException("Missing data file");
        var saved = NbtIo.readCompressed(newFile, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
        if (saved.getCompoundOrEmpty("data").getIntOr("amount", 0) != 73) throw new IllegalStateException("Amount was not saved");
        helper.succeed();
    }
}
