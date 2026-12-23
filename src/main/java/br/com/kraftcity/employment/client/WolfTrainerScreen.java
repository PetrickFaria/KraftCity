package br.com.kraftcity.employment.client;

import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.client.gui.KraftButton;
import br.com.kraftcity.client.gui.KraftGui;
import br.com.kraftcity.employment.WorkMenu;
import br.com.kraftcity.employment.WorkNetwork;
import br.com.kraftcity.industry.IndustryNetwork;
import br.com.kraftcity.military.client.CreatureBlacklistScreen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class WolfTrainerScreen extends Screen {
    private final WorkScreen previous;
    private final WorkMenu menu;

    WolfTrainerScreen(WorkScreen previous,WorkMenu menu){
        super(Component.literal("Lobos do Adestrador"));
        this.previous=previous;
        this.menu=menu;
    }

    @Override protected void init(){
        int x=width/2-112,y=height/2-62;
        addRenderableWidget(new KraftButton(x,y+24,224,18,Component.literal("Blacklist"),b->minecraft.setScreen(
            new CreatureBlacklistScreen(this,"Voltar ao adestrador",()->send(3,""),id->send(0,id),false))));
        addRenderableWidget(new KraftButton(x,y+48,110,18,Component.literal("Coleira anterior"),b->send(1,"")));
        addRenderableWidget(new KraftButton(x+114,y+48,110,18,Component.literal("Próxima coleira"),b->send(2,"")));
        addRenderableWidget(new KraftButton(x+54,y+72,116,18,Component.literal("Voltar"),b->onClose()));
    }

    public static void receive(IndustryNetwork.TrainerCatalog catalog){
        var client=Minecraft.getInstance();
        if(client.player!=null&&client.player.containerMenu instanceof WorkMenu menu
                &&menu.profession==Profession.WOLF_TRAINER&&menu.containerId==catalog.menu()
                &&menu.stationId.equals(catalog.station())&&client.screen instanceof CreatureBlacklistScreen blacklist)
            blacklist.receive(catalog.entries());
    }

    private void send(int command,String mob){
        ClientPacketDistributor.sendToServer(new IndustryNetwork.TrainerPolicy(menu.containerId,menu.stationId,command,mob));
    }

    @Override public void render(GuiGraphics pose, int mouseX, int mouseY, float partial){

        int left=width/2-120, top=height/2-70;
        KraftGui.panel(pose,left,top,240,106);
        KraftGui.header(pose,left,top,240,22);
        pose.drawCenteredString(font,title,width/2,top+8,KraftGui.TEXT);
        super.render(pose, mouseX, mouseY, partial);
    }

    @Override public void onClose(){minecraft.setScreen(previous);}
}
