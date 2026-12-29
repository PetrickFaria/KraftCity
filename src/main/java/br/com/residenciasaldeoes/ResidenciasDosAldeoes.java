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
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import java.util.Set;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;

/** Compatibility registry facade for the residential subsystem. Bootstrapped by KraftCity. */
public class ResidenciasDosAldeoes {
    public static final String MODID = "residenciasaldeoes";
    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(net.minecraft.core.registries.Registries.BLOCK, MODID);
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(net.minecraft.core.registries.Registries.ITEM, MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(net.minecraft.core.registries.Registries.BLOCK_ENTITY_TYPE, MODID);
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(net.minecraft.core.registries.Registries.MENU, MODID);
    private static final DeferredRegister<ParticleType<?>> PARTICLES =
            DeferredRegister.create(net.minecraft.core.registries.Registries.PARTICLE_TYPE, MODID);
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> FULLNESS_HEART =
            PARTICLES.register("fullness_heart", () -> new SimpleParticleType(false));
    public static final DeferredHolder<Block, ResidentialAnchorBlock> ANCHOR = BLOCKS.register("ancora_residencial", () -> new ResidentialAnchorBlock(br.com.kraftcity.core.RegistryKeys.key(BLOCKS, "ancora_residencial")));
    public static final DeferredHolder<Block, SharedPlateBlock> BREAD_PLATE = BLOCKS.register("bread_plate", () -> new SharedPlateBlock(br.com.kraftcity.core.RegistryKeys.key(BLOCKS, "bread_plate")));
    public static final DeferredHolder<Block, SharedPlateBlock> ROAST_PLATE = BLOCKS.register("roast_plate", () -> new SharedPlateBlock(br.com.kraftcity.core.RegistryKeys.key(BLOCKS, "roast_plate")));
    public static final DeferredHolder<Block, br.com.residenciasaldeoes.block.IronPlateBlock> IRON_PLATE = BLOCKS.register(
            "iron_plate", () -> new br.com.residenciasaldeoes.block.IronPlateBlock(br.com.kraftcity.core.RegistryKeys.key(BLOCKS, "iron_plate")));
    public static final DeferredHolder<Item, Item> IRON_PLATE_ITEM = ITEMS.register("iron_plate",
            () -> new BlockItem(IRON_PLATE.get(), new Item.Properties().setId(br.com.kraftcity.core.RegistryKeys.key(ITEMS, "iron_plate")).useBlockDescriptionPrefix()));
    public static final DeferredHolder<Item, Item> BREAD_PLATE_ITEM = ITEMS.register("bread_plate", () -> new BlockItem(BREAD_PLATE.get(), new Item.Properties().setId(br.com.kraftcity.core.RegistryKeys.key(ITEMS, "bread_plate")).useBlockDescriptionPrefix()));
    public static final DeferredHolder<Item, Item> ROAST_PLATE_ITEM = ITEMS.register("roast_plate", () -> new BlockItem(ROAST_PLATE.get(), new Item.Properties().setId(br.com.kraftcity.core.RegistryKeys.key(ITEMS, "roast_plate")).useBlockDescriptionPrefix()));
    public static final DeferredHolder<Block, ReinforcedDoorBlock> REINFORCED_DOOR = BLOCKS.register("reinforced_door", () -> new ReinforcedDoorBlock(br.com.kraftcity.core.RegistryKeys.key(BLOCKS, "reinforced_door")));
    public static final DeferredHolder<Block, EmeraldChestBlock> EMERALD_CHEST = BLOCKS.register("emerald_chest", () -> new EmeraldChestBlock(br.com.kraftcity.core.RegistryKeys.key(BLOCKS, "emerald_chest")));
    public static final DeferredHolder<Block, EmeraldChestBodyBlock> EMERALD_CHEST_BODY = BLOCKS.register("emerald_chest_body", () -> new EmeraldChestBodyBlock(br.com.kraftcity.core.RegistryKeys.key(BLOCKS, "emerald_chest_body")));
    public static final DeferredHolder<Item, Item> ANCHOR_ITEM = ITEMS.register("ancora_residencial", () -> new BlockItem(ANCHOR.get(), new Item.Properties().setId(br.com.kraftcity.core.RegistryKeys.key(ITEMS, "ancora_residencial")).useBlockDescriptionPrefix()));
    public static final DeferredHolder<Item, Item> REINFORCED_DOOR_ITEM = ITEMS.register("reinforced_door", () -> new BlockItem(REINFORCED_DOOR.get(), new Item.Properties().setId(br.com.kraftcity.core.RegistryKeys.key(ITEMS, "reinforced_door")).useBlockDescriptionPrefix()));
    public static final DeferredHolder<Item, Item> EMERALD_CHEST_ITEM = ITEMS.register("emerald_chest",
            () -> new BlockItem(EMERALD_CHEST.get(), new Item.Properties()
                    .setId(br.com.kraftcity.core.RegistryKeys.key(ITEMS, "emerald_chest")).useBlockDescriptionPrefix()) {
                @Override
                public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                            java.util.function.Consumer<Component> lines, TooltipFlag flag) {
                    super.appendHoverText(stack, context, display, lines, flag);
                    lines.accept(Component.translatable("gui.residenciasaldeoes.converter_rate", EmeraldChestBlockEntity.COST));
                }
            });
    public static final DeferredHolder<Item, Item> EMERALD_FRAGMENT = ITEMS.register("emerald_fragment", () -> new Item(new Item.Properties().setId(br.com.kraftcity.core.RegistryKeys.key(ITEMS, "emerald_fragment")).stacksTo(64)));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ResidentialAnchorBlockEntity>> ANCHOR_BE = BLOCK_ENTITIES.register("ancora_residencial", () -> new BlockEntityType<>(ResidentialAnchorBlockEntity::new, Set.of(ANCHOR.get())));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<EmeraldChestBlockEntity>> EMERALD_CHEST_BE = BLOCK_ENTITIES.register("emerald_chest", () -> new BlockEntityType<>(EmeraldChestBlockEntity::new, Set.of(EMERALD_CHEST.get())));
    public static final DeferredHolder<MenuType<?>, MenuType<AnchorMenu>> ANCHOR_MENU = MENUS.register("ancora_residencial", () -> IMenuTypeExtension.create(AnchorMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<br.com.residenciasaldeoes.menu.EmeraldChestMenu>> CONVERTER_MENU =
            MENUS.register("emerald_converter", () -> new MenuType<>(br.com.residenciasaldeoes.menu.EmeraldChestMenu::new, net.minecraft.world.flag.FeatureFlags.DEFAULT_FLAGS));

    static { br.com.residenciasaldeoes.block.StumpBlock.registerVariants(); }

    public ResidenciasDosAldeoes(IEventBus bus, ModContainer context) {
        BLOCKS.register(bus); ITEMS.register(bus); BLOCK_ENTITIES.register(bus); MENUS.register(bus); PARTICLES.register(bus);
        br.com.kraftcity.core.AnimalAppearanceData.register(bus);
        CompatibilityGuide.register(bus);
        context.registerConfig(ModConfig.Type.COMMON, ResidenceConfig.SPEC, "residenciasaldeoes-common.toml");
        bus.addListener(ResidenciasDosAldeoes::populateVanillaTabs);
        bus.addListener(net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent.class, event ->
                event.registerBlockEntity(net.neoforged.neoforge.capabilities.Capabilities.Item.BLOCK,
                        EMERALD_CHEST_BE.get(), (chest, side) ->
                                new net.neoforged.neoforge.transfer.item.WorldlyContainerWrapper(chest, side)));
        bus.addListener(ModNetwork::register);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.register(new VillagerResidenceEvents());
    }
    private static void populateVanillaTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.FOOD_AND_DRINKS) {
            event.accept(IRON_PLATE_ITEM.get());
            event.accept(BREAD_PLATE_ITEM.get());
            event.accept(ROAST_PLATE_ITEM.get());
        } else if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
            event.accept(ANCHOR_ITEM.get());
            event.accept(REINFORCED_DOOR_ITEM.get());
            event.accept(EMERALD_CHEST_ITEM.get());
            ITEMS.getEntries().stream().filter(item -> item.getId().getPath().endsWith("_stump")).forEach(item -> event.accept(item.get()));
        } else if (event.getTabKey() == CreativeModeTabs.INGREDIENTS) {
            event.accept(EMERALD_FRAGMENT.get());
        }
    }
}
