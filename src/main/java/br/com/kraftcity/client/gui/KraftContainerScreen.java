package br.com.kraftcity.client.gui;

import java.util.Optional;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.components.inventory.SlotGroup;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;

/** Renders native slots, labels, and controls on the same scale and maps input back to their coordinates. */
public abstract class KraftContainerScreen<T extends AbstractContainerMenu> extends AbstractContainerScreen<T> {
    private float fit = 1;

    protected KraftContainerScreen(T menu, Inventory inventory, Component title, int width, int height) {
        super(menu, inventory, title, width, height);
    }

    @Override
    protected void init() {
        super.init();
        fit = Math.min(1, Math.min(Math.max(1, width - 4) / (float) imageWidth,
                Math.max(1, height - 4) / (float) imageHeight));
    }

    @Override
    protected void clearWidgets() {
        super.clearWidgets();
        updateSlotWidgets();
    }

    @Override
    public final void extractRenderState(GuiGraphicsExtractor graphics) {
        if (fit == 1F) {
            renderPanel(graphics, graphics.mouseX(), graphics.mouseY(), graphics.partialTicks());
            return;
        }
        float centerX = width / 2F;
        float centerY = height / 2F;
        var transform = (GuiPanelTransform) graphics;
        graphics.pose().pushMatrix();
        graphics.pose().translate(centerX, centerY).scale(fit).translate(-centerX, -centerY);
        transform.kraftcity$fitPanel(fit, centerX, centerY);
        try {
            renderPanel(graphics, graphics.mouseX(), graphics.mouseY(), graphics.partialTicks());
        } finally {
            transform.kraftcity$restorePanel();
            graphics.pose().popMatrix();
        }
    }

    protected void renderPanel(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial) {
        renderBg(graphics, partial, mouseX, mouseY);
        super.extractRenderState(graphics);
    }

    protected abstract void renderBg(GuiGraphicsExtractor graphics, float partial, int mouseX, int mouseY);

    protected abstract void renderLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY);

    @Override
    protected final void extractLabels(GuiGraphicsExtractor graphics) {
        renderLabels(graphics, graphics.mouseX(), graphics.mouseY());
    }

    public final double screenX(double x) { return width / 2.0 + (x - width / 2.0) * fit; }
    public final double screenY(double y) { return height / 2.0 + (y - height / 2.0) * fit; }
    private double panelX(double x) { return width / 2.0 + (x - width / 2.0) / fit; }
    private double panelY(double y) { return height / 2.0 + (y - height / 2.0) / fit; }

    @Override public int getGuiLeft() { return (int) Math.floor(screenX(leftPos)); }
    @Override public int getGuiTop() { return (int) Math.floor(screenY(topPos)); }
    @Override public int getXSize() { return (int) Math.ceil(screenX(leftPos + imageWidth)) - getGuiLeft(); }
    @Override public int getYSize() { return (int) Math.ceil(screenY(topPos + imageHeight)) - getGuiTop(); }

    private MouseButtonEvent panelEvent(MouseButtonEvent event) {
        return fit == 1F ? event : new MouseButtonEvent(panelX(event.x()), panelY(event.y()), event.buttonInfo());
    }

    @Override public Optional<GuiEventListener> getChildAt(double x, double y) {
        for (var child : children()) {
            if (!child.isMouseOver(x, y)) continue;
            // Native groups cover the entire slot grid, including gaps and inactive slots.
            // Controls drawn in those gaps still need to receive pointer input.
            if (child instanceof SlotGroup group
                    && group.children().stream().noneMatch(slot -> slot.isActive() && slot.isMouseOver(x, y))) continue;
            return Optional.of(child);
        }
        return Optional.empty();
    }

    @Override public final boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        return panelClicked(panelEvent(event), doubled);
    }
    protected boolean panelClicked(MouseButtonEvent event, boolean doubled) {
        return super.mouseClicked(event, doubled);
    }

    @Override public final boolean mouseReleased(MouseButtonEvent event) {
        return panelReleased(panelEvent(event));
    }
    protected boolean panelReleased(MouseButtonEvent event) { return super.mouseReleased(event); }

    @Override public final boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        return panelDragged(panelEvent(event), dx / fit, dy / fit);
    }
    protected boolean panelDragged(MouseButtonEvent event, double dx, double dy) {
        return super.mouseDragged(event, dx, dy);
    }

    @Override public final boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        return panelScrolled(panelX(x), panelY(y), horizontal, vertical);
    }
    protected boolean panelScrolled(double x, double y, double horizontal, double vertical) {
        return super.mouseScrolled(x, y, horizontal, vertical);
    }
}
