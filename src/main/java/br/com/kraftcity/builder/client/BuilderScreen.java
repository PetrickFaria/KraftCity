package br.com.kraftcity.builder.client;

import br.com.kraftcity.builder.BuilderMenu;
import br.com.kraftcity.builder.BuilderModule;
import br.com.kraftcity.builder.BuilderNetwork;
import br.com.kraftcity.builder.SchematicPlacement;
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
    private boolean materialView, professionalSettings, cancelledView;
    private CompoundTag materialData = new CompoundTag();

    public BuilderScreen(BuilderMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        imageWidth = 440;
        imageHeight = 296;
        inventoryLabelX = 258;
        inventoryLabelY = 203;
    }

    public void materials(CompoundTag data) {
        materialData = data;
        materialView = true;
        materialPage = 0;
        buttons();
    }

    @Override protected void init() {
        super.init();
        buttons();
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
        if (materialView) {
            int last = Math.max(0, (materialData.getList("rows", Tag.TAG_COMPOUND).size()-1) / MATERIAL_PAGE);
            materialPage = Math.min(last, Math.max(0, materialPage));
            button(8, 26, 130, "Total do esquema", () -> command(9, "schema"));
            button(146, 26, 130, "Faltas da obra", () -> command(9, "job")).active = menu.selectedJob != null;
            button(302, 26, 130, "Voltar", () -> { materialView = false; buttons(); });
            button(8, 272, 80, "<", () -> { materialPage--; buttons(); }).active = materialPage > 0;
            button(94, 272, 80, ">", () -> { materialPage++; buttons(); }).active = materialPage < last;
            return;
        }
        boolean employed = menu.snapshot.getBoolean("employed");
        if (employed || professionalSettings) {
            button(imageWidth-KraftGui.PAGE_RIGHT-KraftGui.PAGE_WIDTH, KraftGui.PAGE_TOP,
                    KraftGui.PAGE_WIDTH,KraftGui.PAGE_HEIGHT,Component.literal(professionalSettings?"‹":"›"),
                    () -> { professionalSettings = !professionalSettings; buttons(); }).active = menu.getCarried().isEmpty();
        }
        if (professionalSettings) {
            if (employed) {
                int level = menu.snapshot.getInt("level");
                button(144, 42, 152, level >= 5 ? "Nível máximo" : "Aumentar Nível",
                    () -> WorkNetwork.CHANNEL.sendToServer(new WorkNetwork.Upgrade(menu.containerId,menu.stationId)));
                button(144, 68, 152, "Aparência",
                    () -> WorkNetwork.CHANNEL.sendToServer(new WorkNetwork.Appearance(menu.containerId,menu.stationId)));
                addRenderableWidget(new br.com.kraftcity.employment.client.LimitsButton(leftPos+144,topPos+94,
                        152,18,menu.pos,br.com.kraftcity.logistics.LimitViews.System.BUILDER));
                addDiscard(144,120,152);
                long epoch = menu.snapshot.getLong("employment_epoch");
                button(144, 146, 152, 18, Component.translatable("gui.kraftcity.dismiss"),
                    () -> WorkNetwork.CHANNEL.sendToServer(new WorkNetwork.Dismiss(menu.containerId,menu.stationId,epoch)));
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
        button(184,26,68,"Materiais",()->command(9,"schema"));
        button(184,48,68,"Projetar",()->command(13,"")).active=menu.selectedSchema!=null;

        if(menu.snapshot.getBoolean("overflow")||menu.recovery)
            button(258,83,164,menu.recovery?"Ocultar estoque anterior":"Recuperar estoque anterior",()->command(11,""));
        if(menu.snapshot.getBoolean("employed"))
            addDiscard(8,192,170);
        var schema=selectedSchema();
        int required=schema==null?1000:Math.min(1000,schema.getInt("blocks"));
        button(270,126,116,"Gravar (5 s)",()->command(1,"")).active=schema!=null&&schema.getString("problem").isEmpty()
            &&!menu.snapshot.getBoolean("printing")&&menu.stock.getItem(29).is(BuilderModule.BLANK.get())
            &&menu.stock.getItem(30).isEmpty()&&menu.snapshot.getLong("inkAvailable")>=required;
        button(270,184,76,"Construir",()->command(3,"")).active=menu.snapshot.getBoolean("planValid");

        boolean hasCancelled=menu.snapshot.getList("jobs",Tag.TAG_COMPOUND).stream()
            .map(CompoundTag.class::cast).anyMatch(job->job.getBoolean("cancelled"));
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
            String progress=" "+entry.getInt("done")+"/"+entry.getInt("total");
            String name=KraftGui.fit(font,entry.getString("name"),205-font.width(progress));
            button(8,213,228,(id.equals(menu.selectedJob)?"> ":"")+name+progress,()->command(4,id.toString()));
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
        if(professionalSettings)return;
        if(materialView){
            KraftGui.well(p,leftPos+6,topPos+47,imageWidth-12,218);
            return;
        }
        KraftGui.well(p,leftPos+6,topPos+29,174,165);
        KraftGui.well(p,leftPos+6,topPos+211,232,52);
        for(var slot:menu.slots)if(slot.isActive())KraftGui.slot(p,leftPos+slot.x,topPos+slot.y);
        KraftGui.progress(p,leftPos+270,topPos+107,116,7,menu.snapshot.getInt("ink"),1000);
        KraftGui.progress(p,leftPos+270,topPos+154,160,6,menu.snapshot.getInt("print"),100);
        KraftGui.progress(p,leftPos+270,topPos+173,160,7,menu.snapshot.getInt("charge"),500);
        font.draw(p,menu.snapshot.getBoolean("approvedReplacement")?"Substituir":"Preservar",
            leftPos+352,topPos+189,KraftGui.SECONDARY);
        var job=selectedJob();
        if(job!=null)KraftGui.progress(p,leftPos+82,topPos+246,154,5,percent(job),100);
    }

    @Override protected void renderLabels(PoseStack p,int x,int y){
        String heading=materialView?"Materiais — "+materialData.getString("name")
            :professionalSettings?"Construtor · Configurações":title.getString();
        drawCenteredString(p,font,KraftGui.fit(font,heading,imageWidth-62),imageWidth/2,7,KraftGui.TEXT);
        if(professionalSettings)return;
        if(materialView){
            var rows=materialData.getList("rows",Tag.TAG_COMPOUND);
            for(int i=0;i<MATERIAL_PAGE&&materialPage*MATERIAL_PAGE+i<rows.size();i++){
                var e=rows.getCompound(materialPage*MATERIAL_PAGE+i);
                int yRow=54+i*13;
                font.draw(p,KraftGui.fit(font,Component.translatable(e.getString("item")).getString(),218),12,yRow,KraftGui.TEXT);
                font.draw(p,KraftGui.fit(font,"Total "+e.getInt("total")+" · estoque "+e.getInt("stock")+" · falta "+e.getInt("missing"),185),
                    238,yRow,KraftGui.SECONDARY);
            }
            return;
        }
        font.draw(p,"Biblioteca",8,20,KraftGui.TEXT);
        font.draw(p,"Materiais globais (2×9)",258,16,KraftGui.TEXT);
        font.draw(p,"Obras",184,201,KraftGui.TEXT);
        font.draw(p,playerInventoryTitle,inventoryLabelX,inventoryLabelY,KraftGui.TEXT);
        drawCenteredString(p,font,"Vazio",212,96,KraftGui.SECONDARY);
        drawCenteredString(p,font,"Tinta",248,96,KraftGui.SECONDARY);
        drawCenteredString(p,font,"Saída",404,96,KraftGui.SECONDARY);
        drawCenteredString(p,font,"Planta",212,154,KraftGui.SECONDARY);
        drawCenteredString(p,font,"Esmer.",248,154,KraftGui.SECONDARY);
        font.draw(p,"Tinta "+menu.snapshot.getInt("ink")+"/1000",270,96,KraftGui.SECONDARY);
        font.draw(p,"Gravação "+menu.snapshot.getInt("print")+"%",270,145,KraftGui.SECONDARY);
        font.draw(p,"Carga "+menu.snapshot.getInt("charge")+"/500",270,163,KraftGui.SECONDARY);
        font.draw(p,"Taxa",8,263,KraftGui.SECONDARY);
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
            font.draw(p,KraftGui.fit(font,percent(job)+"% · "+job.getInt("workers")+"/"+job.getInt("assigned")+" ativos",154),82,235,0xFFB8F0BB);
            var jobStatus=job.contains("missing",Tag.TAG_STRING)
                ?Component.translatable("gui.kraftcity.builder_missing",Component.translatable(job.getString("missing"))).getString()
                :job.getString("status");
            font.draw(p,KraftGui.fit(font,job.getInt("placed")+" colocados · "+jobMode(job)+" · "+jobStatus,224),
                12,253,0xFFFFD68A);
        }
    }

    private static String jobMode(CompoundTag job){return job.getBoolean("replace")?"Substituir":"Preservar";}

    private static int percent(CompoundTag job){
        return SchematicPlacement.percent(job.getInt("done"),job.getInt("total"),job.getBoolean("verified"));
    }

    private boolean isOverlay(){return materialView||professionalSettings;}

    @Override protected void renderPanel(PoseStack p,int x,int y,float partial){
        if(!isOverlay()){
            super.renderPanel(p,x,y,partial);
            renderTooltip(p,x,y);
            var schema=selectedSchema();
            if(schema!=null&&!schema.getString("problem").isEmpty()&&x>=leftPos+184&&x<leftPos+430
                    &&y>=topPos+80&&y<topPos+91)
                renderTooltip(p,Component.literal(schema.getString("problem")),x,y);
            var job=selectedJob();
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
    }

    @Override protected boolean panelClicked(double x,double y,int button){
        if(!isOverlay())return super.panelClicked(x,y,button);
        for(var child:children())if(child.mouseClicked(x,y,button))return true;
        return false;
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers){
        if(!isOverlay())return super.keyPressed(key,scan,modifiers);
        if(key==256){ materialView=false; professionalSettings=false; buttons(); }
        return true;
    }
    @Override protected boolean panelDragged(double x,double y,int button,double dx,double dy){
        return !isOverlay()&&super.panelDragged(x,y,button,dx,dy);
    }
    @Override protected boolean panelReleased(double x,double y,int button){
        return !isOverlay()&&super.panelReleased(x,y,button);
    }
}
