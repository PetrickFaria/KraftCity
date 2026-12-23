package br.com.kraftcity.aquarium;

import net.neoforged.fml.common.EventBusSubscriber;

import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.WorkBlock;
import br.com.kraftcity.employment.WorkBlockEntity;
import br.com.kraftcity.employment.WorkModule;
import br.com.kraftcity.employment.client.LevelPaymentScreen;
import br.com.kraftcity.employment.client.WorkScreen;
import br.com.kraftcity.employment.client.WorkerPose;
import br.com.kraftcity.workforce.WorkforceData;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.io.File;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;

/** Exercises the real Forge menu, client clicks and authoritative server queue. */
@EventBusSubscriber(modid="residenciasaldeoes",value=Dist.CLIENT)
public final class AquaristVisualCheck {
    private static final BlockPos POST=new BlockPos(15,-59,-40);
    private static final BlockPos HOME=new BlockPos(15,-59,-45);
    private static int ticks,stage,readyFrames,motionStage;
    private static int lastStep = -1, lastAdvance;
    private static Villager worker;
    private static EmploymentData.Station station;
    private static volatile boolean restored;
    private static volatile int workerEntityId = -1;
    private static boolean swimmingVerified;
    private static boolean horizontalCaptured;
    private static Vec3 horizontalStart;
    private static double floatingFirstY;
    private static UUID firstAnimal;
    private static volatile boolean collected, returned;

    @SubscribeEvent
    public static void captureSwimming(net.neoforged.neoforge.client.event.RenderFrameEvent.Post event) {
        if (workerEntityId == -1 || swimmingVerified) return;
        var client = Minecraft.getInstance();
        if (client.level == null || !(client.level.getEntity(workerEntityId) instanceof Villager aquarist)
                || WorkerPose.profession(aquarist)!=Profession.AQUARIST || !client.levelRenderer.isSectionCompiledAndVisible(POST)) return;
        boolean swimming=WorkerPose.aquaristSwimming(aquarist);
        boolean upright=Math.abs(WorkerPose.aquaristTilt(aquarist,1))<1;
        double height=aquarist.getY()-POST.getY();
        var server = client.getSingleplayerServer();
        var viewer = client.player.getUUID();
        if (motionStage>=3 && !horizontalCaptured && swimming) {
            Vec3 travel=aquarist.position().subtract(horizontalStart);
            if (travel.horizontalDistanceSqr()>.01) {
                screenshot(client,"visual-aquarist-horizontal.png");
                horizontalCaptured=true;
            }
        }
        if (motionStage==0 && !swimming && upright && height<1.1 && Math.abs(aquarist.getX()-POST.getX()-.5)<.1) {
            if (++readyFrames<4) return;
            screenshot(client,"visual-aquarist-bottom.png");
            server.execute(()->AquaristWork.state(station).putInt("phase_elapsed",AquaristWork.PHASE_TICKS-1));
        } else if (motionStage==1 && swimming && height>2 && height<6) {
            screenshot(client,"visual-aquarist-swimming.png");
        } else if (motionStage==2 && !swimming && upright && WorkerPose.aquaristFloating(aquarist) && height>6.4) {
            var water=POST.above(7);
            double waterline=water.getY()+client.level.getFluidState(water).getHeight(client.level,water);
            double depth=(waterline-aquarist.getY())/aquarist.getBbHeight();
            // The floating pose packet can arrive before the entity finishes interpolating to the waterline.
            if(!WorkerPose.usesWorkArms(aquarist)||depth<=.38||depth>=.62)return;
            if(readyFrames++==0){
                floatingFirstY=aquarist.getY();
                screenshot(client,"visual-aquarist-floating.png");
            }
            if(Math.abs(aquarist.getY()-floatingFirstY)<.045)return;
            screenshot(client,"visual-aquarist-floating-stroke.png");
            System.out.println("AQUARIST_REAL_CLIENT_FLOATING_STROKE_PASSED");
            // Use the server fixture's departure point even when a slow client skips its first frame.
            horizontalStart=Vec3.atBottomCenterOf(POST.east(4).above(7)).add(0,.55,0);
            server.execute(()->{
                // Let a software renderer observe the dive before the worker reaches the bottom.
                server.tickRateManager().setTickRate(5.0F);
                worker.setPos(horizontalStart);
                AquaristWork.state(station).putBoolean("surface",false);
                AquaristWork.state(station).putInt("phase_elapsed",0);
            });
        } else if (motionStage==3 && swimming && height>2 && height<5) {
            screenshot(client,"visual-aquarist-diving.png");
            server.execute(() -> server.tickRateManager().setTickRate(20.0F));
        } else if (motionStage==4 && !swimming && !WorkerPose.aquaristFloating(aquarist) && upright && height<1.1) {
            check(horizontalCaptured,"Horizontal movement did not receive an aquatic pose");
            swimmingVerified=true;
            server.execute(() -> {
                // Keep the stationary menu fixture on the rim while the rest of the client suite runs.
                worker.setNoAi(true);
                worker.setPos(Vec3.atBottomCenterOf(POST.west(2).above(8)));
                WorkforceData.get(server.overworld())
                        .setProgress(worker.getUUID(),Profession.AQUARIST.id(),1,630);
                var player=server.getPlayerList().getPlayer(viewer);
                player.teleportTo(server.overworld(),POST.getX()+4.5,-56,POST.getZ()+3.5, java.util.Set.of(),128,12, true);
                WorkBlock.open(player,station);
            });
        } else return;
        motionStage++;
        readyFrames=0;
    }

    private static String poseDiagnostic(Minecraft client) {
        if (client.level == null) return "client world unavailable";
        var entity = client.level.getEntity(workerEntityId);
        if (!(entity instanceof Villager aquarist)) {
            return "resident " + workerEntityId + " was not tracked, player=" + client.player.position();
        }
        return "position=" + aquarist.position() + ", pose=" + WorkerPose.profession(aquarist)
            + ", swimming=" + WorkerPose.aquaristSwimming(aquarist) + ", floating=" + WorkerPose.aquaristFloating(aquarist)
            + ", tilt=" + WorkerPose.aquaristTilt(aquarist, 1)
            + ", sectionReady=" + client.levelRenderer.isSectionCompiledAndVisible(POST);
    }

    private static void screenshot(Minecraft client,String name) {
        Screenshot.grab(new File("../build"), name, client.getMainRenderTarget(), 1, message -> {});
    }

    private static volatile boolean setupScheduled;

    public static boolean tick(Minecraft client) {
        if (stage>=14) return true;
        if (ticks==0 && client.screen!=null) return false;
        var server=client.getSingleplayerServer();
        var viewer=client.player.getUUID();
        var nearPost = new Vec3(POST.getX()+6.5, POST.getY()+4, POST.getZ()+2.5);
        if (++ticks == 1) {
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(viewer);
                // Hold the viewer in reach while a new chunk finishes building on the client.
                server.overworld().setBlockAndUpdate(BlockPos.containing(nearPost).below(), Blocks.STONE.defaultBlockState());
                check(player.teleportTo(server.overworld(), nearPost.x, nearPost.y, nearPost.z, java.util.Set.of(),
                    111, 12, true), "Could not move the client to the aquarium fixture");
            });
        }
        if (!setupScheduled && ticks % 4 == 0 && client.player.distanceToSqr(nearPost) < 4
                && client.levelRenderer.isSectionCompiledAndVisible(POST)) {
            server.execute(() -> {
                var level = server.overworld();
                if (setupScheduled || !level.isPositionEntityTicking(POST)
                        || !level.isPositionEntityTicking(POST.east(5))) return;
                setupScheduled = true;
                setup(server, viewer);
            });
        }
        // A menu packet may need another server tick even when the client has
        // used the original budget animating and capturing the preceding poses.
        int step = swimmingVerified ? motionStage + 1 + stage : motionStage;
        if (step != lastStep) {
            lastStep = step;
            lastAdvance = ticks;
        }
        if (ticks - lastAdvance > 400) {
            var queue = client.screen instanceof WorkScreen screen
                ? screen.getMenu().aquaristQueue(AquaticSpecies.AXOLOTL) : -1;
            throw new IllegalStateException(swimmingVerified ? "Aquarist menu timed out at step " + stage + ", queue=" + queue
                + ", screen=" + client.screen
                : "Aquarist did not render the required swimming pose at step " + motionStage + ": "
                    + poseDiagnostic(client));
        }
        if (!swimmingVerified) return false;
        if (stage>=9&&stage<=12) {
            tickPayment(client);
            return false;
        }
        if (!(client.screen instanceof WorkScreen screen) || !screen.getMenu().aquaristLayout
                || screen.getMenu().snapshot==null) return false;

        var menu=screen.getMenu();
        var axolotl=screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(button->button.getMessage().getString().startsWith("Axolote")).findFirst().orElse(null);
        if (stage==0 && menu.aquaristAnimal(0)==2) {
            check(axolotl==null && menu.aquaristCapacity()==3 && !menu.getSlot(3).isActive()
                            && menu.getSlot(0).getItem().is(Items.AXOLOTL_BUCKET) && menu.slots.size()==52,
                    "A single axolotl enabled reproduction or extra slots");
            stage=1;
            server.execute(()->{
                station.setItem(1,new ItemStack(Items.AXOLOTL_BUCKET));
                AquaristWork.maintain(server.overworld(),station,worker);
            });
        } else if (stage==1 && axolotl!=null && menu.aquaristQueue(AquaticSpecies.AXOLOTL)==0) {
            if (++readyFrames < 4) return false;
            check(axolotl.getMessage().getString().equals("Axolote"),"Initial button label");
            if (!capture(client,screen,axolotl,false,"visual-aquarist-breeding-idle.png")) return false;
            for (int click=0;click<5;click++) click(screen,axolotl,0);
            stage=2;
            readyFrames=0;
        } else if (stage==2 && axolotl!=null && menu.aquaristQueue(AquaticSpecies.AXOLOTL)==5) {
            if (++readyFrames < 4) return false;
            check(axolotl.getMessage().getString().equals("Axolote (5)"),"Selected button did not show five");
            if (!capture(client,screen,axolotl,true,"visual-aquarist-breeding-queued.png")) return false;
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
            client.gameMode.handleInventoryMouseClick(menu.containerId,0,0,ClickType.PICKUP,client.player);
            stage=6;
        } else if (stage==6 && menu.getSlot(0).getItem().isEmpty() && menu.getCarried().is(Items.AXOLOTL_BUCKET)
                && axolotl==null) {
            server.execute(()->collected=server.overworld().getEntity(firstAnimal)==null);
            if (!collected) return false;
            client.gameMode.handleInventoryMouseClick(menu.containerId,0,0,ClickType.PICKUP,client.player);
            stage=7;
        } else if (stage==7 && menu.getSlot(0).getItem().is(Items.AXOLOTL_BUCKET) && menu.getCarried().isEmpty()
                && menu.aquaristQueue(AquaticSpecies.AXOLOTL)==1) {
            server.execute(()->returned=server.overworld().getEntity(firstAnimal)!=null
                    && AquariumAnimals.link(station,0).read("animal", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(firstAnimal));
            if (!returned) return false;
            System.out.println("AQUARIST_REAL_CLIENT_SPECIES_QUEUE_PASSED");
            System.out.println("AQUARIST_REAL_CLIENT_BUCKET_ROUND_TRIP_PASSED");
            click(screen,button(screen,"›"),0);
            check(button(screen,"Aumentar Nível").active,"The paid upgrade still requires care XP");
            server.execute(()->{
                WorkforceData.get(server.overworld()).setProgress(worker.getUUID(),Profession.AQUARIST.id(),
                        1,0);
                var inventory=server.getPlayerList().getPlayer(viewer).getInventory();
                inventory.setItem(9,new ItemStack(Items.EMERALD,9));
                inventory.setItem(10,new ItemStack(Items.EMERALD));
            });
            stage=8;
        } else if(stage==8&&menu.snapshot.xp()==0){
            var upgrade=button(screen,"Aumentar Nível");
            check(upgrade.active&&menu.snapshot.level()==1,"Paid upgrade must be active at Lv1 with zero XP");
            click(screen,upgrade,0);
            stage=9;
        } else if(stage==13&&menu.snapshot.level()==2&&menu.aquaristCapacity()==5){
            check(menu.getSlot(4).isActive()&&!menu.getSlot(5).isActive()
                            &&menu.snapshot.xp()==0
                            &&menu.aquaristQueue(AquaticSpecies.AXOLOTL)==1
                            &&menu.getSlot(0).getItem().is(Items.AXOLOTL_BUCKET)
                            &&menu.getSlot(1).getItem().is(Items.AXOLOTL_BUCKET)
                            &&client.player.getInventory().getItem(9).isEmpty()
                            &&client.player.getInventory().getItem(10).isEmpty(),
                    "Paid upgrade lost links or XP, kept the emeralds, or did not unlock two slots");
            screenshot(client,"visual-aquarist-paid-level.png");
            client.player.closeContainer();
            stage=14;
            System.out.println("AQUARIST_PAID_LEVEL_AND_CAPACITY_GRAPHICAL_PASSED");
        }
        return stage>=14;
    }

    private static void tickPayment(Minecraft client) {
        if(!(client.screen instanceof LevelPaymentScreen screen))return;
        var menu=screen.getMenu();
        var confirm=button(screen,"Confirmar");
        if(stage==9&&menu.experience()==0&&menu.getSlot(1).getItem().getCount()==9){
            check(screen.levelLabel().equals("Atual Lv1 → Próximo Lv2")&&screen.progressLabel().equals("Cuidado 0%")
                    &&client.font.width(screen.progressLabel())<=156
                    &&menu.deposited()==0&&!confirm.active,"Client did not distinguish current level, goal and deposited funds");
            client.gameMode.handleInventoryMouseClick(menu.containerId,1,0,ClickType.QUICK_MOVE,client.player);
            stage=10;
        }else if(stage==10&&menu.deposited()==9){
            check(!confirm.active,"Nine emeralds enabled payment");
            client.gameMode.handleInventoryMouseClick(menu.containerId,2,0,ClickType.QUICK_MOVE,client.player);
            stage=11;
        }else if(stage==11&&menu.deposited()==10&&confirm.active){
            click(screen,confirm,0);
            stage=12;
        }else if(stage==12&&menu.current()==2){
            check(menu.experience()==0&&menu.deposited()==0&&!confirm.active
                    &&screen.levelLabel().equals("Atual Lv2 → Próximo Lv3"),
                    "Second checkout has stale funds or an incorrect level after the purchase");
            click(screen,button(screen,"Cancelar"),0);
            stage=13;
        }
    }

    private static void setup(MinecraftServer server,UUID viewer) {
        var level=server.overworld();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
        level.setWeatherParameters(12000,0,false,false);
        for (var cell:BlockPos.betweenClosed(POST.offset(-2,0,-2),POST.offset(5,7,2))) {
            boolean wall=cell.getX()==POST.getX()-2||cell.getX()==POST.getX()+5||Math.abs(cell.getZ()-POST.getZ())==2;
            level.setBlockAndUpdate(cell,wall?Blocks.GLASS.defaultBlockState():cell.getY()==POST.getY()?Blocks.STONE.defaultBlockState():Blocks.WATER.defaultBlockState());
        }
        level.setBlockAndUpdate(HOME,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
        worker=net.minecraft.world.entity.EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        worker.setPos(Vec3.atBottomCenterOf(POST.east().above()).add(0,.03,0));
        check(level.addFreshEntity(worker), "Aquarist visual fixture could not spawn the worker");
        check(ResidenceData.get(level).link(level,HOME,worker).equals("ok"),"Aquarist visual fixture housing");
        var player=server.getPlayerList().getPlayer(viewer);
        level.setBlockAndUpdate(POST.offset(4,2,3),Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(POST.offset(11,3,4),Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(POST,WorkModule.INDUSTRIAL.get().defaultBlockState());
        station=((WorkBlockEntity)level.getBlockEntity(POST)).station();
        station.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,10));
        var hired = Employment.hire(player, station, worker.getUUID(), Profession.AQUARIST);
        check(hired.equals("ok"), "Aquarist visual fixture hire: " + hired
            + ", player=" + player.position() + ", worker loaded=" + (level.getEntity(worker.getUUID()) == worker));
        player.teleportTo(level,POST.getX()+11.5,POST.getY()+4,POST.getZ()+4.5, java.util.Set.of(),114,8, true);
        station.setItem(0,new ItemStack(Items.AXOLOTL_BUCKET));
        AquaristWork.maintain(level,station,worker);
        firstAnimal=AquariumAnimals.link(station,0).read("animal", net.minecraft.core.UUIDUtil.CODEC).orElseThrow();
        workerEntityId=worker.getId();
    }

    public static boolean restored() { return restored; }

    public static void verifyRestore(ServerLevel level) {
        if (restored) return;
        level.setChunkForced(POST.getX() >> 4, POST.getZ() >> 4, true);
        if (!(level.getBlockEntity(POST) instanceof WorkBlockEntity block)) return;
        var saved = block.station();
        if (AquariumAnimals.caredFor(level, saved) < 2) return;
        var progress=WorkforceData.get(level).progress(saved.worker,Profession.AQUARIST.id());
        check(saved.profession==Profession.AQUARIST && AquaristWork.pending(saved,AquaticSpecies.AXOLOTL)==1
                && AquariumBuckets.represents(saved.getItem(0),AquariumAnimals.link(saved,0).read("animal", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())
                && AquariumBuckets.represents(saved.getItem(1),AquariumAnimals.link(saved,1).read("animal", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())
                && saved.getItem(16).isEmpty()
                && progress.level()==2 && progress.xp()==0,
                "Aquarist lost the queue, bucket outputs or career progress on restart");
        restored=true;
        level.setChunkForced(POST.getX() >> 4, POST.getZ() >> 4, false);
        System.out.println("AQUARIST_LINKS_QUEUE_WORLD_RESTART_PASSED");
    }

    private static Button button(Screen screen,String label) {
        return screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(button->button.getMessage().getString().equals(label)).findFirst().orElseThrow();
    }

    private static void click(Screen screen,Button button,int mouse) {
        double x=button.getX()+button.getWidth()/2.0,y=button.getY()+button.getHeight()/2.0;
        if (screen instanceof br.com.kraftcity.client.gui.KraftContainerScreen<?> panel) {
            x = panel.screenX(x);
            y = panel.screenY(y);
        }
        check(screen.mouseClicked(br.com.kraftcity.test.VisualTestInput.mouse(x, y, mouse), false),"Real client click was not handled");
        screen.mouseReleased(br.com.kraftcity.test.VisualTestInput.mouse(x, y, mouse));
    }

    private static final br.com.kraftcity.test.VisualFrameProbe FRAME = new br.com.kraftcity.test.VisualFrameProbe();

    private static boolean capture(Minecraft client, WorkScreen screen, Button button, boolean queued, String name) {
        return FRAME.check(client, frame -> {
            double scaleX=frame.getWidth()/(double)client.getWindow().getGuiScaledWidth();
            double scaleY=frame.getHeight()/(double)client.getWindow().getGuiScaledHeight();
            int sample=br.com.kraftcity.client.GeneratedTextures.pixelAbgr(frame, (int)(screen.screenX(button.getX()+5.5)*scaleX), (int)(screen.screenY(button.getY()+8.5)*scaleY));
            int red=sample&255,green=(sample>>8)&255,blue=(sample>>16)&255;
            boolean valid=queued ? green>red+12&&green>blue+12
                    : Math.abs(red-green)<10&&Math.abs(blue-green)<10&&green>35;
            if(!valid)return false;
            br.com.kraftcity.test.VisualFrameProbe.save(frame, name);
            return true;
        });
    }

    private static void check(boolean condition,String failure) {
        if(!condition) throw new IllegalStateException(failure);
    }

    private AquaristVisualCheck() {}
}
