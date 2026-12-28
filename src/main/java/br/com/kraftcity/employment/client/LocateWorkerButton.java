package br.com.kraftcity.employment.client;

import br.com.kraftcity.client.gui.KraftButton;
import br.com.kraftcity.employment.WorkerLocator;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

public final class LocateWorkerButton extends KraftButton {
    public LocateWorkerButton(int x, int y, int width, int menu, UUID station, UUID member, boolean employed) {
        super(x,y,width,18,Component.translatable("gui.kraftcity.show_worker"),
                button -> ClientPacketDistributor.sendToServer(new WorkerLocator.Select(menu,station,member)));
        active = employed;
    }

    @Override protected boolean scaleLongLabel() { return true; }
}
