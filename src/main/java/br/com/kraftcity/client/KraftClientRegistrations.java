package br.com.kraftcity.client;

import net.neoforged.fml.common.EventBusSubscriber;

import br.com.kraftcity.KraftCity;
import br.com.kraftcity.builder.BuilderModule;
import br.com.kraftcity.builder.client.BuilderScreen;
import br.com.kraftcity.employment.WorkModule;
import br.com.kraftcity.employment.client.LevelPaymentScreen;
import br.com.kraftcity.employment.client.WorkScreen;
import br.com.kraftcity.military.MilitaryModule;
import br.com.kraftcity.military.client.SoldierScreen;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.client.AnchorScreen;
import br.com.residenciasaldeoes.client.EmeraldConverterScreen;
import net.minecraft.client.renderer.entity.ZombieVillagerRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.bus.api.SubscribeEvent;

@EventBusSubscriber(modid = KraftCity.MOD_ID, value = Dist.CLIENT)
public final class KraftClientRegistrations {
    private KraftClientRegistrations() {}

    @SubscribeEvent
    public static void particles(net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(br.com.residenciasaldeoes.ResidenciasDosAldeoes.FULLNESS_HEART.get(),
                net.minecraft.client.particle.HeartParticle.Provider::new);
    }

    @SubscribeEvent
    public static void screens(RegisterMenuScreensEvent event) {
        event.register(ResidenciasDosAldeoes.ANCHOR_MENU.get(), AnchorScreen::new);
        event.register(ResidenciasDosAldeoes.CONVERTER_MENU.get(), EmeraldConverterScreen::new);
        event.register(WorkModule.MENU.get(), WorkScreen::new);
        event.register(WorkModule.LEVEL_PAYMENT.get(), LevelPaymentScreen::new);
        event.register(BuilderModule.MENU.get(), BuilderScreen::new);
        event.register(MilitaryModule.MENU.get(), SoldierScreen::new);
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(MilitaryModule.ZOMBIE.get(), ZombieVillagerRenderer::new);
    }
}
