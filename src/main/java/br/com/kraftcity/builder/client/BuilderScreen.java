package br.com.kraftcity.builder.client;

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
import br.com.kraftcity.employment.WorkNetwork;
import br.com.kraftcity.employment.client.DiscardBindingButton;
import com.mojang.blaze3d.vertex.PoseStack;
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
    private Object widgetState;
    private CompoundTag materialData = new CompoundTag();

    public BuilderScreen(BuilderMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        imageWidth = 428;
        imageHeight = 292;
        inventoryLabelX = 258;
        inventoryLabelY = 203;
    }

    public void materials(CompoundTag data) {
        if(!materialRequested)return;
        boolean newView=!materialView||materialData.getBoolean("pending")!=data.getBoolean("pending");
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
        var job=selectedJob();
        var snapshot=menu.snapshot;
        var rows=materialData.getList("rows",Tag.TAG_COMPOUND);
        var key=java.util.Arrays.asList(menu.page,menu.library,menu.selectedSchema,menu.selectedJob,
            snapshot.getBoolean("employed"),snapshot.getBoolean("discard"),snapshot.getInt("level"),
            snapshot.getList("crew",Tag.TAG_COMPOUND).stream().map(row->{
                var member=(CompoundTag)row;
                return java.util.List.of(member.getUUID("id"),member.getString("name"),member.getInt("level"));
            }).toList(),snapshot.getBoolean("vacancy"),snapshot.getInt("uses"),snapshot.get("planPositions"),
            snapshot.getLong("employment_epoch"),snapshot.getBoolean("printing"),snapshot.getLong("inkAvailable")>=requiredInk(),
            snapshot.getBoolean("planValid"),menu.stock.getItem(BuilderData.BLANK).is(BuilderModule.BLANK.get()),
            menu.stock.getItem(BuilderData.OUTPUT).isEmpty(),menu.getCarried().isEmpty(),
            listedJobs().stream().map(row->row.getUUID("id")).toList(),
            job==null?"":job.getBoolean("paused")+":"+job.getBoolean("cancelled"),hasCancelledJobs(),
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
        BuilderNetwork.CHANNEL.sendToServer(new BuilderNetwork.Command(menu.containerId, menu.stationId, op, value));
    }

    private void addDiscard(int x,int y,int width) {
        addRenderableWidget(DiscardBindingButton.create(leftPos+x,topPos+y,width,this,
            menu.snapshot.getBoolean("discard"),()->command(10,""),()->command(12,"")));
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
            int at=unknownData.getInt("page");
            button(8,235,40,"‹",()->command(16,Integer.toString(at-1))).active=at>0;
            button(53,235,40,"›",()->command(16,Integer.toString(at+1))).active=at<unknownData.getInt("last");
            button(52,264,172,"Confirmar substituição",()->{
                var token=unknownData.getUUID("consent");
                unknownData=null;
                command(14,token.toString());
                buttons();
            });
            button(238,264,150,"Cancelar",this::closeOverlay);
            return;
        }
        if (materialView) {
            int last = Math.max(0, (materialData.getList("rows", Tag.TAG_COMPOUND).size()-1) / MATERIAL_PAGE);
            materialPage = Math.min(last, Math.max(0, materialPage));
            button(8,26,130,"Total do esquema",()->command(9,"schema"));
            button(146,26,130,"Faltas da obra",()->command(9,"job")).active=menu.selectedJob!=null;
            button(290,26,130,"Voltar",this::closeOverlay);
            button(8,272,80,"<",()->{materialPage--;buttons();}).active=materialPage>0;
            button(94,272,80,">",()->{materialPage++;buttons();}).active=materialPage<last;
            return;
        }
        int navigationX=imageWidth-2*KraftGui.PAGE_WIDTH-KraftGui.PAGE_RIGHT-3;
        button(navigationX,KraftGui.PAGE_TOP,KraftGui.PAGE_WIDTH,KraftGui.PAGE_HEIGHT,Component.literal("‹"),
            ()->page(menu.page-1)).active=menu.page>BuilderMenu.MANAGEMENT&&menu.getCarried().isEmpty();
        button(navigationX+KraftGui.PAGE_WIDTH+3,KraftGui.PAGE_TOP,KraftGui.PAGE_WIDTH,KraftGui.PAGE_HEIGHT,
            Component.literal("›"),()->page(menu.page+1)).active=menu.page<BuilderMenu.SETTINGS&&menu.getCarried().isEmpty();
        boolean employed=menu.snapshot.getBoolean("employed");
        if(menu.page==BuilderMenu.SETTINGS){
            crewControls();
            return;
        }
        if(menu.page==BuilderMenu.MANAGEMENT){
            if(employed)administration(27,64);
            else button(27,83,152,"Contratar residente",()->command(8,""));
            if(menu.page==BuilderMenu.MANAGEMENT&&employed){
                var crew=menu.snapshot.getList("crew",Tag.TAG_COMPOUND);
                for(int index=0;index<crew.size();index++){
                    var row=crew.getCompound(index);
                    var id=row.getUUID("id");
                    var name=KraftGui.fit(font,row.getString("name"),100);
                    var control=button(27+110*(index%2),190+21*(index/2),106,name,()->command(17,id.toString()));
                    control.active=!menu.viewingPersonal||!id.equals(menu.selectedWorker);
                }
                button(27,246,152,"Contratar residente",()->command(8,"")).active=menu.snapshot.getBoolean("vacancy");
                if(menu.viewingPersonal)button(258,104,160,"Estoque da obra",()->command(17,""));
            }
            return;
        }

        int last = Math.max(0, (menu.library.size()-1) / LIBRARY_PAGE);
        page = Math.min(last, Math.max(0, page));
        for (int row=0; row<LIBRARY_PAGE && page*LIBRARY_PAGE+row<menu.library.size(); row++) {
            var entry = menu.library.get(page*LIBRARY_PAGE+row);
            var id = entry.getUUID("id");
            button(8, 31+row*20, 170,(id.equals(menu.selectedSchema)?"> ":"")+entry.getString("name"),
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

        var schema=selectedSchema();
        int required=requiredInk();
        int uses=printUses();
        button(270,105,18,"−",()->command(18,Integer.toString(uses-1))).active=uses>1;
        button(366,105,20,"+",()->command(18,Integer.toString(uses+1))).active=uses<BuilderData.Paper.MAX_USES;
        button(270,126,116,"Gravar (5 s)",()->command(1,"")).active=schema!=null&&schema.getString("problem").isEmpty()
            &&!menu.snapshot.getBoolean("printing")&&menu.stock.getItem(BuilderData.BLANK).is(BuilderModule.BLANK.get())
            &&menu.stock.getItem(BuilderData.OUTPUT).isEmpty()&&menu.snapshot.getLong("inkAvailable")>=required;
        button(270,184,76,"Construir",()->command(3,"")).active=menu.snapshot.getBoolean("planValid");
        button(350,184,72,"Materiais",()->{materialRequested=true;command(9,"plan");})
            .active=menu.snapshot.getBoolean("planValid");

        boolean hasCancelled=hasCancelledJobs();
        if(!hasCancelled)cancelledView=false;
        else button(176,72,76,cancelledView?"Ativas":"Canceladas",()->{
            cancelledView=!cancelledView;
            jobPage=0;
            buttons();
        });
        var jobs=listedJobs();
        jobPage=Math.max(0,Math.min(jobPage,Math.max(0,jobs.size()-1)));
        if(!jobs.isEmpty()){
            var entry=jobs.get(jobPage);
            var id=entry.getUUID("id");
            String name=KraftGui.fit(font,entry.getString("name"),205);
            button(8,213,228,(id.equals(menu.selectedJob)?"> ":"")+name,()->command(4,id.toString()));
        }
        button(8,234,32,"<",()->{jobPage--;buttons();}).active=jobPage>0;
        button(44,234,32,">",()->{jobPage++;buttons();}).active=jobPage+1<jobs.size();
        if(employed){
            var job=selectedJob();
            String action=job!=null&&(job.getBoolean("paused")||job.getBoolean("cancelled"))?"Retomar":"Pausar";
            button(40,271,88,action,()->command(5,"")).active=job!=null&&!job.getBoolean("verified");
            button(132,271,104,"Cancelar obra",()->command(6,"")).active=job!=null&&!job.getBoolean("verified")&&!job.getBoolean("cancelled");
        }else button(40,271,196,"Contratar residente",()->command(8,""));
    }

    private void page(int page){
        if(!menu.getCarried().isEmpty())return;
        menu.page=page;
        command(11,Integer.toString(page));
        buttons();
    }

    private static final int CREW_LEFT=10, CREW_TOP=34, CREW_WIDTH=408, CREW_BOTTOM=181;

    private void crewControls(){
        var crew=menu.snapshot.getList("crew",Tag.TAG_COMPOUND);
        if(crew.isEmpty())
            button(138,92,152,"Contratar residente",()->command(8,"")).active=menu.snapshot.getBoolean("vacancy");
        for(int i=0;i<crew.size();i++){
            var member=crew.getCompound(i);
            var id=member.getUUID("id");
            int column=CREW_WIDTH/crew.size();
            int width=Math.min(152,column-10);
            int x=CREW_LEFT+i*column+(column-width)/2;
            button(x,92,width,member.getInt("level")>=5?"Nível máximo":"Aumentar Nível",
                ()->command(19,id.toString()));
            button(x,118,width,"Aparência",()->command(20,id.toString()));
            button(x,144,width,"Demitir",()->command(21,id+","+menu.snapshot.getLong("employment_epoch")));
        }
        int x=(imageWidth-152)/2;
        addRenderableWidget(new br.com.kraftcity.employment.client.LimitsButton(leftPos+x,topPos+202,152,18,
            menu.pos,br.com.kraftcity.logistics.LimitViews.System.BUILDER));
        addDiscard(x,231,152);
    }

    private void crewLabels(PoseStack pose){
        var crew=menu.snapshot.getList("crew",Tag.TAG_COMPOUND);
        if(crew.isEmpty())return;
        int column=CREW_WIDTH/crew.size();
        for(int i=0;i<crew.size();i++){
            var member=crew.getCompound(i);
            int center=CREW_LEFT+i*column+column/2;
            drawCenteredString(pose,font,KraftGui.fit(font,member.getString("name"),column-12),center,CREW_TOP+9,KraftGui.TEXT);
            drawCenteredString(pose,font,"Construtor · Lv"+member.getInt("level"),center,CREW_TOP+22,KraftGui.SECONDARY);
            int goal=member.getInt("goal"),width=Math.min(144,column-14);
            if(goal>0)experienceBar(pose,center-width/2,CREW_TOP+38,width,6,member,goal);
            else KraftGui.progress(pose,center-width/2,CREW_TOP+38,width,6,1,1);
        }
    }

    private void crewTooltip(PoseStack pose,int x,int y){
        var crew=menu.snapshot.getList("crew",Tag.TAG_COMPOUND);
        int offset=x-leftPos-CREW_LEFT;
        if(crew.isEmpty()||y<topPos+CREW_TOP||y>=topPos+CREW_TOP+47||offset<0||offset>=CREW_WIDTH)return;
        var member=crew.getCompound(offset/(CREW_WIDTH/crew.size()));
        var name=member.getString("name");
        var goal=member.getInt("goal");
        String xp=experience(member)+(goal>0?" de "+goal:"")+" XP";
        renderTooltip(pose,java.util.List.of(Component.literal(name),Component.literal(xp)),java.util.Optional.empty(),x,y);
    }

    private static String experience(CompoundTag snapshot){
        return BuilderWork.experienceText(snapshot.getLong("xp"),snapshot.getInt("xp_fraction"));
    }

    private static void experienceBar(PoseStack pose,int x,int y,int width,int height,CompoundTag snapshot,int goal){
        int scale=WorkforceData.XP_PARTS;
        long whole=snapshot.getLong("xp");
        int earned=whole>=goal?goal*scale:(int)whole*scale+snapshot.getInt("xp_fraction");
        KraftGui.progress(pose,x,y,width,height,earned,goal*scale);
    }

    private void administration(int x,int y){
        int width=152,level=menu.snapshot.getInt("level");
        button(x,y,width,level>=5?"Nível máximo":"Aumentar Nível",
            ()->WorkNetwork.CHANNEL.sendToServer(new WorkNetwork.Upgrade(menu.containerId,menu.stationId)));
        button(x,y+26,width,"Aparência",
            ()->WorkNetwork.CHANNEL.sendToServer(new WorkNetwork.Appearance(menu.containerId,menu.stationId)));
        addRenderableWidget(new br.com.kraftcity.employment.client.LimitsButton(leftPos+x,topPos+y+52,
            width,18,menu.pos,br.com.kraftcity.logistics.LimitViews.System.BUILDER));
        addDiscard(x,y+78,width);
        long epoch=menu.snapshot.getLong("employment_epoch");
        button(x,y+104,width,18,Component.translatable("gui.kraftcity.dismiss"),
            ()->WorkNetwork.CHANNEL.sendToServer(new WorkNetwork.Dismiss(menu.containerId,menu.stationId,epoch)));
    }

    private int requiredInk(){
        var schema=selectedSchema();
        return schema==null?1000:Math.min(1000,schema.getInt("blocks")*printUses());
    }

    private int printUses(){return Math.max(1,menu.snapshot.getInt("uses"));}

    private boolean hasCancelledJobs(){
        return menu.snapshot.getList("jobs",Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast)
            .anyMatch(job->job.getBoolean("cancelled"));
    }

    private CompoundTag selectedSchema() {
        for(var entry:menu.library)if(entry.getUUID("id").equals(menu.selectedSchema))return entry;
        return null;
    }

    private java.util.List<CompoundTag> listedJobs(){
        return menu.snapshot.getList("jobs",Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast)
            .filter(job->job.getBoolean("cancelled")==cancelledView&&!job.getBoolean("verified")).toList();
    }

    private CompoundTag selectedJob() {
        for(var entry:listedJobs()){
            if(entry.getUUID("id").equals(menu.selectedJob))return entry;
        }
        return null;
    }

    @Override protected void renderBg(PoseStack p,float partial,int x,int y){
        KraftGui.panel(p,leftPos,topPos,imageWidth,imageHeight);
        KraftGui.header(p,leftPos,topPos,imageWidth,19);
        if(menu.page==BuilderMenu.SETTINGS&&unknownData==null&&!materialView){
            KraftGui.well(p,leftPos+CREW_LEFT,topPos+CREW_TOP,CREW_WIDTH,CREW_BOTTOM-CREW_TOP);
            var crew=menu.snapshot.getList("crew",Tag.TAG_COMPOUND);
            for(int i=1;i<crew.size();i++){
                int xLine=leftPos+CREW_LEFT+i*(CREW_WIDTH/crew.size());
                fill(p,xLine,topPos+CREW_TOP+4,xLine+1,topPos+CREW_BOTTOM-4,0xFF6F6048);
            }
            return;
        }
        if(isOverlay()){
            KraftGui.well(p,leftPos+6,topPos+(unknownData==null?47:66),imageWidth-12,unknownData==null?218:162);
            return;
        }
        for(var slot:menu.slots)if(slot.isActive())KraftGui.slot(p,leftPos+slot.x,topPos+slot.y);
        if(menu.page==BuilderMenu.MANAGEMENT){
            KraftGui.progress(p,leftPos+270,topPos+173,146,7,menu.snapshot.getInt("charge"),BuilderData.MAX_CHARGE);
            int goal=menu.snapshot.getInt("goal");
            if(goal>0)experienceBar(p,leftPos+27,topPos+52,152,6,menu.snapshot,goal);
            return;
        }
        KraftGui.well(p,leftPos+6,topPos+29,174,165);
        KraftGui.well(p,leftPos+6,topPos+211,232,52);
        KraftGui.progress(p,leftPos+270,topPos+91,116,4,menu.snapshot.getInt("ink"),1000);
        KraftGui.progress(p,leftPos+270,topPos+154,146,6,menu.snapshot.getInt("print"),100);
        var job=selectedJob();
        if(job!=null)KraftGui.progress(p,leftPos+82,topPos+246,154,5,percent(job),100);
    }

    @Override protected void renderLabels(PoseStack p,int x,int y){
        String heading=unknownData!=null?"Blocos desconhecidos encontrados!":materialView?"Materiais — "+materialData.getString("name")
            :switch(menu.page){
                case BuilderMenu.PROJECTS->"Construtor · Projetos e construções";
                case BuilderMenu.SETTINGS->"Construtor · Configurações";
                default->"Construtor · Gerenciamento";
            };
        drawCenteredString(p,font,KraftGui.fit(font,heading,imageWidth-88),imageWidth/2,7,KraftGui.TEXT);
        if(unknownData!=null){
            drawCenteredString(p,font,unknownData.getInt("count")+" blocos pertencem a mods ausentes.",imageWidth/2,28,KraftGui.TEXT);
            String plank=Component.translatable(unknownData.getString("planks")).getString();
            drawCenteredString(p,font,"Substituição proposta por "+plank+".",imageWidth/2,43,KraftGui.SECONDARY);
            drawCenteredString(p,font,"Deseja continuar?",imageWidth/2,55,KraftGui.SECONDARY);
            var rows=unknownData.getList("rows",Tag.TAG_COMPOUND);
            for(int i=0;i<rows.size();i++){
                var row=rows.getCompound(i);
                font.draw(p,KraftGui.fit(font,row.getString("id"),352),12,72+i*12,KraftGui.TEXT);
                font.draw(p,Integer.toString(row.getInt("count")),375,72+i*12,KraftGui.SECONDARY);
            }
            return;
        }
        if(materialView){
            var rows=materialData.getList("rows",Tag.TAG_COMPOUND);
            font.draw(p,"Material",12,52,KraftGui.SECONDARY);
            String[] headings={"Total","Pronto","Estoque","Baús","Res.","Falta"};
            for(int i=0;i<headings.length;i++)font.draw(p,headings[i],174+i*42,52,KraftGui.SECONDARY);
            for(int i=0;i<MATERIAL_PAGE&&materialPage*MATERIAL_PAGE+i<rows.size();i++){
                var row=rows.getCompound(materialPage*MATERIAL_PAGE+i);
                int yRow=64+i*12;
                font.draw(p,KraftGui.fit(font,Component.translatable(row.getString("item")).getString(),154),12,yRow,KraftGui.TEXT);
                int xRow=174;
                for(var key:new String[]{"total","satisfied","stock","linked","reserved","missing"}){
                    font.draw(p,Integer.toString(row.getInt(key)),xRow,yRow,KraftGui.SECONDARY);
                    xRow+=42;
                }
            }
            return;
        }
        if(menu.page==BuilderMenu.SETTINGS){crewLabels(p);return;}
        font.draw(p,playerInventoryTitle,inventoryLabelX,inventoryLabelY,KraftGui.TEXT);
        if(menu.page==BuilderMenu.MANAGEMENT){
            font.draw(p,menu.viewingPersonal?"Inventário individual (3×9)":"Estoque compartilhado (3×9)",258,26,KraftGui.TEXT);
            font.draw(p,KraftGui.fit(font,menu.snapshot.getString("workerName"),215),27,25,KraftGui.TEXT);
            int level=menu.snapshot.getInt("level");
            if(level>0){
                int goal=menu.snapshot.getInt("goal");
                String xp=goal>0?" · "+experience(menu.snapshot)+" de "+goal+" XP":" · nível máximo";
                font.draw(p,"Construtor · Lv"+level+xp,27,39,KraftGui.SECONDARY);
            }
            drawCenteredString(p,font,"Esmer.",248,154,KraftGui.SECONDARY);
            font.draw(p,"Energia "+formatCharge(menu.snapshot.getInt("charge"))+"/1.000",270,160,KraftGui.SECONDARY);
            font.draw(p,"Taxa",8,226,KraftGui.SECONDARY);
            return;
        }
        font.draw(p,"Biblioteca",8,20,KraftGui.TEXT);
        font.draw(p,"Obras",184,201,KraftGui.TEXT);
        drawCenteredString(p,font,"Vazio",212,96,KraftGui.SECONDARY);
        drawCenteredString(p,font,"Tinta",248,96,KraftGui.SECONDARY);
        drawCenteredString(p,font,"Saída",404,96,KraftGui.SECONDARY);
        drawCenteredString(p,font,"Planta",212,154,KraftGui.SECONDARY);
        drawCenteredString(p,font,menu.snapshot.getBoolean("approvedReplacement")?"Substituir":"Preservar",212,188,KraftGui.SECONDARY);
        font.draw(p,"Tinta "+menu.snapshot.getInt("ink")+"/1000",270,96,KraftGui.SECONDARY);
        drawCenteredString(p,font,printUses()+" construç"+(printUses()==1?"ão":"ões"),327,110,KraftGui.TEXT);
        font.draw(p,menu.snapshot.getBoolean("printing")?"Gravação "+menu.snapshot.getInt("print")+"%"
            :schemaInkLabel(),270,145,KraftGui.SECONDARY);
        var positions=menu.snapshot.getList("planPositions",Tag.TAG_COMPOUND);
        if(!positions.isEmpty())font.draw(p,KraftGui.fit(font,menu.snapshot.getString("planName")+" · "+positions.stream()
            .filter(row->((CompoundTag)row).getBoolean("confirmed")).count()+"/"+positions.size()+" posições",162),
            270,166,KraftGui.TEXT);
        var schema=selectedSchema();
        String problem=schema==null?"":schema.getString("problem");
        String status=problem.isEmpty()?menu.snapshot.getString("status"):problem;
        font.draw(p,KraftGui.fit(font,status,246),184,81,problem.isEmpty()?0xFFFFD68A:0xFFFFAD80);
        if(schema!=null){
            var size=BlockPos.of(schema.getLong("size"));
            font.draw(p,KraftGui.fit(font,size.getX()+"×"+size.getY()+"×"+size.getZ()+" · "+schema.getInt("blocks")+" blocos",218),
                184,70,KraftGui.SECONDARY);
        }
        var job=selectedJob();
        if(job!=null){
            font.draw(p,KraftGui.fit(font,percent(job)+"% · "+job.getInt("workers")+"/"+job.getInt("assigned")+" ativos"
                +(job.getInt("uses")>1?" · "+job.getInt("completed")+" feitas":""),154),82,235,0xFFB8F0BB);
            var jobStatus=job.contains("missing",Tag.TAG_STRING)
                ?Component.translatable("gui.kraftcity.builder_missing",Component.translatable(job.getString("missing"))).getString()
                :job.getString("status");
            font.draw(p,KraftGui.fit(font,job.getInt("placed")+" colocados · "+jobMode(job)+" · "+jobStatus,224),
                12,253,0xFFFFD68A);
        }
    }

    private String schemaInkLabel(){
        var schema=selectedSchema();
        return schema==null?"":"Custo total: "+(schema.getInt("blocks")*printUses())+" de tinta";
    }

    private static String jobMode(CompoundTag job){return job.getBoolean("replace")?"Substituir":"Preservar";}

    private static int percent(CompoundTag job){
        return SchematicPlacement.percent(job.getInt("done"),job.getInt("total"),job.getBoolean("verified"));
    }

    private static String formatCharge(int charge){return charge==BuilderData.MAX_CHARGE?"1.000":Integer.toString(charge);}

    private boolean isOverlay(){return materialView||unknownData!=null||menu.page==BuilderMenu.SETTINGS;}

    @Override protected void renderPanel(PoseStack p,int x,int y,float partial){
        if(!isOverlay()){
            super.renderPanel(p,x,y,partial);
            renderTooltip(p,x,y);
            var schema=selectedSchema();
            if(schema!=null&&!schema.getString("problem").isEmpty()&&x>=leftPos+184&&x<leftPos+430
                    &&y>=topPos+80&&y<topPos+91)
                renderTooltip(p,Component.literal(schema.getString("problem")),x,y);
            var job=selectedJob();
            var positions=menu.snapshot.getList("planPositions",Tag.TAG_COMPOUND);
            if(!positions.isEmpty()&&x>=leftPos+266&&x<leftPos+429&&y>=topPos+162&&y<topPos+179){
                var details=new java.util.ArrayList<Component>();
                for(int i=0;i<positions.size();i++){
                    var row=positions.getCompound(i);
                    details.add(Component.literal((i+1)+". "+(row.getBoolean("confirmed")
                        ?BlockPos.of(row.getLong("origin")).toShortString()+" · "+row.getInt("rotation")*90+"°"
                            +" · espelho "+switch(row.getInt("mirror")){case 1->"X";case 2->"Z";default->"—";}
                        :"Posição pendente")));
                }
                renderTooltip(p,details,java.util.Optional.empty(),x,y);
            }
            if(job!=null&&x>=leftPos+8&&x<leftPos+236&&y>=topPos+251&&y<topPos+263)
                renderTooltip(p,java.util.List.of(
                    Component.literal(job.getString("status")),
                    Component.literal(job.getInt("placed")+" colocados · "+job.getInt("pending")+" pendentes"),
                    Component.literal(job.getInt("workers")+" trabalhando · "+job.getInt("assigned")+" atribuídos")
                ),java.util.Optional.empty(),x,y);
            return;
        }
        renderBg(p,partial,x,y);
        p.pushPose();
        p.translate(leftPos,topPos,0);
        renderLabels(p,x,y);
        p.popPose();
        for(var widget:renderables)widget.render(p,x,y,partial);
        if(menu.page==BuilderMenu.SETTINGS&&unknownData==null&&!materialView)crewTooltip(p,x,y);
    }

    @Override protected boolean panelClicked(double x,double y,int button){
        if(!isOverlay())return super.panelClicked(x,y,button);
        for(var child:children())if(child.mouseClicked(x,y,button))return true;
        return false;
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers){
        if(!isOverlay())return super.keyPressed(key,scan,modifiers);
        if(key==256){ if(unknownData!=null||materialView)closeOverlay();else page(BuilderMenu.PROJECTS); }
        return true;
    }
    @Override protected boolean panelDragged(double x,double y,int button,double dx,double dy){
        return !isOverlay()&&super.panelDragged(x,y,button,dx,dy);
    }
    @Override protected boolean panelReleased(double x,double y,int button){
        return !isOverlay()&&super.panelReleased(x,y,button);
    }
}
