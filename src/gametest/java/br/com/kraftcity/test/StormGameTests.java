package br.com.kraftcity.test;

import br.com.kraftcity.compat.WorkerActor;
import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.WorkBlockEntity;
import br.com.kraftcity.employment.WorkModule;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity;
import br.com.residenciasaldeoes.data.ResidenceData;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraftforge.gametest.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.listener.Priority;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.gametest.GameTestNamespace;
import net.minecraftforge.gametest.GameTestDontPrefix;

@GameTestNamespace("residenciasaldeoes")
@GameTestDontPrefix
@Mod.EventBusSubscriber(modid="residenciasaldeoes")
public final class StormGameTests {
    private record Resident(Villager villager, ResidenceData.Home home, Profession profession) {}
    private static final String RETURN_ACTIVE="residenciasaldeoes_home_return_active";
    private static Sample sample;

    private static void check(boolean condition,String message){if(!condition)throw new GameTestAssertException(net.minecraft.network.chat.Component.literal(message), 0);}

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=540,environment="residenciasaldeoes:batch/storm_professional_matrix")
    public static void every_civilian_profession_walks_home_in_thunder(GameTestHelper helper){
        var area=new IsolatedGameTestArea(helper,new BlockPos(28672,0,-28672));
        var origin=helper.absolutePos(new BlockPos(8,8,8)).offset(area.offset);
        warmGrid(area,origin,4,4);
        area.whenReady(helper,()->{
            var level=helper.getLevel();
            var professions=Arrays.stream(Profession.values()).filter(job->job!=Profession.SOLDIER).toList();
            var workers=new ArrayList<Resident>();
            weather(level,false,false);
            br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
            for(int index=0;index<professions.size();index++){
                var home=origin.offset(index%4*18,0,index/4*18);
                workers.add(placeResidents(level,home,1,professions.get(index)).get(0));
            }
            weather(level,true,true);
            helper.startSequence().thenWaitUntil(()->{
                var missing=workers.stream().filter(worker->!home(worker)).map(worker->worker.profession()+"@"+worker.villager().blockPosition()).toList();
                check(missing.isEmpty(),"Workers still outside their own shelters: "+missing);
            }).thenIdle(25).thenExecute(()->{
                check(workers.stream().allMatch(StormGameTests::home),"A civilian left the shelter before the storm ended");
                weather(level,false,false);
                workers.forEach(worker->worker.villager().discard());
                area.release();
            }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=660,environment="residenciasaldeoes:batch/storm_load_profile")
    public static void fifty_residents_walk_home_without_a_teleport(GameTestHelper helper){
        var area=new IsolatedGameTestArea(helper,new BlockPos(30720,0,-27648));
        var origin=helper.absolutePos(new BlockPos(8,8,8)).offset(area.offset);
        warmGrid(area,origin,4,2);
        area.whenReady(helper,()->{
            var level=helper.getLevel();
            weather(level,false,false);
            br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
            var workers=new ArrayList<Resident>();
            for(int index=0;index<8;index++)
                workers.addAll(placeResidents(level,origin.offset(index%4*18,0,index/4*18),Math.min(7,50-workers.size()),null));
            sample=new Sample(level,workers);
            var measurement=sample;
            helper.startSequence().thenIdle(50).thenExecute(()->{
                measurement.phase=1;
                weather(level,true,true);
            }).thenIdle(45).thenExecute(()->measurement.phase=2)
                .thenIdle(340).thenExecute(()->{
                    measurement.report();
                    check(workers.stream().allMatch(StormGameTests::home),"Storm return count: "+workers.stream().filter(StormGameTests::home).count()+"/50");
                    check(measurement.longestStep<1.25,"A resident jumped "+measurement.longestStep+" blocks in one tick");
                    measurement.phase=3;
                    weather(level,false,false);
                }).thenIdle(45).thenExecute(()->{
                    measurement.report();
                    sample=null;
                    workers.forEach(worker->worker.villager().discard());
                    area.release();
                }).thenSucceed();
        });
    }

    private static void warmGrid(IsolatedGameTestArea area,BlockPos origin,int width,int rows){
        for(int x=-8;x<=width*18+8;x+=8)
            for(int z=-8;z<=rows*18+8;z+=8)area.include(origin.offset(x,0,z));
    }

    private static List<Resident> placeResidents(ServerLevel level,BlockPos home,int count,Profession job){
        for(var floor:BlockPos.betweenClosed(home.offset(-7,0,-7),home.offset(12,0,7)))
            level.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(home,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
        ((ResidentialAnchorBlockEntity)level.getBlockEntity(home)).setDimensions(15,25);
        for(var ceiling:BlockPos.betweenClosed(home.offset(-7,4,-7),home.offset(7,4,7)))
            level.setBlockAndUpdate(ceiling,Blocks.STONE.defaultBlockState());
        var residents=new ArrayList<Resident>();
        for(int slot=0;slot<count;slot++){
            var start=home.offset(11,1,slot-3);
            var worker=net.minecraft.world.entity.EntityTypes.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            check(worker!=null,"Could not create isolated resident");
            worker.setPos(Vec3.atBottomCenterOf(start));
            worker.setPersistenceRequired();
            worker.setAge(0);
            worker.setVillagerData(worker.getVillagerData().withProfession(worker.registryAccess(), net.minecraft.world.entity.npc.villager.VillagerProfession.NONE));
            worker.setPermanentlyInvulnerable(true);
            check(level.addFreshEntity(worker)&&level.getEntity(worker.getUUID())==worker,"Resident is outside its loaded test corridor: "+start);
            check(ResidenceData.get(level).link(level,home,worker).equals("ok"),"Could not link resident "+slot+" at "+home);
            if(job!=null){
                var post=start.below().west();
                level.setBlockAndUpdate(post,WorkModule.generic(job.sector).defaultBlockState());
                var station=((WorkBlockEntity)level.getBlockEntity(post)).station();
                var player=WorkerActor.get(level,new GameProfile(UUID.randomUUID(),"StormGameTest"));
                player.setPos(Vec3.atBottomCenterOf(start));
                station.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,64));
                var result=Employment.hire(player,station,worker.getUUID(),job);
                check(result.equals("ok"),"Could not hire "+job+": "+result+" at "+post
                        +" tracked="+(level.getEntity(worker.getUUID())==worker)+" sector="+station.sector);
            }
            residents.add(new Resident(worker,ResidenceData.get(level).owner(worker.getUUID()),job));
        }
        return residents;
    }

    private static boolean home(Resident worker){return worker.home().contains(worker.villager().blockPosition());}

    private static void weather(ServerLevel level,boolean rain,boolean thunder){
        level.getServer().setWeatherParameters(rain?0:12000,rain?12000:0,rain,thunder);
        level.setRainLevel(rain?1:0);
        level.setThunderLevel(thunder?1:0);
    }

    private static final class Sample {
        final ServerLevel level;
        final List<Resident> residents;
        final List<List<Long>> samples=List.of(new ArrayList<>(),new ArrayList<>(),new ArrayList<>(),new ArrayList<>());
        final Vec3[] last;
        long start;
        int phase;
        int simultaneous;
        double longestStep;

        Sample(ServerLevel level,List<Resident> residents){
            this.level=level;
            this.residents=residents;
            this.last=residents.stream().map(resident->resident.villager().position()).toArray(Vec3[]::new);
        }

        void report(){
            for(int index=0;index<samples.size();index++){
                var ms=samples.get(index).stream().mapToDouble(nanos->nanos/1_000_000.0).sorted().toArray();
                if(ms.length==0)continue;
                double average=Arrays.stream(ms).average().orElseThrow();
                System.out.printf(java.util.Locale.ROOT,"KRAFTCITY_STORM_SAMPLE phase=%d ticks=%d mean=%.3f p95=%.3f p99=%.3f max=%.3f tickCapacity=%.2f%n",
                    index,ms.length,average,ms[(int)Math.ceil(ms.length*.95)-1],ms[(int)Math.ceil(ms.length*.99)-1],ms[ms.length-1],Math.min(20,1000/average));
            }
            System.out.printf(java.util.Locale.ROOT,"KRAFTCITY_STORM_RETURN covered=%d peakPending=%d largestStep=%.3f%n",
                residents.stream().filter(StormGameTests::home).count(),simultaneous,longestStep);
        }
    }

    @SubscribeEvent(priority=Priority.LOWEST)
    public static void startMeasurement(TickEvent.ServerTickEvent.Pre event) {
        var active=sample;
        if(active!=null)active.start=System.nanoTime();
    }

    @SubscribeEvent(priority=Priority.LOWEST)
    public static void measure(TickEvent.ServerTickEvent.Post event){
        var active=sample;
        if(active==null)return;
        if(active.start==0)return;
        active.samples.get(active.phase).add(System.nanoTime()-active.start);
        int returning=0;
        for(int index=0;index<active.residents.size();index++){
            var resident=active.residents.get(index);
            var worker=resident.villager();
            if(worker.getPersistentData().getBooleanOr(RETURN_ACTIVE, false))returning++;
            if(active.phase==1||active.phase==2)
                active.longestStep=Math.max(active.longestStep,worker.position().distanceTo(active.last[index]));
            active.last[index]=worker.position();
        }
        active.simultaneous=Math.max(active.simultaneous,returning);
        if(active.samples.stream().mapToInt(List::size).sum()>660)sample=null;
    }
}
