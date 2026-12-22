package br.com.kraftcity.industry;

import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Work tools are made from a simulated stock, then committed as one operation. */
public final class WorkerTools {
    public enum Result { READY, WORKING, UNAVAILABLE }

    public enum Tool {
        AXE(Items.WOODEN_AXE, "PP PS  S "),
        PICKAXE(Items.WOODEN_PICKAXE, "PPP S  S "),
        HOE(Items.WOODEN_HOE, "PP  S  S "),
        SHOVEL(Items.WOODEN_SHOVEL, " P  S  S "),
        SWORD(Items.WOODEN_SWORD, " P  P  S "),
        ROD(Items.FISHING_ROD, "  S STS T");

        private final Item item;
        private final String pattern;

        Tool(Item item, String pattern) {
            this.item = item;
            this.pattern = pattern;
        }

        private int count(char symbol) {
            return (int) pattern.chars().filter(c -> c == symbol).count();
        }
    }

    private static final Predicate<ItemStack> PLANKS = stack -> stack.is(ItemTags.PLANKS);
    private static final Predicate<ItemStack> STICKS = stack -> stack.is(Items.STICK);
    private static final Predicate<ItemStack> STRING = stack -> stack.is(Items.STRING);

    private WorkerTools() {}

    static boolean usable(ItemStack stack) {
        return !stack.isEmpty()&&(!stack.isDamageableItem()||stack.getDamageValue()<stack.getMaxDamage());
    }

    public static Result obtain(ServerLevel level, EmploymentData.Station station, Villager worker,
            Tool tool, Predicate<ItemStack> compatible, String action) {
        return obtain(level, station, worker, station, EmploymentData.TOOL, tool, compatible, action);
    }

    public static Result obtain(ServerLevel level, EmploymentData.Station station, Villager worker,
            Container equipment, int equipmentSlot, Tool tool, Predicate<ItemStack> compatible, String action) {
        Predicate<ItemStack> usable = stack -> usable(stack)&&compatible.test(stack);
        var equipped = equipment.getItem(equipmentSlot);
        if (usable.test(equipped)) return Result.READY;
        if (!worker.getUUID().equals(station.worker) || !Employment.valid(level, station.worker))
            return Result.UNAVAILABLE;

        int spare = IndustrialWork.find(station, usable, 0, EmploymentData.COMMON);
        if (spare >= 0) {
            equipment.setItem(equipmentSlot, station.getItem(spare));
            EmploymentData.restoreStack(station, spare, equipped);
            return Result.READY;
        }
        var stock = WorkshopMaterials.snapshot(station);
        int missingThread = tool.count('T') - count(stock, STRING);
        if (missingThread > 0)
            return WorkshopMaterials.supply(level, station, worker, STRING, missingThread, action + "_thread")
                    ? Result.WORKING : Result.UNAVAILABLE;

        int neededPlanks = tool.count('P') + (count(stock, STICKS) < tool.count('S') ? 2 : 0);
        int neededLogs = Math.max(0, neededPlanks - count(stock, PLANKS) + 3) / 4;
        int toFetch = neededLogs - count(stock, stack -> !WorkshopMaterials.boards(level, stack).isEmpty());
        if (toFetch > 0) {
            if(WorkshopMaterials.supply(level, station, worker,
                    stack -> !WorkshopMaterials.boards(level, stack).isEmpty(), toFetch, action + "_wood"))
                return Result.WORKING;
            if(station.profession==br.com.kraftcity.employment.Profession.MINER&&tool==Tool.PICKAXE
                    &&MinerWork.stagePickaxeSupply(level,station,worker)){
                // Recover through the post if a distant face has no direct route to a supplier.
                return Result.WORKING;
            }
            return Result.UNAVAILABLE;
        }

        if (!IndustrialWork.allowed(level, station, worker, station.pos, null, action)
                || !worker.getUUID().equals(station.worker) || !Employment.valid(level, station.worker)
                || equipment.getItem(equipmentSlot) != equipped)
            return Result.UNAVAILABLE;
        stock = WorkshopMaterials.snapshot(station);
        var result = craft(level, stock, tool);
        if (result.isEmpty() || !usable.test(result) || !WorkshopMaterials.add(stock, equipped))
            return Result.UNAVAILABLE;
        WorkshopMaterials.commit(station, stock);
        equipment.setItem(equipmentSlot, result);
        return Result.READY;
    }

    private static ItemStack craft(ServerLevel level, SimpleContainer stock, Tool tool) {
        int needed = tool.count('P') + (count(stock, STICKS) < tool.count('S') ? 2 : 0);
        while (count(stock, PLANKS) < needed)
            if (!WorkshopMaterials.addBoards(level, stock)) return ItemStack.EMPTY;
        int missingSticks = tool.count('S') - count(stock, STICKS);
        if (missingSticks > 0) {
            var first = take(stock, PLANKS);
            var second = take(stock, PLANKS);
            var sticks = ButcherFence.craft(level, first, ItemStack.EMPTY, ItemStack.EMPTY, second);
            if (!sticks.is(Items.STICK) || sticks.getCount() != 4 || !WorkshopMaterials.add(stock, sticks))
                return ItemStack.EMPTY;
        }
        var grid = new ItemStack[9];
        for (int index = 0; index < grid.length; index++) {
            grid[index] = switch (tool.pattern.charAt(index)) {
                case 'P' -> take(stock, PLANKS);
                case 'S' -> take(stock, STICKS);
                case 'T' -> take(stock, STRING);
                default -> ItemStack.EMPTY;
            };
        }
        var result = ButcherFence.craft(level, grid);
        return result.is(tool.item) && result.getCount() == 1 ? result : ItemStack.EMPTY;
    }

    private static ItemStack take(SimpleContainer stock, Predicate<ItemStack> match) {
        for (int slot = 0; slot < stock.getContainerSize(); slot++)
            if (match.test(stock.getItem(slot))) return stock.removeItem(slot, 1);
        return ItemStack.EMPTY;
    }

    private static int count(SimpleContainer stock, Predicate<ItemStack> match) {
        int count = 0;
        for (int slot = 0; slot < stock.getContainerSize(); slot++)
            if (match.test(stock.getItem(slot))) count += stock.getItem(slot).getCount();
        return count;
    }
}
