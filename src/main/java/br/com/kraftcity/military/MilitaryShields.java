package br.com.kraftcity.military;

import br.com.kraftcity.KraftCity;
import br.com.kraftcity.core.RegistryKeys;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShieldItem;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class MilitaryShields {
    public static final String PASSIVE_SHIELD = "passiveshield";
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(KraftCity.MOD_ID);
    public static final DeferredItem<ShieldItem> STONE = shield("stone", 420, Items.COBBLESTONE);
    public static final DeferredItem<ShieldItem> IRON = shield("iron", 504, Items.IRON_INGOT);
    public static final DeferredItem<ShieldItem> GOLD = shield("gold", 378, Items.GOLD_INGOT);
    public static final DeferredItem<ShieldItem> EMERALD = shield("emerald", 630, Items.EMERALD);
    public static final DeferredItem<ShieldItem> DIAMOND = shield("diamond", 756, Items.DIAMOND);
    public static final DeferredItem<ShieldItem> NETHERITE = shield("netherite", 1008, Items.NETHERITE_INGOT);

    private MilitaryShields() {}

    private static DeferredItem<ShieldItem> shield(String material, int durability, Item repair) {
        var id = material + "_shield";
        return ITEMS.register(id, () -> {
            var properties = new Item.Properties().setId(RegistryKeys.key(ITEMS, id))
                    .durability(durability).repairable(repair).equippableUnswappable(EquipmentSlot.OFFHAND)
                    .component(DataComponents.BLOCKS_ATTACKS, Items.SHIELD.components().get(DataComponents.BLOCKS_ATTACKS))
                    .component(DataComponents.BREAK_SOUND, Items.SHIELD.components().get(DataComponents.BREAK_SOUND));
            if (repair == Items.NETHERITE_INGOT) properties.fireResistant();
            return new ShieldItem(properties);
        });
    }

    public static void addCreative(CreativeModeTab.Output output) {
        if (ModList.get().isLoaded(PASSIVE_SHIELD)) return;
        output.accept(Items.SHIELD);
        for (var tier : List.of(STONE, IRON, GOLD, EMERALD, DIAMOND, NETHERITE)) output.accept(tier.get());
    }
}
