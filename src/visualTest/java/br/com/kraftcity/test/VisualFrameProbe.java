package br.com.kraftcity.test;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/** Reads one rendered frame without waiting on a GPU fence from the client thread. */
public final class VisualFrameProbe {
    private boolean pending;
    private Boolean result;

    public boolean check(Minecraft client, Predicate<NativeImage> verify) {
        if (result != null) {
            boolean matches = result;
            result = null;
            return matches;
        }
        if (!pending) {
            pending = true;
            Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), frame -> {
                try (frame) {
                    result = verify.test(frame);
                } finally {
                    pending = false;
                }
            });
        }
        return false;
    }

    public static void save(NativeImage frame, String filename) {
        try {
            var directory = Path.of("../build/screenshots");
            Files.createDirectories(directory);
            frame.writeToFile(directory.resolve(filename));
        } catch (IOException error) {
            throw new IllegalStateException("Could not save visual evidence " + filename, error);
        }
    }
}
