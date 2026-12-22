package br.com.kraftcity.builder.client;

import br.com.kraftcity.builder.BuilderNetwork;
import br.com.kraftcity.builder.BuilderPlanning.Status;
import br.com.kraftcity.client.gui.KraftButton;
import br.com.kraftcity.client.gui.KraftGui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import java.util.UUID;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

public final class BlueprintEditorScreen extends Screen {
    private static final int PANEL = 304;
    private static final int LABEL = 145;
    private static final int MATERIAL_SPACING = 27;
    private static final UUID NO_STATION = new UUID(0,0);
    private boolean materials;
    private Button confirm, previous, next;
    private int left, top;

    public BlueprintEditorScreen(){
        super(Component.literal("Planejar construção"));
    }

    private void send(int op,String value){
        BuilderNetwork.CHANNEL.send(new BuilderNetwork.Command(-1,NO_STATION,op,value), net.minecraftforge.network.PacketDistributor.SERVER.noArg());
    }

    private Button button(int x,int y,int w,String label,Runnable action){
        return addRenderableWidget(new KraftButton(left+x,top+y,w,18,Component.literal(label),b->action.run()));
    }

    @Override protected void init(){
        left=width/2-PANEL/2;
        top=height-149;
        if(materials){
            previous=button(8,105,35,"‹",()->page(-1));
            next=button(46,105,35,"›",()->page(1));
            button(159,105,137,"Voltar",()->{materials=false;rebuildWidgets();});
            return;
        }
        int uses=BuilderClient.preview.getIntOr("uses", 0),use=BuilderClient.preview.getIntOr("use", 0);
        if(uses>1){
            button(5,0,20,"‹",()->PaperProjectionClient.send(BuilderNetwork.PAPER_COPY,"-1")).active=use>1;
            button(279,0,20,"›",()->PaperProjectionClient.send(BuilderNetwork.PAPER_COPY,"1")).active=use<uses;
        }
        String[] labels={"X−","X+","Alt.−","Alt.+","Z−","Z+"};
        String[] values={"x-","x+","y-","y+","z-","z+"};
        for(int i=0;i<values.length;i++){
            String value=values[i];
            button(8+i*48,52,46,labels[i],()->send(110,value));
        }
        button(8,73,94,"Girar 90°",()->send(111,""));
        button(105,73,94,"Espelhar",()->send(112,""));
        button(202,73,94,"Materiais",()->{materials=true;rebuildWidgets();});
        button(8,94,94,"Observar",BuilderClient::observe);
        var visibility=button(105,94,94,BuilderClient.showProjection?"Ocultar":"Mostrar",()->{
            BuilderClient.showProjection=!BuilderClient.showProjection;
            rebuildWidgets();
        });
        visibility.active=BuilderClient.preview.contains("draft");
        button(202,94,94,"Revalidar",()->send(116,""));
        confirm=button(8,115,142,"Confirmar posição",()->send(113,""));
        button(154,115,142,"Cancelar",this::onClose);
    }

    void confirmReplacement(net.minecraft.nbt.CompoundTag warning){
        int count=warning.getIntOr("count", 0);
        var message=Component.literal(warning.contains("overlaps")?warning.getStringOr("overlaps", ""):
            count==1?"Um bloco existente poderá ser substituído durante a obra."
            :count+" blocos existentes poderão ser substituídos durante a obra.");
        var consent=warning.read("consent", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().toString();
        minecraft.gui.setScreen(new net.minecraft.client.gui.screens.ConfirmScreen(accept->{
            minecraft.gui.setScreen(this);
            send(accept?122:123,consent);
        },Component.literal("Atenção!"),message,Component.literal("Sim, confirmar"),Component.literal("Cancelar")));
    }

    private void page(int change){
        send(115,Integer.toString(BuilderClient.planning.getIntOr("page", 0)+change));
    }

    @Override public void onClose(){
        if(!BuilderClient.preview.getBooleanOr("hasPaper", false))send(114,"");
        minecraft.gui.setScreen(null);
    }

    @Override public boolean isPauseScreen(){return false;}

    @Override public void extractRenderState(GuiGraphicsExtractor pose){
        KraftGui.panel(pose,left,top,PANEL,140);
        KraftGui.header(pose,left,top,PANEL,17);
        String project=BuilderClient.preview.getStringOr("name", "");
        int uses=BuilderClient.preview.getIntOr("uses", 0);
        String heading=uses>1&&!materials?"Posicionando construção "+BuilderClient.preview.getIntOr("use", 0)+"/"+uses
            : (materials?"Materiais · ":"")+project;
        pose.centeredText(font,KraftGui.fit(font,heading,PANEL-(uses>1?55:16)),width/2,top+5,KraftGui.TEXT);
        if(materials)renderMaterials(pose);
        else renderPlacement(pose);
        super.extractRenderState(pose);
        int mouseX = pose.mouseX(), mouseY = pose.mouseY();
        if(mouseX<left+8||mouseX>=left+296)return;
        if(!materials&&mouseY>=top+39&&mouseY<top+50){
            String error=BuilderClient.planning.getStringOr("error", "");
            if(!error.isEmpty())pose.setTooltipForNextFrame(font, font.split(Component.literal(error),230),mouseX,mouseY);
        }
        if(materials&&mouseY>=top+37&&mouseY<top+92){
            var rows=BuilderClient.planning.getListOrEmpty("rows");
            int index=(mouseY-top-37)/11;
            if(index>=rows.size())return;
            var row=rows.getCompoundOrEmpty(index);
            var details=Component.translatable(row.getStringOr("item", "")).append(Component.literal("\nTotal "+row.getIntOr("total", 0)
                +" · Já presente "+row.getIntOr("satisfied", 0)+" · A colocar "+row.getIntOr("remaining", 0)
                +"\nEstoque global "+row.getIntOr("stock", 0)+" · Baús vinculados "
                +(row.getBooleanOr("sourcesKnown", false)?row.getIntOr("linked", 0):"—")+" · Déficit "+row.getIntOr("missing", 0)));
            pose.setTooltipForNextFrame(font, font.split(details,246),mouseX,mouseY);
        }
    }

    private void renderPlacement(GuiGraphicsExtractor pose){
        var preview=BuilderClient.preview;
        var report=BuilderClient.planning;
        var size=BlockPos.of(preview.getLongOr("size", 0L));
        int rotation=preview.getIntOr("rotation", 0);
        int dx=rotation%2==0?size.getX():size.getZ(),dz=rotation%2==0?size.getZ():size.getX();
        String mirror=switch(preview.getIntOr("mirror", 0)){case 1->"X";case 2->"Z";default->"—";};
        var origin=BlockPos.of(preview.getLongOr("origin", 0L));
        line(pose,dx+"×"+size.getY()+"×"+dz+" · "+preview.getIntOr("total", 0)+" blocos · "+origin.toShortString(),19,KraftGui.TEXT);
        var counts=report.getIntArray("counts").orElseGet(() -> new int[0]);
        String summary=rotation*90+"° · Espelho "+mirror;
        if(counts.length==Status.values().length){
            summary+=" · "+counts[Status.READY.ordinal()]+" livres · "+counts[Status.SATISFIED.ordinal()]+" corretos";
        }
        line(pose,summary,29,KraftGui.SECONDARY);
        String error=report.getStringOr("error", "");
        String status=report.isEmpty()?"Analisando terreno...":!error.isEmpty()?error
            :counts.length>Status.CONFLICT.ordinal()&&counts[Status.CONFLICT.ordinal()]>0
                ?"Substituição requer confirmação"
                :preview.getBooleanOr("hasPaper", false)?"Terreno válido":"Terreno válido · grave o esquema para confirmar";
        line(pose,status,39,error.isEmpty()?KraftGui.TEXT:0xFFFFAD80);
        boolean paper=preview.getBooleanOr("hasPaper", false);
        confirm.setMessage(Component.literal(paper?"Confirmar posição":"Requer esquema gravado"));
        confirm.active=paper&&preview.getBooleanOr("fixed", false)&&!preview.getBooleanOr("confirming", false)
            &&report.contains("origin")&&report.getLongOr("origin", 0L)==origin.asLong()&&error.isEmpty();
    }

    private void renderMaterials(GuiGraphicsExtractor pose){
        var report=BuilderClient.planning;
        var rows=report.getListOrEmpty("rows");
        KraftGui.well(pose,left+7,top+20,PANEL-14,80);
        pose.text(font, "Material",left+11,top+24,KraftGui.TEXT);
        String[] headings={"Total","Feito","Falta","Base","Baús","Déf."};
        for(int c=0;c<headings.length;c++)pose.centeredText(font,headings[c],left+LABEL+MATERIAL_SPACING*c,top+24,KraftGui.SECONDARY);
        for(int r=0;r<rows.size();r++){
            var row=rows.getCompoundOrEmpty(r);
            int y=top+37+r*11;
            pose.text(font, KraftGui.fit(font,Component.translatable(row.getStringOr("item", "")).getString(),117),
                left+11,y,KraftGui.TEXT);
            String[] values={row.getIntOr("total", 0)+"",row.getIntOr("satisfied", 0)+"",row.getIntOr("remaining", 0)+"",
                row.getIntOr("stock", 0)+"",row.getBooleanOr("sourcesKnown", false)?row.getIntOr("linked", 0)+"":"—",row.getIntOr("missing", 0)+""};
            for(int c=0;c<values.length;c++)pose.centeredText(font,KraftGui.fit(font,values[c],MATERIAL_SPACING-2),left+LABEL+MATERIAL_SPACING*c,y,KraftGui.TEXT);
        }
        if(report.isEmpty())line(pose,"Analisando terreno...",44,KraftGui.SECONDARY);
        else if(rows.isEmpty())line(pose,"Sem materiais compatíveis.",44,KraftGui.SECONDARY);
        int page=report.getIntOr("page", 0), pages=Math.max(1,report.getIntOr("pages", 0));
        pose.centeredText(font,(page+1)+"/"+pages,left+112,top+110,KraftGui.SECONDARY);
        previous.active=page>0;
        next.active=page+1<pages;
    }

    private void line(GuiGraphicsExtractor pose,String text,int y,int color){
        pose.text(font, KraftGui.fit(font,text,PANEL-16),left+8,top+y,color);
    }
}
