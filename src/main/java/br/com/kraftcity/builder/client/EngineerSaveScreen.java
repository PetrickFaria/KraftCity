package br.com.kraftcity.builder.client;

import br.com.kraftcity.builder.BuilderNetwork;
import br.com.kraftcity.client.gui.KraftButton;
import br.com.kraftcity.client.gui.KraftGui;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.UUID;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

public final class EngineerSaveScreen extends Screen {
    private final UUID token;
    private final BlockPos size;
    private final long volume;
    private EditBox name;
    private Button save;
    private int left, top, panel;
    private boolean saving;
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
        int half = (panel - 20) / 2;
        save = addRenderableWidget(new KraftButton(left + 8, top + 87, half, 18,
            Component.literal("Salvar"), button -> submit()));
        save.active = !saving && !previous.isBlank();
        name.setResponder(text -> {
            error = "";
            save.active = !saving && !text.isBlank();
        });
        addRenderableWidget(new KraftButton(left + 12 + half, top + 87, panel - 20 - half, 18,
            Component.literal("Cancelar"), button -> onClose()));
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
            minecraft.setScreen(null);
            return;
        }
        saving = false;
        this.error = error;
        name.setEditable(true);
        save.active = !name.getValue().isBlank();
    }

    @Override public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            submit();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override public void onClose() {
        EngineerPaperClient.send(BuilderNetwork.ENGINEER_CANCEL, token.toString());
        super.onClose();
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void render(PoseStack pose, int mouseX, int mouseY, float partial) {
        KraftGui.panel(pose, left, top, panel, 110);
        KraftGui.header(pose, left, top, panel, 17);
        drawCenteredString(pose, font, title.getString(), width / 2, top + 5, KraftGui.TEXT);
        String sizeText = EngineerPaperClient.dimensions(size) + " · " + volume + " posições";
        font.draw(pose, KraftGui.fit(font, sizeText, panel - 16), left + 8, top + 22, KraftGui.SECONDARY);
        font.draw(pose, "Nome do esquema", left + 8, top + 37, KraftGui.TEXT);
        String status = saving ? "Capturando blocos..." : error;
        if (!status.isEmpty())
            font.draw(pose, KraftGui.fit(font, status, panel - 16), left + 8, top + 72, saving ? KraftGui.TEXT : 0xFFFFAD80);
        super.render(pose, mouseX, mouseY, partial);
        if (!error.isEmpty() && mouseY >= top + 70 && mouseY <= top + 84 && mouseX >= left && mouseX <= left + panel)
            renderTooltip(pose, font.split(Component.literal(error), panel - 16), mouseX, mouseY);
    }
}
