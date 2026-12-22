package br.com.kraftcity.industry;

import br.com.kraftcity.persistence.ItemStackNbt;
import br.com.kraftcity.persistence.KraftSavedData;
import com.mojang.serialization.DynamicOps;
import br.com.kraftcity.employment.EmploymentData;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Returns physical items held back by the former butcher quotas in existing saves. */
final class ButcherDeferredDrops extends SavedData {
    private static final String LEGACY_DATA = "kraftcity_butcher_meat_quota";
    private static final SavedDataType<ButcherDeferredDrops> TYPE = KraftSavedData.registryType(
            LEGACY_DATA, ButcherDeferredDrops::new, ButcherDeferredDrops::load, ButcherDeferredDrops::save);
    private final Map<UUID, ArrayDeque<ItemStack>> waiting = new HashMap<>();

    static boolean release(ServerLevel level, EmploymentData.Station station, Villager worker) {
        var drops = KraftSavedData.get(level.getServer().overworld(), TYPE);
        var stacks = drops.waiting.get(worker.getUUID());
        if (stacks == null || worker.isNoAi()
                || !ProfessionalLoot.pickupFootprint(level, station).contains(worker.position())
                || !FarmerLogistics.roomForUnpredictableLoot(station)) return false;
        var drop = new ItemEntity(level, worker.getX(), worker.getY() + .15, worker.getZ(), stacks.getFirst().copy());
        drop.setDeltaMovement(0, 0, 0);
        drop.setDefaultPickUpDelay();
        drop.getPersistentData().store(FarmerLogistics.HARVEST_STATION, net.minecraft.core.UUIDUtil.CODEC, station.id);
        if (!level.addFreshEntity(drop)) return false;
        stacks.removeFirst();
        if (stacks.isEmpty()) drops.waiting.remove(worker.getUUID());
        drops.setDirty();
        return true;
    }

    static ButcherDeferredDrops load(CompoundTag tag) {
        return load(tag, ItemStackNbt.serverOps());
    }

    private static ButcherDeferredDrops load(CompoundTag tag, DynamicOps<Tag> ops) {
        var drops = new ButcherDeferredDrops();
        var workers = tag.getListOrEmpty("workers");
        for (int i = 0; i < workers.size(); i++) {
            var entry = workers.getCompoundOrEmpty(i);
            if (!entry.read("worker", net.minecraft.core.UUIDUtil.CODEC).isPresent()) continue;
            var stacks = new ArrayDeque<ItemStack>();
            for (var saved : entry.getListOrEmpty("deferred")) {
                var stack = ItemStackNbt.read(ops, (CompoundTag) saved);
                if (!stack.isEmpty()) stacks.add(stack);
            }
            if (!stacks.isEmpty()) drops.waiting.put(entry.read("worker", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(), stacks);
        }
        return drops;
    }

    public CompoundTag save(CompoundTag tag) {
        return save(tag, ItemStackNbt.serverOps());
    }

    private CompoundTag save(CompoundTag tag, DynamicOps<Tag> ops) {
        var workers = new ListTag();
        waiting.forEach((worker, stacks) -> {
            var entry = new CompoundTag();
            entry.store("worker", net.minecraft.core.UUIDUtil.CODEC, worker);
            var deferred = new ListTag();
            for (var stack : stacks) deferred.add(ItemStackNbt.write(ops, stack));
            entry.put("deferred", deferred);
            workers.add(entry);
        });
        tag.put("workers", workers);
        return tag;
    }
}
