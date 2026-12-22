package br.com.kraftcity.employment.client;

import br.com.kraftcity.client.gui.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class DiscardBindingButton {
    public static Button create(int x, int y, int width, Screen parent, boolean linked, Runnable bind, Runnable unlink) {
        return new KraftButton(x, y, width, 18, Component.literal(linked ? "Desvincular Baú" : "Vincular Baú"), button -> {
            select(parent, linked, "Baú de Descarte", bind, unlink);
        });
    }

    public static void select(Screen parent, boolean linked, String label, Runnable bind, Runnable unlink) {
        if (!linked) {
            bind.run();
            return;
        }
        var minecraft = Minecraft.getInstance();
        minecraft.gui.setScreen(new KraftConfirmScreen(confirmed -> {
            minecraft.gui.setScreen(parent);
            if (confirmed) unlink.run();
        }, Component.literal(label), Component.literal("Os itens permanecem no contêiner."),
                Component.literal("Desvincular"), Component.literal("Cancelar"), Component.literal("Trocar Baú"), () -> {
                    minecraft.gui.setScreen(parent);
                    bind.run();
                }));
    }

    private DiscardBindingButton() {}
}
