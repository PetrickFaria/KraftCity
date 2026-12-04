package br.com.kraftcity.employment.client;

import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.WorkMenu;
import br.com.kraftcity.employment.WorkNetwork;
import br.com.kraftcity.industry.IndustryNetwork;
import br.com.kraftcity.military.client.CreatureBlacklistScreen;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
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
        addRenderableWidget(new Button(x,y+24,224,20,Component.literal("Blacklist"),b->minecraft.setScreen(
            new CreatureBlacklistScreen(this,"Voltar ao adestrador",()->send(3,""),id->send(0,id)))));
        addRenderableWidget(new Button(x,y+48,112,20,Component.literal("Coleira anterior"),b->send(1,"")));
        addRenderableWidget(new Button(x+116,y+48,108,20,Component.literal("Próxima coleira"),b->send(2,"")));
        addRenderableWidget(new Button(x+54,y+72,116,20,Component.literal("Voltar"),b->onClose()));
    }

    public static void receive(IndustryNetwork.TrainerCatalog catalog){
        var client=Minecraft.getInstance();
        if(client.player!=null&&client.player.containerMenu instanceof WorkMenu menu
                &&menu.profession==Profession.WOLF_TRAINER&&menu.containerId==catalog.menu()
                &&menu.stationId.equals(catalog.station())&&client.screen instanceof CreatureBlacklistScreen blacklist)
            blacklist.receive(catalog.entries());
    }

    private void send(int command,String mob){
        WorkNetwork.CHANNEL.sendToServer(new IndustryNetwork.TrainerPolicy(menu.containerId,menu.stationId,command,mob));
    }

    @Override public void render(PoseStack pose,int mouseX,int mouseY,float tick){
        renderBackground(pose);
        drawCenteredString(pose,font,title,width/2,height/2-62,0xFFFFFF);
        super.render(pose,mouseX,mouseY,tick);
    }

    @Override public void onClose(){minecraft.setScreen(previous);}
}
