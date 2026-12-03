package br.com.kraftcity.industry;

import br.com.kraftcity.commerce.BakerShift;
import br.com.kraftcity.commerce.CommercialRecipes;
import br.com.kraftcity.employment.EmploymentData;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

public final class ButcherMeatQuota extends SavedData {
    public static final int LIMIT = 5;
    private static final String NAME = "kraftcity_butcher_meat_quota";
    private static final ThreadLocal<Slaughter> SLAUGHTER = new ThreadLocal<>();

    private static final class Production {
        long shift = Long.MIN_VALUE;
        int collected;
        // These stacks are from the original loot roll and still await physical collection.
        final ArrayDeque<ItemStack> deferred = new ArrayDeque<>();

        int today(long currentShift) {
            return shift == currentShift ? collected : 0;
        }

        void credit(long currentShift, int count) {
            collected = today(currentShift) + count;
            shift = currentShift;
        }
    }

    private record Slaughter(ServerLevel level, EmploymentData.Station station, Villager worker, Animal animal) {}
    private final Map<UUID, Production> production = new HashMap<>();

    private static ButcherMeatQuota get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(ButcherMeatQuota::load, ButcherMeatQuota::new, NAME);
    }

    private static long shift(ServerLevel level) {
        return BakerShift.observe(level.getServer().overworld());
    }

    public static int today(ServerLevel level, UUID worker) {
        var record = get(level).production.get(worker);
        return record == null ? 0 : record.today(shift(level));
    }

    static boolean canSlaughter(ServerLevel level, EmploymentData.Station station, Villager worker) {
        var record = get(level).production.get(worker.getUUID());
        return (record == null || record.deferred.isEmpty()) && roomForDrops(level, station, worker) > 0;
    }

    static boolean slaughter(ServerLevel level, EmploymentData.Station station, Villager worker, Animal animal) {
        if (SLAUGHTER.get() != null || !canSlaughter(level, station, worker)) return false;
        SLAUGHTER.set(new Slaughter(level, station, worker, animal));
        try {
            return animal.hurt(DamageSource.mobAttack(worker),
                animal.getHealth() + animal.getAbsorptionAmount()) && !animal.isAlive();
        } finally {
            SLAUGHTER.remove();
        }
    }

    /** Runs after Forge listeners finish editing the drops and before Minecraft spawns them. */
    public static void accountDrops(LivingEntity victim, DamageSource source, Collection<ItemEntity> drops) {
        Slaughter action = SLAUGHTER.get();
        if (action == null || victim != action.animal() || source.getEntity() != action.worker()) return;
        var ledger = get(action.level());
        int room = roomForDrops(action.level(), action.station(), action.worker());
        for (var iterator = drops.iterator(); iterator.hasNext();) {
            ItemEntity drop = iterator.next();
            ItemStack stack = drop.getItem();
            if (!meat(stack, action.worker(), true)) continue;

            int admitted = Math.min(stack.getCount(), room);
            room -= admitted;
            if (admitted < stack.getCount()) {
                var deferred = stack.copy();
                deferred.shrink(admitted);
                var record = ledger.production.computeIfAbsent(action.worker().getUUID(), key -> new Production());
                record.deferred.add(deferred);
                if (admitted == 0) iterator.remove();
                else stack.setCount(admitted);
                ledger.setDirty();
            }
            drop.getPersistentData().putUUID(FarmerLogistics.HARVEST_STATION, action.station().id);
        }
    }

    private static boolean meat(ItemStack stack, Villager worker, boolean professionalDrop) {
        if (stack.isEmpty()) return false;
        if (CommercialRecipes.rawMeat(stack)) return true;
        var food = professionalDrop ? stack.getFoodProperties(worker) : null;
        return food != null && food.isMeat();
    }

    private static boolean quotaApplies(EmploymentData.Station station, Villager worker, ItemEntity item) {
        return meat(item.getItem(), worker, station.id.equals(FarmerLogistics.harvestStation(item)));
    }

    static int pickupCount(ServerLevel level, EmploymentData.Station station, Villager worker, ItemEntity item) {
        int count = item.getItem().getCount();
        return quotaApplies(station, worker, item) ? Math.min(count, LIMIT - today(level, worker.getUUID())) : count;
    }

    static void recordPickup(ServerLevel level, EmploymentData.Station station, Villager worker, ItemEntity item, int count) {
        if (!quotaApplies(station, worker, item)) return;
        var ledger = get(level);
        var record = ledger.production.computeIfAbsent(worker.getUUID(), key -> new Production());
        record.credit(shift(level), count);
        ledger.setDirty();
    }

    private static int roomForDrops(ServerLevel level, EmploymentData.Station station, Villager worker) {
        int room = LIMIT - today(level, worker.getUUID());
        if (room <= 0) return 0;
        // Meat already on the ground reserves a place for collection without advancing the displayed total.
        for (var drop : level.getEntitiesOfClass(ItemEntity.class, IndustrialWork.area(level, station),
                item -> item.isAlive() && station.id.equals(FarmerLogistics.harvestStation(item))
                    && meat(item.getItem(), worker, true))) {
            room -= drop.getItem().getCount();
            if (room <= 0) return 0;
        }
        return room;
    }

    static boolean releaseDeferred(ServerLevel level, EmploymentData.Station station, Villager worker) {
        var ledger = get(level);
        var record = ledger.production.get(worker.getUUID());
        if (record == null || record.deferred.isEmpty() || worker.isNoAi()
                || !IndustrialWork.area(level, station).contains(worker.position())) return false;
        int remaining = roomForDrops(level, station, worker);
        if (remaining <= 0 || !FarmerLogistics.roomForUnpredictableLoot(station)) return false;
        ItemStack held = record.deferred.getFirst();
        int count = Math.min(held.getCount(), remaining);
        var portion = held.copy();
        portion.setCount(count);
        var drop = new ItemEntity(level, worker.getX(), worker.getY() + .15, worker.getZ(), portion);
        drop.setDeltaMovement(0, 0, 0);
        drop.setDefaultPickUpDelay();
        drop.getPersistentData().putUUID(FarmerLogistics.HARVEST_STATION, station.id);
        if (!level.addFreshEntity(drop)) return false;
        held.shrink(count);
        if (held.isEmpty()) record.deferred.removeFirst();
        ledger.setDirty();
        return true;
    }

    private static ButcherMeatQuota load(CompoundTag tag) {
        var ledger = new ButcherMeatQuota();
        for (Tag entry : tag.getList("workers", Tag.TAG_COMPOUND)) {
            var saved = (CompoundTag) entry;
            if (!saved.hasUUID("worker")) continue;
            var record = new Production();
            record.shift = saved.getLong("shift");
            // 1.1.56 saved admissions under produced. Preserve the existing day's cap during migration.
            int count = saved.getInt(saved.contains("collected", Tag.TAG_INT) ? "collected" : "produced");
            record.collected = Math.max(0, Math.min(LIMIT, count));
            for (Tag item : saved.getList("deferred", Tag.TAG_COMPOUND)) {
                var stack = ItemStack.of((CompoundTag) item);
                if (!stack.isEmpty()) record.deferred.add(stack);
            }
            ledger.production.put(saved.getUUID("worker"), record);
        }
        return ledger;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        var workers = new ListTag();
        production.forEach((worker, record) -> {
            var saved = new CompoundTag();
            saved.putUUID("worker", worker);
            saved.putLong("shift", record.shift);
            saved.putInt("collected", record.collected);
            var deferred = new ListTag();
            for (ItemStack stack : record.deferred) deferred.add(stack.save(new CompoundTag()));
            saved.put("deferred", deferred);
            workers.add(saved);
        });
        tag.put("workers", workers);
        return tag;
    }
}
