package br.com.kraftcity.employment.client;

import br.com.kraftcity.client.gui.KraftButton;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

/** The recruitment control occupies the same header corner on each workplace screen. */
public final class HireResidentButton extends KraftButton {
    private static final Component LABEL = Component.literal("Contratar residente");
    private static final int SILHOUETTE = 0xFF080808;

    public HireResidentButton(int panelX, int panelY, Runnable action) {
        super(panelX + 8, panelY + 5, 16, 16, LABEL, button -> action.run(), Tooltip.create(LABEL));
    }

    @Override
    protected void renderLabel(GuiGraphics pose, int x, int y, String label, boolean lit) {
        pose.fill(x + 5, y + 3, x + 11, y + 12, SILHOUETTE);
        pose.fill(x + 4, y + 5, x + 12, y + 10, SILHOUETTE);
        pose.fill(x + 7, y + 7, x + 9, y + 14, SILHOUETTE);
    }
}
