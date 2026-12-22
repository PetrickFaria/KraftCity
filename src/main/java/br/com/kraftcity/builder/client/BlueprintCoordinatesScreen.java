package br.com.kraftcity.builder.client;

import br.com.kraftcity.builder.BuilderNetwork;
import br.com.kraftcity.builder.BuilderPlanning.Placement;
import br.com.kraftcity.builder.SchematicPlacement;
import br.com.kraftcity.client.gui.KraftButton;
import br.com.kraftcity.client.gui.KraftGui;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

final class BlueprintCoordinatesScreen extends Screen {
    private final String[] input = new String[3];
    private final EditBox[] coordinates = new EditBox[3];
    private int rotation, mirror, left, top, panel;
    private boolean waiting;
    private String error = "";

    BlueprintCoordinatesScreen(CompoundTag data) {
        super(Component.literal("Coordenadas do esquema"));
        var origin = BlockPos.of(data.getLongOr("origin", 0L));
        input[0] = Integer.toString(origin.getX());
        input[1] = Integer.toString(origin.getY());
        input[2] = Integer.toString(origin.getZ());
        rotation = data.getIntOr("rotation", 0);
        mirror = data.getIntOr("mirror", 0);
    }

    @Override protected void init() {
        panel = Math.min(300,width-12);
        left = (width-panel)/2;
        top = (height-115)/2;
        int field = (panel-32)/3;
        for (int axis=0; axis<3; axis++) {
            int index = axis;
            int x = left+8+axis*(field+8);
            var box = new EditBox(font,x,top+34,field,18,Component.literal("XYZ".substring(axis,axis+1)));
            box.setMaxLength(10);
            box.setFilter(value -> value.isEmpty() || value.equals("-") || value.matches("-?[0-9]+"));
            box.setValue(input[axis]);
            box.setResponder(value -> { input[index]=value; error=""; });
            coordinates[axis] = addRenderableWidget(box);
        }
        setInitialFocus(coordinates[0]);
        int half=(panel-24)/2;
        button(left+8,top+58,half,rotationText(),button -> {
            rotation=(rotation+1)%4;
            button.setMessage(Component.literal(rotationText()));
        });
        button(left+16+half,top+58,half,mirrorText(),button -> {
            mirror=(mirror+1)%3;
            button.setMessage(Component.literal(mirrorText()));
        });
        button(left+8,top+91,half,"Aplicar",button -> apply());
        button(left+16+half,top+91,half,"Cancelar",button -> onClose());
    }

    private void button(int x, int y, int w, String label, Button.OnPress press) {
        addRenderableWidget(new KraftButton(x,y,w,18,Component.literal(label),press));
    }

    private String rotationText() { return "Rotação "+rotation*90+"°"; }
    private String mirrorText() { return "Espelho "+(mirror==1?"X":mirror==2?"Z":"—"); }

    private void apply() {
        if (waiting || minecraft.level==null || minecraft.player==null) return;
        try {
            int x=Integer.parseInt(input[0]), y=Integer.parseInt(input[1]), z=Integer.parseInt(input[2]);
            if (Math.abs((long)x)>=30_000_000 || Math.abs((long)z)>=30_000_000
                    || y<minecraft.level.getMinY() || y>=(minecraft.level.getMaxY() + 1)) {
                error="Coordenadas fora dos limites do mundo.";
                return;
            }
            var position = new Placement(new BlockPos(x,y,z),rotation,mirror);
            error = SchematicPlacement.positionError(minecraft.level,position,BuilderClient.previewSize(),minecraft.player.blockPosition());
            if (!error.isEmpty()) return;
            waiting=true;
            PaperProjectionClient.send(BuilderNetwork.PAPER_COORDINATES,x+","+y+","+z+","+rotation+","+mirror);
        } catch (NumberFormatException invalid) { error="Informe números inteiros para X, Y e Z."; }
    }

    void result(String message) {
        waiting=false;
        if (message.isEmpty()) {
            PaperProjectionClient.deployed();
            minecraft.setScreen(null);
        } else error=message;
    }

    @Override public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key==GLFW.GLFW_KEY_ENTER || key==GLFW.GLFW_KEY_KP_ENTER) {
            apply();
            return true;
        }
        return super.keyPressed(key,scanCode,modifiers);
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void render(PoseStack pose, int mouseX, int mouseY, float partial) {
        KraftGui.panel(pose,left,top,panel,115);
        KraftGui.header(pose,left,top,panel,17);
        drawCenteredString(pose,font,title.getString(),width/2,top+5,KraftGui.TEXT);
        for (int axis=0;axis<3;axis++) font.draw(pose,"XYZ".substring(axis,axis+1),coordinates[axis].x,top+23,KraftGui.SECONDARY);
        var status=waiting?"Validando no servidor...":error;
        if (!status.isEmpty()) font.draw(pose,KraftGui.fit(font,status,panel-16),left+8,top+79,waiting?KraftGui.TEXT:0xFFFFAD80);
        super.render(pose,mouseX,mouseY,partial);
    }
}
