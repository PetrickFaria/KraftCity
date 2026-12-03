package br.com.kraftcity.employment.client;

import br.com.kraftcity.employment.WorkMenu;
import br.com.kraftcity.employment.WorkNetwork;
import br.com.kraftcity.industry.IndustryNetwork;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class WolfTrainerScreen extends Screen {
    private final WorkScreen previous;
    private final WorkMenu menu;
    private EditBox type;

    WolfTrainerScreen(WorkScreen previous,WorkMenu menu){
        super(Component.literal("Lobos do Adestrador"));
        this.previous=previous;
        this.menu=menu;
    }

    @Override protected void init(){
        int x=width/2-112,y=height/2-62;
        type=new EditBox(font,x,y+24,224,20,Component.literal("Identificador da criatura"));
        type.setMaxLength(128);
        type.setSuggestion("minecraft:creeper");
        type.setResponder(value->type.setSuggestion(value.isEmpty()?"minecraft:creeper":""));
        addRenderableWidget(type);
        addRenderableWidget(new Button(x,y+48,112,20,Component.literal("Alternar na Blacklist"),b->send(0,type.getValue().trim())));
        addRenderableWidget(new Button(x+116,y+48,108,20,Component.literal("Ver Blacklist"),b->send(3,"")));
        addRenderableWidget(new Button(x,y+72,112,20,Component.literal("Coleira anterior"),b->send(1,"")));
        addRenderableWidget(new Button(x+116,y+72,108,20,Component.literal("Próxima coleira"),b->send(2,"")));
        addRenderableWidget(new Button(x+54,y+96,116,20,Component.literal("Voltar"),b->onClose()));
    }

    private void send(int command,String mob){
        WorkNetwork.CHANNEL.sendToServer(new IndustryNetwork.TrainerPolicy(menu.containerId,menu.stationId,command,mob));
    }

    @Override public void render(PoseStack pose,int mouseX,int mouseY,float tick){
        renderBackground(pose);
        drawCenteredString(pose,font,title,width/2,height/2-62,0xFFFFFF);
        super.render(pose,mouseX,mouseY,tick);
    }

    @Override public void tick(){type.tick();}
    @Override public void onClose(){minecraft.setScreen(previous);}
}
