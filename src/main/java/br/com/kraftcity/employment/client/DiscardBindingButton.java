package br.com.kraftcity.employment.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class DiscardBindingButton {
    public static Button create(int x, int y, int width, Screen parent, boolean linked, Runnable bind, Runnable unlink) {
        return new Button(x, y, width, 18, Component.literal(linked ? "Desvincular Baú" : "Vincular Baú"), button -> {
            if (!linked) {
                bind.run();
                return;
            }
            var minecraft = Minecraft.getInstance();
            minecraft.setScreen(new ConfirmScreen(confirmed -> {
                minecraft.setScreen(parent);
                if (confirmed) unlink.run();
            }, Component.literal("Desvincular o Baú de Descarte?"),
                Component.literal("Os itens permanecem no contêiner."),
                Component.literal("Desvincular"), Component.literal("Cancelar")));
        });
    }

    private DiscardBindingButton() {}
}
