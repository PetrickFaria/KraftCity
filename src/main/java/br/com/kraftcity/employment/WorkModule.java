package br.com.kraftcity.employment;

import br.com.kraftcity.KraftCity;
import java.util.*;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import net.minecraftforge.fml.*;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.registries.*;

public final class WorkModule {
    private static final DeferredRegister<Block> BLOCKS=DeferredRegister.create(ForgeRegistries.BLOCKS,KraftCity.MOD_ID);
    private static final DeferredRegister<Item> ITEMS=DeferredRegister.create(ForgeRegistries.ITEMS,KraftCity.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES=DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES,KraftCity.MOD_ID);
    private static final DeferredRegister<MenuType<?>> MENUS=DeferredRegister.create(ForgeRegistries.MENU_TYPES,KraftCity.MOD_ID);
    public static final RegistryObject<WorkBlock> INDUSTRIAL=block("industrial",Profession.Sector.INDUSTRIAL,null);
    public static final RegistryObject<WorkBlock> COMMERCIAL=block("commercial",Profession.Sector.COMMERCIAL,null);
    public static final RegistryObject<WorkBlock> MILITARY=block("military",Profession.Sector.MILITARY,null);
    public static final RegistryObject<WorkBlock> BUILDER=block("builder",Profession.Sector.BUILDER,null);
    public static WorkBlock generic(Profession.Sector sector){return switch(sector){case INDUSTRIAL->INDUSTRIAL.get();case COMMERCIAL->COMMERCIAL.get();case MILITARY->MILITARY.get();case BUILDER->BUILDER.get();};}
    public static final Map<Profession,RegistryObject<WorkBlock>> PROFESSIONAL=new EnumMap<>(Profession.class);
    static { for(var p:Profession.values())PROFESSIONAL.put(p,block("work_"+p.path,p.sector,p)); }
    private static RegistryObject<WorkBlock> block(String id,Profession.Sector sector,Profession profession){
        var block=BLOCKS.register(id,()->profession==Profession.GRILL_COOK?new GrillWorkBlock(BLOCKS.key(id)):new WorkBlock(BLOCKS.key(id), sector,profession));ITEMS.register(id,()->new WorkBlockItem(block.get(), new Item.Properties().setId(ITEMS.key(id)).useBlockDescriptionPrefix()));return block;
    }
    public static final RegistryObject<BlockEntityType<WorkBlockEntity>> ENTITY=ENTITIES.register("workstation",()->new BlockEntityType<>(WorkBlockEntity::new, BLOCKS.getEntries().stream().map(RegistryObject::get).collect(java.util.stream.Collectors.toUnmodifiableSet())));
    public static final RegistryObject<MenuType<WorkMenu>> MENU=MENUS.register("workstation",()->IForgeMenuType.create(WorkMenu::new));
    public static final RegistryObject<MenuType<LevelPaymentMenu>> LEVEL_PAYMENT=MENUS.register("level_payment",()->IForgeMenuType.create(LevelPaymentMenu::new));
    public static void initialize(net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext context){
        BusGroup bus=context.getModBusGroup();

        br.com.kraftcity.api.ResidentialWorkIndicator.register(Employment::indicator);
        br.com.kraftcity.industry.IndustrialTools.register(bus);
        br.com.kraftcity.aquarium.AquariumBuckets.register(bus);
        net.minecraftforge.event.entity.player.PlayerInteractEvent.EntityInteractSpecific.BUS
                .addListener(br.com.kraftcity.aquarium.AquariumBuckets::capture);
        BusGroup.DEFAULT.register(java.lang.invoke.MethodHandles.lookup(), br.com.kraftcity.aquarium.AquariumAnimals.class);
        br.com.kraftcity.equipment.MaterialEquipment.register(bus);
        br.com.kraftcity.military.MilitaryModule.initialize(context);
        br.com.kraftcity.builder.BuilderModule.initialize(context);
        BLOCKS.register(bus);ITEMS.register(bus);ENTITIES.register(bus);MENUS.register(bus);
        net.minecraftforge.fml.event.config.ModConfigEvent.Loading.getBus(bus)
                .addListener(br.com.kraftcity.commerce.CommerceConfigMigration::loaded);
        context.registerConfig(ModConfig.Type.SERVER,EmploymentConfig.SPEC,"kraftcity-employment-server.toml");
        BusGroup.DEFAULT.register(java.lang.invoke.MethodHandles.lookup(), new br.com.kraftcity.industry.IndustrialEvents());
        net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock.BUS
                .addListener(net.minecraftforge.eventbus.api.listener.Priority.HIGH, br.com.kraftcity.industry.MinerWork::select);
        BusGroup.DEFAULT.register(java.lang.invoke.MethodHandles.lookup(), new br.com.kraftcity.commerce.CommercialEvents());
        BusGroup.DEFAULT.register(java.lang.invoke.MethodHandles.lookup(), new EmploymentEvents());
        WorkNetwork.register();br.com.kraftcity.industry.IndustryNetwork.register();
    }
    private WorkModule(){}
}
