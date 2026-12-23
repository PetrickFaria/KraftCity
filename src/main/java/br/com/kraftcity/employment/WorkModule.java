package br.com.kraftcity.employment;

import br.com.kraftcity.KraftCity;
import java.util.*;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.*;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.registries.*;

public final class WorkModule {
    private static final DeferredRegister<Block> BLOCKS=DeferredRegister.create(net.minecraft.core.registries.Registries.BLOCK,KraftCity.MOD_ID);
    private static final DeferredRegister<Item> ITEMS=DeferredRegister.create(net.minecraft.core.registries.Registries.ITEM,KraftCity.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES=DeferredRegister.create(net.minecraft.core.registries.Registries.BLOCK_ENTITY_TYPE,KraftCity.MOD_ID);
    private static final DeferredRegister<MenuType<?>> MENUS=DeferredRegister.create(net.minecraft.core.registries.Registries.MENU,KraftCity.MOD_ID);
    public static final DeferredHolder<Block, WorkBlock> INDUSTRIAL=block("industrial",Profession.Sector.INDUSTRIAL,null);
    public static final DeferredHolder<Block, WorkBlock> COMMERCIAL=block("commercial",Profession.Sector.COMMERCIAL,null);
    public static final DeferredHolder<Block, WorkBlock> MILITARY=block("military",Profession.Sector.MILITARY,null);
    public static final DeferredHolder<Block, WorkBlock> BUILDER=block("builder",Profession.Sector.BUILDER,null);
    public static WorkBlock generic(Profession.Sector sector){return switch(sector){case INDUSTRIAL->INDUSTRIAL.get();case COMMERCIAL->COMMERCIAL.get();case MILITARY->MILITARY.get();case BUILDER->BUILDER.get();};}
    public static final Map<Profession,DeferredHolder<Block, WorkBlock>> PROFESSIONAL=new EnumMap<>(Profession.class);
    static { for(var p:Profession.values())PROFESSIONAL.put(p,block("work_"+p.path,p.sector,p)); }
    private static DeferredHolder<Block, WorkBlock> block(String id,Profession.Sector sector,Profession profession){
        var block=BLOCKS.register(id,()->profession==Profession.GRILL_COOK?new GrillWorkBlock(br.com.kraftcity.core.RegistryKeys.key(BLOCKS, id)):new WorkBlock(br.com.kraftcity.core.RegistryKeys.key(BLOCKS, id), sector,profession));ITEMS.register(id,()->new WorkBlockItem(block.get(), new Item.Properties().setId(br.com.kraftcity.core.RegistryKeys.key(ITEMS, id)).useBlockDescriptionPrefix()));return block;
    }
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WorkBlockEntity>> ENTITY=ENTITIES.register("workstation",()->new BlockEntityType<>(WorkBlockEntity::new, BLOCKS.getEntries().stream().map(DeferredHolder::get).collect(java.util.stream.Collectors.toUnmodifiableSet())));
    public static final DeferredHolder<MenuType<?>, MenuType<WorkMenu>> MENU=MENUS.register("workstation",()->IMenuTypeExtension.create(WorkMenu::new));
    public static final DeferredHolder<MenuType<?>, MenuType<LevelPaymentMenu>> LEVEL_PAYMENT=MENUS.register("level_payment",()->IMenuTypeExtension.create(LevelPaymentMenu::new));
    public static void initialize(IEventBus bus, net.neoforged.fml.ModContainer context){
        br.com.kraftcity.api.ResidentialWorkIndicator.register(Employment::indicator);
        br.com.kraftcity.industry.IndustrialTools.register(bus);
        br.com.kraftcity.aquarium.AquariumBuckets.register(bus);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteractSpecific.class,
                event -> { if (br.com.kraftcity.aquarium.AquariumBuckets.capture(event)) event.setCanceled(true); });
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.register(br.com.kraftcity.aquarium.AquariumAnimals.class);
        br.com.kraftcity.equipment.MaterialEquipment.register(bus);
        br.com.kraftcity.military.MilitaryModule.initialize(bus, context);
        br.com.kraftcity.builder.BuilderModule.initialize(bus, context);
        BLOCKS.register(bus);ITEMS.register(bus);ENTITIES.register(bus);MENUS.register(bus);
        bus.addListener(br.com.kraftcity.commerce.CommerceConfigMigration::loaded);
        context.registerConfig(ModConfig.Type.SERVER,EmploymentConfig.SPEC,"kraftcity-employment-server.toml");
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.register(new br.com.kraftcity.industry.IndustrialEvents());
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGH, net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock.class,
                event -> { if (br.com.kraftcity.industry.MinerWork.select(event)) event.setCanceled(true); });
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.register(new br.com.kraftcity.commerce.CommercialEvents());
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.register(new EmploymentEvents());
        bus.addListener(WorkNetwork::register);bus.addListener(br.com.kraftcity.industry.IndustryNetwork::register);
    }
    private WorkModule(){}
}
