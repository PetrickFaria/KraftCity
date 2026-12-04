package br.com.kraftcity.client.gui;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

public class KraftButton extends Button {
    private final KraftGui.Theme theme;
    private final BooleanSupplier selected;

    public KraftButton(KraftGui.Theme theme, int x, int y, int width, int height, Component label, OnPress press) {
        this(theme, x, y, width, height, label, press, NO_TOOLTIP);
    }

    public KraftButton(KraftGui.Theme theme, int x, int y, int width, int height, Component label,
                       OnPress press, OnTooltip tooltip) {
        this(theme, x, y, width, height, label, press, tooltip, () -> false);
    }

    public KraftButton(KraftGui.Theme theme, int x, int y, int width, int height, Component label,
                       OnPress press, OnTooltip tooltip, BooleanSupplier selected) {
        super(x, y, width, height, label, press, tooltip);
        this.theme = theme;
        this.selected = selected;
    }

    @Override public void renderButton(PoseStack pose, int mouseX, int mouseY, float partial) {
        boolean hover = isHoveredOrFocused();
        String label = getMessage().getString();
        boolean lit = selected.getAsBoolean() || label.startsWith("> ") || label.startsWith("› ") || label.startsWith("[✓]");
        int edge = !active ? KraftGui.tint(theme.control, 28)
                : hover || lit ? theme.accent : KraftGui.tint(theme.control, 58);
        int face = !active ? KraftGui.tint(theme.control, -17)
                : KraftGui.tint(theme.control, hover || lit ? 19 : 0);
        fill(pose, x, y, x + width, y + height, edge);
        fill(pose, x + 1, y + 1, x + width - 1, y + height - 1, face);
        fill(pose, x + 2, y + 2, x + width - 2, y + 3, KraftGui.tint(face, 16));
        fill(pose, x + 2, y + height - 3, x + width - 2, y + height - 2, KraftGui.tint(face, -18));
        var font = Minecraft.getInstance().font;
        drawCenteredString(pose, font, KraftGui.fit(font, label, width - 4), x + width / 2,
                y + (height - 8) / 2, active ? KraftGui.TEXT : 0xFFC5BEB3);
        if (hover) renderToolTip(pose, mouseX, mouseY);
    }
}
