package br.com.kraftcity.client.gui;

import net.minecraft.client.gui.GuiGraphics;
import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class KraftConfirmScreen extends Screen {
    private final Component explanation;
    private final BooleanConsumer callback;
    private final Component yesButton;
    private final Component noButton;
    private final Component alternate;
    private final Runnable alternateAction;
    private int left, top, panelWidth, panelHeight;
    private int buttonY;

    public KraftConfirmScreen(BooleanConsumer callback, Component heading, Component explanation,
                              Component yes, Component no) {
        this(callback,heading,explanation,yes,no,null,null);
    }

    public KraftConfirmScreen(BooleanConsumer callback, Component heading, Component explanation,
                              Component yes, Component no, Component alternate, Runnable alternateAction) {
        super(heading);
        this.callback = callback;
        this.yesButton = yes;
        this.noButton = no;
        this.explanation = explanation;
        this.alternate = alternate;
        this.alternateAction = alternateAction;
    }

    @Override protected void init() {
        panelWidth = Math.min(300, width - 12);
        int lines = explanation.getString().isEmpty() ? 0 : font.split(explanation, panelWidth - 24).size();
        buttonY = 35 + lines * 10;
        panelHeight = buttonY + 29 + (alternate == null ? 0 : 22);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        int buttonWidth = (panelWidth - 30) / 2;
        if (alternate != null) {
            addRenderableWidget(new KraftButton(left + 12, top + buttonY, panelWidth - 24, 18,
                    alternate, b -> alternateAction.run()));
            buttonY += 22;
        }
        addRenderableWidget(new KraftButton(left + 12, top + buttonY, buttonWidth, 18, yesButton, b -> callback.accept(true)));
        addRenderableWidget(new KraftButton(left + panelWidth - 12 - buttonWidth, top + buttonY,
                buttonWidth, 18, noButton, b -> callback.accept(false)));
    }

    @Override public void onClose() { callback.accept(false); }

    @Override public void render(GuiGraphics pose, int mouseX, int mouseY, float partial) {
        KraftGui.panel(pose, left, top, panelWidth, panelHeight);
        KraftGui.header(pose, left, top, panelWidth, 25);
        pose.drawCenteredString(font, KraftGui.fit(font, title.getString(), panelWidth - 22),
                width / 2, top + 11, KraftGui.TEXT);
        if (!explanation.getString().isEmpty()) {
            var lines = font.split(explanation, panelWidth - 24);
            for (int i = 0; i < lines.size(); i++)
                pose.drawCenteredString(font, lines.get(i), width / 2, top + 31 + i * 10, KraftGui.SECONDARY);
        }
        super.render(pose, mouseX, mouseY, partial);
    }
}
