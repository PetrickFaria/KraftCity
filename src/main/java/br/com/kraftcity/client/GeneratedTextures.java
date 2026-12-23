package br.com.kraftcity.client;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/** Manages generated GPU textures and the pixels used to build derived textures. */
public final class GeneratedTextures {
    private static final Map<Identifier, DynamicTexture> TEXTURES = new HashMap<>();

    private GeneratedTextures() {}

    public static void register(Identifier id, NativeImage image) {
        var texture = new DynamicTexture(id::toString, image);
        try {
            Minecraft.getInstance().getTextureManager().register(id, texture);
        } catch (RuntimeException failure) {
            texture.close();
            throw failure;
        }
        TEXTURES.put(id, texture);
    }

    public static NativeImage pixels(Identifier id) {
        var texture = TEXTURES.get(id);
        return texture == null ? null : texture.getPixels();
    }

    public static void release(Identifier id) {
        if (TEXTURES.remove(id) != null) Minecraft.getInstance().getTextureManager().release(id);
    }

    public static int pixelAbgr(NativeImage image, int x, int y) {
        return net.minecraft.util.ARGB.toABGR(image.getPixel(x, y));
    }
}
