package br.com.kraftcity.employment.client;

import br.com.kraftcity.employment.*;
import br.com.kraftcity.client.gui.*;
import br.com.kraftcity.industry.IndustrialRules;
import br.com.kraftcity.industry.HerdQuotas;
import br.com.kraftcity.aquarium.AquaticSpecies;
import br.com.kraftcity.aquarium.AquaristWork;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid="residenciasaldeoes",bus=Mod.EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class WorkScreen extends KraftContainerScreen<WorkMenu> {
    private UUID selected;
    private Profession profession;
    private int page;
    private int professionPage;
    private static final int PROFESSIONS_PER_PAGE=7;
    private static final int LUMBER_AREA_X=18, LUMBER_AREA_STEP=54, LUMBER_BUTTON_WIDTH=52;
    private static final int FARM_AREA_WIDTH=40, FARM_AREA_STEP=42;
    private static final int FARM_AREA_X=(WorkMenu.FARM_WIDTH-(4*FARM_AREA_STEP+FARM_AREA_WIDTH))/2;
    private static final int FARM_AREA_Y=123, XP_WIDTH=182, XP_Y=22;
    private static final String[] FARM_INPUTS={"Enxada","Farinha de Osso","Balde de Água"};

    public WorkScreen(WorkMenu menu,Inventory inventory,Component title){
        super(menu,inventory,title);
        imageWidth=menu.aquaristLayout?WorkMenu.AQUARIUM_WIDTH:menu.fieldLayout?WorkMenu.FARM_WIDTH:menu.bakerLayout?WorkMenu.BAKER_WIDTH:350;
        imageHeight=menu.aquaristLayout?WorkMenu.AQUARIUM_HEIGHT:menu.fieldLayout?WorkMenu.FARM_HEIGHT:menu.bakerLayout?WorkMenu.BAKER_HEIGHT:!menu.hiring&&menu.sector==Profession.Sector.COMMERCIAL?296:280;
        inventoryLabelX=menu.fieldLayout||menu.aquaristLayout?WorkMenu.FARM_GRID_X:menu.bakerLayout?WorkMenu.BAKER_GRID_X:94;
        inventoryLabelY=menu.aquaristLayout?153:menu.fieldLayout?146:menu.bakerLayout?128:!menu.hiring&&menu.sector==Profession.Sector.COMMERCIAL?203:187;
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
    public static void refreshAquarium(WorkMenu menu){
        if(Minecraft.getInstance().screen instanceof WorkScreen screen&&screen.menu==menu)screen.buttons();
    }
    @Override protected void init(){super.init();buttons();}
    private Button pageButton(boolean previous, Runnable action){
        var button=addRenderableWidget(new KraftButton(leftPos+imageWidth-KraftGui.PAGE_RIGHT-KraftGui.PAGE_WIDTH,
            topPos+KraftGui.PAGE_TOP,KraftGui.PAGE_WIDTH,KraftGui.PAGE_HEIGHT,
            Component.literal(previous?"‹":"›"),b->action.run()));
        button.active=menu.getCarried().isEmpty();
        return button;
    }
    private void addPagination(int x,int width,int current,int count,java.util.function.IntConsumer select){
        int arrowWidth=48;
        addRenderableWidget(new KraftButton(leftPos+x,topPos+151,arrowWidth,18,Component.literal("<"),b->{
            select.accept(current-1);
            buttons();
        })).active=current>0;
        addRenderableWidget(new KraftButton(leftPos+x+width-arrowWidth,topPos+151,arrowWidth,18,Component.literal(">"),b->{
            select.accept(current+1);
            buttons();
        })).active=current+1<count;
    }

    private void drawPagination(PoseStack pose,int x,int width,int current){
        drawCenteredString(pose,font,"Pág. "+(current+1),x+width/2,156,0xFFFFFF);
    }
    private void buttons(){
        clearWidgets();if(menu.aquaristLayout){aquariumButtons();return;}if(menu.fieldLayout){farmerButtons();return;}if(menu.bakerLayout){bakerButtons();return;}if(!menu.hiring){
            boolean workshop=menu.profession==Profession.MINER||menu.profession==Profession.FISHERMAN;
            if(menu.profession!=null&&(!workshop||menu.snapshot!=null&&menu.snapshot.employed())){
                pageButton(menu.settingsPage,()->{menu.settingsPage=!menu.settingsPage;buttons();});
                if(menu.settingsPage){
                    if(menu.snapshot!=null&&menu.snapshot.employed()){
                        int column=(imageWidth-152)/2;
                        addUpgrade(column,42,152,menu.snapshot.level());
                        addAppearance(column,68,152);
                        addLimits(column,94,152);
                        if(br.com.kraftcity.logistics.DiscardBinding.supportsManualBinding(menu.profession))
                            addDiscardButton(column,120,152,menu.snapshot.discardLinked());
                        addDismiss(column,146,152,menu.snapshot);
                    }
                    return;
                }
                if(menu.profession==Profession.MINER&&menu.snapshot!=null&&menu.snapshot.employed()){
                    for(int index=0;index<5;index++){
                        int size=3+2*index;
                        String label=(size==menu.snapshot.size()?"› ":"")+size+"×"+size+"×"+size;
                        var button=addRenderableWidget(new KraftButton(leftPos+39+index*55,topPos+137,52,17,
                                Component.literal(label),b->option(size,11)));
                        button.active=index<menu.snapshot.level();
                    }
                    addRenderableWidget(new KraftButton(leftPos+(imageWidth-152)/2,topPos+159,152,18,
                            Component.literal("Iniciar Mineração"),b->option(0,12)));
                    return;
                }
                if(menu.profession==Profession.FISHERMAN&&menu.snapshot!=null&&menu.snapshot.employed()){
                    addDiscardButton(248,165,94,menu.snapshot.discardLinked());
                    return;
                }
                boolean butcher=IndustrialRules.husbandry(menu.profession);
                for(int i=0;i<5;i++){
                    final int size=(butcher?7:5)+2*i;
                    int width=butcher?43:36;
                    String dimensions=size+"×"+size+(butcher?"×"+IndustrialRules.BUTCHER_HEIGHT:"");
                    var button=addRenderableWidget(new KraftButton(leftPos+8+i*(width+(butcher?2:1)),topPos+165,width,18,Component.literal(dimensions),b->option(size,0)));
                    button.active=menu.snapshot!=null&&(butcher?size<=IndustrialRules.maximumSize(menu.profession,menu.snapshot.level())
                        :menu.snapshot.level()>=5||size==IndustrialRules.maximumSize(menu.snapshot.level()));
                }
                boolean manualDiscard=br.com.kraftcity.logistics.DiscardBinding.supportsManualBinding(menu.profession);
                var current=menu.snapshot;
                if(menu.sector==Profession.Sector.COMMERCIAL)addRenderableWidget(new KraftButton(leftPos+8,topPos+121,96,16,Component.literal("Cancelar operação"),b->option(0,4)));
                if(manualDiscard&&current!=null&&current.employed())
                    addDiscardButton(248,butcher?116:165,94,current.discardLinked());
            }
            if(menu.snapshot!=null&&!menu.snapshot.employed())
                addRenderableWidget(new KraftButton(leftPos+218,topPos+121,124,16,Component.literal("Contratar"),b->WorkNetwork.CHANNEL.sendToServer(new WorkNetwork.Hire(menu.containerId,menu.stationId,new UUID(0,0),-2))));
            return;
        }
        var snapshot=menu.snapshot;var candidates=snapshot==null?List.<WorkNetwork.Candidate>of():snapshot.candidates();
        if(selected!=null&&candidates.stream().noneMatch(c->c.id().equals(selected)))selected=null;
        page=Math.max(0,Math.min(page,Math.max(0,(candidates.size()-1)/6)));
        for(int i=0;i<6&&page*6+i<candidates.size();i++){
            var c=candidates.get(page*6+i);
            addRenderableWidget(new KraftButton(leftPos+8,topPos+30+i*20,162,18,Component.literal((c.id().equals(selected)?"> ":"")+font.plainSubstrByWidth(c.name(),92)+" ["+c.id().toString().substring(0,6)+"]"),b->{
                selected=c.id();
                buttons();
            }));
        }
        addPagination(8,162,page,Math.max(1,(candidates.size()+5)/6),value->page=value);
        if(menu.profession!=null)profession=menu.profession;
        boolean industrial=menu.sector==Profession.Sector.INDUSTRIAL;
        var professions=Arrays.stream(Profession.values())
            .filter(value->value.sector==menu.sector&&(menu.profession==null||menu.profession==value));
        if(industrial){
            var portuguese=java.text.Collator.getInstance(Locale.forLanguageTag("pt-BR"));
            professions=professions.sorted(Comparator.comparing(value->value.label,portuguese));
        }
        var options=professions.toList();
        int numberOfPages=industrial?Math.max(1,(options.size()+PROFESSIONS_PER_PAGE-1)/PROFESSIONS_PER_PAGE):1;
        professionPage=Math.min(professionPage,numberOfPages-1);
        int start=professionPage*PROFESSIONS_PER_PAGE;
        int end=industrial?Math.min(options.size(),start+PROFESSIONS_PER_PAGE):options.size();
        for(int index=start;index<end;index++){
            var option=options.get(index);
            int row=index-start;
            addRenderableWidget(new KraftButton(leftPos+181,topPos+30+row*(industrial?17:20),161,
                industrial?15:18,Component.literal((profession==option?"> ":"")+option.label),b->{profession=option;buttons();}));
        }
        if(industrial)addPagination(181,161,professionPage,numberOfPages,value->professionPage=value);
        boolean rehire=candidates.stream().anyMatch(c -> c.id().equals(selected)&&c.rehire(profession));
        Button hire=addRenderableWidget(new KraftButton(leftPos+8,topPos+169,162,18,Component.literal(rehire?"Recontratar grátis":"Contratar"),b->{
            if(selected!=null&&profession!=null)WorkNetwork.CHANNEL.sendToServer(new WorkNetwork.Hire(menu.containerId,menu.stationId,selected,profession.ordinal()));
        }));
        hire.active=snapshot!=null&&selected!=null&&snapshot.cost()>=0&&profession!=null;
    }
    private void aquariumButtons() {
        var state = menu.snapshot;
        if (state == null) return;
        if (!state.employed()) {
            addRenderableWidget(new KraftButton(leftPos+201,topPos+119,96,16,Component.literal("Contratar"),
                    button->WorkNetwork.CHANNEL.sendToServer(new WorkNetwork.Hire(menu.containerId, menu.stationId, new UUID(0,0), -2))));
            return;
        }
        pageButton(menu.settingsPage, () -> { menu.settingsPage = !menu.settingsPage; buttons(); });
        if (menu.settingsPage) {
            int column = (imageWidth - 152) / 2;
            addUpgrade(column, 42, 152, state.level());
            addAppearance(column, 68, 152);
            addLimits(column, 94, 152);
            addDismiss(column, 120, 152, state);
            return;
        }
        var available = Arrays.stream(AquaticSpecies.values()).filter(species -> menu.aquaristQueue(species) >= 0).toList();
        for (int index = 0; index < available.size(); index++) {
            var species = available.get(index);
            int queued = menu.aquaristQueue(species);
            int command = species.ordinal();
            int row = index / 2;
            int rowCount = Math.min(2, available.size() - row * 2);
            int rowWidth = 100 * rowCount + 4 * (rowCount - 1);
            int top = menu.aquaristCapacity() <= 5 ? 93 : menu.aquaristCapacity() <= 9 ? 106 : 118;
            String label = queued == 0 ? species.label : species.label + " (" + queued + ")";
            addRenderableWidget(new KraftButton(leftPos+(imageWidth-rowWidth)/2+(index%2)*104,topPos+top+row*17,
                    100,16,Component.literal(label),button->option(command,13),
                    (button,pose,x,y)->renderTooltip(pose,Component.literal("Esquerdo +1 · Direito −1"),x,y),()->queued>0) {
                @Override protected int faceColor(boolean selected) { return selected ? super.faceColor(true) : 0xFF565452; }
                @Override public boolean mouseClicked(double x,double y,int button) {
                    if (button == 1 && active && visible && isMouseOver(x,y)) {
                        if (queued > 0) {
                            playDownSound(minecraft.getSoundManager());
                            option(command,14);
                        }
                        return true;
                    }
                    return super.mouseClicked(x,y,button);
                }
            });
        }
    }

    private int aquaticSlot(double mouseX, double mouseY) {
        if (!menu.aquaristLayout || menu.settingsPage) return -1;
        for (int index=0;index<menu.aquaristCapacity();index++) {
            var slot=menu.getSlot(index);
            if (mouseX>=leftPos+slot.x && mouseX<leftPos+slot.x+16
                    && mouseY>=topPos+slot.y && mouseY<topPos+slot.y+16) return index;
        }
        return -1;
    }

    @Override protected boolean panelClicked(double x,double y,int button) {
        int index=aquaticSlot(x,y);
        if (index>=0 && button==1 && hasShiftDown() && menu.getCarried().isEmpty()
                && menu.aquaristAnimal(index)>0 && menu.aquaristAnimal(index)<9) {
            option(index,15);
            return true;
        }
        return super.panelClicked(x,y,button);
    }
    private void bakerButtons(){
        pageButton(menu.settingsPage||menu.recoveryPage,()->bakerPage(menu.settingsPage||menu.recoveryPage?0:1));
        var state=menu.snapshot;
        if(menu.recoveryPage||state==null)return;
        if(!state.employed()){
            if(!menu.settingsPage)addRenderableWidget(new KraftButton(leftPos+216,topPos+116,82,17,Component.literal("Contratar"),
                    b->WorkNetwork.CHANNEL.sendToServer(new WorkNetwork.Hire(menu.containerId,menu.stationId,new UUID(0,0),-2))));
            return;
        }
        if(!menu.settingsPage){
            if(menu.hasBakeryOverflow()){
                addRenderableWidget(new KraftButton(leftPos+241,topPos+WorkMenu.BAKER_STOCK_Y-1,60,18,
                        Component.literal("Excedente"),b->bakerPage(2))).active=menu.getCarried().isEmpty();
            }
            return;
        }

        int buttonWidth=152;
        int columnX=(imageWidth-buttonWidth)/2;
        addUpgrade(columnX,42,buttonWidth,state.level());
        addAppearance(columnX,68,buttonWidth);
        addLimits(columnX,94,buttonWidth);
        addDiscardButton(columnX,120,buttonWidth,state.discardLinked());
        addDismiss(columnX,146,buttonWidth,state);
    }

    private void addLimits(int x, int y, int width) {
        var system = menu.sector == Profession.Sector.COMMERCIAL
                ? br.com.kraftcity.logistics.LimitViews.System.COMMERCIAL : br.com.kraftcity.logistics.LimitViews.System.INDUSTRIAL;
        addRenderableWidget(new LimitsButton(leftPos+x,topPos+y,width,KraftGui.CONTROL_HEIGHT,menu.pos,system));
    }

    private void bakerPage(int page) {
        if (!menu.getCarried().isEmpty() || minecraft.gameMode == null) return;
        menu.setBakerPage(page);
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId, 40 + page);
        buttons();
    }

    private void farmerButtons(){
        var state=menu.snapshot;
        pageButton(menu.settingsPage,()->{menu.settingsPage=!menu.settingsPage;buttons();});
        if(!menu.settingsPage){
            if(state!=null&&state.employed())addHerdButtons(state);
            boolean centered=IndustrialRules.centeredArea(menu.profession);
            boolean apiary=menu.profession==Profession.BEEKEEPER;
            for(int i=0;i<5;i++){
                int size=menu.profession==Profession.COLLECTOR?IndustrialRules.collectorWidth(i):centered?IndustrialRules.lumberjackWidth(i):IndustrialRules.minimumSize(menu.profession)+i*2;
                String dimensions=size+"×"+size+(menu.profession==Profession.LUMBERJACK?"×"+IndustrialRules.LUMBERJACK_HEIGHT
                    :apiary?"×"+IndustrialRules.APIARY_HEIGHT:IndustrialRules.husbandry(menu.profession)?"×5":"");
                var button=addRenderableWidget(new KraftButton(leftPos+areaButtonX(i),topPos+FARM_AREA_Y,
                    areaButtonWidth(),17,Component.literal(dimensions),b->option(size,0)));
                button.active=state!=null&&size<=IndustrialRules.maximumSize(menu.profession,state.level());
            }
            if(state!=null&&!state.employed())addRenderableWidget(new KraftButton(leftPos+222,topPos+142,75,16,
                Component.literal("Contratar"),b->hireAction(-2)));
            return;
        }
        int column=(imageWidth-152)/2;
        addLimits(column,94,152);
        if(state==null)return;
        addDiscardButton(column,120,152,state.discardLinked());
        if(state.employed()){
            addUpgrade(column,42,152,state.level());
            addAppearance(column,68,152);
            addDismiss(column,146,152,state);
        }else{
            addRenderableWidget(new KraftButton(leftPos+column,topPos+146,152,18,
                Component.literal("Contratar"),b->hireAction(-2)));
        }
        boolean extra=menu.profession==Profession.COLLECTOR||menu.profession==Profession.WOLF_TRAINER;
        if(menu.profession==Profession.COLLECTOR)
            addCollectorChest(column,172,"Baú de Coleta",state.collectorSourceLinked(),7,8);
        if(menu.profession==Profession.WOLF_TRAINER)
            addRenderableWidget(new KraftButton(leftPos+column,topPos+172,152,18,Component.literal("Lobos"),
                b->minecraft.setScreen(new WolfTrainerScreen(this,menu))));
        if(state.paymentBalance()){
            addRenderableWidget(new KraftButton(leftPos+column,topPos+(extra?198:172),152,18,Component.literal("Saldo"),b->hireAction(-3),
                (button,pose,mouseX,mouseY)->renderTooltip(pose,Component.literal("Receber esmeraldas do pagamento anterior"),mouseX,mouseY)));
        }
    }

    private void addHerdButtons(WorkNetwork.Snapshot state){
        int row=0;
        for(var species:HerdQuotas.species(menu.profession)){
            int count=HerdQuotas.configured(state.herdQuotas(),species);
            var label=Component.literal(species.label+" "+count);
            addRenderableWidget(new KraftButton(leftPos+5,topPos+67+row++*18,60,16,label,
                button->option(species.ordinal(),9),(button,pose,x,y)->renderTooltip(pose,
                    Component.literal("Esquerdo: +1 • Direito: −1"),x,y)){
                @Override public boolean mouseClicked(double x,double y,int button){
                    if(button==1&&active&&visible&&isMouseOver(x,y)){
                        playDownSound(minecraft.getSoundManager());
                        if(count>0)option(species.ordinal(),10);
                        return true;
                    }
                    return super.mouseClicked(x,y,button);
                }
            });
        }
    }
    private void addCollectorChest(int x,int y,String label,boolean linked,int bind,int unlink) {
        var button=new KraftButton(leftPos+x,topPos+y,152,18,Component.literal(label+(linked?" ✓":"")),
            pressed->{
                if(!linked){option(0,bind);return;}
                minecraft.setScreen(new KraftConfirmScreen(confirmed->{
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

    private void addDismiss(int x,int y,int width,WorkNetwork.Snapshot state){
        addRenderableWidget(new KraftButton(leftPos+x,topPos+y,width,KraftGui.CONTROL_HEIGHT,
            Component.translatable("gui.kraftcity.dismiss"),button->minecraft.setScreen(new KraftConfirmScreen(confirmed->{
                minecraft.setScreen(this);
                if(confirmed)WorkNetwork.CHANNEL.sendToServer(new WorkNetwork.Dismiss(menu.containerId,menu.stationId,state.epoch()));
            },Component.literal("Demitir trabalhador?"),Component.literal("O trabalhador conserva seu histórico profissional."),
                Component.literal("Demitir"),Component.literal("Cancelar")))));
    }
    private void addAppearance(int x,int y,int width){
        addRenderableWidget(new KraftButton(leftPos+x,topPos+y,width,18,Component.literal("Aparência"),
            button->WorkNetwork.CHANNEL.sendToServer(new WorkNetwork.Appearance(menu.containerId,menu.stationId))));
    }
    private void addUpgrade(int x,int y,int width,int level){
        var button=addRenderableWidget(new KraftButton(leftPos+x,topPos+y,width,18,
                Component.literal(level>=5?"Nível máximo":"Aumentar Nível"),
                b->WorkNetwork.CHANNEL.sendToServer(new WorkNetwork.Upgrade(menu.containerId,menu.stationId))));
        int goal=workshopGoal(level);
        button.active=level<5&&(goal==0||menu.snapshot!=null&&menu.snapshot.xp()>=goal);
    }

    private void hireAction(int operation){
        WorkNetwork.CHANNEL.sendToServer(new WorkNetwork.Hire(menu.containerId,menu.stationId,new UUID(0,0),operation));
    }
    private int farmerXpWidth(){
        var state=menu.snapshot;
        int goal=state==null?0:workshopGoal(state.level());
        if(state!=null&&state.employed()&&goal>0){
            int previous=state.level()<=1?0:workshopGoal(state.level()-1);
            return (int)(Math.max(0,Math.min(goal-previous,state.xp()-previous))*XP_WIDTH/(goal-previous));
        }
        return state!=null&&state.employed()?IndustrialRules.farmerXpBarWidth(state.level(),state.xp(),XP_WIDTH):0;
    }

    private int workshopGoal(int level){
        if(menu.profession==Profession.FISHERMAN)return br.com.kraftcity.industry.FishermanWork.captureGoal(level);
        if(menu.profession==Profession.MINER)return br.com.kraftcity.industry.MinerWork.blockGoal(level);
        if(menu.profession==Profession.AQUARIST)return AquaristWork.experienceGoal(level);
        if(menu.sector==Profession.Sector.COMMERCIAL)return br.com.kraftcity.commerce.CommercialWork.productionExperienceGoal(level);
        return 0;
    }

    private String workshopExperience(WorkNetwork.Snapshot state){
        if(menu.aquaristLayout)return AquaristWork.experienceText(state.level(),state.xp());
        int goal=workshopGoal(state.level());
        if(state.level()>=IndustrialRules.MAX_LEVEL&&state.xp()>=goal)
            return "Proficiência máxima: "+goal+"/"+goal;
        String label = menu.sector == Profession.Sector.COMMERCIAL ? "Unidades produzidas: "
                : menu.profession == Profession.MINER ? "Blocos minerados: " : "Peixes capturados: ";
        return label + state.xp() + "/" + goal;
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
        KraftGui.panel(pose,leftPos,topPos,imageWidth,imageHeight);
        KraftGui.header(pose,leftPos,topPos,imageWidth,menu.hiring?19:menu.fieldLayout||menu.bakerLayout||menu.aquaristLayout?29:23);
        if(menu.fieldLayout)drawFarmerBackground(pose);
        if(menu.bakerLayout||!menu.hiring&&!menu.fieldLayout)
            WorkerTextures.drawExperience(pose,leftPos+(imageWidth-XP_WIDTH)/2,topPos+(menu.bakerLayout||menu.aquaristLayout?XP_Y:17),farmerXpWidth());
        if(menu.hiring){
            KraftGui.well(pose,leftPos+6,topPos+28,166,160);
            KraftGui.well(pose,leftPos+179,topPos+28,165,160);
        }
        for(var slot:menu.slots)if(slot.isActive())KraftGui.slot(pose,leftPos+slot.x,topPos+slot.y);
    }
    private int areaButtonX(int option){
        return wideAreaButtons()?LUMBER_AREA_X+option*LUMBER_AREA_STEP:FARM_AREA_X+option*FARM_AREA_STEP;
    }

    private int areaButtonWidth(){
        return wideAreaButtons()?LUMBER_BUTTON_WIDTH:FARM_AREA_WIDTH;
    }

    private boolean wideAreaButtons(){
        return IndustrialRules.centeredArea(menu.profession)||menu.profession==Profession.BEEKEEPER||IndustrialRules.husbandry(menu.profession);
    }
    private void drawFarmerBackground(PoseStack pose){
        WorkerTextures.drawExperience(pose,leftPos+(imageWidth-XP_WIDTH)/2,topPos+XP_Y,farmerXpWidth());
        if(menu.settingsPage)return;
        KraftGui.well(pose,leftPos+66,topPos+66,174,55);
        KraftGui.well(pose,leftPos+66,topPos+154,174,78);
        var state=menu.snapshot;
        int minSize=IndustrialRules.minimumSize(menu.profession);
        if(state!=null&&state.size()>=minSize&&state.size()<=IndustrialRules.maximumSize(menu.profession,5)){
            int index=switch(menu.profession){
                case COLLECTOR->IndustrialRules.collectorOption(state.size());
                case LUMBERJACK->IndustrialRules.lumberjackOption(state.size());
                default->(state.size()-minSize)/2;
            };
            if(index<0)return;
            int x=leftPos+areaButtonX(index);
            fill(pose,x-1,topPos+FARM_AREA_Y-1,x+areaButtonWidth()+1,topPos+FARM_AREA_Y+18,KraftGui.ACCENT);
        }
    }
    @Override protected void renderLabels(PoseStack pose,int mx,int my){
        if (menu.aquaristLayout) {
            drawAquariumLabels(pose);
            return;
        }
        if(menu.fieldLayout){
            drawCenteredString(pose,font,farmerTitle(imageWidth-54),imageWidth/2,8,0xFFF6E8CC);
            if(menu.settingsPage)return;
            String[] inputs=menu.profession==Profession.COLLECTOR?new String[0]:menu.farmer?FARM_INPUTS:menu.profession==Profession.LUMBERJACK
                ?new String[]{"Machado","Mudas"}:new String[]{"Tesoura","Frasco de Vidro","Flor"};
            if(IndustrialRules.husbandry(menu.profession)){
                inputs=switch(menu.profession){
                    case BUTCHER->new String[]{"Machado","Semente","Trigo","Cenoura"};
                    case SHEPHERD->new String[]{"Tesoura","Trigo"};
                    case BREEDER->new String[]{"Sementes","Trigo"};
                    default->new String[]{"Osso"};
                };
            }
            if(menu.snapshot!=null&&!menu.snapshot.operationStatus().isEmpty()){
                String status=KraftGui.fit(font,menu.snapshot.operationStatus(),100);
                font.draw(pose,status,imageWidth-10-font.width(status),inventoryLabelY,KraftGui.SECONDARY);
            }
            if(menu.snapshot!=null&&HerdQuotas.applies(menu.profession)){
                int configured=HerdQuotas.species(menu.profession).stream()
                    .mapToInt(species->HerdQuotas.configured(menu.snapshot.herdQuotas(),species)).sum();
                drawCenteredString(pose,font,"Vagas",273,74,KraftGui.SECONDARY);
                drawCenteredString(pose,font,configured+"/"+IndustrialRules.husbandryCapacity(menu.snapshot.size()),
                    273,85,KraftGui.TEXT);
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
        drawCenteredString(pose,font,menu.hiring?title.getString():farmerTitle(imageWidth-56),imageWidth/2,6,KraftGui.TEXT);
        if(menu.settingsPage)return;
        font.draw(pose,playerInventoryTitle,inventoryLabelX,inventoryLabelY,0xFFFFFF);
        var s=menu.snapshot;
        if(menu.hiring){
            font.draw(pose,"Residentes desempregados",8,19,0xFFFFFF);font.draw(pose,"Profissões",181,19,0xFFFFFF);
            if(s!=null&&s.candidates().isEmpty())font.draw(pose,"Nenhum elegível carregado.",8,35,0xFFE1C6A7);
            drawPagination(pose,8,162,page);
            if(menu.sector==Profession.Sector.INDUSTRIAL)drawPagination(pose,181,161,professionPage);
            if(s!=null&&!s.status().isEmpty()){
                font.draw(pose,KraftGui.fit(font,s.status(),155),184,189,0xFFFFCC66);
            }
        }else{
            font.draw(pose,"Estoque",8,30,KraftGui.SECONDARY);
            String[] labels={menu.profession==Profession.MINER?"Picareta":"Vara","Insumo","Reserva","Equip."};
            int inputStep=menu.profession==Profession.MINER||menu.profession==Profession.FISHERMAN?WorkMenu.WORKSHOP_INPUT_STEP:36;
            for(int i=0;i<labels.length;i++)
                drawCenteredString(pose,font,KraftGui.fit(font,labels[i],inputStep-2),WorkMenu.WORKSHOP_INPUT_X+8+i*inputStep,91,KraftGui.SECONDARY);
            drawCenteredString(pose,font,"Esmeralda",282,91,KraftGui.SECONDARY);
            if(s!=null){
                if(menu.profession==Profession.MINER){
                    if(s.employed())font.draw(pose,workshopExperience(s),8,114,KraftGui.TEXT);
                    if(!s.operationStatus().isEmpty())font.draw(pose,KraftGui.fit(font,s.operationStatus(),334),8,125,KraftGui.SECONDARY);
                }else if(menu.profession==Profession.FISHERMAN&&s.employed()){
                    font.draw(pose,KraftGui.fit(font,workshopExperience(s),171),8,143,KraftGui.TEXT);
                }else font.draw(pose,"Área "+s.size()+"×"+s.size()+"  ·  "+s.xp()+" XP",8,143,KraftGui.TEXT);
                if(menu.profession==Profession.FISHERMAN&&s.employed()){
                    font.draw(pose,"Pesca "+s.elapsed()/20+" / "+s.duration()/20+" s",187,127,KraftGui.SECONDARY);
                    KraftGui.progress(pose,187,142,155,7,s.elapsed(),s.duration());
                }
            }
            if(menu.sector==Profession.Sector.COMMERCIAL&&s!=null){
                if(s.employed()){
                    font.draw(pose,"Operação: "+s.elapsed()/20+" / "+s.duration()/20+" s",110,125,0xFFFFFF);
                    KraftGui.progress(pose,110,135,232,5,s.elapsed(),s.duration());
                }else font.draw(pose,"Pausa: "+s.elapsed()/20+" s",110,125,0xFFFFCC66);
                font.draw(pose,font.plainSubstrByWidth(s.operationStatus(),334),8,187,0xFFFFCC66);
            }
        }
    }

    private void drawAquariumLabels(PoseStack pose) {
        drawCenteredString(pose,font,farmerTitle(imageWidth-54),imageWidth/2,8,KraftGui.TEXT);
        if (menu.settingsPage) return;
        var state=menu.snapshot;
        if (state!=null && state.employed()) {
            int living=0;
            for (int index=0;index<menu.aquaristCapacity();index++) {
                int animal=menu.aquaristAnimal(index);
                if (animal>0 && animal<5) living++;
                if (animal==0 || menu.getSlot(index).hasItem()) continue;
                var slot=menu.getSlot(index);
                var species=AquaticSpecies.values()[(animal-1)%4];
                itemRenderer.renderGuiItem(new net.minecraft.world.item.ItemStack(species.bucket()),slot.x,slot.y);
                int color=animal<5?0xFF79C684:animal<9?0xFFCABF88:animal<13?0xFFD7675B:0xFFABA6A0;
                fill(pose,slot.x+12,slot.y+1,slot.x+16,slot.y+4,color);
            }
            font.draw(pose,"Animais "+living+"/"+menu.aquaristCapacity(),8,33,KraftGui.TEXT);
            font.draw(pose,KraftGui.fit(font,state.operationStatus(),208),90,33,KraftGui.SECONDARY);
            font.draw(pose,KraftGui.fit(font,workshopExperience(state),91),8,48,KraftGui.TEXT);
        }
        font.draw(pose,"Alga ("+menu.getSlot(AquaristWork.KELP).getItem().getCount()+")",104,48,KraftGui.SECONDARY);
        font.draw(pose,"Baldes vazios",224,48,KraftGui.SECONDARY);
        font.draw(pose,playerInventoryTitle,inventoryLabelX,inventoryLabelY,KraftGui.TEXT);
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

    @Override protected boolean panelScrolled(double mx,double my,double delta){
        if(menu.bakerLayout&&!menu.settingsPage&&!menu.recoveryPage&&menu.snapshot!=null
                &&menu.snapshot.quotas().size()>VISIBLE_QUOTAS&&mx>=leftPos&&mx<leftPos+imageWidth
                &&my>=topPos+QUOTA_Y&&my<topPos+QUOTA_Y+10&&delta!=0){
            quotaOffset=Math.max(0,Math.min(menu.snapshot.quotas().size()-VISIBLE_QUOTAS,quotaOffset+(delta>0?-1:1)));
            return true;
        }
        return super.panelScrolled(mx,my,delta);
    }

    private void drawBakerLabels(PoseStack pose,WorkNetwork.Snapshot state){
        boolean pastry=menu.profession==Profession.CONFECTIONER;
        boolean smoker=menu.profession==Profession.GRILL_COOK;
        String status=state==null?"":state.operationStatus();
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
        KraftGui.progress(pose,72,61,162,7,menu.bakerProgress(),br.com.kraftcity.commerce.BakerWork.RECIPE_TICKS);
        font.draw(pose,percent+"%",241,60,0xFFF6E8CC);
        if(smoker&&state!=null){
            drawCenteredString(pose,font,"Carnes: "+state.grillMeatToday()+"/"
                +br.com.kraftcity.commerce.SpecialtyWork.grillMeatLimit(state.level()),imageWidth/2,QUOTA_Y,0xFFF6E8CC);
        }else if(pastry&&state!=null&&!state.quotas().isEmpty()){
            drawIngredientQuotas(pose,state);
        }else if(menu.profession==Profession.BAKER&&status.startsWith("Trigo hoje:")){
            int separator=status.indexOf(" · ");
            String quota=separator<0?status:status.substring(0,separator);
            drawCenteredString(pose,font,quota,imageWidth/2,QUOTA_Y,0xFFF6E8CC);
            status=separator<0?"":status.substring(separator+3);
        }
        drawCenteredString(pose,font,"Inventário compartilhado",imageWidth/2,84,0xFFF6E8CC);
        font.draw(pose,KraftGui.fit(font,status,290),8,115,0xFFFFCC66);
    }

    @Override protected void renderPanel(PoseStack pose,int mx,int my,float partial){
        super.renderPanel(pose,mx,my,partial);renderTooltip(pose,mx,my);
        if(menu.snapshot==null||!menu.snapshot.employed())return;
        int x=mx-leftPos,y=my-topPos;
        if (menu.aquaristLayout && !menu.settingsPage && x>=90 && x<imageWidth-8 && y>=33 && y<42
                && !menu.snapshot.operationStatus().isBlank()) {
            renderTooltip(pose,Component.literal(menu.snapshot.operationStatus()),mx,my);
            return;
        }
        int aquariumIndex=aquaticSlot(mx,my);
        if (aquariumIndex>=0 && !menu.getSlot(aquariumIndex).hasItem()) {
            int animal=menu.aquaristAnimal(aquariumIndex);
            if(animal>0){
                var species=AquaticSpecies.values()[(animal-1)%4];
                String state=animal<5?"Vivo":animal<9?"Descarregado":animal<13?"Morto":"Vínculo removido";
                renderTooltip(pose,Component.literal(species.label+" · "+state+(animal<9?" · Shift + direito desvincula":"")),mx,my);
                return;
            }
        }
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
        if(menu.hiring)return;
        if(x>=32&&x<imageWidth-32&&y>=6&&y<16){
            renderTooltip(pose,Component.literal(farmerTitle(Integer.MAX_VALUE)),mx,my);
        }else if(menu.bakerLayout&&!menu.settingsPage&&!menu.recoveryPage&&y>=114&&y<124
                &&x>=8&&x<imageWidth-8&&!menu.snapshot.operationStatus().isEmpty()){
            renderTooltip(pose,Component.literal(menu.snapshot.operationStatus()),mx,my);
        }else if(x>=(imageWidth-XP_WIDTH)/2&&x<(imageWidth+XP_WIDTH)/2&&y>=(menu.fieldLayout||menu.bakerLayout||menu.aquaristLayout?XP_Y:17)&&y<(menu.fieldLayout||menu.bakerLayout||menu.aquaristLayout?XP_Y:17)+5){
            var state=menu.snapshot;
            String text=workshopGoal(state.level())>0?workshopExperience(state)
                :state.level()>=IndustrialRules.MAX_LEVEL?"Nível máximo · "+state.xp()+" XP"
                :IndustrialRules.farmerXpIntoLevel(state.level(),state.xp())+" / "+IndustrialRules.FARMER_XP_PER_LEVEL+" XP";
            renderTooltip(pose,Component.literal(text),mx,my);
        }
    }
}
