package br.com.kraftcity.employment.client;

import br.com.kraftcity.employment.LevelPaymentMenu;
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
        if(menu.builderLevel()){
            int goal=br.com.kraftcity.builder.BuilderWork.levelGoal(menu.current());
            String earned=br.com.kraftcity.builder.BuilderWork.experienceText(menu.builtBlocks(),menu.experienceFraction());
            String progress=goal==0?"Nível máximo":(earned+" de "+goal+" XP");
            drawCenteredString(pose,font,KraftGui.fit(font,progress,154),88,36,0xFFFFFF);
            String payment=goal==0?"Lv5":menu.builtBlocks()<goal
                ?"Meta de XP pendente · custo 10"
                :menu.deposited()+"/10 esmeraldas · Lv"+(menu.current()+1);
            drawCenteredString(pose,font,KraftGui.fit(font,payment,154),88,69,0xFFFFFF);
            return;
        }
        drawCenteredString(pose,font,"Lv"+(menu.current()+1),88,36,0xFFFFFF);
        int complete=menu.completeSlots();
        String status=menu.deposited()+" inseridas · "+(complete==0?"mínimo "+menu.price():"Lv"+(menu.current()+complete)
                +" · custo "+menu.price());
        drawCenteredString(pose,font,status,88,69,0xFFFFFF);
    }

    @Override protected void renderBg(PoseStack pose,float partial,int x,int y){
        KraftGui.panel(pose,leftPos,topPos,imageWidth,imageHeight);
        KraftGui.header(pose,leftPos,topPos,imageWidth,20);
        KraftGui.well(pose,leftPos+8,topPos+34,imageWidth-16,47);
        for(var slot:menu.slots)if(slot.isActive())KraftGui.slot(pose,leftPos+slot.x,topPos+slot.y);
    }

    @Override protected void renderPanel(PoseStack pose,int x,int y,float partial){
        super.renderPanel(pose,x,y,partial);
        renderTooltip(pose,x,y);
    }
}
