package br.com.residenciasaldeoes.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.neoforged.fml.ModList;
import org.slf4j.Logger;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Builds the facial atlas for supported Fresh Animations villager models.
 * The source PNG and the texture used by the Steve model remain unchanged.
 */
final class FreshAnimationsFaceTextureAdapter {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Identifier VILLAGER_MODEL =
            Identifier.fromNamespaceAndPath("minecraft", "optifine/cem/villager.jem");
    private static final Identifier VILLAGER_TEXTURE =
            Identifier.fromNamespaceAndPath("minecraft", "textures/entity/villager/villager.png");

    // FA 1.8 uses a 256x256 CEM UV basis on a normalized 64x64 texture.
    // Its eye whites/pupils, eyelids and brow occupy U 56..80 / V 80..92,
    // which resolves to this 6x3 region on the resident's atlas.
    private static final int FACE_U = 14;
    private static final int FACE_V = 20;
    private static final int FACE_WIDTH = 6;
    private static final int FACE_HEIGHT = 3;

    // The resident's standard villager head-front UV area provides its palette.
    private static final int HEAD_U = 8;
    private static final int HEAD_V = 8;
    private static final int HEAD_SIZE = 8;
    private static final int VANILLA_BROW_V = 13;
    private static final int VANILLA_EYES_V = 14;

    private enum Layout { LEGACY, CURRENT }

    private FreshAnimationsFaceTextureAdapter() {}

    static NativeImage adaptIfAvailable(NativeImage skin) {
        if (skin.getWidth() != skin.getHeight() || skin.getWidth() < 64 || skin.getWidth() > 1024
                || skin.getWidth() % 64 != 0) return skin;
        var layout = activeLayout();
        if (layout == null) return skin;

        int scale = skin.getWidth() / 64;
        if (layout == Layout.LEGACY && !faceIslandIsEmpty(skin, scale)) return skin;

        NativeImage template = null;
        NativeImage adapted = null;
        try {
            Resource texture = Minecraft.getInstance().getResourceManager()
                    .getResource(VILLAGER_TEXTURE).orElse(null);
            if (texture == null) return skin;

            try (InputStream stream = texture.open()) {
                template = NativeImage.read(stream);
            }
            if (template.getWidth() != 64 || template.getHeight() != 64) return skin;
            if (layout == Layout.CURRENT) return adaptCurrent(skin, template, scale);

            List<Integer> facePalette = collectFacePalette(skin, scale);
            if (facePalette.isEmpty()) return skin;

            adapted = new NativeImage(NativeImage.Format.RGBA, skin.getWidth(), skin.getHeight(), false);
            copyPixels(skin, adapted);

            for (int v = 0; v < FACE_HEIGHT; v++) {
                for (int u = 0; u < FACE_WIDTH; u++) {
                    int feature = br.com.kraftcity.client.GeneratedTextures.pixelAbgr(template, FACE_U + u, FACE_V + v);
                    int alpha = alpha(feature);
                    if (alpha == 0) continue;

                    int sourceU = v == 0 ? 9 + u : v == 1 ? vanillaEyeU(u) : -1;
                    int sourceV = v == 0 ? VANILLA_BROW_V : VANILLA_EYES_V;
                    int lidPixel = (alpha << 24) | nearestFaceColor(feature, facePalette);
                    for (int dy = 0; dy < scale; dy++) {
                        for (int dx = 0; dx < scale; dx++) {
                            int pixel = sourceU < 0 ? lidPixel
                                    : br.com.kraftcity.client.GeneratedTextures.pixelAbgr(skin, sourceU * scale + dx, sourceV * scale + dy);
                            adapted.setPixelABGR(FACE_U * scale + u * scale + dx,
                                    FACE_V * scale + v * scale + dy, pixel);
                        }
                    }
                }
            }

            NativeImage result = adapted;
            adapted = null;
            return result;
        } catch (Exception error) {
            LOGGER.warn("Could not prepare Fresh Animations face UVs; keeping the resident PNG unchanged.", error);
            return skin;
        } finally {
            if (template != null) template.close();
            if (adapted != null) adapted.close();
        }
    }

    private static int vanillaEyeU(int column) {
        return switch (column) {
            case 0, 1, 4, 5 -> 9 + column;
            default -> -1;
        };
    }

    private static Layout activeLayout() {
        if (!ModList.get().isLoaded("entity_model_features")
                || !ModList.get().isLoaded("entity_texture_features")) return null;
        try {
            Resource model = Minecraft.getInstance().getResourceManager()
                    .getResource(VILLAGER_MODEL).orElse(null);
            if (model == null) return null;
            String json;
            try (InputStream stream = model.open()) {
                json = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            }
            if (json.contains("\"r_eye_white\"") && json.contains("\"l_pupil\"")
                    && json.contains("\"villager_animations.jpm\"") && json.contains("\"textureSize\":[64,64]"))
                return Layout.CURRENT;
            if (json.contains("\"right_eye_white\"") && json.contains("\"right_blink\"")
                    && json.contains("\"right_brow\"") && json.contains("\"textureSize\":[256,256]"))
                return Layout.LEGACY;
        } catch (Exception ignored) {
            return null;
        }
        return null;
    }

    private static NativeImage adaptCurrent(NativeImage skin, NativeImage template, int scale) {
        // Respect skins that already supply the face atlas, and partial skins with no painted face.
        for (int v = 20; v <= 23; v++) {
            for (int u = 14; u <= 19; u++) {
                if (alpha(br.com.kraftcity.client.GeneratedTextures.pixelAbgr(template, u, v)) == 0) continue;
                for (int dy = 0; dy < scale; dy++) for (int dx = 0; dx < scale; dx++)
                    if (alpha(br.com.kraftcity.client.GeneratedTextures.pixelAbgr(skin, u * scale + dx, v * scale + dy)) != 0) return skin;
            }
        }
        var palette = collectFacePalette(skin, scale);
        if (palette.isEmpty() || !paintedEyes(skin, scale)) return skin;

        var adapted = new NativeImage(NativeImage.Format.RGBA, skin.getWidth(), skin.getHeight(), false);
        copyPixels(skin, adapted);
        for (int u = 14; u <= 19; u++) copyCell(skin, adapted, u - 5, 13, u, 20, scale);
        copyCell(skin, adapted, 10, 14, 15, 21, scale);
        copyCell(skin, adapted, 13, 14, 18, 21, scale);
        for (int u : new int[]{14, 15, 18, 19})
            copyCell(skin, adapted, u <= 15 ? 9 : 14, 14, u, 22, scale);
        for (int u = 15; u <= 18; u++) {
            int color = 0xFF000000 | nearestFaceColor(br.com.kraftcity.client.GeneratedTextures.pixelAbgr(template, u, 23), palette);
            for (int dy = 0; dy < scale; dy++) for (int dx = 0; dx < scale; dx++)
                adapted.setPixelABGR(u * scale + dx, 23 * scale + dy, color);
        }

        // The face rig now draws these features. Keep the static ones from showing through during a blink.
        for (int u = 9; u <= 14; u++) copyCell(skin, adapted, u, 12, u, 13, scale);
        for (int u : new int[]{9, 10, 13, 14}) copyCell(skin, adapted, u, 12, u, 14, scale);
        return adapted;
    }

    private static boolean paintedEyes(NativeImage skin, int scale) {
        for (int u : new int[]{9, 10, 13, 14})
            for (int dy = 0; dy < scale; dy++) for (int dx = 0; dx < scale; dx++)
                if (alpha(br.com.kraftcity.client.GeneratedTextures.pixelAbgr(skin, u * scale + dx, 14 * scale + dy)) != 0) return true;
        return false;
    }

    private static void copyCell(NativeImage from, NativeImage to, int fromU, int fromV, int toU, int toV, int scale) {
        for (int dy = 0; dy < scale; dy++) for (int dx = 0; dx < scale; dx++)
            to.setPixelABGR(toU * scale + dx, toV * scale + dy,
                br.com.kraftcity.client.GeneratedTextures.pixelAbgr(from, fromU * scale + dx, fromV * scale + dy));
    }

    private static boolean faceIslandIsEmpty(NativeImage skin, int scale) {
        for (int y = FACE_V * scale; y < (FACE_V + FACE_HEIGHT) * scale; y++) {
            for (int x = FACE_U * scale; x < (FACE_U + FACE_WIDTH) * scale; x++) {
                if (alpha(br.com.kraftcity.client.GeneratedTextures.pixelAbgr(skin, x, y)) != 0) return false;
            }
        }
        return true;
    }

    private static List<Integer> collectFacePalette(NativeImage skin, int scale) {
        List<Integer> palette = new ArrayList<>();
        for (int y = HEAD_V * scale; y < (HEAD_V + HEAD_SIZE) * scale; y++) {
            for (int x = HEAD_U * scale; x < (HEAD_U + HEAD_SIZE) * scale; x++) {
                int pixel = br.com.kraftcity.client.GeneratedTextures.pixelAbgr(skin, x, y);
                if (alpha(pixel) != 0) {
                    int color = pixel & 0x00FFFFFF;
                    if (!palette.contains(color)) palette.add(color);
                }
            }
        }
        return palette;
    }

    private static int nearestFaceColor(int feature, List<Integer> palette) {
        int featureLuminance = luminance(feature);
        int closest = palette.get(0);
        int closestDistance = Math.abs(luminance(closest) - featureLuminance);
        for (int i = 1; i < palette.size(); i++) {
            int candidate = palette.get(i);
            int distance = Math.abs(luminance(candidate) - featureLuminance);
            if (distance < closestDistance) {
                closest = candidate;
                closestDistance = distance;
            }
        }
        return closest;
    }

    private static int luminance(int rgba) {
        int red = rgba & 0xFF;
        int green = (rgba >>> 8) & 0xFF;
        int blue = (rgba >>> 16) & 0xFF;
        return (2126 * red + 7152 * green + 722 * blue) / 10000;
    }

    private static int alpha(int rgba) {
        return (rgba >>> 24) & 0xFF;
    }

    private static void copyPixels(NativeImage source, NativeImage target) {
        for (int y = 0; y < source.getHeight(); y++) {
            for (int x = 0; x < source.getWidth(); x++) {
                target.setPixelABGR(x, y, br.com.kraftcity.client.GeneratedTextures.pixelAbgr(source, x, y));
            }
        }
    }
}
