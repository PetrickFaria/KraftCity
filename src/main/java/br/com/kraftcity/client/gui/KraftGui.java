package br.com.kraftcity.client.gui;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiComponent;

public final class KraftGui extends GuiComponent {
    public enum Theme {
        RESIDENTIAL(0xFF59442E, 0xFF3A2F24, 0xFFB18A5E, 0xFF174C2E, 0xFF83D29A),
        INDUSTRIAL(0xFF5C4834, 0xFF382C22, 0xFFBA9D73, 0xFF493F34, 0xFFE9BF79),
        COMMERCIAL(0xFF314A63, 0xFF213447, 0xFFA2B8CB, 0xFF284D70, 0xFFA1D2FA),
        MILITARY(0xFF3E4D40, 0xFF29352B, 0xFFAAB79C, 0xFF592E2D, 0xFFF2978B),
        BUILDER(0xFF3E536B, 0xFF26384A, 0xFF9EAFBF, 0xFF30475E, 0xFFB5C9ED);

        final int panel, inset, slot, control, accent;
        Theme(int panel, int inset, int slot, int control, int accent) {
            this.panel = panel;
            this.inset = inset;
            this.slot = slot;
            this.control = control;
            this.accent = accent;
        }
    }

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

    public static void panel(PoseStack pose, Theme theme, int x, int y, int width, int height) {
        fill(pose, x, y, x + width, y + height, FRAME);
        fill(pose, x + 2, y + 2, x + width - 2, y + height - 2, tint(theme.panel, 25));
        fill(pose, x + 3, y + 3, x + width - 3, y + height - 3, theme.panel);
        fill(pose, x + 3, y + height - 4, x + width - 3, y + height - 2, tint(theme.panel, -22));
    }

    public static void header(PoseStack pose, Theme theme, int x, int y, int width, int height) {
        fill(pose, x + 4, y + 4, x + width - 4, y + height, theme.inset);
        fill(pose, x + 4, y + height - 1, x + width - 4, y + height, tint(theme.accent, -63));
    }

    public static void well(PoseStack pose, Theme theme, int x, int y, int width, int height) {
        fill(pose, x, y, x + width, y + height, theme.inset);
        fill(pose, x + 1, y + height - 1, x + width - 1, y + height, tint(theme.panel, 26));
    }

    /** x and y are the item origin used by Minecraft's own Slot. */
    public static void slot(PoseStack pose, Theme theme, int x, int y) {
        fill(pose, x - 1, y - 1, x + 17, y + 17, theme.inset);
        fill(pose, x, y, x + 16, y + 16, theme.slot);
        fill(pose, x, y, x + 16, y + 1, tint(theme.slot, -28));
        fill(pose, x, y + 15, x + 16, y + 16, tint(theme.slot, 24));
    }

    public static void progress(PoseStack pose, int x, int y, int width, int height,
                                int current, int total, int color) {
        fill(pose, x, y, x + width, y + height, FRAME);
        int filled = (int) ((long) (width - 2) * Math.min(total, Math.max(0, current)) / Math.max(1, total));
        if (filled > 0) {
            fill(pose, x + 1, y + 1, x + 1 + filled, y + height - 1, color);
            fill(pose, x + 1, y + 1, x + 1 + filled, y + 2, tint(color, 29));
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
}
