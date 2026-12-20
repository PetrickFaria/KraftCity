package br.com.kraftcity.military.client;

import br.com.kraftcity.military.MilitaryNetwork;
import br.com.kraftcity.client.gui.KraftButton;
import br.com.kraftcity.client.gui.KraftGui;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class CreatureBlacklistScreen extends Screen {
    private static final int WIDTH=246, HEIGHT=225, PER_PAGE=6;
    private final Screen previous;
    private final String back;
    private final Runnable requestCatalog;
    private final Consumer<String> toggle;
    private final boolean includeHostile;
    private final List<Button> rows=new ArrayList<>();
    private List<MilitaryNetwork.Entry> entries=List.of();
    private int left,top,category=2,origin,page;
    private String query="";
    private EditBox search;

    public CreatureBlacklistScreen(Screen previous,String back,Runnable requestCatalog,Consumer<String> toggle){
        this(previous,back,requestCatalog,toggle,true);
    }

    public CreatureBlacklistScreen(Screen previous,String back,Runnable requestCatalog,Consumer<String> toggle,boolean includeHostile){
        super(Component.literal(includeHostile?"Blacklist — inimigos autorizados":"Blacklist — proteção territorial"));
        this.previous=previous;
        this.back=back;
        this.requestCatalog=requestCatalog;
        this.toggle=toggle;
        this.includeHostile=includeHostile;
        category=includeHostile?2:0;
    }

    public void receive(List<MilitaryNetwork.Entry> catalog){
        entries=catalog;
        if(search!=null)showRows();
    }

    @Override protected void init(){
        left=(width-WIDTH)/2;
        top=(height-HEIGHT)/2;
        rows.clear();
        initFilters();
        requestCatalog.run();
    }

    private void initFilters(){
        clearWidgets();
        rows.clear();
        String[] categories=includeHostile?new String[]{"Pacíficos","Neutros","Hostis"}:new String[]{"Pacíficos","Neutros"};
        int tabWidth=234/categories.length;
        for(int i=0;i<categories.length;i++){
            int selected=i;
            button(8+tabWidth*i,24,tabWidth-4,(category==i?"> ":"")+categories[i],()->{
                category=selected;
                page=0;
                initFilters();
            });
        }
        button(8,46,98,"Origem: "+new String[]{"Todas","Minecraft","Mods"}[origin],()->{
            origin=(origin+1)%3;
            page=0;
            initFilters();
        });
        search=addRenderableWidget(new EditBox(font,left+112,top+46,126,18,Component.literal("Buscar criatura")));
        search.setValue(query);
        search.setResponder(value->{query=value;page=0;showRows();});
        showRows();
    }

    private Button button(int x,int y,int width,String text,Runnable action){
        return addRenderableWidget(new KraftButton(left+x,top+y,width,18,Component.literal(text),ignored->action.run()));
    }

    private String name(MilitaryNetwork.Entry entry){
        String key="entity."+entry.id().replace(':','.');
        String translated=Component.translatable(key).getString();
        return translated.equals(key)?entry.name():translated;
    }

    private void showRows(){
        rows.forEach(this::removeWidget);
        rows.clear();
        String term=query.toLowerCase(Locale.ROOT);
        var filtered=entries.stream().filter(entry->entry.category()==category
            &&(origin==0||(origin==1)==entry.id().startsWith("minecraft:"))
            &&(entry.id().toLowerCase(Locale.ROOT).contains(term)||name(entry).toLowerCase(Locale.ROOT).contains(term))).toList();
        page=Math.max(0,Math.min(page,Math.max(0,(filtered.size()-1)/PER_PAGE)));
        for(int i=0;i<PER_PAGE&&page*PER_PAGE+i<filtered.size();i++){
            var entry=filtered.get(page*PER_PAGE+i);
            var label=(entry.selected()?"[✓] ":"[ ] ")+KraftGui.fit(font,name(entry)+" — "+entry.id(),198);
            rows.add(button(8,68+21*i,230,label,()->toggle.accept(entry.id())));
        }
        rows.add(button(8,198,36,"<",()->{page--;showRows();}));
        rows.get(rows.size()-1).active=page>0;
        rows.add(button(48,198,36,">",()->{page++;showRows();}));
        rows.get(rows.size()-1).active=(page+1)*PER_PAGE<filtered.size();
        rows.add(button(108,198,130,back,this::onClose));
    }

    @Override public void tick(){if(search!=null)search.tick();}

    @Override public boolean mouseScrolled(double x,double y,double delta){
        page+=delta<0?1:-1;
        showRows();
        return true;
    }

    @Override public void render(PoseStack pose,int mouseX,int mouseY,float partial){
        renderBackground(pose);
        KraftGui.panel(pose,left,top,WIDTH,HEIGHT);
        KraftGui.header(pose,left,top,WIDTH,21);
        KraftGui.well(pose,left+6,top+66,WIDTH-12,126);
        drawCenteredString(pose,font,title,left+WIDTH/2,top+8,0xFFF6E8CC);
        super.render(pose,mouseX,mouseY,partial);
    }

    @Override public void onClose(){minecraft.setScreen(previous);}
}
