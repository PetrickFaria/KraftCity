package br.com.kraftcity.military;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

final class MilitaryMending {
    private MilitaryMending() {}

    /** As with a vanilla experience orb, damaged equipped items spend XP before progression. */
    static long repair(ServerLevel level, LivingEntity soldier, long milliXp) {
        int available = (int) Math.min(Integer.MAX_VALUE, milliXp / 1000);
        int remaining = available;
        while (remaining > 0) {
            var equipped = EnchantmentHelper.getRandomItemWith(
                    EnchantmentEffectComponents.REPAIR_WITH_XP, soldier, ItemStack::isDamaged);
            if (equipped.isEmpty()) break;
            var stack = equipped.orElseThrow().itemStack();
            int repair = EnchantmentHelper.modifyDurabilityToRepairFromXp(
                    level, stack, (int) (remaining * stack.getXpRepairRatio()));
            if (repair <= 0) break;
            int repaired = Math.min(repair, stack.getDamageValue());
            stack.setDamageValue(stack.getDamageValue() - repaired);
            remaining -= (int) ((long) repaired * remaining / repair);
        }
        return milliXp - (available - remaining) * 1000L;
    }
}
