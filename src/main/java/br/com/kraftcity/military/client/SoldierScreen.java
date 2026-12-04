package br.com.kraftcity.military.client;

import br.com.kraftcity.military.*;
import br.com.kraftcity.client.gui.KraftButton;
import br.com.kraftcity.client.gui.KraftContainerScreen;
import br.com.kraftcity.client.gui.KraftGui;
import br.com.kraftcity.employment.client.WorkerTextures;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid="residenciasaldeoes",bus=Mod.EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class SoldierScreen extends KraftContainerScreen<SoldierMenu> {
    private static final KraftGui.Theme THEME=KraftGui.Theme.MILITARY;
    private boolean settings;
    private CreatureBlacklistScreen blacklist;
    private boolean panelOnly(){return settings;}
    public SoldierScreen(SoldierMenu m,Inventory inv,Component title){super(m,inv,title);imageWidth=246;imageHeight=225;inventoryLabelX=42;inventoryLabelY=135;}
    @SubscribeEvent public static void setup(FMLClientSetupEvent e){e.enqueueWork(()->net.minecraft.client.gui.screens.MenuScreens.register(MilitaryModule.MENU.get(),SoldierScreen::new));}
    @SubscribeEvent public static void renderers(net.minecraftforge.client.event.EntityRenderersEvent.RegisterRenderers e){e.registerEntityRenderer(MilitaryModule.ZOMBIE.get(),net.minecraft.client.renderer.entity.ZombieVillagerRenderer::new);}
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
    private void send(int command,String value){MilitaryNetwork.CHANNEL.sendToServer(new MilitaryNetwork.Command(menu.containerId,menu.stationId,command,value));}
    private Button button(int x,int y,int w,String label,Runnable r){return addRenderableWidget(new KraftButton(THEME,leftPos+x,topPos+y,w,18,Component.literal(label),b->r.run()));}
    private void openBlacklist(){
        blacklist=new CreatureBlacklistScreen(this,THEME,"Voltar ao soldado",()->send(3,""),id->send(2,id));
        minecraft.setScreen(blacklist);
        blacklist.receive(menu.catalog);
    }
    private void buttons(){
        clearWidgets();
        var state=menu.state;
        addRenderableWidget(new KraftButton(THEME,leftPos+imageWidth-KraftGui.PAGE_RIGHT-KraftGui.PAGE_WIDTH,
            topPos+KraftGui.PAGE_TOP,KraftGui.PAGE_WIDTH,KraftGui.PAGE_HEIGHT,Component.literal(settings?"‹":"›"),
            b->{settings=!settings;buttons();}));
        if(settings){
            boolean employed=state!=null&&state.employed();
            if(employed){
                button(47,42,152,state.level()>=5?"Nível máximo":"Aumentar Nível",
                    ()->br.com.kraftcity.employment.WorkNetwork.CHANNEL.sendToServer(new br.com.kraftcity.employment.WorkNetwork.Upgrade(menu.containerId,menu.stationId))).active=state.level()<5;
                button(47,68,152,"Aparência",()->br.com.kraftcity.employment.WorkNetwork.CHANNEL.sendToServer(
                    new br.com.kraftcity.employment.WorkNetwork.Appearance(menu.containerId,menu.stationId)));
            }
            addRenderableWidget(new br.com.kraftcity.employment.client.LimitsButton(leftPos+47,topPos+94,152,18,
                Component.literal("Limites"),b->MilitaryPreview.toggle(menu.pos),()->MilitaryPreview.enabled(menu.pos),br.com.kraftcity.employment.client.LimitsButton.Palette.RED));
            if(employed){
                addRenderableWidget(br.com.kraftcity.employment.client.DiscardBindingButton.create(THEME,
                    leftPos+47,topPos+120,152,this,state.discard()!=null,()->send(5,""),()->send(6,"")));
                addRenderableWidget(new KraftButton(THEME,leftPos+47,topPos+146,152,18,
                    Component.translatable("gui.kraftcity.dismiss"),b->br.com.kraftcity.employment.WorkNetwork.CHANNEL.sendToServer(
                        new br.com.kraftcity.employment.WorkNetwork.Dismiss(menu.containerId,menu.stationId,state.epoch()))));
            }else if(state!=null)button(47,120,152,"Treinar residente",()->send(4,""));
            button(47,172,152,"Blacklist",this::openBlacklist);
            return;
        }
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
        button((imageWidth-107)/2,87,52,state!=null&&state.night()?"> Noturno":"Noturno",()->send(1,"NIGHT"));
        button((imageWidth-107)/2+55,87,52,state!=null&&!state.night()?"> Diurno":"Diurno",()->send(1,"DAY"));

    }
    @Override protected void renderBg(PoseStack pose,float partial,int x,int y){
        KraftGui.panel(pose,THEME,leftPos,topPos,imageWidth,imageHeight);
        KraftGui.header(pose,THEME,leftPos,topPos,imageWidth,29);
        if(panelOnly())return;
        int progress=menu.state!=null&&menu.state.employed()
            ?Military.progressWidth(menu.state.level(),menu.state.kills(),WorkerTextures.XP_WIDTH):0;
        WorkerTextures.drawExperience(pose,leftPos+(imageWidth-WorkerTextures.XP_WIDTH)/2,topPos+WorkerTextures.XP_Y,progress,true);
        for(var slot:menu.slots)if(slot.isActive())KraftGui.slot(pose,THEME,leftPos+slot.x,topPos+slot.y);
    }
    @Override protected void renderLabels(PoseStack pose,int x,int y){
        var state=menu.state;
        String title="Soldado";
        if(settings)title="Configurações";
        else if(state!=null&&state.employed()){
            String suffix=" · Soldado · Lv. "+state.level();
            title=KraftGui.fit(font,state.workerName(),imageWidth-56-font.width(suffix))+suffix;
        }
        drawCenteredString(pose,font,title,imageWidth/2,8,0xFFF6E8CC);
        if(settings){
            if(state!=null&&state.discard()!=null)drawCenteredString(pose,font,"Baú: "+state.discard().toShortString(),imageWidth/2,200,KraftGui.SECONDARY);
            return;
        }
        if(menu.legacyStorage)font.draw(pose,"Recuperar itens da versão anterior",42,34,0xFFFFFF);
        else{
            String[] labels={"Arma","Esc.","Cap.","Peito","Pern.","Botas"};
            for(int i=0;i<6;i++)drawCenteredString(pose,font,labels[i],32+36*i,38,0xFFFFFF);
            font.draw(pose,"Armazenamento",42,106,0xFFFFFF);
        }
        if(state!=null){
            String hp="Vida: "+Math.round(state.hp())+"/"+Math.round(state.max());
            font.draw(pose,hp,8,29,0xFFFFFF);
            if(state.zombie())font.draw(pose,"Fraqueza + Maçã Dourada",89,29,0xFFFFDD88);
        }
        font.draw(pose,playerInventoryTitle,42,135,0xFFFFFF);
    }
    @Override protected void renderPanel(PoseStack pose,int x,int y,float partial){if(!panelOnly()){super.renderPanel(pose,x,y,partial);renderTooltip(pose,x,y);}else{renderBg(pose,partial,x,y);pose.pushPose();pose.translate(leftPos,topPos,0);renderLabels(pose,x,y);pose.popPose();for(var r:renderables)r.render(pose,x,y,partial);}}
    @Override protected boolean panelClicked(double x,double y,int b){if(!panelOnly())return super.panelClicked(x,y,b);for(var child:children())if(child.mouseClicked(x,y,b)){setFocused(child);return true;}return false;}
    @Override protected boolean panelReleased(double x,double y,int b){return panelOnly()?false:super.panelReleased(x,y,b);}
    @Override protected boolean panelDragged(double x,double y,int b,double dx,double dy){return panelOnly()?false:super.panelDragged(x,y,b,dx,dy);}
    @Override protected boolean panelScrolled(double x,double y,double delta){
        return !settings&&super.panelScrolled(x,y,delta);
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers){
        if(settings){if(key==256){settings=false;buttons();return true;}return false;}
        return super.keyPressed(key,scan,modifiers);
    }
}
