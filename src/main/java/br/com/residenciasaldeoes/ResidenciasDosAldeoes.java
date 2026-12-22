package br.com.residenciasaldeoes;

import br.com.residenciasaldeoes.block.ResidentialAnchorBlock;
import br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity;
import br.com.residenciasaldeoes.block.SharedPlateBlock;
import br.com.residenciasaldeoes.block.ReinforcedDoorBlock;
import br.com.residenciasaldeoes.block.EmeraldChestBlock;
import br.com.residenciasaldeoes.block.EmeraldChestBodyBlock;
import br.com.residenciasaldeoes.block.EmeraldChestBlockEntity;
import br.com.residenciasaldeoes.menu.AnchorMenu;
import br.com.residenciasaldeoes.network.ModNetwork;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import java.util.Set;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.common.extensions.IForgeMenuType;

/** Compatibility registry facade for the residential subsystem. Bootstrapped by KraftCity. */
public class ResidenciasDosAldeoes {
    public static final String MODID = "residenciasaldeoes";
    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, MODID);
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, MODID);
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(ForgeRegistries.MENU_TYPES, MODID);
    public static final RegistryObject<ResidentialAnchorBlock> ANCHOR = BLOCKS.register("ancora_residencial", () -> new ResidentialAnchorBlock(BLOCKS.key("ancora_residencial")));
    public static final RegistryObject<SharedPlateBlock> BREAD_PLATE = BLOCKS.register("bread_plate", () -> new SharedPlateBlock(BLOCKS.key("bread_plate")));
    public static final RegistryObject<SharedPlateBlock> ROAST_PLATE = BLOCKS.register("roast_plate", () -> new SharedPlateBlock(BLOCKS.key("roast_plate")));
    public static final RegistryObject<br.com.residenciasaldeoes.block.IronPlateBlock> IRON_PLATE = BLOCKS.register(
            "iron_plate", () -> new br.com.residenciasaldeoes.block.IronPlateBlock(BLOCKS.key("iron_plate")));
    public static final RegistryObject<Item> IRON_PLATE_ITEM = ITEMS.register("iron_plate",
            () -> new BlockItem(IRON_PLATE.get(), new Item.Properties().setId(ITEMS.key("iron_plate")).useBlockDescriptionPrefix()));
    public static final RegistryObject<Item> BREAD_PLATE_ITEM = ITEMS.register("bread_plate", () -> new BlockItem(BREAD_PLATE.get(), new Item.Properties().setId(ITEMS.key("bread_plate")).useBlockDescriptionPrefix()));
    public static final RegistryObject<Item> ROAST_PLATE_ITEM = ITEMS.register("roast_plate", () -> new BlockItem(ROAST_PLATE.get(), new Item.Properties().setId(ITEMS.key("roast_plate")).useBlockDescriptionPrefix()));
    public static final RegistryObject<ReinforcedDoorBlock> REINFORCED_DOOR = BLOCKS.register("reinforced_door", () -> new ReinforcedDoorBlock(BLOCKS.key("reinforced_door")));
    public static final RegistryObject<EmeraldChestBlock> EMERALD_CHEST = BLOCKS.register("emerald_chest", () -> new EmeraldChestBlock(BLOCKS.key("emerald_chest")));
    public static final RegistryObject<EmeraldChestBodyBlock> EMERALD_CHEST_BODY = BLOCKS.register("emerald_chest_body", () -> new EmeraldChestBodyBlock(BLOCKS.key("emerald_chest_body")));
    public static final RegistryObject<Item> ANCHOR_ITEM = ITEMS.register("ancora_residencial", () -> new BlockItem(ANCHOR.get(), new Item.Properties().setId(ITEMS.key("ancora_residencial")).useBlockDescriptionPrefix()));
    public static final RegistryObject<Item> REINFORCED_DOOR_ITEM = ITEMS.register("reinforced_door", () -> new BlockItem(REINFORCED_DOOR.get(), new Item.Properties().setId(ITEMS.key("reinforced_door")).useBlockDescriptionPrefix()));
    public static final RegistryObject<Item> EMERALD_CHEST_ITEM = ITEMS.register("emerald_chest", () -> new BlockItem(EMERALD_CHEST.get(), new Item.Properties().setId(ITEMS.key("emerald_chest")).useBlockDescriptionPrefix()));
    public static final RegistryObject<Item> EMERALD_FRAGMENT = ITEMS.register("emerald_fragment", () -> new Item(new Item.Properties().setId(ITEMS.key("emerald_fragment")).stacksTo(64)));
    public static final RegistryObject<BlockEntityType<ResidentialAnchorBlockEntity>> ANCHOR_BE = BLOCK_ENTITIES.register("ancora_residencial", () -> new BlockEntityType<>(ResidentialAnchorBlockEntity::new, Set.of(ANCHOR.get())));
    public static final RegistryObject<BlockEntityType<EmeraldChestBlockEntity>> EMERALD_CHEST_BE = BLOCK_ENTITIES.register("emerald_chest", () -> new BlockEntityType<>(EmeraldChestBlockEntity::new, Set.of(EMERALD_CHEST.get())));
    public static final RegistryObject<MenuType<AnchorMenu>> ANCHOR_MENU = MENUS.register("ancora_residencial", () -> IForgeMenuType.create(AnchorMenu::new));

    static { br.com.residenciasaldeoes.block.StumpBlock.registerVariants(); }

    public ResidenciasDosAldeoes(FMLJavaModLoadingContext context) {
        BusGroup bus = context.getModBusGroup();
        BLOCKS.register(bus); ITEMS.register(bus); BLOCK_ENTITIES.register(bus); MENUS.register(bus);
        context.registerConfig(ModConfig.Type.COMMON, ResidenceConfig.SPEC, "residenciasaldeoes-common.toml");
        BuildCreativeModeTabContentsEvent.BUS.addListener(ResidenciasDosAldeoes::populateVanillaTabs);
        ModNetwork.register();
        BusGroup.DEFAULT.register(java.lang.invoke.MethodHandles.lookup(), new VillagerResidenceEvents());
    }
    private static void populateVanillaTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.FOOD_AND_DRINKS) {
            event.accept(IRON_PLATE_ITEM);
            event.accept(BREAD_PLATE_ITEM);
            event.accept(ROAST_PLATE_ITEM);
        } else if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
            event.accept(ANCHOR_ITEM);
            event.accept(REINFORCED_DOOR_ITEM);
            event.accept(EMERALD_CHEST_ITEM);
            ITEMS.getEntries().stream().filter(item -> item.getId().getPath().endsWith("_stump")).forEach(event::accept);
        } else if (event.getTabKey() == CreativeModeTabs.INGREDIENTS) {
            event.accept(EMERALD_FRAGMENT);
        }
    }
}
