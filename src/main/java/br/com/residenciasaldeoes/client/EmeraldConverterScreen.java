package br.com.residenciasaldeoes.client;

import br.com.kraftcity.client.gui.KraftButton;
import br.com.kraftcity.client.gui.KraftContainerScreen;
import br.com.kraftcity.client.gui.KraftGui;
import br.com.residenciasaldeoes.block.EmeraldChestBlockEntity;
import br.com.residenciasaldeoes.menu.EmeraldChestMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

public final class EmeraldConverterScreen extends KraftContainerScreen<EmeraldChestMenu> {
    private Button recover;

    public EmeraldConverterScreen(EmeraldChestMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 176, 182);
        inventoryLabelY = 88;
    }

    @Override protected void init() {
        super.init();
        recover = addRenderableWidget(new KraftButton(leftPos + 16, topPos + 65, 144, 17,
                Component.translatable("gui.residenciasaldeoes.converter_recover"),
                button -> minecraft.gameMode.handleInventoryButtonClick(menu.containerId, 0)));
        recover.visible = menu.hasLegacyItems();
    }

    @Override protected void containerTick() { recover.visible = menu.hasLegacyItems(); }

    @Override protected void renderLabels(GuiGraphics graphics, int x, int y) {
        graphics.drawCenteredString(font, title, imageWidth / 2, 7, KraftGui.TEXT);
        graphics.drawCenteredString(font, menu.accumulated() + " / " + EmeraldChestBlockEntity.COST, imageWidth / 2, 24, KraftGui.SECONDARY);
        graphics.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, KraftGui.TEXT);
    }

    @Override protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        KraftGui.panel(graphics, leftPos, topPos, imageWidth, imageHeight);
        KraftGui.header(graphics, leftPos, topPos, imageWidth, 19);
        KraftGui.well(graphics, leftPos + 45, topPos + 38, 86, 8);
        int width = Math.min(menu.accumulated(), EmeraldChestBlockEntity.COST) * 84 / EmeraldChestBlockEntity.COST;
        if (width > 0) graphics.fill(leftPos + 46, topPos + 39, leftPos + 46 + width, topPos + 45, 0xFF54C96A);
        for (var slot : menu.slots) KraftGui.slot(graphics, leftPos + slot.x, topPos + slot.y);
    }
}
