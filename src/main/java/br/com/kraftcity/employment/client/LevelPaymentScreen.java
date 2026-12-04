package br.com.kraftcity.employment.client;

import br.com.kraftcity.employment.LevelPaymentMenu;
import br.com.kraftcity.client.gui.*;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

public final class LevelPaymentScreen extends KraftContainerScreen<LevelPaymentMenu> {
    private Button confirm;
    private final KraftGui.Theme theme;

    public LevelPaymentScreen(LevelPaymentMenu menu,Inventory inventory,Component title){
        super(menu,inventory,title);
        theme=KraftGui.Theme.valueOf(menu.profession.sector.name());
        imageWidth=176;
        imageHeight=198;
        inventoryLabelY=104;
    }

    @Override protected void init(){
        super.init();
        confirm=addRenderableWidget(new KraftButton(theme,leftPos+8,topPos+83,78,18,
                Component.literal(menu.current()==0?"Contratar":"Confirmar"),b->minecraft.gameMode.handleInventoryButtonClick(menu.containerId,0)));
        addRenderableWidget(new KraftButton(theme,leftPos+90,topPos+83,78,18,
                Component.literal("Cancelar"),b->minecraft.gameMode.handleInventoryButtonClick(menu.containerId,1)));
    }

    @Override protected void containerTick(){
        confirm.active=menu.completeSlots()>0;
    }

    @Override protected void renderLabels(PoseStack pose,int x,int y){
        drawCenteredString(pose,font,KraftGui.fit(font,title.getString(),160),imageWidth/2,8,KraftGui.TEXT);
        font.draw(pose,playerInventoryTitle,inventoryLabelX,inventoryLabelY,0xFFF1D9A9);
        drawCenteredString(pose,font,KraftGui.fit(font,menu.resident+" · "+menu.profession.label,158),imageWidth/2,23,KraftGui.SECONDARY);
        int size=menu.current()==0?5:1;
        for(int i=0;i<size;i++)drawCenteredString(pose,font,"Lv"+(menu.current()+i+1),
                menu.current()==0?28+i*30:88,36,0xFFFFFF);
        int complete=menu.completeSlots();
        String status=menu.deposited()+" inseridas · "+(complete==0?"mínimo 10":"Lv"+(menu.current()+complete)
                +" · custo "+(complete*LevelPaymentMenu.COST));
        drawCenteredString(pose,font,status,88,69,0xFFFFFF);
    }

    @Override protected void renderBg(PoseStack pose,float partial,int x,int y){
        KraftGui.panel(pose,theme,leftPos,topPos,imageWidth,imageHeight);
        KraftGui.header(pose,theme,leftPos,topPos,imageWidth,20);
        KraftGui.well(pose,theme,leftPos+8,topPos+34,imageWidth-16,47);
        for(var slot:menu.slots)if(slot.isActive())KraftGui.slot(pose,theme,leftPos+slot.x,topPos+slot.y);
    }

    @Override protected void renderPanel(PoseStack pose,int x,int y,float partial){
        super.renderPanel(pose,x,y,partial);
        renderTooltip(pose,x,y);
    }
}
