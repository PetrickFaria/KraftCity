package br.com.kraftcity;

import net.neoforged.bus.api.IEventBus;

import br.com.kraftcity.builder.BuilderModule;
import br.com.kraftcity.employment.WorkModule;
import br.com.kraftcity.residential.ResidentialModule;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredHolder;

/** Public entry point. The legacy namespace is deliberately retained. */
@Mod(KraftCity.MOD_ID)
public final class KraftCity {
    public static final String MOD_ID = "residenciasaldeoes";
    public static final String NAME = "KraftCity";

    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MOD_ID);
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> CREATIVE_TAB = TABS.register("kraftcity", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.kraftcity"))
            .icon(() -> ResidenciasDosAldeoes.ANCHOR_ITEM.get().getDefaultInstance())
            .displayItems((parameters, output) -> {
                output.accept(ResidenciasDosAldeoes.ANCHOR_ITEM.get());
                output.accept(ResidenciasDosAldeoes.REINFORCED_DOOR_ITEM.get());
                output.accept(ResidenciasDosAldeoes.EMERALD_CHEST_ITEM.get());
                output.accept(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get());
                output.accept(WorkModule.INDUSTRIAL.get());
                output.accept(WorkModule.COMMERCIAL.get());
                output.accept(WorkModule.MILITARY.get());
                br.com.kraftcity.military.MilitaryShields.addCreative(output);
                output.accept(WorkModule.BUILDER.get());
                output.accept(BuilderModule.BLANK.get());
                output.accept(BuilderModule.PAPER.get());
                output.accept(BuilderModule.ENGINEER.get());
                output.accept(br.com.kraftcity.aquarium.AquariumBuckets.SQUID.get());
                output.accept(br.com.kraftcity.aquarium.AquariumBuckets.GLOW_SQUID.get());
                output.accept(br.com.kraftcity.aquarium.AquariumBuckets.NAUTILUS.get());
            }).build());

    public KraftCity(IEventBus bus, ModContainer context) {
        ResidentialModule.initialize(bus, context);
        WorkModule.initialize(bus, context);
        TABS.register(bus);
    }
}
