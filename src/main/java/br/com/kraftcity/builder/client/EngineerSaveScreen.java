package br.com.kraftcity.builder.client;

import br.com.kraftcity.builder.BuilderNetwork;
import br.com.kraftcity.client.gui.KraftButton;
import br.com.kraftcity.client.gui.KraftGui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import java.util.UUID;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

public final class EngineerSaveScreen extends Screen {
    private final UUID token;
    private final BlockPos size;
    private final long volume;
    private EditBox name;
    private Button save;
    private int left, top, panel;
    private boolean saving, closed;
    private String error = "";

    EngineerSaveScreen(UUID token, BlockPos size, long volume) {
        super(Component.literal("Papel do Engenheiro"));
        this.token = token;
        this.size = size;
        this.volume = volume;
    }

    @Override protected void init() {
        panel = Math.min(304, width - 12);
        left = (width - panel) / 2;
        top = (height - 110) / 2;
        String previous = name == null ? "" : name.getValue();
        name = addRenderableWidget(new EditBox(font, left + 8, top + 49, panel - 16, 18,
            Component.literal("Nome do esquema")));
        name.setMaxLength(80);
        name.setValue(previous);
        name.setEditable(!saving);
        setInitialFocus(name);
        int buttons = panel - 24;
        int buttonWidth = buttons / 3;
        save = addRenderableWidget(new KraftButton(left + 8, top + 87, buttonWidth, 18,
            Component.literal("Salvar"), button -> submit()));
        save.active = !saving && !previous.isBlank();
        name.setResponder(text -> {
            error = "";
            save.active = !saving && !text.isBlank();
        });
        addRenderableWidget(new KraftButton(left + 12 + buttonWidth, top + 87, buttonWidth, 18,
            Component.literal("Voltar"), button -> onClose()));
        addRenderableWidget(new KraftButton(left + 16 + 2 * buttonWidth, top + 87, buttons - 2 * buttonWidth, 18,
            Component.literal("Cancelar"), button -> {
                closeSelection(BuilderNetwork.ENGINEER_CANCEL);
                super.onClose();
            }));
    }

    private void submit() {
        if (saving || name.getValue().isBlank()) return;
        saving = true;
        error = "";
        name.setEditable(false);
        save.active = false;
        EngineerPaperClient.send(BuilderNetwork.ENGINEER_SAVE, token + "|" + name.getValue());
    }

    void result(UUID request, boolean saved, String error) {
        if (!token.equals(request)) return;
        if (saved) {
            closed = true;
            minecraft.gui.setScreen(null);
            return;
        }
        saving = false;
        this.error = error;
        name.setEditable(true);
        save.active = !name.getValue().isBlank();
    }

    @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        int key = event.key();
        if (event.isConfirmation()) {
            submit();
            return true;
        }
        if (minecraft.options.keyInventory.matches(event)
                && (!name.isFocused() || event.isEscape())) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override public void onClose() {
        closeSelection(BuilderNetwork.ENGINEER_BACK);
        super.onClose();
    }

    @Override public void removed() {
        closeSelection(BuilderNetwork.ENGINEER_BACK);
        super.removed();
    }

    private void closeSelection(int operation) {
        if (closed) return;
        closed = true;
        EngineerPaperClient.send(operation, token.toString());
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void extractRenderState(GuiGraphicsExtractor pose) {
        int mouseX = pose.mouseX(), mouseY = pose.mouseY();
        KraftGui.panel(pose, left, top, panel, 110);
        KraftGui.header(pose, left, top, panel, 17);
        pose.centeredText(font, title.getString(), width / 2, top + 5, KraftGui.TEXT);
        String sizeText = EngineerPaperClient.dimensions(size) + " · " + volume + " posições";
        pose.text(font, KraftGui.fit(font, sizeText, panel - 16), left + 8, top + 22, KraftGui.SECONDARY);
        pose.text(font, "Nome do esquema", left + 8, top + 37, KraftGui.TEXT);
        String status = saving ? "Capturando blocos..." : error;
        if (!status.isEmpty())
            pose.text(font, KraftGui.fit(font, status, panel - 16), left + 8, top + 72, saving ? KraftGui.TEXT : 0xFFFFAD80);
        super.extractRenderState(pose);
        if (!error.isEmpty() && mouseY >= top + 70 && mouseY <= top + 84 && mouseX >= left && mouseX <= left + panel)
            pose.setTooltipForNextFrame(font, font.split(Component.literal(error), panel - 16), mouseX, mouseY);
    }
}
