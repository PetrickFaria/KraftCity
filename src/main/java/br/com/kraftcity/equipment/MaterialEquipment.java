package br.com.kraftcity.equipment;

import br.com.kraftcity.KraftCity;
import br.com.kraftcity.industry.IndustrialTools;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class MaterialEquipment {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, KraftCity.MOD_ID);
    private static final int STONE_BOW_DURABILITY = 512;

    public static final RegistryObject<MaterialBow> STONE_BOW =
        bow("stone", STONE_BOW_DURABILITY, 6, .05, () -> Ingredient.of(ItemTags.STONE_TOOL_MATERIALS), false);
    public static final RegistryObject<MaterialBow> IRON_BOW =
        bow("iron", 640, 10, .12, () -> Ingredient.of(Items.IRON_INGOT), false);
    public static final RegistryObject<MaterialBow> GOLD_BOW =
        bow("gold", STONE_BOW_DURABILITY, 22, .17, () -> Ingredient.of(Items.GOLD_INGOT), false);
    public static final RegistryObject<MaterialBow> EMERALD_BOW =
        bow("emerald", 896, 18, .23, () -> Ingredient.of(Items.EMERALD), false);
    public static final RegistryObject<MaterialBow> DIAMOND_BOW =
        bow("diamond", 1152, 14, .29, () -> Ingredient.of(Items.DIAMOND), false);
    public static final RegistryObject<MaterialBow> NETHERITE_BOW =
        bow("netherite", 1536, 15, .36, () -> Ingredient.of(Items.NETHERITE_INGOT), true);
    public static final List<RegistryObject<MaterialBow>> BOWS =
        List.of(STONE_BOW, IRON_BOW, GOLD_BOW, EMERALD_BOW, DIAMOND_BOW, NETHERITE_BOW);

    public static final List<RegistryObject<ArmorItem>> WOOD_ARMOR = armorSet("wood", BasicArmorMaterial.WOOD);
    public static final List<RegistryObject<ArmorItem>> STONE_ARMOR = armorSet("stone", BasicArmorMaterial.STONE);
    public static final List<RegistryObject<ArmorItem>> EMERALD_ARMOR = armorSet("emerald", BasicArmorMaterial.EMERALD);

    private static RegistryObject<MaterialBow> bow(String material, int durability, int enchantability, double damage,
            Supplier<Ingredient> repair, boolean fireResistant) {
        return ITEMS.register(material + "_bow", () -> {
            var properties = new Item.Properties().tab(IndustrialTools.TAB).durability(durability);
            if (fireResistant) properties.fireResistant();
            return new MaterialBow(properties, repair, enchantability, damage);
        });
    }

    private static List<RegistryObject<ArmorItem>> armorSet(String id, BasicArmorMaterial material) {
        return List.of(armor(id + "_helmet", material, EquipmentSlot.HEAD),
            armor(id + "_chestplate", material, EquipmentSlot.CHEST),
            armor(id + "_leggings", material, EquipmentSlot.LEGS),
            armor(id + "_boots", material, EquipmentSlot.FEET));
    }

    private static RegistryObject<ArmorItem> armor(String id, BasicArmorMaterial material, EquipmentSlot slot) {
        return ITEMS.register(id, () -> new ArmorItem(material, slot, new Item.Properties().tab(IndustrialTools.TAB)));
    }

    public static List<Item> bows() {
        return List.of(Items.BOW, STONE_BOW.get(), IRON_BOW.get(), GOLD_BOW.get(),
            EMERALD_BOW.get(), DIAMOND_BOW.get(), NETHERITE_BOW.get());
    }

    public static void register(BusGroup bus) {
        ITEMS.register(bus);
    }

    private MaterialEquipment() {}
}
