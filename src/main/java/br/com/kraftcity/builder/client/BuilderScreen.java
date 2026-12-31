package br.com.kraftcity.builder.client;

import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import br.com.kraftcity.builder.BuilderData;
import br.com.kraftcity.builder.BuilderMenu;
import br.com.kraftcity.builder.BuilderModule;
import br.com.kraftcity.builder.BuilderNetwork;
import br.com.kraftcity.builder.BuilderWork;
import br.com.kraftcity.builder.SchematicPlacement;
import br.com.kraftcity.workforce.WorkforceData;
import br.com.kraftcity.client.gui.KraftButton;
import br.com.kraftcity.client.gui.KraftContainerScreen;
import br.com.kraftcity.client.gui.KraftGui;
import br.com.kraftcity.employment.client.DiscardBindingButton;
import br.com.kraftcity.employment.client.LocateWorkerButton;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

public final class BuilderScreen extends KraftContainerScreen<BuilderMenu> {
    private static final int LIBRARY_PAGE = 7, MATERIAL_PAGE = 16;
    private int page, jobPage, materialPage;
    private boolean materialView, materialRequested, cancelledView;
    private CompoundTag unknownData;
    private java.util.UUID confirmCancel;
    private Object widgetState;
    private CompoundTag widgetSnapshot,widgetMaterials,jobsSnapshot;
    private int widgetPage;
    private boolean widgetPaperAvailable,widgetOutputFree,widgetCarried;
    private java.util.List<CompoundTag> activeJobs=java.util.List.of(),cancelledJobs=java.util.List.of();
    private CompoundTag materialData = new CompoundTag();

    public BuilderScreen(BuilderMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, 428,
                292);
        inventoryLabelX = 258;
        inventoryLabelY = 203;
    }

    public void materials(CompoundTag data) {
        if(!materialRequested)return;
        boolean newView=!materialView||materialData.getBooleanOr("pending", false)!=data.getBooleanOr("pending", false);
        materialData=data;
        if(newView)materialPage=0;
        materialView=true;
        refreshWidgets();
    }

    public void unknownBlocks(CompoundTag data){
        unknownData=data;
        buttons();
    }

    private void closeOverlay(){
        materialView=false;
        materialRequested=false;
        unknownData=null;
        command(15,"");
        buttons();
    }

    public void refreshWidgets(){
        var snapshot=menu.snapshot;
        boolean paperAvailable=menu.stock.getItem(BuilderData.BLANK).is(BuilderModule.BLANK.get());
        boolean outputFree=menu.stock.getItem(BuilderData.OUTPUT).isEmpty();
        boolean carried=menu.getCarried().isEmpty();
        if(snapshot==widgetSnapshot&&materialData==widgetMaterials&&menu.page==widgetPage
                &&paperAvailable==widgetPaperAvailable&&outputFree==widgetOutputFree&&carried==widgetCarried)return;
        widgetSnapshot=snapshot;
        widgetMaterials=materialData;
        widgetPage=menu.page;
        widgetPaperAvailable=paperAvailable;
        widgetOutputFree=outputFree;
        widgetCarried=carried;
        var job=selectedJob();
        var rows=materialData.getListOrEmpty("rows");
        var key=java.util.Arrays.asList(menu.page,menu.library,menu.selectedSchema,menu.selectedJob,
            snapshot.getBooleanOr("employed", false),snapshot.getBooleanOr("discard", false),snapshot.getIntOr("level", 0),
            snapshot.getListOrEmpty("crew").stream().map(row->{
                var member=(CompoundTag)row;
                return java.util.List.of(member.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(),member.getStringOr("name", ""),member.getIntOr("level", 0));
            }).toList(),snapshot.getBooleanOr("vacancy", false),snapshot.getIntOr("uses", 0),snapshot.get("planPositions"),
            snapshot.getLongOr("employment_epoch", 0L),snapshot.getBooleanOr("printing", false),snapshot.getLongOr("inkAvailable", 0L)>=requiredInk(),
            snapshot.getBooleanOr("planValid", false),snapshot.getIntOr("inkSacs", 0)>0,paperAvailable,outputFree,carried,
            listedJobs().stream().map(row->row.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow()).toList(),
            job==null?"":job.getBooleanOr("paused", false)+":"+job.getBooleanOr("cancelled", false)+":"+job.getBooleanOr("canManage", false),hasCancelledJobs(),
            materialView,materialView?rows.size():0);
        if(!key.equals(widgetState)){
            widgetState=key;
            buttons();
        }
    }

    @Override protected void init() {
        super.init();
        buttons();
    }

    @Override protected void containerTick(){
        super.containerTick();
        refreshWidgets();
    }

    private void command(int op, String value) {
        ClientPacketDistributor.sendToServer(new BuilderNetwork.Command(menu.containerId, menu.stationId, op, value));
    }

    private void addDiscard(int x,int y,int width) {
        addRenderableWidget(DiscardBindingButton.create(leftPos+x,topPos+y,width,this,
            menu.snapshot.getBooleanOr("discard", false),()->command(10,""),()->command(12,"")));
    }

    private Button button(int x, int y, int width, String label, Runnable action) {
        return button(x, y, width, 18, Component.literal(label), action);
    }

    private Button button(int x, int y, int width, int height, Component label, Runnable action) {
        return addRenderableWidget(new KraftButton(leftPos+x, topPos+y, width, height, label, b -> action.run()));
    }

    public void buttons() {
        clearWidgets();
        if(unknownData!=null){
            int at=unknownData.getIntOr("page", 0);
            button(8,235,40,"‹",()->command(16,Integer.toString(at-1))).active=at>0;
            button(53,235,40,"›",()->command(16,Integer.toString(at+1))).active=at<unknownData.getIntOr("last", 0);
            button(52,264,172,"Confirmar substituição",()->{
                var token=unknownData.read("consent", net.minecraft.core.UUIDUtil.CODEC).orElseThrow();
                unknownData=null;
                command(14,token.toString());
                buttons();
            });
            button(238,264,150,"Cancelar",this::closeOverlay);
            return;
        }
        if (materialView) {
            int last = Math.max(0, (materialData.getListOrEmpty("rows").size()-1) / MATERIAL_PAGE);
            materialPage = Math.min(last, Math.max(0, materialPage));
            String view=materialData.getBooleanOr("pending", false)?"job":materialData.getBooleanOr("plan", false)?"plan":"schema";
            button(8,26,130,"Atualizar materiais",()->command(9,view));
            button(290,26,130,"Voltar",this::closeOverlay);
            button(8,272,80,"<",()->{materialPage--;buttons();}).active=materialPage>0;
            button(94,272,80,">",()->{materialPage++;buttons();}).active=materialPage<last;
            return;
        }
        int navigationX=imageWidth-2*KraftGui.PAGE_WIDTH-KraftGui.PAGE_RIGHT-3;
        button(navigationX,KraftGui.PAGE_TOP,KraftGui.PAGE_WIDTH,KraftGui.PAGE_HEIGHT,Component.literal("‹"),
            ()->page(menu.page-1)).active=menu.page>BuilderMenu.PREPARATION&&menu.getCarried().isEmpty();
        button(navigationX+KraftGui.PAGE_WIDTH+3,KraftGui.PAGE_TOP,KraftGui.PAGE_WIDTH,KraftGui.PAGE_HEIGHT,
            Component.literal("›"),()->page(menu.page+1)).active=menu.page<BuilderMenu.SETTINGS&&menu.getCarried().isEmpty();
        switch(menu.page){
            case BuilderMenu.SETTINGS->crewControls();
            case BuilderMenu.PROJECTS->jobControls();
            default->preparationControls();
        }
    }

    private void preparationControls(){
        int last = Math.max(0, (menu.library.size()-1) / LIBRARY_PAGE);
        page = Math.min(last, Math.max(0, page));
        for (int row=0; row<LIBRARY_PAGE && page*LIBRARY_PAGE+row<menu.library.size(); row++) {
            var entry = menu.library.get(page*LIBRARY_PAGE+row);
            var id = entry.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow();
            button(8, 31+row*20, 170,(id.equals(menu.selectedSchema)?"> ":"")+entry.getStringOr("name", ""),
                () -> command(0,id.toString()));
        }
        button(8,174,40,"<",()->{page--;buttons();}).active=page>0;
        button(52,174,40,">",()->{page++;buttons();}).active=page<last;
        button(96,174,82,"Atualizar",()->command(2,""));
        button(184,26,68,"Materiais",()->{
            materialRequested=true;
            command(9,"schema");
        });
        button(184,48,68,"Projetar",()->command(13,"")).active=menu.selectedSchema!=null;
        button(280,87,52,15,Component.literal("Guardar"),()->command(22,""));
        button(335,87,49,15,Component.literal("Retirar"),()->command(23,"")).active=menu.snapshot.getIntOr("inkSacs", 0)>0;

        var schema=selectedSchema();
        int uses=printUses();
        button(270,105,18,"−",()->command(18,Integer.toString(uses-1))).active=uses>1;
        button(366,105,20,"+",()->command(18,Integer.toString(uses+1))).active=uses<BuilderData.Paper.MAX_USES;
        button(270,126,116,"Gravar (5 s)",()->command(1,"")).active=schema!=null&&schema.getStringOr("problem", "").isEmpty()
            &&!menu.snapshot.getBooleanOr("printing", false)&&menu.stock.getItem(BuilderData.BLANK).is(BuilderModule.BLANK.get())
            &&menu.stock.getItem(BuilderData.OUTPUT).isEmpty();
        button(270,184,76,"Construir",()->command(3,"")).active=menu.snapshot.getBooleanOr("planValid", false);
        button(350,184,72,"Materiais",()->{materialRequested=true;command(9,"plan");})
            .active=menu.snapshot.getBooleanOr("planValid", false);

        if (menu.snapshot.getBooleanOr("vacancy", false))
            addRenderableWidget(new br.com.kraftcity.employment.client.HireResidentButton(leftPos,topPos,()->command(8,"")))
                    .active = menu.getCarried().isEmpty();
    }

    private void jobControls(){
        if(!hasCancelledJobs())cancelledView=false;
        else button(170,22,76,cancelledView?"Ativas":"Canceladas",()->{
            cancelledView=!cancelledView;
            confirmCancel=null;
            jobPage=0;
            buttons();
        });
        var jobs=listedJobs();
        jobPage=Math.max(0,Math.min(jobPage,Math.max(0,jobs.size()-1)));
        if(!jobs.isEmpty()){
            var entry=jobs.get(jobPage);
            var id=entry.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow();
            String name=KraftGui.fit(font,entry.getStringOr("name", ""),212);
            button(8,43,238,(id.equals(menu.selectedJob)?"> ":"")+name,()->command(4,id.toString()));
            button(8,65,32,"‹",()->{jobPage--;buttons();}).active=jobPage>0;
            button(44,65,32,"›",()->{jobPage++;buttons();}).active=jobPage+1<jobs.size();
        }
        var job=selectedJob();
        if(job!=null){
            if(job.getBooleanOr("canManage", false)){
                String action=job.getBooleanOr("paused", false)||job.getBooleanOr("cancelled", false)?"Retomar":"Pausar";
                button(8,151,78,action,()->command(5,""));
                var id=job.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow();
                button(90,151,156,id.equals(confirmCancel)?"Confirmar cancelamento":"Cancelar obra",()->{
                    if(id.equals(confirmCancel)){
                        confirmCancel=null;
                        command(6,id.toString());
                    }else confirmCancel=id;
                    buttons();
                }).active=!job.getBooleanOr("cancelled", false);
            }
            button(8,173,238,"Materiais e abastecimento",()->{materialRequested=true;command(9,"job");});
        }else if(menu.snapshot.getBooleanOr("planValid", false)){
            button(8,173,238,"Materiais e abastecimento",()->{materialRequested=true;command(9,"plan");});
        }
        var crew=menu.snapshot.getListOrEmpty("crew");
        for(int index=0;index<crew.size();index++){
            var row=crew.getCompoundOrEmpty(index);
            var id=row.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow();
            var name=KraftGui.fit(font,row.getStringOr("name", ""),105);
            button(8+120*(index%2),230+20*(index/2),116,name,()->command(17,id.toString()))
                .active=!menu.viewingPersonal||!id.equals(menu.selectedWorker);
        }
        if(menu.viewingPersonal)button(258,99,160,"Estoque da obra",()->command(17,""));
    }

    private void page(int page){
        if(!menu.getCarried().isEmpty())return;
        menu.page=page;
        confirmCancel=null;
        command(11,Integer.toString(page));
        buttons();
    }

    private static final int CREW_LEFT=10, CREW_TOP=34, CREW_WIDTH=408, CREW_BOTTOM=195;

    private void crewControls(){
        var crew=menu.snapshot.getListOrEmpty("crew");
        for(int i=0;i<crew.size();i++){
            var member=crew.getCompoundOrEmpty(i);
            var id=member.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow();
            int column=CREW_WIDTH/crew.size();
            int width=Math.min(152,column-10);
            int x=CREW_LEFT+i*column+(column-width)/2;
            button(x,92,width,member.getIntOr("level", 0)>=5?"Nível máximo":"Aumentar Nível",
                ()->command(19,id.toString()));
            button(x,118,width,"Aparência",()->command(20,id.toString()));
            button(x,144,width,"Demitir",()->command(21,id+","+menu.snapshot.getLongOr("employment_epoch", 0L)));
            int locatorWidth=Math.min(152,column-4);
            addRenderableWidget(new LocateWorkerButton(leftPos+CREW_LEFT+i*column+(column-locatorWidth)/2,
                    topPos+170,locatorWidth,menu.containerId,menu.stationId,id,true));
        }
        int x=(imageWidth-152)/2;
        if (crew.isEmpty()) addRenderableWidget(new LocateWorkerButton(leftPos+x,topPos+170,152,
                menu.containerId,menu.stationId,null,false));
        addRenderableWidget(new br.com.kraftcity.employment.client.LimitsButton(leftPos+x,topPos+202,152,18,
            menu.pos,br.com.kraftcity.logistics.LimitViews.System.BUILDER));
        addDiscard(x,231,152);
    }

    private void crewLabels(GuiGraphics pose){
        var crew=menu.snapshot.getListOrEmpty("crew");
        if(crew.isEmpty()){
            pose.drawCenteredString(font,"Nenhum Construtor contratado.",imageWidth/2,98,KraftGui.SECONDARY);
            return;
        }
        int column=CREW_WIDTH/crew.size();
        for(int i=0;i<crew.size();i++){
            var member=crew.getCompoundOrEmpty(i);
            int center=CREW_LEFT+i*column+column/2;
            pose.drawCenteredString(font,KraftGui.fit(font,member.getStringOr("name", ""),column-12),center,CREW_TOP+9,KraftGui.TEXT);
            pose.drawCenteredString(font,"Construtor · Lv"+member.getIntOr("level", 0),center,CREW_TOP+22,KraftGui.SECONDARY);
            int goal=member.getIntOr("goal", 0),width=Math.min(144,column-14);
            if(goal>0)experienceBar(pose,center-width/2,CREW_TOP+38,width,6,member,goal);
            else KraftGui.progress(pose,center-width/2,CREW_TOP+38,width,6,1,1);
        }
    }

    private void crewTooltip(GuiGraphics pose,int x,int y){
        var crew=menu.snapshot.getListOrEmpty("crew");
        int offset=x-leftPos-CREW_LEFT;
        if(crew.isEmpty()||y<topPos+CREW_TOP||y>=topPos+CREW_TOP+47||offset<0||offset>=CREW_WIDTH)return;
        var member=crew.getCompoundOrEmpty(offset/(CREW_WIDTH/crew.size()));
        var name=member.getStringOr("name", "");
        var goal=member.getIntOr("goal", 0);
        String xp=experience(member)+(goal>0?" de "+goal:"")+" XP";
        pose.setTooltipForNextFrame(font, java.util.List.of(Component.literal(name),Component.literal(xp)),java.util.Optional.empty(),x,y);
    }

    private static String experience(CompoundTag snapshot){
        return BuilderWork.experienceText(snapshot.getLongOr("xp", 0L),snapshot.getIntOr("xp_fraction", 0));
    }

    private static void experienceBar(GuiGraphics pose,int x,int y,int width,int height,CompoundTag snapshot,int goal){
        int scale=WorkforceData.XP_PARTS;
        long whole=snapshot.getLongOr("xp", 0L);
        int earned=whole>=goal?goal*scale:(int)whole*scale+snapshot.getIntOr("xp_fraction", 0);
        KraftGui.progress(pose,x,y,width,height,earned,goal*scale);
    }

    private int requiredInk(){
        var schema=selectedSchema();
        return schema==null?0:schema.getIntOr("blocks", 0)*printUses();
    }

    private int printUses(){return Math.max(1,menu.snapshot.getIntOr("uses", 0));}

    private boolean hasCancelledJobs(){
        refreshJobs();
        return !cancelledJobs.isEmpty();
    }

    private CompoundTag selectedSchema() {
        for(var entry:menu.library)if(entry.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(menu.selectedSchema))return entry;
        return null;
    }

    private java.util.List<CompoundTag> listedJobs(){
        refreshJobs();
        return cancelledView?cancelledJobs:activeJobs;
    }

    private void refreshJobs(){
        if(jobsSnapshot==menu.snapshot)return;
        jobsSnapshot=menu.snapshot;
        var active=new java.util.ArrayList<CompoundTag>();
        var cancelled=new java.util.ArrayList<CompoundTag>();
        for(var entry:jobsSnapshot.getListOrEmpty("jobs")){
            var job=(CompoundTag)entry;
            if(job.getBooleanOr("verified", false))continue;
            (job.getBooleanOr("cancelled", false)?cancelled:active).add(job);
        }
        activeJobs=active;
        cancelledJobs=cancelled;
    }

    private CompoundTag selectedJob() {
        for(var entry:listedJobs()){
            if(entry.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(menu.selectedJob))return entry;
        }
        return null;
    }

    @Override protected void renderBg(GuiGraphics p,float partial,int x,int y){
        KraftGui.panel(p,leftPos,topPos,imageWidth,imageHeight);
        KraftGui.header(p,leftPos,topPos,imageWidth,19);
        if(menu.page==BuilderMenu.SETTINGS&&unknownData==null&&!materialView){
            KraftGui.well(p,leftPos+CREW_LEFT,topPos+CREW_TOP,CREW_WIDTH,CREW_BOTTOM-CREW_TOP);
            var crew=menu.snapshot.getListOrEmpty("crew");
            for(int i=1;i<crew.size();i++){
                int xLine=leftPos+CREW_LEFT+i*(CREW_WIDTH/crew.size());
                p.fill(xLine,topPos+CREW_TOP+4,xLine+1,topPos+CREW_BOTTOM-4,0xFF6F6048);
            }
            return;
        }
        if(isOverlay()){
            KraftGui.well(p,leftPos+6,topPos+(unknownData==null?47:66),imageWidth-12,unknownData==null?218:162);
            return;
        }
        for(var slot:menu.slots)if(slot.isActive())KraftGui.slot(p,leftPos+slot.x,topPos+slot.y);
        if(menu.page==BuilderMenu.PREPARATION){
            KraftGui.well(p,leftPos+6,topPos+29,174,165);
            KraftGui.progress(p,leftPos+282,topPos+57,134,6,menu.snapshot.getIntOr("charge", 0),BuilderData.MAX_CHARGE);
            KraftGui.progress(p,leftPos+282,topPos+82,134,6,menu.snapshot.getIntOr("ink", 0),BuilderData.MAX_INK);
            KraftGui.progress(p,leftPos+270,topPos+154,146,6,menu.snapshot.getIntOr("print", 0),100);
        }else{
            KraftGui.well(p,leftPos+6,topPos+90,242,53);
            var job=selectedJob();
            if(job!=null)KraftGui.progress(p,leftPos+12,topPos+112,230,7,percent(job),100);
            KraftGui.progress(p,leftPos+258,topPos+143,162,6,menu.snapshot.getIntOr("charge", 0),BuilderData.MAX_CHARGE);
        }
    }

    @Override protected void renderLabels(GuiGraphics p,int x,int y){
        String heading=unknownData!=null?"Blocos desconhecidos encontrados!":materialView?"Materiais — "+materialData.getStringOr("name", "")
            :switch(menu.page){
                case BuilderMenu.PROJECTS->"Construtor · Gerenciamento da obra";
                case BuilderMenu.SETTINGS->"Construtor · Trabalhadores";
                default->"Construtor · Preparação";
            };
        p.drawCenteredString(font,KraftGui.fit(font,heading,imageWidth-88),imageWidth/2,7,KraftGui.TEXT);
        if(unknownData!=null){
            p.drawCenteredString(font,unknownData.getIntOr("count", 0)+" blocos pertencem a mods ausentes.",imageWidth/2,28,KraftGui.TEXT);
            String plank=Component.translatable(unknownData.getStringOr("planks", "")).getString();
            p.drawCenteredString(font,"Substituição proposta por "+plank+".",imageWidth/2,43,KraftGui.SECONDARY);
            p.drawCenteredString(font,"Deseja continuar?",imageWidth/2,55,KraftGui.SECONDARY);
            var rows=unknownData.getListOrEmpty("rows");
            for(int i=0;i<rows.size();i++){
                var row=rows.getCompoundOrEmpty(i);
                p.drawString(font, KraftGui.fit(font,row.getStringOr("id", ""),352),12,72+i*12,KraftGui.TEXT);
                p.drawString(font, Integer.toString(row.getIntOr("count", 0)),375,72+i*12,KraftGui.SECONDARY);
            }
            return;
        }
        if(materialView){
            var rows=materialData.getListOrEmpty("rows");
            p.drawString(font, "Material",12,52,KraftGui.SECONDARY);
            String[] headings={"Total","Pronto","Estoque","Baús","Res.","Falta"};
            for(int i=0;i<headings.length;i++)p.drawString(font, headings[i],174+i*42,52,KraftGui.SECONDARY);
            for(int i=0;i<MATERIAL_PAGE&&materialPage*MATERIAL_PAGE+i<rows.size();i++){
                var row=rows.getCompoundOrEmpty(materialPage*MATERIAL_PAGE+i);
                int yRow=64+i*12;
                p.drawString(font, KraftGui.fit(font,Component.translatable(row.getStringOr("item", "")).getString(),154),12,yRow,KraftGui.TEXT);
                int xRow=174;
                for(var key:new String[]{"total","satisfied","stock","linked","reserved","missing"}){
                    p.drawString(font, Integer.toString(row.getIntOr(key, 0)),xRow,yRow,KraftGui.SECONDARY);
                    xRow+=42;
                }
            }
            return;
        }
        if(menu.page==BuilderMenu.SETTINGS){crewLabels(p);return;}
        p.drawString(font, playerInventoryTitle,inventoryLabelX,inventoryLabelY,KraftGui.TEXT);
        if(menu.page==BuilderMenu.PROJECTS){
            jobLabels(p);
            return;
        }
        p.drawString(font, "Biblioteca",8,20,KraftGui.TEXT);
        p.drawCenteredString(font,"Vazio",212,96,KraftGui.SECONDARY);
        p.drawCenteredString(font,"Saída",404,96,KraftGui.SECONDARY);
        p.drawCenteredString(font,"Planta",212,154,KraftGui.SECONDARY);
        p.drawCenteredString(font,menu.snapshot.getBooleanOr("approvedReplacement", false)?"Substituir":"Preservar",212,188,KraftGui.SECONDARY);
        p.drawString(font, "Energia "+formatCharge(menu.snapshot.getIntOr("charge", 0))+"/1.000",282,45,KraftGui.SECONDARY);
        int sacks=menu.snapshot.getIntOr("inkSacs", 0);
        String ink="Tinta "+formatCharge(menu.snapshot.getIntOr("ink", 0))+"/"+formatCharge(BuilderData.MAX_INK);
        if(sacks>0)ink+=" · "+sacks+" sacos";
        p.drawString(font, KraftGui.fit(font,ink,138),282,70,KraftGui.SECONDARY);
        p.drawCenteredString(font,printUses()+" construç"+(printUses()==1?"ão":"ões"),327,110,KraftGui.TEXT);
        p.drawString(font, menu.snapshot.getBooleanOr("printing", false)?"Gravação "+menu.snapshot.getIntOr("print", 0)+"%"
            :schemaInkLabel(),270,145,menu.snapshot.getLongOr("inkAvailable", 0L)<requiredInk()?0xFFFFD68A:KraftGui.SECONDARY);
        var positions=menu.snapshot.getListOrEmpty("planPositions");
        if(!positions.isEmpty())p.drawString(font, KraftGui.fit(font,menu.snapshot.getStringOr("planName", "")+" · "+positions.stream()
            .filter(row->((CompoundTag)row).getBooleanOr("confirmed", false)).count()+"/"+positions.size()+" posições",162),
            270,166,KraftGui.TEXT);
        var schema=selectedSchema();
        String problem=schema==null?"":schema.getStringOr("problem", "");
        String status=problem.isEmpty()?menu.snapshot.getStringOr("status", ""):problem;
        p.drawString(font, KraftGui.fit(font,status,238),8,198,0xFFFFD68A);
        if(schema!=null){
            var size=BlockPos.of(schema.getLongOr("size", 0L));
            p.drawString(font, KraftGui.fit(font,size.getX()+"×"+size.getY()+"×"+size.getZ()+" · "+schema.getIntOr("blocks", 0)+" blocos",235),
                8,272,KraftGui.SECONDARY);
        }
        p.drawString(font, "Construtores contratados "+menu.snapshot.getListOrEmpty("crew").size()+"/4",8,211,KraftGui.TEXT);
        p.drawString(font, "Taxa de 5 esmeraldas",31,226,KraftGui.SECONDARY);
    }

    private void jobLabels(GuiGraphics p){
        p.drawString(font, "Fila de construções",8,27,KraftGui.TEXT);
        p.drawString(font, menu.viewingPersonal?"Inventário individual (3×9)":"Estoque compartilhado (3×9)",258,26,KraftGui.TEXT);
        p.drawString(font, "Energia "+formatCharge(menu.snapshot.getIntOr("charge", 0))+"/1.000",258,131,KraftGui.SECONDARY);
        p.drawString(font, "Inventários individuais",8,216,KraftGui.TEXT);
        var job=selectedJob();
        if(job==null){
            p.drawString(font, "Nenhuma construção em andamento.",12,100,KraftGui.SECONDARY);
            if(menu.snapshot.getBooleanOr("planValid", false))
                p.drawString(font, KraftGui.fit(font,menu.snapshot.getStringOr("planName", "")+" · Aguardando início",226),
                    12,123,KraftGui.TEXT);
            return;
        }
        p.drawString(font, "Construção "+job.getIntOr("use", 0)+"/"+job.getIntOr("uses", 0)+" · "+job.getIntOr("completed", 0)
                +" concluídas · "+job.getIntOr("queued", 0)+" na fila",12,96,KraftGui.TEXT);
        p.drawString(font, job.getIntOr("placed", 0)+" colocados · "+job.getIntOr("pending", 0)+" restantes · "
                +job.getIntOr("total", 0)+" total · "+percent(job)+"%",12,125,KraftGui.SECONDARY);
        p.drawString(font, job.getIntOr("workers", 0)+"/"+job.getIntOr("assigned", 0)+" Construtores ativos",258,158,KraftGui.SECONDARY);
        String status=br.com.kraftcity.persistence.NbtTypes.contains(job, "missing", Tag.TAG_STRING)
            ?Component.translatable("gui.kraftcity.builder_missing",Component.translatable(job.getStringOr("missing", ""))).getString()
            :job.getStringOr("status", "");
        p.drawString(font, KraftGui.fit(font,status,235),8,198,0xFFFFD68A);
    }

    private String schemaInkLabel(){
        var schema=selectedSchema();
        return schema==null?"":"Custo total: "+(schema.getIntOr("blocks", 0)*printUses())+" de tinta";
    }

    private static int percent(CompoundTag job){
        return SchematicPlacement.percent(job.getIntOr("done", 0),job.getIntOr("total", 0),job.getBooleanOr("verified", false));
    }

    private static String formatCharge(int charge){return charge==BuilderData.MAX_CHARGE?"1.000":Integer.toString(charge);}

    private boolean isOverlay(){return materialView||unknownData!=null||menu.page==BuilderMenu.SETTINGS;}

    @Override protected void renderPanel(GuiGraphics p,int x,int y,float partial){
        if(!isOverlay()){
            super.renderPanel(p,x,y,partial);

            var schema=selectedSchema();
            if(menu.page==BuilderMenu.PREPARATION&&schema!=null&&!schema.getStringOr("problem", "").isEmpty()
                    &&x>=leftPos+8&&x<leftPos+246&&y>=topPos+197&&y<topPos+209)
                p.setTooltipForNextFrame(font, Component.literal(schema.getStringOr("problem", "")),x,y);
            var job=selectedJob();
            var positions=menu.snapshot.getListOrEmpty("planPositions");
            if(menu.page==BuilderMenu.PREPARATION&&!positions.isEmpty()&&x>=leftPos+266&&x<leftPos+429&&y>=topPos+162&&y<topPos+179){
                var details=new java.util.ArrayList<Component>();
                for(int i=0;i<positions.size();i++){
                    var row=positions.getCompoundOrEmpty(i);
                    details.add(Component.literal((i+1)+". "+(row.getBooleanOr("confirmed", false)
                        ?BlockPos.of(row.getLongOr("origin", 0L)).toShortString()+" · "+row.getIntOr("rotation", 0)*90+"°"
                            +" · espelho "+switch(row.getIntOr("mirror", 0)){case 1->"X";case 2->"Z";default->"—";}
                        :"Posição pendente")));
                }
                p.setTooltipForNextFrame(font, details,java.util.Optional.empty(),x,y);
            }
            if(menu.page==BuilderMenu.PROJECTS&&job!=null&&x>=leftPos+8&&x<leftPos+246&&y>=topPos+197&&y<topPos+210)
                p.setTooltipForNextFrame(font, java.util.List.of(
                    Component.literal(job.getStringOr("status", "")),
                    Component.literal(job.getIntOr("placed", 0)+" colocados · "+job.getIntOr("pending", 0)+" pendentes"),
                    Component.literal(job.getIntOr("workers", 0)+" trabalhando · "+job.getIntOr("assigned", 0)+" atribuídos")
                ),java.util.Optional.empty(),x,y);
            return;
        }
        renderBg(p,partial,x,y);
        p.pose().pushMatrix();
        p.pose().translate(leftPos,topPos);
        renderLabels(p,x,y);
        p.pose().popMatrix();
        for(var widget:renderables)br.com.kraftcity.client.gui.KraftGui.renderWidget(widget, p);
        if(menu.page==BuilderMenu.SETTINGS&&unknownData==null&&!materialView)crewTooltip(p,x,y);
    }

    @Override protected boolean panelClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubled){
        if(!isOverlay())return super.panelClicked(event, doubled);
        for(var child:children())if(child.mouseClicked(event, doubled))return true;
        return false;
    }
    @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        int key = event.key();
        if(!isOverlay())return super.keyPressed(event);
        if(event.isEscape()){ if(unknownData!=null||materialView)closeOverlay();else page(BuilderMenu.PROJECTS); }
        return true;
    }
    @Override protected boolean panelDragged(net.minecraft.client.input.MouseButtonEvent event, double dx, double dy){
        return !isOverlay()&&super.panelDragged(event, dx, dy);
    }
    @Override protected boolean panelReleased(net.minecraft.client.input.MouseButtonEvent event){
        return !isOverlay()&&super.panelReleased(event);
    }
}
