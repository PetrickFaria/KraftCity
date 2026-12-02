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
        int produced;
        // These stacks are from the original loot roll and still await physical collection.
        final ArrayDeque<ItemStack> deferred = new ArrayDeque<>();

        int today(long currentShift) {
            return shift == currentShift ? produced : 0;
        }

        void credit(long currentShift, int count) {
            produced = today(currentShift) + count;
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

    static boolean canSlaughter(ServerLevel level, Villager worker) {
        var record = get(level).production.get(worker.getUUID());
        return record == null || record.deferred.isEmpty() && record.today(shift(level)) < LIMIT;
    }

    static boolean slaughter(ServerLevel level, EmploymentData.Station station, Villager worker, Animal animal) {
        if (SLAUGHTER.get() != null || !canSlaughter(level, worker)) return false;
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
        long shift = shift(action.level());
        for (var iterator = drops.iterator(); iterator.hasNext();) {
            ItemEntity drop = iterator.next();
            ItemStack stack = drop.getItem();
            var food = stack.getFoodProperties(action.worker());
            if (stack.isEmpty() || !(CommercialRecipes.rawMeat(stack) || food != null && food.isMeat())) continue;

            var record = ledger.production.computeIfAbsent(action.worker().getUUID(), key -> new Production());
            int admitted = Math.min(stack.getCount(), LIMIT - record.today(shift));
            record.credit(shift, admitted);
            if (admitted < stack.getCount()) {
                var deferred = stack.copy();
                deferred.shrink(admitted);
                record.deferred.add(deferred);
                if (admitted == 0) iterator.remove();
                else stack.setCount(admitted);
            }
            drop.getPersistentData().putUUID(FarmerLogistics.HARVEST_STATION, action.station().id);
            ledger.setDirty();
        }
    }

    static boolean releaseDeferred(ServerLevel level, EmploymentData.Station station, Villager worker) {
        var ledger = get(level);
        var record = ledger.production.get(worker.getUUID());
        if (record == null || record.deferred.isEmpty() || worker.isNoAi()
                || !IndustrialWork.area(level, station).contains(worker.position())) return false;
        long shift = shift(level);
        int remaining = LIMIT - record.today(shift);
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
        record.credit(shift, count);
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
            record.produced = Math.max(0, Math.min(LIMIT, saved.getInt("produced")));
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
            saved.putInt("produced", record.produced);
            var deferred = new ListTag();
            for (ItemStack stack : record.deferred) deferred.add(stack.save(new CompoundTag()));
            saved.put("deferred", deferred);
            workers.add(saved);
        });
        tag.put("workers", workers);
        return tag;
    }
}
