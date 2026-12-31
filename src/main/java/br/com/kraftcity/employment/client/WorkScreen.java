package br.com.kraftcity.employment.client;

import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import net.minecraft.core.registries.BuiltInRegistries;

import br.com.kraftcity.employment.*;
import br.com.kraftcity.employment.WorkMenu.HerdPage;
import br.com.kraftcity.client.gui.*;
import br.com.kraftcity.industry.IndustrialRules;
import br.com.kraftcity.industry.HerdQuotas;
import br.com.kraftcity.aquarium.AquaticSpecies;
import br.com.kraftcity.aquarium.AquaristWork;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

public final class WorkScreen extends KraftContainerScreen<WorkMenu> {
    private UUID selected;
    private Profession profession;
    private br.com.kraftcity.military.MilitaryRole militaryRole = br.com.kraftcity.military.MilitaryRole.WARRIOR;
    private int page;
    private int professionPage;
    private static final int PROFESSIONS_PER_PAGE=7;
    private static final int LUMBER_AREA_X=18, LUMBER_AREA_STEP=54, LUMBER_BUTTON_WIDTH=52;
    private static final int FARM_AREA_WIDTH=40, FARM_AREA_STEP=42;
    private static final int FARM_AREA_X=(WorkMenu.FARM_WIDTH-(4*FARM_AREA_STEP+FARM_AREA_WIDTH))/2;
    private static final int FARM_AREA_Y=123, XP_WIDTH=182, XP_Y=22;
    private static final String[] FARM_INPUTS={"Enxada","Farinha de Osso","Balde de Água"};

    public WorkScreen(WorkMenu menu,Inventory inventory,Component title){
        super(menu,inventory,title, menu.aquaristLayout?WorkMenu.AQUARIUM_WIDTH:menu.fieldLayout?WorkMenu.FARM_WIDTH:menu.bakerLayout?WorkMenu.BAKER_WIDTH:350,
                menu.aquaristLayout?WorkMenu.AQUARIUM_HEIGHT:menu.fieldLayout?WorkMenu.FARM_HEIGHT:menu.bakerLayout?WorkMenu.BAKER_HEIGHT:!menu.hiring&&menu.sector==Profession.Sector.COMMERCIAL?296:280);
        inventoryLabelX=menu.fieldLayout||menu.aquaristLayout?WorkMenu.FARM_GRID_X:menu.bakerLayout?WorkMenu.BAKER_GRID_X:94;
        inventoryLabelY=menu.aquaristLayout?153:menu.fieldLayout?146:menu.bakerLayout?128:!menu.hiring&&menu.sector==Profession.Sector.COMMERCIAL?203:187;
        titleLabelY=6;
    }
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

    private void drawPagination(GuiGraphics pose,int x,int width,int current){
        pose.drawCenteredString(font,"Pág. "+(current+1),x+width/2,156,0xFFFFFFFF);
    }
    private void buttons(){
        clearWidgets();
        if (!menu.hiring && !menu.settingsPage && !menu.recoveryPage && (!menu.herdLayout || menu.herdPage() == HerdPage.WORKPLACE)
                && menu.snapshot != null && !menu.snapshot.employed()) {
            addRenderableWidget(new HireResidentButton(leftPos, topPos, () -> hireAction(-2))).active = menu.getCarried().isEmpty();
        }
        if(menu.aquaristLayout){aquariumButtons();return;}if(menu.fieldLayout){farmerButtons();return;}if(menu.bakerLayout){bakerButtons();return;}if(!menu.hiring){
            if(menu.profession!=null){
                pageButton(menu.settingsPage,()->{menu.settingsPage=!menu.settingsPage;buttons();});
                if(menu.settingsPage){
                    addLocator((imageWidth-152)/2,172,152,menu.snapshot);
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
            return;
        }
        hiringButtons();
    }

    private int candidateLevel(WorkNetwork.Candidate candidate) {
        return menu.sector == Profession.Sector.MILITARY ? candidate.level(militaryRole) : candidate.level(profession);
    }

    private void hiringButtons() {
        var snapshot = menu.snapshot;
        boolean military = menu.sector == Profession.Sector.MILITARY;
        boolean industrial = menu.sector == Profession.Sector.INDUSTRIAL;
        var options = Arrays.stream(Profession.values())
                .filter(job -> job.sector == menu.sector && (menu.profession == null || menu.profession == job))
                .sorted(industrial ? Comparator.comparing(job -> job.label,
                        java.text.Collator.getInstance(Locale.forLanguageTag("pt-BR"))) : Comparator.naturalOrder()).toList();
        if (profession == null && !options.isEmpty()) profession = options.getFirst();
        var candidates = snapshot == null ? List.<WorkNetwork.Candidate>of() : snapshot.candidates().stream()
                .sorted(Comparator.comparingInt(this::candidateLevel).reversed()).toList();
        if (selected != null && candidates.stream().noneMatch(candidate -> candidate.id().equals(selected))) selected = null;
        page = Math.clamp(page, 0, Math.max(0, (candidates.size() - 1) / 6));
        for (int row = 0; row < 6 && page * 6 + row < candidates.size(); row++) {
            var candidate = candidates.get(page * 6 + row);
            int level = candidateLevel(candidate);
            String suffix = " — Lv. " + Math.max(1, level) + " [" + candidate.id().toString().substring(0, 6) + "]";
            String prefix = candidate.id().equals(selected) ? "> " : "";
            String label = prefix + KraftGui.fit(font, candidate.name(), 154 - font.width(prefix + suffix)) + suffix;
            var tooltip = level > 0 ? Tooltip.create(Component.literal("Recontratação gratuita")) : null;
            addRenderableWidget(new KraftButton(leftPos + 8, topPos + 30 + row * 20, 162, 18,
                    Component.literal(label), button -> { selected = candidate.id(); buttons(); }, tooltip) {
                @Override protected int faceColor(boolean selected) {
                    return level > 0 ? 0xFF34764B : super.faceColor(selected);
                }
            });
        }
        addPagination(8, 162, page, Math.max(1, (candidates.size() + 5) / 6), value -> page = value);
        var selectedCandidate = candidates.stream().filter(candidate -> candidate.id().equals(selected)).findFirst().orElse(null);
        if (military) {
            for (var role : br.com.kraftcity.military.MilitaryRole.values()) {
                boolean free = selectedCandidate != null && selectedCandidate.level(role) > 0;
                String label = role.label + " — " + (free ? "grátis" : role.price + " esmeraldas");
                addRenderableWidget(new KraftButton(leftPos + 181, topPos + 30 + 20 * role.ordinal(), 161, 18,
                        Component.literal(label), button -> { militaryRole = role; page = 0; buttons(); }, null,
                        () -> militaryRole == role));
            }
        } else {
            int pages = industrial ? Math.max(1, (options.size() + PROFESSIONS_PER_PAGE - 1) / PROFESSIONS_PER_PAGE) : 1;
            professionPage = Math.min(professionPage, pages - 1);
            int start = professionPage * PROFESSIONS_PER_PAGE;
            int end = industrial ? Math.min(options.size(), start + PROFESSIONS_PER_PAGE) : options.size();
            for (int index = start; index < end; index++) {
                var option = options.get(index);
                addRenderableWidget(new KraftButton(leftPos + 181, topPos + 30 + (index - start) * (industrial ? 17 : 20),
                        161, industrial ? 15 : 18, Component.literal(option.label),
                        button -> { profession = option; page = 0; buttons(); }, null, () -> profession == option));
            }
            if (industrial) addPagination(181, 161, professionPage, pages, value -> professionPage = value);
        }
        boolean rehire = selectedCandidate != null && candidateLevel(selectedCandidate) > 0;
        var hire = addRenderableWidget(new KraftButton(leftPos + 8, topPos + 169, 162, 18,
                Component.literal(rehire ? "Recontratar grátis" : "Contratar"), button ->
                ClientPacketDistributor.sendToServer(new WorkNetwork.Hire(menu.containerId, menu.stationId, selected,
                        military ? militaryRole.selection() : profession.ordinal()))));
        hire.active = snapshot != null && selected != null && snapshot.cost() >= 0 && (military || profession != null);
    }

    private void aquariumButtons() {
        var state = menu.snapshot;
        pageButton(menu.settingsPage, () -> { menu.settingsPage = !menu.settingsPage; buttons(); });
        if (menu.settingsPage) addLocator((imageWidth-152)/2,146,152,state);
        if (state == null) return;
        if (!state.employed()) return;
        if (menu.settingsPage) {
            int column = (imageWidth - 152) / 2;
            addUpgrade(column, 42, 152, state.level());
            addAppearance(column, 68, 152);
            addLimits(column, 94, 152);
            addDismiss(column, 120, 152, state);
            return;
        }
        var available = Arrays.stream(AquaticSpecies.values()).filter(species -> menu.aquaristQueue(species) >= 0).toList();
        int columns=available.size()>4?3:2;
        int buttonWidth=columns==3?96:100;
        for (int index = 0; index < available.size(); index++) {
            var species = available.get(index);
            int queued = menu.aquaristQueue(species);
            int command = species.ordinal();
            int row = index / columns;
            int rowCount = Math.min(columns, available.size() - row * columns);
            int rowWidth = buttonWidth * rowCount + 4 * (rowCount - 1);
            int top = menu.aquaristCapacity() <= 5 ? 93 : menu.aquaristCapacity() <= 9 ? 106 : 118;
            String label = queued == 0 ? species.label : species.label + " (" + queued + ")";
            addRenderableWidget(new KraftButton(leftPos+(imageWidth-rowWidth)/2+(index%columns)*(buttonWidth+4),topPos+top+row*17,
                    buttonWidth,16,Component.literal(label),button->option(command,13),
                    net.minecraft.client.gui.components.Tooltip.create(Component.literal("Esquerdo +1 · Direito −1")),()->queued>0) {
                @Override protected int faceColor(boolean selected) { return selected ? super.faceColor(true) : 0xFF565452; }
                @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubled) {
                    double x = event.x(), y = event.y();
                    if (event.button() == 1 && active && visible && isMouseOver(x,y)) {
                        if (queued > 0) {
                            playDownSound(minecraft.getSoundManager());
                            option(command,14);
                        }
                        return true;
                    }
                    return super.mouseClicked(event, doubled);
                }
            });
        }
    }

    private void bakerButtons(){
        pageButton(menu.settingsPage||menu.recoveryPage,()->bakerPage(menu.settingsPage||menu.recoveryPage?0:1));
        var state=menu.snapshot;
        if(menu.recoveryPage)return;
        if(menu.settingsPage)addLocator((imageWidth-152)/2,172,152,state);
        if(state==null)return;
        if(!state.employed()) return;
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
        if (menu.herdLayout) {
            herdNavigation();
            if (menu.herdPage() == HerdPage.ANIMALS) {
                if (state != null) addHerdButtons(state);
                return;
            }
            if (menu.herdPage() == HerdPage.WORKER) {
                contractedWorkerButtons(state);
                return;
            }
            addLimits(22, 35, 128);
            if (state != null) addDiscardButton(156, 35, 128, state.discardLinked());
        } else {
            pageButton(menu.settingsPage,()->{menu.settingsPage=!menu.settingsPage;buttons();});
        }
        if(!menu.settingsPage){
            boolean centered=IndustrialRules.centeredArea(menu.profession);
            boolean apiary=menu.profession==Profession.BEEKEEPER;
            boolean trainer=menu.profession==Profession.WOLF_TRAINER;
            for(int i=0;i<(trainer?1:5);i++){
                int size=menu.profession==Profession.COLLECTOR?IndustrialRules.collectorWidth(i):centered?IndustrialRules.lumberjackWidth(i):IndustrialRules.minimumSize(menu.profession)+i*2;
                String dimensions=size+"×"+size+(menu.profession==Profession.LUMBERJACK?"×"+IndustrialRules.LUMBERJACK_HEIGHT
                    :apiary?"×"+IndustrialRules.APIARY_HEIGHT:IndustrialRules.husbandry(menu.profession)?"×5":"");
                var button=addRenderableWidget(new KraftButton(leftPos+areaButtonX(i),topPos+FARM_AREA_Y,
                    areaButtonWidth(),17,Component.literal(dimensions),b->option(size,0)));
                button.active=!trainer&&state!=null&&size<=IndustrialRules.maximumSize(menu.profession,state.level());
            }
            return;
        }
        int column=(imageWidth-152)/2;
        addLimits(column,94,152);
        boolean extra=menu.profession==Profession.COLLECTOR||menu.profession==Profession.WOLF_TRAINER;
        boolean balance=state!=null&&state.paymentBalance();
        int locatorY=extra&&balance?215:extra||balance?198:172;
        addLocator(column,locatorY,152,state);
        if(state==null)return;
        addDiscardButton(column,120,152,state.discardLinked());
        if(state.employed()){
            addUpgrade(column,42,152,state.level());
            addAppearance(column,68,152);
            addDismiss(column,146,152,state);
        }
        if(menu.profession==Profession.COLLECTOR)
            addCollectorChest(column,172,"Baú de Coleta",state.collectorSourceLinked(),7,8);
        if(menu.profession==Profession.WOLF_TRAINER)
            addRenderableWidget(new KraftButton(leftPos+column,topPos+172,152,18,Component.literal("Lobos"),
                b->minecraft.setScreen(new WolfTrainerScreen(this,menu))));
        if(state.paymentBalance()){
            addRenderableWidget(new KraftButton(leftPos+column,topPos+(extra?194:172),152,18,Component.literal("Saldo"),b->hireAction(-3),
                net.minecraft.client.gui.components.Tooltip.create(Component.literal("Receber esmeraldas do pagamento anterior"))));
        }
    }

    private static final int HERD_COLUMNS = 3, HERD_VISIBLE_ROWS = 5;
    private static final int HERD_ROW_STEP = 28, HERD_TOP = 62;
    private static final int HERD_SCROLL_X = 284, HERD_SCROLL_HEIGHT = HERD_VISIBLE_ROWS * HERD_ROW_STEP - 4;
    private static final int HERD_SCROLL_WIDTH = 10;
    private int herdRow;
    private boolean draggingHerdScroll;
    private double herdScrollGrab;

    private void herdNavigation() {
        int pageX = imageWidth - KraftGui.PAGE_RIGHT - KraftGui.PAGE_WIDTH;
        switch (menu.herdPage()) {
            case WORKPLACE -> herdPageButton(pageX, false, HerdPage.ANIMALS, "Administração dos animais");
            case ANIMALS -> {
                herdPageButton(pageX - KraftGui.PAGE_WIDTH - 4, true, HerdPage.WORKPLACE, "Estabelecimento");
                herdPageButton(pageX, false, HerdPage.WORKER, "Contratado");
            }
            case WORKER -> herdPageButton(pageX - KraftGui.PAGE_WIDTH - 4, true, HerdPage.ANIMALS, "Administração dos animais");
        }
    }

    private void herdPageButton(int x, boolean previous, HerdPage page, String label) {
        var button = addRenderableWidget(new KraftButton(leftPos + x, topPos + KraftGui.PAGE_TOP,
                KraftGui.PAGE_WIDTH, KraftGui.PAGE_HEIGHT, Component.literal(previous ? "‹" : "›"), pressed -> {
                    if (minecraft.gameMode == null || !menu.setHerdPage(page)) return;
                    minecraft.gameMode.handleInventoryButtonClick(menu.containerId, WorkMenu.HERD_PAGE_BUTTON + page.ordinal());
                    draggingHerdScroll = false;
                    buttons();
                }, Tooltip.create(Component.literal(label))));
        button.active = menu.getCarried().isEmpty();
    }

    private void contractedWorkerButtons(WorkNetwork.Snapshot state) {
        addLocator(156,102,128,state);
        if (state == null) return;
        int centered = (imageWidth - 152) / 2;
        if (state.employed()) {
            addUpgrade(22, 76, 128, state.level());
            addAppearance(156, 76, 128);
            addDismiss(22, 102, 128, state);
        }
        if (state.paymentBalance()) {
            addRenderableWidget(new KraftButton(leftPos + centered, topPos + 126, 152, 18,
                    Component.literal("Saldo"), button -> hireAction(-3),
                    Tooltip.create(Component.literal("Receber esmeraldas do pagamento anterior"))));
        }
    }

    private int herdRows() {
        return (HerdQuotas.species(menu.profession).size() + HERD_COLUMNS - 1) / HERD_COLUMNS;
    }

    private int herdScrollLimit() { return Math.max(0, herdRows() - HERD_VISIBLE_ROWS); }

    private int herdThumbHeight() {
        return Math.max(14, HERD_SCROLL_HEIGHT * HERD_VISIBLE_ROWS / herdRows());
    }

    private int herdThumbTop() {
        return HERD_TOP + (HERD_SCROLL_HEIGHT - herdThumbHeight()) * herdRow / herdScrollLimit();
    }

    private void scrollHerdTo(int row) {
        int next = Math.clamp(row, 0, herdScrollLimit());
        if (herdRow != next) {
            herdRow = next;
            buttons();
        }
    }

    private void addHerdButtons(WorkNetwork.Snapshot state) {
        var speciesList = HerdQuotas.species(menu.profession);
        herdRow = Math.min(herdRow, herdScrollLimit());
        int first = herdRow * HERD_COLUMNS;
        int end = Math.min(speciesList.size(), first + HERD_VISIBLE_ROWS * HERD_COLUMNS);
        int width = 82, gap = 6;
        for (int index = first; index < end; index++) {
            var species = speciesList.get(index);
            int row = (index - first) / HERD_COLUMNS;
            int column = (index - first) % HERD_COLUMNS;
            int count = HerdQuotas.configured(state.herdQuotas(), species);
            int inRow = Math.min(HERD_COLUMNS, end - first - row * HERD_COLUMNS);
            int rowWidth = inRow * width + (inRow - 1) * gap;
            int x = (imageWidth - rowWidth) / 2 + column * (width + gap);
            String suffix = " " + count;
            var label = Component.literal(KraftGui.fit(font, species.label, width - 8 - font.width(suffix)) + suffix);
            var button = addRenderableWidget(new KraftButton(leftPos + x, topPos + HERD_TOP + row * HERD_ROW_STEP,
                    width, 22, label, pressed -> option(species.ordinal(), 9),
                    Tooltip.create(Component.literal(species.label + " · Esquerdo: +1 • Direito: −1"))) {
                @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
                    if (event.button() == 1 && active && visible && isMouseOver(event.x(), event.y())) {
                        playDownSound(minecraft.getSoundManager());
                        if (count > 0) option(species.ordinal(), 10);
                        return true;
                    }
                    return super.mouseClicked(event, doubled);
                }
            });
            button.active = state.employed();
        }
    }

    private void addCollectorChest(int x,int y,String label,boolean linked,int bind,int unlink) {
        var button=new KraftButton(leftPos+x,topPos+y,152,18,Component.literal(label+(linked?" ✓":"")),
            pressed->DiscardBindingButton.select(this,linked,label,()->option(0,bind),()->option(0,unlink)),
            net.minecraft.client.gui.components.Tooltip.create(Component.literal(linked?"Trocar ou desvincular":"Clique para vincular")));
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
                if(confirmed)ClientPacketDistributor.sendToServer(new WorkNetwork.Dismiss(menu.containerId,menu.stationId,state.epoch()));
            },Component.literal("Demitir trabalhador?"),Component.literal("O trabalhador conserva seu histórico profissional."),
                Component.literal("Demitir"),Component.literal("Cancelar")))));
    }
    private void addLocator(int x,int y,int width,WorkNetwork.Snapshot state) {
        addRenderableWidget(new LocateWorkerButton(leftPos+x,topPos+y,width,menu.containerId,
                menu.stationId,null,state!=null&&state.employed()));
    }

    private void addAppearance(int x,int y,int width){
        addRenderableWidget(new KraftButton(leftPos+x,topPos+y,width,18,Component.literal("Aparência"),
            button->ClientPacketDistributor.sendToServer(new WorkNetwork.Appearance(menu.containerId,menu.stationId))));
    }
    private void addUpgrade(int x,int y,int width,int level){
        var button=addRenderableWidget(new KraftButton(leftPos+x,topPos+y,width,18,
                Component.literal(level>=5?"Nível máximo":"Aumentar Nível"),
                b->ClientPacketDistributor.sendToServer(new WorkNetwork.Upgrade(menu.containerId,menu.stationId))));
        button.active=menu.snapshot!=null&&menu.snapshot.employed()&&level<IndustrialRules.MAX_LEVEL;
        if (button.active) button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("10 esmeraldas por nível")));
    }

    private void hireAction(int operation){
        ClientPacketDistributor.sendToServer(new WorkNetwork.Hire(menu.containerId,menu.stationId,new UUID(0,0),operation));
    }
    private int farmerXpWidth(){
        var state=menu.snapshot;
        int goal=state==null?0:workshopGoal(state.level());
        if(state!=null&&state.employed()&&goal>0){
            if(state.level()>=IndustrialRules.MAX_LEVEL)return XP_WIDTH;
            int previous=state.level()<=1?0:workshopGoal(state.level()-1);
            return (int)(Math.max(0,Math.min(goal-previous,state.xp()-previous))*XP_WIDTH/(goal-previous));
        }
        return state!=null&&state.employed()?IndustrialRules.farmerXpBarWidth(state.level(),state.xp(),XP_WIDTH):0;
    }

    private int workshopGoal(int level){
        return menu.profession==null?0:menu.profession.experienceGoal(level);
    }

    private String workshopExperience(WorkNetwork.Snapshot state){
        if(menu.aquaristLayout)return AquaristWork.experienceText(state.level(),state.xp());
        int goal=workshopGoal(state.level());
        if(state.level()>=IndustrialRules.MAX_LEVEL)
            return "Nível máximo · "+state.xp()+" XP";
        String label = menu.sector == Profession.Sector.COMMERCIAL ? "Unidades produzidas: "
                : switch(menu.profession){
                    case MINER -> "Blocos minerados: ";
                    case FISHERMAN -> "Peixes capturados: ";
                    default -> "XP: ";
                };
        return label + state.xp() + "/" + goal;
    }
    private String farmerTitle(int width){
        if (menu.profession == null) return title.getString();
        var state=menu.snapshot;
        if(state==null||!state.employed())return menu.profession.label;
        String suffix=" ("+menu.profession.label+") - Lv. "+state.level();
        String name=state.worker();
        int available=width-font.width(suffix);
        if(font.width(name)>available)name=font.plainSubstrByWidth(name,Math.max(0,available-font.width("…"))).stripTrailing()+"…";
        return name+suffix;
    }
    private void option(int size,int command){ClientPacketDistributor.sendToServer(new br.com.kraftcity.industry.IndustryNetwork.Options(menu.containerId,menu.stationId,size,command));}
    @Override protected void renderBg(GuiGraphics pose,float partial,int mx,int my){
        KraftGui.panel(pose,leftPos,topPos,imageWidth,imageHeight);
        KraftGui.header(pose,leftPos,topPos,imageWidth,menu.hiring?19:menu.fieldLayout||menu.bakerLayout||menu.aquaristLayout?29:23);
        if (menu.herdLayout && menu.herdPage() == HerdPage.ANIMALS) {
            KraftGui.well(pose, leftPos + 10, topPos + HERD_TOP - 4, imageWidth - 20, HERD_SCROLL_HEIGHT + 8);
            if (herdScrollLimit() > 0) {
                int x = leftPos + HERD_SCROLL_X;
                KraftGui.well(pose, x, topPos + HERD_TOP, HERD_SCROLL_WIDTH, HERD_SCROLL_HEIGHT);
                int y = topPos + herdThumbTop();
                pose.fill(x + 2, y, x + HERD_SCROLL_WIDTH - 2, y + herdThumbHeight(), KraftGui.ACCENT);
            }
        } else if (menu.fieldLayout) {
            drawFarmerBackground(pose);
        }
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
    private void drawFarmerBackground(GuiGraphics pose){
        WorkerTextures.drawExperience(pose,leftPos+(imageWidth-XP_WIDTH)/2,topPos+XP_Y,farmerXpWidth());
        if(menu.settingsPage)return;
        KraftGui.well(pose,leftPos+66,topPos+154,174,78);
        if (menu.herdLayout && menu.herdPage() == HerdPage.WORKER) return;
        KraftGui.well(pose,leftPos+66,topPos+66,174,55);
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
            pose.fill(x-1,topPos+FARM_AREA_Y-1,x+areaButtonWidth()+1,topPos+FARM_AREA_Y+18,KraftGui.ACCENT);
        }
    }
    @Override protected void renderLabels(GuiGraphics pose,int mx,int my){
        if (menu.aquaristLayout) {
            drawAquariumLabels(pose);
            return;
        }
        if (menu.herdLayout) {
            drawHerdLabels(pose);
            return;
        }
        if(menu.fieldLayout){
            pose.drawCenteredString(font,farmerTitle(imageWidth-54),imageWidth/2,8,0xFFF6E8CC);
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
                pose.drawString(font, status,imageWidth-10-font.width(status),inventoryLabelY,KraftGui.SECONDARY);
            }
            for(int i=0;i<inputs.length;i++)
                pose.drawCenteredString(font,inputs[i],menu.auxX(i)+8,31,0xFFF6E8CC);
            pose.drawCenteredString(font,"Inventário compartilhado",imageWidth/2,59,0xFFF6E8CC);
            pose.drawString(font, playerInventoryTitle,inventoryLabelX,inventoryLabelY,0xFFF6E8CC);
            return;
        }
        if(menu.bakerLayout){
            pose.drawCenteredString(font,farmerTitle(216),imageWidth/2,8,0xFFF6E8CC);
            if(menu.settingsPage)return;
            pose.drawString(font, playerInventoryTitle,inventoryLabelX,inventoryLabelY,0xFFF6E8CC);
            if(menu.recoveryPage){
                pose.drawCenteredString(font,"Estoque anterior · retire os itens",imageWidth/2,32,0xFFF6E8CC);
            }else drawBakerLabels(pose,menu.snapshot);
            return;
        }
        pose.drawCenteredString(font,menu.hiring?title.getString():farmerTitle(imageWidth-56),imageWidth/2,6,KraftGui.TEXT);
        if(menu.settingsPage)return;
        pose.drawString(font, playerInventoryTitle,inventoryLabelX,inventoryLabelY,0xFFFFFFFF);
        var s=menu.snapshot;
        if(menu.hiring){
            pose.drawString(font, "Residentes desempregados",8,19,0xFFFFFFFF);pose.drawString(font, "Profissões",181,19,0xFFFFFFFF);
            if(s!=null&&s.candidates().isEmpty())pose.drawString(font, "Nenhum elegível carregado.",8,35,0xFFE1C6A7);
            drawPagination(pose,8,162,page);
            if(menu.sector==Profession.Sector.INDUSTRIAL)drawPagination(pose,181,161,professionPage);
            if(s!=null&&!s.status().isEmpty()){
                pose.drawString(font, KraftGui.fit(font,s.status(),155),184,189,0xFFFFCC66);
            }
        }else{
            pose.drawString(font, "Estoque",8,30,KraftGui.SECONDARY);
            String[] labels={menu.profession==Profession.MINER?"Picareta":"Vara","Insumo","Reserva","Equip."};
            int inputStep=menu.profession==Profession.MINER||menu.profession==Profession.FISHERMAN?WorkMenu.WORKSHOP_INPUT_STEP:36;
            for(int i=0;i<labels.length;i++)
                pose.drawCenteredString(font,KraftGui.fit(font,labels[i],inputStep-2),WorkMenu.WORKSHOP_INPUT_X+8+i*inputStep,91,KraftGui.SECONDARY);
            pose.drawCenteredString(font,"Esmeralda",282,91,KraftGui.SECONDARY);
            if(s!=null){
                if(menu.profession==Profession.MINER){
                    if(s.employed())pose.drawString(font, workshopExperience(s),8,114,KraftGui.TEXT);
                    if(!s.operationStatus().isEmpty())pose.drawString(font, KraftGui.fit(font,s.operationStatus(),334),8,125,KraftGui.SECONDARY);
                }else if(menu.profession==Profession.FISHERMAN&&s.employed()){
                    pose.drawString(font, KraftGui.fit(font,workshopExperience(s),171),8,143,KraftGui.TEXT);
                }else pose.drawString(font, "Área "+s.size()+"×"+s.size()+"  ·  "+s.xp()+" XP",8,143,KraftGui.TEXT);
                if(menu.profession==Profession.FISHERMAN&&s.employed()){
                    pose.drawString(font, "Pesca "+s.elapsed()/20+" / "+s.duration()/20+" s",187,127,KraftGui.SECONDARY);
                    KraftGui.progress(pose,187,142,155,7,s.elapsed(),s.duration());
                }
            }
            if(menu.sector==Profession.Sector.COMMERCIAL&&s!=null){
                if(s.employed()){
                    pose.drawString(font, "Operação: "+s.elapsed()/20+" / "+s.duration()/20+" s",110,125,0xFFFFFFFF);
                    KraftGui.progress(pose,110,135,232,5,s.elapsed(),s.duration());
                }else pose.drawString(font, "Pausa: "+s.elapsed()/20+" s",110,125,0xFFFFCC66);
                pose.drawString(font, font.plainSubstrByWidth(s.operationStatus(),334),8,187,0xFFFFCC66);
            }
        }
    }

    private void drawHerdLabels(GuiGraphics pose) {
        var state = menu.snapshot;
        var page = menu.herdPage();
        String heading = page == HerdPage.ANIMALS ? "Administração dos animais" : farmerTitle(imageWidth - 100);
        pose.drawCenteredString(font, heading, imageWidth / 2, 8, KraftGui.TEXT);
        if (page == HerdPage.ANIMALS) {
            if (state != null) {
                int configured = HerdQuotas.species(menu.profession).stream()
                        .mapToInt(species -> HerdQuotas.configured(state.herdQuotas(), species)).sum();
                int capacity = IndustrialRules.husbandryCapacity(state.size());
                pose.drawCenteredString(font, "Vagas configuradas " + configured + "/" + capacity,
                        imageWidth / 2, 39, KraftGui.TEXT);
                pose.drawCenteredString(font, state.employed() ? "Botão esquerdo +1 · botão direito −1" : "Contrate um residente para ajustar as vagas.",
                        imageWidth / 2, 215, KraftGui.SECONDARY);
            }
            return;
        }
        pose.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, KraftGui.TEXT);
        if (page == HerdPage.WORKPLACE) {
            pose.drawCenteredString(font, "Inventário compartilhado", imageWidth / 2, 59, KraftGui.TEXT);
            if (state != null && !state.operationStatus().isEmpty()) {
                String status = KraftGui.fit(font, state.operationStatus(), 100);
                pose.drawString(font, status, imageWidth - 10 - font.width(status), inventoryLabelY, KraftGui.SECONDARY);
            }
        } else {
            String[] inputs = menu.profession == Profession.BUTCHER
                    ? new String[]{"Machado", "Semente", "Trigo", "Cenoura"} : new String[]{"Sementes", "Trigo"};
            for (int i = 0; i < inputs.length; i++)
                pose.drawCenteredString(font, inputs[i], menu.auxX(i) + 8, 31, KraftGui.TEXT);
            if (state != null && state.employed())
                pose.drawCenteredString(font, workshopExperience(state), imageWidth / 2, 62, KraftGui.SECONDARY);
        }
    }

    private void drawAquariumLabels(GuiGraphics pose) {
        pose.drawCenteredString(font,farmerTitle(imageWidth-54),imageWidth/2,8,KraftGui.TEXT);
        var state=menu.snapshot;
        if (menu.settingsPage) {
            if(state!=null&&state.employed()&&state.level()<5)
                pose.drawCenteredString(font,AquaristWork.experienceRequirement(state.level(),state.xp()),
                        imageWidth/2,32,KraftGui.SECONDARY);
            return;
        }
        if (state!=null && state.employed()) {
            int living=0;
            for (int index=0;index<menu.aquaristCapacity();index++) {
                int animal=menu.aquaristAnimal(index);
                if (br.com.kraftcity.aquarium.AquariumAnimals.displayLiving(animal)) living++;
            }
            pose.drawString(font, "Animais "+living+"/"+menu.aquaristCapacity(),8,33,KraftGui.TEXT);
            pose.drawString(font, KraftGui.fit(font,state.operationStatus(),208),90,33,KraftGui.SECONDARY);
            pose.drawString(font, KraftGui.fit(font,workshopExperience(state),91),8,48,KraftGui.TEXT);
        }
        pose.drawString(font, "Ração",104,48,KraftGui.SECONDARY);
        pose.drawString(font, playerInventoryTitle,inventoryLabelX,inventoryLabelY,KraftGui.TEXT);
    }
    private int quotaOffset;
    private static final int QUOTA_Y=72, VISIBLE_QUOTAS=5;
    private void drawIngredientQuotas(GuiGraphics pose,WorkNetwork.Snapshot state){
        var quotas=state.quotas();
        quotaOffset=Math.min(quotaOffset,Math.max(0,quotas.size()-VISIBLE_QUOTAS));
        int visible=Math.min(VISIBLE_QUOTAS,quotas.size());
        int column=(imageWidth-24)/Math.max(1,visible);
        for(int i=0;i<visible;i++){
            var quota=quotas.get(quotaOffset+i);
            var item=net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(quota.item());
            var label=switch(quota.item().toString()){
                case "minecraft:wheat"->"Trigo";
                case "minecraft:sugar_cane"->"Cana";
                case "minecraft:milk_bucket"->"Leite";
                case "minecraft:egg"->"Ovo";
                default->item==null?quota.item().getPath():item.getDefaultInstance().getHoverName().getString();
            };
            String value=" "+quota.used()+"/"+quota.limit();
            label=font.plainSubstrByWidth(label,Math.max(0,column-font.width(value)-4));
            pose.drawCenteredString(font,label+value,12+i*column+column/2,QUOTA_Y,0xFFF6E8CC);
        }
        if(quotaOffset>0)pose.drawString(font, "‹",5,QUOTA_Y,0xFFFFCC66);
        if(quotaOffset+visible<quotas.size())pose.drawString(font, "›",imageWidth-10,QUOTA_Y,0xFFFFCC66);
    }

    @Override protected boolean panelClicked(MouseButtonEvent event, boolean doubled) {
        if (menu.herdPage() == HerdPage.ANIMALS && herdScrollLimit() > 0 && event.button() == 0
                && event.x() >= leftPos + HERD_SCROLL_X && event.x() < leftPos + HERD_SCROLL_X + HERD_SCROLL_WIDTH
                && event.y() >= topPos + HERD_TOP && event.y() < topPos + HERD_TOP + HERD_SCROLL_HEIGHT) {
            double offset = event.y() - topPos - herdThumbTop();
            int thumbHeight = herdThumbHeight();
            herdScrollGrab = offset >= 0 && offset < thumbHeight ? offset : thumbHeight / 2.0;
            draggingHerdScroll = true;
            dragHerdScroll(event.y());
            return true;
        }
        return super.panelClicked(event, doubled);
    }

    private void dragHerdScroll(double y) {
        double offset = y - topPos - HERD_TOP - herdScrollGrab;
        scrollHerdTo((int) Math.round(offset * herdScrollLimit() / (HERD_SCROLL_HEIGHT - herdThumbHeight())));
    }

    @Override protected boolean panelDragged(MouseButtonEvent event, double dx, double dy) {
        if (!draggingHerdScroll) return super.panelDragged(event, dx, dy);
        dragHerdScroll(event.y());
        return true;
    }

    @Override protected boolean panelReleased(MouseButtonEvent event) {
        if (!draggingHerdScroll || event.button() != 0) return super.panelReleased(event);
        draggingHerdScroll = false;
        return true;
    }

    @Override protected boolean panelScrolled(double mx,double my,double horizontal,double delta){
        if (menu.herdPage() == HerdPage.ANIMALS && delta != 0
                && mx >= leftPos + 10 && mx < leftPos + imageWidth - 10
                && my >= topPos + HERD_TOP - 4 && my < topPos + HERD_TOP + HERD_SCROLL_HEIGHT + 4) {
            scrollHerdTo(herdRow + (delta > 0 ? -1 : 1));
            return true;
        }
        if(menu.bakerLayout&&!menu.settingsPage&&!menu.recoveryPage&&menu.snapshot!=null
                &&menu.snapshot.quotas().size()>VISIBLE_QUOTAS&&mx>=leftPos&&mx<leftPos+imageWidth
                &&my>=topPos+QUOTA_Y&&my<topPos+QUOTA_Y+10&&delta!=0){
            quotaOffset=Math.max(0,Math.min(menu.snapshot.quotas().size()-VISIBLE_QUOTAS,quotaOffset+(delta>0?-1:1)));
            return true;
        }
        return super.panelScrolled(mx, my, horizontal, delta);
    }

    private void drawBakerLabels(GuiGraphics pose,WorkNetwork.Snapshot state){
        boolean pastry=menu.profession==Profession.CONFECTIONER;
        boolean smoker=menu.profession==Profession.GRILL_COOK;
        String status=state==null?"":state.operationStatus();
        if(pastry) {
            var labels=new String[]{"Trigo","Cana","Leite","Ovo"};
            for(int i=0;i<labels.length;i++)
                pose.drawCenteredString(font,labels[i],WorkMenu.pastryInputX(i)+8,30,0xFFF6E8CC);
        } else pose.drawCenteredString(font,smoker?"Carne crua":"Trigo",WorkMenu.BAKER_WHEAT_X+8,30,0xFFF6E8CC);
        pose.drawCenteredString(font,pastry?"Bolo":smoker?"Carne cozida":"Pão",
                (pastry?WorkMenu.PASTRY_OUTPUT_X:WorkMenu.BAKER_BREAD_X)+8,30,0xFFF6E8CC);
        int arrow = pastry?228:imageWidth/2;
        pose.fill(arrow-11,47,arrow+8,50,0xFFEDD49A);
        pose.fill(arrow+3,43,arrow+5,54,0xFFEDD49A);
        pose.fill(arrow+5,45,arrow+7,52,0xFFEDD49A);
        pose.fill(arrow+7,47,arrow+9,50,0xFFEDD49A);
        int percent = Math.min(100,100*menu.bakerProgress()/br.com.kraftcity.commerce.BakerWork.RECIPE_TICKS);
        KraftGui.progress(pose,72,61,162,7,menu.bakerProgress(),br.com.kraftcity.commerce.BakerWork.RECIPE_TICKS);
        pose.drawString(font, percent+"%",241,60,0xFFF6E8CC);
        if(smoker&&state!=null){
            pose.drawCenteredString(font,"Carnes: "+state.grillMeatToday()+"/"
                +br.com.kraftcity.commerce.SpecialtyWork.grillMeatLimit(state.level()),imageWidth/2,QUOTA_Y,0xFFF6E8CC);
        }else if(pastry&&state!=null&&!state.quotas().isEmpty()){
            drawIngredientQuotas(pose,state);
        }else if(menu.profession==Profession.BAKER&&status.startsWith("Trigo hoje:")){
            int separator=status.indexOf(" · ");
            String quota=separator<0?status:status.substring(0,separator);
            pose.drawCenteredString(font,quota,imageWidth/2,QUOTA_Y,0xFFF6E8CC);
            status=separator<0?"":status.substring(separator+3);
        }
        pose.drawCenteredString(font,"Inventário compartilhado",imageWidth/2,84,0xFFF6E8CC);
        pose.drawString(font, KraftGui.fit(font,status,290),8,115,0xFFFFCC66);
    }

    @Override protected void renderPanel(GuiGraphics pose,int mx,int my,float partial){
        super.renderPanel(pose,mx,my,partial);
        if (menu.herdPage() == HerdPage.ANIMALS) return;
        if(menu.snapshot==null||!menu.snapshot.employed())return;
        int x=mx-leftPos,y=my-topPos;
        if (menu.aquaristLayout && !menu.settingsPage && x>=90 && x<imageWidth-8 && y>=33 && y<42
                && !menu.snapshot.operationStatus().isBlank()) {
            pose.setTooltipForNextFrame(font, Component.literal(menu.snapshot.operationStatus()),mx,my);
            return;
        }
        if(menu.bakerLayout&&!menu.settingsPage&&!menu.recoveryPage&&y>=QUOTA_Y&&y<QUOTA_Y+10&&x>=12){
            var quotas=menu.snapshot.quotas();
            int visible=Math.min(VISIBLE_QUOTAS,quotas.size());
            int index=(x-12)/((imageWidth-24)/Math.max(1,visible));
            if(index<visible){
                var quota=quotas.get(quotaOffset+index);
                var item=net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(quota.item());
                var label=item==null?Component.literal(quota.item().toString()):item.getDefaultInstance().getHoverName().copy();
                if(item!=null&&!quota.item().getNamespace().equals("minecraft"))label.append(" ("+quota.item()+")");
                pose.setTooltipForNextFrame(font, label.append(" "+quota.used()+"/"+quota.limit()),mx,my);
                return;
            }
        }
        if(menu.hiring)return;
        if(x>=32&&x<imageWidth-32&&y>=6&&y<16){
            pose.setTooltipForNextFrame(font, Component.literal(farmerTitle(Integer.MAX_VALUE)),mx,my);
        }else if(menu.bakerLayout&&!menu.settingsPage&&!menu.recoveryPage&&y>=114&&y<124
                &&x>=8&&x<imageWidth-8&&!menu.snapshot.operationStatus().isEmpty()){
            pose.setTooltipForNextFrame(font, Component.literal(menu.snapshot.operationStatus()),mx,my);
        }else if(x>=(imageWidth-XP_WIDTH)/2&&x<(imageWidth+XP_WIDTH)/2&&y>=(menu.fieldLayout||menu.bakerLayout||menu.aquaristLayout?XP_Y:17)&&y<(menu.fieldLayout||menu.bakerLayout||menu.aquaristLayout?XP_Y:17)+5){
            var state=menu.snapshot;
            String text=menu.aquaristLayout?AquaristWork.experienceRequirement(state.level(),state.xp())
                :workshopGoal(state.level())>0?workshopExperience(state)
                :state.level()>=IndustrialRules.MAX_LEVEL?"Nível máximo · "+state.xp()+" XP"
                :IndustrialRules.farmerXpIntoLevel(state.level(),state.xp())+" / "+IndustrialRules.FARMER_XP_PER_LEVEL+" XP";
            pose.setTooltipForNextFrame(font, Component.literal(text),mx,my);
        }
    }
}
