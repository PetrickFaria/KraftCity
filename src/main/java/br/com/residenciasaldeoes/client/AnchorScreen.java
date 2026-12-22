package br.com.residenciasaldeoes.client;

import br.com.kraftcity.client.gui.KraftGui;
import br.com.kraftcity.client.gui.KraftButton;
import br.com.residenciasaldeoes.data.ResidenceData;
import br.com.residenciasaldeoes.data.SkinApplicationMode;
import br.com.residenciasaldeoes.data.ResidentModelType;
import br.com.residenciasaldeoes.menu.AnchorMenu;
import br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity;
import br.com.residenciasaldeoes.network.ModNetwork;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.math.Vector3f;
import org.lwjgl.glfw.GLFW;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Objects;
import java.io.IOException;
import java.util.ArrayList;

public class AnchorScreen extends AbstractContainerScreen<AnchorMenu> {
    private static final int RESIDENT_STATUS_X=116;
    private static final int ROW_TOP=77,ROW_HEIGHT=12,VISIBLE_ROWS=5,LIST_HEIGHT=VISIBLE_ROWS*ROW_HEIGHT;
    // Skin dialog preview viewport, local to the dialog rather than to the screen.
    private static final int SKIN_PREVIEW_LEFT=154,SKIN_PREVIEW_RIGHT=213,SKIN_PREVIEW_TOP=22,SKIN_PREVIEW_BOTTOM=111;
    private static final int PREVIEW_CENTER_WIDTH=70;
    private static final int PREVIEW_CENTER_X=(SKIN_PREVIEW_LEFT+SKIN_PREVIEW_RIGHT-PREVIEW_CENTER_WIDTH)/2;
    private static final int SKIN_HINT_LEFT=8,SKIN_HINT_RIGHT=149,SKIN_HINT_TOP=112,SKIN_HINT_BOTTOM=129;
    // The preview camera is flipped 180 degrees on Z; positive model yaw reverses the previous three-quarter direction.
    private static final float SKIN_PREVIEW_DEFAULT_YAW=25.0F;
    private static final int REGISTER_BUTTON_Y=141,UNLINK_BUTTON_Y=165,PREVIEW_BUTTON_Y=189;
    private static final Map<String,Snapshot> CACHE=new HashMap<>();
    private List<ModNetwork.ResidentEntry> residents=List.of();
    private int scroll;
    private UUID selected;
    private boolean previewOn,confirmAll,renameOpen,personalizationOpen,skinOpen,modelOpen;
    private boolean draggingScrollbar;
    private double scrollbarDragStartY;
    private int scrollbarDragStart;
    private UUID residentPressCandidate;
    private boolean draggingResident;
    private int residentDropIndex=-1;
    private double residentPressX,residentPressY,residentDragX,residentDragY;
    private long residentAutoScrollNextMs;
    private Button registerButton,renameButton,unlinkResidentButton,unlinkAllButton,previewButton;
    private Button raiseHeightButton, lowerHeightButton;
    private int requestedWidth, rejectedWidth;
    private final List<Button> personalizationButtons=new ArrayList<>(),skinButtons=new ArrayList<>();
    private final List<SkinChoice> skinChoices=new ArrayList<>();
    private Button skinConfirm,skinCancel;
    private Button skinPreviewCenter, skinModeButton;
    private SkinApplicationMode pendingSkinMode=SkinApplicationMode.COMPLETE;
    private final List<Button> modelButtons=new ArrayList<>();
    private Button modelConfirm,modelCancel;
    private ResidentModelType pendingModel=ResidentModelType.VILLAGER;
    private OpacitySlider skinOpacitySlider;
    private int pendingOpacity=100;
    private boolean draggingOpacitySlider;
    private int skinScroll,skinDialogLeft,skinDialogTop;
    private float skinPreviewYaw=SKIN_PREVIEW_DEFAULT_YAW,skinPreviewPitch;
    private boolean draggingSkinPreview;
    private double skinPreviewDragX,skinPreviewDragY;
    private String pendingSkin="";
    private Villager skinPreviewVillager;
    private EditBox renameField;
    private Button renameConfirm,renameCancel;
    private int dialogLeft,dialogTop;

    private record Snapshot(List<ModNetwork.ResidentEntry> entries,boolean preview) {}
    private record SkinChoice(String id,String label,SkinFiles.SkinFile file) {}

    public AnchorScreen(AnchorMenu m,Inventory i,Component t){super(m,i,t);imageWidth=AnchorMenu.WIDTH;imageHeight=232;}
    private static String cacheKey(Identifier dimension,BlockPos pos){return dimension+"|"+pos.asLong();}

    public static void receiveResidents(Identifier dimension,BlockPos pos,List<ModNetwork.ResidentEntry> entries,boolean preview){
        List<ModNetwork.ResidentEntry> copy=List.copyOf(entries);for(var entry:copy){ResidentOpacity.set(entry.id(),entry.opacity());ResidentAppearanceModels.set(entry.id(),entry.modelType());}CACHE.put(cacheKey(dimension,pos),new Snapshot(copy,preview));
        Minecraft mc=Minecraft.getInstance();
        if(mc.level!=null&&mc.level.dimension().identifier().equals(dimension)&&mc.screen instanceof AnchorScreen s&&s.menu.getPos().equals(pos))s.applySnapshot(copy,preview);
    }
    /** Keeps the button label aligned with the same authoritative state the renderer receives. */
    public static void receivePreviewStates(List<ModNetwork.PreviewEntry> entries){
        Minecraft mc=Minecraft.getInstance();if(mc.level==null||!(mc.screen instanceof AnchorScreen s))return;
        for(var e:entries){if(mc.level.dimension().identifier().equals(e.dimension())&&s.menu.getPos().equals(e.pos())){
            s.applyPreviewState(e.permanent());String key=cacheKey(e.dimension(),e.pos());Snapshot old=CACHE.get(key);if(old!=null)CACHE.put(key,new Snapshot(old.entries(),e.permanent()));return;
        }}
    }
    private void applyPreviewState(boolean enabled){previewOn=enabled;}
    private void applySnapshot(List<ModNetwork.ResidentEntry> entries,boolean preview){
        residents=List.copyOf(entries);scroll=Math.min(scroll,Math.max(0,residents.size()-VISIBLE_ROWS));previewOn=preview;
        if(selected!=null&&residents.stream().noneMatch(v->v.id().equals(selected))){selected=null;if(renameButton!=null)renameButton.active=false;if(renameOpen)closeRename(false);if(personalizationOpen)closeCustomization();if(skinOpen)closeSkinDialog();if(modelOpen)closeModelDialog();}
        if(menu.workResident()!=null&&!skinOpen&&!modelOpen&&selected==null&&minecraft!=null
                &&entries.stream().anyMatch(entry->entry.id().equals(menu.workResident()))){
            selected=menu.workResident();
            personalizationOpen=true;
            openSkinDialog();
        }
        if(renameButton!=null)renameButton.active=selected!=null&&!renameOpen;
        if(unlinkResidentButton!=null)unlinkResidentButton.active=selected!=null&&!renameOpen;
    }
    private Button chestButton;

    @Override protected void containerTick(){
        super.containerTick();
        if(chestButton!=null)chestButton.setMessage(chestLabel());
        refreshHeightButtons();
        if (rejectedWidth != 0 && menu.getCount(minecraft.player) <= ResidenceData.capacityFor(rejectedWidth))
            rejectedWidth = 0;
    }

    private void refreshHeightButtons() {
        if (raiseHeightButton != null) raiseHeightButton.active = menu.getHeight() < ResidenceData.MAX_HEIGHT;
        if (lowerHeightButton != null) lowerHeightButton.active = menu.getHeight() > ResidenceData.MIN_HEIGHT;
    }

    public static void receiveWidthRejection(int containerId, int width) {
        if (Minecraft.getInstance().screen instanceof AnchorScreen screen
                && screen.menu.containerId == containerId && screen.requestedWidth == width) screen.rejectedWidth = width;
    }

    private Component chestLabel(){return Component.literal(menu.chestLinked()?"Desvincular Baú":"Vincular Baú");}

    private String residentName(UUID id){return residents.stream().filter(v->v.id().equals(id)).map(ModNetwork.ResidentEntry::name).findFirst().orElse("");}

    @Override protected void init(){
        super.init();titleLabelX=(imageWidth-font.width(title))/2;titleLabelY=7;inventoryLabelY=1000;
        if(menu.workResident()!=null){
            boolean reopen=skinOpen||modelOpen;
            if(reopen){skinOpen=false;modelOpen=false;selected=null;}
            if(!residents.isEmpty())applySnapshot(residents,false);
            ModNetwork.requestResidents(menu.getPos());
            return;
        }
        if(minecraft.level!=null){Snapshot s=CACHE.get(cacheKey(minecraft.level.dimension().identifier(),menu.getPos()));if(s!=null)applySnapshot(s.entries(),s.preview());}
        int x = leftPos + 9;
        for (int width = ResidenceData.MIN_SIZE; width <= ResidenceData.MAX_SIZE; width += 2) {
            int selectedWidth = width;
            addStyledButton(x, topPos+33, 35, 17, Component.literal(width+"×"+width),
                    button -> {
                        requestedWidth = selectedWidth;
                        rejectedWidth = 0;
                        ModNetwork.action(menu.getPos(), 0, selectedWidth);
                    });
            x += 37;
        }
        raiseHeightButton = addStyledButton(x+1, topPos+33, 17, 17, Component.literal("↑"),
                button -> ModNetwork.action(menu.getPos(), 15, 1));
        lowerHeightButton = addStyledButton(x+20, topPos+33, 17, 17, Component.literal("↓"),
                button -> ModNetwork.action(menu.getPos(), 15, -1));
        refreshHeightButtons();
        int actionWidth=140;
        int actionRowLeft=(imageWidth-(2*actionWidth+6))/2;
        int rightColumn=leftPos+actionRowLeft+actionWidth+6;
        registerButton=addStyledButton(leftPos+actionRowLeft,topPos+REGISTER_BUTTON_Y,actionWidth,20,Component.translatable("gui.residenciasaldeoes.register"),b->ModNetwork.action(menu.getPos(),1,0));
        renameButton=addStyledButton(rightColumn,topPos+REGISTER_BUTTON_Y,actionWidth,20,Component.translatable("gui.residenciasaldeoes.customization"),b->openCustomization());renameButton.active=selected!=null;
        unlinkResidentButton=addStyledButton(leftPos+actionRowLeft,topPos+UNLINK_BUTTON_Y,actionWidth,20,Component.literal("Desvincular Residente"),b->{if(selected!=null)ModNetwork.unlinkResident(menu.getPos(),selected);});unlinkResidentButton.active=selected!=null;
        unlinkAllButton=addStyledButton(rightColumn,topPos+UNLINK_BUTTON_Y,actionWidth,20,unlinkAllLabel(),b->{if(confirmAll){ModNetwork.unlinkAll(menu.getPos());confirmAll=false;}else confirmAll=true;b.setMessage(unlinkAllLabel());});
        previewButton=addRenderableWidget(new br.com.kraftcity.employment.client.LimitsButton(leftPos+actionRowLeft,
                topPos+PREVIEW_BUTTON_Y,actionWidth,20,menu.getPos(),br.com.kraftcity.logistics.LimitViews.System.RESIDENTIAL));
        chestButton=addStyledButton(rightColumn,topPos+PREVIEW_BUTTON_Y,actionWidth,20,chestLabel(),
            b->br.com.kraftcity.employment.client.DiscardBindingButton.select(this,menu.chestLinked(),
                "Baú da Residência",()->ModNetwork.action(menu.getPos(),13,0),()->ModNetwork.action(menu.getPos(),14,0)));
        // Pull an authoritative snapshot when a screen opens; the client cache is
        // only a fast initial display and may belong to an earlier menu session.
        ModNetwork.requestResidents(menu.getPos());
    }
    private Button addStyledButton(int x,int y,int width,int height,Component message,Button.OnPress action){
        Button button=new KraftButton(x,y,width,height,message,action);addRenderableWidget(button);return button;
    }
    private Component unlinkAllLabel(){return Component.literal(confirmAll?"Confirmar Todos?":"Desvincular Todos");}

    private void openCustomization(){
        if(menu.workResident()!=null||selected==null||personalizationOpen||renameOpen||skinOpen)return;
        personalizationOpen=true;dialogLeft=leftPos+(imageWidth-180)/2;dialogTop=topPos+(imageHeight-112)/2;
        registerButton.active=false;renameButton.active=false;unlinkResidentButton.active=false;unlinkAllButton.active=false;previewButton.active=false;chestButton.active=false;
        Component[] labels={Component.translatable("gui.residenciasaldeoes.rename"),Component.translatable("gui.residenciasaldeoes.change_skin"),Component.translatable("gui.residenciasaldeoes.back")};
        for(int i=0;i<labels.length;i++){
            final int option=i;
            personalizationButtons.add(addStyledButton(dialogLeft+12,dialogTop+27+i*25,156,20,labels[i],b->{
                if(option==0){closeCustomization();openRename();}
                else if(option==1)openSkinDialog();
                else closeCustomization();
            }));
        }
    }
    private void closeCustomization(){
        if(!personalizationOpen)return;
        for(Button b:personalizationButtons)removeWidget(b);personalizationButtons.clear();personalizationOpen=false;
        setMainButtonsActive(true);
    }
    private void setMainButtonsActive(boolean active){
        if(registerButton!=null)registerButton.active=active;
        if(renameButton!=null)renameButton.active=active&&selected!=null;
        if(unlinkResidentButton!=null)unlinkResidentButton.active=active&&selected!=null;
        if(unlinkAllButton!=null)unlinkAllButton.active=active;
        if(previewButton!=null)previewButton.active=active;
        if(chestButton!=null)chestButton.active=active;
    }
    private void openSkinDialog(){
        if(selected==null||!personalizationOpen)return;
        closeCustomization();skinOpen=true;draggingSkinPreview=false;draggingOpacitySlider=false;skinScroll=0;skinChoices.clear();skinChoices.add(new SkinChoice("",Component.translatable("gui.residenciasaldeoes.original_skin").getString(),null));
        ModNetwork.ResidentEntry selectedResident=residents.stream().filter(r->r.id().equals(selected)).findFirst().orElse(null);
        String current=selectedResident==null?"":selectedResident.skinKey();
        pendingSkinMode=selectedResident==null?SkinApplicationMode.COMPLETE:selectedResident.skinMode();
        pendingSkin=current;pendingOpacity=selectedResident==null?100:selectedResident.opacity();
        pendingModel=selectedResident==null?ResidentModelType.VILLAGER:selectedResident.modelType();
        resetSkinPreviewView();
        if(!current.isEmpty())ModNetwork.requestSkin(menu.getPos(),selected);
        for(SkinFiles.SkinFile file:SkinFiles.list())skinChoices.add(new SkinChoice(file.id(),file.label(),file));
        if(!current.isEmpty()&&skinChoices.stream().noneMatch(o->o.id().equals(current)))skinChoices.add(new SkinChoice(current,Component.translatable("gui.residenciasaldeoes.current_skin",current).getString(),null));
        skinDialogLeft=leftPos+(imageWidth-220)/2;skinDialogTop=topPos+(imageHeight-190)/2;
        skinPreviewVillager=minecraft.level==null?null:net.minecraft.world.entity.EntityTypes.VILLAGER.create(minecraft.level);
        if(skinPreviewVillager!=null)ResidentAppearanceModels.set(skinPreviewVillager.getUUID(),pendingModel);
        updateSkinPreview();
        setMainButtonsActive(false);
        rebuildSkinButtons();
        skinModeButton=addStyledButton(skinDialogLeft+153,skinDialogTop+5,60,14,skinModeLabel(),button->{
            pendingSkinMode=pendingSkinMode==SkinApplicationMode.COMPLETE?SkinApplicationMode.PARTIAL:SkinApplicationMode.COMPLETE;
            button.setMessage(skinModeLabel());
            updateSkinPreview();
        });
        skinOpacitySlider=new OpacitySlider(skinDialogLeft+25,skinDialogTop+134);
        if(skinPreviewVillager!=null)ResidentOpacity.set(skinPreviewVillager.getUUID(),pendingOpacity);
        skinConfirm=addStyledButton(skinDialogLeft+16,skinDialogTop+164,86,20,Component.literal("Confirmar"),b->confirmSkin());
        skinCancel=addStyledButton(skinDialogLeft+118,skinDialogTop+164,86,20,Component.literal("Cancelar"),b->closeSkinDialog());
        addPreviewCenterButton();
    }
    private Component skinModeLabel(){return Component.literal(pendingSkinMode==SkinApplicationMode.COMPLETE?"Completa":"Parcial");}
    private void removeSkinModeButton(){if(skinModeButton!=null)removeWidget(skinModeButton);skinModeButton=null;}
    private void resetSkinPreviewView(){skinPreviewYaw=SKIN_PREVIEW_DEFAULT_YAW;skinPreviewPitch=0.0F;}
    private void rebuildSkinButtons(){
        for(Button b:skinButtons)removeWidget(b);skinButtons.clear();
        int visible=Math.min(5,Math.max(0,skinChoices.size()-skinScroll));
        for(int row=0;row<visible;row++){
            SkinChoice option=skinChoices.get(skinScroll+row);
            String marker=option.id().equals(pendingSkin)?"› ":"  ";
            Button b=addStyledButton(skinDialogLeft+10,skinDialogTop+25+row*17,136,16,Component.literal(marker+font.plainSubstrByWidth(option.label(),116)),w->{pendingSkin=option.id();updateSkinPreview();rebuildSkinButtons();});
            skinButtons.add(b);
        }
    }
    private void updateSkinPreview(){
        if(skinPreviewVillager==null)return;
        ResidentOpacity.set(skinPreviewVillager.getUUID(),pendingOpacity);
        if(pendingSkin.isEmpty()){VillagerSkinTextures.clear(skinPreviewVillager.getUUID());return;}
        SkinChoice option=skinChoices.stream().filter(o->o.id().equals(pendingSkin)).findFirst().orElse(null);
        try{byte[] png=option!=null&&option.file()!=null?SkinFiles.read(option.file()):VillagerSkinTextures.getPng(selected);if(png!=null)VillagerSkinTextures.receive(skinPreviewVillager.getUUID(),pendingSkin,png,pendingSkinMode);}catch(IOException ignored){}
    }
    private void confirmSkin(){
        if(!skinOpen||selected==null)return;
        ModNetwork.ResidentEntry selectedResident=residents.stream().filter(r->r.id().equals(selected)).findFirst().orElse(null);
        String current=selectedResident==null?"":selectedResident.skinKey();
        if(pendingSkin.isEmpty())ModNetwork.assignSkin(menu.getPos(),selected,"",new byte[0],SkinApplicationMode.COMPLETE);
        else if(!pendingSkin.isEmpty()&&!pendingSkin.equals(current)){
            SkinChoice choice=skinChoices.stream().filter(o->o.id().equals(pendingSkin)).findFirst().orElse(null);
            if(choice==null||choice.file()==null)return;
            try{ModNetwork.assignSkin(menu.getPos(),selected,choice.id(),SkinFiles.read(choice.file()),pendingSkinMode);}catch(IOException ignored){return;}
        }else if(!pendingSkin.isEmpty()){
            ModNetwork.assignSkin(menu.getPos(),selected,pendingSkin,new byte[0],pendingSkinMode);
        }
        if(selectedResident==null||selectedResident.opacity()!=pendingOpacity){
            // Keep this client's renderer current while the authoritative save/sync packet is in flight.
            ResidentOpacity.set(selected,pendingOpacity);
            ModNetwork.setResidentOpacity(menu.getPos(),selected,pendingOpacity);
        }
        transitionToModelDialog();
    }
    /** The model picker is the second step after skin and opacity have been saved. */
    private void transitionToModelDialog(){
        removeSkinModeButton();
        for(Button b:skinButtons)removeWidget(b);skinButtons.clear();
        if(skinConfirm!=null)removeWidget(skinConfirm);if(skinCancel!=null)removeWidget(skinCancel);if(skinPreviewCenter!=null)removeWidget(skinPreviewCenter);
        skinConfirm=null;skinCancel=null;skinPreviewCenter=null;skinOpacitySlider=null;skinOpen=false;draggingOpacitySlider=false;draggingSkinPreview=false;
        openModelDialog();
    }
    private void openModelDialog(){
        if(selected==null)return;
        ModNetwork.ResidentEntry entry=residents.stream().filter(r->r.id().equals(selected)).findFirst().orElse(null);
        pendingModel=entry==null?ResidentModelType.VILLAGER:entry.modelType();
        modelOpen=true;draggingSkinPreview=false;
        if(skinPreviewVillager!=null)ResidentAppearanceModels.set(skinPreviewVillager.getUUID(),pendingModel);
        modelButtons.add(addStyledButton(skinDialogLeft+8,skinDialogTop+31,138,20,Component.literal(modelLabel(ResidentModelType.VILLAGER)),b->{pendingModel=ResidentModelType.VILLAGER;updateModelPreview();refreshModelButtons();}));
        modelButtons.add(addStyledButton(skinDialogLeft+8,skinDialogTop+55,138,20,Component.literal(modelLabel(ResidentModelType.STEVE)),b->{pendingModel=ResidentModelType.STEVE;updateModelPreview();refreshModelButtons();}));
        modelConfirm=addStyledButton(skinDialogLeft+16,skinDialogTop+164,86,20,Component.literal("Confirmar"),b->confirmModel());
        modelCancel=addStyledButton(skinDialogLeft+118,skinDialogTop+164,86,20,Component.literal("Cancelar"),b->closeModelDialog());
        addPreviewCenterButton();
        refreshModelButtons();setMainButtonsActive(false);
    }
    private String modelLabel(ResidentModelType type){return (pendingModel==type?"› ":"  ")+(type==ResidentModelType.VILLAGER?"Aldeão tradicional":"Modelo Steve");}
    private void addPreviewCenterButton(){
        skinPreviewCenter=addStyledButton(skinDialogLeft+PREVIEW_CENTER_X,skinDialogTop+112,PREVIEW_CENTER_WIDTH,14,
            Component.literal("Centralizar"),b->resetSkinPreviewView());
    }
    private void refreshModelButtons(){for(int i=0;i<modelButtons.size();i++)modelButtons.get(i).setMessage(Component.literal(modelLabel(i==0?ResidentModelType.VILLAGER:ResidentModelType.STEVE)));}
    private void updateModelPreview(){if(skinPreviewVillager!=null)ResidentAppearanceModels.set(skinPreviewVillager.getUUID(),pendingModel);}
    private void confirmModel(){
        if(!modelOpen||selected==null)return;
        ModNetwork.ResidentEntry entry=residents.stream().filter(r->r.id().equals(selected)).findFirst().orElse(null);
        if(entry==null||entry.modelType()!=pendingModel)ModNetwork.setResidentModel(menu.getPos(),selected,pendingModel);
        List<ModNetwork.ResidentEntry> next=residents.stream().map(e->e.id().equals(selected)?new ModNetwork.ResidentEntry(e.id(),e.name(),e.bed(),e.work(),e.chest(),e.food(),e.skinKey(),e.skinMode(),e.opacity(),pendingModel,e.hunger(),e.profession()):e).toList();
        if(minecraft.level!=null)receiveResidents(minecraft.level.dimension().identifier(),menu.getPos(),next,previewOn);
        closeModelDialog();
    }
    private void closeModelDialog(){
        if(menu.workResident()!=null&&minecraft.gameMode!=null)
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId,0);
        if(!modelOpen)return;
        for(Button b:modelButtons)removeWidget(b);modelButtons.clear();
        if(modelConfirm!=null)removeWidget(modelConfirm);if(modelCancel!=null)removeWidget(modelCancel);if(skinPreviewCenter!=null)removeWidget(skinPreviewCenter);
        modelConfirm=null;modelCancel=null;skinPreviewCenter=null;modelOpen=false;draggingSkinPreview=false;
        if(skinPreviewVillager!=null){VillagerSkinTextures.clear(skinPreviewVillager.getUUID());ResidentOpacity.clear(skinPreviewVillager.getUUID());ResidentAppearanceModels.clear(skinPreviewVillager.getUUID());}
        skinPreviewVillager=null;setMainButtonsActive(true);openCustomization();
    }
    private void closeSkinDialog(){
        if(menu.workResident()!=null&&minecraft.gameMode!=null)
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId,0);
        if(!skinOpen)return;
        removeSkinModeButton();
        for(Button b:skinButtons)removeWidget(b);skinButtons.clear();
        if(skinConfirm!=null)removeWidget(skinConfirm);if(skinCancel!=null)removeWidget(skinCancel);if(skinPreviewCenter!=null)removeWidget(skinPreviewCenter);skinConfirm=null;skinCancel=null;skinPreviewCenter=null;skinOpacitySlider=null;
        skinOpen=false;draggingSkinPreview=false;draggingOpacitySlider=false;if(skinPreviewVillager!=null){VillagerSkinTextures.clear(skinPreviewVillager.getUUID());ResidentOpacity.clear(skinPreviewVillager.getUUID());ResidentAppearanceModels.clear(skinPreviewVillager.getUUID());}skinPreviewVillager=null;setMainButtonsActive(true);openCustomization();
    }
    public static void skinReceived(UUID resident){Minecraft mc=Minecraft.getInstance();if(mc.screen instanceof AnchorScreen screen)screen.refreshPreviewSkin(resident);}
    private void refreshPreviewSkin(UUID resident){if(!skinOpen||skinPreviewVillager==null||!resident.equals(selected)||!Objects.equals(pendingSkin,residents.stream().filter(r->r.id().equals(resident)).map(ModNetwork.ResidentEntry::skinKey).findFirst().orElse("")))return;byte[] bytes=VillagerSkinTextures.getPng(resident);if(bytes!=null)VillagerSkinTextures.receive(skinPreviewVillager.getUUID(),pendingSkin,bytes,pendingSkinMode);}

    private void openRename(){
        if(selected==null||renameOpen)return;
        renameOpen=true;dialogLeft=leftPos+(imageWidth-196)/2;dialogTop=topPos+(imageHeight-82)/2;
        renameField=new EditBox(font,dialogLeft+14,dialogTop+25,168,18,Component.translatable("gui.residenciasaldeoes.rename_hint"));renameField.setMaxLength(64);renameField.setValue(residentName(selected));addRenderableWidget(renameField);
        renameConfirm=addStyledButton(dialogLeft+14,dialogTop+53,80,20,Component.literal("Confirmar"),b->confirmRename());
        renameCancel=addStyledButton(dialogLeft+102,dialogTop+53,80,20,Component.literal("Cancelar"),b->closeRename(false));
        registerButton.active=false;renameButton.active=false;unlinkResidentButton.active=false;unlinkAllButton.active=false;previewButton.active=false;chestButton.active=false;
        setFocused(renameField);renameField.setFocus(true);
    }
    private void confirmRename(){
        if(!renameOpen||selected==null||renameField==null)return;
        String newName=renameField.getValue().trim();
        if(newName.isEmpty())return;
        ModNetwork.renameResident(menu.getPos(),selected,newName);
        List<ModNetwork.ResidentEntry> next=residents.stream().map(e->e.id().equals(selected)?new ModNetwork.ResidentEntry(e.id(),newName,e.bed(),e.work(),e.chest(),e.food(),e.skinKey(),e.skinMode(),e.opacity(),e.modelType(),e.hunger(),e.profession()):e).toList();
        if(minecraft.level!=null)receiveResidents(minecraft.level.dimension().identifier(),menu.getPos(),next,previewOn);
        closeRename(true);
    }
    private void closeRename(boolean saved){
        if(!renameOpen)return;
        setFocused(null);
        if(renameField!=null)removeWidget(renameField);if(renameConfirm!=null)removeWidget(renameConfirm);if(renameCancel!=null)removeWidget(renameCancel);
        renameField=null;renameConfirm=null;renameCancel=null;renameOpen=false;
        setMainButtonsActive(true);
    }

    @Override protected void renderLabels(PoseStack p,int mouseX,int mouseY){
        if(!skinOpen)drawCenteredString(p,font,title,imageWidth/2,titleLabelY,KraftGui.TEXT);
    }

    @Override protected void renderBg(PoseStack p,float q,int x,int y){
        KraftGui.panel(p,leftPos,topPos,imageWidth,imageHeight);
        KraftGui.header(p,leftPos,topPos,imageWidth,18);
        KraftGui.well(p,leftPos+7,topPos+74,imageWidth-14,LIST_HEIGHT+5);
        int slotLeft=(imageWidth-(ResidentialAnchorBlockEntity.OUTPUT_SLOTS*18+(ResidentialAnchorBlockEntity.OUTPUT_SLOTS-1)*3))/2;
        for(int slot=0;slot<ResidentialAnchorBlockEntity.OUTPUT_SLOTS;slot++){
            int sx=leftPos+slotLeft+slot*21,sy=topPos+210;
            KraftGui.slot(p,sx+1,sy+1);
        }
    }
    @Override public void render(PoseStack p,int x,int y,float q){
        renderBackground(p);
        if(skinOpen){
            // A skin selection modal is a separate visual layer: don't render the
            // container slots, labels, widgets, or item tooltips underneath it.
            fill(p,leftPos+3,topPos+3,leftPos+imageWidth-3,topPos+imageHeight-3,0xFF30251C);
            renderSkinDialog(p,x,y,q);
            return;
        }
        if(modelOpen){
            fill(p,leftPos+3,topPos+3,leftPos+imageWidth-3,topPos+imageHeight-3,0xFF30251C);
            renderModelDialog(p,x,y,q);
            return;
        }
        super.render(p,x,y,q);
        if(!skinOpen){
            int size = menu.getSize(minecraft.player);
            font.draw(p,Component.translatable("gui.residenciasaldeoes.current",size,size,menu.getHeight()),leftPos+8,topPos+19,0xFFF2E5C9);
            font.draw(p,Component.translatable("gui.residenciasaldeoes.occupancy",menu.getCount(minecraft.player),ResidenceData.capacityFor(size)),leftPos+8,topPos+54,0xFFE4D7BD);
            if (rejectedWidth != 0) {
                var message = Component.translatable("message.residenciasaldeoes.size_blocked",
                        rejectedWidth, rejectedWidth, ResidenceData.capacityFor(rejectedWidth));
                font.draw(p, message, leftPos + imageWidth - 8 - font.width(message), topPos + 54, 0xFFFFA58E);
            }
            font.draw(p,Component.translatable("gui.residenciasaldeoes.residents"),leftPos+8,topPos+64,0xFFFFEBCB);
            for (var resident : residents) {
                if (!resident.id().equals(selected)) continue;
                var hunger = Component.translatable("gui.residenciasaldeoes.hunger", resident.hunger());
                font.draw(p,hunger,leftPos+imageWidth-9-font.width(hunger),topPos+64,
                        resident.hunger()<=1?0xFFE96A5C:0xFFF2E5C9);
                break;
            }
            enableResidentClip();
            if(residents.isEmpty())font.draw(p,Component.translatable("gui.residenciasaldeoes.no_residents"),leftPos+12,topPos+82,0xFFD3C8AF);
            for(int i=scroll;i<Math.min(residents.size(),scroll+VISIBLE_ROWS);i++){
                int yy=topPos+ROW_TOP+(i-scroll)*ROW_HEIGHT+2;var e=residents.get(i);
                if(e.id().equals(selected)){fill(p,leftPos+7,yy-2,listClipRight(),yy+10,0xFF9A8058);fill(p,leftPos+8,yy-1,listClipRight()-1,yy+9,0xFF4A3B2C);}
                if(draggingResident&&e.id().equals(residentPressCandidate))fill(p,leftPos+7,yy-2,listClipRight(),yy+10,0xFF68533A);
                if(draggingResident&&i==residentDropIndex)fill(p,leftPos+7,yy-2,listClipRight(),yy-1,0xFF70C982);
                int sx=leftPos+RESIDENT_STATUS_X;
                font.draw(p,KraftGui.fit(font,residentWithJob(e),sx-leftPos-14),leftPos+10,yy,
                        e.id().equals(selected)?0xFFFFE7BF:0xFFF2EEE4);
                sx=drawStatus(p,"Cama",e.bed(),sx,yy);sx=drawSeparator(p,sx,yy);
                sx=drawStatus(p,"Trab.",e.work(),sx,yy);sx=drawSeparator(p,sx,yy);
                sx=drawStatus(p,"Baú",e.chest(),sx,yy);sx=drawSeparator(p,sx,yy);
                drawStatus(p,"Com.",br.com.residenciasaldeoes.ResidentHunger.showsFed(e.hunger()),sx,yy);
                drawHunger(p,hungerLeft(),yy-1,e.hunger());
            }
            if(draggingResident&&residentDropIndex==Math.min(residents.size()-1,scroll+VISIBLE_ROWS-1)&&residentDropIndex>=scroll){
                int yy=topPos+ROW_TOP+LIST_HEIGHT-1;fill(p,leftPos+7,yy,listClipRight(),yy+1,0xFF70C982);
            }
            RenderSystem.disableScissor();
            if(hasScrollbar())renderScrollbar(p);
        }
        if(renameOpen)renderRenameDialog(p,x,y,q);
        if(personalizationOpen)renderCustomizationDialog(p,x,y,q);
        renderTooltip(p,x,y);
        if(!renameOpen&&!personalizationOpen&&!draggingResident&&insideResidentList(x,y)){
            int index=scroll+(y-residentListTop())/ROW_HEIGHT;
            if(index<residents.size()){
                var resident=residents.get(index);
                if(x<leftPos+RESIDENT_STATUS_X)renderTooltip(p,Component.literal(residentWithJob(resident)),x,y);
                if(x>=hungerLeft())renderTooltip(p,Component.translatable("gui.residenciasaldeoes.hunger",resident.hunger()),x,y);
            }
        }
    }

    private static String residentWithJob(ModNetwork.ResidentEntry resident){
        var profession=resident.profession().isEmpty()
                ?Component.translatable("gui.residenciasaldeoes.unemployed").getString():resident.profession();
        return resident.name()+" ("+profession+")";
    }

    private int hungerLeft(){return listClipRight()-44;}

    private void drawHunger(PoseStack pose,int x,int y,int hunger){
        RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0,GUI_ICONS_LOCATION);
        RenderSystem.setShaderColor(1,1,1,1);
        RenderSystem.enableBlend();
        pose.pushPose();
        pose.translate(x,y+1,0);
        pose.scale(0.625F,0.625F,1F);
        // The vanilla food bar fills from the right.
        int lastIcon=br.com.residenciasaldeoes.ResidentHunger.MAX/2-1;
        for(int index=lastIcon;index>=0;index--){
            int icon=(lastIcon-index)*8;
            blit(pose,icon,0,16,27,9,9);
            int points=hunger-2*index;
            if(points>0)blit(pose,icon,0,points>=2?52:61,27,9,9);
        }
        pose.popPose();
        RenderSystem.disableBlend();
    }

    private int drawStatus(PoseStack p,String label,boolean ready,int x,int y){font.draw(p,Component.literal(label),x,y,0xFFE5DFD2);x+=font.width(label)+1;font.draw(p,Component.literal(ready?"✓":"×"),x,y,ready?0xFF59D982:0xFFE96A5C);return x+font.width(ready?"✓":"×")+2;}
    private int drawSeparator(PoseStack p,int x,int y){font.draw(p,Component.literal("|"),x,y,0xFFAA9878);return x+font.width("|")+2;}
    private boolean hasScrollbar(){return residents.size()>VISIBLE_ROWS;}
    private int scrollbarX(){return leftPos+imageWidth-11;}
    private int listClipRight(){return hasScrollbar()?scrollbarX()-2:leftPos+imageWidth-7;}
    private int residentListTop(){return topPos+ROW_TOP;}
    private boolean insideResidentList(double x,double y){return x>=leftPos+7&&x<listClipRight()&&y>=residentListTop()&&y<residentListTop()+LIST_HEIGHT;}
    private int residentIndexAt(double y){if(residents.isEmpty())return -1;int slot=(int)Math.floor((y-residentListTop())/ROW_HEIGHT);return Math.max(0,Math.min(residents.size()-1,scroll+slot));}
    private void updateResidentDropTarget(double x,double y){
        residentDragX=x;residentDragY=y;
        if(!insideResidentList(x,y)){residentDropIndex=-1;return;}
        long now=System.currentTimeMillis();int max=Math.max(0,residents.size()-VISIBLE_ROWS);
        if(residents.size()>VISIBLE_ROWS&&now>=residentAutoScrollNextMs){
            if(y<residentListTop()+ROW_HEIGHT/2.0&&scroll>0){scroll--;residentAutoScrollNextMs=now+140;}
            else if(y>=residentListTop()+LIST_HEIGHT-ROW_HEIGHT/2.0&&scroll<max){scroll++;residentAutoScrollNextMs=now+140;}
        }
        residentDropIndex=residentIndexAt(y);
    }
    private void reorderResidentsLocally(UUID id,int destination){
        int from=-1;List<ModNetwork.ResidentEntry> order=new ArrayList<>(residents);
        for(int i=0;i<order.size();i++)if(order.get(i).id().equals(id)){from=i;break;}
        if(from<0||order.isEmpty())return;int to=Math.max(0,Math.min(order.size()-1,destination));
        if(from==to)return;ModNetwork.ResidentEntry entry=order.remove(from);order.add(to,entry);residents=List.copyOf(order);
    }
    private int scrollbarThumbHeight(){return Math.max(12,LIST_HEIGHT*VISIBLE_ROWS/residents.size());}
    private int scrollbarThumbTop(){int max= Math.max(1,residents.size()-VISIBLE_ROWS);return topPos+ROW_TOP+(LIST_HEIGHT-scrollbarThumbHeight())*scroll/max;}
    private void enableResidentClip(){double scale=minecraft.getWindow().getGuiScale();int x=(int)Math.floor((leftPos+7)*scale),right=(int)Math.ceil(listClipRight()*scale);int top=(int)Math.floor((topPos+ROW_TOP)*scale),bottom=(int)Math.ceil((topPos+ROW_TOP+LIST_HEIGHT)*scale);RenderSystem.enableScissor(x,minecraft.getWindow().getHeight()-bottom,right-x,bottom-top);}
    private void renderScrollbar(PoseStack p){int x=scrollbarX(),y=topPos+ROW_TOP;fill(p,x,y,x+5,y+LIST_HEIGHT,0xFF29231D);fill(p,x+1,y,x+4,y+LIST_HEIGHT,0xFF493B2B);int thumbTop=scrollbarThumbTop(),thumbBottom=thumbTop+scrollbarThumbHeight();fill(p,x,thumbTop,x+5,thumbBottom,0xFF896B46);fill(p,x+1,thumbTop+1,x+4,thumbBottom-1,0xFF62492F);}
    private void setScrollFromPointer(double y){int trackTop=topPos+ROW_TOP,travel=LIST_HEIGHT-scrollbarThumbHeight(),max=residents.size()-VISIBLE_ROWS;if(travel<=0||max<=0){scroll=0;return;}double thumbOffset=Math.max(0,Math.min(travel,y-trackTop-scrollbarThumbHeight()/2.0));scroll=(int)Math.round(thumbOffset*max/travel);}
    private void renderRenameDialog(PoseStack p,int x,int y,float q){
        fill(p,leftPos+3,topPos+3,leftPos+imageWidth-3,topPos+imageHeight-3,0x99000000);
        KraftGui.panel(p,dialogLeft,dialogTop,196,82);
        KraftGui.header(p,dialogLeft,dialogTop,196,23);
        font.draw(p,Component.literal("Renomear: "+font.plainSubstrByWidth(residentName(selected),110)),dialogLeft+10,dialogTop+9,0xFFFFEBCB);
        if(renameField!=null)renameField.render(p,x,y,q);if(renameConfirm!=null)renameConfirm.render(p,x,y,q);if(renameCancel!=null)renameCancel.render(p,x,y,q);
    }
    private void renderCustomizationDialog(PoseStack p,int x,int y,float q){
        fill(p,leftPos+3,topPos+3,leftPos+imageWidth-3,topPos+imageHeight-3,0x99000000);
        KraftGui.panel(p,dialogLeft,dialogTop,180,112);
        KraftGui.header(p,dialogLeft,dialogTop,180,23);
        Component heading=Component.translatable("gui.residenciasaldeoes.personalization_title");font.draw(p,heading,dialogLeft+(180-font.width(heading))/2,dialogTop+10,0xFFFFEBCB);
        for(Button b:personalizationButtons)b.render(p,x,y,q);
    }
    private void renderSkinDialog(PoseStack p,int x,int y,float q){
        fill(p,leftPos+3,topPos+3,leftPos+imageWidth-3,topPos+imageHeight-3,0x99000000);
        KraftGui.panel(p,skinDialogLeft,skinDialogTop,220,190);
        KraftGui.header(p,skinDialogLeft,skinDialogTop,220,21);
        Component heading=Component.translatable("gui.residenciasaldeoes.skin_title");font.draw(p,heading,skinDialogLeft+8,skinDialogTop+9,0xFFFFEBCB);
        KraftGui.well(p,skinDialogLeft+7,skinDialogTop+22,145,89);
        for(Button b:skinButtons)b.render(p,x,y,q);
        if(skinModeButton!=null)skinModeButton.render(p,x,y,q);
        if(skinChoices.isEmpty())font.draw(p,Component.translatable("gui.residenciasaldeoes.no_skins"),skinDialogLeft+12,skinDialogTop+32,0xFFD3C8AF);
        if(skinChoices.size()>5)renderSkinScrollbar(p);
        if(skinPreviewVillager!=null)renderSkinPreview(p);
        if(skinOpacitySlider!=null)skinOpacitySlider.render(p,x,y,q);
        if(skinPreviewCenter!=null)skinPreviewCenter.render(p,x,y,q);
        if(skinConfirm!=null)skinConfirm.render(p,x,y,q);if(skinCancel!=null)skinCancel.render(p,x,y,q);
        renderSkinFolderHint(p);
    }
    private void renderModelDialog(PoseStack p,int x,int y,float q){
        fill(p,leftPos+3,topPos+3,leftPos+imageWidth-3,topPos+imageHeight-3,0x99000000);
        KraftGui.panel(p,skinDialogLeft,skinDialogTop,220,190);
        KraftGui.header(p,skinDialogLeft,skinDialogTop,220,21);
        Component heading=Component.literal("Modelo do aldeão");font.draw(p,heading,skinDialogLeft+(220-font.width(heading))/2,skinDialogTop+9,0xFFFFEBCB);
        for(Button b:modelButtons)b.render(p,x,y,q);
        String warning=pendingModel==ResidentModelType.STEVE
                ?(pendingSkin.isEmpty()?"A skin original usa UV de aldeão.":"Para Steve, use skin com UV humanoide.")
                :"Modelo original: geometria e animações atuais.";
        List<net.minecraft.util.FormattedCharSequence> lines=font.split(Component.literal(warning),140);
        for(int i=0;i<Math.min(2,lines.size());i++)font.draw(p,lines.get(i),skinDialogLeft+8,skinDialogTop+88+i*9,0xFFD3C8AF);
        if(skinPreviewVillager!=null)renderSkinPreview(p);
        if(skinPreviewCenter!=null)skinPreviewCenter.render(p,x,y,q);
        if(modelConfirm!=null)modelConfirm.render(p,x,y,q);if(modelCancel!=null)modelCancel.render(p,x,y,q);
    }
    private void renderSkinPreview(PoseStack poses){
        int x1=skinDialogLeft+SKIN_PREVIEW_LEFT,x2=skinDialogLeft+SKIN_PREVIEW_RIGHT;
        int y1=skinDialogTop+SKIN_PREVIEW_TOP,y2=skinDialogTop+SKIN_PREVIEW_BOTTOM;
        KraftGui.well(poses,x1,y1,x2-x1,y2-y1);
        double guiScale=minecraft.getWindow().getGuiScale();
        int sx=(int)Math.floor(x1*guiScale),ex=(int)Math.ceil(x2*guiScale);
        int sy=(int)Math.floor(y1*guiScale),ey=(int)Math.ceil(y2*guiScale);
        int viewportWidth=x2-x1,viewportHeight=y2-y1;
        float modelHeight=Math.max(1.0F,skinPreviewVillager.getBbHeight());
        float modelWidth=Math.max(0.8F,skinPreviewVillager.getBbWidth()*1.35F);
        int baseScale=Math.max(1,(int)Math.floor(Math.min(35.0F,Math.min((viewportWidth-8.0F)/modelWidth,(viewportHeight-12.0F)/modelHeight))));
        int scale=baseScale; // Fixed for the full drag; the scissor clips extreme views without resizing the model.
        int centerX=x1+viewportWidth/2;
        int centerY=y1+viewportHeight/2;
        RenderSystem.enableScissor(sx,minecraft.getWindow().getHeight()-ey,ex-sx,ey-sy);
        try{renderRotatingPreview(poses,centerX,centerY,scale,modelHeight);}finally{RenderSystem.disableScissor();}
    }
    private void renderSkinFolderHint(PoseStack p){
        int x=skinDialogLeft+SKIN_HINT_LEFT,y=skinDialogTop+SKIN_HINT_TOP;
        int clipRight=skinDialogLeft+SKIN_HINT_RIGHT,clipBottom=skinDialogTop+SKIN_HINT_BOTTOM;
        double guiScale=minecraft.getWindow().getGuiScale();
        int sx=(int)Math.floor(x*guiScale),ex=(int)Math.ceil(clipRight*guiScale);
        int sy=(int)Math.floor(y*guiScale),ey=(int)Math.ceil(clipBottom*guiScale);
        RenderSystem.enableScissor(sx,minecraft.getWindow().getHeight()-ey,ex-sx,ey-sy);
        List<net.minecraft.util.FormattedCharSequence> lines=font.split(Component.translatable("gui.residenciasaldeoes.skin_folder_hint"),SKIN_HINT_RIGHT-SKIN_HINT_LEFT-2);
        for(int i=0;i<Math.min(2,lines.size());i++)font.draw(p,lines.get(i),x,skinDialogTop+SKIN_HINT_TOP+i*8,0xFFD3C8AF);
        RenderSystem.disableScissor();
    }
    private void renderRotatingPreview(PoseStack poses,int x,int y,int scale,float modelHeight){
        Lighting.setupForEntityInInventory();var dispatcher=minecraft.getEntityRenderDispatcher();poses.pushPose();poses.translate(x,y,1050.0D);poses.scale(1.0F,1.0F,-1.0F);poses.translate(0.0D,0.0D,1000.0D);poses.scale(scale,scale,scale);
        var camera=Vector3f.ZP.rotationDegrees(180.0F);poses.mulPose(camera);dispatcher.overrideCameraOrientation(camera);dispatcher.setRenderShadow(false);
        // The mesh center is about 0.43 entity-heights above the renderer origin.
        // Translate that center to the pivot, then apply both rotations around it.
        poses.mulPose(Vector3f.YP.rotationDegrees(skinPreviewYaw));
        poses.mulPose(Vector3f.XP.rotationDegrees(skinPreviewPitch));
        poses.translate(0.0D,-modelHeight*0.43D,0.0D);
        // Vanilla inventory previews use a 180-degree entity yaw to face the viewer.
        // The additional yaw and pitch above are screen-only transforms on this preview entity.
        skinPreviewVillager.setYRot(180);skinPreviewVillager.yBodyRot=180;skinPreviewVillager.yBodyRotO=180;skinPreviewVillager.yHeadRot=180;skinPreviewVillager.yHeadRotO=180;
            var bufferSource=minecraft.renderBuffers().bufferSource();
        try{
            // Use translucent passes and scale every model vertex. This covers the
            // original villager texture as well as custom skins and accessory layers.
            ResidentOpacity.beginPreviewRender(skinPreviewVillager);
            OpacityPreviewBuffers previewBuffers=new OpacityPreviewBuffers(bufferSource,pendingOpacity);
            try{dispatcher.render(skinPreviewVillager,0,0,0,0,1.0F,poses,previewBuffers,15728880);bufferSource.endBatch();}
            finally{ResidentOpacity.endPreviewRender();}
        }finally{dispatcher.overrideCameraOrientation(null);dispatcher.setRenderShadow(true);Lighting.setupFor3DItems();poses.popPose();}
    }
    private boolean hasSkinScrollbar(){return skinChoices.size()>5;}
    private int skinScrollbarX(){return skinDialogLeft+149;}
    private int skinThumbHeight(){return Math.max(12,85*5/skinChoices.size());}
    private int skinThumbTop(){int max=Math.max(1,skinChoices.size()-5);return skinDialogTop+25+(85-skinThumbHeight())*skinScroll/max;}
    private void renderSkinScrollbar(PoseStack p){int x=skinScrollbarX(),y=skinDialogTop+25;fill(p,x,y,x+4,y+85,0xFF29231D);int thumb=skinThumbTop();fill(p,x,thumb,x+4,thumb+skinThumbHeight(),0xFF896B46);}
    private void setSkinScrollFromPointer(double y){int travel=85-skinThumbHeight(),max=skinChoices.size()-5;if(travel<=0||max<=0){skinScroll=0;return;}double offset=Math.max(0,Math.min(travel,y-(skinDialogTop+25)-skinThumbHeight()/2.0));skinScroll=(int)Math.round(offset*max/travel);rebuildSkinButtons();}

    @Override public boolean mouseClicked(double x,double y,int button){
        if(renameOpen){if(x<dialogLeft||x>=dialogLeft+196||y<dialogTop||y>=dialogTop+82)return true;return super.mouseClicked(x,y,button);}
        if(personalizationOpen){if(x<dialogLeft||x>=dialogLeft+180||y<dialogTop||y>=dialogTop+112)return true;return super.mouseClicked(x,y,button);}
        if(modelOpen){
            setFocused(null);
            if(x<skinDialogLeft||x>=skinDialogLeft+220||y<skinDialogTop||y>=skinDialogTop+190)return true;
            if(button==0&&x>=skinDialogLeft+SKIN_PREVIEW_LEFT&&x<skinDialogLeft+SKIN_PREVIEW_RIGHT&&y>=skinDialogTop+SKIN_PREVIEW_TOP&&y<skinDialogTop+SKIN_PREVIEW_BOTTOM){draggingSkinPreview=true;skinPreviewDragX=x;skinPreviewDragY=y;return true;}
            return dispatchModelDialogClick(x,y,button);
        }
        if(skinOpen){
            setFocused(null);
            if(x<skinDialogLeft||x>=skinDialogLeft+220||y<skinDialogTop||y>=skinDialogTop+190)return true;
            if(button==0&&x>=skinDialogLeft+SKIN_PREVIEW_LEFT&&x<skinDialogLeft+SKIN_PREVIEW_RIGHT&&y>=skinDialogTop+SKIN_PREVIEW_TOP&&y<skinDialogTop+SKIN_PREVIEW_BOTTOM){draggingOpacitySlider=false;draggingSkinPreview=true;skinPreviewDragX=x;skinPreviewDragY=y;return true;}
            if(skinOpacitySlider!=null&&skinOpacitySlider.mouseClicked(x,y,button)){draggingOpacitySlider=true;return true;}
            if(button==0&&hasSkinScrollbar()&&x>=skinScrollbarX()-2&&x<skinScrollbarX()+7&&y>=skinDialogTop+25&&y<skinDialogTop+110){setSkinScrollFromPointer(y);return true;}
            return dispatchSkinDialogClick(x,y,button);
        }
        if(button==0&&hasScrollbar()&&x>=scrollbarX()-2&&x<scrollbarX()+7&&y>=topPos+ROW_TOP&&y<topPos+ROW_TOP+LIST_HEIGHT){
            draggingScrollbar=true;scrollbarDragStartY=y;scrollbarDragStart=scroll;
            int thumbTop=scrollbarThumbTop();if(y<thumbTop||y>=thumbTop+scrollbarThumbHeight()){setScrollFromPointer(y);scrollbarDragStart=scroll;scrollbarDragStartY=y;}
            return true;
        }
        if(button==0&&x>=leftPos+7&&x<listClipRight()&&y>=topPos+ROW_TOP&&y<topPos+ROW_TOP+LIST_HEIGHT){
            int i=scroll+(int)(y-(topPos+ROW_TOP))/ROW_HEIGHT;
            if(i<residents.size()){selected=residents.get(i).id();if(renameButton!=null)renameButton.active=true;if(unlinkResidentButton!=null)unlinkResidentButton.active=true;residentPressCandidate=selected;residentPressX=x;residentPressY=y;draggingResident=false;residentDropIndex=-1;setFocused(null);return true;}
        }
        return super.mouseClicked(x,y,button);
    }
    private boolean dispatchSkinDialogClick(double x,double y,int mouseButton){
        // Route only to skin-dialog widgets. The main-screen unlink buttons are
        // underneath this modal and share its footer coordinates.
        List<Button> overlay=new ArrayList<>(skinButtons);
        if(skinModeButton!=null)overlay.add(skinModeButton);
        if(skinPreviewCenter!=null)overlay.add(skinPreviewCenter);
        if(skinConfirm!=null)overlay.add(skinConfirm);
        if(skinCancel!=null)overlay.add(skinCancel);
        for(int i=overlay.size()-1;i>=0;i--){
            Button widget=overlay.get(i);
            if(widget.isMouseOver(x,y)){
                if(widget.mouseClicked(x,y,mouseButton)){
                    setFocused(widget);
                    if(mouseButton==0)setDragging(true);
                }
                return true;
            }
        }
        setFocused(null);
        return true;
    }
    private boolean dispatchModelDialogClick(double x,double y,int mouseButton){
        List<Button> overlay=new ArrayList<>(modelButtons);
        if(skinPreviewCenter!=null)overlay.add(skinPreviewCenter);
        if(modelConfirm!=null)overlay.add(modelConfirm);if(modelCancel!=null)overlay.add(modelCancel);
        for(int i=overlay.size()-1;i>=0;i--){Button widget=overlay.get(i);if(widget.isMouseOver(x,y)&&widget.mouseClicked(x,y,mouseButton)){setFocused(widget);if(mouseButton==0)setDragging(true);return true;}}
        return true;
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){
        if(draggingSkinPreview&&button==0){skinPreviewYaw=(skinPreviewYaw+(float)(x-skinPreviewDragX)*3.0F)%360.0F;skinPreviewPitch=Math.max(-90.0F,Math.min(90.0F,skinPreviewPitch-(float)(y-skinPreviewDragY)*2.0F));skinPreviewDragX=x;skinPreviewDragY=y;return true;}
        if(skinOpen&&draggingOpacitySlider&&skinOpacitySlider!=null&&skinOpacitySlider.mouseDragged(x,y,button,dx,dy))return true;
        if(draggingScrollbar&&button==0){int travel=LIST_HEIGHT-scrollbarThumbHeight(),max=residents.size()-VISIBLE_ROWS;if(travel>0&&max>0)scroll=Math.max(0,Math.min(max,scrollbarDragStart+(int)Math.round((y-scrollbarDragStartY)*max/travel)));return true;}
        if(button==0&&residentPressCandidate!=null){
            if(!draggingResident&&Math.pow(x-residentPressX,2)+Math.pow(y-residentPressY,2)>=16){draggingResident=true;residentAutoScrollNextMs=0;setFocused(null);setDragging(false);}
            if(draggingResident){updateResidentDropTarget(x,y);return true;}
        }
        return super.mouseDragged(x,y,button,dx,dy);
    }
    @Override public boolean mouseReleased(double x,double y,int button){
        if(button==0&&draggingSkinPreview){draggingSkinPreview=false;return true;}
        if(button==0&&draggingOpacitySlider){if(skinOpacitySlider!=null)skinOpacitySlider.mouseReleased(x,y,button);draggingOpacitySlider=false;return true;}
        if(button==0&&draggingScrollbar){draggingScrollbar=false;return true;}
        if(button==0&&residentPressCandidate!=null){
            if(draggingResident&&insideResidentList(x,y)){int destination=residentIndexAt(y);reorderResidentsLocally(residentPressCandidate,destination);ModNetwork.reorderResident(menu.getPos(),residentPressCandidate,destination);}
            residentPressCandidate=null;draggingResident=false;residentDropIndex=-1;return true;
        }
        return super.mouseReleased(x,y,button);
    }
    @Override public boolean mouseScrolled(double x,double y,double delta){
        if(skinOpen&&x>=skinDialogLeft+7&&x<skinDialogLeft+213&&y>=skinDialogTop+22&&y<skinDialogTop+111&&skinChoices.size()>5){skinScroll=Math.max(0,Math.min(skinChoices.size()-5,skinScroll-(int)Math.signum(delta)));rebuildSkinButtons();return true;}
        if(draggingResident&&insideResidentList(x,y)&&residents.size()>VISIBLE_ROWS){scroll=Math.max(0,Math.min(residents.size()-VISIBLE_ROWS,scroll-(int)Math.signum(delta)));updateResidentDropTarget(x,y);return true;}
        if(!renameOpen&&!personalizationOpen&&x>=leftPos+6&&x<leftPos+imageWidth-6&&y>=topPos+ROW_TOP&&y<topPos+ROW_TOP+LIST_HEIGHT&&residents.size()>VISIBLE_ROWS){scroll=Math.max(0,Math.min(residents.size()-VISIBLE_ROWS,scroll-(int)Math.signum(delta)));return true;}
        return super.mouseScrolled(x,y,delta);
    }
    @Override public void onClose(){residentPressCandidate=null;draggingResident=false;residentDropIndex=-1;super.onClose();}
    @Override public boolean keyPressed(int keyCode,int scanCode,int modifiers){
        if(personalizationOpen&&keyCode==GLFW.GLFW_KEY_ESCAPE){closeCustomization();return true;}
        if(skinOpen&&keyCode==GLFW.GLFW_KEY_ESCAPE){closeSkinDialog();return true;}
        if(modelOpen&&keyCode==GLFW.GLFW_KEY_ESCAPE){closeModelDialog();return true;}
        if((personalizationOpen||skinOpen||modelOpen)&&keyCode!=GLFW.GLFW_KEY_ESCAPE)return true;
        if(renameOpen&&renameField!=null&&renameField.isFocused()){
            if(keyCode==GLFW.GLFW_KEY_ESCAPE){closeRename(false);return true;}
            if(keyCode==GLFW.GLFW_KEY_ENTER||keyCode==GLFW.GLFW_KEY_KP_ENTER){confirmRename();return true;}
            if(renameField.keyPressed(keyCode,scanCode,modifiers))return true;
            if(isTextKey(keyCode))return true;
        }
        return super.keyPressed(keyCode,scanCode,modifiers);
    }
    @Override public boolean charTyped(char character,int modifiers){if(renameOpen&&renameField!=null&&renameField.isFocused()){renameField.charTyped(character,modifiers);return true;}return super.charTyped(character,modifiers);}
    private boolean isTextKey(int k){return (k>=GLFW.GLFW_KEY_A&&k<=GLFW.GLFW_KEY_Z)||(k>=GLFW.GLFW_KEY_0&&k<=GLFW.GLFW_KEY_9)||k==GLFW.GLFW_KEY_SPACE||(k>=GLFW.GLFW_KEY_KP_0&&k<=GLFW.GLFW_KEY_KP_9)||k==GLFW.GLFW_KEY_KP_DECIMAL||k==GLFW.GLFW_KEY_KP_DIVIDE||k==GLFW.GLFW_KEY_KP_MULTIPLY||k==GLFW.GLFW_KEY_KP_SUBTRACT||k==GLFW.GLFW_KEY_KP_ADD||k==GLFW.GLFW_KEY_MINUS||k==GLFW.GLFW_KEY_EQUAL||k==GLFW.GLFW_KEY_LEFT_BRACKET||k==GLFW.GLFW_KEY_RIGHT_BRACKET||k==GLFW.GLFW_KEY_SEMICOLON||k==GLFW.GLFW_KEY_APOSTROPHE||k==GLFW.GLFW_KEY_GRAVE_ACCENT||k==GLFW.GLFW_KEY_BACKSLASH||k==GLFW.GLFW_KEY_COMMA||k==GLFW.GLFW_KEY_PERIOD||k==GLFW.GLFW_KEY_SLASH;}

    private final class OpacitySlider extends AbstractSliderButton {
        private OpacitySlider(int x,int y){super(x,y,170,20,Component.empty(),pendingOpacity/100.0D);updateMessage();}
        @Override protected void updateMessage(){setMessage(Component.literal("Opacidade: "+Math.max(0,Math.min(100,(int)Math.round(value*100)))+"%"));}
        @Override protected void applyValue(){pendingOpacity=Math.max(0,Math.min(100,(int)Math.round(value*100)));if(skinPreviewVillager!=null)ResidentOpacity.set(skinPreviewVillager.getUUID(),pendingOpacity);}
        @Override public void renderButton(PoseStack p,int mouseX,int mouseY,float partialTicks){
            int edge=isHoveredOrFocused()?0xFF70C982:0xFF537B50;fill(p,x,y,x+width,y+height,edge);fill(p,x+1,y+1,x+width-1,y+height-1,0xFF294029);
            int center=(x+width/2),trackY=y+15;fill(p,x+7,trackY-1,x+width-7,trackY+2,0xFF182318);
            int knobX=x+7+(int)Math.round((width-14)*value);fill(p,knobX-2,trackY-3,knobX+3,trackY+4,0xFFD9E7B6);
            Minecraft.getInstance().font.draw(p,getMessage(),x+(width-Minecraft.getInstance().font.width(getMessage()))/2.0F,y+3,0xFFFFEBCB);
        }
    }

}
