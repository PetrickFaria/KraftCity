package br.com.kraftcity.employment.client;

import br.com.kraftcity.client.gui.KraftButton;
import br.com.kraftcity.client.gui.KraftGui;
import java.util.function.BooleanSupplier;
import net.minecraft.network.chat.Component;

public final class LimitsButton extends KraftButton {
    public enum Palette {
        BLUE(KraftGui.Theme.COMMERCIAL),
        RED(KraftGui.Theme.MILITARY),
        RESIDENTIAL(KraftGui.Theme.RESIDENTIAL);

        private final KraftGui.Theme theme;
        Palette(KraftGui.Theme theme) { this.theme = theme; }
    }

    public LimitsButton(int x, int y, int w, int h, Component name, OnPress press, BooleanSupplier enabled) {
        this(x, y, w, h, name, press, enabled, Palette.BLUE);
    }

    public LimitsButton(int x, int y, int w, int h, Component name, OnPress press, BooleanSupplier enabled, Palette palette) {
        super(palette.theme, x, y, w, h, name, press, NO_TOOLTIP, enabled);
    }
}
