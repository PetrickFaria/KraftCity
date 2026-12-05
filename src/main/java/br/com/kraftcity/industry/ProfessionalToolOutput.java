package br.com.kraftcity.industry;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

public final class ProfessionalToolOutput {
    public static int cropYield(ItemStack hoe, RandomSource random) {
        int maximum = switch (IndustrialTools.tier(hoe)) {
            case 1 -> 2;
            case 2 -> 3;
            case 3 -> 4;
            case 4 -> 5;
            case 5 -> 7;
            default -> 1;
        };
        return maximum == 1 ? 1 : 1 + random.nextInt(maximum);
    }

    public static int goldMultiplier(ItemStack tool, RandomSource random) {
        return capacityMultiplier(tool) == 2 && rollGoldBonus(random) ? 2 : 1;
    }

    static boolean rollGoldBonus(RandomSource random) {
        return random.nextInt(10) == 0;
    }

    static int capacityMultiplier(ItemStack tool) {
        return IndustrialTools.tier(tool) == 2 ? 2 : 1;
    }

    static List<ItemStack> multiplied(List<ItemStack> drops, Predicate<ItemStack> resource, int multiplier) {
        if (multiplier == 1) return drops;
        var result = new ArrayList<>(drops);
        for (var stack : drops) {
            if (!stack.isEmpty() && resource.test(stack)) result.add(stack.copy());
        }
        return result;
    }

    private ProfessionalToolOutput() {}
}
