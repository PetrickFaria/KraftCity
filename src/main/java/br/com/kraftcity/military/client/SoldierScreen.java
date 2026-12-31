package br.com.kraftcity.military.client;

import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import br.com.kraftcity.military.*;
import br.com.kraftcity.client.gui.KraftButton;
import br.com.kraftcity.client.gui.KraftContainerScreen;
import br.com.kraftcity.client.gui.KraftGui;
import br.com.kraftcity.employment.client.WorkerTextures;
import br.com.kraftcity.employment.client.LocateWorkerButton;
import net.minecraft.client.gui.GuiGraphics;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

public final class SoldierScreen extends KraftContainerScreen<SoldierMenu> {
    private boolean settings;
    private CreatureBlacklistScreen blacklist;
    private boolean panelOnly(){return settings;}
    public SoldierScreen(SoldierMenu m,Inventory inv,Component title){super(m,inv,title, 246,
                225);inventoryLabelX=42;inventoryLabelY=135;}
    public static void receive(MilitaryNetwork.State state){
        var mc=Minecraft.getInstance();
        if(mc.player==null||!(mc.player.containerMenu instanceof SoldierMenu menu)
                ||menu.containerId!=state.menu()||!menu.stationId.equals(state.station()))return;
        menu.state=state;
        if(!state.entries().isEmpty())menu.catalog=state.entries();
        if(mc.screen instanceof SoldierScreen screen)screen.buttons();
        else if(mc.screen instanceof CreatureBlacklistScreen panel&&!state.entries().isEmpty())panel.receive(state.entries());
    }
    @Override protected void init(){super.init();buttons();send(3,"");}
    private void send(int command,String value){ClientPacketDistributor.sendToServer(new MilitaryNetwork.Command(menu.containerId,menu.stationId,command,value));}
    private Button button(int x,int y,int w,String label,Runnable r){return addRenderableWidget(new KraftButton(leftPos+x,topPos+y,w,18,Component.literal(label),b->r.run()));}
    private void openBlacklist(){
        blacklist=new CreatureBlacklistScreen(this,"Voltar ao soldado",()->send(3,""),id->send(2,id));
        minecraft.setScreen(blacklist);
        blacklist.receive(menu.catalog);
    }
    private void buttons(){
        clearWidgets();
        var state=menu.state;
        addRenderableWidget(new KraftButton(leftPos+imageWidth-KraftGui.PAGE_RIGHT-KraftGui.PAGE_WIDTH,
            topPos+KraftGui.PAGE_TOP,KraftGui.PAGE_WIDTH,KraftGui.PAGE_HEIGHT,Component.literal(settings?"‹":"›"),
            b->{settings=!settings;buttons();}));
        if(settings){
            boolean employed=state!=null&&state.employed();
            if(employed){
                button(47,42,152,state.level()>=5?"Nível máximo":"Aumentar Nível",
                    ()->ClientPacketDistributor.sendToServer(new br.com.kraftcity.employment.WorkNetwork.Upgrade(menu.containerId,menu.stationId))).active=state.level()<5;
                button(47,68,152,"Aparência",()->ClientPacketDistributor.sendToServer(
                    new br.com.kraftcity.employment.WorkNetwork.Appearance(menu.containerId,menu.stationId)));
            }
            addRenderableWidget(new br.com.kraftcity.employment.client.LimitsButton(leftPos+47,topPos+94,152,18,
                menu.pos,br.com.kraftcity.logistics.LimitViews.System.MILITARY));
            if(employed){
                addRenderableWidget(br.com.kraftcity.employment.client.DiscardBindingButton.create(leftPos+47,topPos+120,152,this,state.discard()!=null,()->send(5,""),()->send(6,"")));
                addRenderableWidget(new KraftButton(leftPos+47,topPos+146,152,18,
                    Component.translatable("gui.kraftcity.dismiss"),b->ClientPacketDistributor.sendToServer(
                        new br.com.kraftcity.employment.WorkNetwork.Dismiss(menu.containerId,menu.stationId,state.epoch()))));
            }
            button(47,172,152,"Blacklist",this::openBlacklist);
            addRenderableWidget(new LocateWorkerButton(leftPos+47,topPos+196,152,
                    menu.containerId,menu.stationId,null,employed));
            return;
        }
        if (state != null && !state.employed())
            addRenderableWidget(new br.com.kraftcity.employment.client.HireResidentButton(leftPos,topPos,()->send(4,"")))
                    .active = menu.getCarried().isEmpty();
        boolean oldItems=java.util.stream.IntStream.range(9,32).anyMatch(i->!menu.inventory.getItem(i).isEmpty());
        if(oldItems||menu.legacyStorage)button(menu.legacyStorage?134:8,87,menu.legacyStorage?104:58,menu.legacyStorage?"Voltar ao estoque":"Recuperar",
            ()->{menu.legacyStorage=!menu.legacyStorage;buttons();});
        if(menu.legacyStorage)return;
        var modes=new Military.Mode[]{Military.Mode.FOLLOW,Military.Mode.FREE,Military.Mode.GUARD};
        String[] names={"Seguir","Patrulhar","Guarnecer"};
        for(int i=0;i<modes.length;i++){
            var mode=modes[i];
            button(8+78*i,67,74,(state!=null&&state.mode()==mode.ordinal()?"> ":"")+names[i],()->send(0,mode.name()));
        }
        var shifts = Military.Shift.values();
        String[] namesByShift = {"Diurno", "Noturno", "Integral"};
        for (int i = 0; i < shifts.length; i++) {
            var shift = shifts[i];
            button((oldItems ? imageWidth - 171 : (imageWidth - 162) / 2) + 55 * i, 87, 52,
                (state != null && state.shift() == shift ? "> " : "") + namesByShift[i], () -> send(1, shift.name()));
        }

    }
    @Override protected void renderBg(GuiGraphics pose,float partial,int x,int y){
        KraftGui.panel(pose,leftPos,topPos,imageWidth,imageHeight);
        KraftGui.header(pose,leftPos,topPos,imageWidth,29);
        if(panelOnly())return;
        int progress=menu.state!=null&&menu.state.employed()
            ?Military.progressWidth(menu.state.level(),menu.state.kills(),WorkerTextures.XP_WIDTH):0;
        WorkerTextures.drawExperience(pose,leftPos+(imageWidth-WorkerTextures.XP_WIDTH)/2,topPos+WorkerTextures.XP_Y,progress);
        for(var slot:menu.slots)if(slot.isActive())KraftGui.slot(pose,leftPos+slot.x,topPos+slot.y);
    }
    @Override protected void renderLabels(GuiGraphics pose,int x,int y){
        var state=menu.state;
        String title="Soldado";
        if(settings)title="Configurações";
        else if(state!=null&&state.employed()){
            String suffix=" · "+state.role().label+" · Lv. "+state.level();
            title=KraftGui.fit(font,state.workerName(),imageWidth-56-font.width(suffix))+suffix;
        }
        pose.drawCenteredString(font,title,imageWidth/2,8,0xFFF6E8CC);
        if(settings){
            if(state!=null&&state.discard()!=null)pose.drawCenteredString(font,"Baú: "+state.discard().toShortString(),imageWidth/2,216,KraftGui.SECONDARY);
            return;
        }
        if(menu.legacyStorage)pose.drawString(font, "Recuperar itens da versão anterior",42,34,0xFFFFFFFF);
        else{
            String[] labels={"Arma","Esc.","Cap.","Peito","Pern.","Botas"};
            for(int i=0;i<6;i++)pose.drawCenteredString(font,labels[i],32+36*i,38,0xFFFFFFFF);
            pose.drawString(font, "Armazenamento",42,106,0xFFFFFFFF);
        }
        if(state!=null){
            String hp="Vida: "+Math.round(state.hp())+"/"+Math.round(state.max());
            pose.drawString(font, hp,8,29,0xFFFFFFFF);
            if(state.zombie())pose.drawString(font, "Fraqueza + Maçã Dourada",89,29,0xFFFFDD88);
        }
        pose.drawString(font, playerInventoryTitle,42,135,0xFFFFFFFF);
    }
    @Override protected void renderPanel(GuiGraphics pose,int x,int y,float partial){if(!panelOnly()){super.renderPanel(pose,x,y,partial);}else{renderBg(pose,partial,x,y);pose.pose().pushMatrix();pose.pose().translate(leftPos,topPos);renderLabels(pose,x,y);pose.pose().popMatrix();for(var r:renderables)br.com.kraftcity.client.gui.KraftGui.renderWidget(r, pose);}}
    @Override protected boolean panelClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubled){if(!panelOnly())return super.panelClicked(event, doubled);for(var child:children())if(child.mouseClicked(event, doubled)){setFocused(child);return true;}return false;}
    @Override protected boolean panelReleased(net.minecraft.client.input.MouseButtonEvent event){return panelOnly()?false:super.panelReleased(event);}
    @Override protected boolean panelDragged(net.minecraft.client.input.MouseButtonEvent event, double dx, double dy){return panelOnly()?false:super.panelDragged(event, dx, dy);}
    @Override protected boolean panelScrolled(double x,double y,double horizontal,double delta){
        return !settings&&super.panelScrolled(x, y, horizontal, delta);
    }
    @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        int key = event.key();
        if(settings){if(event.isEscape()){settings=false;buttons();return true;}return false;}
        return super.keyPressed(event);
    }
}
