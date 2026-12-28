package br.com.kraftcity.test;

import br.com.kraftcity.builder.BuilderMenu;
import br.com.kraftcity.client.gui.KraftContainerScreen;
import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.WorkBlock;
import br.com.kraftcity.employment.WorkBlockEntity;
import br.com.kraftcity.employment.WorkModule;
import br.com.kraftcity.employment.WorkerLocator;
import br.com.kraftcity.employment.client.LocateWorkerButton;
import br.com.kraftcity.employment.client.WorkerLocatorView;
import br.com.kraftcity.military.MilitaryRole;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

public final class WorkerLocatorVisualCheck {
    private static final List<Job> JOBS = jobs();
    private static final BlockPos POST = new BlockPos(8,-59,8);
    private static int index, ticks, cooldown, visibleFrames;
    private static boolean hired, seenVacancy, scheduled, clicked, restarting, pictured, finished;
    private static long initialExpiration, finalExpiration;
    private static volatile List<UUID> roster = List.of();

    private record Job(Profession occupation, MilitaryRole role) {}

    private static List<Job> jobs() {
        var jobs = new ArrayList<Job>();
        for (var profession : Profession.values())
            if (profession != Profession.SOLDIER) jobs.add(new Job(profession,null));
        for (var role : MilitaryRole.values())
            if (role != MilitaryRole.KNIGHT) jobs.add(new Job(Profession.SOLDIER,role));
        jobs.add(new Job(Profession.SOLDIER,MilitaryRole.KNIGHT));
        return List.copyOf(jobs);
    }

    private WorkerLocatorVisualCheck() {}

    public static void tick(Minecraft client) {
        if (finished || client.getOverlay()!=null) return;
        if (++ticks>1800) throw new IllegalStateException("Worker locator stalled: job "+index+" hired="+hired
                +" clicked="+clicked+" screen="+client.screen+" expires="+finalExpiration);
        if (cooldown>0) {
            cooldown--;
            return;
        }
        var job=JOBS.get(index);
        if (!scheduled) {
            scheduled=true;
            server(client,player -> prepare(player,job));
            return;
        }
        if (clicked) {
            if (client.screen!=null || roster.isEmpty()) return;
            var worker=selected(job);
            var beam=beams().get(worker);
            if (job.role()!=MilitaryRole.KNIGHT) {
                if (beam==null) return;
                check(beam.expires-System.nanoTime()<=WorkerLocator.DURATION,"Unexpected locator lifetime");
                System.out.println("WORKER_LOCATOR_MENU_PASSED "+job);
                index++;
                ticks=0;
                hired=seenVacancy=scheduled=clicked=false;
                return;
            }
            if (!restarting) {
                if (beam==null) return;
                initialExpiration=beam.expires;
                restarting=true;
                clicked=false;
                cooldown=12;
                server(client,player->WorkBlock.open(player,post(player)));
                return;
            }
            if (finalExpiration==0) {
                if (beam==null || beam.expires<=initialExpiration) return;
                check(beam.expires-System.nanoTime()<=WorkerLocator.DURATION,"Refresh overextended the lifetime");
                finalExpiration=beam.expires;
                server(client,player->moveBehindWall(player,worker));
                return;
            }
            var expected=Vec3.atBottomCenterOf(currentPost().offset(0,3,-3));
            var wall=currentPost().south();
            if (!pictured && beam!=null && beam.position.distanceToSqr(expected)<.04
                    && client.level.getBlockState(wall).is(Blocks.STONE_BRICKS) && ++visibleFrames>=8) {
                pictured=true;
                Screenshot.grab(new File("../build"),"worker-locator-behind-wall.png",client.getMainRenderTarget(),1,message->{});
            }
            if (System.nanoTime()>=finalExpiration+100_000_000L && beam==null) {
                check(pictured,"Moving resident behind the wall was never tracked");
                finished=true;
                System.out.println("WORKER_LOCATOR_ALL_PROFESSIONS_REFRESH_MOVEMENT_EXPIRY_PASSED");
                client.stop();
            }
            return;
        }
        if (!(client.screen instanceof KraftContainerScreen<?> screen)) return;
        var locators=screen.children().stream().filter(LocateWorkerButton.class::isInstance)
                .map(LocateWorkerButton.class::cast).toList();
        if (locators.isEmpty()) {
            screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                    .filter(button->button.getMessage().getString().equals("›")).findFirst().ifPresent(button->{
                        button.onPress(VisualTestInput.CONFIRM);
                        cooldown=6;
                    });
            return;
        }
        if (!hired) {
            check(locators.stream().noneMatch(button->button.active),"Vacant post has an active locator");
            if (!seenVacancy) {
                seenVacancy=true;
                hired=true;
                cooldown=12;
                server(client,player->hire(player,job));
            }
            return;
        }
        int members=job.occupation()==Profession.BUILDER?4:1;
        if (locators.size()!=members || locators.stream().anyMatch(button->!button.active)) return;
        var locate=locators.get(members==4?1:0);
        for (var widget : screen.children()) {
            if (!(widget instanceof Button button) || button==locate || !button.visible) continue;
            check(locate.getX()+locate.getWidth()<=button.getX() || button.getX()+button.getWidth()<=locate.getX()
                    || locate.getY()+locate.getHeight()<=button.getY() || button.getY()+button.getHeight()<=locate.getY(),
                    "Overlapping worker locator in "+job+" and "+button.getMessage().getString());
        }
        locate.onPress(VisualTestInput.CONFIRM);
        clicked=true;
    }

    private static UUID selected(Job job) {
        return roster.get(job.occupation()==Profession.BUILDER?1:0);
    }

    private static BlockPos currentPost() {
        return POST.offset(index%6*18,0,index/6*19);
    }

    private static EmploymentData.Station post(ServerPlayer player) {
        return ((WorkBlockEntity) player.level().getBlockEntity(currentPost())).station();
    }

    private static void prepare(ServerPlayer player, Job job) {
        var level=player.level();
        var position=currentPost();
        level.getGameRules().set(net.minecraft.world.level.gamerules.GameRules.SPAWN_MOBS,false,level.getServer());
        for (var floor : BlockPos.betweenClosed(position.offset(-5,-1,-5),position.offset(5,-1,9)))
            level.setBlockAndUpdate(floor,Blocks.SMOOTH_STONE.defaultBlockState());
        player.teleportTo(level,position.getX()+.5,position.getY()+1,position.getZ()+4.5,Set.of(),180F,2F,true);
        level.setBlockAndUpdate(position,WorkModule.PROFESSIONAL.get(job.occupation).get().defaultBlockState());
        WorkBlock.open(player,post(player));
    }

    private static void hire(ServerPlayer player, Job job) {
        var level=player.level();
        var position=currentPost();
        var home=position.north(4);
        level.setBlockAndUpdate(home,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
        ((ResidentialAnchorBlockEntity) level.getBlockEntity(home)).setDimensions(11,5);
        var ids=new ArrayList<UUID>();
        var station=post(player);
        for (int i=0;i<(job.occupation()==Profession.BUILDER?4:1);i++) {
            var resident=EntityType.VILLAGER.create(level,EntitySpawnReason.COMMAND);
            resident.setAge(0);
            resident.setPos(Vec3.atBottomCenterOf(position.offset(i,0,-1)));
            resident.setNoAi(true);
            level.addFreshEntity(resident);
            check(ResidenceData.get(level).link(level,home,resident).equals("ok"),"Locator fixture home "+job);
            station.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,32));
            String result=job.role==null?Employment.hire(player,station,resident.getUUID(),job.occupation)
                    :Employment.hireMilitary(player,station,resident.getUUID(),job.role);
            check(result.equals("ok"),"Locator fixture hire "+job+" "+result);
            ids.add(resident.getUUID());
        }
        roster=List.copyOf(ids);
        if (job.occupation()==Profession.BUILDER)
            BuilderMenu.open(player,station,null,ids.getFirst(),false,BuilderMenu.SETTINGS);
        else WorkBlock.open(player,station);
    }

    private static void moveBehindWall(ServerPlayer player, UUID worker) {
        var level=player.level();
        var position=currentPost();
        player.teleportTo(level,position.getX()+.5,position.getY()+1,position.getZ()+7.5,Set.of(),180F,-9F,true);
        for (var wall:BlockPos.betweenClosed(position.offset(-3,0,1),position.offset(3,4,1)))
            level.setBlockAndUpdate(wall,Blocks.STONE_BRICKS.defaultBlockState());
        var ledge=position.offset(0,2,-3);
        level.setBlockAndUpdate(ledge,Blocks.SMOOTH_STONE.defaultBlockState());
        if (level.getEntity(worker) instanceof Villager resident) {
            resident.stopRiding();
            resident.setPos(Vec3.atBottomCenterOf(ledge.above()));
        }
    }

    private record Observed(long expires, Vec3 position) {}

    private static Map<UUID,Observed> beams() {
        try {
            var field=WorkerLocatorView.class.getDeclaredField("BEAMS");
            field.setAccessible(true);
            var result=new java.util.HashMap<UUID,Observed>();
            for (var entry:((Map<?,?>)field.get(null)).entrySet()) {
                var beam=entry.getValue();
                var expiration=beam.getClass().getDeclaredMethod("expires");
                var position=beam.getClass().getDeclaredMethod("latest");
                expiration.setAccessible(true);
                position.setAccessible(true);
                result.put((UUID)entry.getKey(),new Observed((long)expiration.invoke(beam),(Vec3)position.invoke(beam)));
            }
            return result;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not inspect the rendered beam state",e);
        }
    }

    private static void server(Minecraft client, Consumer<ServerPlayer> work) {
        var server=client.getSingleplayerServer();
        var player=client.player.getUUID();
        server.execute(()->work.accept(server.getPlayerList().getPlayer(player)));
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new IllegalStateException(reason);
    }
}
