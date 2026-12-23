package br.com.kraftcity.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.Font;

public final class KraftGui {
    private static final int PANEL = 0xFF59442E;
    private static final int INSET = 0xFF3A2F24;
    private static final int SLOT = 0xFFB18A5E;
    static final int CONTROL = 0xFF174C2E;
    public static final int ACCENT = 0xFF83D29A;

    public static final int TEXT = 0xFFFFF1D9;
    public static final int SECONDARY = 0xFFE1D5C1;
    public static final int PAGE_WIDTH = 20;
    public static final int PAGE_HEIGHT = 15;
    public static final int PAGE_RIGHT = 8;
    public static final int PAGE_TOP = 5;
    public static final int CONTROL_HEIGHT = 18;
    public static final int ADMIN_STEP = 26;
    private static final int FRAME = 0xFF251E18;

    private KraftGui() {}

    public static void panel(GuiGraphics pose, int x, int y, int width, int height) {
        pose.fill(x, y, x + width, y + height, FRAME);
        pose.fill(x + 2, y + 2, x + width - 2, y + height - 2, tint(PANEL, 25));
        pose.fill(x + 3, y + 3, x + width - 3, y + height - 3, PANEL);
        pose.fill(x + 3, y + height - 4, x + width - 3, y + height - 2, tint(PANEL, -22));
    }

    public static void header(GuiGraphics pose, int x, int y, int width, int height) {
        pose.fill(x + 4, y + 4, x + width - 4, y + height, INSET);
        pose.fill(x + 4, y + height - 1, x + width - 4, y + height, tint(ACCENT, -63));
    }

    public static void well(GuiGraphics pose, int x, int y, int width, int height) {
        pose.fill(x, y, x + width, y + height, INSET);
        pose.fill(x + 1, y + height - 1, x + width - 1, y + height, tint(PANEL, 26));
    }

    /** x and y are the item origin used by Minecraft's own Slot. */
    public static void slot(GuiGraphics pose, int x, int y) {
        pose.fill(x - 1, y - 1, x + 17, y + 17, INSET);
        pose.fill(x, y, x + 16, y + 16, SLOT);
        pose.fill(x, y, x + 16, y + 1, tint(SLOT, -28));
        pose.fill(x, y + 15, x + 16, y + 16, tint(SLOT, 24));
    }

    public static void progress(GuiGraphics pose, int x, int y, int width, int height,
                                int current, int total) {
        pose.fill(x, y, x + width, y + height, FRAME);
        int filled = (int) ((long) (width - 2) * Math.min(total, Math.max(0, current)) / Math.max(1, total));
        if (filled > 0) {
            pose.fill(x + 1, y + 1, x + 1 + filled, y + height - 1, ACCENT);
            pose.fill(x + 1, y + 1, x + 1 + filled, y + 2, tint(ACCENT, 29));
        }
    }

    public static String fit(Font font, String text, int width) {
        if (font.width(text) <= width) return text;
        if (width < font.width("…")) return "";
        return font.plainSubstrByWidth(text, width - font.width("…")).stripTrailing() + "…";
    }

    static int tint(int color, int amount) {
        int red = channel((color >> 16 & 255) + amount);
        int green = channel((color >> 8 & 255) + amount);
        int blue = channel((color & 255) + amount);
        return (color & 0xFF000000) | (red << 16) | (green << 8) | blue;
    }

    private static int channel(int value) {
        return Math.min(255, Math.max(0, value));
    }
    public static void renderWidget(Renderable widget, GuiGraphics graphics) {
        var pointer = (GuiPanelTransform) graphics;
        float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
        widget.render(graphics, pointer.kraftcity$mouseX(), pointer.kraftcity$mouseY(), partial);
    }
}
