package br.com.kraftcity.test;

import br.com.kraftcity.builder.Blueprint;
import br.com.kraftcity.builder.BuilderData;
import br.com.kraftcity.builder.BuilderNetwork;
import br.com.kraftcity.employment.*;
import br.com.kraftcity.employment.client.WorkerPose;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.VillagerResidenceEvents;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

public final class ProgressHudVisualCheck {
    private static final BlockPos SITE = new BlockPos(10,-58,17);
    private static final BlockPos POST = new BlockPos(13,-59,16);
    private record View(String name, double x, double z, boolean occluded) {}
    private static final List<View> VIEWS = List.of(new View("south-near", 0, 6, false),
            new View("southwest", -7, 7, false), new View("southeast", 8, 5, false),
            new View("south-far", 0, 22, false), new View("south-with-wall", 0, 6, true));
    private static final VisualFrameProbe PROBE = new VisualFrameProbe();
    private static int readyTicks, viewIndex;
    private static boolean started, finished;
    private static volatile Vec3 progressLabel;
    private static volatile UUID resident;

    public static void tick(Minecraft mc) {
        if (finished) return;
        if (!started) {
            started = true;
            var server = mc.getSingleplayerServer();
            var id = mc.player.getUUID();
            server.execute(() -> {
                var level = server.overworld();
                var player = server.getPlayerList().getPlayer(id);
                for (var pos : BlockPos.betweenClosed(SITE.offset(-8,-1,-9),SITE.offset(9,-1,4)))
                    level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
                player.setGameMode(GameType.CREATIVE);
                player.getAbilities().flying = true;
                player.onUpdateAbilities();
                player.teleportTo(level, 10.5,-57.65,23.5,Set.of(),180F,12F,true);
                level.setDayTime(3000);
                var home = new BlockPos(3,-59,19);
                level.setBlockAndUpdate(home, ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
                level.setBlockAndUpdate(POST, WorkModule.BUILDER.get().defaultBlockState());
                var station = ((WorkBlockEntity)level.getBlockEntity(POST)).station();
                var worker = Objects.requireNonNull(EntityType.VILLAGER.create(level, EntitySpawnReason.COMMAND));
                worker.setAge(0);
                worker.setVillagerData(worker.getVillagerData().withProfession(worker.registryAccess(),VillagerProfession.NONE));
                worker.setNoAi(true);
                worker.setCustomName(Component.literal("Aldeão"));
                worker.setCustomNameVisible(true);
                worker.setPos(Vec3.atBottomCenterOf(new BlockPos(8,-58,15)));
                level.addFreshEntity(worker);
                require(ResidenceData.get(level).link(level,home,worker).equals("ok"),"Could not link the resident");
                station.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,10));
                require(Employment.hire(player,station,worker.getUUID(),Profession.BUILDER).equals("ok"),"Could not hire the builder");
                var data=BuilderData.get(level);
                var cells=new ArrayList<Blueprint.Cell>();
                for (int x = 0; x < 4; x++) for (int y = 0; y < 3; y++) {
                    var at = new BlockPos(x, y, 0);
                    cells.add(new Blueprint.Cell(at, Blocks.BRICKS.defaultBlockState()));
                    level.setBlockAndUpdate(SITE.offset(at), Blocks.BRICKS.defaultBlockState());
                }
                var schema=new Blueprint(UUID.randomUUID(),"Obra de teste",new BlockPos(4,3,1),cells,"visual:progress_hud");
                data.library.put(schema.id,schema);
                var paper=new BuilderData.Paper(UUID.randomUUID(),schema.id,id);
                paper.origin=SITE;
                paper.issued=true;
                paper.confirmed=true;
                data.papers.put(paper.id,paper);
                require(data.start(paper.id,false).equals("Obra iniciada."),"Could not start the construction");
                var job=data.jobs.get(paper.job);
                job.workers.put(worker.getUUID(),0);
                job.done.set(0, 6);
                job.paused=true;
                data.setDirty();
                resident=worker.getUUID();
                progressLabel = schema.labelCenter(job.origin, job.rotation, job.mirror);
                positionView(player, progressLabel, VIEWS.getFirst());
                BuilderNetwork.works(level);
                VillagerResidenceEvents.syncPreviews(player);
            });
            return;
        }
        if (resident==null || !mc.levelRenderer.isSectionCompiledAndVisible(SITE)) return;
        if (mc.level.getEntitiesOfClass(Villager.class,new net.minecraft.world.phys.AABB(SITE).inflate(12),
                worker->worker.getUUID().equals(resident)&&WorkerPose.profession(worker)==Profession.BUILDER).isEmpty()) return;
        var view = VIEWS.get(viewIndex);
        if (++readyTicks < 45) return;
        require(readyTicks < 250, "Unexpected construction bar visibility at " + view.name());
        if (!PROBE.check(mc, frame -> {
            int green = 0;
            for (int y = frame.getHeight() * 46 / 100; y < frame.getHeight() * 56 / 100; y++) {
                for (int x = frame.getWidth() * 48 / 100; x < frame.getWidth() * 63 / 100; x++) {
                    int abgr = br.com.kraftcity.client.GeneratedTextures.pixelAbgr(frame, x, y);
                    int r = abgr & 255, g = abgr >> 8 & 255, b = abgr >> 16 & 255;
                    if (g >= r + 32 && g >= b + 25 && g > 110) green++;
                }
            }
            if (view.occluded() ? green != 0 : green < 6) return false;
            VisualFrameProbe.save(frame, "visual-world-progress-" + view.name() + ".png");
            return true;
        })) return;
        System.out.println("WORLD_PROGRESS_VIEW_PASSED " + view.name());
        if (++viewIndex == VIEWS.size()) {
            finished = true;
            System.out.println("WORLD_PROGRESS_REAL_CLIENT_CAPTURE_PASSED");
            mc.stop();
            return;
        }
        readyTicks = 0;
        var next = VIEWS.get(viewIndex);
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        server.execute(() -> positionView(server.getPlayerList().getPlayer(id), progressLabel, next));
    }

    private static void positionView(net.minecraft.server.level.ServerPlayer player, Vec3 label, View view) {
        var level = player.level();
        if (view.occluded()) {
            var center = BlockPos.containing(label).south(3);
            for (var at : BlockPos.betweenClosed(center.offset(-3,-2,0), center.offset(3,3,0)))
                level.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
        }
        var eye = label.add(view.x(), 1.65, view.z());
        var delta = label.subtract(eye);
        float yaw = (float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90);
        float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, Math.hypot(delta.x, delta.z)));
        player.teleportTo(level, eye.x, eye.y - player.getEyeHeight(), eye.z, Set.of(), yaw, pitch, true);
    }

    private static void require(boolean result,String detail) {
        if (!result) throw new IllegalStateException(detail);
    }
}
