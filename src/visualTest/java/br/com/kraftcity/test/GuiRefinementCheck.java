package br.com.kraftcity.test;

import net.neoforged.fml.common.EventBusSubscriber;

import br.com.kraftcity.builder.BuilderMenu;
import br.com.kraftcity.builder.client.BuilderScreen;
import br.com.kraftcity.client.gui.KraftContainerScreen;
import br.com.kraftcity.employment.WorkMenu.HerdPage;
import br.com.kraftcity.employment.client.LimitsButton;
import br.com.kraftcity.employment.client.WorkScreen;
import br.com.residenciasaldeoes.client.AnchorScreen;
import br.com.residenciasaldeoes.client.SkinFiles;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;

@EventBusSubscriber(modid="residenciasaldeoes",value=Dist.CLIENT)
public final class GuiRefinementCheck {
    private GuiRefinementCheck() {}

    private static void check(boolean value, String message) {
        if (!value) throw new IllegalStateException("GUI refinement: "+message);
    }

    private static Button button(Screen screen, String text) {
        return visibleButton(screen,text).orElseThrow(() -> new IllegalStateException("GUI refinement: missing "+text));
    }

    private static java.util.Optional<Button> visibleButton(Screen screen, String text) {
        return screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
            .filter(widget -> widget.getMessage().getString().strip().replaceFirst("^› ", "").equals(text)).findFirst();
    }

    private static void click(Screen screen, Button button) {
        double x=button.getX()+button.getWidth()/2.0;
        double y=button.getY()+button.getHeight()/2.0;
        if(screen instanceof KraftContainerScreen<?> fitted){
            x=fitted.screenX(x);
            y=fitted.screenY(y);
        }
        check(screen.mouseClicked(br.com.kraftcity.test.VisualTestInput.mouse(x, y, 0), false),"click did not reach "+button.getMessage().getString());
        screen.mouseReleased(br.com.kraftcity.test.VisualTestInput.mouse(x, y, 0));
    }

    static void click(Screen screen,String label){click(screen,button(screen,label));}

    public static void hiring(WorkScreen screen) {
        if (!screen.getMenu().hiring) return;
        checkHiringOverlap(screen);
        if(screen.getMenu().sector==br.com.kraftcity.employment.Profession.Sector.INDUSTRIAL
                &&screen.getMenu().profession==null){
            var mc=Minecraft.getInstance();
            int width=screen.width,height=screen.height;
            for(int[] viewport:new int[][]{{960,720},{320,240}}){
                screen.resize(viewport[0],viewport[1]);
                checkIndustries(screen,java.util.List.of("Açougueiro","Adestrador","Apicultor","Aquarista","Coletor","Criador","Fazendeiro"));
                var next=professionArrow(screen,">");
                check(!professionArrow(screen,"<").active&&next.active,"Industrial first page boundaries");
                click(screen,next);
                checkIndustries(screen,java.util.List.of("Lenhador","Minerador","Pastoreiro","Pescador"));
                var previous=professionArrow(screen,"<");
                check(previous.active&&!professionArrow(screen,">").active,"Industrial last page boundaries");
                check(screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                    .noneMatch(button->button.getMessage().getString().startsWith("Pág.")),"Page indicator is clickable");
                click(screen,previous);
            }
            screen.resize(width,height);
            System.out.println("INDUSTRIAL_HIRING_SEVEN_PER_PAGE_AND_COMPACT_INPUT_PASSED");
        }
        System.out.println("GUI_REFINEMENT_HIRING_NO_OVERLAP");
    }

    static Button professionArrow(WorkScreen screen,String direction){
        return screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
            .filter(button->button.getMessage().getString().equals(direction))
            .max(java.util.Comparator.comparingInt(button->button.getX())).orElseThrow();
    }

    private static void checkIndustries(WorkScreen screen,java.util.List<String> expected){
        var labels=java.util.Arrays.stream(br.com.kraftcity.employment.Profession.values())
            .filter(profession->profession.sector==br.com.kraftcity.employment.Profession.Sector.INDUSTRIAL)
            .map(profession->profession.label).toList();
        var visible=screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
            .map(widget->widget.getMessage().getString().replaceFirst("^> ", "")).filter(labels::contains).toList();
        check(visible.equals(expected),"Industrial profession page order "+visible);
        checkHiringOverlap(screen);
    }

    private static void checkHiringOverlap(WorkScreen screen){
        var buttons=screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList();
        int left=(screen.width-350)/2,top=(screen.height-280)/2;
        for(var button:buttons)for(var slot:screen.getMenu().slots){
            if(!slot.isActive())continue;
            int x=left+slot.x,y=top+slot.y;
            check(button.getX()>=x+16||button.getX()+button.getWidth()<=x||button.getY()>=y+16||button.getY()+button.getHeight()<=y,
                "Hiring button overlaps active inventory: "+button.getMessage().getString());
        }
        for(int i=0;i<buttons.size();i++)for(int j=i+1;j<buttons.size();j++){
            var a=buttons.get(i);
            var b=buttons.get(j);
            boolean overlaps=a.getX()<b.getX()+b.getWidth()&&a.getX()+a.getWidth()>b.getX()&&a.getY()<b.getY()+b.getHeight()&&a.getY()+a.getHeight()>b.getY();
            check(!overlaps,"hiring buttons overlap "+a.getMessage().getString()+" and "+b.getMessage().getString());
        }
    }

    static void recruitment(br.com.kraftcity.client.gui.KraftContainerScreen<?> screen) {
        int width=screen.width,height=screen.height;
        for (int[] size : new int[][]{{800,600},{427,240},{320,240}}) {
            screen.resize(size[0],size[1]);
            var button=button(screen,"Contratar residente");
            check(button instanceof br.com.kraftcity.employment.client.HireResidentButton && button.active
                && button.getWidth()==16 && button.getHeight()==16,"The vacant post has no standard recruitment button");
            int x=button.getX(), y=button.getY(), left=x-8, top=y-5;
            for (var slot : screen.getMenu().slots) if (slot.isActive()) {
                int sx=left+slot.x, sy=top+slot.y;
                check(x>=sx+16 || x+16<=sx || y>=sy+16 || y+16<=sy,"Recruitment button overlaps a slot");
            }
            for (var child : screen.children()) if (child instanceof Button control && control!=button)
                check(x>=control.getX()+control.getWidth() || x+16<=control.getX()
                    || y>=control.getY()+control.getHeight() || y+16<=control.getY(),"Recruitment button overlaps a control");
        }
        screen.resize(width,height);
    }

    static void discardControls(Screen screen,String chestLabel){
        var controls=screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
            .sorted(java.util.Comparator.comparingInt(widget->widget.getY())).toList();
        if (screen instanceof WorkScreen work && work.getMenu().herdLayout) {
            check(work.getMenu().herdPage() == HerdPage.WORKPLACE, "Discard binding must be on the herd workplace page");
            var limits = controls.stream().filter(LimitsButton.class::isInstance).findFirst()
                .orElseThrow(() -> new IllegalStateException("Herd workplace is missing its limits control"));
            var binding = button(screen, chestLabel);
            check(limits.getY() == binding.getY() && limits.getWidth() == binding.getWidth()
                && limits.getX() + limits.getWidth() < binding.getX(), "Herd workplace controls overlap or are misaligned");
            check(controls.stream().noneMatch(control -> java.util.List.of("Aumentar Nível", "Aparência", "Demitir")
                .contains(control.getMessage().getString())), "Contracted worker controls leaked onto the herd workplace page");
            return;
        }
        var expected=java.util.List.of("Nível","Aparência","Limites",chestLabel,"Demitir");
        int top=-1,x=-1,width=-1;
        for(String label:expected){
            var control=controls.stream().filter(widget->widget.getMessage().getString().contains(label))
                .findFirst().orElseThrow(()->new IllegalStateException("Secondary screen missing "+label));
            if(top>=0)check(control.getY()-top==26&&control.getX()==x&&control.getWidth()==width,
                "Secondary controls are not in the required order: "+label);
            top=control.getY();x=control.getX();width=control.getWidth();
        }
        for(var control:controls){
            String label=control.getMessage().getString();
            if(label.equals("Baú de Coleta")||label.equals("Lobos")||label.equals("Blacklist")||label.equals("Saldo"))
                check(control.getY()>top&&control.getX()==x&&control.getWidth()==width,"Profession button above Dismiss: "+label);
        }
    }

    public static void builder(Minecraft mc, BuilderScreen screen) {
        int initialWidth=screen.width,initialHeight=screen.height;
        for(int[] viewport:new int[][]{{960,720},{480,360},{427,240},{320,240}}){
            screen.resize(viewport[0],viewport[1]);
            check(screen.getGuiLeft()>=0&&screen.getGuiTop()>=0
                &&screen.getGuiLeft()+screen.getXSize()<=screen.width
                &&screen.getGuiTop()+screen.getYSize()<=screen.height,"Builder panel exceeds the viewport");
            int left=(screen.width-428)/2,top=(screen.height-292)/2;
            for(var slot:screen.getMenu().slots){
                check(screen.screenX(left+slot.x)>=0&&screen.screenX(left+slot.x+16)<=screen.width
                    &&screen.screenY(top+slot.y)>=0&&screen.screenY(top+slot.y+16)<=screen.height,
                    "Builder slot exceeds the viewport");
            }
            check(screen.getMenu().page==BuilderMenu.PREPARATION,"An unused post did not open on preparation");
            check(button(screen,"Contratar residente").active&&screen.getMenu().slots.get(27).isActive()
                &&screen.getMenu().slots.get(28).isActive(),"Preparation did not expose hiring and resources");
            click(screen,button(screen,"›"));
            check(screen.getMenu().slots.subList(0,27).stream().allMatch(net.minecraft.world.inventory.Slot::isActive)
                && !screen.getMenu().slots.get(27).isActive(),"Builder management does not expose its 27 slots");
            click(screen,button(screen,"›"));
            builderSettings(screen);
            click(screen,button(screen,"‹"));
            check(screen.getMenu().slots.get(26).isActive(),"Builder did not return to management stock");
            click(screen,button(screen,"‹"));
            check(!screen.getMenu().slots.get(26).isActive()&&screen.getMenu().slots.get(27).isActive(),
                "Builder did not return to preparation");
        }
        screen.resize(initialWidth,initialHeight);
        System.out.println("GUI_REFINEMENT_BUILDER_SCALE_AND_INPUT_PASSED");
    }

    private static void builderSettings(BuilderScreen screen){
        var snapshot=screen.getMenu().snapshot;
        int workers=snapshot.getListOrEmpty("crew").size();
        var controls=screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
            .sorted(java.util.Comparator.comparingInt(widget->widget.getX())).toList();
        var levels=controls.stream().filter(b->b.getMessage().getString().contains("Nível")).toList();
        var appearances=controls.stream().filter(b->b.getMessage().getString().equals("Aparência")).toList();
        var dismissals=controls.stream().filter(b->b.getMessage().getString().equals("Demitir")).toList();
        var limits=controls.stream().filter(b->b.getMessage().getString().startsWith("Mostrar Limites")).toList();
        var chests=controls.stream().filter(b->b.getMessage().getString().equals("Vincular Baú")
            ||b.getMessage().getString().equals("Desvincular Baú")).toList();
        check(levels.size()==workers&&appearances.size()==workers&&dismissals.size()==workers,
            "Builder settings do not give every worker three individual actions");
        check(limits.size()==1&&chests.size()==1,"Builder settings duplicate the shared controls");
        var limit=limits.get(0);
        var chest=chests.get(0);
        check(chest.getMessage().getString().equals(snapshot.getBooleanOr("discard", false)?"Desvincular Baú":"Vincular Baú"),
            "Builder settings show a stale chest binding");
        check(chest.getX()==limit.getX()&&chest.getWidth()==limit.getWidth()&&chest.getY()>limit.getY()+limit.getHeight()
            &&Math.abs(2*limit.getX()+limit.getWidth()-screen.width)<=1,"Shared Builder buttons are misaligned");
        for(int i=0;i<workers;i++){
            var level=levels.get(i);
            var appearance=appearances.get(i);
            var dismiss=dismissals.get(i);
            check(level.active&&appearance.active&&dismiss.active&&level.getX()==appearance.getX()&&appearance.getX()==dismiss.getX()
                &&level.getWidth()==appearance.getWidth()&&appearance.getWidth()==dismiss.getWidth()
                &&appearance.getY()-level.getY()==dismiss.getY()-appearance.getY()&&appearance.getY()>level.getY()+level.getHeight()
                &&limit.getY()>dismiss.getY()+dismiss.getHeight(),"Builder worker controls are misaligned");
            if(i>0){
                var previous=levels.get(i-1);
                check(previous.getX()+previous.getWidth()<level.getX()&&level.getY()==previous.getY()&&level.getWidth()==previous.getWidth(),
                    "Builder worker columns overlap or have unequal widths");
            }
        }
        check(controls.stream().allMatch(b->screen.screenX(b.getX())>=0&&screen.screenX(b.getX()+b.getWidth())<=screen.width
            &&screen.screenY(b.getY())>=0&&screen.screenY(b.getY()+b.getHeight())<=screen.height),
            "Builder settings controls exceed the viewport");
    }

    private static String capture;

    public static boolean waitingForFrame(){return capture!=null;}

    private static void capture(String part) {
        check(capture==null,"previous screenshot was still waiting for a frame");
        capture=part;
    }

    @SubscribeEvent public static void afterFrame(net.neoforged.neoforge.client.event.RenderFrameEvent.Post event) {
        if(capture==null)return;
        var mc=Minecraft.getInstance();
        Screenshot.grab(new File("../build"),"visual-gui-refinement-"+capture+".png",mc.getMainRenderTarget(), 1, message->{});
        capture=null;
    }

    private static final int[] SCALE_OPTIONS={1,2,3,0};
    private static int scaleStep, previousScale, previousWidth, previousHeight;

    public static boolean builderWindow(Minecraft mc) {
        check(mc.screen instanceof BuilderScreen,"Builder did not stay open while changing GUI scale");
        var screen=(BuilderScreen)mc.screen;
        var window=mc.getWindow();
        if(scaleStep==0){
            previousScale=mc.options.guiScale().get();
            previousWidth=window.getWidth();
            previousHeight=window.getHeight();
            window.setWindowed(960,720);
            scaleStep++;
            return false;
        }
        if(scaleStep<=SCALE_OPTIONS.length*5){
            if(window.getWidth()!=960||window.getHeight()!=720)return false;
            int index=(scaleStep-1)/5;
            int option=SCALE_OPTIONS[index];
            switch((scaleStep-1)%5){
                case 0 -> {
                    mc.options.guiScale().set(option);
                    mc.resizeDisplay();
                }
                case 1 -> {
                    int effective=option==0?3:option;
                    check(window.getGuiScale()==effective&&screen.width==960/effective&&screen.height==720/effective,
                        "Minecraft GUI scale was not applied "+option);
                    mc.getToastManager().clear();
                    capture("builder-scale-"+option);
                }
                case 2 -> {
                    if(capture!=null)return false;
                    click(screen,button(screen,"›"));
                    check(screen.getMenu().getSlot(26).isActive(),"management stock unavailable at scale "+option);
                    if(option==3)capture("builder-projects");
                }
                case 3 -> {
                    if(capture!=null)return false;
                    click(screen,button(screen,"›"));
                    check(button(screen,"Demitir").active,"settings unavailable at scale "+option);
                    if(option==3)capture("builder-settings");
                }
                case 4 -> {
                    if(capture!=null)return false;
                    click(screen,button(screen,"‹"));
                    click(screen,button(screen,"‹"));
                    check(screen.getMenu().getSlot(27).isActive(),"preparation resources unavailable at scale "+option);
                }
                default -> throw new IllegalStateException("Unexpected Builder scale phase");
            }
            scaleStep++;
            return false;
        }
        if(window.getWidth()==960&&window.getHeight()==720){
            mc.options.guiScale().set(previousScale);
            window.setWindowed(previousWidth,previousHeight);
            return false;
        }
        check(window.getWidth()==previousWidth&&window.getHeight()==previousHeight
            &&mc.options.guiScale().get()==previousScale,"original window settings were not restored");
        System.out.println("GUI_REFINEMENT_BUILDER_REAL_SCALES_PASSED");
        return true;
    }

    private static void verifySkinPreview(Minecraft mc, AnchorScreen screen) {
        try {
            var method = AnchorScreen.class.getDeclaredMethod("previewRenderState");
            method.setAccessible(true);
            var state = (br.com.residenciasaldeoes.client.render.ResidentVillagerRenderState) method.invoke(screen);
            check(state.lightCoords == net.minecraft.client.renderer.LightTexture.FULL_BRIGHT, "Custom skin preview uses world lighting");
            check(state.skin != null && state.completeSkin, "Custom skin did not reach the preview render state");
            System.out.println("RESIDENT_CUSTOM_SKIN_NEUTRAL_PREVIEW_PASSED");
            if (!net.neoforged.fml.ModList.get().isLoaded("entity_model_features")
                || !net.neoforged.fml.ModList.get().isLoaded("entity_texture_features")) return;
            var emfModel = mc.getResourceManager().getResource(Identifier.parse("optifine/cem/villager.jem"));
            if (emfModel.isEmpty()) return;
            var texture = (net.minecraft.client.renderer.texture.DynamicTexture) mc.getTextureManager().getTexture(state.skin);
            check(br.com.kraftcity.client.GeneratedTextures.pixelAbgr(texture.getPixels(),15,21) == 0xFF357FF3,
                "Fresh Animations pupil did not inherit the uploaded eye color");
            check(br.com.kraftcity.client.GeneratedTextures.pixelAbgr(texture.getPixels(),10,14) != 0xFF357FF3,
                "Static pupil would still show through a blink");
            var original = br.com.residenciasaldeoes.client.VillagerSkinTextures.get(state.villager.getUUID(), false);
            check(!state.skin.equals(original), "The Steve model lost the original skin atlas");
            var renderer = (net.minecraft.client.renderer.entity.VillagerRenderer) mc.getEntityRenderDispatcher().getRenderer(state.villager);
            check(renderer.getModel().root().getClass().getName().startsWith("traben.entity_model_features"),
                "The customized resident is not using the active Fresh Animations rig");
            System.out.println("RESIDENT_CUSTOM_SKIN_FRESH_ANIMATIONS_RIG_AND_FACE_PASSED");
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Skin preview could not be inspected", failure);
        }
    }

    public static void appearance(Minecraft mc,int tick) {
        check(mc.screen instanceof AnchorScreen,"resident appearance screen did not open");
        var screen=(AnchorScreen)mc.screen;
        if(tick==500){
            var custom=SkinFiles.directory().resolve("Refinamento.png");
            try(var input=mc.getVanillaPackResources().getResource(net.minecraft.server.packs.PackType.CLIENT_RESOURCES,
                    Identifier.parse("textures/entity/villager/villager.png")).get();
                var skin=NativeImage.read(input)){
                Files.createDirectories(custom.getParent());
                for(int y=0;y<12;y++)for(int x=40;x<48;x++)skin.setPixelABGR(x,y,0x80B588DC);
                // Deliberately choose a distinct eye color and leave the Fresh Animations atlas empty.
                skin.setPixelABGR(10,14,0xFF357FF3);
                skin.writeToFile(custom);
            }catch(IOException error){throw new IllegalStateException("Could not prepare gallery skin",error);}
            check(screen.mouseClicked(br.com.kraftcity.test.VisualTestInput.mouse(screen.getGuiLeft()+15, screen.getGuiTop()+79, 0), false),"resident selection");
            screen.mouseReleased(br.com.kraftcity.test.VisualTestInput.mouse(screen.getGuiLeft()+15, screen.getGuiTop()+79, 0));
            click(screen,button(screen,"Personalização"));
        }
        if(tick==503)capture("personalization");
        if(tick==505){
            click(screen,button(screen,"Renomear"));
            check(screen.children().stream().anyMatch(EditBox.class::isInstance),"rename input missing");
        }
        if(tick==508)capture("rename");
        if(tick==510){
            click(screen,button(screen,"Cancelar"));
            click(screen,button(screen,"Personalização"));
        }
        if(tick==512)click(screen,button(screen,"Alterar Skin"));
        if(tick==514){
            var original = button(screen, net.minecraft.network.chat.Component
                    .translatable("gui.residenciasaldeoes.original_skin").getString());
            int skinLeft = original.getX() - 10;
            int skinTop = original.getY() - 25;
            double listX = screen.screenX(original.getX() + original.getWidth() / 2.0);
            double listY = screen.screenY(original.getY() + original.getHeight() / 2.0);
            int attempts = SkinFiles.list().size();
            while (visibleButton(screen,"Refinamento").isEmpty() && attempts-- > 0)
                check(screen.mouseScrolled(listX, listY, 0, -1), "Gallery did not scroll to the local skin");
            click(screen,button(screen,"Refinamento"));
            var slider = VisualTestInput.mouse(screen.screenX(skinLeft+108), screen.screenY(skinTop+143), 0);
            check(screen.mouseClicked(slider, false),"opacity slider");
            screen.mouseReleased(slider);
            var dragStart = VisualTestInput.mouse(screen.screenX(skinLeft+178), screen.screenY(skinTop+64), 0);
            var dragEnd = VisualTestInput.mouse(screen.screenX(skinLeft+185), screen.screenY(skinTop+68), 0);
            check(screen.mouseClicked(dragStart, false),"preview drag");
            check(screen.mouseDragged(dragEnd, dragEnd.x()-dragStart.x(), dragEnd.y()-dragStart.y()),"preview drag was not consumed");
            screen.mouseReleased(dragEnd);
        }
        if(tick==518){verifySkinPreview(mc, screen);capture("skin");}
        if(tick==520)click(screen,button(screen,"Confirmar"));
        if(tick==522)click(screen,button(screen,"Modelo Steve"));
        if(tick==526)capture("model");
        if(tick==529){
            click(screen,button(screen,"Cancelar"));
            check(screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .noneMatch(widget->widget.getMessage().getString().equals("Centralizar")),"preview widgets leaked");
            System.out.println("GUI_REFINEMENT_GALLERY_MODELS_AND_SLIDER_PASSED");
        }
    }
}
