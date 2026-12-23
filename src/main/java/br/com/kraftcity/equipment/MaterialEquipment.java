package br.com.kraftcity.equipment;

import br.com.kraftcity.KraftCity;
import java.util.List;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.neoforge.registries.DeferredHolder;

public final class MaterialEquipment {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(net.minecraft.core.registries.Registries.ITEM, KraftCity.MOD_ID);
    private static final int STONE_BOW_DURABILITY = 512;

    public static final DeferredHolder<Item, MaterialBow> STONE_BOW =
        bow("stone", STONE_BOW_DURABILITY, 6, .05, ItemTags.STONE_TOOL_MATERIALS, false);
    public static final DeferredHolder<Item, MaterialBow> IRON_BOW =
        bow("iron", 640, 10, .12, ItemTags.IRON_TOOL_MATERIALS, false);
    public static final DeferredHolder<Item, MaterialBow> GOLD_BOW =
        bow("gold", STONE_BOW_DURABILITY, 22, .17, ItemTags.GOLD_TOOL_MATERIALS, false);
    public static final DeferredHolder<Item, MaterialBow> EMERALD_BOW =
        bow("emerald", 896, 18, .23, BasicArmorMaterial.EMERALD_REPAIR, false);
    public static final DeferredHolder<Item, MaterialBow> DIAMOND_BOW =
        bow("diamond", 1152, 14, .29, ItemTags.DIAMOND_TOOL_MATERIALS, false);
    public static final DeferredHolder<Item, MaterialBow> NETHERITE_BOW =
        bow("netherite", 1536, 15, .36, ItemTags.NETHERITE_TOOL_MATERIALS, true);
    public static final List<DeferredHolder<Item, MaterialBow>> BOWS =
        List.of(STONE_BOW, IRON_BOW, GOLD_BOW, EMERALD_BOW, DIAMOND_BOW, NETHERITE_BOW);

    public static final List<DeferredHolder<Item, Item>> WOOD_ARMOR = armorSet("wood", BasicArmorMaterial.WOOD);
    public static final List<DeferredHolder<Item, Item>> STONE_ARMOR = armorSet("stone", BasicArmorMaterial.STONE);
    public static final List<DeferredHolder<Item, Item>> EMERALD_ARMOR = armorSet("emerald", BasicArmorMaterial.EMERALD);

    private static DeferredHolder<Item, MaterialBow> bow(String material, int durability, int enchantability, double damage,
            TagKey<Item> repair, boolean fireResistant) {
        String id = material + "_bow";
        return ITEMS.register(id, () -> {
            var properties = new Item.Properties().setId(br.com.kraftcity.core.RegistryKeys.key(ITEMS, id)).durability(durability).repairable(repair).enchantable(enchantability);
            if (fireResistant) properties.fireResistant();
            return new MaterialBow(properties, damage);
        });
    }

    private static List<DeferredHolder<Item, Item>> armorSet(String id, ArmorMaterial material) {
        return List.of(armor(id + "_helmet", material, ArmorType.HELMET),
            armor(id + "_chestplate", material, ArmorType.CHESTPLATE),
            armor(id + "_leggings", material, ArmorType.LEGGINGS),
            armor(id + "_boots", material, ArmorType.BOOTS));
    }

    private static DeferredHolder<Item, Item> armor(String id, ArmorMaterial material, ArmorType type) {
        return ITEMS.register(id, () -> new Item(new Item.Properties().setId(br.com.kraftcity.core.RegistryKeys.key(ITEMS, id)).humanoidArmor(material, type)));
    }

    public static List<Item> bows() {
        return List.of(Items.BOW, STONE_BOW.get(), IRON_BOW.get(), GOLD_BOW.get(),
            EMERALD_BOW.get(), DIAMOND_BOW.get(), NETHERITE_BOW.get());
    }

    public static void register(IEventBus bus) {
        ITEMS.register(bus);
    }

    private MaterialEquipment() {}
}
