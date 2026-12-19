package br.com.kraftcity.industry.client;

import br.com.kraftcity.industry.WolfSleeping;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraftforge.fml.ModList;

/** Keep the active wolf texture and replace only the eye pixels in the vanilla UV layout. */
public final class SleepingWolfTexture extends AbstractTexture {
    private static final Map<ResourceLocation, ResourceLocation> TEXTURES = new HashMap<>();
    private static final Map<Wolf,Selection> SELECTED = new WeakHashMap<>();
    private static boolean emfResting;
    private record Selection(ResourceLocation original,ResourceLocation resting,int readyAt) {}
    private final ResourceLocation original;

    private SleepingWolfTexture(ResourceLocation original) {
        this.original = original;
    }

    public static void emfEntity(Object entity) {
        emfResting=entity instanceof Wolf&&entity instanceof WolfSleeping rest&&rest.kraftcity$isResting();
    }

    public static boolean emfResting() { return emfResting; }

    public static ResourceLocation get(Wolf wolf,ResourceLocation original) {
        var cached=SELECTED.get(wolf);
        if(cached!=null&&cached.original.equals(original)&&wolf.tickCount<cached.readyAt)return cached.resting;
        var selected=EtfTexture.variant(wolf,original);
        if(!selected.equals(original)&&Minecraft.getInstance().getResourceManager().getResource(selected).isEmpty())selected=original;
        var resting=get(selected);
        SELECTED.put(wolf,new Selection(original,resting,wolf.tickCount+20));
        return resting;
    }

    private static ResourceLocation get(ResourceLocation original) {
        return TEXTURES.computeIfAbsent(original, key -> {
            var location = new ResourceLocation("residenciasaldeoes", "sleeping_wolf/" + key.getNamespace() + "/" + key.getPath());
            Minecraft.getInstance().getTextureManager().register(location, new SleepingWolfTexture(key));
            return location;
        });
    }

    private static final class EtfTexture {
        private static final Method VARIANT=findVariant();

        private static Method findVariant() {
            if(!ModList.get().isLoaded("entity_texture_features"))return null;
            try {
                return Class.forName("traben.entity_texture_features.ETFApi").getMethod(
                        "getCurrentETFVariantTextureOfEntity",Entity.class,ResourceLocation.class);
            } catch (ReflectiveOperationException | LinkageError unavailable) {
                return null;
            }
        }

        private static ResourceLocation variant(Wolf wolf,ResourceLocation original) {
            if(VARIANT!=null)try {
                if(VARIANT.invoke(null,wolf,original) instanceof ResourceLocation variant) return variant;
            } catch (ReflectiveOperationException | LinkageError unavailable) {
                return original;
            }
            return original;
        }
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
