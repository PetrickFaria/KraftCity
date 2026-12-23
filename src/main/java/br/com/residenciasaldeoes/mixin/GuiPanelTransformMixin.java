package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.client.gui.GuiPanelTransform;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(GuiGraphics.class)
abstract class GuiPanelTransformMixin implements GuiPanelTransform {
    @Shadow @Final @Mutable private int mouseX;
    @Shadow @Final @Mutable private int mouseY;
    @Unique private float kraftcity$scale = 1F;
    @Unique private float kraftcity$centerX;
    @Unique private float kraftcity$centerY;
    @Unique private int kraftcity$originalMouseX;
    @Unique private int kraftcity$originalMouseY;

    @Override
    public void kraftcity$fitPanel(float scale, float centerX, float centerY) {
        kraftcity$scale = scale;
        kraftcity$centerX = centerX;
        kraftcity$centerY = centerY;
        kraftcity$originalMouseX = mouseX;
        kraftcity$originalMouseY = mouseY;
        mouseX = (int) Math.floor(centerX + (mouseX - centerX) / scale);
        mouseY = (int) Math.floor(centerY + (mouseY - centerY) / scale);
    }

    @Override
    public void kraftcity$restorePanel() {
        mouseX = kraftcity$originalMouseX;
        mouseY = kraftcity$originalMouseY;
        kraftcity$scale = 1F;
    }

    @Override public int kraftcity$mouseX() { return mouseX; }
    @Override public int kraftcity$mouseY() { return mouseY; }

    @ModifyVariable(method = "setTooltipForNextFrameInternal(Lnet/minecraft/client/gui/Font;Ljava/util/List;IILnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;Lnet/minecraft/resources/Identifier;Z)V",
            at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int kraftcity$tooltipX(int x) {
        return Math.round(kraftcity$centerX + (x - kraftcity$centerX) * kraftcity$scale);
    }

    @ModifyVariable(method = "setTooltipForNextFrameInternal(Lnet/minecraft/client/gui/Font;Ljava/util/List;IILnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;Lnet/minecraft/resources/Identifier;Z)V",
            at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private int kraftcity$tooltipY(int y) {
        return Math.round(kraftcity$centerY + (y - kraftcity$centerY) * kraftcity$scale);
    }
}
