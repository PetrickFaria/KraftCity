package br.com.kraftcity.employment.client;

import br.com.kraftcity.employment.LevelPaymentMenu;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.aquarium.AquaristWork;
import br.com.kraftcity.builder.BuilderWork;
import br.com.kraftcity.client.gui.*;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

public final class LevelPaymentScreen extends KraftContainerScreen<LevelPaymentMenu> {
    private Button confirm;

    public LevelPaymentScreen(LevelPaymentMenu menu,Inventory inventory,Component title){
        super(menu,inventory,title);
        imageWidth=176;
        imageHeight=198;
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

    @Override protected void renderLabels(PoseStack pose,int x,int y){
        drawCenteredString(pose,font,KraftGui.fit(font,title.getString(),160),imageWidth/2,8,KraftGui.TEXT);
        font.draw(pose,playerInventoryTitle,inventoryLabelX,inventoryLabelY,0xFFF1D9A9);
        drawCenteredString(pose,font,KraftGui.fit(font,menu.resident+" · "+menu.profession.label,158),imageWidth/2,23,KraftGui.SECONDARY);
        drawCenteredString(pose,font,levelLabel(),88,34,0xFFFFFF);
        drawCenteredString(pose,font,KraftGui.fit(font,progressLabel(),156),88,44,KraftGui.SECONDARY);
        String payment="No slot "+menu.deposited()+"/"+menu.price()+" esmeraldas";
        drawCenteredString(pose,font,payment,88,73,0xFFFFFF);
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
                return AquaristWork.experienceRequirement(menu.current(),menu.experience());
            if(menu.builderLevel())
                return BuilderWork.experienceText(menu.builtBlocks(),menu.experienceFraction())+"/"+goal+" XP";
            if(goal>0)return menu.experience()+"/"+goal+(menu.profession==Profession.FISHERMAN?" peixes":" XP");
        }
        return menu.current()>=5?"":"Deposite as esmeraldas";
    }

    @Override protected void renderBg(PoseStack pose,float partial,int x,int y){
        KraftGui.panel(pose,leftPos,topPos,imageWidth,imageHeight);
        KraftGui.header(pose,leftPos,topPos,imageWidth,20);
        KraftGui.well(pose,leftPos+8,topPos+32,imageWidth-16,49);
        for(var slot:menu.slots)if(slot.isActive())KraftGui.slot(pose,leftPos+slot.x,topPos+slot.y);
    }

    @Override protected void renderPanel(PoseStack pose,int x,int y,float partial){
        super.renderPanel(pose,x,y,partial);
        renderTooltip(pose,x,y);
    }
}
