package br.com.kraftcity.test;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.input.KeyEvent;

public final class VisualTestInput {
    public static final KeyEvent CONFIRM = new KeyEvent(InputConstants.KEY_RETURN, 0, 0, false);

    private VisualTestInput() {}
}
