package br.com.kraftcity.employment.client;

import br.com.kraftcity.employment.*;
import br.com.kraftcity.industry.IndustrialRules;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid="residenciasaldeoes",bus=Mod.EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class WorkScreen extends AbstractContainerScreen<WorkMenu> {
    private UUID selected;
    private Profession profession;
    private int page;
    private static final int LUMBER_AREA_X=18, LUMBER_AREA_STEP=54, LUMBER_BUTTON_WIDTH=52;
    private static final int FARM_AREA_X=(WorkMenu.FARM_WIDTH-172)/2, FARM_AREA_Y=123, XP_WIDTH=182, XP_Y=22;
    private static final String[] FARM_INPUTS={"Enxada","Farinha de Osso","Balde de Água"};

    public WorkScreen(WorkMenu menu,Inventory inventory,Component title){
        super(menu,inventory,title);
        imageWidth=menu.fieldLayout?WorkMenu.FARM_WIDTH:menu.bakerLayout?WorkMenu.BAKER_WIDTH:350;
        imageHeight=menu.fieldLayout?WorkMenu.FARM_HEIGHT:menu.bakerLayout?WorkMenu.BAKER_HEIGHT:!menu.hiring&&menu.sector==Profession.Sector.COMMERCIAL?296:280;
        inventoryLabelX=menu.fieldLayout?WorkMenu.FARM_GRID_X:menu.bakerLayout?WorkMenu.BAKER_GRID_X:94;
        inventoryLabelY=menu.fieldLayout?146:menu.bakerLayout?128:!menu.hiring&&menu.sector==Profession.Sector.COMMERCIAL?203:187;
        titleLabelY=6;
    }
    @SubscribeEvent public static void setup(FMLClientSetupEvent event){event.enqueueWork(()->{
        net.minecraft.client.gui.screens.MenuScreens.register(WorkModule.MENU.get(),WorkScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(WorkModule.LEVEL_PAYMENT.get(),LevelPaymentScreen::new);
    });}
    public static void receive(WorkNetwork.Snapshot snapshot){
        var mc=Minecraft.getInstance();if(mc.player!=null&&mc.player.containerMenu instanceof WorkMenu m&&m.containerId==snapshot.menu()&&m.stationId.equals(snapshot.station())){
            m.snapshot=snapshot;if(mc.screen instanceof WorkScreen screen)screen.buttons();
        }
    }
    @Override protected void init(){super.init();buttons();}
    private void buttons(){
        clearWidgets();if(menu.fieldLayout){farmerButtons();return;}if(menu.bakerLayout){bakerButtons();return;}if(!menu.hiring){
            if(menu.profession!=null){
                addRenderableWidget(new Button(leftPos+8,topPos+5,22,15,
                        Component.literal(menu.settingsPage?"‹":"›"),b->{menu.settingsPage=!menu.settingsPage;buttons();}))
                        .active=menu.getCarried().isEmpty();
                if(menu.settingsPage){
                    if(menu.snapshot!=null&&menu.snapshot.employed()){
                        addUpgrade(12,48,menu.snapshot.level());
                        addAppearance(12,72,118);
                    }
                    return;
                }
                boolean butcher=IndustrialRules.husbandry(menu.profession);
                for(int i=0;i<5;i++){
                    final int size=(butcher?7:5)+2*i;
                    int width=butcher?43:34;
                    String dimensions=size+"×"+size+(butcher?"×"+IndustrialRules.BUTCHER_HEIGHT:"");
                    var button=addRenderableWidget(new Button(leftPos+8+i*(width+2),topPos+165,width,18,Component.literal(dimensions),b->option(size,0)));
                    button.active=menu.snapshot!=null&&(butcher?size<=IndustrialRules.maximumSize(menu.profession,menu.snapshot.level())
                        :menu.snapshot.level()>=5||size==IndustrialRules.maximumSize(menu.snapshot.level()));
                }
                boolean manualDiscard=br.com.kraftcity.logistics.DiscardBinding.supportsManualBinding(menu.profession);
                addRenderableWidget(new LimitsButton(leftPos+(butcher?232:191),topPos+165,butcher?55:manualDiscard?54:70,18,
                    Component.literal("Limites"),b->option(0,1),()->menu.snapshot!=null&&menu.snapshot.preview()));
                var current=menu.snapshot;
                if(current!=null&&current.employed())addRenderableWidget(new Button(leftPos+276,topPos+2,66,14,
                    Component.translatable("gui.kraftcity.dismiss"),b->WorkNetwork.CHANNEL.sendToServer(new WorkNetwork.Dismiss(menu.containerId,menu.stationId,current.epoch()))));
                if(menu.sector==Profession.Sector.COMMERCIAL)addRenderableWidget(new Button(leftPos+8,topPos+121,96,16,Component.literal("Cancelar operação"),b->option(0,4)));
                if(manualDiscard&&current!=null&&current.employed())
                    addDiscardButton(248,butcher?116:165,94,current.discardLinked());
            }
            if(menu.snapshot!=null&&!menu.snapshot.employed())
                addRenderableWidget(new Button(leftPos+218,topPos+121,124,16,Component.literal("Contratar"),b->WorkNetwork.CHANNEL.sendToServer(new WorkNetwork.Hire(menu.containerId,menu.stationId,new UUID(0,0),-2))));
            return;
        }
        var snapshot=menu.snapshot;var candidates=snapshot==null?List.<WorkNetwork.Candidate>of():snapshot.candidates();
        if(selected!=null&&candidates.stream().noneMatch(c->c.id().equals(selected)))selected=null;
        page=Math.max(0,Math.min(page,Math.max(0,(candidates.size()-1)/6)));
        for(int i=0;i<6&&page*6+i<candidates.size();i++){
            var c=candidates.get(page*6+i);
            addRenderableWidget(new Button(leftPos+8,topPos+30+i*20,162,18,Component.literal((c.id().equals(selected)?"> ":"")+font.plainSubstrByWidth(c.name(),92)+" ["+c.id().toString().substring(0,6)+"]"),b->{
                selected=c.id();
                buttons();
            }));
        }
        addRenderableWidget(new Button(leftPos+8,topPos+151,48,18,Component.literal("<"),b->{page--;buttons();})).active=page>0;
        addRenderableWidget(new Button(leftPos+122,topPos+151,48,18,Component.literal(">"),b->{page++;buttons();})).active=(page+1)*6<candidates.size();
        if(menu.profession!=null)profession=menu.profession;
        boolean industrial=menu.sector==Profession.Sector.INDUSTRIAL;
        int row=0;for(var p:Profession.values())if(p.sector==menu.sector&&(menu.profession==null||menu.profession==p)){
            addRenderableWidget(new Button(leftPos+181,topPos+(industrial?27:30)+row++*(industrial?16:20),161,industrial?16:18,Component.literal((profession==p?"> ":"")+p.label),b->{profession=p;buttons();}));
        }
        boolean rehire=candidates.stream().anyMatch(c -> c.id().equals(selected)&&c.rehire(profession));
        Button hire=addRenderableWidget(new Button(leftPos+194,topPos+155,148,20,Component.literal(rehire?"Recontratar grátis":"Contratar"),b->{
            if(selected!=null&&profession!=null)WorkNetwork.CHANNEL.sendToServer(new WorkNetwork.Hire(menu.containerId,menu.stationId,selected,profession.ordinal()));
        }));
        hire.active=snapshot!=null&&selected!=null&&snapshot.cost()>=0&&profession!=null;
    }
    private void bakerButtons(){
        addRenderableWidget(new Button(leftPos+imageWidth-28,topPos+5,20,15,
                Component.literal(menu.settingsPage||menu.recoveryPage?"‹":"›"),
                b->bakerPage(menu.settingsPage||menu.recoveryPage?0:1))).active=menu.getCarried().isEmpty();
        var state=menu.snapshot;
        if(menu.recoveryPage||state==null)return;
        if(!state.employed()){
            if(!menu.settingsPage)addRenderableWidget(new Button(leftPos+216,topPos+116,82,17,Component.literal("Contratar"),
                    b->WorkNetwork.CHANNEL.sendToServer(new WorkNetwork.Hire(menu.containerId,menu.stationId,new UUID(0,0),-2))));
            return;
        }
        if(!menu.settingsPage){
            if(menu.hasBakeryOverflow()){
                addRenderableWidget(new Button(leftPos+241,topPos+WorkMenu.BAKER_STOCK_Y-1,60,18,
                        Component.literal("Excedente"),b->bakerPage(2))).active=menu.getCarried().isEmpty();
            }
            return;
        }

        int buttonWidth=152;
        int columnX=(imageWidth-buttonWidth)/2;
        addUpgrade(columnX,42,buttonWidth,state.level());
        addAppearance(columnX,68,buttonWidth);
        addRenderableWidget(new LimitsButton(leftPos+columnX,topPos+94,buttonWidth,18,
                Component.literal("Mostrar Limites"),b->option(0,1),()->menu.snapshot!=null&&menu.snapshot.preview()));
        addDiscardButton(columnX,120,buttonWidth,state.discardLinked());
        addRenderableWidget(new Button(leftPos+columnX,topPos+146,buttonWidth,18,Component.translatable("gui.kraftcity.dismiss"),
                b->minecraft.setScreen(new net.minecraft.client.gui.screens.ConfirmScreen(confirmed->{
                    minecraft.setScreen(this);
                    if(confirmed)WorkNetwork.CHANNEL.sendToServer(new WorkNetwork.Dismiss(menu.containerId,menu.stationId,state.epoch()));
                },Component.literal("Demitir trabalhador?"),
                    Component.literal("O trabalhador conserva seu histórico profissional.")))));
    }

    private void bakerPage(int page) {
        if (!menu.getCarried().isEmpty() || minecraft.gameMode == null) return;
        menu.setBakerPage(page);
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId, 40 + page);
        buttons();
    }

    private void farmerButtons(){
        var state=menu.snapshot;
        addRenderableWidget(new Button(leftPos+imageWidth-23,topPos+5,17,15,
            Component.literal(menu.settingsPage?"‹":"›"),b->{
                if(menu.getCarried().isEmpty()){menu.settingsPage=!menu.settingsPage;buttons();}
            })).active=menu.getCarried().isEmpty();
        if(!menu.settingsPage){
            boolean centered=IndustrialRules.centeredArea(menu.profession);
            boolean apiary=menu.profession==Profession.BEEKEEPER;
            for(int i=0;i<5;i++){
                int size=menu.profession==Profession.COLLECTOR?IndustrialRules.collectorWidth(i):centered?IndustrialRules.lumberjackWidth(i):IndustrialRules.minimumSize(menu.profession)+i*2;
                String dimensions=size+"×"+size+(menu.profession==Profession.LUMBERJACK?"×"+IndustrialRules.LUMBERJACK_HEIGHT
                    :apiary?"×"+IndustrialRules.APIARY_HEIGHT:IndustrialRules.husbandry(menu.profession)?"×5":"");
                var button=addRenderableWidget(new Button(leftPos+areaButtonX(i),topPos+FARM_AREA_Y,
                    areaButtonWidth(),17,Component.literal(dimensions),b->option(size,0)));
                button.active=state!=null&&size<=IndustrialRules.maximumSize(menu.profession,state.level());
            }
            if(state!=null&&!state.employed())addRenderableWidget(new Button(leftPos+222,topPos+142,75,16,
                Component.literal("Contratar"),b->hireAction(-2)));
            return;
        }
        addRenderableWidget(new LimitsButton(leftPos+77,topPos+106,152,18,
            Component.literal("Exibir Limites"),b->option(0,1),()->menu.snapshot!=null&&menu.snapshot.preview()));
        if(state==null)return;
        if(menu.profession==Profession.COLLECTOR){
            addCollectorChest(8,"Baú de Coleta",state.collectorSourceLinked(),7,8);
            addCollectorChest(156,"Baú de Depósito",state.discardLinked(),5,6);
        }else addDiscardButton(77,80,152,state.discardLinked());
        if(menu.profession==Profession.WOLF_TRAINER)
            addRenderableWidget(new Button(leftPos+235,topPos+80,62,18,Component.literal("Lobos"),
                b->minecraft.setScreen(new WolfTrainerScreen(this,menu))));
        if(state.employed()){
            addUpgrade(77,52,state.level());
            addAppearance(235,52,62);
            addRenderableWidget(new Button(leftPos+77,topPos+132,152,18,Component.translatable("gui.kraftcity.dismiss"),
                b->minecraft.setScreen(new net.minecraft.client.gui.screens.ConfirmScreen(confirmed->{
                    minecraft.setScreen(this);
                    if(confirmed)WorkNetwork.CHANNEL.sendToServer(new WorkNetwork.Dismiss(menu.containerId,menu.stationId,state.epoch()));
                },Component.literal("Demitir trabalhador?"),
                    Component.literal("O trabalhador conserva seu histórico profissional."),
                    Component.literal("Demitir"),Component.literal("Cancelar")))));
        }else{
            addRenderableWidget(new Button(leftPos+77,topPos+132,152,18,Component.literal("Contratar"),b->hireAction(-2)));
        }
        if(state.paymentBalance()){
            addRenderableWidget(new Button(leftPos+243,topPos+144,54,16,Component.literal("Saldo"),b->hireAction(-3),
                (button,pose,mouseX,mouseY)->renderTooltip(pose,Component.literal("Receber esmeraldas do pagamento anterior"),mouseX,mouseY)));
        }
    }
    private void addCollectorChest(int x,String label,boolean linked,int bind,int unlink) {
        var button=new Button(leftPos+x,topPos+80,142,18,Component.literal(label+(linked?" ✓":"")),
            pressed->{
                if(!linked){option(0,bind);return;}
                minecraft.setScreen(new net.minecraft.client.gui.screens.ConfirmScreen(confirmed->{
                    minecraft.setScreen(this);
                    if(confirmed)option(0,unlink);
                },Component.literal("Desvincular "+label+"?"),Component.empty(),
                    Component.literal("Desvincular"),Component.literal("Cancelar")));
            },(pressed,pose,mouseX,mouseY)->renderTooltip(pose,
                Component.literal(linked?"Clique para desvincular":"Clique para vincular"),mouseX,mouseY));
        addRenderableWidget(button);
    }

    private void addDiscardButton(int x,int y,int width,boolean linked) {
        addRenderableWidget(DiscardBindingButton.create(leftPos+x,topPos+y,width,this,linked,
                ()->option(0,5),()->option(0,6)));
    }

    private void addAppearance(int x,int y,int width){
        addRenderableWidget(new Button(leftPos+x,topPos+y,width,18,Component.literal("Aparência"),
            button->WorkNetwork.CHANNEL.sendToServer(new WorkNetwork.Appearance(menu.containerId,menu.stationId))));
    }
    private void addUpgrade(int x,int y,int level){
        addUpgrade(x,y,menu.fieldLayout?152:118,level);
    }
    private void addUpgrade(int x,int y,int width,int level){
        var button=addRenderableWidget(new Button(leftPos+x,topPos+y,width,18,
                Component.literal(level>=5?"Nível máximo":"Aumentar Nível"),
                b->WorkNetwork.CHANNEL.sendToServer(new WorkNetwork.Upgrade(menu.containerId,menu.stationId))));
        button.active=level<5;
    }

    private void hireAction(int operation){
        WorkNetwork.CHANNEL.sendToServer(new WorkNetwork.Hire(menu.containerId,menu.stationId,new UUID(0,0),operation));
    }
    private int farmerXpWidth(){
        var state=menu.snapshot;
        return state!=null&&state.employed()?IndustrialRules.farmerXpBarWidth(state.level(),state.xp(),XP_WIDTH):0;
    }
    private String farmerTitle(int width){
        var state=menu.snapshot;
        if(state==null||!state.employed())return menu.profession.label;
        String suffix=" ("+menu.profession.label+") - Lv. "+state.level();
        String name=state.worker();
        int available=width-font.width(suffix);
        if(font.width(name)>available)name=font.plainSubstrByWidth(name,Math.max(0,available-font.width("…"))).stripTrailing()+"…";
        return name+suffix;
    }
    private void option(int size,int command){WorkNetwork.CHANNEL.sendToServer(new br.com.kraftcity.industry.IndustryNetwork.Options(menu.containerId,menu.stationId,size,command));}
    @Override protected void renderBg(PoseStack pose,float partial,int mx,int my){
        fill(pose,leftPos,topPos,leftPos+imageWidth,topPos+imageHeight,0xFF30271F);
        fill(pose,leftPos+3,topPos+3,leftPos+imageWidth-3,topPos+imageHeight-3,0xFF66513A);
        if(menu.fieldLayout)drawFarmerBackground(pose);
        if(menu.bakerLayout){
            fill(pose,leftPos+4,topPos+4,leftPos+imageWidth-4,topPos+29,0xFF44372A);
            WorkerTextures.drawExperience(pose,leftPos+(imageWidth-XP_WIDTH)/2,topPos+XP_Y,farmerXpWidth(),false);
        }
        for(var slot:menu.slots){if(!slot.isActive())continue;int x=leftPos+slot.x,y=topPos+slot.y;fill(pose,x-1,y-1,x+17,y+17,0xFF251F18);fill(pose,x,y,x+16,y+16,0xFFB69B73);}
    }
    private int areaButtonX(int option){
        return wideAreaButtons()?LUMBER_AREA_X+option*LUMBER_AREA_STEP:FARM_AREA_X+option*35;
    }

    private int areaButtonWidth(){
        return wideAreaButtons()?LUMBER_BUTTON_WIDTH:32;
    }

    private boolean wideAreaButtons(){
        return IndustrialRules.centeredArea(menu.profession)||menu.profession==Profession.BEEKEEPER||IndustrialRules.husbandry(menu.profession);
    }
    private void drawFarmerBackground(PoseStack pose){
        fill(pose,leftPos+4,topPos+4,leftPos+imageWidth-4,topPos+29,0xFF44372A);
        WorkerTextures.drawExperience(pose,leftPos+(imageWidth-XP_WIDTH)/2,topPos+XP_Y,farmerXpWidth(),false);
        if(menu.settingsPage)return;
        fill(pose,leftPos+62,topPos+65,leftPos+244,topPos+121,0xFF4C3D2E);
        fill(pose,leftPos+62,topPos+154,leftPos+244,topPos+232,0xFF4C3D2E);
        var state=menu.snapshot;
        int minSize=IndustrialRules.minimumSize(menu.profession);
        if(state!=null&&state.size()>=minSize&&state.size()<=IndustrialRules.maximumSize(menu.profession,5)){
            int index=IndustrialRules.centeredArea(menu.profession)?IndustrialRules.lumberjackOption(state.size()):(state.size()-minSize)/2;
            int x=leftPos+areaButtonX(index);
            fill(pose,x-1,topPos+FARM_AREA_Y-1,x+areaButtonWidth()+1,topPos+FARM_AREA_Y+18,0xFFBFD375);
        }
    }
    @Override protected void renderLabels(PoseStack pose,int mx,int my){
        if(menu.fieldLayout){
            drawCenteredString(pose,font,farmerTitle(imageWidth-54),imageWidth/2,8,0xFFF6E8CC);
            if(menu.settingsPage)return;
            String[] inputs=menu.profession==Profession.COLLECTOR?new String[0]:menu.farmer?FARM_INPUTS:menu.profession==Profession.LUMBERJACK
                ?new String[]{"Machado","Mudas"}:new String[]{"Tesoura","Frasco de Vidro","Flor"};
            if(IndustrialRules.husbandry(menu.profession)){
                inputs=switch(menu.profession){
                    case BUTCHER->new String[]{"Machado","Alimento 1","Alimento 2","Alimento 3"};
                    case SHEPHERD->new String[]{"Tesoura","Trigo"};
                    case BREEDER->new String[]{"Reserva","Trigo","Sementes","Reserva"};
                    default->new String[]{"Ferramenta","Osso","Carne","Equipamento"};
                };
                if(menu.snapshot!=null){
                    int limit=IndustrialRules.husbandryCapacity(menu.snapshot.size());
                    String capacity="Capacidade: "+limit;
                    font.draw(pose,capacity,imageWidth-10-font.width(capacity),inventoryLabelY,0xFFF6E8CC);
                }
            }
            for(int i=0;i<inputs.length;i++)
                drawCenteredString(pose,font,inputs[i],menu.auxX(i)+8,31,0xFFF6E8CC);
            drawCenteredString(pose,font,"Inventário compartilhado",imageWidth/2,59,0xFFF6E8CC);
            font.draw(pose,playerInventoryTitle,inventoryLabelX,inventoryLabelY,0xFFF6E8CC);
            return;
        }
        if(menu.bakerLayout){
            drawCenteredString(pose,font,farmerTitle(216),imageWidth/2,8,0xFFF6E8CC);
            if(menu.settingsPage)return;
            font.draw(pose,playerInventoryTitle,inventoryLabelX,inventoryLabelY,0xFFF6E8CC);
            if(menu.recoveryPage){
                drawCenteredString(pose,font,"Estoque anterior · retire os itens",imageWidth/2,32,0xFFF6E8CC);
            }else drawBakerLabels(pose,menu.snapshot);
            return;
        }
        drawCenteredString(pose,font,title,imageWidth/2,6,0xFFFFFF);
        if(menu.settingsPage)return;
        font.draw(pose,playerInventoryTitle,inventoryLabelX,inventoryLabelY,0xFFFFFF);
        var s=menu.snapshot;
        if(menu.hiring){
            font.draw(pose,"Residentes desempregados",8,19,0xFFFFFF);font.draw(pose,"Profissões",181,19,0xFFFFFF);
            if(s!=null&&s.candidates().isEmpty())font.draw(pose,"Nenhum elegível carregado.",8,35,0xFFE1C6A7);
            font.draw(pose,"Pág. "+(page+1),66,156,0xFFFFFF);
            if(s!=null&&!s.status().isEmpty()){
                font.draw(pose,font.plainSubstrByWidth(s.status(),168),8,176,0xFFFFCC66);
            }
        }else{
            font.draw(pose,"Inventário comum (3 × 9)",94,16,0xFFFFFF);
            String[] labels=switch(menu.profession){
                case BUTCHER->new String[]{"Mach.","Alim.1","Alim.2","Alim.3"};
                case SHEPHERD->new String[]{"Tes.","Trigo"};
                case FISHERMAN->new String[]{"Vara","Ins.1","Ins.2","Equip."};
                case BREEDER->new String[]{"Reserva","Trigo","Sementes","Reserva"};
                case WOLF_TRAINER->new String[]{"Ferr.","Osso","Carne","Equip."};
                case BEEKEEPER->new String[]{"Coleta","Flores","Ins.2","Equip."};
                case CONFECTIONER->new String[]{"Ferr.","Cana","Ins.2","Equip."};
                case GRILL_COOK->new String[]{"Ferr.","Carne","Ins.2","Comb."};
                default->new String[]{"Ferr.","Ins.1","Ins.2","Equip."};
            };for(int i=0;i<4;i++)font.draw(pose,labels[i],94+i*36,91,0xFFFFFF);
            font.draw(pose,"Esmer.",270,91,0xFFFFFF);
            if(s!=null){
                font.draw(pose,"Trabalhador: "+font.plainSubstrByWidth(s.worker(),240),8,142,0xFFFFFF);
                String area=s.size()+"×"+s.size();
                String capacity="";
                if(IndustrialRules.husbandry(menu.profession)){
                    area+="×"+IndustrialRules.BUTCHER_HEIGHT;
                    capacity="   Capacidade: "+IndustrialRules.husbandryCapacity(s.size())+" adultos";
                }
                font.draw(pose,"Nível: "+s.level()+"   XP: "+s.xp()+"   Área: "+area+capacity,8,155,0xFFFFFF);
            }
            if(menu.sector==Profession.Sector.COMMERCIAL&&s!=null){
                if(s.employed()){
                    font.draw(pose,"Operação: "+s.elapsed()/20+" / "+s.duration()/20+" s",110,125,0xFFFFFF);
                    fill(pose,110,135,342,137,0xFF30271F);fill(pose,110,135,110+232*Math.min(s.elapsed(),s.duration())/Math.max(1,s.duration()),137,0xFF55CC77);
                }else font.draw(pose,"Pausa: "+s.elapsed()/20+" s",110,125,0xFFFFCC66);
                font.draw(pose,font.plainSubstrByWidth(s.operationStatus(),334),8,187,0xFFFFCC66);
            }
        }
    }
    private int quotaOffset;
    private static final int QUOTA_Y=72, VISIBLE_QUOTAS=5;
    private void drawIngredientQuotas(PoseStack pose,WorkNetwork.Snapshot state){
        var quotas=state.quotas();
        quotaOffset=Math.min(quotaOffset,Math.max(0,quotas.size()-VISIBLE_QUOTAS));
        int visible=Math.min(VISIBLE_QUOTAS,quotas.size());
        int column=(imageWidth-24)/Math.max(1,visible);
        for(int i=0;i<visible;i++){
            var quota=quotas.get(quotaOffset+i);
            var item=net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(quota.item());
            var label=switch(quota.item().toString()){
                case "minecraft:wheat"->"Trigo";
                case "minecraft:sugar_cane"->"Cana";
                case "minecraft:milk_bucket"->"Leite";
                case "minecraft:egg"->"Ovo";
                default->item==null?quota.item().getPath():item.getDescription().getString();
            };
            String value=" "+quota.used()+"/"+quota.limit();
            label=font.plainSubstrByWidth(label,Math.max(0,column-font.width(value)-4));
            drawCenteredString(pose,font,label+value,12+i*column+column/2,QUOTA_Y,0xFFF6E8CC);
        }
        if(quotaOffset>0)font.draw(pose,"‹",5,QUOTA_Y,0xFFFFCC66);
        if(quotaOffset+visible<quotas.size())font.draw(pose,"›",imageWidth-10,QUOTA_Y,0xFFFFCC66);
    }

    @Override public boolean mouseScrolled(double mx,double my,double delta){
        if(menu.bakerLayout&&!menu.settingsPage&&!menu.recoveryPage&&menu.snapshot!=null
                &&menu.snapshot.quotas().size()>VISIBLE_QUOTAS&&mx>=leftPos&&mx<leftPos+imageWidth
                &&my>=topPos+QUOTA_Y&&my<topPos+QUOTA_Y+10&&delta!=0){
            quotaOffset=Math.max(0,Math.min(menu.snapshot.quotas().size()-VISIBLE_QUOTAS,quotaOffset+(delta>0?-1:1)));
            return true;
        }
        return super.mouseScrolled(mx,my,delta);
    }

    private void drawBakerLabels(PoseStack pose,WorkNetwork.Snapshot state){
        boolean pastry=menu.profession==Profession.CONFECTIONER;
        boolean smoker=menu.profession==Profession.GRILL_COOK;
        if(pastry) {
            var labels=new String[]{"Trigo","Cana","Leite","Ovo"};
            for(int i=0;i<labels.length;i++)
                drawCenteredString(pose,font,labels[i],WorkMenu.pastryInputX(i)+8,30,0xFFF6E8CC);
        } else drawCenteredString(pose,font,smoker?"Carne crua":"Trigo",WorkMenu.BAKER_WHEAT_X+8,30,0xFFF6E8CC);
        drawCenteredString(pose,font,pastry?"Bolo":smoker?"Carne cozida":"Pão",
                (pastry?WorkMenu.PASTRY_OUTPUT_X:WorkMenu.BAKER_BREAD_X)+8,30,0xFFF6E8CC);
        int arrow = pastry?228:imageWidth/2;
        fill(pose,arrow-11,47,arrow+8,50,0xFFEDD49A);
        fill(pose,arrow+3,43,arrow+5,54,0xFFEDD49A);
        fill(pose,arrow+5,45,arrow+7,52,0xFFEDD49A);
        fill(pose,arrow+7,47,arrow+9,50,0xFFEDD49A);
        int percent = Math.min(100,100*menu.bakerProgress()/br.com.kraftcity.commerce.BakerWork.RECIPE_TICKS);
        fill(pose,72,61,234,68,0xFF30271F);
        fill(pose,73,62,73+160*percent/100,67,0xFFD6A950);
        if(smoker&&state!=null){
            font.draw(pose,percent+"%",241,60,0xFFF6E8CC);
            drawCenteredString(pose,font,"Carnes: "+state.grillMeatToday()+"/"
                +br.com.kraftcity.commerce.SpecialtyWork.grillMeatLimit(state.level()),imageWidth/2,QUOTA_Y,0xFFF6E8CC);
        }else if(pastry&&state!=null&&!state.quotas().isEmpty()){
            font.draw(pose,percent+"%",241,60,0xFFF6E8CC);
            drawIngredientQuotas(pose,state);
        }else drawCenteredString(pose,font,percent+"%",imageWidth/2,71,0xFFF6E8CC);
        drawCenteredString(pose,font,"Inventário compartilhado",imageWidth/2,84,0xFFF6E8CC);
        if(state!=null) font.draw(pose,font.plainSubstrByWidth(state.operationStatus(),290),8,115,0xFFFFCC66);
    }

    @Override public void render(PoseStack pose,int mx,int my,float partial){
        renderBackground(pose);super.render(pose,mx,my,partial);renderTooltip(pose,mx,my);
        if(menu.snapshot==null||!menu.snapshot.employed())return;
        int x=mx-leftPos,y=my-topPos;
        if(menu.bakerLayout&&!menu.settingsPage&&!menu.recoveryPage&&y>=QUOTA_Y&&y<QUOTA_Y+10&&x>=12){
            var quotas=menu.snapshot.quotas();
            int visible=Math.min(VISIBLE_QUOTAS,quotas.size());
            int index=(x-12)/((imageWidth-24)/Math.max(1,visible));
            if(index<visible){
                var quota=quotas.get(quotaOffset+index);
                var item=net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(quota.item());
                var label=item==null?Component.literal(quota.item().toString()):item.getDescription().copy();
                if(item!=null&&!quota.item().getNamespace().equals("minecraft"))label.append(" ("+quota.item()+")");
                renderTooltip(pose,label.append(" "+quota.used()+"/"+quota.limit()),mx,my);
                return;
            }
        }
        if(!menu.fieldLayout)return;
        if(x>=66&&x<240&&y>=6&&y<19){
            renderTooltip(pose,Component.literal(farmerTitle(Integer.MAX_VALUE)),mx,my);
        }else if(x>=(imageWidth-XP_WIDTH)/2&&x<(imageWidth+XP_WIDTH)/2&&y>=XP_Y&&y<XP_Y+5){
            var state=menu.snapshot;
            String text=state.level()>=IndustrialRules.MAX_LEVEL?"Nível máximo · "+state.xp()+" XP"
                :IndustrialRules.farmerXpIntoLevel(state.level(),state.xp())+" / "+IndustrialRules.FARMER_XP_PER_LEVEL+" XP";
            renderTooltip(pose,Component.literal(text),mx,my);
        }
    }
}
