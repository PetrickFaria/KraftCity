package br.com.kraftcity.employment.client;

import br.com.kraftcity.client.gui.KraftButton;
import br.com.kraftcity.client.gui.KraftGui;
import java.util.function.BooleanSupplier;
import net.minecraft.network.chat.Component;

public final class LimitsButton extends KraftButton {
    public enum Palette {
        BLUE(0xFF284D70, 0xFF3679AD, 0xFFA1D2FA),
        RED(0xFF592E2D, 0xFFAA5148, 0xFFF2978B),
        RESIDENTIAL(0xFF174C2E, 0xFF367A4A, KraftGui.ACCENT);

        private final int off, on, edge;

        Palette(int off, int on, int edge) {
            this.off = off;
            this.on = on;
            this.edge = edge;
        }
    }

    private final Palette palette;

    public LimitsButton(int x, int y, int w, int h, Component name, OnPress press, BooleanSupplier enabled) {
        this(x, y, w, h, name, press, enabled, Palette.BLUE);
    }

    public LimitsButton(int x, int y, int w, int h, Component name, OnPress press, BooleanSupplier enabled, Palette palette) {
        super(x, y, w, h, name, press, NO_TOOLTIP, enabled);
        this.palette = palette;
    }

    @Override protected int faceColor(boolean selected) {
        return selected ? palette.on : palette.off;
    }

    @Override protected int accentColor() {
        return palette.edge;
    }
}
