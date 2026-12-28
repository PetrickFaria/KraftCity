package br.com.kraftcity.military;

import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.registries.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.*;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.fml.config.ModConfig;

public final class MilitaryModule {
    private static final DeferredRegister<EntityType<?>> ENTITIES=DeferredRegister.create(net.minecraft.core.registries.Registries.ENTITY_TYPE,"residenciasaldeoes");
    private static final DeferredRegister<MenuType<?>> MENUS=DeferredRegister.create(net.minecraft.core.registries.Registries.MENU,"residenciasaldeoes");
    public static final DeferredHolder<EntityType<?>, EntityType<SoldierZombie>> ZOMBIE=ENTITIES.register("soldier_zombie",()->EntityType.Builder.of(SoldierZombie::new,MobCategory.MONSTER).sized(.6F,1.95F).clientTrackingRange(10).build(br.com.kraftcity.core.RegistryKeys.key(ENTITIES, "soldier_zombie")));
    public static final DeferredHolder<MenuType<?>, MenuType<SoldierMenu>> MENU=MENUS.register("soldier",()->IMenuTypeExtension.create(SoldierMenu::new));
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.IntValue HEAL_TICKS, CONTRIBUTION_TICKS, DETECTION, SEARCH_TICKS;
    static{var b=new ModConfigSpec.Builder();HEAL_TICKS=b.comment("1 ponto de vida a cada N ticks acordado. Sono residencial segue a regra de 600 ticks.").defineInRange("curaNormalTicks",200,2,24000);CONTRIBUTION_TICKS=b.comment("Provisorio: validade de contribuicoes de combate; tick absoluto salvo no alvo.").defineInRange("contribuicaoTicks",1200,20,24000);DETECTION=b.comment("Raio de busca local. O maximo efetivo e 32 e os limites fixos do posto continuam valendo.").defineInRange("deteccaoPosto",48,15,128);SEARCH_TICKS=b.comment("Ticks de busca apos perder contato visual.").defineInRange("buscaAposPerderAlvoTicks",100,20,1200);SPEC=b.build();}
    public static void initialize(IEventBus bus, net.neoforged.fml.ModContainer context){
        ENTITIES.register(bus);
        MENUS.register(bus);
        MilitaryShields.ITEMS.register(bus);
        bus.addListener(MilitaryModule::attributes);
        bus.addListener(MilitaryModule::villagerAttributes);
        context.registerConfig(ModConfig.Type.SERVER,SPEC,"kraftcity-military-server.toml");
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.register(new MilitaryEvents());bus.addListener(MilitaryNetwork::register);
    }
    private static void attributes(EntityAttributeCreationEvent e){e.put(ZOMBIE.get(),Zombie.createAttributes().build());}
    private static void villagerAttributes(EntityAttributeModificationEvent e){e.add(net.minecraft.world.entity.EntityType.VILLAGER,Attributes.ATTACK_DAMAGE,2);}
}
