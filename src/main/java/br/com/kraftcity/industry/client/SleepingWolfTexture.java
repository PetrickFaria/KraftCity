package br.com.kraftcity.industry.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

/** Keep the active wolf texture and replace only the eye pixels in the vanilla UV layout. */
public final class SleepingWolfTexture extends AbstractTexture {
    private static final Map<ResourceLocation, ResourceLocation> TEXTURES = new HashMap<>();
    private final ResourceLocation original;

    private SleepingWolfTexture(ResourceLocation original) {
        this.original = original;
    }

    public static ResourceLocation get(ResourceLocation original) {
        return TEXTURES.computeIfAbsent(original, key -> {
            var location = new ResourceLocation("residenciasaldeoes", "sleeping_wolf/" + key.getNamespace() + "/" + key.getPath());
            Minecraft.getInstance().getTextureManager().register(location, new SleepingWolfTexture(key));
            return location;
        });
    }

    @Override public void load(ResourceManager resources) throws IOException {
        try (var input = resources.open(original); var image = NativeImage.read(input)) {
            int scale = image.getWidth() / 64;
            if (scale > 0 && image.getWidth() == 64 * scale && image.getHeight() == 32 * scale) {
                closeEye(image, 4, scale);
                closeEye(image, 8, scale);
            }
            TextureUtil.prepareImage(getId(), image.getWidth(), image.getHeight());
            image.upload(0, 0, 0, false);
        }
    }

    private static void closeEye(NativeImage image, int left, int scale) {
        for (int x = left * scale; x < (left + 2) * scale; x++) {
            for (int row = 0; row < scale; row++) {
                int fur = image.getPixelRGBA(x, 4 * scale + row);
                image.setPixelRGBA(x, 5 * scale + row, fur);
                int lid = (fur & 0xFF000000) | ((fur & 0x00FCFCFC) >>> 2);
                image.setPixelRGBA(x, 6 * scale + row, lid);
            }
        }
    }
}
