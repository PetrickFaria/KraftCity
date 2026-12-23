package br.com.kraftcity.test;

import br.com.kraftcity.builder.Blueprint;
import br.com.kraftcity.builder.BuilderData;
import br.com.kraftcity.builder.BuilderNetwork;
import br.com.kraftcity.employment.*;
import br.com.kraftcity.employment.client.WorkerPose;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.VillagerResidenceEvents;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.io.File;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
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
    private static int readyTicks;
    private static boolean started, finished;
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
                player.teleportTo(level, 10.5,-57.65,10.5,Set.of(),0F,-1F,true);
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
                for(int x=0;x<4;x++)cells.add(new Blueprint.Cell(new BlockPos(x,0,0),Blocks.BRICKS.defaultBlockState()));
                var schema=new Blueprint(UUID.randomUUID(),"Obra de teste",new BlockPos(4,1,1),cells,"visual:progress_hud");
                data.library.put(schema.id,schema);
                var paper=new BuilderData.Paper(UUID.randomUUID(),schema.id,id);
                paper.origin=SITE;
                paper.issued=true;
                paper.confirmed=true;
                data.papers.put(paper.id,paper);
                require(data.start(paper.id,false).equals("Obra iniciada."),"Could not start the construction");
                var job=data.jobs.get(paper.job);
                job.workers.put(worker.getUUID(),0);
                level.setBlockAndUpdate(SITE,Blocks.BRICKS.defaultBlockState());
                job.done.set(0);
                job.paused=true;
                data.setDirty();
                resident=worker.getUUID();
                BuilderNetwork.works(level);
                VillagerResidenceEvents.syncPreviews(player);
            });
            return;
        }
        if (resident==null || !mc.levelRenderer.isSectionCompiledAndVisible(SITE)) return;
        if (mc.level.getEntitiesOfClass(Villager.class,new net.minecraft.world.phys.AABB(SITE).inflate(12),
                worker->worker.getUUID().equals(resident)&&WorkerPose.profession(worker)==Profession.BUILDER).isEmpty()) return;
        ++readyTicks;
        if(readyTicks==30||readyTicks==60||readyTicks==90)
            Screenshot.grab(new File("../build"),"visual-world-progress-"+readyTicks+".png",mc.getMainRenderTarget(),1,message->{});
        if(readyTicks>=110&&IndustryVisualCheck.captureReady("visual-world-progress-90.png")){
            finished = true;
            System.out.println("WORLD_PROGRESS_REAL_CLIENT_CAPTURE_PASSED");
            mc.stop();
        }
    }

    private static void require(boolean result,String detail) {
        if (!result) throw new IllegalStateException(detail);
    }
}
