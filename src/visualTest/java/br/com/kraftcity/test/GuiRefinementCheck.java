package br.com.kraftcity.test;

import br.com.kraftcity.builder.client.BuilderScreen;
import br.com.kraftcity.client.gui.KraftContainerScreen;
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
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="residenciasaldeoes",value=Dist.CLIENT)
public final class GuiRefinementCheck {
    private GuiRefinementCheck() {}

    private static void check(boolean value, String message) {
        if (!value) throw new IllegalStateException("GUI refinement: "+message);
    }

    private static Button button(Screen screen, String text) {
        return screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
            .filter(widget -> widget.getMessage().getString().strip().replaceFirst("^› ", "").equals(text)).findFirst().orElseThrow(
                () -> new IllegalStateException("GUI refinement: missing "+text));
    }

    private static void click(Screen screen, Button button) {
        double x=button.x+button.getWidth()/2.0;
        double y=button.y+button.getHeight()/2.0;
        if(screen instanceof KraftContainerScreen<?> fitted){
            x=fitted.screenX(x);
            y=fitted.screenY(y);
        }
        check(screen.mouseClicked(x,y,0),"click did not reach "+button.getMessage().getString());
        screen.mouseReleased(x,y,0);
    }

    public static void hiring(WorkScreen screen) {
        if (!screen.getMenu().hiring) return;
        var buttons=screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList();
        for(int i=0;i<buttons.size();i++)for(int j=i+1;j<buttons.size();j++){
            var a=buttons.get(i);
            var b=buttons.get(j);
            boolean overlaps=a.x<b.x+b.getWidth()&&a.x+a.getWidth()>b.x&&a.y<b.y+b.getHeight()&&a.y+a.getHeight()>b.y;
            check(!overlaps,"hiring buttons overlap "+a.getMessage().getString()+" and "+b.getMessage().getString());
        }
        System.out.println("GUI_REFINEMENT_HIRING_NO_OVERLAP");
    }

    public static void builder(Minecraft mc, BuilderScreen screen) {
        int initialWidth=screen.width,initialHeight=screen.height;
        for(int[] viewport:new int[][]{{960,720},{480,360},{427,240},{320,240}}){
            screen.resize(mc,viewport[0],viewport[1]);
            check(screen.getGuiLeft()>=0&&screen.getGuiTop()>=0
                &&screen.getGuiLeft()+screen.getXSize()<=screen.width
                &&screen.getGuiTop()+screen.getYSize()<=screen.height,"Builder panel exceeds the viewport");
            int left=(screen.width-440)/2,top=(screen.height-296)/2;
            for(var slot:screen.getMenu().slots){
                check(screen.screenX(left+slot.x)>=0&&screen.screenX(left+slot.x+16)<=screen.width
                    &&screen.screenY(top+slot.y)>=0&&screen.screenY(top+slot.y+16)<=screen.height,
                    "Builder slot exceeds the viewport");
            }
            click(screen,button(screen,"›"));
            check(button(screen,"Aparência").active&&button(screen,"Demitir").active,"Builder settings actions");
            click(screen,button(screen,"‹"));
            check(button(screen,"Materiais").active,"Builder did not return to the inventory");
        }
        screen.resize(mc,initialWidth,initialHeight);
        System.out.println("GUI_REFINEMENT_BUILDER_SCALE_AND_INPUT_PASSED");
    }

    private static String capture;

    public static boolean waitingForFrame(){return capture!=null;}

    private static void capture(String part) {
        check(capture==null,"previous screenshot was still waiting for a frame");
        capture=part;
    }

    @SubscribeEvent public static void afterFrame(TickEvent.RenderTickEvent event) {
        if(event.phase!=TickEvent.Phase.END||capture==null)return;
        var mc=Minecraft.getInstance();
        Screenshot.grab(new File("../build"),"visual-gui-refinement-"+capture+".png",mc.getMainRenderTarget(),message->{});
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
        if(scaleStep<=SCALE_OPTIONS.length*3){
            if(window.getWidth()!=960||window.getHeight()!=720)return false;
            int index=(scaleStep-1)/3;
            int option=SCALE_OPTIONS[index];
            switch((scaleStep-1)%3){
                case 0 -> {
                    mc.options.guiScale().set(option);
                    mc.resizeDisplay();
                }
                case 1 -> {
                    int effective=option==0?3:option;
                    check(window.getGuiScale()==effective&&screen.width==960/effective&&screen.height==720/effective,
                        "Minecraft GUI scale was not applied "+option);
                    mc.getToasts().clear();
                    capture("builder-scale-"+option);
                }
                case 2 -> {
                    if(capture!=null)return false;
                    int effective=option==0?3:option;
                    if(effective==3){
                        click(screen,button(screen,"›"));
                        check(button(screen,"Demitir").active,"compact settings unavailable");
                        click(screen,button(screen,"‹"));
                    }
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

    public static void appearance(Minecraft mc,int tick) {
        check(mc.screen instanceof AnchorScreen,"resident appearance screen did not open");
        var screen=(AnchorScreen)mc.screen;
        int dialogX=screen.getGuiLeft()+26, dialogY=screen.getGuiTop()+21;
        if(tick==500){
            var custom=SkinFiles.directory().resolve("Refinamento.png");
            try(var input=mc.getResourceManager().open(new ResourceLocation("textures/entity/villager/villager.png"));
                var skin=NativeImage.read(input)){
                Files.createDirectories(custom.getParent());
                for(int y=0;y<12;y++)for(int x=40;x<48;x++)skin.setPixelRGBA(x,y,0x80B588DC);
                skin.writeToFile(custom);
            }catch(IOException error){throw new IllegalStateException("Could not prepare gallery skin",error);}
            check(screen.mouseClicked(screen.getGuiLeft()+15,screen.getGuiTop()+79,0),"resident selection");
            screen.mouseReleased(screen.getGuiLeft()+15,screen.getGuiTop()+79,0);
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
            click(screen,button(screen,"Refinamento"));
            check(screen.mouseClicked(dialogX+108,dialogY+143,0),"opacity slider");
            screen.mouseReleased(dialogX+108,dialogY+143,0);
            check(screen.mouseClicked(dialogX+178,dialogY+64,0),"preview drag");
            check(screen.mouseDragged(dialogX+185,dialogY+68,0,7,4),"preview drag was not consumed");
            screen.mouseReleased(dialogX+185,dialogY+68,0);
        }
        if(tick==518)capture("skin");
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
