package br.com.kraftcity.builder;

import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.common.*;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.registries.*;

public final class BuilderModule {
    static final TagKey<Block> FINISHING_BLOCKS=TagKey.create(net.minecraft.core.registries.Registries.BLOCK,
        Identifier.fromNamespaceAndPath("residenciasaldeoes","builder_finishing_blocks"));
    private static final DeferredRegister<Item> ITEMS=DeferredRegister.create(net.minecraft.core.registries.Registries.ITEM,"residenciasaldeoes");
    private static final DeferredRegister<MenuType<?>> MENUS=DeferredRegister.create(net.minecraft.core.registries.Registries.MENU,"residenciasaldeoes");
    public static final DeferredHolder<Item, Item> BLANK=ITEMS.register("empty_blueprint",()->new Item(new Item.Properties().setId(br.com.kraftcity.core.RegistryKeys.key(ITEMS, "empty_blueprint"))));
    public static final DeferredHolder<Item, BlueprintItem> PAPER=ITEMS.register("blueprint",()->new BlueprintItem(br.com.kraftcity.core.RegistryKeys.key(ITEMS, "blueprint"), false));
    public static final DeferredHolder<Item, BlueprintItem> ENGINEER=ITEMS.register("engineer_paper",()->new BlueprintItem(br.com.kraftcity.core.RegistryKeys.key(ITEMS, "engineer_paper"), true));
    public static final DeferredHolder<MenuType<?>, MenuType<BuilderMenu>> MENU=MENUS.register("builder",()->IMenuTypeExtension.create(BuilderMenu::new));
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.IntValue MAX_VOLUME,MAX_EDGE,MAX_FILE,MAX_RAW,MAX_JOBS,SCAN_BUDGET,MAX_FILES,LIBRARY_BLOCKS;
    static{var b=new ModConfigSpec.Builder();MAX_VOLUME=b.defineInRange("volumeMaximo",262144,1,1048576);MAX_EDGE=b.defineInRange("dimensaoMaxima",128,1,512);MAX_FILE=b.defineInRange("arquivoComprimidoMaxBytes",8388608,1024,33554432);MAX_RAW=b.defineInRange("nbtDescomprimidoMaxBytes",33554432,4096,67108864);MAX_JOBS=b.defineInRange("obrasSimultaneas",8,1,32);SCAN_BUDGET=b.defineInRange("verificacoesPorTick",256,16,2048);LIBRARY_BLOCKS=b.defineInRange("blocosTotaisBiblioteca",524288,1,4194304);MAX_FILES=b.defineInRange("arquivosBiblioteca",256,1,2048);SPEC=b.build();}
    public static void initialize(IEventBus bus, net.neoforged.fml.ModContainer context){
        ITEMS.register(bus);MENUS.register(bus);context.registerConfig(ModConfig.Type.SERVER,SPEC,"kraftcity-builder-server.toml");net.neoforged.neoforge.common.NeoForge.EVENT_BUS.register(new BuilderEvents());bus.addListener(BuilderNetwork::register);}
}
