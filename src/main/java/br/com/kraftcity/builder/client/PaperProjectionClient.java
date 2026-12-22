package br.com.kraftcity.builder.client;

import br.com.kraftcity.persistence.ItemMetadata;
import br.com.kraftcity.builder.BuilderModule;
import br.com.kraftcity.builder.BuilderNetwork;
import br.com.kraftcity.builder.BuilderPlanning.Placement;
import br.com.kraftcity.builder.EngineerSelection;
import br.com.kraftcity.builder.SchematicPlacement;
import br.com.kraftcity.builder.SchematicPlacement.Mode;
import br.com.kraftcity.client.gui.KraftGui;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiComponent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "residenciasaldeoes", value = Dist.CLIENT)
public final class PaperProjectionClient {
    private static final UUID NO_DRAFT = new UUID(0,0);
    private static ClientLevel level;
    private static UUID equipped, token;
    private static Mode mode = Mode.VERTICAL;
    private static boolean fixed, probing, unavailable;
    private static Direction reference=Direction.SOUTH, front=Direction.NORTH;
    private static int distance = EngineerSelection.DEFAULT_DISTANCE;
    private static int quietTicks, predictionTicks, syncAt;
    private static BlockPos candidateOrigin, lastProbe;
    private static Placement predicted;

    private static UUID heldPaper(Minecraft mc) {
        if (mc.player == null || mc.player.isSpectator()) return null;
        var item = mc.player.getMainHandItem();
        var tag = ItemMetadata.copy(item);
        return item.is(BuilderModule.PAPER.get()) && tag != null && tag.read("KraftCityPaper", net.minecraft.core.UUIDUtil.CODEC).isPresent()
            ? tag.read("KraftCityPaper", net.minecraft.core.UUIDUtil.CODEC).orElseThrow() : null;
    }

    static boolean active(Minecraft mc) {
        return token != null && equipped != null && equipped.equals(heldPaper(mc))
            && BuilderClient.preview.getBooleanOr("hasPaper", false)
            && mc.level != null && level == mc.level;
    }

    static boolean editable(Minecraft mc) { return active(mc) && fixed; }

    static boolean matchesHeld(Minecraft mc, CompoundTag tag) {
        return tag.read("paper", net.minecraft.core.UUIDUtil.CODEC).isPresent() && tag.read("paper", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(heldPaper(mc));
    }

    static void deployed() { mode = Mode.VERTICAL; }

    static void unavailable(Minecraft mc, CompoundTag tag) {
        if (matchesHeld(mc,tag)) unavailable = true;
    }

    static void clear() {
        token = null;
        fixed = probing = unavailable = false;
        mode = Mode.VERTICAL;
        distance = EngineerSelection.DEFAULT_DISTANCE;
        candidateOrigin = lastProbe = null;
        quietTicks = predictionTicks = syncAt = 0;
        predicted = null;
    }

    static void logout() {
        clear();
        equipped = null;
        level = null;
    }

    static void preview(Minecraft mc, CompoundTag tag) {
        if (!matchesHeld(mc,tag)) {
            clear();
            return;
        }
        level = mc.level;
        equipped = tag.read("paper", net.minecraft.core.UUIDUtil.CODEC).orElseThrow();
        boolean newPaper = !tag.read("draft", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(token);
        boolean justPlaced = !fixed && tag.getBooleanOr("fixed", false);
        token = tag.read("draft", net.minecraft.core.UUIDUtil.CODEC).orElseThrow();
        fixed = tag.getBooleanOr("fixed", false);
        if (newPaper || justPlaced) mode=Mode.VERTICAL;
        reference=Direction.from2DDataValue(tag.getIntOr("reference", 0));
        front=Direction.from2DDataValue(tag.getIntOr("front", 0));
        predicted = null;
        predictionTicks = 0;
        lastProbe = null;
        probing = false;
    }

    static void tick(Minecraft mc) {
        var paper = heldPaper(mc);
        if (level != mc.level || !Objects.equals(paper,equipped)) {
            if (BuilderClient.preview.getBooleanOr("hasPaper", false)) BuilderClient.clearPreview();
            clear();
            level = mc.level;
            equipped = paper;
            syncAt = mc.player == null ? 0 : mc.player.tickCount+2;
        }
        if (paper != null && token == null && !unavailable && mc.screen == null && mc.player.tickCount>=syncAt) {
            syncAt = mc.player.tickCount+20;
            send(BuilderNetwork.PAPER_SYNC,paper.toString());
        }
        if (!active(mc)) return;
        if (predictionTicks > 0 && --predictionTicks == 0) predicted = null;
        var preliminary = following() && mc.screen == null ? candidate(mc) : null;
        var origin = preliminary == null ? null : preliminary.origin();
        if (!Objects.equals(origin,candidateOrigin)) {
            candidateOrigin = origin;
            quietTicks = 0;
        }
        if (origin == null) {
            if (probing) send(BuilderNetwork.PAPER_PROBE,"-1");
            probing = false;
            lastProbe = null;
            return;
        }
        if (++quietTicks == 6 && !origin.equals(lastProbe)) {
            lastProbe = origin;
            probing = true;
            send(BuilderNetwork.PAPER_PROBE,Integer.toString(Screen.hasControlDown()?distance:0));
        }
    }

    private static boolean following() { return !fixed; }

    private static Placement candidate(Minecraft mc) {
        BlockPos surface;
        if (Screen.hasControlDown()) {
            surface = EngineerSelection.inAir(mc.player.getEyePosition(),mc.player.getViewVector(1),distance);
        } else if (mc.hitResult instanceof BlockHitResult block && block.getType()==HitResult.Type.BLOCK) {
            surface = block.getBlockPos().relative(block.getDirection());
        } else return null;
        var before = BuilderClient.placement();
        return SchematicPlacement.centered(surface,BuilderClient.previewSize(),before.rotation(),before.mirror());
    }

    static Placement displayed(Minecraft mc) {
        if (!active(mc)) return null;
        Placement display;
        if (following() && mc.screen == null) {
            display = candidate(mc);
            if (display == null && fixed) display = BuilderClient.placement();
        } else display = predicted == null ? BuilderClient.placement() : predicted;
        return display != null && SchematicPlacement.positionError(mc.level,display,BuilderClient.previewSize(),
            mc.player.blockPosition()).isEmpty() ? display : null;
    }

    static Direction highlight(Minecraft mc) {
        if(!active(mc)||!fixed||mc.screen!=null)return null;
        return switch(mode){
            case FORWARD -> reference;
            case SIDEWAYS -> reference.getClockWise();
            case VERTICAL -> Direction.UP;
            default -> null;
        };
    }

    static void send(int op, String value) {
        BuilderNetwork.CHANNEL.send(new BuilderNetwork.Command(-1,token==null?NO_DRAFT:token,op,value), net.minecraftforge.network.PacketDistributor.SERVER.noArg());
    }

    @SubscribeEvent public static void wheel(InputEvent.MouseScrollingEvent event) {
        var mc = Minecraft.getInstance();
        double delta = event.getScrollDelta();
        if (!active(mc) || mc.screen != null || !mc.mouseHandler.isMouseGrabbed() || delta == 0
                || BuilderClient.preview.getBooleanOr("confirmed", false)) return;
        if (Screen.hasAltDown()) {
            event.setCanceled(true);
            if (fixed) mode = mode.wheel(delta);
            return;
        }
        int steps = SchematicPlacement.wheelSteps(delta);
        boolean quick = Screen.hasShiftDown() && fixed;
        if (!quick && !Screen.hasControlDown()) return;
        if (following() && !quick) {
            event.setCanceled(true);
            distance = EngineerSelection.distance(distance + steps);
            return;
        }

        var before = predicted == null ? BuilderClient.placement() : predicted;
        var adjustMode = quick && mode != Mode.SIDEWAYS ? Mode.FORWARD : mode;
        event.setCanceled(true);
        var next=SchematicPlacement.adjust(before,BuilderClient.previewSize(),adjustMode,reference,front,quick?steps*4:steps);
        if (next.equals(before)) return;
        if (SchematicPlacement.positionError(mc.level,next,BuilderClient.previewSize(),mc.player.blockPosition()).isEmpty()) {
            predicted = next;
            predictionTicks = 12;
        }
        send(BuilderNetwork.PAPER_ADJUST,adjustMode.ordinal()+","+steps+","+(quick?"1":"0"));
    }

    @SubscribeEvent public static void use(InputEvent.InteractionKeyMappingTriggered event) {
        var mc = Minecraft.getInstance();
        if (!active(mc) || !event.isUseItem() || event.getHand()!=InteractionHand.MAIN_HAND || mc.screen != null
                || Screen.hasShiftDown()||BuilderClient.preview.getBooleanOr("confirmed", false)) return;
        if(mc.hitResult instanceof BlockHitResult block
                &&br.com.kraftcity.builder.BlueprintItem.isBuilderPost(mc.level,block.getBlockPos()))return;
        if(following()&&!Screen.hasControlDown())return;
        event.setCanceled(true);
        event.setSwingHand(false);
        if(following()||Screen.hasAltDown())
            send(BuilderNetwork.PAPER_DEPLOY_AIR,Integer.toString(Screen.hasControlDown()?distance:0));
        else BuilderClient.openPaperPlanning();
    }

    @SubscribeEvent public static void overlay(RenderGuiOverlayEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (!active(mc) || mc.screen != null || mc.options.hideGui || mc.options.renderDebug
                || !event.getOverlay().id().equals(VanillaGuiOverlay.HOTBAR.id())) return;
        if(BuilderClient.preview.getBooleanOr("confirmed", false)){
            draw(event,"Posição confirmada · "+BuilderClient.EDIT_PLACEMENT.getTranslatedKeyMessage().getString()+" para editar",10,KraftGui.TEXT);
            return;
        }
        var display = displayed(mc);
        String state = heldPreviewLabel();
        if (display != null) {
            var size = SchematicPlacement.extent(BuilderClient.previewSize(),display.rotation());
            state += " · " + size.getX()+" × "+size.getY()+" × "+size.getZ()
                + " · " + display.origin().toShortString();
        }
        String hint = !fixed ? (Screen.hasControlDown() ? "Ctrl + roda ajusta a distância · Clique para fixar"
            : "Mire e clique para fixar · Ctrl para posicionar no ar") : switch (mode) {
            case VERTICAL -> "Ctrl + rolagem · Subir ou descer";
            case FORWARD, SIDEWAYS -> "Ctrl + roda move 1 bloco · Shift + roda move 4";
            case ROTATE -> "Ctrl + rolagem · Girar 90° para a direita";
            case MIRROR -> "Ctrl + rolagem · Inverter esquerda e direita";
        };
        draw(event,(fixed?mode.label+" · ":"")+state,10,KraftGui.TEXT);
        draw(event,hint,22,KraftGui.SECONDARY);
        String controls = fixed ? "Alt + roda muda o modo · Alt + clique reposiciona · Shift + clique abre XYZ"
            : "Shift + clique direito abre XYZ";
        if (display != null) {
            var report = BuilderClient.planning;
            if (report.contains("origin") && display.origin().asLong()==report.getLongOr("origin", 0L)) {
                var counts = report.getIntArray("counts").orElseGet(() -> new int[0]);
                String error = report.getStringOr("error", "");
                if (!error.isEmpty()) controls=error;
                else if (counts.length>1) {
                    String detailed=counts[0]+" livres · "+counts[1]+" corretos · "+controls;
                    if(mc.font.width(detailed)<=event.getWindow().getGuiScaledWidth()-16)controls=detailed;
                }
            }
        }
        draw(event,controls,34,KraftGui.SECONDARY);
    }

    private static String heldPreviewLabel() {
        if (following()) return "Prévia";
        return BuilderClient.preview.getBooleanOr("confirmed", false) ? "Planejamento salvo" : "Fixado";
    }

    private static void draw(RenderGuiOverlayEvent.Post event, String label, int y, int color) {
        var font = Minecraft.getInstance().font;
        int width = event.getWindow().getGuiScaledWidth();
        label = KraftGui.fit(font,label,width-16);
        int pixels = font.width(label);
        int x = (width-pixels)/2;
        GuiComponent.fill(event.getPoseStack(),x-4,y-2,x+pixels+4,y+9,0xAF292118);
        font.drawShadow(event.getPoseStack(),label,x,y,color);
    }

    private PaperProjectionClient() {}
}
