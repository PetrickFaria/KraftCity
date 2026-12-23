package br.com.kraftcity.client;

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
import br.com.residenciasaldeoes.client.EmeraldChestRenderer;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.MenuAccess;
import net.minecraft.client.renderer.entity.ZombieVillagerRenderer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegisterEvent;
import net.minecraftforge.registries.RegistryObject;

@Mod.EventBusSubscriber(modid = KraftCity.MOD_ID, value = Dist.CLIENT)
public final class KraftClientRegistrations {
    private KraftClientRegistrations() {}

    @SubscribeEvent
    public static void registerGeometry(ModelEvent.RegisterGeometryLoaders event) {
        WorkshopCompositeGeometry.register(event);
    }

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(ClientRegistries.MENU_SCREEN, screens -> {
            screen(screens, ResidenciasDosAldeoes.ANCHOR_MENU, AnchorScreen::new);
            screen(screens, WorkModule.MENU, WorkScreen::new);
            screen(screens, WorkModule.LEVEL_PAYMENT, LevelPaymentScreen::new);
            screen(screens, BuilderModule.MENU, BuilderScreen::new);
            screen(screens, MilitaryModule.MENU, SoldierScreen::new);
        });
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, renderers -> {
            net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider<
                    br.com.residenciasaldeoes.block.EmeraldChestBlockEntity, EmeraldChestRenderer.State> provider = EmeraldChestRenderer::new;
            renderers.register(ResidenciasDosAldeoes.EMERALD_CHEST_BE.getId(), provider);
        });
        event.register(ClientRegistries.ENTITY_RENDERER, renderers -> {
            net.minecraft.client.renderer.entity.EntityRendererProvider<net.minecraft.world.entity.monster.zombie.ZombieVillager>
                    provider = ZombieVillagerRenderer::new;
            renderers.register(MilitaryModule.ZOMBIE.getId(), provider);
        });
    }

    private static <M extends AbstractContainerMenu, S extends Screen & MenuAccess<M>> void screen(
            RegisterEvent.RegisterHelper<MenuScreens.ScreenConstructor<?, ?>> screens,
            RegistryObject<net.minecraft.world.inventory.MenuType<M>> type,
            MenuScreens.ScreenConstructor<M, S> constructor) {
        screens.register(type.getId(), constructor);
    }
}
