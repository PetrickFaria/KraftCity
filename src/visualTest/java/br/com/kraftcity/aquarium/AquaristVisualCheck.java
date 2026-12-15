package br.com.kraftcity.aquarium;

import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.WorkBlock;
import br.com.kraftcity.employment.WorkBlockEntity;
import br.com.kraftcity.employment.WorkModule;
import br.com.kraftcity.employment.client.WorkScreen;
import br.com.kraftcity.employment.client.WorkerPose;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.io.File;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Exercises the real Forge menu, client clicks and authoritative server queue. */
@Mod.EventBusSubscriber(modid="residenciasaldeoes",value=Dist.CLIENT)
public final class AquaristVisualCheck {
    private static final BlockPos POST=new BlockPos(15,-59,-40);
    private static final BlockPos HOME=new BlockPos(15,-59,-45);
    private static int ticks,stage,readyFrames;
    private static Villager worker;
    private static EmploymentData.Station station;
    private static volatile boolean restored;
    private static volatile int workerEntityId = -1;
    private static boolean swimmingVerified;

    @SubscribeEvent
    public static void captureSwimming(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.END || workerEntityId == -1 || swimmingVerified) return;
        var client = Minecraft.getInstance();
        if (client.level == null || !(client.level.getEntity(workerEntityId) instanceof Villager aquarist)
                || !WorkerPose.aquaristSwimming(aquarist) || aquarist.getY() <= POST.getY()+3.45
                || !client.levelRenderer.isChunkCompiled(POST)) return;
        if (++readyFrames < 4) return;
        Screenshot.grab(new File("../build"),"visual-aquarist-swimming.png",client.getMainRenderTarget(),message->{});
        swimmingVerified = true;
        readyFrames = 0;
        var server = client.getSingleplayerServer();
        var viewer = client.player.getUUID();
        server.execute(() -> {
            worker.setNoAi(true);
            worker.setPos(Vec3.atBottomCenterOf(POST.east(2).above(4)));
            br.com.kraftcity.workforce.WorkforceData.get(server.overworld())
                    .setProgress(worker.getUUID(),Profession.AQUARIST.id(),1,630);
            WorkBlock.open(server.getPlayerList().getPlayer(viewer),station);
        });
    }

    public static boolean tick(Minecraft client) {
        if (stage>=6) return true;
        if (ticks==0 && client.screen!=null) return false;
        var server=client.getSingleplayerServer();
        var viewer=client.player.getUUID();
        if (++ticks==1) server.execute(()->setup(server,viewer));
        if (ticks>400) throw new IllegalStateException("Aquarist menu timed out at step "+stage);
        if (!swimmingVerified) return false;
        if (!(client.screen instanceof WorkScreen screen) || !screen.getMenu().aquaristLayout
                || screen.getMenu().snapshot==null) return false;

        var menu=screen.getMenu();
        var axolotl=screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(button->button.getMessage().getString().startsWith("Axolote")).findFirst().orElse(null);
        if (stage==0 && menu.aquaristAnimal(0)==2) {
            check(axolotl==null && menu.aquaristCapacity()==3 && !menu.getSlot(3).isActive(),
                    "A single axolotl enabled reproduction or extra slots");
            stage=1;
            server.execute(()->{
                station.setItem(1,new ItemStack(Items.AXOLOTL_BUCKET));
                AquaristWork.maintain(server.overworld(),station,worker);
            });
        } else if (stage==1 && axolotl!=null && menu.aquaristQueue(AquaticSpecies.AXOLOTL)==0) {
            if (++readyFrames < 4) return false;
            check(axolotl.getMessage().getString().equals("Axolote"),"Initial button label");
            if (!capture(client,axolotl,false,"visual-aquarist-breeding-idle.png")) return false;
            for (int click=0;click<5;click++) click(screen,axolotl,0);
            stage=2;
            readyFrames=0;
        } else if (stage==2 && axolotl!=null && menu.aquaristQueue(AquaticSpecies.AXOLOTL)==5) {
            if (++readyFrames < 4) return false;
            check(axolotl.getMessage().getString().equals("Axolote (5)"),"Selected button did not show five");
            if (!capture(client,axolotl,true,"visual-aquarist-breeding-queued.png")) return false;
            click(screen,axolotl,1);
            stage=3;
        } else if (stage==3 && axolotl!=null && menu.aquaristQueue(AquaticSpecies.AXOLOTL)==4) {
            for (int click=0;click<5;click++) click(screen,axolotl,1);
            stage=4;
        } else if (stage==4 && axolotl!=null && menu.aquaristQueue(AquaticSpecies.AXOLOTL)==0) {
            check(axolotl.getMessage().getString().equals("Axolote"),"Queue went below zero or retained an active label");
            click(screen,axolotl,0);
            stage=5;
        } else if (stage==5 && menu.aquaristQueue(AquaticSpecies.AXOLOTL)==1) {
            client.player.closeContainer();
            stage=6;
            System.out.println("AQUARIST_REAL_CLIENT_SPECIES_QUEUE_PASSED");
        }
        return stage>=6;
    }

    private static void setup(MinecraftServer server,UUID viewer) {
        var level=server.overworld();
        level.setDayTime(1000);
        level.setWeatherParameters(12000,0,false,false);
        for (var cell:BlockPos.betweenClosed(POST.offset(-2,0,-2),POST.offset(2,3,2))) {
            boolean wall=Math.abs(cell.getX()-POST.getX())==2||Math.abs(cell.getZ()-POST.getZ())==2;
            level.setBlockAndUpdate(cell,wall||cell.getY()==POST.getY()?Blocks.STONE.defaultBlockState():Blocks.WATER.defaultBlockState());
        }
        level.setBlockAndUpdate(HOME,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
        worker=EntityType.VILLAGER.create(level);
        worker.setPos(Vec3.atBottomCenterOf(POST.above()));
        level.addFreshEntity(worker);
        check(ResidenceData.get(level).link(level,HOME,worker).equals("ok"),"Aquarist visual fixture housing");
        var player=server.getPlayerList().getPlayer(viewer);
        level.setBlockAndUpdate(POST.offset(4,2,2),Blocks.STONE.defaultBlockState());
        player.teleportTo(level,POST.getX()+4.5,-56,POST.getZ()+2.5,119,12);
        level.setBlockAndUpdate(POST,WorkModule.INDUSTRIAL.get().defaultBlockState());
        station=((WorkBlockEntity)level.getBlockEntity(POST)).station();
        station.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,10));
        check(Employment.hire(player,station,worker.getUUID(),Profession.AQUARIST).equals("ok"),"Aquarist visual fixture hire");
        station.setItem(0,new ItemStack(Items.AXOLOTL_BUCKET));
        AquaristWork.maintain(level,station,worker);
        AquaristWork.state(station).putBoolean("surface",true);
        workerEntityId=worker.getId();
    }

    public static boolean restored() { return restored; }

    public static void verifyRestore(ServerLevel level) {
        if (restored) return;
        level.setChunkForced(POST.getX() >> 4, POST.getZ() >> 4, true);
        if (!(level.getBlockEntity(POST) instanceof WorkBlockEntity block)) return;
        var saved = block.station();
        if (AquariumAnimals.caredFor(level, saved) < 2) return;
        check(saved.profession==Profession.AQUARIST && AquaristWork.pending(saved,AquaticSpecies.AXOLOTL)==1
                && saved.getItem(AquaristWork.EMPTY_BUCKETS).getCount()==2
                && br.com.kraftcity.workforce.WorkforceData.get(level).progress(saved.worker,Profession.AQUARIST.id()).xp()==630,
                "Aquarist lost the queue, bucket outputs or career progress on restart");
        restored=true;
        level.setChunkForced(POST.getX() >> 4, POST.getZ() >> 4, false);
        System.out.println("AQUARIST_LINKS_QUEUE_WORLD_RESTART_PASSED");
    }

    private static void click(WorkScreen screen,Button button,int mouse) {
        double x=button.x+button.getWidth()/2.0,y=button.y+button.getHeight()/2.0;
        check(screen.mouseClicked(x,y,mouse),"Real client click was not handled");
        screen.mouseReleased(x,y,mouse);
    }

    private static boolean capture(Minecraft client,Button button,boolean queued,String name) {
        try(var frame=Screenshot.takeScreenshot(client.getMainRenderTarget())) {
            double scaleX=frame.getWidth()/(double)client.getWindow().getGuiScaledWidth();
            double scaleY=frame.getHeight()/(double)client.getWindow().getGuiScaledHeight();
            int sample=frame.getPixelRGBA((int)((button.x+5.5)*scaleX),(int)((button.y+8.5)*scaleY));
            int red=sample&255,green=(sample>>8)&255,blue=(sample>>16)&255;
            boolean valid=queued ? green>red+12&&green>blue+12
                    : Math.abs(red-green)<10&&Math.abs(blue-green)<10&&green>35;
            if(!valid)return false;
        }
        Screenshot.grab(new File("../build"),name,client.getMainRenderTarget(),message->{});
        return true;
    }

    private static void check(boolean condition,String failure) {
        if(!condition) throw new IllegalStateException(failure);
    }

    private AquaristVisualCheck() {}
}
