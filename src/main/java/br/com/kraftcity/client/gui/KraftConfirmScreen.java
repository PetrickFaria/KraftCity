package br.com.kraftcity.client.gui;

import com.mojang.blaze3d.vertex.PoseStack;
import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.network.chat.Component;

public final class KraftConfirmScreen extends ConfirmScreen {
    private final KraftGui.Theme theme;
    private final Component explanation;
    private int left, top, panelWidth, panelHeight;
    private int buttonY;

    public KraftConfirmScreen(KraftGui.Theme theme, BooleanConsumer callback, Component heading, Component explanation,
                              Component yes, Component no) {
        super(callback, heading, explanation, yes, no);
        this.theme = theme;
        this.explanation = explanation;
    }

    @Override protected void addButtons(int ignored) {
        panelWidth = Math.min(300, width - 12);
        int lines = explanation.getString().isEmpty() ? 0 : font.split(explanation, panelWidth - 24).size();
        buttonY = 35 + lines * 10;
        panelHeight = buttonY + 29;
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        int buttonWidth = (panelWidth - 30) / 2;
        addExitButton(new KraftButton(theme, left + 12, top + buttonY, buttonWidth, 18, yesButton, b -> callback.accept(true)));
        addExitButton(new KraftButton(theme, left + panelWidth - 12 - buttonWidth, top + buttonY,
                buttonWidth, 18, noButton, b -> callback.accept(false)));
    }

    @Override public void render(PoseStack pose, int x, int y, float partial) {
        renderBackground(pose);
        KraftGui.panel(pose, theme, left, top, panelWidth, panelHeight);
        KraftGui.header(pose, theme, left, top, panelWidth, 25);
        drawCenteredString(pose, font, KraftGui.fit(font, title.getString(), panelWidth - 22),
                width / 2, top + 11, KraftGui.TEXT);
        if (!explanation.getString().isEmpty()) {
            var lines = font.split(explanation, panelWidth - 24);
            for (int i = 0; i < lines.size(); i++)
                drawCenteredString(pose, font, lines.get(i), width / 2, top + 31 + i * 10, KraftGui.SECONDARY);
        }
        for (var widget : renderables) widget.render(pose, x, y, partial);
    }
}
