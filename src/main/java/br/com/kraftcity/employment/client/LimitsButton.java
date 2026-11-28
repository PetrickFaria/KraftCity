package br.com.kraftcity.employment.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

public final class LimitsButton extends Button {
    private final BooleanSupplier enabled;
    public enum Palette {
        BLUE(0xFF73CFFF,0xFF374E68,0xFF205DA5,0xFF1E2B44),
        RED(0xFFFF7676,0xFF703B3B,0xFF9D2020,0xFF431D1D),
        RESIDENTIAL(0xFF8CE39F,0xFF425A44,0xFF236B3B,0xFF263629);

        private final int edgeOn,edgeOff,faceOn,faceOff;
        Palette(int edgeOn,int edgeOff,int faceOn,int faceOff){
            this.edgeOn=edgeOn;this.edgeOff=edgeOff;this.faceOn=faceOn;this.faceOff=faceOff;
        }
    }
    private final Palette palette;

    public LimitsButton(int x,int y,int w,int h,Component name,OnPress press,BooleanSupplier enabled){
        this(x,y,w,h,name,press,enabled,Palette.BLUE);
    }

    public LimitsButton(int x,int y,int w,int h,Component name,OnPress press,BooleanSupplier enabled,Palette palette){
        super(x,y,w,h,name,press);
        this.palette=palette;
        this.enabled=enabled;
    }

    @Override public void renderButton(PoseStack pose,int mouseX,int mouseY,float partial){
        boolean lit=enabled.getAsBoolean();
        fill(pose,x,y,x+width,y+height,lit?palette.edgeOn:palette.edgeOff);
        fill(pose,x+1,y+1,x+width-1,y+height-1,lit?palette.faceOn:palette.faceOff);
        if(isHoveredOrFocused())fill(pose,x+2,y+height-2,x+width-2,y+height-1,0x70FFFFFF);
        drawCenteredString(pose,Minecraft.getInstance().font,getMessage(),x+width/2,y+(height-8)/2,
                active?0xFFF2EBDD:0xFF9C998F);
    }
}
