package br.com.kraftcity.test;

import br.com.kraftcity.KraftCity;
import br.com.kraftcity.core.CityModule;
import br.com.kraftcity.workforce.*;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import br.com.kraftcity.test.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.core.registries.BuiltInRegistries;

public final class FoundationGameTests {
    private static void check(boolean condition, String message) {
        if (!condition) throw new net.minecraft.gametest.framework.GameTestAssertException(net.minecraft.network.chat.Component.literal(message), 0);
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=40, environment="residenciasaldeoes:batch/residential_dimensions")
    public static void residential_dimensions_capacity_and_legacy_links(GameTestHelper h) {
        var level = h.getLevel();
        var origin = h.absolutePos(new BlockPos(8, 2, 8));
        level.setBlockAndUpdate(origin, ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
        var anchor = (br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity) level.getBlockEntity(origin);
        var data = ResidenceData.get(level);
        var home = data.home(level, origin);
        check(anchor.setHeight(25) && home.size == 3, "Height changed the horizontal size");
        check(home.contains(origin.above(25)) && !home.contains(origin.above(26))
                && !home.contains(origin) && !home.contains(origin.east(2).above()), "Incorrect 3×3×25 bounds");
        check(!anchor.setHeight(26) && !anchor.setHeight(2), "Accepted invalid height");
        var residents = new ArrayList<net.minecraft.world.entity.npc.villager.Villager>();
        for (int index = 0; index <= 7; index++) {
            var villager = net.minecraft.world.entity.EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            villager.setNoAi(true);
            villager.setPos(origin.getX() + .5, origin.getY() + 1, origin.getZ() + .5);
            level.addFreshEntity(villager);
            residents.add(villager);
        }
        for (int capacity = 1; capacity <= 7; capacity++) {
            int width = 2 * capacity + 1;
            check(anchor.setSize(width) && anchor.getCapacity() == capacity && anchor.getHeight() == 25,
                    "Capacity or independent height at width " + width);
            check(data.link(level, origin, residents.get(capacity - 1)).equals("ok"), "Available vacancy rejected");
            check(data.link(level, origin, residents.get(capacity)).equals("full"), "Link exceeded capacity");
        }
        var bounds = home.bounds();
        check(bounds.getXsize() == 15 && bounds.getYsize() == 25 && bounds.getZsize() == 15
                && home.contains(origin.offset(-7, 25, 7)), "Incorrect 15×15×25 geometry");
        var bed = origin.offset(7, 24, 7);
        var bedState = br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).defaultBlockState()
                .setValue(net.minecraft.world.level.block.BedBlock.FACING, net.minecraft.core.Direction.EAST);
        level.setBlockAndUpdate(bed.west(), bedState);
        level.setBlockAndUpdate(bed, bedState.setValue(net.minecraft.world.level.block.BedBlock.PART,
                net.minecraft.world.level.block.state.properties.BedPart.HEAD));
        var first = residents.get(0).getUUID();
        check(br.com.residenciasaldeoes.menu.AnchorMenu.countResources(level, home)[0] == 1, "Upper bed missed");
        check(data.reserveBed(first, level.dimension(), origin, bed), "Upper bed could not be reserved");
        data.setResidentHunger(first, 6);
        check(!anchor.setSize(5) && home.size == 15 && data.bedClaim(first).bed().equals(bed), "Rejected shrink changed data");
        var saved = data.save(new CompoundTag());
        var restored = ResidenceData.load(saved);
        check(restored.owner(first).size == 15 && restored.owner(first).height() == 25
                && restored.residentHunger(first) == 6 && restored.bedClaim(first).bed().equals(bed), "Reopen lost data");
        var legacy = saved.getListOrEmpty("homes").stream()
                .map(CompoundTag.class::cast).filter(tag -> tag.getLongOr("pos", 0L) == origin.asLong()).findFirst().orElseThrow();
        legacy.putInt("size", 11);
        legacy.remove("height");
        restored = ResidenceData.load(saved);
        var migrated = restored.owner(first);
        check(migrated.size == 11 && migrated.height() == 11 && migrated.residents.size() == 7
                && restored.bedClaim(first).bed().equals(bed) && restored.residentHunger(first) == 6,
                "Legacy dimensions, links, bed or satiety were lost");
        check(restored.link(level, origin, residents.get(7)).equals("full"), "Legacy overcrowding allowed a new resident");
        check(anchor.setHeight(3) && home.size == 15 && home.residents.size() == 7
                && br.com.residenciasaldeoes.menu.AnchorMenu.countResources(level, home)[0] == 0,
                "Minimum height still includes upper beds or changed capacity");
        for (var resident : residents) resident.discard();
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=40, environment="residenciasaldeoes:batch/default")
    public static void residential_place_remove_releases_links_beds_and_saved_home(GameTestHelper h) {
        BlockPos local = new BlockPos(6, 2, 6);
        BlockPos absolute = h.absolutePos(local);
        h.setBlock(local, ResidenciasDosAldeoes.ANCHOR.get());
        check(h.getLevel().getBlockEntity(absolute) instanceof br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity,
                "Placed residential block has no block entity");
        var data = ResidenceData.get(h.getLevel());
        var home = data.home(h.getLevel(), absolute);
        int[] sizes = {3, 5, 7, 9, 11, 13, 15};
        int[] capacities = {1, 2, 3, 4, 5, 6, 7};
        for (int i = 0; i < sizes.length; i++) {
            check(data.setSize(home, sizes[i]) && data.size(home) == sizes[i]
                    && data.capacity(home) == capacities[i], "Residential size/capacity changed");
        }
        check(!data.setSize(home, 4) && data.size(home) == 15, "Unsupported size accepted");
        var resident = h.spawn(net.minecraft.world.entity.EntityType.VILLAGER, new BlockPos(5, 2, 6));
        check(data.link(h.getLevel(), absolute, resident).equals("ok"), "Resident link failed");
        var second = h.spawn(net.minecraft.world.entity.EntityType.VILLAGER, new BlockPos(7, 2, 6));
        check(data.link(h.getLevel(), absolute, second).equals("ok"), "Second link failed");
        check(!data.setSize(home, 3) && data.size(home) == 15, "Overcrowded shrink accepted");
        BlockPos bed = absolute.offset(1, 0, 0);
        check(data.reserveBed(resident.getUUID(), h.getLevel().dimension(), absolute, bed), "Bed reservation failed");
        h.getLevel().removeBlock(absolute, false);
        check(data.owner(resident.getUUID()) == null && data.bedClaim(resident.getUUID()) == null
                && data.bedOwner(h.getLevel().dimension(), bed) == null, "Removal left a link or bed reservation");
        check(data.homes().stream().noneMatch(saved -> saved.pos.equals(absolute)
                && saved.dimension.equals(h.getLevel().dimension())), "Removed anchor left a ghost home");
        resident.discard();
        second.discard();
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=40, environment="residenciasaldeoes:batch/default")
    public static void workforce_round_trip_preserves_unknown_profession_dimensions_and_inventory(GameTestHelper h) {
        UUID id = UUID.randomUUID();
        var profession = Identifier.fromNamespaceAndPath("future_module", "profession");
        var post = new Workstation(CityModule.INDUSTRIAL.id(), Level.NETHER, new BlockPos(-9, 42, 7));
        var area = new WorkArea(Level.OVERWORLD, new BlockPos(-20, -64, -8), new BlockPos(4, 30, 12));
        WorkforceData data = new WorkforceData();
        data.put(new WorkerRecord(id, Optional.of(profession), 7, Optional.of(post), Optional.of(area),
                List.of(new ItemStack(Items.EMERALD, 12), ItemStack.EMPTY)));
        var loaded = WorkforceData.load(data.save(new CompoundTag())).worker(id).orElseThrow();
        check(loaded.profession().orElseThrow().equals(profession) && loaded.level() == 7, "Profession/level lost");
        check(loaded.workstation().orElseThrow().equals(post) && loaded.area().orElseThrow().equals(area), "Dimension/coordinates lost");
        check(loaded.inventory().size() == 2 && loaded.inventory().get(0).is(Items.EMERALD)
                && loaded.inventory().get(0).getCount() == 12 && loaded.inventory().get(1).isEmpty(), "Inventory slots lost");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=40, environment="residenciasaldeoes:batch/default")
    public static void worker_snapshots_cannot_mutate_saved_inventory(GameTestHelper h) {
        ItemStack input = new ItemStack(Items.EMERALD, 8);
        List<ItemStack> inventory = new ArrayList<>(List.of(input));
        var worker = new WorkerRecord(UUID.randomUUID(), Optional.empty(), 0, Optional.empty(), Optional.empty(), inventory);
        input.setCount(1);
        inventory.clear();
        worker.inventory().get(0).setCount(2);
        check(worker.inventory().get(0).getCount() == 8, "Inventory aliased outside the snapshot");
        WorkforceData data = new WorkforceData();
        data.put(worker);
        check(data.isDirty(), "Mutation must mark SavedData dirty");
        var loaded = WorkforceData.load(data.save(new CompoundTag()));
        var restored = loaded.worker(worker.id()).orElseThrow();
        check(restored.profession().isEmpty() && restored.workstation().isEmpty() && restored.area().isEmpty(), "Unassigned fields changed");
        check(loaded.remove(worker.id()) && !loaded.remove(worker.id()) && loaded.workers().isEmpty(), "Removal failed");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=40, environment="residenciasaldeoes:batch/default")
    public static void workforce_storage_is_shared_across_dimensions_and_separate_from_residences(GameTestHelper h) {
        var data = WorkforceData.get(h.getLevel());
        var nether = h.getLevel().getServer().getLevel(Level.NETHER);
        check(nether != null && data == WorkforceData.get(nether), "Workforce split across dimensions");
        CompoundTag residential = ResidenceData.get(h.getLevel()).save(new CompoundTag()).copy();
        UUID id = UUID.randomUUID();
        data.put(new WorkerRecord(id, Optional.empty(), 0, Optional.empty(), Optional.empty(), List.of()));
        h.getLevel().getServer().overworld().getDataStorage().saveAndJoin();
        check(WorkforceData.load(data.save(new CompoundTag())).worker(id).isPresent(), "Worker not persisted");
        check(ResidenceData.get(h.getLevel()).save(new CompoundTag()).equals(residential), "Worker mutation touched residential data");
        data.remove(id);
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=40, environment="residenciasaldeoes:batch/default")
    public static void foundation_rejects_unknown_schema_duplicate_workers_and_invalid_bounds(GameTestHelper h) {
        boolean schemaRejected = false;
        CompoundTag future = new CompoundTag(); future.putInt("schema", 99);
        try { WorkforceData.load(future); } catch (IllegalArgumentException expected) { schemaRejected = true; }
        check(schemaRejected, "Unknown schema must not silently discard data");
        boolean boundsRejected = false;
        try { new WorkArea(Level.OVERWORLD, new BlockPos(2, 0, 0), BlockPos.ZERO); }
        catch (IllegalArgumentException expected) { boundsRejected = true; }
        check(boundsRejected, "Reversed area accepted");
        WorkforceData data = new WorkforceData();
        data.put(new WorkerRecord(UUID.randomUUID(), Optional.empty(), 0, Optional.empty(), Optional.empty(), List.of()));
        CompoundTag duplicate = data.save(new CompoundTag());
        var list = duplicate.getListOrEmpty("workers");
        list.add(list.getCompoundOrEmpty(0).copy());
        boolean duplicateRejected = false;
        try { WorkforceData.load(duplicate); } catch (IllegalArgumentException expected) { duplicateRejected = true; }
        check(duplicateRejected, "Duplicate UUID silently overwritten");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=40, environment="residenciasaldeoes:batch/default")
    public static void kraftcity_exposes_existing_items_without_registering_placeholder_blocks(GameTestHelper h) {
        check(net.neoforged.fml.ModList.get().getModContainerById(KraftCity.MOD_ID).orElseThrow()
                .getModInfo().getDisplayName().equals("KraftCity"), "Public mod name did not change");
        check(CityModule.values().length == 5 && java.util.Arrays.stream(CityModule.values())
                .filter(CityModule::implemented).count() == 5 && CityModule.RESIDENTIAL.implemented() && CityModule.MILITARY.implemented() && CityModule.BUILDER.implemented(), "Premature module activation");
        KraftCity.CREATIVE_TAB.get().buildContents(new net.minecraft.world.item.CreativeModeTab.ItemDisplayParameters(
            h.getLevel().enabledFeatures(), true, h.getLevel().registryAccess()));
        var items = List.copyOf(KraftCity.CREATIVE_TAB.get().getDisplayItems());
        var shields = List.of(net.minecraft.world.item.Items.SHIELD,
                br.com.kraftcity.military.MilitaryShields.STONE.get(), br.com.kraftcity.military.MilitaryShields.IRON.get(),
                br.com.kraftcity.military.MilitaryShields.GOLD.get(), br.com.kraftcity.military.MilitaryShields.EMERALD.get(),
                br.com.kraftcity.military.MilitaryShields.DIAMOND.get(), br.com.kraftcity.military.MilitaryShields.NETHERITE.get());
        boolean stockShields = !net.neoforged.fml.ModList.get().isLoaded(br.com.kraftcity.military.MilitaryShields.PASSIVE_SHIELD);
        check(items.size() == 14 + (stockShields ? shields.size() : 0)
                && items.getFirst().is(ResidenciasDosAldeoes.ANCHOR_ITEM.get()), "Creative items missing");
        for (var shield : shields) {
            check(items.stream().filter(stack -> stack.is(shield)).count() == (stockShields ? 1 : 0),
                    "Incorrect creative shield count for " + shield);
        }
        for (var bucket : List.of(br.com.kraftcity.aquarium.AquariumBuckets.SQUID,
                br.com.kraftcity.aquarium.AquariumBuckets.GLOW_SQUID, br.com.kraftcity.aquarium.AquariumBuckets.NAUTILUS)) {
            check(items.stream().filter(stack -> stack.is(bucket.get())).count() == 1,
                    "The aquatic bucket must appear once in the creative tab: " + bucket.getId());
        }
        check(BuiltInRegistries.BLOCK.getKey(ResidenciasDosAldeoes.ANCHOR.get())
                .equals(Identifier.fromNamespaceAndPath("residenciasaldeoes", "ancora_residencial")), "Residential ID changed");
        check(BuiltInRegistries.BLOCK.keySet().stream().noneMatch(id -> id.getNamespace().equals("kraftcity")), "Placeholder blocks registered");
        for (String recipe : List.of("ancora_residencial", "reinforced_door", "emerald_from_fragment")) {
            check(h.getLevel().getServer().getRecipeManager().byKey(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE, Identifier.fromNamespaceAndPath(KraftCity.MOD_ID, recipe))).isPresent(), "Recipe missing: " + recipe);
        }
        h.succeed();
    }
}
