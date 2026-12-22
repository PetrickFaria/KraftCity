package br.com.kraftcity.client;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;

/** Owns generated textures whose pixels also serve as inputs to other KraftCity textures. */
public final class GeneratedTextures {
    private record Texture(TextureResources gpu, NativeImage image) {
        void close() {
            gpu.close();
            image.close();
        }
    }

    private static final Map<Identifier, Texture> TEXTURES = new HashMap<>();

    private GeneratedTextures() {}

    public static void register(Identifier id, NativeImage image) {
        var resources = TextureResources.from2dImage(id::toString, image);
        try {
            Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(resources));
        } catch (RuntimeException failure) {
            resources.close();
            throw failure;
        }
        var previous = TEXTURES.put(id, new Texture(resources, image));
        if (previous != null) previous.close();
    }

    public static NativeImage pixels(Identifier id) {
        var texture = TEXTURES.get(id);
        return texture == null ? null : texture.image;
    }

    public static void release(Identifier id) {
        var texture = TEXTURES.remove(id);
        if (texture == null) return;
        Minecraft.getInstance().getTextureManager().release(id);
        texture.close();
    }

    public static int pixelAbgr(NativeImage image, int x, int y) {
        return net.minecraft.util.ARGB.toABGR(image.getPixel(x,y));
    }
}
