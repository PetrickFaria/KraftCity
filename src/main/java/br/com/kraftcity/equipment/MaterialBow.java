package br.com.kraftcity.equipment;

import java.util.function.Supplier;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;

public final class MaterialBow extends BowItem {
    private final Supplier<Ingredient> repairIngredient;
    private final int enchantability;
    private final double arrowDamageBonus;

    MaterialBow(Properties properties, Supplier<Ingredient> repairIngredient, int enchantability,
                double arrowDamageBonus) {
        super(properties);
        this.repairIngredient = repairIngredient;
        this.enchantability = enchantability;
        this.arrowDamageBonus = arrowDamageBonus;
    }

    @Override
    public boolean isValidRepairItem(ItemStack bow, ItemStack material) {
        return repairIngredient.get().test(material) || super.isValidRepairItem(bow, material);
    }

    @Override
    public int getEnchantmentValue() {
        return enchantability;
    }

    @Override
    public AbstractArrow customArrow(AbstractArrow arrow) {
        arrow.setBaseDamage(arrow.getBaseDamage() + arrowDamageBonus);
        return arrow;
    }
}
