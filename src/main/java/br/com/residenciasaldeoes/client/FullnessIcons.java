package br.com.residenciasaldeoes.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/** The food sprites used in the residential menu and the optional Jade tooltip. */
public final class FullnessIcons {
    public static final int SIZE = 9;
    public static final int STEP = 8;
    private static final Identifier EMPTY = Identifier.withDefaultNamespace("hud/food_empty");
    private static final Identifier HALF = Identifier.withDefaultNamespace("hud/food_half");
    private static final Identifier FULL = Identifier.withDefaultNamespace("hud/food_full");

    private FullnessIcons() {}

    public static void draw(GuiGraphics graphics, int x, int y, int halves) {
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED,EMPTY,x,y,SIZE,SIZE);
        if (halves > 0) graphics.blitSprite(RenderPipelines.GUI_TEXTURED,halves >= 2 ? FULL : HALF,x,y,SIZE,SIZE);
    }
}
