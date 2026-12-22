package br.com.kraftcity.industry;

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

/** Returns physical items held back by the former butcher quotas in existing saves. */
final class ButcherDeferredDrops extends SavedData {
    private static final String LEGACY_DATA = "kraftcity_butcher_meat_quota";
    private final Map<UUID, ArrayDeque<ItemStack>> waiting = new HashMap<>();

    static boolean release(ServerLevel level, EmploymentData.Station station, Villager worker) {
        var drops = level.getServer().overworld().getDataStorage()
            .computeIfAbsent(ButcherDeferredDrops::load, ButcherDeferredDrops::new, LEGACY_DATA);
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
        var drops = new ButcherDeferredDrops();
        var workers = tag.getListOrEmpty("workers");
        for (int i = 0; i < workers.size(); i++) {
            var entry = workers.getCompound(i);
            if (!entry.hasUUID("worker")) continue;
            var stacks = new ArrayDeque<ItemStack>();
            for (var saved : entry.getList("deferred", Tag.TAG_COMPOUND)) {
                var stack = ItemStack.of((CompoundTag) saved);
                if (!stack.isEmpty()) stacks.add(stack);
            }
            if (!stacks.isEmpty()) drops.waiting.put(entry.getUUID("worker"), stacks);
        }
        return drops;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        var workers = new ListTag();
        waiting.forEach((worker, stacks) -> {
            var entry = new CompoundTag();
            entry.store("worker", net.minecraft.core.UUIDUtil.CODEC, worker);
            var deferred = new ListTag();
            for (var stack : stacks) deferred.add(stack.save(new CompoundTag()));
            entry.put("deferred", deferred);
            workers.add(entry);
        });
        tag.put("workers", workers);
        return tag;
    }
}
