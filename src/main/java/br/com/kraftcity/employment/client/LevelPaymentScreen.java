package br.com.kraftcity.employment.client;

import br.com.kraftcity.employment.LevelPaymentMenu;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.aquarium.AquaristWork;
import br.com.kraftcity.builder.BuilderWork;
import br.com.kraftcity.client.gui.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

public final class LevelPaymentScreen extends KraftContainerScreen<LevelPaymentMenu> {
    private Button confirm;

    public LevelPaymentScreen(LevelPaymentMenu menu,Inventory inventory,Component title){
        super(menu,inventory,title, 176,
                198);
        inventoryLabelY=104;
    }

    @Override protected void init(){
        super.init();
        confirm=addRenderableWidget(new KraftButton(leftPos+8,topPos+83,78,18,
                Component.literal(menu.current()==0?"Contratar":"Confirmar"),b->minecraft.gameMode.handleInventoryButtonClick(menu.containerId,0)));
        confirm.active=menu.canConfirm();
        addRenderableWidget(new KraftButton(leftPos+90,topPos+83,78,18,
                Component.literal("Cancelar"),b->minecraft.gameMode.handleInventoryButtonClick(menu.containerId,1)));
    }

    @Override protected void containerTick(){
        confirm.active=menu.canConfirm();
    }

    @Override protected void renderLabels(GuiGraphics pose,int x,int y){
        pose.drawCenteredString(font,KraftGui.fit(font,title.getString(),160),imageWidth/2,8,KraftGui.TEXT);
        pose.drawString(font, playerInventoryTitle,inventoryLabelX,inventoryLabelY,0xFFF1D9A9);
        pose.drawCenteredString(font,KraftGui.fit(font,menu.resident+" · "+menu.professionLabel(),158),imageWidth/2,23,KraftGui.SECONDARY);
        pose.drawCenteredString(font,levelLabel(),88,34,0xFFFFFFFF);
        pose.drawCenteredString(font,KraftGui.fit(font,progressLabel(),156),88,44,KraftGui.SECONDARY);
        String payment="No slot "+menu.deposited()+"/"+menu.price()+" esmeraldas";
        pose.drawCenteredString(font,payment,88,73,0xFFFFFFFF);
    }

    public String levelLabel(){
        if(menu.current()==0)return "Contratação · Lv1";
        if(menu.current()>=5)return "Lv5 · Nível máximo";
        return "Atual Lv"+menu.current()+" → Próximo Lv"+menu.targetLevel();
    }

    public String progressLabel(){
        if(menu.current()>0&&menu.current()<5){
            int goal=menu.profession.experienceGoal(menu.current());
            if(menu.profession==Profession.AQUARIST)
                return AquaristWork.experienceText(menu.current(),menu.experience());
            if(menu.builderLevel())
                return BuilderWork.experienceText(menu.builtBlocks(),menu.experienceFraction())+"/"+goal+" blocos";
            if(goal>0)return menu.experience()+"/"+goal+(menu.profession==Profession.FISHERMAN?" peixes":" XP");
        }
        return menu.current()>=5?"":"Deposite as esmeraldas";
    }

    @Override protected void renderBg(GuiGraphics pose,float partial,int x,int y){
        KraftGui.panel(pose,leftPos,topPos,imageWidth,imageHeight);
        KraftGui.header(pose,leftPos,topPos,imageWidth,20);
        KraftGui.well(pose,leftPos+8,topPos+32,imageWidth-16,49);
        for(var slot:menu.slots)if(slot.isActive())KraftGui.slot(pose,leftPos+slot.x,topPos+slot.y);
    }

}
