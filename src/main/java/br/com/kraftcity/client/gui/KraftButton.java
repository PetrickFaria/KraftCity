package br.com.kraftcity.client.gui;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

public class KraftButton extends Button {
    private final BooleanSupplier selected;
    private boolean pressed;

    public KraftButton(int x, int y, int width, int height, Component label, OnPress press) {
        this(x, y, width, height, label, press, NO_TOOLTIP);
    }

    public KraftButton(int x, int y, int width, int height, Component label,
                       OnPress press, OnTooltip tooltip) {
        this(x, y, width, height, label, press, tooltip, () -> false);
    }

    public KraftButton(int x, int y, int width, int height, Component label,
                       OnPress press, OnTooltip tooltip, BooleanSupplier selected) {
        super(x, y, width, height, label, press, tooltip);
        this.selected = selected;
    }

    @Override public void onClick(double mouseX, double mouseY) {
        pressed = true;
        super.onClick(mouseX, mouseY);
    }

    @Override public void onRelease(double mouseX, double mouseY) {
        pressed = false;
        super.onRelease(mouseX, mouseY);
    }

    protected int faceColor(boolean selected) {
        return KraftGui.tint(KraftGui.CONTROL, selected ? 19 : 0);
    }

    protected int accentColor() {
        return KraftGui.ACCENT;
    }

    protected int textColor(boolean selected) {
        return KraftGui.TEXT;
    }

    protected boolean labelShadow() { return true; }

    @Override public void renderButton(PoseStack pose, int mouseX, int mouseY, float partial) {
        boolean hover = isHoveredOrFocused();
        String label = getMessage().getString();
        boolean lit = selected.getAsBoolean() || label.startsWith("> ") || label.startsWith("› ") || label.startsWith("[✓]");
        boolean down = active && hover && pressed && Minecraft.getInstance().mouseHandler.isLeftPressed();
        int base = faceColor(lit);
        int edge = !active ? KraftGui.tint(faceColor(false), 28)
                : hover || lit ? accentColor() : KraftGui.tint(base, 58);
        int face = !active ? KraftGui.tint(faceColor(false), -17)
                : KraftGui.tint(base, down ? -13 : hover ? 14 : 0);
        fill(pose, x, y, x + width, y + height, edge);
        fill(pose, x + 1, y + 1, x + width - 1, y + height - 1, face);
        fill(pose, x + 2, y + 2, x + width - 2, y + 3, KraftGui.tint(face, down ? -18 : 16));
        fill(pose, x + 2, y + height - 3, x + width - 2, y + height - 2, KraftGui.tint(face, down ? 16 : -18));
        var font = Minecraft.getInstance().font;
        String fitted = KraftGui.fit(font, label, width - 4);
        int color = active ? textColor(lit) : 0xFFC5BEB3;
        int baseline = y + (height - 8) / 2;
        if (labelShadow()) drawCenteredString(pose, font, fitted, x + width / 2, baseline, color);
        else font.draw(pose, fitted, x + (width - font.width(fitted)) / 2F, baseline, color);
        if (hover) renderToolTip(pose, mouseX, mouseY);
    }
}
