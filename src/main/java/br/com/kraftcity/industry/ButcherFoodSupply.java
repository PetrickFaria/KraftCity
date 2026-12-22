package br.com.kraftcity.industry;

import br.com.kraftcity.commerce.BakerWork;
import br.com.kraftcity.commerce.SpecialtyWork;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import java.util.function.Predicate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;

final class ButcherFoodSupply {
    // The station keeps the withdrawn stack across saves until the worker reaches the post.
    static final String CARGO = "butcher_food_cargo";
    static final int RESERVE = 10;
    private static final int[] INPUTS = {EmploymentData.INPUT_B, EmploymentData.EQUIPMENT, EmploymentData.INPUT_A};

    private ButcherFoodSupply() {}

    static int reserveSlot(ItemStack stack) {
        for (int slot : INPUTS) if (matches(slot, stack)) return slot;
        return -1;
    }

    private static boolean matches(int slot, ItemStack stack) {
        return IndustrialWork.husbandryInput(Profession.BUTCHER, slot, stack);
    }

    private static int deficit(EmploymentData.Station station, int input) {
        int remaining = RESERVE;
        for (int slot = 0; slot < EmploymentData.PAYMENT; slot++) {
            var stack = station.getItem(slot);
            if (matches(input, stack)) remaining -= stack.getCount();
        }
        return remaining;
    }

    static boolean replenish(ServerLevel level, EmploymentData.Station station, Villager worker,
                             Predicate<ItemStack> desired, String action) {
        if (!cargo(station).isEmpty()) return false;
        for (int input : INPUTS) {
            int needed = deficit(station, input);
            if (needed > 0 && collect(level, station, worker,
                    stack -> matches(input, stack) && desired.test(stack), needed, action + ':' + input)) return true;
        }
        return false;
    }

    static boolean collectAlternative(ServerLevel level, EmploymentData.Station station, Villager worker,
                                      Predicate<ItemStack> desired, int needed, String action) {
        return cargo(station).isEmpty() && collect(level, station, worker,
            stack -> reserveSlot(stack) < 0 && desired.test(stack), needed, action);
    }

    private static boolean collect(ServerLevel level, EmploymentData.Station station, Villager worker,
                           Predicate<ItemStack> desired, int needed, String action) {
        return SpecialtyWork.collectIndustrialSupply(level, station, worker, desired, needed, action, (stack, commit) -> {
            var carried = cargo(station);
            if (!carried.isEmpty() && !ItemStack.isSameItemSameComponents(carried, stack)) return false;
            var combined = stack.copy();
            combined.grow(carried.getCount());
            if (!store(station, combined, false)) return false;
            if (commit) {
                station.industry.put(CARGO, br.com.kraftcity.persistence.ItemStackNbt.write(combined));
                station.setChanged();
            }
            return true;
        });
    }

    static boolean returnToPost(ServerLevel level, EmploymentData.Station station, Villager worker) {
        var cargo = cargo(station);
        if (cargo.isEmpty() || !store(station, cargo, false)) return false;
        int travel = BakerWork.withLongPathSearch(worker, () -> {
            int direct = FarmerLogistics.approachCell(level, worker, station.pos.above(), true);
            if (direct < 0 && ButcherFence.enterSupplyPen(level, station, worker)) return 0;
            return direct;
        });
        if (travel == 0 || travel < 0 && IndustrialWork.resumeAtPost(level, station, worker)) return true;
        if (!store(station, cargo, true)) return false;
        station.industry.remove(CARGO);
        station.setChanged();
        return true;
    }

    private static ItemStack cargo(EmploymentData.Station station) {
        return br.com.kraftcity.persistence.ItemStackNbt.read(station.industry.getCompoundOrEmpty(CARGO));
    }

    private static boolean store(EmploymentData.Station station, ItemStack stack, boolean commit) {
        int slot = reserveSlot(stack);
        int count = 0;
        var existing = slot < 0 ? ItemStack.EMPTY : station.getItem(slot);
        if (slot >= 0 && (existing.isEmpty() || ItemStack.isSameItemSameComponents(existing, stack))) {
            count = Math.min(stack.getCount(), stack.getMaxStackSize() - existing.getCount());
        }
        var remainder = stack.copy();
        remainder.shrink(count);
        if (!remainder.isEmpty() && !IndustrialWork.insert(station, remainder, commit)) return false;
        if (commit && count > 0) {
            var placed = stack.copy();
            placed.setCount(existing.getCount() + count);
            station.setItem(slot, placed);
        }
        return true;
    }
}
