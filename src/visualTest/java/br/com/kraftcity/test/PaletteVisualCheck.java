package br.com.kraftcity.test;

import br.com.kraftcity.client.gui.KraftButton;
import br.com.kraftcity.employment.client.LimitsButton;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="residenciasaldeoes",value=Dist.CLIENT)
public final class PaletteVisualCheck {
    private record Scene(Screen screen, String name, int limits) {}
    private static Scene pending;
    private static String completed;
    private static boolean capturing;

    private PaletteVisualCheck() {}

    static LimitsButton limits(Screen screen) {
        return screen.children().stream().filter(LimitsButton.class::isInstance).map(LimitsButton.class::cast)
                .findFirst().orElseThrow(() -> new IllegalStateException("Missing limits control"));
    }

    static boolean captureReady(Minecraft mc, String name, int limits) {
        if (name.equals(completed)) return true;
        if (!capturing) pending = new Scene(mc.gui.screen(), name, limits);
        return false;
    }

    @SubscribeEvent
    public static void render(TickEvent.RenderTickEvent.Post event) {
        if (pending == null) return;
        var scene = pending;
        pending = null;
        var mc = Minecraft.getInstance();
        if (mc.gui.screen() != scene.screen()) throw new IllegalStateException("Palette screen closed before capture: " + scene.name());
        var scale = mc.getWindow().getGuiScale();
        capturing = true;
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> verifyFrame(scene, scale, image));
    }

    private static void verifyFrame(Scene scene, double scale, NativeImage image) {
        try (image) {
            int ordinary = 0;
            boolean limitsFound = false;
            for (var listener : scene.screen().children()) {
                if (!(listener instanceof KraftButton button) || !button.isVisible()) continue;
                int rgb = sample(image, scale, button.getX()+1, button.getY()+1);
                if (button instanceof LimitsButton) {
                    if (scene.limits() == 0) continue;
                    requireTint(rgb, scene.limits(), button, scene);
                    limitsFound = true;
                } else {
                    requireTint(rgb, 0x174C2E, button, scene);
                    ordinary++;
                }
            }
            if (ordinary == 0 || scene.limits() != 0 && !limitsFound)
                throw new IllegalStateException("Rendered controls missing: " + scene.name());

            int brown = 0;
            for (int y = 0; y < image.getHeight(); y += 5)
                for (int x = 0; x < image.getWidth(); x += 5)
                    if (rgb(br.com.kraftcity.client.GeneratedTextures.pixelAbgr(image, x,y)) == 0x59442E) brown++;
            if (brown < 10) throw new IllegalStateException("Residential brown panel missing: " + scene.name());

            VisualFrameProbe.save(image, "visual-palette-" + scene.name() + ".png");
            completed = scene.name();
            System.out.println("RESIDENTIAL_PALETTE_RENDERED " + scene.name());
        } finally {
            capturing = false;
        }
    }

    private static int sample(NativeImage image, double scale, int x, int y) {
        return rgb(br.com.kraftcity.client.GeneratedTextures.pixelAbgr(image, (int)((x+.5)*scale),(int)((y+.5)*scale)));
    }

    private static int rgb(int abgr) {
        return (abgr & 255) << 16 | (abgr & 0xFF00) | ((abgr >>> 16) & 255);
    }

    private static void requireTint(int actual, int expected, KraftButton button, Scene scene) {
        int difference = (actual & 255) - (expected & 255);
        // Hover, selection and disabled states tint every channel equally.
        if (difference < -17 || difference > 33 || actual != expected + 0x010101 * difference) {
            throw new IllegalStateException("Incorrect palette in " + scene.name() + " for " +
                    button.getMessage().getString() + ": #" + Integer.toHexString(actual));
        }
    }
}
