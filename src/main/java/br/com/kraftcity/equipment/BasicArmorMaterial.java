package br.com.kraftcity.equipment;

import br.com.kraftcity.KraftCity;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;

public enum BasicArmorMaterial implements ArmorMaterial {
    WOOD("wood", 4, 8, 1, 2, 2, 1),
    STONE("stone", 9, 6, 1, 3, 4, 2),
    EMERALD("emerald", 23, 18, 2, 5, 7, 3);

    private final String name;
    private final int durabilityMultiplier;
    private final int enchantability;
    private final int[] defense;

    BasicArmorMaterial(String name, int durabilityMultiplier, int enchantability,
                       int feet, int legs, int chest, int head) {
        this.name = name;
        this.durabilityMultiplier = durabilityMultiplier;
        this.enchantability = enchantability;
        this.defense = new int[]{feet, legs, chest, head};
    }

    @Override
    public int getDurabilityForSlot(EquipmentSlot slot) {
        int base = switch (slot) {
            case FEET -> 13;
            case LEGS -> 15;
            case CHEST -> 16;
            case HEAD -> 11;
            default -> 0;
        };
        return durabilityMultiplier * base;
    }

    @Override
    public int getDefenseForSlot(EquipmentSlot slot) {
        return slot.getType() == EquipmentSlot.Type.ARMOR ? defense[slot.getIndex()] : 0;
    }

    @Override
    public int getEnchantmentValue() {
        return enchantability;
    }

    @Override
    public SoundEvent getEquipSound() {
        return this == WOOD ? SoundEvents.ARMOR_EQUIP_LEATHER : SoundEvents.ARMOR_EQUIP_IRON;
    }

    @Override
    public Ingredient getRepairIngredient() {
        if (this == EMERALD) return Ingredient.of(Items.EMERALD);
        return Ingredient.of(this == WOOD ? ItemTags.PLANKS : ItemTags.STONE_TOOL_MATERIALS);
    }

    @Override
    public String getName() {
        return KraftCity.MOD_ID + ":" + name;
    }

    @Override
    public float getToughness() {
        return this == EMERALD ? 1 : 0;
    }

    @Override
    public float getKnockbackResistance() {
        return 0;
    }
}
