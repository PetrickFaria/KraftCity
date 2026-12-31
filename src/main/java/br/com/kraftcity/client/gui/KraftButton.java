package br.com.kraftcity.client.gui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.input.MouseButtonEvent;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

public class KraftButton extends Button {
    private final BooleanSupplier selected;
    private boolean pressed;

    public KraftButton(int x, int y, int width, int height, Component label, OnPress press) {
        this(x, y, width, height, label, press, null);
    }

    public KraftButton(int x, int y, int width, int height, Component label,
                       OnPress press, Tooltip tooltip) {
        this(x, y, width, height, label, press, tooltip, () -> false);
    }

    public KraftButton(int x, int y, int width, int height, Component label,
                       OnPress press, Tooltip tooltip, BooleanSupplier selected) {
        super(x, y, width, height, label, press, DEFAULT_NARRATION);
        if (tooltip != null) setTooltip(tooltip);
        this.selected = selected;
    }

    @Override public void onClick(MouseButtonEvent event, boolean doubled) {
        pressed = true;
        super.onClick(event, doubled);
    }

    @Override public void onRelease(MouseButtonEvent event) {
        pressed = false;
        super.onRelease(event);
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

    protected boolean scaleLongLabel() { return false; }

    @Override protected void renderContents(GuiGraphics pose, int mouseX, int mouseY, float partial) {
        int x = getX(), y = getY();
        boolean hover = (isHovered()||isFocused());
        String label = getMessage().getString();
        boolean lit = selected.getAsBoolean() || label.startsWith("> ") || label.startsWith("› ") || label.startsWith("[✓]");
        boolean down = active && hover && pressed ;
        int base = faceColor(lit);
        int edge = !active ? KraftGui.tint(faceColor(false), 28)
                : hover || lit ? accentColor() : KraftGui.tint(base, 58);
        int face = !active ? KraftGui.tint(faceColor(false), -17)
                : KraftGui.tint(base, down ? -13 : hover ? 14 : 0);
        pose.fill(x, y, x + width, y + height, edge);
        pose.fill(x + 1, y + 1, x + width - 1, y + height - 1, face);
        pose.fill(x + 2, y + 2, x + width - 2, y + 3, KraftGui.tint(face, down ? -18 : 16));
        pose.fill(x + 2, y + height - 3, x + width - 2, y + height - 2, KraftGui.tint(face, down ? 16 : -18));
        renderLabel(pose, x, y, label, lit);
    }

    protected void renderLabel(GuiGraphics pose, int x, int y, String label, boolean lit) {
        var font = Minecraft.getInstance().font;
        int color = active ? textColor(lit) : 0xFFC5BEB3;
        int baseline = y + (height - 8) / 2;
        if (scaleLongLabel() && font.width(label) > width - 4) {
            float scale = (width - 4F) / font.width(label);
            pose.pose().pushMatrix();
            pose.pose().translate(x + width / 2F, baseline + (1 - scale) * 4);
            pose.pose().scale(scale);
            pose.drawCenteredString(font,label,0,0,color);
            pose.pose().popMatrix();
            return;
        }
        String fitted = KraftGui.fit(font, label, width - 4);
        if (labelShadow()) pose.drawCenteredString(font, fitted, x + width / 2, baseline, color);
        else pose.drawString(font, fitted, x + (width - font.width(fitted)) / 2, baseline, color, false);
    }
}
