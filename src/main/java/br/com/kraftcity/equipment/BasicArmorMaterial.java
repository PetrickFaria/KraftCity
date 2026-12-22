package br.com.kraftcity.equipment;

import br.com.kraftcity.KraftCity;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAssets;

public final class BasicArmorMaterial {
    public static final TagKey<Item> EMERALD_REPAIR = TagKey.create(Registries.ITEM,
            Identifier.fromNamespaceAndPath(KraftCity.MOD_ID, "repairs_emerald"));

    public static final ArmorMaterial WOOD = create("wood", 4, 8, 1, 2, 2, 1, 0,
            SoundEvents.ARMOR_EQUIP_LEATHER, ItemTags.PLANKS);
    public static final ArmorMaterial STONE = create("stone", 9, 6, 1, 3, 4, 2, 0,
            SoundEvents.ARMOR_EQUIP_IRON, ItemTags.STONE_TOOL_MATERIALS);
    public static final ArmorMaterial EMERALD = create("emerald", 23, 18, 2, 5, 7, 3, 1,
            SoundEvents.ARMOR_EQUIP_IRON, EMERALD_REPAIR);

    private static ArmorMaterial create(String name, int durability, int enchantability,
            int feet, int legs, int chest, int head, float toughness, Holder<SoundEvent> sound, TagKey<Item> repair) {
        return new ArmorMaterial(durability,
                Map.of(ArmorType.BOOTS, feet, ArmorType.LEGGINGS, legs, ArmorType.CHESTPLATE, chest,
                        ArmorType.HELMET, head),
                enchantability, sound, toughness, 0, repair,
                ResourceKey.create(EquipmentAssets.ROOT_ID, Identifier.fromNamespaceAndPath(KraftCity.MOD_ID, name)));
    }

    private BasicArmorMaterial() {}
}
