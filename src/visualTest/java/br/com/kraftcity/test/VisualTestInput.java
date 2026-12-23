package br.com.kraftcity.test;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;

public final class VisualTestInput {
    public static final KeyEvent CONFIRM = new KeyEvent(InputConstants.KEY_RETURN, 0, 0, false);

    public static final KeyEvent ESCAPE = new KeyEvent(InputConstants.KEY_ESCAPE, 0, 0, false);

    private VisualTestInput() {}

    public static MouseButtonEvent mouse(double x, double y, int button) {
        int nativeButton = switch (button) {
            case 0 -> InputConstants.MOUSE_BUTTON_LEFT;
            case 1 -> InputConstants.MOUSE_BUTTON_RIGHT;
            case 2 -> InputConstants.MOUSE_BUTTON_MIDDLE;
            default -> throw new IllegalArgumentException("Unknown test mouse button " + button);
        };
        return new MouseButtonEvent(x, y, new MouseButtonInfo(nativeButton, 0));
    }

    public static void setHudHidden(Minecraft minecraft, boolean hidden) {
        if (minecraft.gui.hud.isHidden() != hidden) minecraft.gui.hud.toggle();
    }
}
