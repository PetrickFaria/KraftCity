package br.com.kraftcity.industry;

import net.minecraft.core.registries.BuiltInRegistries;

import br.com.kraftcity.KraftCity;
import br.com.kraftcity.equipment.MaterialEquipment;
import java.util.*;
import net.minecraft.world.item.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.neoforged.neoforge.registries.*;
import net.neoforged.bus.api.IEventBus;

/** Tools by material, with vanilla shears and the original wooden rod. */
public final class IndustrialTools {
    private static final DeferredRegister<Item> ITEMS=DeferredRegister.create(net.minecraft.core.registries.Registries.ITEM,KraftCity.MOD_ID);
    private static final DeferredRegister<CreativeModeTab> TABS=DeferredRegister.create(Registries.CREATIVE_MODE_TAB,KraftCity.MOD_ID);
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB=TABS.register("kraftcity_tools", () -> CreativeModeTab.builder()
        .title(Component.translatable("itemGroup.kraftcity_tools"))
        .icon(() -> new ItemStack(Items.EMERALD))
        .displayItems((parameters, output) -> creativeItems().forEach(output::accept))
        .build());

    public static final ToolMaterial EMERALD=new ToolMaterial(BlockTags.INCORRECT_FOR_IRON_TOOL,
        1024, 7F, 2.5F, 18, br.com.kraftcity.equipment.BasicArmorMaterial.EMERALD_REPAIR);
    public static final DeferredHolder<Item, Item> HOE=ITEMS.register("emerald_hoe",
        () -> new Item(properties("emerald_hoe").hoe(EMERALD, -2, -1F)));
    public static final DeferredHolder<Item, Item> AXE=ITEMS.register("emerald_axe",
        () -> new Item(properties("emerald_axe").axe(EMERALD, 6, -3.1F)));
    public static final DeferredHolder<Item, Item> PICKAXE=ITEMS.register("emerald_pickaxe",
        () -> new Item(properties("emerald_pickaxe").pickaxe(EMERALD, 1, -2.8F)));
    public static final DeferredHolder<Item, Item> SWORD=ITEMS.register("emerald_sword",
        () -> new Item(properties("emerald_sword").sword(EMERALD, 3, -2.4F)));
    public static final DeferredHolder<Item, Item> SPEAR=ITEMS.register("emerald_spear",
        () -> new Item(properties("emerald_spear").spear(EMERALD, 1F, 1F, .55F, 2.75F, 7.75F, 6.625F, 5.1F, 10.625F, 4.6F)));

    public static final Map<Integer,DeferredHolder<Item, Item>> RODS=new LinkedHashMap<>();
    public static final int STONE=6; // Keep the legacy numeric tiers stable.
    private static final List<Integer> MATERIAL_ORDER=List.of(0,STONE,1,2,3,4,5);
    public static final String[] NAMES={"wood","iron","gold","emerald","diamond","netherite","stone"};
    public static final int[] USES={59,238,ToolMaterial.STONE.durability(),1024,1561,2031,ToolMaterial.STONE.durability()};
    static {
        for(int tier:MATERIAL_ORDER){
            String rod=NAMES[tier]+"_fishing_rod";
            if (tier != 1) ITEMS.addAlias(net.minecraft.resources.Identifier.fromNamespaceAndPath(
                "residenciasaldeoes", NAMES[tier] + "_shears"), net.minecraft.resources.Identifier.withDefaultNamespace("shears"));
            if(tier!=0)RODS.put(tier,ITEMS.register(rod,()->new TierRod(rod,tier)));
        }
    }
    private static Item.Properties properties(String id){return new Item.Properties().setId(br.com.kraftcity.core.RegistryKeys.key(ITEMS, id));}
    private static Item.Properties properties(String id,int tier,int durability){
        var result=properties(id).durability(durability);
        switch(tier){
            case 0 -> result.repairable(ItemTags.PLANKS);
            case 1 -> result.repairable(Items.IRON_INGOT);
            case 2 -> result.repairable(Items.GOLD_INGOT);
            case 3 -> result.repairable(br.com.kraftcity.equipment.BasicArmorMaterial.EMERALD_REPAIR);
            case 4 -> result.repairable(Items.DIAMOND);
            case STONE -> result.repairable(ItemTags.STONE_TOOL_MATERIALS);
            default -> result.repairable(Items.NETHERITE_INGOT);
        }
        return tier==5?result.fireResistant():result;
    }
    public static int legacyShearsDurability(String id) {
        return switch (id) {
            case "residenciasaldeoes:wood_shears" -> USES[0];
            case "residenciasaldeoes:gold_shears", "residenciasaldeoes:stone_shears" -> USES[STONE];
            case "residenciasaldeoes:emerald_shears" -> USES[3];
            case "residenciasaldeoes:diamond_shears" -> USES[4];
            case "residenciasaldeoes:netherite_shears" -> USES[5];
            default -> 0;
        };
    }
    public static final class TierRod extends FishingRodItem {
        public final int tier;
        TierRod(String id,int tier){super(properties(id,tier,tier==1?250:USES[tier]));this.tier=tier;}
    }

    public static List<Item> creativeItems(){
        var items=new ArrayList<Item>();
        matrix().forEach(items::addAll);
        items.add(PICKAXE.get());
        items.add(SPEAR.get());
        items.addAll(MaterialEquipment.bows());
        MaterialEquipment.WOOD_ARMOR.forEach(item -> items.add(item.get()));
        MaterialEquipment.STONE_ARMOR.forEach(item -> items.add(item.get()));
        MaterialEquipment.EMERALD_ARMOR.forEach(item -> items.add(item.get()));
        return items;
    }

    /** Categories with fixed material tiers, in creative tab and documentation order. */
    public static List<List<Item>> matrix(){
        return List.of(
            List.of(Items.WOODEN_SWORD,Items.STONE_SWORD,Items.IRON_SWORD,Items.GOLDEN_SWORD,SWORD.get(),Items.DIAMOND_SWORD,Items.NETHERITE_SWORD),
            List.of(Items.WOODEN_AXE,Items.STONE_AXE,Items.IRON_AXE,Items.GOLDEN_AXE,AXE.get(),Items.DIAMOND_AXE,Items.NETHERITE_AXE),
            List.of(Items.WOODEN_HOE,Items.STONE_HOE,Items.IRON_HOE,Items.GOLDEN_HOE,HOE.get(),Items.DIAMOND_HOE,Items.NETHERITE_HOE),
            List.of(Items.SHEARS),
            MATERIAL_ORDER.stream().map(tier->tier==0?Items.FISHING_ROD:RODS.get(tier).get()).toList()
        );
    }

    public static int tier(ItemStack stack){
        Item item=stack.getItem();if(item instanceof TierRod t)return t.tier;
        if(stack.is(Items.SHEARS))return 1;if(item instanceof FishingRodItem)return 0;
        if(item==HOE.get()||item==AXE.get()||item==PICKAXE.get()||item==SWORD.get())return 3;
        if(!tieredTool(stack)) return 0;
        var key=BuiltInRegistries.ITEM.getKey(item);
        if(key==null||!key.getNamespace().equals("minecraft"))return 0;
        var path=key.getPath();
        int separator=path.indexOf('_');
        if(separator<0)return 0;
        return switch(path.substring(0,separator)){
            case "stone" -> STONE;
            case "iron" -> 1;
            case "golden" -> 2;
            case "diamond" -> 4;
            case "netherite" -> 5;
            default -> 0;
        };
    }
    public static boolean tieredTool(ItemStack stack){
        return stack.is(ItemTags.SWORDS)||stack.is(ItemTags.AXES)||stack.is(ItemTags.HOES)
            ||stack.is(ItemTags.PICKAXES)||stack.is(ItemTags.SHOVELS)
            ||stack.has(DataComponents.TOOL)&&!stack.is(Items.SHEARS);
    }
    public static void register(IEventBus bus){ITEMS.register(bus);TABS.register(bus);}
    private IndustrialTools(){}
}
