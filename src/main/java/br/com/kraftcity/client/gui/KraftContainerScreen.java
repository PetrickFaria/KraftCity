package br.com.kraftcity.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Matrix4f;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;

/** Keeps vanilla slots and input in one coordinate system when a large panel must fit a small viewport. */
public abstract class KraftContainerScreen<T extends AbstractContainerMenu> extends AbstractContainerScreen<T> {
    private float fit = 1;

    protected KraftContainerScreen(T menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Override protected void init() {
        super.init();
        fit = Math.min(1, Math.min(Math.max(1, width - 4) / (float) imageWidth,
                Math.max(1, height - 4) / (float) imageHeight));
    }

    @Override public final void render(PoseStack pose, int mouseX, int mouseY, float partial) {
        renderBackground(pose);
        if (fit == 1) {
            renderPanel(pose, mouseX, mouseY, partial);
            return;
        }
        // Items and slot decorations use Minecraft's model-view stack, separate from pose.
        // Scaling the GUI projection keeps both rendering paths aligned.
        var projection = RenderSystem.getProjectionMatrix();
        var fitted = Matrix4f.createScaleMatrix(fit, fit, 1);
        fitted.multiply(projection);
        RenderSystem.setProjectionMatrix(fitted);
        try {
            renderPanel(pose, (int) Math.floor(panelX(mouseX)), (int) Math.floor(panelY(mouseY)), partial);
        } finally {
            RenderSystem.setProjectionMatrix(projection);
        }
    }

    protected void renderPanel(PoseStack pose, int mouseX, int mouseY, float partial) {
        super.render(pose, mouseX, mouseY, partial);
    }

    public final double screenX(double x) { return width / 2.0 + (x - width / 2.0) * fit; }
    public final double screenY(double y) { return height / 2.0 + (y - height / 2.0) * fit; }
    private double panelX(double x) { return width / 2.0 + (x - width / 2.0) / fit; }
    private double panelY(double y) { return height / 2.0 + (y - height / 2.0) / fit; }

    @Override public int getGuiLeft() { return (int) Math.floor(screenX(leftPos)); }
    @Override public int getGuiTop() { return (int) Math.floor(screenY(topPos)); }
    @Override public int getXSize() { return (int) Math.ceil(screenX(leftPos + imageWidth)) - getGuiLeft(); }
    @Override public int getYSize() { return (int) Math.ceil(screenY(topPos + imageHeight)) - getGuiTop(); }

    @Override public final boolean mouseClicked(double x, double y, int button) {
        return panelClicked(panelX(x), panelY(y), button);
    }
    protected boolean panelClicked(double x, double y, int button) { return super.mouseClicked(x, y, button); }

    @Override public final boolean mouseReleased(double x, double y, int button) {
        return panelReleased(panelX(x), panelY(y), button);
    }
    protected boolean panelReleased(double x, double y, int button) { return super.mouseReleased(x, y, button); }

    @Override public final boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return panelDragged(panelX(x), panelY(y), button, dx / fit, dy / fit);
    }
    protected boolean panelDragged(double x, double y, int button, double dx, double dy) {
        return super.mouseDragged(x, y, button, dx, dy);
    }

    @Override public final boolean mouseScrolled(double x, double y, double delta) {
        return panelScrolled(panelX(x), panelY(y), delta);
    }
    protected boolean panelScrolled(double x, double y, double delta) { return super.mouseScrolled(x, y, delta); }
}
