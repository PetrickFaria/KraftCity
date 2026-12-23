package br.com.kraftcity.employment.client;

import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import br.com.kraftcity.client.gui.KraftButton;
import br.com.kraftcity.client.gui.KraftGui;
import br.com.kraftcity.logistics.LimitViews;
import br.com.kraftcity.logistics.LimitViews.Mode;
import br.com.kraftcity.logistics.LimitViews.System;
import br.com.residenciasaldeoes.network.ModNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

public final class LimitsButton extends KraftButton {
    private static final int DARK_GREEN = 0xFF174C2E;
    private final BlockPos pos;
    private final System system;

    public LimitsButton(int x, int y, int width, int height, BlockPos pos, System system) {
        super(x, y, width, height, label(LimitRenderer.mode(pos)),
                button -> ClientPacketDistributor.sendToServer(new LimitViews.Cycle(pos)));
        this.pos = pos;
        this.system = system;
    }

    private static Component label(Mode mode) {
        return Component.translatable(switch (mode) {
            case OFF -> "gui.kraftcity.limits_off";
            case AREA -> "gui.kraftcity.limits_area";
            case DETECTION -> "gui.kraftcity.limits_detection";
        });
    }

    @Override protected void renderContents(GuiGraphics pose, int mouseX, int mouseY, float partial) {
        setMessage(label(LimitRenderer.mode(pos)));
        super.renderContents(pose, mouseX, mouseY, partial);
    }

    @Override protected int faceColor(boolean selected) {
        return switch (LimitRenderer.mode(pos)) {
            case OFF -> DARK_GREEN;
            case DETECTION -> 0xFFC8CCD2;
            case AREA -> switch (system) {
                case RESIDENTIAL -> 0xFF367A4A;
                case INDUSTRIAL -> 0xFF3679AD;
                case COMMERCIAL -> 0xFFEAC652;
                case MILITARY -> 0xFFAA5148;
                case BUILDER -> 0xFF477CAE;
            };
        };
    }

    @Override protected int accentColor() {
        return switch (LimitRenderer.mode(pos)) {
            case OFF -> KraftGui.ACCENT;
            case DETECTION -> 0xFFF6F8FA;
            case AREA -> 0xFFFFE4C0;
        };
    }

    @Override protected int textColor(boolean selected) {
        return labelShadow() ? super.textColor(selected) : 0xFF242116;
    }

    @Override protected boolean labelShadow() {
        var mode = LimitRenderer.mode(pos);
        return mode != Mode.DETECTION && (mode != Mode.AREA || system != System.COMMERCIAL);
    }
}
