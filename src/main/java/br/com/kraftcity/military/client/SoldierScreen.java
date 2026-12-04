package br.com.kraftcity.military.client;

import br.com.kraftcity.military.*;
import br.com.kraftcity.employment.client.WorkerTextures;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid="residenciasaldeoes",bus=Mod.EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class SoldierScreen extends AbstractContainerScreen<SoldierMenu> {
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
    private Button button(int x,int y,int w,String label,Runnable r){return addRenderableWidget(new Button(leftPos+x,topPos+y,w,18,Component.literal(label),b->r.run()));}
    private void openBlacklist(){
        blacklist=new CreatureBlacklistScreen(this,"Voltar ao soldado",()->send(3,""),id->send(2,id));
        minecraft.setScreen(blacklist);
        blacklist.receive(menu.catalog);
    }
    private void buttons(){
        clearWidgets();
        var state=menu.state;
        if(settings){
            button(8,5,24,"‹",()->{settings=false;buttons();});
            button(36,44,174,"Blacklist",this::openBlacklist);
            addRenderableWidget(new br.com.kraftcity.employment.client.LimitsButton(leftPos+36,topPos+68,174,18,
                    Component.literal("Limites"),b->MilitaryPreview.toggle(menu.pos),()->MilitaryPreview.enabled(menu.pos),br.com.kraftcity.employment.client.LimitsButton.Palette.RED));
            if(state!=null&&state.employed()){
                addRenderableWidget(br.com.kraftcity.employment.client.DiscardBindingButton.create(
                        leftPos+36,topPos+92,174,this,state.discard()!=null,()->send(5,""),()->send(6,"")));
            }
            else if(state!=null)button(36,92,174,"Treinar residente",()->send(4,""));
            if(state!=null&&state.employed())button(36,114,174,"Aparência",()->br.com.kraftcity.employment.WorkNetwork.CHANNEL.sendToServer(
                new br.com.kraftcity.employment.WorkNetwork.Appearance(menu.containerId,menu.stationId)));
            if(state!=null&&state.employed())button(36,137,174,state.level()>=5?"Nível máximo":"Aumentar Nível",
                    ()->br.com.kraftcity.employment.WorkNetwork.CHANNEL.sendToServer(new br.com.kraftcity.employment.WorkNetwork.Upgrade(menu.containerId,menu.stationId))).active=state.level()<5;
            if(state!=null&&state.employed())addRenderableWidget(new Button(leftPos+36,topPos+162,174,18,
            Component.translatable("gui.kraftcity.dismiss"),b->br.com.kraftcity.employment.WorkNetwork.CHANNEL.sendToServer(
                new br.com.kraftcity.employment.WorkNetwork.Dismiss(menu.containerId,menu.stationId,state.epoch()))));
            return;
        }
        button(214,5,24,"›",()->{settings=true;buttons();});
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
        fill(pose,leftPos,topPos,leftPos+imageWidth,topPos+imageHeight,0xFF252F29);
        fill(pose,leftPos+3,topPos+3,leftPos+imageWidth-3,topPos+imageHeight-3,0xFF435847);
        if(panelOnly())return;
        fill(pose,leftPos+4,topPos+4,leftPos+imageWidth-4,topPos+29,0xFF44372A);
        int progress=menu.state!=null&&menu.state.employed()
            ?Military.progressWidth(menu.state.level(),menu.state.kills(),WorkerTextures.XP_WIDTH):0;
        WorkerTextures.drawExperience(pose,leftPos+(imageWidth-WorkerTextures.XP_WIDTH)/2,topPos+WorkerTextures.XP_Y,progress,true);
        for(var slot:menu.slots){
            if(!slot.isActive())continue;
            fill(pose,leftPos+slot.x-1,topPos+slot.y-1,leftPos+slot.x+17,topPos+slot.y+17,0xFF202820);
            fill(pose,leftPos+slot.x,topPos+slot.y,leftPos+slot.x+16,topPos+slot.y+16,0xFFAAB79C);
        }
    }
    @Override protected void renderLabels(PoseStack pose,int x,int y){
        var state=menu.state;
        String title="Soldado";
        if(settings)title="Configurações";
        else if(state!=null&&state.employed()){
            String suffix=" (Soldado) - Lv"+state.level();
            var name=state.workerName();
            int room=imageWidth-72-font.width(suffix);
            if(font.width(name)>room)name=font.plainSubstrByWidth(name,Math.max(0,room-font.width("…"))).stripTrailing()+"…";
            title=name+suffix;
        }
        drawCenteredString(pose,font,title,imageWidth/2,8,0xFFF6E8CC);
        if(settings){
            if(state!=null&&state.discard()!=null)drawCenteredString(pose,font,"Baú: "+state.discard().toShortString(),imageWidth/2,190,0xFFFFFF);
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
    @Override public void render(PoseStack pose,int x,int y,float partial){renderBackground(pose);if(!panelOnly()){super.render(pose,x,y,partial);renderTooltip(pose,x,y);}else{renderBg(pose,partial,x,y);pose.pushPose();pose.translate(leftPos,topPos,0);renderLabels(pose,x,y);pose.popPose();for(var r:renderables)r.render(pose,x,y,partial);}}
    @Override public boolean mouseClicked(double x,double y,int b){if(!panelOnly())return super.mouseClicked(x,y,b);for(var child:children())if(child.mouseClicked(x,y,b)){setFocused(child);return true;}return false;}
    @Override public boolean mouseReleased(double x,double y,int b){return panelOnly()?false:super.mouseReleased(x,y,b);}
    @Override public boolean mouseDragged(double x,double y,int b,double dx,double dy){return panelOnly()?false:super.mouseDragged(x,y,b,dx,dy);}
    @Override public boolean mouseScrolled(double x,double y,double delta){
        return !settings&&super.mouseScrolled(x,y,delta);
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers){
        if(settings){if(key==256){settings=false;buttons();return true;}return false;}
        return super.keyPressed(key,scan,modifiers);
    }
}
