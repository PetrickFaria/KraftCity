package br.com.kraftcity.test;

import net.minecraft.core.registries.BuiltInRegistries;

import br.com.kraftcity.compat.WorkerActor;
import br.com.kraftcity.builder.*;
import br.com.kraftcity.employment.*;
import br.com.kraftcity.workforce.WorkforceData;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.data.ResidenceData;
import com.mojang.authlib.GameProfile;
import java.util.*;
import java.nio.file.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.common.*;
import br.com.kraftcity.test.GameTest;

public final class BuilderGameTests {
    private record F(ServerLevel l,BuilderData d,EmploymentData.Station s,Villager v,ServerPlayer p,BlockPos home,BlockPos origin){}
    private static void check(boolean b,String m){if(!b)throw new GameTestAssertException(net.minecraft.network.chat.Component.literal(m), 0);}
    private static F fixture(GameTestHelper h){return fixture(h,BlockPos.ZERO);}
    private static F fixture(GameTestHelper h,BlockPos offset){var l=h.getLevel();br.com.kraftcity.test.ForgeFixtures.setDayTime(l, 1000);l.setWeatherParameters(10000,0,false,false);l.setRainLevel(0);var d=BuilderData.get(l);d.stock.clearContent();d.library.clear();d.jobs.clear();d.papers.clear();d.printing=null;d.printTicks=d.printPaid=d.ink=d.charge=0;
        var home=h.absolutePos(new BlockPos(2,2,2)).offset(offset);var post=h.absolutePos(new BlockPos(8,2,8)).offset(offset);var origin=post.east(12);ResidenceData.get(l).unlinkAll(l,l.dimension(),home);l.setBlock(home,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState(),3);((br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)l.getBlockEntity(home)).setDimensions(11, 11);
        for(var p:BlockPos.betweenClosed(origin.offset(-4,-1,-4),origin.offset(14,-1,14)))l.setBlock(p,Blocks.STONE.defaultBlockState(),3);for(var p:BlockPos.betweenClosed(origin.offset(-2,0,-2),origin.offset(12,8,12)))l.setBlock(p,Blocks.AIR.defaultBlockState(),3);
        var v=net.minecraft.world.entity.EntityType.VILLAGER.create(l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);v.setAge(0);v.setNoAi(true);v.setPos(home.getX()+1.5,home.getY()+1,home.getZ()+.5);l.addFreshEntity(v);check(ResidenceData.get(l).link(l,home,v).equals("ok"),"Builder home");v.setPos(post.getX()+.5,post.getY(),post.getZ()+1.5);
        l.setBlock(post,WorkModule.BUILDER.get().defaultBlockState(),3);var s=((WorkBlockEntity)l.getBlockEntity(post)).station();s.setItem(31,new ItemStack(Items.EMERALD,30));var player=WorkerActor.get(l,new GameProfile(UUID.randomUUID(),"BuilderTest"));player.setPos(v.position());check(Employment.hire(player,s,v.getUUID(),Profession.BUILDER).equals("ok"),"Builder hire");
        br.com.kraftcity.test.ForgeFixtures.onCleanup(h, passed->{if(v.isAlive())v.discard();});
        return new F(l,d,s,v,player,home,origin);
    }
    private static void withBuilderYard(GameTestHelper h,java.util.function.Consumer<GameTestHelper> exercise){
        var area=new IsolatedGameTestArea(h,BlockPos.ZERO);
        area.include(h.absolutePos(BlockPos.ZERO),h.absolutePos(new BlockPos(36,0,26)));
        area.whenReady(h,()->exercise.accept(h));
    }

    private static Blueprint blueprint(F f,int n){var cells=new ArrayList<Blueprint.Cell>();for(int i=0;i<n;i++)cells.add(new Blueprint.Cell(new BlockPos(i%10,i/100,(i/10)%10),Blocks.STONE.defaultBlockState()));var b=new Blueprint(UUID.randomUUID(),"Casa Teste",new BlockPos(Math.min(10,n),Math.max(1,(n+99)/100),n>10?10:1),cells,"fixture:"+UUID.randomUUID());f.d.library.put(b.id,b);return b;}
    private static BuilderData.Paper paper(F f,Blueprint b){var p=new BuilderData.Paper(UUID.randomUUID(),b.id,f.p.getUUID());p.issued=true;p.confirmed=true;p.origin=f.origin;p.dimension=f.l.dimension();f.d.papers.put(p.id,p);return p;}
    private static BuilderData.Job job(F f,Blueprint b,boolean replace){
        var p=paper(f,b);
        if(replace){
            var scan=new BuilderPlanning.Scan(b,new BuilderPlanning.Placement(p.origin,p.rotation,p.mirror));
            scan.advance(f.l,f.p,b.cells.size());
            scan.save(p,scan.conflicts());
        }
        check(f.d.start(p.id,replace).equals("Obra iniciada."),"Job start");
        var j=f.d.jobs.get(p.job);
        j.workers.put(f.v.getUUID(),0);
        var spot=BuilderWork.spot(f.l,b,j,0,f.v);
        check(spot!=null,"Workplace");
        f.v.setPos(Vec3.atBottomCenterOf(spot));
        f.v.setOnGround(true);
        return j;
    }
    private static void fill(F f,Item item,int count){for(int i=0;i<BuilderData.STORAGE&&count>0;i++)if(f.d.stock.getItem(i).isEmpty()){int n=Math.min(64,count);f.d.stock.setItem(i,new ItemStack(item,n));count-=n;}check(count==0,"Fixture material capacity");}

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/builder_progress_missing_schema")
    public static void work_progress_tolerates_missing_blueprint_and_paper(GameTestHelper h){
        var f=fixture(h);
        var blueprint=blueprint(f,2);
        var job=job(f,blueprint,false);
        f.l.addNewPlayer(f.p);
        var menu=new BuilderMenu(1,f.p.getInventory(),f.s,f.v.getUUID());
        try{
            BuilderNetwork.works(f.l);
            BuilderNetwork.send(f.p,menu,true);
            f.d.library.remove(blueprint.id);
            BuilderNetwork.works(f.l);
            BuilderNetwork.send(f.p,menu,true);
            check(f.d.jobs.get(job.id)==job&&f.d.papers.containsKey(job.paper),"Missing blueprint deleted construction data");
            f.d.library.put(blueprint.id,blueprint);
            f.d.papers.remove(job.paper);
            BuilderNetwork.works(f.l);
            BuilderNetwork.send(f.p,menu,true);
            check(f.d.jobs.get(job.id)==job,"Missing paper deleted construction data");
        }finally{
            f.p.discard();
            f.d.jobs.remove(job.id);
        }
        h.succeed();
    }

    private static Villager crewResident(F f,int index){
        var worker=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        worker.setNoAi(true);
        worker.setPos(Vec3.atBottomCenterOf(f.s.pos.south(2+index)));
        f.l.addFreshEntity(worker);
        check(ResidenceData.get(f.l).link(f.l,f.home,worker).equals("ok"),"Crew residence "+index);
        return worker;
    }

    private static void hireCrew(F f,Villager worker){
        f.p.setPos(Vec3.atBottomCenterOf(f.s.pos.south()));
        check(Employment.hire(f.p,f.s,worker.getUUID(),Profession.BUILDER).equals("ok"),"Crew hire "+worker.getUUID());
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder_crew_contracts")
    public static void one_post_four_builders_individual_receipts_and_legacy_migration(GameTestHelper h){
        var f=fixture(h);
        var employment=EmploymentData.get(f.l);
        var legacy=EmploymentData.load(employment.save(new CompoundTag())).station(f.s.id);
        check(legacy.workers().equals(List.of(f.v.getUUID())),"Legacy contract not retained");
        var workers=new ArrayList<Villager>();
        workers.add(f.v);
        for(int i=1;i<4;i++){
            var resident=crewResident(f,i);
            hireCrew(f,resident);
            workers.add(resident);
            check(f.s.workers().size()==i+1&&f.s.getItem(31).getCount()==25-5*i,"Hire quantity or price "+i);
        }
        var fifth=crewResident(f,4);
        check(!Employment.hire(f.p,f.s,fifth.getUUID(),Profession.BUILDER).equals("ok")&&f.s.getItem(31).getCount()==10,
            "Fifth contract or erroneous payment");
        for(int i=0;i<workers.size();i++){
            var id=workers.get(i).getUUID();
            check(f.d.personalStock(id).getContainerSize()==27,"Personal capacity");
            f.d.personalStock(id).setItem(26,new ItemStack(Items.DIAMOND,i+1));
            WorkforceData.get(f.l).setProgress(id,Profession.BUILDER.id(),i+1,250L*i);
        }
        var dismissed=workers.get(1).getUUID();
        check(Employment.dismissWorker(f.p,f.s,Employment.epoch(f.s),null,dismissed)&&f.s.workers().size()==3
            &&employment.assigned(dismissed)==null,"Dismissed more than one worker");
        hireCrew(f,workers.get(1));
        var rehire = WorkforceData.get(f.l).progress(dismissed,Profession.BUILDER.id());
        check(f.s.getItem(31).getCount()==10 && rehire.level()==2 && rehire.xp()==250,
            "Rehire charged emeralds or erased individual XP/level");
        var reopened=EmploymentData.load(employment.save(new CompoundTag()));
        var stock=BuilderData.load(f.d.save(new CompoundTag()));
        for(int i=0;i<workers.size();i++){
            var id=workers.get(i).getUUID();
            check(reopened.assigned(id)==reopened.station(f.s.id)&&stock.personalStock(id).getItem(26).getCount()==i+1,
                "Reload lost a worker or an individual item's count");
        }
        check(stock.stock.countItem(Items.DIAMOND)==0,"Personal items duplicated into shared stock");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder_crew_formulas")
    public static void idle_line_and_exact_cooperation_rates(GameTestHelper h){
        var post=h.absolutePos(new BlockPos(8,2,8));
        for(var front:Direction.Plane.HORIZONTAL){
            var left=front.getCounterClockWise();
            var right=front.getClockWise();
            check(BuilderCrew.idlePositions(post,front,1).equals(List.of(post.above())),"One builder");
            check(BuilderCrew.idlePositions(post,front,2).equals(List.of(post.relative(left),post.relative(right))),"Two builders");
            check(BuilderCrew.idlePositions(post,front,3).equals(List.of(post.relative(left),post.relative(right),post.above())),"Three builders");
            check(BuilderCrew.idlePositions(post,front,4).equals(List.of(post.relative(left),post.relative(right),
                post.relative(left,2),post.relative(right,2))),"Four builders did not leave the center empty");
        }
        for(int level=1;level<=5;level++)for(int count=1;count<=4;count++)
            check(BuilderWork.workPerTick(level)*BuilderWork.ticksPerBlock(level)*count==600*count,
                "Rounded productivity "+level+"/"+count);
        check(BuilderWork.workPerTick(1)+BuilderWork.workPerTick(3)+BuilderWork.workPerTick(5)==92,"Mixed rates not additive");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1200,environment="residenciasaldeoes:batch/builder_idle_crew_navigation")
    public static void idle_crew_walks_into_line_and_reforms_after_dismissal(GameTestHelper h){
        withBuilderYard(h,BuilderGameTests::exerciseIdleCrewFormation);
    }

    private static void exerciseIdleCrewFormation(GameTestHelper h){
        var f=fixture(h);
        var post=f.s.pos;
        var front=Direction.EAST;
        f.l.setBlock(post,f.l.getBlockState(post).setValue(WorkBlock.FACING,front),3);
        for(var pos:BlockPos.betweenClosed(post.offset(-4,-1,-5),post.offset(4,-1,7))){
            f.l.setBlock(pos,Blocks.STONE.defaultBlockState(),3);
            if(!pos.above().equals(post))f.l.setBlock(pos.above(),Blocks.AIR.defaultBlockState(),3);
            f.l.setBlock(pos.above(2),Blocks.AIR.defaultBlockState(),3);
        }
        // Give the top position a walkable approach outside the lateral formation.
        f.l.setBlockAndUpdate(post.relative(front),Blocks.OAK_STAIRS.defaultBlockState()
            .setValue(StairBlock.FACING,front.getOpposite()));
        var crew=new ArrayList<Villager>();
        crew.add(f.v);
        f.v.setNoAi(false);
        int[] stage={1};
        var previous=new HashMap<UUID,Vec3>();
        h.onEachTick(()->{
            if(stage[0]>5)return;
            var positions=BuilderCrew.idlePositions(post,front,crew.size());
            boolean ready=true;
            for(int i=0;i<crew.size();i++){
                var worker=crew.get(i);
                var before=previous.put(worker.getUUID(),worker.position());
                if(before!=null)check(before.distanceToSqr(worker.position())<3,"Idle worker teleported");
                ready&=worker.blockPosition().equals(positions.get(i))&&worker.onGround()
                    &&worker.position().distanceToSqr(Vec3.atBottomCenterOf(positions.get(i)))<.000001
                    &&Math.abs(net.minecraft.util.Mth.wrapDegrees(worker.yBodyRot-front.toYRot()))<8;
            }
            if(!ready)return;
            if(stage[0]<4){
                var resident=crewResident(f,stage[0]);
                hireCrew(f,resident);
                resident.setNoAi(false);
                crew.add(resident);
            }else if(stage[0]==4){
                check(crew.stream().noneMatch(worker->worker.blockPosition().equals(post.above())),"Four workers occupied the center");
                var worker=crew.remove(3);
                check(Employment.dismissWorker(f.p,f.s,Employment.epoch(f.s),null,worker.getUUID()),"Fourth slot could not be released");
                worker.setNoAi(true);
            }
            stage[0]++;
        });
        h.succeedWhen(()->{
            check(stage[0]==6,"Idle arrangement stalled at "+stage[0]+" "
                +crew.stream().map(worker->worker.position()+" -> "+worker.getNavigation().getTargetPos()).toList());
            crew.forEach(worker->worker.setNoAi(true));
            System.out.println("BUILDER_IDLE_WALK_ONE_TWO_THREE_FOUR_AND_BACK_TO_THREE_PASSED");
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder_crew_ink")
    public static void print_one_two_five_and_nine_uses_on_one_sheet(GameTestHelper h){
        var f=fixture(h);
        var schema=blueprint(f,8);
        for(int uses:new int[]{1,2,5,9}){
            f.d.stock.setItem(BuilderData.BLANK,new ItemStack(BuilderModule.BLANK.get()));
            f.d.ink=uses*8-1;
            check(!f.d.print(schema.id,f.p.getUUID(),null,uses)&&f.d.ink==uses*8-1
                &&f.d.stock.getItem(BuilderData.BLANK).getCount()==1,"Failed print spent ink or paper");
            f.d.ink++;
            check(!f.d.print(schema.id,f.p.getUUID(),null,0)&&!f.d.print(schema.id,f.p.getUUID(),null,10),"Invalid copy count");
            check(f.d.print(schema.id,f.p.getUUID(),null,uses),"Print did not start");
            for(int tick=0;tick<100;tick++)f.d.printTick();
            var output=f.d.stock.removeItem(BuilderData.OUTPUT,1);
            check(output.is(BuilderModule.PAPER.get())&&br.com.kraftcity.persistence.ItemMetadata.copyOrEmpty(output).getIntOr("Uses", 0)==uses
                &&f.d.ink==0&&f.d.stock.getItem(BuilderData.OUTPUT).isEmpty(),"Ink or single paper receipt mismatch");
            var loaded=BuilderData.load(f.d.save(new CompoundTag()));
            var root=loaded.papers.get(br.com.kraftcity.persistence.ItemMetadata.copyOrEmpty(output).read("KraftCityPaper", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
            check(root.uses()==uses&&loaded.placements(root).size()==uses,"Use count did not survive save/load");
        }
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1200,environment="residenciasaldeoes:batch/builder_same_post_measured_speed")
    public static void measure_cooperative_productivity_with_same_post_levels_and_absences(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,BlockPos.ZERO);
        var origin=h.absolutePos(new BlockPos(20,2,8));
        area.include(origin);
        area.include(origin.offset(13,0,14));
        area.whenReady(h,()->exerciseCooperativeRates(h,area));
    }

    private static void exerciseCooperativeRates(GameTestHelper h,IsolatedGameTestArea area){
        var f=fixture(h);
        var b=blueprint(f,100);
        var job=job(f,b,false);
        fill(f,Items.STONE,100);
        f.d.charge=500;
        var crew=new ArrayList<Villager>();
        crew.add(f.v);
        for(int i=1;i<4;i++){
            var worker=crewResident(f,i);
            hireCrew(f,worker);
            crew.add(worker);
            job.workers.put(worker.getUUID(),i);
        }
        for(int i=0;i<crew.size();i++){
            var worker=crew.get(i);
            var stand=BuilderWork.spot(f.l,b,job,i,worker);
            check(stand!=null,"No stationary position for measured worker "+i);
            worker.setPos(Vec3.atBottomCenterOf(stand));
            worker.setOnGround(true);
        }
        var compositions=List.of(new int[]{4},new int[]{4,4},new int[]{4,4,4},new int[]{4,4,4,4},
            new int[]{5,5,5,5},new int[]{1,3,5});
        var measurements=new ArrayList<Integer>();
        var preparedAt=new long[1];
        var placementStart=new int[1];
        var startingXp=new long[4];
        var measuredAt=new long[1];
        h.onEachTick(()->{
            int index=measurements.size();
            if(index>=compositions.size())return;
            var levels=compositions.get(index);
            long tick=f.l.getGameTime();
            if(preparedAt[0]==0){
                for(int i=0;i<crew.size();i++){
                    var worker=crew.get(i);
                    worker.setNoAi(i>=levels.length);
                    if(i<levels.length)WorkforceData.get(f.l).setLevel(worker.getUUID(),Profession.BUILDER.id(),levels[i]);
                }
                preparedAt[0]=tick;
            }
            if(measuredAt[0]==0&&tick-preparedAt[0]>=30){
                measuredAt[0]=tick;
                placementStart[0]=job.placed;
                for(int i=0;i<crew.size();i++)startingXp[i]=experienceParts(f.l,crew.get(i));
            }
            if(measuredAt[0]==0||tick-measuredAt[0]<60)return;
            int count=job.placed-placementStart[0];
            int work=Arrays.stream(levels).map(BuilderWork::workPerTick).sum()*60;
            check(count>=work/600&&count<=(work+599)/600,"Team "+Arrays.toString(levels)+" placed "+count+" in 60 ticks");
            for(int i=0;i<crew.size();i++){
                long earned=experienceParts(f.l,crew.get(i))-startingXp[i];
                int expectedXp=i<levels.length?count*(WorkforceData.XP_PARTS/levels.length):0;
                check(earned==expectedXp,"Team "+Arrays.toString(levels)+" divided XP incorrectly. Actual "+earned+", expected "+expectedXp);
            }
            measurements.add(count);
            preparedAt[0]=measuredAt[0]=0;
        });
        h.succeedWhen(()->{
            check(measurements.size()==compositions.size(),"Measurements pending "+measurements);
            long xp=crew.stream().mapToLong(worker->experienceParts(f.l,worker)).sum();
            check(xp==job.placed*12L&&f.d.charge==500-job.placed,"Cadence doubled energy or XP");
            System.out.println("BUILDER_COOPERATIVE_BLOCKS_PER_60_TICKS="+measurements);
            crew.forEach(worker->worker.setNoAi(true));
            area.release();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=900,environment="residenciasaldeoes:batch/builder_shared_experience")
    public static void four_active_builders_share_one_hundred_placements_equally(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,BlockPos.ZERO);
        var origin=h.absolutePos(new BlockPos(20,2,8));
        area.include(origin,origin.offset(13,0,14));
        area.whenReady(h,()->{
            var f=fixture(h);
            var schema=blueprint(f,100);
            var job=job(f,schema,false);
            var crew=new ArrayList<Villager>();
            crew.add(f.v);
            var profession=Profession.BUILDER.id();
            var workforce=WorkforceData.get(f.l);
            for(int i=1;i<4;i++){
                var worker=crewResident(f,i);
                hireCrew(f,worker);
                crew.add(worker);
                job.workers.put(worker.getUUID(),i);
            }
            for(int i=0;i<crew.size();i++){
                var worker=crew.get(i);
                var stand=BuilderWork.spot(f.l,schema,job,i,worker);
                check(stand!=null,"Missing stationary position for builder "+i);
                worker.setPos(Vec3.atBottomCenterOf(stand));
                worker.setOnGround(true);
                workforce.setLevel(worker.getUUID(),profession,5);
                worker.setNoAi(false);
            }
            fill(f,Items.STONE,100);
            f.d.charge=100;
            var fractionalSaveChecked=new boolean[1];
            h.onEachTick(()->{
                if(fractionalSaveChecked[0]||job.placed!=1)return;
                var restored=WorkforceData.load(workforce.save(new CompoundTag()));
                for(var worker:crew){
                    var xp=restored.progress(worker.getUUID(),profession);
                    check(xp.xp()==0&&xp.fraction()==3,"One quarter XP must survive the first save");
                    restored.setLevel(worker.getUUID(),profession,4);
                    check(restored.progress(worker.getUUID(),profession).fraction()==3,"Changing level erased fractional XP");
                }
                fractionalSaveChecked[0]=true;
            });
            h.succeedWhen(()->{
                check(job.placed==100&&f.d.charge==0,"One hundred physically built blocks pending: "+job.placed);
                check(fractionalSaveChecked[0],"The first placement did not exercise fractional persistence");
                for(var worker:crew)check(experienceParts(f.l,worker)==25L*WorkforceData.XP_PARTS,"Builder did not receive 25 XP");
                crew.forEach(worker->worker.setNoAi(true));
                area.release();
            });
        });
    }

    private static long experienceParts(ServerLevel level,Villager worker){
        var progress=WorkforceData.get(level).progress(worker.getUUID(),Profession.BUILDER.id());
        return progress.xp()*12+progress.fraction();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=160,environment="residenciasaldeoes:batch/builder_independent_arrival")
    public static void east_builder_works_while_south_builder_is_unavailable(GameTestHelper h){
        withBuilderYard(h,BuilderGameTests::exerciseEastBuilderWorksWhileSouth);
    }

    private static void exerciseEastBuilderWorksWhileSouth(GameTestHelper h){
        var f=fixture(h);
        var schema=blueprint(f,8);
        var job=job(f,schema,false);
        var east=crewResident(f,1);
        hireCrew(f,east);
        job.workers.put(east.getUUID(),1);
        var stand=BuilderWork.spot(f.l,schema,job,1,east);
        check(stand!=null,"Missing east stand");
        east.setPos(Vec3.atBottomCenterOf(stand));
        east.setOnGround(true);
        east.setNoAi(false);
        fill(f,Items.STONE,8);
        f.d.charge=8;
        h.succeedWhen(()->{
            check(job.placed>0,"Builder at east stand was waiting for the south builder");
            check(east.getDirection()==Direction.WEST&&east.blockPosition().equals(stand),"East builder did not face the site from its stand");
            check(WorkforceData.get(f.l).progress(f.v.getUUID(),Profession.BUILDER.id()).xp()==0,"Absent builder received XP");
            check(WorkforceData.get(f.l).progress(east.getUUID(),Profession.BUILDER.id()).xp()==job.placed,"Early placements were credited to the wrong builder");
            check(f.l.getBlockState(f.origin).is(Blocks.STONE)&&f.d.charge==8-job.placed,"Sequence or energy changed");
            east.setNoAi(true);
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=3300,environment="residenciasaldeoes:batch/builder_nine_trees")
    public static void four_at_one_post_build_nine_real_trees_then_return_one_sheet(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,BlockPos.ZERO);
        var origin=h.absolutePos(new BlockPos(20,2,8));
        area.include(origin.offset(-15,0,-7),origin.offset(31,0,32));
        area.whenReady(h,()->exerciseNineTrees(h,area));
    }

    private static void exerciseNineTrees(GameTestHelper h,IsolatedGameTestArea area){
        var f=fixture(h);
        var crew=new ArrayList<Villager>();
        crew.add(f.v);
        for(int i=1;i<4;i++){
            var worker=crewResident(f,i);
            hireCrew(f,worker);
            crew.add(worker);
        }
        for(var worker:crew){
            WorkforceData.get(f.l).setProgress(worker.getUUID(),Profession.BUILDER.id(),4,0);
            worker.setNoAi(false);
        }
        for(var pos:BlockPos.betweenClosed(f.origin.offset(-15,-1,-7),f.origin.offset(31,-1,32))){
            f.l.setBlock(pos,Blocks.STONE.defaultBlockState(),3);
            for(int y=1;y<=5;y++)if(!pos.above(y).equals(f.s.pos)&&!pos.above(y).equals(f.home))
                f.l.setBlock(pos.above(y),Blocks.AIR.defaultBlockState(),3);
        }
        var cells=new ArrayList<Blueprint.Cell>();
        for(int y=0;y<4;y++)cells.add(new Blueprint.Cell(new BlockPos(1,y,1),Blocks.OAK_LOG.defaultBlockState()));
        var leaves=Blocks.OAK_LEAVES.defaultBlockState().setValue(BlockStateProperties.PERSISTENT,true);
        for(int z=0;z<3;z++)for(int x=0;x<3;x++)if(x!=1||z!=1)cells.add(new Blueprint.Cell(new BlockPos(x,3,z),leaves));
        cells.add(new Blueprint.Cell(new BlockPos(1,4,1),leaves));
        var tree=new Blueprint(UUID.randomUUID(),"Carvalho de teste",new BlockPos(3,5,3),cells,"nine-trees");
        f.d.library.put(tree.id,tree);
        f.d.stock.setItem(BuilderData.BLANK,new ItemStack(BuilderModule.BLANK.get()));
        f.d.ink=9*cells.size();
        check(f.d.print(tree.id,f.p.getUUID(),null,9),"Nine sheets could not be recorded");
        for(int i=0;i<100;i++)f.d.printTick();
        var paper=f.d.stock.removeItem(BuilderData.OUTPUT,1);
        f.d.stock.setItem(BuilderData.PLAN,paper);
        var root=f.d.papers.get(br.com.kraftcity.persistence.ItemMetadata.copyOrEmpty(paper).read("KraftCityPaper", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        var plans=f.d.placements(root);
        check(f.d.start(root.id,false).contains("Confirme")&&f.d.jobs.isEmpty(),"Started before planning nine sites");
        for(int i=0;i<plans.size();i++){
            var plan=plans.get(i);
            plan.origin=f.origin.offset(i%3*8,0,i/3*8);
            plan.rotation=i%4;
            plan.mirror=i%3;
            plan.sourceStation=f.s.id;
            var scan=new BuilderPlanning.Scan(tree,new BuilderPlanning.Placement(plan.origin,plan.rotation,plan.mirror));
            scan.advance(f.l,f.p,tree.cells.size());
            check(scan.error().isEmpty()&&scan.conflicts().isEmpty(),"Tree terrain "+i+": "+scan.error());
            scan.save(plan,scan.conflicts());
            plan.positioned=plan.confirmed=true;
        }
        var original=plans.get(1).origin;
        plans.get(1).origin=root.origin;
        check(f.d.start(root.id,false).contains("1 e 2")&&f.d.jobs.isEmpty(),"Overlapping placements were allowed");
        plans.get(1).origin=original;
        fill(f,Items.OAK_LOG,36);
        fill(f,Items.OAK_LEAVES,81);
        f.d.charge=1000;
        check(f.d.start(root.id,false).equals("Obra iniciada.")&&f.d.jobs.size()==1,"Queue did not start one job");
        var intruding=paper(f,tree);
        intruding.origin=plans.get(8).origin;
        check(f.d.start(intruding.id,false).contains("reserva")&&intruding.job==null,
            "A different project started at a site reserved by the active queue");
        var jobsStarted=new HashSet<UUID>();
        var reloaded=new boolean[1];
        h.onEachTick(()->{
            var data=BuilderData.get(f.l);
            var current=data.placements(data.papers.get(root.id));
            boolean previousComplete=true;
            for(var plan:current){
                if(plan.job==null){previousComplete=false;continue;}
                check(previousComplete,"Next tree started before previous verification");
                var job=data.jobs.get(plan.job);
                jobsStarted.add(job.id);
                previousComplete=job.verified;
            }
            if(!previousComplete)check(!data.stock.getItem(BuilderData.OUTPUT).is(BuilderModule.BLANK.get()),"Paper recycled before last tree");
            if(!reloaded[0]&&jobsStarted.size()==5){
                reloaded[0]=true;
                var restored=BuilderData.load(data.save(new CompoundTag()));
                f.l.getServer().overworld().getDataStorage().set(BuilderData.TYPE,restored);
            }
        });
        h.succeedWhen(()->{
            var data=BuilderData.get(f.l);
            check(reloaded[0]&&jobsStarted.size()==9&&data.jobs.values().stream().allMatch(job->job.verified),
                "Trees still pending "+data.jobs.values().stream().map(job->job.placed+" "+job.status).toList());
            for(var job:data.jobs.values()){
                check(job.placed==cells.size(),"Tree completed without placing all its blocks");
                for(int i=0;i<cells.size();i++)check(BuilderWork.installed(f.l.getBlockState(BuilderWork.target(tree,job,i)),
                    BuilderWork.expected(tree,job,i)),"Tree cell missing from world "+i);
            }
            int placed=9*cells.size();
            var experience=crew.stream().map(worker->experienceParts(f.l,worker)).toList();
            check(experience.stream().allMatch(xp->xp>0)&&experience.stream().mapToLong(Long::longValue).sum()==placed*12L,
                "Credited experience differs from placements: "+experience);
            check(data.charge==1000-placed&&data.stock.countItem(Items.OAK_LOG)==0&&data.stock.countItem(Items.OAK_LEAVES)==0,
                "Duplicated stock or energy");
            check(data.stock.getItem(BuilderData.OUTPUT).is(BuilderModule.BLANK.get())
                &&data.stock.getItem(BuilderData.OUTPUT).getCount()==1&&data.stock.getItem(BuilderData.PLAN).isEmpty(),"Recycled receipt missing");
            var restored=BuilderData.load(data.save(new CompoundTag()));
            restored.stock.removeItem(BuilderData.OUTPUT,1);
            f.l.getServer().overworld().getDataStorage().set(BuilderData.TYPE,restored);
            BuilderWork.tick(f.l);
            check(restored.stock.getItem(BuilderData.OUTPUT).isEmpty(),"Reopening regenerated a used paper");
            System.out.println("BUILDER_NINE_TREES_REAL_PLACED="+placed+" XP="+experience+" ENERGY="+data.charge);
            crew.forEach(worker->worker.setNoAi(true));
            area.release();
        });
    }
    private static void action(F f,Blueprint b,BuilderData.Job j,int index){
        if(j.done.get(index))return;
        var stand=j.standingPosition(f.v.getUUID());
        check(stand==null||f.v.blockPosition().equals(stand),"Action fixture left the fixed stand");
        var task=new BuilderData.Task(index,f.v.getUUID());
        j.tasks.put(index,task);
        int duration=BuilderWork.ticksPerBlock(WorkforceData.get(f.l).progress(f.v.getUUID(),Profession.BUILDER.id()).level());
        int peer=b.peer(index);
        if(peer>=0&&!BuilderWork.installed(f.l.getBlockState(BuilderWork.target(b,j,peer)),BuilderWork.expected(b,j,peer)))duration*=2;
        for(int i=0;i<duration;i+=20)BuilderWork.step(f.l,f.d,j,b,f.s,f.v,task,Math.min(20,duration-i));
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void builder_contract_five_real_block_one_worker_no_double_charge(GameTestHelper h){var f=fixture(h);check(f.s.getItem(31).getCount()==25&&f.l.getBlockState(f.s.pos).is(WorkModule.PROFESSIONAL.get(Profession.BUILDER).get()),"Builder price/block");check(!Employment.hire(f.p,f.s,f.v.getUUID(),Profession.BUILDER).equals("ok")&&f.s.getItem(31).getCount()==25,"Double builder hire");check(ResidenceData.get(f.l).owner(f.v.getUUID())!=null,"Builder lost residence");check(WorkforceData.get(f.l).progress(f.v.getUUID(),Profession.BUILDER.id()).level()==1,"Builder starts at Lv1");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void shared_global_example_fifty_blocks_and_menus(GameTestHelper h){var f=fixture(h);f.d.stock.setItem(27,new ItemStack(Items.INK_SAC,15));f.d.stock.setItem(28,new ItemStack(Items.EMERALD,15));f.d.stock.setItem(0,new ItemStack(Items.STONE,64));f.d.refill();var far=f.s.pos.east(50);f.l.setBlock(far,WorkModule.PROFESSIONAL.get(Profession.BUILDER).get().defaultBlockState(),3);var other=((WorkBlockEntity)f.l.getBlockEntity(far)).station();var a=new BuilderMenu(1,f.p.getInventory(),f.s,null);var b=new BuilderMenu(2,f.p.getInventory(),other,null);var c=new BuilderMenu(3,f.p.getInventory(),f.s,f.v.getUUID());check(a.stock==b.stock&&b.stock==c.stock&&a.stock==f.d.stock,"Independent builder stock");check(f.d.ink==1000&&f.d.charge==1000&&b.stock.getItem(27).getCount()==11&&b.stock.getItem(28).getCount()==13&&b.stock.getItem(0).getCount()==64,"Mandatory refill example");var nether=f.l.getServer().getLevel(net.minecraft.world.level.Level.NETHER);check(nether!=null&&BuilderData.get(nether)==f.d,"Global authority split by dimension");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void two_players_withdraw_shared_stack_once(GameTestHelper h){var f=fixture(h);var other=WorkerActor.get(f.l,new GameProfile(UUID.randomUUID(),"BuilderOther"));other.setPos(f.p.position());var a=new BuilderMenu(1,f.p.getInventory(),f.s,null);var b=new BuilderMenu(2,other.getInventory(),f.s,null);f.d.stock.setItem(0,new ItemStack(Items.STONE,17));var first=a.stock.removeItem(0,12);var second=b.stock.removeItem(0,12);check(first.getCount()==12&&second.getCount()==5&&f.d.stock.getItem(0).isEmpty(),"Concurrent withdrawal duplication");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void ink_250_blocks_quarter_bar_and_five_seconds_print_once(GameTestHelper h){var f=fixture(h);var b=blueprint(f,250);f.d.ink=1000;f.d.stock.setItem(29,new ItemStack(BuilderModule.BLANK.get(),2));check(f.d.print(b.id,f.p.getUUID())&&!f.d.print(b.id,f.p.getUUID()),"Double print");for(int i=0;i<99;i++)f.d.printTick();check(f.d.stock.getItem(30).isEmpty(),"Print completed early");f.d.printTick();check(f.d.ink==750&&f.d.stock.getItem(29).getCount()==1&&f.d.stock.getItem(30).is(BuilderModule.PAPER.get())&&!f.d.stock.getItem(30).hasFoil(),"Ink cost/paper/foil");for(int i=0;i<100;i++)f.d.printTick();check(f.d.ink==750&&f.d.stock.getItem(30).getCount()==1,"Repeated print result");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder")
    public static void print_reserves_exact_ink_and_survives_restart(GameTestHelper h){
        var f=fixture(h);
        var schema=blueprint(f,1500);
        f.d.ink=1000;
        f.d.stock.setItem(BuilderData.BLANK,new ItemStack(BuilderModule.BLANK.get()));
        f.d.stock.setItem(BuilderData.INK,new ItemStack(Items.INK_SAC));
        check(!f.d.print(schema.id,f.p.getUUID())&&f.d.ink==1000&&f.d.papers.isEmpty()
                &&f.d.stock.getItem(BuilderData.BLANK).getCount()==1
                &&f.d.stock.getItem(BuilderData.INK).getCount()==1,"Insufficient ink mutated the transaction");
        f.d.stock.getItem(BuilderData.INK).grow(1);
        check(f.d.print(schema.id,f.p.getUUID()),"Print that exceeds the bar did not reserve the stock");
        for(int tick=0;tick<40;tick++)f.d.printTick();
        check(f.d.printPaid==1500&&f.d.stock.getItem(BuilderData.OUTPUT).isEmpty(),"Wrong reservation or early receipt");
        var restored=BuilderData.load(f.d.save(new CompoundTag()));
        for(int tick=0;tick<100;tick++)restored.printTick();
        check(restored.stock.getItem(BuilderData.OUTPUT).getCount()==1
                &&restored.stock.getItem(BuilderData.OUTPUT).is(BuilderModule.PAPER.get())
                &&restored.ink==0&&restored.stock.getItem(BuilderData.INK).isEmpty()
                &&restored.stock.getItem(BuilderData.BLANK).isEmpty()&&restored.printing==null,
                "Restart lost or duplicated ink or the printed paper");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder_ink_stock")
    public static void large_nine_use_print_funds_all_ink_without_a_single_stack_limit(GameTestHelper h){
        var f=fixture(h);
        var schema=blueprint(f,2250);
        // Ink kept in the world ledger would carry over to later printing tests.
        var data=new BuilderData();
        data.library.put(schema.id,schema);
        data.stock.setItem(BuilderData.BLANK,new ItemStack(BuilderModule.BLANK.get()));
        data.stock.setItem(BuilderData.INK,new ItemStack(Items.INK_SAC,64));
        check(!data.print(schema.id,f.p.getUUID(),null,9),"One stack cannot pay 20,250 ink");
        data.storeInkSacs();
        var saved=BuilderData.load(data.save(new CompoundTag()));
        check(saved.storedInkSacs()==64&&saved.stock.getItem(BuilderData.INK).isEmpty(),
            "Stacked ink did not survive reloading");
        saved.withdrawInkSacs(f.p.getInventory());
        check(saved.storedInkSacs()==0&&f.p.getInventory().countItem(Items.INK_SAC)==64,
            "Recovering stored ink lost or duplicated items");
        saved.stock.setItem(BuilderData.INK,f.p.getInventory().removeItem(0,64));
        saved.storeInkSacs();
        saved.stock.setItem(BuilderData.INK,new ItemStack(Items.INK_SAC,17));
        check(saved.print(schema.id,f.p.getUUID(),null,9)&&saved.storedInkSacs()==0&&saved.ink==0
            &&saved.stock.getItem(BuilderData.INK).isEmpty(),"The large print did not debit 81 sacs");
        for(int tick=0;tick<100;tick++)saved.printTick();
        var output=saved.stock.getItem(BuilderData.OUTPUT);
        check(output.getCount()==1&&output.is(BuilderModule.PAPER.get())
            &&saved.papers.get(br.com.kraftcity.persistence.ItemMetadata.copyOrEmpty(output).read("KraftCityPaper", net.minecraft.core.UUIDUtil.CODEC).orElseThrow()).uses()==9,"Missing nine-use receipt");
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void paper_without_server_issue_or_confirmation_cannot_start_job(GameTestHelper h){var f=fixture(h);var b=blueprint(f,1);var p=new BuilderData.Paper(UUID.randomUUID(),b.id,f.p.getUUID());f.d.papers.put(p.id,p);p.confirmed=true;check(!f.d.start(p.id,false).equals("Obra iniciada."),"Unissued paper accepted");p.issued=true;p.confirmed=false;check(!f.d.start(p.id,false).equals("Obra iniciada."),"Unconfirmed paper accepted");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void confirmed_paper_replay_cannot_duplicate_job(GameTestHelper h){var f=fixture(h);var b=blueprint(f,1);var p=paper(f,b);check(f.d.start(p.id,false).equals("Obra iniciada."),"Valid paper");check(!f.d.start(p.id,false).equals("Obra iniciada.")&&f.d.jobs.size()==1,"Paper replay");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void native_create_format_roundtrip_states_rotation_and_mirror(GameTestHelper h){var f=fixture(h);var state=Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING,Direction.EAST);var b=new Blueprint(UUID.randomUUID(),"Escada",new BlockPos(2,1,1),List.of(new Blueprint.Cell(BlockPos.ZERO,state),new Blueprint.Cell(new BlockPos(1,0,0),Blocks.STONE.defaultBlockState())),"native");var r=Blueprint.read(b.save(),"Native Create","x");check(r.cells.size()==2&&r.cells.get(0).state()==state,"Native state roundtrip");check(Blueprint.transform(new BlockPos(1,0,0),b.size,1,0).equals(new BlockPos(0,0,1)),"Position rotation");check(Blueprint.transform(state,1,0).getValue(StairBlock.FACING)==Direction.SOUTH,"Facing rotation");check(Blueprint.transform(state,0,1).getValue(StairBlock.FACING)==Direction.WEST,"Facing mirror");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void malformed_unknown_palette_and_outside_cells_rejected(GameTestHelper h){var f=fixture(h);var b=blueprint(f,1);var t=b.save();t.getListOrEmpty("palette").getCompoundOrEmpty(0).putString("Name","missing:forged_block");boolean bad=false;try{Blueprint.read(t,"x","x");}catch(IllegalArgumentException e){bad=true;}check(bad,"Unknown block accepted");t=b.save();t.getListOrEmpty("blocks").getCompoundOrEmpty(0).putInt("state",999);bad=false;try{Blueprint.read(t,"x","x");}catch(IllegalArgumentException e){bad=true;}check(bad,"Invalid index accepted");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void blueprint_air_and_private_inventory_nbt_are_not_copied(GameTestHelper h){var f=fixture(h);var b=new Blueprint(UUID.randomUUID(),"Baú",new BlockPos(2,1,1),List.of(new Blueprint.Cell(BlockPos.ZERO,Blocks.CHEST.defaultBlockState()),new Blueprint.Cell(new BlockPos(1,0,0),Blocks.AIR.defaultBlockState())),"nbt");var t=b.save();var secret=new CompoundTag();var items=new ListTag();var item=br.com.kraftcity.persistence.ItemStackNbt.write(new ItemStack(Items.DIAMOND,64));items.add(item);secret.put("Items",items);t.getListOrEmpty("blocks").getCompoundOrEmpty(0).put("nbt",secret);var sanitized=Blueprint.read(t,"Safe","safe");check(sanitized.cells.size()==1&&!sanitized.save().toString().contains("diamond"),"Private inventory/air leaked");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void safe_file_import_rejects_path_escape(GameTestHelper h) throws Exception {var f=fixture(h);var b=blueprint(f,1);var dir=Files.createTempDirectory("kc-blueprint-test");var inside=dir.resolve("safe.nbt");NbtIo.writeCompressed(b.save(),inside);check(BlueprintLibrary.readFile(dir,inside).cells.size()==1,"Native file import");var outside=Files.createTempFile("kc-outside",".nbt");NbtIo.writeCompressed(b.save(),outside);boolean denied=false;try{BlueprintLibrary.readFile(dir,outside);}catch(Exception e){denied=true;}Files.deleteIfExists(inside);Files.deleteIfExists(dir);Files.deleteIfExists(outside);check(denied,"Directory escape allowed");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void real_placement_material_charge_and_xp_once(GameTestHelper h){var f=fixture(h);var b=blueprint(f,1);var j=job(f,b,false);fill(f,Items.STONE,2);f.d.charge=10;action(f,b,j,0);check(f.l.getBlockState(f.origin).is(Blocks.STONE)&&f.d.stock.getItem(0).getCount()==1&&f.d.charge==9&&j.placed==1&&j.done.cardinality()==1,"Placement transaction");check(WorkforceData.get(f.l).progress(f.v.getUUID(),Profession.BUILDER.id()).xp()==1,"Placement XP");action(f,b,j,0);check(f.d.charge==9&&j.placed==1,"Duplicate placement debit");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void correct_existing_block_costs_nothing_and_gives_no_xp(GameTestHelper h){var f=fixture(h);var b=blueprint(f,1);var j=job(f,b,false);f.l.setBlock(f.origin,Blocks.STONE.defaultBlockState(),3);f.d.charge=5;action(f,b,j,0);check(j.done.get(0)&&j.placed==0&&f.d.charge==5&&WorkforceData.get(f.l).progress(f.v.getUUID(),Profession.BUILDER.id()).xp()==0,"Existing block charged/rewarded");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void preserve_conflict_never_destroys_or_charges(GameTestHelper h){var f=fixture(h);var b=blueprint(f,1);var j=job(f,b,false);fill(f,Items.STONE,1);f.d.charge=5;f.l.setBlock(f.origin,Blocks.GOLD_BLOCK.defaultBlockState(),3);action(f,b,j,0);check(f.l.getBlockState(f.origin).is(Blocks.GOLD_BLOCK)&&f.d.charge==5&&f.d.stock.getItem(0).getCount()==1&&j.placed==0,"Preserve destroyed/charged");h.succeed();}

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=300,environment="residenciasaldeoes:batch/builder_terrain")
    public static void recovered_terrain_keeps_existing_blocks_and_resumes_at_the_missing_item(GameTestHelper h){
        var f=fixture(h);
        var grass=Blocks.GRASS_BLOCK.defaultBlockState();
        var dirt=Blocks.DIRT.defaultBlockState();
        var log=Blocks.OAK_LOG.defaultBlockState();
        var glass=Blocks.GLASS.defaultBlockState();
        var b=new Blueprint(UUID.randomUUID(),"Terreno em recuperação",new BlockPos(1,2,3),List.of(
            new Blueprint.Cell(BlockPos.ZERO,grass),new Blueprint.Cell(BlockPos.ZERO.above(),log),
            new Blueprint.Cell(BlockPos.ZERO.south(),dirt),new Blueprint.Cell(BlockPos.ZERO.south(2),glass)),"");
        f.d.library.put(b.id,b);
        var job=job(f,b,false);
        f.l.setBlockAndUpdate(f.origin,dirt);
        f.l.setBlockAndUpdate(f.origin.above(),log);
        f.l.setBlockAndUpdate(f.origin.south(),grass);
        var scan=new BuilderPlanning.Scan(b,new BuilderPlanning.Placement(f.origin,0,0));
        scan.advance(f.l,f.p,4);
        check(scan.conflicts().isEmpty(),"Naturally changed soil appeared as a replacement conflict");
        f.l.removeBlock(f.origin.above(),false);
        var exposed=new BuilderPlanning.Scan(b,new BuilderPlanning.Placement(f.origin,0,0));
        exposed.advance(f.l,f.p,4);
        check(exposed.conflicts().containsKey(f.origin),"Exposed dirt was accepted as grass");
        f.l.setBlockAndUpdate(f.origin.above(),log);
        f.d.charge=20;
        fill(f,Items.DIRT,3);
        fill(f,Items.GRASS_BLOCK,2);
        var history=WorkforceData.get(f.l);
        history.setProgress(f.v.getUUID(),Profession.BUILDER.id(),1,12);
        var restored=BuilderData.load(f.d.save(new CompoundTag())).jobs.get(job.id);
        f.d.jobs.put(restored.id,restored);
        h.startSequence().thenWaitUntil(()->{
            check(restored.status.contains("material"),"Job did not reach the actual missing material: "+restored.status);
            check(restored.done.cardinality()==2&&restored.placed==0&&f.d.charge==20
                &&f.d.stock.countItem(Items.DIRT)==3&&f.d.stock.countItem(Items.GRASS_BLOCK)==2,
                "Terrain recovery consumed stock, advanced after a shortage or changed progress");
            check(BuilderWork.requirements(f.l,restored,b).equals(Map.of(Items.GLASS,1)),"Wrong material after soil reconciliation");
        }).thenExecute(()->{
            fill(f,Items.GLASS,1);
            f.v.setNoAi(false);
        }).thenWaitUntil(()->check(restored.verified,"Recovered job did not finish: "+restored.status))
          .thenExecute(()->{
              check(f.l.getBlockState(f.origin)==dirt&&f.l.getBlockState(f.origin.above())==log
                  &&f.l.getBlockState(f.origin.south())==grass&&f.l.getBlockState(f.origin.south(2))==glass,
                  "Recovery modified existing terrain");
              check(restored.done.cardinality()==4&&restored.placed==1&&f.d.charge==19
                  &&f.d.stock.countItem(Items.GLASS)==0&&history.progress(f.v.getUUID(),Profession.BUILDER.id()).xp()==13,
                  "Recovery rebuilt a completed cell or duplicated its receipt");
              f.v.discard();
              System.out.println("BUILDER_NATURAL_TERRAIN_RECOVERY_AND_EXACT_DEBIT_PASSED");
          }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder_canopy")
    public static void persisted_canopy_accepts_only_a_matching_diagonal_leaf_as_support(GameTestHelper h){
        var f=fixture(h);
        var anchor=new BlockPos(1,1,0);
        var corner=new BlockPos(0,2,0);
        var leaf=Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT,true);
        var b=new Blueprint(UUID.randomUUID(),"Copa existente",new BlockPos(2,3,1),List.of(
            new Blueprint.Cell(anchor,leaf),new Blueprint.Cell(corner,leaf)),"");
        f.d.library.put(b.id,b);
        var job=job(f,b,false);
        f.d.charge=3;
        fill(f,Items.OAK_LEAVES,1);
        action(f,b,job,1);
        check(job.status.contains("suporte")&&job.done.isEmpty()&&f.d.charge==3,"Accepted a floating leaf without a canopy");
        f.l.setBlockAndUpdate(f.origin.offset(anchor),Blocks.BIRCH_LEAVES.defaultBlockState());
        action(f,b,job,1);
        check(job.done.isEmpty()&&f.d.charge==3,"Accepted an unrelated leaf as support");
        f.l.setBlockAndUpdate(f.origin.offset(anchor),leaf);
        action(f,b,job,1);
        check(f.l.getBlockState(f.origin.offset(corner)).is(Blocks.OAK_LEAVES)
            &&job.placed==1&&f.d.charge==2&&f.d.stock.countItem(Items.OAK_LEAVES)==0,
            "Legitimate canopy corner did not commit exactly once");
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder")
    public static void replace_safe_block_and_refuse_container_contents(GameTestHelper h){
        var f=fixture(h);
        var b=blueprint(f,3);
        var dirt=Blocks.DIRT.defaultBlockState();
        f.l.setBlock(f.origin,dirt,3);
        f.l.setBlock(f.origin.east(),dirt,3);
        var placement=new BuilderPlanning.Placement(f.origin,0,0);
        var scanned=new BuilderPlanning.Scan(b,placement);
        scanned.advance(f.l,f.p,99);
        check(scanned.error().isEmpty()&&scanned.conflicts().size()==2&&!scanned.authorizedBy(Map.of()),"Two conflicts require explicit confirmation");
        var j=job(f,b,true);
        var saved=BuilderData.load(f.d.save(new CompoundTag())).papers.get(j.paper);
        check(BuilderPlanning.approved(saved.plan).equals(scanned.conflicts()),"Terrain receipt lost after save");
        check(f.l.getBlockState(f.origin)==dirt&&f.l.getBlockState(f.origin.east())==dirt,"Confirmation changed terrain");
        fill(f,Items.STONE,3);
        f.d.charge=5;
        var denied=new PlaceVeto(f,false);
        var forgePlace = br.com.kraftcity.test.ForgeFixtures.veto(net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent.class, denied::onPlace);
        try{action(f,b,j,0);}finally{net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(forgePlace);}
        var area=AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(f.origin)).inflate(1);
        check(f.l.getBlockState(f.origin)==dirt&&dropped(f.l,area,Items.DIRT)==0
            &&f.d.stock.countItem(Items.DIRT)==0&&f.d.charge==5,"Vetoed replacement emitted, credited or charged");
        action(f,b,j,0);
        check(f.l.getBlockState(f.origin).is(Blocks.STONE)&&f.l.getBlockState(f.origin.east())==dirt
            &&dropped(f.l,area,Items.DIRT)==0&&f.d.stock.countItem(Items.DIRT)==1&&f.d.charge==4,
            "Replacement did not collect exactly one drop");
        action(f,b,j,0);
        check(dropped(f.l,area,Items.DIRT)==0&&f.d.stock.countItem(Items.DIRT)==1&&f.d.charge==4,
            "Replacement duplicated drops");
        f.l.setBlock(f.origin.east(),Blocks.GOLD_BLOCK.defaultBlockState(),3);
        var updated=new BuilderPlanning.Scan(b,placement);
        updated.advance(f.l,f.p,99);
        check(!updated.authorizedBy(BuilderPlanning.approved(saved.plan)),"Changed terrain inherited the old authorization");
        action(f,b,j,1);
        check(f.l.getBlockState(f.origin.east()).is(Blocks.GOLD_BLOCK)&&f.d.charge==4,"Changed common block overwritten");
        var chestPos=f.origin.east(2);
        f.l.setBlock(chestPos,Blocks.CHEST.defaultBlockState(),3);
        var chest=(ChestBlockEntity)f.l.getBlockEntity(chestPos);
        chest.setItem(0,new ItemStack(Items.DIAMOND,9));
        action(f,b,j,2);
        check(chest.getItem(0).getCount()==9&&f.d.charge==4&&f.d.stock.countItem(Items.STONE)==2,"Protected chest lost items");
        System.out.println("BUILDER_APPROVED_REPLACEMENT_DROP_AND_REVALIDATION_PASSED");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100,environment="residenciasaldeoes:batch/builder_collect_replacements")
    public static void replacement_recovers_grown_dirt_and_respects_loot_and_space(GameTestHelper h){
        var f=fixture(h);
        var b=blueprint(f,4);
        var wood=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("quark","azalea_planks"));
        if(wood==null||wood==Blocks.AIR)wood=Blocks.OAK_PLANKS;
        f.l.setBlock(f.origin,Blocks.DIRT.defaultBlockState(),3);
        f.l.setBlock(f.origin.east(),wood.defaultBlockState(),3);
        f.l.setBlock(f.origin.east(2),Blocks.GLASS.defaultBlockState(),3);
        f.l.setBlock(f.origin.east(3),Blocks.IRON_ORE.defaultBlockState(),3);
        var j=job(f,b,true);
        f.l.setBlock(f.origin,Blocks.GRASS_BLOCK.defaultBlockState(),3);
        f.d.charge=8;
        f.d.stock.setItem(0,new ItemStack(Items.STONE,5));
        for(int i=1;i<BuilderData.STORAGE;i++)f.d.stock.setItem(i,new ItemStack(Items.SAND,64));
        action(f,b,j,0);
        check(f.l.getBlockState(f.origin).is(Blocks.GRASS_BLOCK)&&f.d.charge==8&&j.placed==0
            &&f.d.stock.countItem(Items.STONE)==5&&j.status.contains("espaço"),"Stock pressure lost terrain or payment");
        f.d.stock.removeItemNoUpdate(1);
        f.d.stock.removeItemNoUpdate(2);
        for(int index=0;index<4;index++)action(f,b,j,index);
        var placed=BuilderData.load(f.d.save(new CompoundTag()));
        var area=new AABB(net.minecraft.world.phys.Vec3.atLowerCornerOf(f.origin),net.minecraft.world.phys.Vec3.atLowerCornerOf(f.origin.east(4).above())).inflate(1);
        check(j.placed==4&&f.d.charge==4&&placed.stock.countItem(Items.STONE)==1
            &&placed.stock.countItem(Items.DIRT)==1&&placed.stock.countItem(wood.asItem())==1
            &&placed.stock.countItem(Items.GLASS)==0&&placed.stock.countItem(Items.RAW_IRON)==0
            &&f.l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,area).isEmpty(),
            "Replacement did not collect legitimate drops exactly once across reload");
        System.out.println("BUILDER_GRASS_REPLACEMENT_STORAGE_AND_LOOT_PASSED wood="+wood);
        // This fixture verifies the saved placement ledger before the job's final audit.
        // Retire its job so later fixtures can hire an idle builder within recruitment range.
        j.cancelled=true;
        f.d.setDirty();
        f.v.discard();
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=850,environment="residenciasaldeoes:batch/builder_collect_storage")
    public static void replacement_waits_for_professional_discard_to_make_space(GameTestHelper h){
        withBuilderYard(h,BuilderGameTests::exerciseReplacementWithFullStock);
    }

    private static void exerciseReplacementWithFullStock(GameTestHelper h){
        var f=fixture(h);
        groundToPost(f);
        f.l.setBlock(f.origin,Blocks.DIRT.defaultBlockState(),3);
        var j=job(f,blueprint(f,1),true);
        var chestPos=f.s.pos.south(3);
        f.l.setBlock(chestPos,Blocks.BARREL.defaultBlockState(),3);
        var chest=(BarrelBlockEntity)f.l.getBlockEntity(chestPos);
        var binding=UUID.randomUUID();
        br.com.kraftcity.persistence.KraftBlockMetadata.get(chest).store("KraftCityDiscardIdentity", net.minecraft.core.UUIDUtil.CODEC, binding);
        f.s.industry.store("discard_binding_id", net.minecraft.core.UUIDUtil.CODEC,binding);
        f.s.industry.putLong("discard_binding_pos",chestPos.asLong());
        f.d.stock.setItem(0,new ItemStack(Items.STONE,3));
        for(int i=1;i<BuilderData.STORAGE;i++)f.d.stock.setItem(i,new ItemStack(Items.SAND,64));
        startSupportFixture(f);
        h.onEachTick(()->{
            if(chest.countItem(Items.SAND)==0){
                check(j.placed==0&&f.d.charge==30&&f.l.getBlockState(f.origin).is(Blocks.DIRT),
                    "Full storage changed the site before the discard trip");
            }
        });
        h.succeedWhen(()->{
            check(j.verified&&j.placed==1,"The verified project did not recover from full storage: "+j.status);
            check(f.d.charge==29&&f.d.stock.countItem(Items.DIRT)==1&&chest.countItem(Items.DIRT)==0
                    &&chest.countItem(Items.SAND)==(BuilderData.STORAGE-1)*64
                    &&f.d.stock.countItem(Items.SAND)==0&&dropped(f.l,AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(f.origin)).inflate(2),Items.DIRT)==0,
                "Professional discard or replacement duplicated or lost items");
            System.out.println("BUILDER_REPLACEMENT_FULL_STORAGE_RESUMED_PASSED");
            f.v.discard();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1400,environment="residenciasaldeoes:batch/builder_supply_preparation")
    public static void builder_organizes_then_collects_five_materials_in_two_supplier_visits(GameTestHelper h){
        withBuilderYard(h,BuilderGameTests::exerciseBuilderMaterialTrips);
    }

    private static void exerciseBuilderMaterialTrips(GameTestHelper h){
        var f=fixture(h);
        groundToPost(f);
        var blocks=List.of(Blocks.STONE,Blocks.GLASS,Blocks.BRICKS,Blocks.OAK_PLANKS,Blocks.COBBLESTONE);
        var cells=new ArrayList<Blueprint.Cell>();
        for(int i=0;i<10;i++)cells.add(new Blueprint.Cell(new BlockPos(i,0,0),blocks.get(i%5).defaultBlockState()));
        var b=new Blueprint(UUID.randomUUID(),"Cinco materiais",new BlockPos(10,1,1),cells,"batch supply");
        f.d.library.put(b.id,b);
        var j=job(f,b,false);
        var discard=bindBuilderTestBarrel(f.l,f.s,f.s.pos.south(3));
        var near=bindBuilderTestSupplier(f,f.s.pos.east(4).south(1),f.s.pos.east(5).south(1));
        var far=bindBuilderTestSupplier(f,f.s.pos.east(8).north(2),f.s.pos.east(9).north(2));
        f.d.stock.setItem(0,new ItemStack(Items.STONE));
        f.d.stock.setItem(1,new ItemStack(Items.INK_SAC,3));
        for(int i=2;i<BuilderData.STORAGE;i++)f.d.stock.setItem(i,new ItemStack(Items.SAND,64));
        near.setItem(0,new ItemStack(Items.STONE,3));
        near.setItem(1,new ItemStack(Items.GLASS,3));
        near.setItem(2,new ItemStack(Items.BRICKS,3));
        far.setItem(0,new ItemStack(Items.OAK_PLANKS,3));
        far.setItem(1,new ItemStack(Items.COBBLESTONE,3));
        startSupportFixture(f);
        var nearReached=new boolean[1];
        var farReached=new boolean[1];
        h.onEachTick(()->{
            if(!nearReached[0]&&near.getItem(0).getCount()==2){
                check(near.getItem(1).getCount()==1&&near.getItem(2).getCount()==1&&j.placed==0
                    &&f.v.blockPosition().distSqr(near.getBlockPos())<=16
                    &&discard.countItem(Items.SAND)==(BuilderData.STORAGE-2)*64,"The first visit split the batch or skipped the discard");
                nearReached[0]=true;
            }
            if(!farReached[0]&&far.getItem(0).getCount()==1){
                check(far.getItem(1).getCount()==1&&j.placed==0&&f.v.blockPosition().distSqr(far.getBlockPos())<=16,
                    "The second visit split the batch or started placing before supply");
                farReached[0]=true;
            }
        });
        h.succeedWhen(()->{
            check(j.verified&&j.placed==10,"The supplied project did not finish: "+j.status);
            check(nearReached[0]&&farReached[0]&&f.d.charge==20&&f.d.stock.countItem(Items.INK_SAC)==3,
                "Supply trips, protected stock, or construction payment disagreed");
            check(near.getItem(0).getCount()==2&&near.getItem(1).getCount()==1&&near.getItem(2).getCount()==1
                &&far.getItem(0).getCount()==1&&far.getItem(1).getCount()==1,"Sources were revisited for unnecessary items");
            System.out.println("BUILDER_SUPPLY_TWO_VISITS_FIVE_MATERIALS_PASSED");
            near.clearContent();
            far.clearContent();
            discard.clearContent();
            f.v.discard();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=650,environment="residenciasaldeoes:batch/builder_supply_reporting")
    public static void locked_supplier_is_reported_as_blocked_then_fetched_after_unlock(GameTestHelper h){
        withBuilderYard(h,BuilderGameTests::exerciseLockedBuilderSupplier);
    }

    private static void exerciseLockedBuilderSupplier(GameTestHelper h){
        var f=fixture(h);
        groundToPost(f);
        var schema=supportBlueprint(f,new BlockPos(1,1,1),List.of(cell(BlockPos.ZERO,Blocks.GLASS)));
        var job=job(f,schema,false);
        var supplier=bindBuilderTestSupplier(f,f.s.pos.east(5).north(2),f.s.pos.east(6).north(2));
        supplier.setItem(0,new ItemStack(Items.GLASS));
        ForgeFixtures.requireContainerKey(supplier, "BuilderSecret");
        startSupportFixture(f);
        boolean[] notified={false};
        h.onEachTick(()->{
            if(job.status.startsWith("Aguardando material:"))
                throw new GameTestAssertException(net.minecraft.network.chat.Component.literal("Existing supplier item was reported missing"), 0);
            if(notified[0]||!job.status.equals("Acesso ao material bloqueado."))return;
            check(supplier.countItem(Items.GLASS)==1&&job.placed==0,"Locked supplier was accessed");
            ForgeFixtures.removeContainerKey(supplier);
            notified[0]=true;
        });
        h.succeedWhen(()->{
            check(notified[0]&&job.verified&&job.placed==1,"Builder did not resume once material became accessible: "+job.status);
            check(supplier.countItem(Items.GLASS)==0&&f.l.getBlockState(job.origin).is(Blocks.GLASS),"Material was not physically collected and placed");
            f.v.discard();
        });
    }

    private static BarrelBlockEntity bindBuilderTestSupplier(F f,BlockPos post,BlockPos chest){
        f.l.setBlock(post,WorkModule.PROFESSIONAL.get(Profession.LUMBERJACK).get().defaultBlockState(),3);
        return bindBuilderTestBarrel(f.l,((WorkBlockEntity)f.l.getBlockEntity(post)).station(),chest);
    }

    private static BarrelBlockEntity bindBuilderTestBarrel(ServerLevel level,EmploymentData.Station station,BlockPos at){
        level.setBlock(at,Blocks.BARREL.defaultBlockState(),3);
        var barrel=(BarrelBlockEntity)level.getBlockEntity(at);
        var id=UUID.randomUUID();
        br.com.kraftcity.persistence.KraftBlockMetadata.get(barrel).store("KraftCityDiscardIdentity", net.minecraft.core.UUIDUtil.CODEC, id);
        station.industry.store("discard_binding_id", net.minecraft.core.UUIDUtil.CODEC,id);
        station.industry.putLong("discard_binding_pos",at.asLong());
        return barrel;
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=750,environment="residenciasaldeoes:batch/builder_paper_return")
    public static void verified_builder_returns_one_paper_after_busy_output_and_reload(GameTestHelper h){
        withBuilderYard(h,BuilderGameTests::exerciseVerifiedBuilderReturnsOnePaper);
    }

    private static void exerciseVerifiedBuilderReturnsOnePaper(GameTestHelper h){
        var f=fixture(h);
        groundToPost(f);
        var b=blueprint(f,1);
        var used=paper(f,b);
        var usedStack=new ItemStack(BuilderModule.PAPER.get());
        br.com.kraftcity.persistence.ItemMetadata.update(usedStack, data -> data.store("KraftCityPaper", net.minecraft.core.UUIDUtil.CODEC, used.id));
        f.d.stock.setItem(BuilderData.PLAN,usedStack);
        check(f.d.start(used.id,false).equals("Obra iniciada.")&&f.d.stock.getItem(BuilderData.PLAN).isEmpty(),
            "Starting a project did not secure its physical paper");
        var unrelated=paper(f,b);
        var otherStack=new ItemStack(BuilderModule.PAPER.get());
        br.com.kraftcity.persistence.ItemMetadata.update(otherStack, data -> data.store("KraftCityPaper", net.minecraft.core.UUIDUtil.CODEC, unrelated.id));
        f.d.stock.setItem(BuilderData.PLAN,otherStack);
        f.d.stock.setItem(BuilderData.OUTPUT,new ItemStack(Items.DIAMOND));
        var j=f.d.jobs.get(used.job);
        startSupportFixture(f);
        j.paused=true;
        var first=new boolean[1];
        h.runAfterDelay(20,()->{
            check(j.placed==0&&!j.verified&&f.d.stock.getItem(BuilderData.OUTPUT).is(Items.DIAMOND),
                "A paused project returned a paper");
            j.paused=false;
            fill(f,Items.STONE,1);
        });
        h.onEachTick(()->{
            if(!j.verified||first[0])return;
            first[0]=true;
            check(f.d.stock.getItem(BuilderData.OUTPUT).is(Items.DIAMOND),"Completion overwrote the occupied output");
            var restored=BuilderData.load(f.d.save(new CompoundTag()));
            f.l.getServer().overworld().getDataStorage().set(BuilderData.TYPE,restored);
            restored.stock.removeItemNoUpdate(BuilderData.OUTPUT);
            h.runAfterDelay(5,()->{
                check(restored.stock.getItem(BuilderData.OUTPUT).is(BuilderModule.BLANK.get())
                    &&restored.stock.getItem(BuilderData.OUTPUT).getCount()==1
                    &&ItemStack.matches(restored.stock.getItem(BuilderData.PLAN),otherStack)
                    &&restored.library.containsKey(b.id),"The reloaded receipt did not return one blank or modified the other blueprint");
                restored.stock.removeItemNoUpdate(BuilderData.OUTPUT);
                var again=BuilderData.load(restored.save(new CompoundTag()));
                f.l.getServer().overworld().getDataStorage().set(BuilderData.TYPE,again);
                h.runAfterDelay(30,()->{
                    check(again.stock.getItem(BuilderData.OUTPUT).isEmpty(),"The same project returned a second blank after reload");
                    System.out.println("BUILDER_PAPER_RETURN_BUSY_OUTPUT_RELOADED_ONCE_PASSED");
                    f.v.discard();
                    h.succeed();
                });
            });
        });
    }

    private static int dropped(ServerLevel level,AABB area,Item item){
        return level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,area,drop->drop.getItem().is(item))
            .stream().mapToInt(drop->drop.getItem().getCount()).sum();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void missing_material_or_charge_pauses_without_progress(GameTestHelper h){var f=fixture(h);var b=blueprint(f,1);var j=job(f,b,false);f.d.charge=5;action(f,b,j,0);check(j.placed==0&&f.d.charge==5,"No-material placement");fill(f,Items.STONE,1);f.d.charge=0;action(f,b,j,0);check(f.d.stock.getItem(0).getCount()==1&&j.placed==0,"No-charge placement");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder")
    public static void automatic_charge_waits_for_a_full_emerald_and_adds_exactly_500(GameTestHelper h){
        var f=fixture(h);
        for(int emeralds=1;emeralds<=4;emeralds++){
            f.d.charge=0;
            f.d.stock.setItem(BuilderData.EMERALDS,new ItemStack(Items.EMERALD,emeralds));
            f.d.refill();
            check(f.d.charge==Math.min(2,emeralds)*500
                    &&f.d.stock.getItem(BuilderData.EMERALDS).getCount()==Math.max(0,emeralds-2),"Wrong charge per emerald");
        }
        f.d.charge=800;
        f.d.stock.setItem(BuilderData.EMERALDS,new ItemStack(Items.EMERALD,2));
        f.d.refill();
        check(f.d.charge==800&&f.d.stock.getItem(BuilderData.EMERALDS).getCount()==2,"Partial refill lost energy");
        f.d.charge=500;
        f.d.refill();
        check(f.d.charge==1000&&f.d.stock.getItem(BuilderData.EMERALDS).getCount()==1,"Exact refill used the wrong amount");
        var b=blueprint(f,1);
        var j=job(f,b,false);
        fill(f,Items.STONE,1);
        action(f,b,j,0);
        check(j.placed==1&&f.d.charge==999&&f.d.stock.getItem(BuilderData.EMERALDS).getCount()==1,
            "A real placement must cost exactly one charge");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder")
    public static void builder_migrates_eighteen_slots_reservations_and_energy_then_shift_clicks_third_row(GameTestHelper h){
        var f=fixture(h);
        var blueprint=blueprint(f,1);
        var job=job(f,blueprint,false);
        var current=new BuilderData.Task(0,f.v.getUUID());
        current.elapsed=17;
        job.tasks.put(0,current);
        for(int i=0;i<18;i++)f.d.stock.setItem(i,new ItemStack(Items.STONE,i+1));
        f.d.stock.setItem(BuilderData.EMERALDS,new ItemStack(Items.EMERALD,3));
        f.d.charge=250;
        var legacy=f.d.save(new CompoundTag());
        legacy.putInt("schema",1);
        var restored=BuilderData.load(legacy);
        check(restored.charge==500&&restored.stock.getItem(BuilderData.EMERALDS).getCount()==3,
            "Old energy percentage or protected emeralds were not migrated");
        check(restored.jobs.get(job.id).tasks.get(0).elapsed==17,"The existing material reservation or timer was lost");
        for(int i=0;i<18;i++)check(ItemStack.matches(restored.stock.getItem(i),f.d.stock.getItem(i)),
            "Migration moved or altered old slot "+i);
        for(int i=18;i<27;i++)check(restored.stock.getItem(i).isEmpty(),"The third row should be empty in a normal old save");
        f.l.getServer().overworld().getDataStorage().set(BuilderData.TYPE,restored);
        var menu=new BuilderMenu(41,f.p.getInventory(),f.s,null);
        menu.page=BuilderMenu.PROJECTS;
        for(int i=18;i<27;i++){
            f.p.getInventory().setItem(0,new ItemStack(Items.COBBLESTONE,64));
            check(menu.getSlot(i).isActive()&&!menu.quickMoveStack(f.p,60).isEmpty()
                &&restored.stock.getItem(i).is(Items.COBBLESTONE)&&restored.stock.getItem(i).getCount()==64
                &&f.p.getInventory().getItem(0).isEmpty(),"Shift-click did not use the third row "+i);
        }
        f.p.getInventory().setItem(0,new ItemStack(Items.BRICKS));
        check(menu.quickMoveStack(f.p,60).isEmpty()&&f.p.getInventory().getItem(0).is(Items.BRICKS),
            "A full 27-slot stock accepted an incompatible item");
        var reloaded=BuilderData.load(restored.save(new CompoundTag()));
        check(reloaded.charge==500&&reloaded.stock.countItem(Items.COBBLESTONE)==9*64
            &&reloaded.stock.countItem(Items.STONE)==171&&EmploymentData.COMMON==18,
            "New format lost, duplicated, or remigrated the inventory");
        check(!menu.quickMoveStack(f.p,26).isEmpty()&&restored.stock.getItem(26).isEmpty(),
            "The last slot cannot be transferred back to the player");
        System.out.println("BUILDER_27_SLOTS_MIGRATION_RESERVATION_AND_SHIFT_CLICK_PASSED");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void level_thresholds_and_durations_are_cumulative(GameTestHelper h){fixture(h);long[] xp={0,249,250,499,500,724,725,999,1000};int[] levels={1,1,2,2,3,3,4,4,5};for(int i=0;i<xp.length;i++)check(BuilderWork.level(xp[i])==levels[i]&&BuilderWork.duration(xp[i])==(6-levels[i])*10,"Builder level/time "+xp[i]);h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void timer_persists_pause_and_does_not_grant_free_progress(GameTestHelper h){var f=fixture(h);var b=blueprint(f,1);var j=job(f,b,false);fill(f,Items.STONE,1);f.d.charge=5;var t=new BuilderData.Task(0,f.v.getUUID());j.tasks.put(0,t);BuilderWork.step(f.l,f.d,j,b,f.s,f.v,t,20);check(t.elapsed==20,"Initial timer");j.paused=true;BuilderWork.step(f.l,f.d,j,b,f.s,f.v,t,20);check(t.elapsed==20&&j.placed==0,"Pause time credit");var r=BuilderData.load(f.d.save(new CompoundTag()));check(r.jobs.get(j.id).tasks.get(0).elapsed==20&&r.stock.getItem(0).getCount()==1&&r.charge==5,"Timer/inventory reload");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void night_housing_loss_rehire_retains_progress_and_no_free_employment(GameTestHelper h){var f=fixture(h);var b=blueprint(f,1);var j=job(f,b,false);fill(f,Items.STONE,1);f.d.charge=5;br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 14000);action(f,b,j,0);check(j.placed==0,"Night construction");br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 1000);WorkforceData.get(f.l).setProgress(f.v.getUUID(),Profession.BUILDER.id(),4,300);ResidenceData.get(f.l).unlink(f.l,f.v.getUUID());check(f.s.worker==null&&j.workers.isEmpty(),"Lost housing kept worker");check(ResidenceData.get(f.l).link(f.l,f.home,f.v).equals("ok")&&f.s.worker==null,"Rehouse auto-hired");f.p.setPos(f.s.pos.getX()+.5,f.s.pos.getY(),f.s.pos.getZ()+1.5);f.s.setItem(31,ItemStack.EMPTY);check(Employment.hire(f.p,f.s,f.v.getUUID(),Profession.BUILDER).equals("ok")&&WorkforceData.get(f.l).progress(f.v.getUUID(),Profession.BUILDER.id()).xp()==300,"Free builder rehire history");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void broken_post_token_has_no_global_items_and_other_posts_keep_stock(GameTestHelper h){var f=fixture(h);f.d.stock.setItem(0,new ItemStack(Items.DIAMOND,31));f.d.ink=700;f.d.charge=200;f.l.removeBlock(f.s.pos,false);check(f.s.worker==null&&!f.s.active&&f.d.stock.getItem(0).getCount()==31&&f.d.ink==700&&f.d.charge==200,"Post break erased global stock");var items=f.l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(f.s.pos)).inflate(2),e->br.com.kraftcity.persistence.ItemMetadata.hasData(e.getItem())&&br.com.kraftcity.persistence.ItemMetadata.copy(e.getItem()).read("KraftCityStation", net.minecraft.core.UUIDUtil.CODEC).isPresent());check(items.size()==1&&!br.com.kraftcity.persistence.ItemMetadata.copyOrEmpty(items.get(0).getItem()).toString().contains("diamond"),"Global inventory copied into token");h.succeed();}
    public static final class Veto {private final UUID station;public Veto(UUID id){station=id;}public boolean onBuilderProtection(br.com.kraftcity.industry.WorkActionEvent e){return e.station.id.equals(station)&&e.action.equals("builder_place");}}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void forge_protection_veto_keeps_items_charge_and_world(GameTestHelper h){var f=fixture(h);var b=blueprint(f,1);var j=job(f,b,false);fill(f,Items.STONE,1);f.d.charge=5;var veto=new Veto(f.s.id);
        var workVeto = br.com.kraftcity.test.ForgeFixtures.veto(br.com.kraftcity.industry.WorkActionEvent.class, veto::onBuilderProtection);try{action(f,b,j,0);}finally{net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(workVeto);}check(f.l.getBlockState(f.origin).isAir()&&f.d.charge==5&&f.d.stock.getItem(0).getCount()==1&&j.placed==0,"Protection consumed resources");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void bed_pair_costs_one_item_two_real_blocks_and_two_charge(GameTestHelper h){var f=fixture(h);var foot=br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).defaultBlockState().setValue(BedBlock.FACING,Direction.EAST).setValue(BedBlock.PART,BedPart.FOOT);var head=foot.setValue(BedBlock.PART,BedPart.HEAD);var b=new Blueprint(UUID.randomUUID(),"Cama",new BlockPos(2,1,1),List.of(new Blueprint.Cell(BlockPos.ZERO,foot),new Blueprint.Cell(new BlockPos(1,0,0),head)),"bed");f.d.library.put(b.id,b);var j=job(f,b,false);fill(f,br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).asItem(),1);f.d.charge=5;check(BuilderWork.requirements(f.l,j,b).getOrDefault(br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).asItem(),0)==1,"Fetch would overdraw bed pair");action(f,b,j,0);check(!BuilderWork.requirements(f.l,j,b).containsKey(br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).asItem()),"Pair receipt lost");action(f,b,j,1);check(j.placed==2&&f.d.stock.getItem(0).isEmpty()&&f.d.charge==3&&f.l.getBlockState(f.origin).is(br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED))&&f.l.getBlockState(f.origin.east()).is(br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED)),"Bed multi-block cost");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void water_bucket_returns_empty_bucket_no_free_fluid(GameTestHelper h){var f=fixture(h);var b=new Blueprint(UUID.randomUUID(),"Água",new BlockPos(1,1,1),List.of(new Blueprint.Cell(BlockPos.ZERO,Blocks.WATER.defaultBlockState())),"water");f.d.library.put(b.id,b);var j=job(f,b,false);fill(f,Items.WATER_BUCKET,1);f.d.charge=5;action(f,b,j,0);check(j.placed==1&&f.d.stock.getItem(0).is(Items.BUCKET)&&f.d.charge==4,"Fluid cost/remnant");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void overlapping_jobs_and_sensitive_blocks_are_rejected(GameTestHelper h){var f=fixture(h);var b=blueprint(f,1);job(f,b,false);var p=paper(f,b);check(!f.d.start(p.id,false).equals("Obra iniciada."),"Overlapping construction");var unsafe=new Blueprint(UUID.randomUUID(),"Comando",new BlockPos(1,1,1),List.of(new Blueprint.Cell(BlockPos.ZERO,Blocks.COMMAND_BLOCK.defaultBlockState())),"unsafe");f.d.library.put(unsafe.id,unsafe);check(!f.d.start(paper(f,unsafe).id,true).equals("Obra iniciada."),"Command block built");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void waterlogged_material_requires_real_water_before_work_progress(GameTestHelper h){var f=fixture(h);var state=Blocks.OAK_SLAB.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED,true);var b=new Blueprint(UUID.randomUUID(),"Alagado",new BlockPos(1,1,1),List.of(new Blueprint.Cell(BlockPos.ZERO,state)),"");f.d.library.put(b.id,b);var j=job(f,b,false);fill(f,Items.OAK_SLAB,1);f.d.charge=5;action(f,b,j,0);check(j.placed==0&&j.tasks.values().stream().noneMatch(task->task.elapsed>0)&&f.d.charge==5,"Free water/time");fill(f,Items.WATER_BUCKET,1);action(f,b,j,0);check(j.placed==1&&f.l.getBlockState(f.origin).getValue(BlockStateProperties.WATERLOGGED)&&BuilderWork.has(f.d.stock,Items.BUCKET),"Waterlogged transaction");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void full_stock_reuses_consumed_water_bucket_slot_without_loss(GameTestHelper h){var f=fixture(h);var state=Blocks.OAK_SLAB.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED,true);var b=new Blueprint(UUID.randomUUID(),"Balde",new BlockPos(1,1,1),List.of(new Blueprint.Cell(BlockPos.ZERO,state)),"");f.d.library.put(b.id,b);var j=job(f,b,false);f.d.stock.setItem(0,new ItemStack(Items.OAK_SLAB,2));f.d.stock.setItem(1,new ItemStack(Items.WATER_BUCKET));for(int i=2;i<BuilderData.STORAGE;i++)f.d.stock.setItem(i,new ItemStack(Items.DIRT,64));f.d.charge=5;action(f,b,j,0);check(j.placed==1&&f.d.stock.getItem(0).getCount()==1&&f.d.stock.getItem(1).is(Items.BUCKET),"Consumed water must free its own slot");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void preserve_does_not_destroy_replaceable_plants(GameTestHelper h){var f=fixture(h);var b=blueprint(f,1);var j=job(f,b,false);fill(f,Items.STONE,1);f.d.charge=5;f.l.setBlock(f.origin,Blocks.SHORT_GRASS.defaultBlockState(),3);action(f,b,j,0);check(f.l.getBlockState(f.origin).is(Blocks.SHORT_GRASS)&&j.placed==0&&f.d.charge==5,"Preserve removed plant");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void canonical_native_digest_deduplicates_reordered_cells(GameTestHelper h){var f=fixture(h);var b=blueprint(f,3);var cells=new ArrayList<>(b.cells);Collections.reverse(cells);var other=new Blueprint(UUID.randomUUID(),"Outro nome",b.size,cells,"untrusted");check(b.digest.equals(other.digest),"Content hash depends on order/name/id");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void cancelled_job_resumes_same_identity_without_reusing_paper(GameTestHelper h){var f=fixture(h);var b=blueprint(f,2);var j=job(f,b,false);fill(f,Items.STONE,2);f.d.charge=5;action(f,b,j,0);j.cancelled=true;j.workers.clear();j.tasks.clear();check(f.d.resume(j).equals("Obra retomada.")&&!j.cancelled&&j.done.get(0)&&j.placed==1&&f.d.jobs.size()==1,"Resume reset completed work");check(!f.d.start(j.paper,false).equals("Obra iniciada."),"Cancelled identity replay");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void cancelled_job_cannot_resume_over_another_active_project(GameTestHelper h){var f=fixture(h);var b=blueprint(f,2);var j=job(f,b,false);j.cancelled=true;var second=paper(f,b);check(f.d.start(second.id,false).equals("Obra iniciada."),"New project after cancel");check(!f.d.resume(j).equals("Obra retomada.")&&j.cancelled,"Resume overlapping project");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder")
    public static void transformed_work_positions_use_all_four_faces(GameTestHelper h){
        var f=fixture(h);
        var schema=blueprint(f,9);
        var paper=paper(f,schema);
        paper.rotation=1;
        paper.mirror=1;
        f.d.start(paper.id,false);
        var job=f.d.jobs.get(paper.job);
        var relative=new ArrayList<BlockPos>();
        for(int i=0;i<4;i++){
            var stand=BuilderWork.spot(f.l,schema,job,i,f.v);
            check(stand!=null,"No safe stand for worker "+i);
            relative.add(stand.subtract(job.origin));
        }
        var size=schema.transformedSize(paper.rotation);
        check(relative.get(0).getZ()==size.getZ()+1&&relative.get(1).getX()==size.getX()+1
            &&relative.get(2).getX()==-2&&relative.get(3).getZ()==-2,"One or more transformed faces were incorrect: "+relative);
        check(new HashSet<>(relative).size()==4,"Different faces received the same stand");
        var obstruction=job.origin.offset(relative.get(1));
        for(int y=-1;y<=3;y++)f.l.setBlock(obstruction.offset(0,y,0),Blocks.STONE.defaultBlockState(),3);
        var alternate=BuilderWork.spot(f.l,schema,job,1,f.v);
        check(alternate!=null&&alternate.getX()==obstruction.getX()&&!alternate.equals(obstruction),"Obstruction changed the worker's face");
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder_recruitment_stands") public static void recruit_six_nearest_range_and_no_double_assignment(GameTestHelper h){var f=fixture(h);var b=blueprint(f,1);var p=paper(f,b);f.d.start(p.id,false);var j=f.d.jobs.get(p.job);var created=new ArrayList<Villager>();created.add(f.v);f.v.setNoAi(false);try{for(int i=0;i<8;i++){var post=f.origin.offset(i==7?151:(i+1)*10,0,0);var home=post.offset(0,-1,3);f.l.setBlock(home,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState(),3);((br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)f.l.getBlockEntity(home)).setDimensions(11, 11);var v=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);v.setAge(0);v.setNoAi(false);v.setPos(f.origin.getX()+.5,f.origin.getY(),f.origin.getZ()+1.5);f.l.addFreshEntity(v);check(ResidenceData.get(f.l).link(f.l,home,v).equals("ok"),"Extra home");created.add(v);f.l.setBlock(post,WorkModule.BUILDER.get().defaultBlockState(),3);var s=((WorkBlockEntity)f.l.getBlockEntity(post)).station();s.setItem(31,new ItemStack(Items.EMERALD,10));f.p.setPos(post.getX()+.5,post.getY(),post.getZ()+1.5);String result=Employment.hire(f.p,s,v.getUUID(),Profession.BUILDER);check(result.equals("ok"),"Extra hire "+i+": "+result);}BuilderWork.recruit(f.l,f.d,j,b);check(j.workers.size()==6&&!j.workers.containsKey(created.get(8).getUUID()),"Six nearest/range");var second=paper(f,b);second.origin=f.origin.south(12);f.d.start(second.id,false);var other=f.d.jobs.get(second.job);BuilderWork.recruit(f.l,f.d,other,b);check(Collections.disjoint(j.workers.keySet(),other.workers.keySet()),"Worker in two jobs");check(j.workers.keySet().stream().allMatch(id->EmploymentData.get(f.l).assigned(id).pos.distSqr(j.origin)<=22500),"Recruit beyond150");other.paused=true;var invited=new HashSet<>(j.workers.keySet());int arrivalOrder=0;
        for(var id:j.workers.keySet()){
            var v=(Villager)f.l.getEntity(id);
            var stand=arrivalOrder<4?BuilderWork.spot(f.l,b,j,arrivalOrder,v):f.origin.south(4+arrivalOrder);
            check(stand!=null,"Missing rollout stand");v.setPos(Vec3.atBottomCenterOf(stand));v.setOnGround(true);arrivalOrder++;
        }
        fill(f,Items.STONE,1);
        f.d.charge=10;
        BuilderWork.tick(f.l);var roles=j.workers.values().stream().filter(role->role>=0).toList();check(roles.size()==4&&roles.stream().allMatch(role->role<4)&&new HashSet<>(roles).size()==4,"First four arrivals");
        check(j.workers.keySet().stream().map(j::standingPosition).filter(Objects::nonNull).distinct().count()==4,"Overlapping assigned stands");check(j.workers.keySet().equals(invited)&&j.workers.values().stream().filter(role->role<0).count()==2,"Two excess workers reserved for logistics");}finally{created.forEach(v->v.setNoAi(true));}h.succeed();}

    public static final class PlaceVeto {private final BlockPos pos;private final ServerLevel level;private final UUID worker;private final boolean removeHome;PlaceVeto(F f,boolean removeHome){pos=f.origin;level=f.l;worker=f.v.getUUID();this.removeHome=removeHome;}public boolean onPlace(net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent e){if(!e.getPos().equals(pos))return false;if(removeHome)ResidenceData.get(level).unlink(level,worker);return !removeHome;}}
    public static final class MutatingPlaceVeto {private final F f;MutatingPlaceVeto(F f){this.f=f;}public boolean onPlace(net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent e){if(!e.getPos().equals(f.origin))return false;f.l.setBlock(f.origin,Blocks.GOLD_BLOCK.defaultBlockState(),2);return true;}}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void vanilla_forge_place_veto_rolls_back_world_and_all_costs(GameTestHelper h){var f=fixture(h);var b=blueprint(f,1);var j=job(f,b,false);fill(f,Items.STONE,1);f.d.charge=5;var veto=new PlaceVeto(f,false);
        var forgePlace = br.com.kraftcity.test.ForgeFixtures.veto(net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent.class, veto::onPlace);try{action(f,b,j,0);}finally{net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(forgePlace);}check(f.l.getBlockState(f.origin).isAir()&&f.d.charge==5&&f.d.stock.getItem(0).getCount()==1&&j.placed==0,"Forge place rollback");var mutation=new MutatingPlaceVeto(f);
        var forgeMutation = br.com.kraftcity.test.ForgeFixtures.observe(net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent.class, mutation::onPlace);try{action(f,b,j,0);}finally{net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(forgeMutation);}check(f.l.getBlockState(f.origin).isAir()&&f.d.charge==5&&f.d.stock.getItem(0).getCount()==1&&j.placed==0,"Mutated canceled placement escaped rollback");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void housing_removed_during_place_callback_rolls_back_transaction(GameTestHelper h){var f=fixture(h);var b=blueprint(f,1);var j=job(f,b,false);fill(f,Items.STONE,1);f.d.charge=5;var veto=new PlaceVeto(f,true);
        var forgePlace = br.com.kraftcity.test.ForgeFixtures.veto(net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent.class, veto::onPlace);try{action(f,b,j,0);}finally{net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(forgePlace);}check(f.l.getBlockState(f.origin).isAir()&&f.d.charge==5&&f.d.stock.getItem(0).getCount()==1&&f.s.worker==null&&j.placed==0,"Callback housing race lost items");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void unloaded_project_does_not_load_chunk_or_consume_material(GameTestHelper h){var f=fixture(h);var b=blueprint(f,1);var p=paper(f,b);p.origin=new BlockPos(1000000,70,1000000);f.d.start(p.id,false);var j=f.d.jobs.get(p.job);j.workers.put(f.v.getUUID(),0);fill(f,Items.STONE,1);f.d.charge=5;int x=p.origin.getX()>>4,z=p.origin.getZ()>>4;check(f.l.getChunkSource().getChunkNow(x,z)==null,"Unloaded fixture");BuilderWork.tick(f.l);check(f.l.getChunkSource().getChunkNow(x,z)==null&&j.placed==0&&f.d.charge==5&&f.d.stock.getItem(0).getCount()==1,"Project force-loaded chunk");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void locked_supply_barrel_is_not_opened_or_emptied(GameTestHelper h){var f=fixture(h);var b=blueprint(f,1);var j=job(f,b,false);var at=f.s.pos.south(3);f.l.setBlock(at,Blocks.BARREL.defaultBlockState(),3);var barrel=(BarrelBlockEntity)f.l.getBlockEntity(at);barrel.setItem(0,new ItemStack(Items.STONE,5));ForgeFixtures.requireContainerKey(barrel, "BuilderSecret");f.d.charge=5;action(f,b,j,0);check(barrel.getItem(0).getCount()==5&&f.d.stock.getItem(0).isEmpty()&&j.placed==0,"Opened locked supply");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder") public static void file_import_rejects_symlink_without_reading_target(GameTestHelper h) throws Exception {var f=fixture(h);var b=blueprint(f,1);var dir=Files.createTempDirectory("kc-link-test");var target=Files.createTempFile("kc-private",".nbt");NbtIo.writeCompressed(b.save(),target);var link=dir.resolve("link.nbt");Files.createSymbolicLink(link,target);boolean denied=false;try{BlueprintLibrary.readFile(dir,link);}catch(Exception e){denied=true;}Files.delete(link);Files.delete(target);Files.delete(dir);check(denied,"Read symbolic-link target");h.succeed();}

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=160,environment="residenciasaldeoes:batch/builder_clock") public static void cancelled_idle_time_never_becomes_construction_progress(GameTestHelper h){
        withBuilderYard(h,BuilderGameTests::exerciseCancelledIdleTimeNeverBecomes);
    }

    private static void exerciseCancelledIdleTimeNeverBecomes(GameTestHelper h){var f=fixture(h);var b=blueprint(f,1);var j=job(f,b,false);fill(f,Items.STONE,1);f.d.charge=5;BuilderWork.tick(f.l);int initialAge=f.v.tickCount;j.cancelled=true;j.workers.clear();h.runAtTickTime(40,()->{check(f.v.tickCount>initialAge,"Idle fixture entity did not tick");j.cancelled=false;j.workers.put(f.v.getUUID(),0);f.v.setNoAi(false);BuilderWork.tick(f.l);check(j.tasks.size()==1&&j.tasks.get(0).elapsed==0&&j.placed==0&&f.d.charge==5,"Idle time credited to a resumed task");f.v.setNoAi(true);j.cancelled=true;j.workers.clear();h.succeed();});}


    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder")
    public static void planning_native_files_have_stable_ids_and_preserve_incompatible_cells(GameTestHelper h) throws Exception {
        var f=fixture(h);
        var dir=Files.createTempDirectory("kraftcity-planning");
        var a=dir.resolve("Casa A.nbt");
        var b=dir.resolve("Casa B.nbt");
        try{
            for(int edge:new int[]{3,14,32}){
                var cells=new ArrayList<Blueprint.Cell>();
                for(var pos:BlockPos.betweenClosed(BlockPos.ZERO,new BlockPos(edge-1,edge-1,edge-1)))
                    cells.add(new Blueprint.Cell(pos.immutable(),Blocks.STONE.defaultBlockState()));
                var schema=new Blueprint(UUID.randomUUID(),"Casa",new BlockPos(edge,edge,edge),cells,"");
                NbtIo.writeCompressed(schema.save(),a);
                var loaded=BlueprintLibrary.readFile(dir,a);
                check(loaded.size.equals(schema.size)&&loaded.cells.size()==edge*edge*edge,"Native size/count "+edge);
            }
            var source=new Blueprint(UUID.randomUUID(),"Casa",new BlockPos(3,1,1),List.of(
                new Blueprint.Cell(BlockPos.ZERO,Blocks.STONE.defaultBlockState()),
                new Blueprint.Cell(new BlockPos(1,0,0),Blocks.DIRT.defaultBlockState()),
                new Blueprint.Cell(new BlockPos(2,0,0),Blocks.CHEST.defaultBlockState())),"");
            var tag=source.save();
            tag.getListOrEmpty("palette").getCompoundOrEmpty(1).putString("Name","create:missing_gearbox");
            var privateData=new CompoundTag();privateData.putString("Command","private");
            tag.getListOrEmpty("blocks").getCompoundOrEmpty(2).put("nbt",privateData);
            var entities=new ListTag();entities.add(privateData);tag.put("entities",entities);
            NbtIo.writeCompressed(tag,a);NbtIo.writeCompressed(tag,b);
            var loaded=BlueprintLibrary.readFile(dir,a);
            check(loaded.id.equals(BlueprintLibrary.readFile(dir,b).id)&&loaded.name.equals("Casa A"),"Content identity changed on rename");
            check(loaded.unresolved(new BlockPos(1,0,0))&&loaded.problems.get(0).contains("create:missing_gearbox"),"Missing mod was not reported");
            check(loaded.cells.size()==3&&loaded.materials.get(Items.STONE)==1&&!loaded.materials.containsKey(Items.DIRT),"Compatible cells were lost or substituted");
            check(!loaded.save().toString().contains("private"),"Entity/block NBT leaked");
            f.d.library.put(loaded.id,loaded);
            var reopened=BuilderData.load(f.d.save(new CompoundTag()));
            check(reopened.library.get(loaded.id).save().equals(loaded.save()),"Incompatible scheme not persisted");
            check(!f.d.start(paper(f,loaded).id,false).equals("Obra iniciada."),"Incompatible scheme started");
            Files.write(b,new byte[]{0,1,2,3});
            boolean denied=false;
            try{BlueprintLibrary.readFile(dir,b);}catch(java.io.IOException expected){denied=true;}
            check(denied,"Broken gzip accepted");
        }finally{
            Files.deleteIfExists(a);Files.deleteIfExists(b);Files.deleteIfExists(dir);
        }
        h.succeed();
    }

    public static final class PlanningVeto {
        private final BlockPos pos;
        PlanningVeto(BlockPos pos){this.pos=pos;}
        public boolean reject(BuilderPlanning.AccessCheck event){
            return event.access==BuilderPlanning.Access.TERRAIN&&event.pos.equals(pos);
        }
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder")
    public static void planning_scans_protection_footprint_and_live_support(GameTestHelper h){
        var f=fixture(h);
        var top=Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF,DoubleBlockHalf.UPPER);
        var blueprint=new Blueprint(UUID.randomUUID(),"Porta",new BlockPos(5,3,1),List.of(
            new Blueprint.Cell(BlockPos.ZERO,Blocks.STONE.defaultBlockState()),
            new Blueprint.Cell(new BlockPos(1,0,0),Blocks.STONE.defaultBlockState()),
            new Blueprint.Cell(new BlockPos(2,0,0),Blocks.STONE.defaultBlockState()),
            new Blueprint.Cell(new BlockPos(3,0,0),Blocks.STONE.defaultBlockState()),
            new Blueprint.Cell(new BlockPos(4,0,0),Blocks.STONE.defaultBlockState()),
            new Blueprint.Cell(new BlockPos(4,1,0),top.setValue(DoorBlock.HALF,DoubleBlockHalf.LOWER)),
            new Blueprint.Cell(new BlockPos(4,2,0),top)),"");
        f.l.setBlock(f.origin,Blocks.STONE.defaultBlockState(),3);
        f.l.setBlock(f.origin.east(),Blocks.DIRT.defaultBlockState(),3);
        f.l.setBlock(f.origin.east(2),Blocks.CHEST.defaultBlockState(),3);
        var chest=(ChestBlockEntity)f.l.getBlockEntity(f.origin.east(2));
        chest.setItem(0,new ItemStack(Items.DIAMOND,7));
        f.l.setBlock(f.origin.east(3),WorkModule.BUILDER.get().defaultBlockState(),3);
        var placement=new BuilderPlanning.Placement(f.origin,0,0);
        var scan=new BuilderPlanning.Scan(blueprint,placement);
        check(scan.advance(f.l,f.p,3)==3&&!scan.complete(),"Scan ignored per-tick budget");
        scan.advance(f.l,f.p,99);
        check(scan.count(BuilderPlanning.Status.SATISFIED)==1&&scan.count(BuilderPlanning.Status.CONFLICT)==1
            &&scan.count(BuilderPlanning.Status.PROTECTED)==2&&scan.count(BuilderPlanning.Status.READY)==3,"Terrain categories or planned door support");
        check(scan.remaining().get(Items.STONE)==4&&scan.remaining().get(Items.OAK_DOOR)==1,"Door counted twice or matched block charged");
        check(chest.getItem(0).getCount()==7&&f.l.getBlockState(f.origin.east(4)).isAir()&&f.d.charge==0,"Planning changed the world or stock");
        f.l.removeBlock(f.origin.east(),false);
        f.l.removeBlock(f.origin.east(2),false);
        f.l.removeBlock(f.origin.east(3),false);
        var changed=new BuilderPlanning.Scan(blueprint,placement);
        changed.advance(f.l,f.p,99);
        check(changed.error().isEmpty()&&changed.count(BuilderPlanning.Status.READY)==6,"Live terrain correction not visible");
        var veto=new PlanningVeto(f.origin.east(4));
        var planningVeto = br.com.kraftcity.test.ForgeFixtures.veto(BuilderPlanning.AccessCheck.class, veto::reject);
        var denied=new BuilderPlanning.Scan(blueprint,placement);
        try{denied.advance(f.l,f.p,99);}finally{net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(planningVeto);}
        check(denied.count(BuilderPlanning.Status.PROTECTED)==1&&!denied.error().isEmpty(),"Claim planning hook not enforced");
        var voidSite=new BuilderPlanning.Placement(f.origin.atY((f.l.getMaxY() + 1)-1),0,0);
        var out=new BuilderPlanning.Scan(blueprint,voidSite);
        out.advance(f.l,f.p,99);
        check(!out.error().isEmpty()&&out.count(BuilderPlanning.Status.OUTSIDE)==2,"Upper footprint accepted outside world");
        var remote=new BlockPos(1000000,f.origin.getY(),1000000);
        var unloaded=new BuilderPlanning.Scan(blueprint,new BuilderPlanning.Placement(remote,0,0));
        unloaded.advance(f.l,f.p,99);
        check(unloaded.count(BuilderPlanning.Status.UNLOADED)==7&&f.l.getChunkSource().getChunkNow(remote.getX()>>4,remote.getZ()>>4)==null,"Preview loaded a chunk");
        var unsupported=new Blueprint(UUID.randomUUID(),"Solto",new BlockPos(1,1,1),
            List.of(new Blueprint.Cell(BlockPos.ZERO,Blocks.TORCH.defaultBlockState())),"");
        var noFloor=new BuilderPlanning.Scan(unsupported,new BuilderPlanning.Placement(f.origin.above(5),0,0));
        noFloor.advance(f.l,f.p,1);
        check(noFloor.count(BuilderPlanning.Status.UNSUPPORTED)==1,"Unsupported torch accepted");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder")
    public static void planning_specific_orientations_and_nonsquare_coordinates(GameTestHelper h){
        var f=fixture(h);
        var position=new BlockPos(3,1,0);
        var size=new BlockPos(5,2,3);
        var fence=Blocks.OAK_FENCE.defaultBlockState().setValue(FenceBlock.NORTH,true);
        var stairs=Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING,Direction.NORTH);
        var door=Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING,Direction.NORTH).setValue(DoorBlock.HINGE,DoorHingeSide.LEFT);
        var gate=Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING,Direction.NORTH);
        var trapdoor=Blocks.OAK_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.FACING,Direction.NORTH);
        var chest=Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING,Direction.NORTH);
        var bed=br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).defaultBlockState().setValue(BedBlock.FACING,Direction.NORTH);
        var sign=Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING,Direction.NORTH);
        for(var block:List.of(stairs,door,gate,trapdoor,chest,bed,sign)){
            check(Blueprint.transform(block,1,0).getValue(BlockStateProperties.HORIZONTAL_FACING)==Direction.EAST,"90° "+block);
            check(Blueprint.transform(block,2,0).getValue(BlockStateProperties.HORIZONTAL_FACING)==Direction.SOUTH,"180° "+block);
            check(Blueprint.transform(block,3,0).getValue(BlockStateProperties.HORIZONTAL_FACING)==Direction.WEST,"270° "+block);
            check(Blueprint.transform(block,1,2).getValue(BlockStateProperties.HORIZONTAL_FACING)==Direction.WEST,"Mirror followed by 90° "+block);
        }
        check(Blueprint.transform(door,0,1).getValue(DoorBlock.HINGE)==DoorHingeSide.RIGHT,"Door hinge unmirrored");
        check(Blueprint.transform(fence,1,0).getValue(FenceBlock.EAST),"Fence directions lost");
        var corner=stairs.setValue(StairBlock.SHAPE,StairsShape.INNER_LEFT);
        check(Blueprint.transform(corner,0,1).getValue(StairBlock.SHAPE)==StairsShape.INNER_RIGHT,"Corner stairs did not reflect");
        check(Blueprint.transform(chest.setValue(ChestBlock.TYPE,ChestType.LEFT),0,1)
            .getValue(ChestBlock.TYPE)==ChestType.RIGHT,"Double chest handedness");
        check(!BuilderWork.matches(stairs,corner),"Incorrect stair shape counted as present");
        var b=new Blueprint(UUID.randomUUID(),"Assimétrico",size,List.of(new Blueprint.Cell(position,stairs)),"");
        var absolute=new BuilderPlanning.Placement(f.origin.offset(1,2,3),1,1).target(b,0);
        check(absolute.equals(f.origin.offset(3,3,4))&&b.transformedSize(1).equals(new BlockPos(3,2,5)),"Projection origin or dimensions");
        for(int rotation=0;rotation<4;rotation++)for(int mirror=0;mirror<3;mirror++){
            check(b.untransform(Blueprint.transform(position,size,rotation,mirror),rotation,mirror).equals(position),"Transform inverse");
        }
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder")
    public static void planning_material_receipt_and_stock_are_read_only(GameTestHelper h){
        var f=fixture(h);
        var b=blueprint(f,5);
        f.l.setBlock(f.origin,Blocks.STONE.defaultBlockState(),3);
        fill(f,Items.STONE,1);
        var post=f.s.pos.north(7);
        var at=post.east(2);
        f.l.setBlock(post,WorkModule.PROFESSIONAL.get(Profession.LUMBERJACK).get().defaultBlockState(),3);
        var supplier=((WorkBlockEntity)f.l.getBlockEntity(post)).station();
        f.l.setBlock(at,Blocks.BARREL.defaultBlockState(),3);
        var barrel=(BarrelBlockEntity)f.l.getBlockEntity(at);
        var id=UUID.randomUUID();
        br.com.kraftcity.persistence.KraftBlockMetadata.get(barrel).store("KraftCityDiscardIdentity", net.minecraft.core.UUIDUtil.CODEC, id);
        supplier.industry.store("discard_binding_id", net.minecraft.core.UUIDUtil.CODEC,id);
        supplier.industry.putLong("discard_binding_pos",at.asLong());
        barrel.setItem(0,new ItemStack(Items.STONE,2));
        var scan=new BuilderPlanning.Scan(b,new BuilderPlanning.Placement(f.origin,0,0));
        scan.advance(f.l,f.p,99);
        var row=scan.report(f.l,f.p,f.d,f.s).getListOrEmpty("rows").getCompoundOrEmpty(0);
        check(row.getIntOr("total", 0)==5&&row.getIntOr("satisfied", 0)==1&&row.getIntOr("remaining", 0)==4
            &&row.getIntOr("stock", 0)==1&&row.getIntOr("linked", 0)==2&&row.getIntOr("missing", 0)==1,"Incorrect material ledger or linked stock");
        barrel.getItem(0).grow(4);
        check(scan.report(f.l,f.p,f.d,f.s).getListOrEmpty("rows").getCompoundOrEmpty(0).getIntOr("missing", 0)==0,"Sufficient stock reported as missing");
        check(barrel.getItem(0).getCount()==6&&f.d.stock.getItem(0).getCount()==1&&f.d.jobs.isEmpty(),"Preview reserved or consumed stock");
        var p=paper(f,b);
        p.sourceStation=f.s.id;
        scan.save(p);
        var reopened=BuilderData.load(f.d.save(new CompoundTag())).papers.get(p.id);
        check(reopened.sourceStation.equals(f.s.id)&&reopened.plan.equals(p.plan)
            &&reopened.plan.getCompoundOrEmpty("remaining").getIntOr("minecraft:stone", 0)==4,"Planning receipt lost after save/load");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder")
    public static void planning_and_execution_require_two_items_for_double_slabs(GameTestHelper h){
        var f=fixture(h);
        var state=Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE,SlabType.DOUBLE);
        var b=new Blueprint(UUID.randomUUID(),"Laje dupla",new BlockPos(1,1,1),
            List.of(new Blueprint.Cell(BlockPos.ZERO,state)),"");
        f.d.library.put(b.id,b);
        var scan=new BuilderPlanning.Scan(b,new BuilderPlanning.Placement(f.origin,0,0));
        scan.advance(f.l,f.p,10);
        check(scan.error().isEmpty()&&b.materials.get(Items.OAK_SLAB)==2&&scan.remaining().get(Items.OAK_SLAB)==2,"Double slab counted once");
        var j=job(f,b,false);
        fill(f,Items.OAK_SLAB,1);
        f.d.charge=5;
        action(f,b,j,0);
        check(f.l.getBlockState(f.origin).isAir()&&f.d.stock.getItem(0).getCount()==1,"Built double slab with one item");
        fill(f,Items.OAK_SLAB,1);
        action(f,b,j,0);
        check(BuilderWork.matches(f.l.getBlockState(f.origin),state)&&!BuilderWork.has(f.d.stock,Items.OAK_SLAB)&&j.placed==1&&f.d.charge==4,"Double slab consumed incorrect stock");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100,environment="residenciasaldeoes:batch/builder")
    public static void builder_places_behind_a_wall_only_from_the_fixed_stand(GameTestHelper h){
        var f=fixture(h);
        var b=blueprint(f,1);
        var job=job(f,b,false);
        var front=f.v.position();
        fill(f,Items.STONE,1);
        f.d.charge=5;
        for(var pos:BlockPos.betweenClosed(f.origin.offset(-1,0,-1),f.origin.offset(1,2,-1)))
            f.l.setBlock(pos,Blocks.STONE.defaultBlockState(),3);
        var task=new BuilderData.Task(0,f.v.getUUID());
        job.tasks.put(0,task);
        BuilderWork.step(f.l,f.d,job,b,f.s,f.v,task,20);
        check(task.elapsed==20&&f.l.getBlockState(f.origin).isAir()&&f.d.stock.countItem(Items.STONE)==1,
            "The front stand cannot work through a wall or consumes before the deadline");
        f.v.setPos(f.origin.getX()+.5,f.origin.getY(),f.origin.getZ()+10.5);
        f.v.setOnGround(true);
        BuilderWork.step(f.l,f.d,job,b,f.s,f.v,task,20);
        check(task.elapsed==20&&f.d.charge==5&&f.l.getBlockState(f.origin).isAir(),"Work progressed away from the stand");
        f.v.setPos(front);
        f.v.setOnGround(true);
        var occupant=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        occupant.setNoAi(true);
        occupant.setPos(Vec3.atBottomCenterOf(f.origin));
        f.l.addFreshEntity(occupant);
        for(int i=0;i<4;i++)BuilderWork.step(f.l,f.d,job,b,f.s,f.v,task,20);
        check(f.l.getBlockState(f.origin).isAir()&&job.placed==0&&f.d.charge==5
                &&f.d.stock.countItem(Items.STONE)==1,"A villager on the target was enclosed or charged");
        occupant.discard();
        action(f,b,job,0);
        check(f.l.getBlockState(f.origin).is(Blocks.STONE)&&job.placed==1&&f.d.charge==4
                &&f.d.stock.countItem(Items.STONE)==0,"Remote placement did not commit exactly once");
        h.succeed();
    }

    public static final class DoorVeto {
        private final BlockPos target;
        DoorVeto(BlockPos target){this.target=target;}
        public boolean onPlace(net.neoforged.neoforge.event.level.BlockEvent.EntityMultiPlaceEvent event){
            return event.getPos().equals(target);
        }
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100,environment="residenciasaldeoes:batch/builder")
    public static void builder_places_both_door_parts_in_one_transaction(GameTestHelper h){
        var f=fixture(h);
        var lower=Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING,Direction.WEST);
        var upper=lower.setValue(DoorBlock.HALF,DoubleBlockHalf.UPPER);
        var b=new Blueprint(UUID.randomUUID(),"Porta",new BlockPos(1,2,1),List.of(
            new Blueprint.Cell(BlockPos.ZERO,lower),new Blueprint.Cell(BlockPos.ZERO.above(),upper)),"");
        f.d.library.put(b.id,b);
        var j=job(f,b,false);
        fill(f,Items.OAK_DOOR,1);
        f.d.charge=5;
        var denied=new DoorVeto(f.origin);
        var doorVeto = br.com.kraftcity.test.ForgeFixtures.veto(net.neoforged.neoforge.event.level.BlockEvent.EntityMultiPlaceEvent.class, denied::onPlace);
        try{action(f,b,j,0);}finally{net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(doorVeto);}
        check(f.l.getBlockState(f.origin).isAir()&&f.l.getBlockState(f.origin.above()).isAir()&&f.d.charge==5
            &&f.d.stock.countItem(Items.OAK_DOOR)==1&&j.done.isEmpty(),"Denied group left half a door or lost resources");
        action(f,b,j,0);
        check(BuilderWork.matches(f.l.getBlockState(f.origin),lower)&&BuilderWork.matches(f.l.getBlockState(f.origin.above()),upper)
            &&j.placed==2&&f.d.charge==3&&f.d.stock.countItem(Items.OAK_DOOR)==0,"Door did not commit together");
        var opened=lower.setValue(DoorBlock.OPEN,true);
        f.l.setBlock(f.origin,opened,3);
        check(BuilderWork.installed(f.l.getBlockState(f.origin),lower)
            &&!BuilderWork.installed(opened.setValue(DoorBlock.FACING,Direction.NORTH),lower),"Door use invalidated its installation");
        j.done.clear();
        check(BuilderWork.requirements(f.l,j,b).isEmpty(),"Opened door was charged again after reconciliation");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100,environment="residenciasaldeoes:batch/builder")
    public static void builder_advances_and_applies_the_new_speed_at_the_250th_block(GameTestHelper h){
        var f=fixture(h);
        var b=blueprint(f,1);
        var job=job(f,b,false);
        fill(f,Items.STONE,1);
        f.d.charge=5;
        var data=WorkforceData.get(f.l);
        data.setProgress(f.v.getUUID(),Profession.BUILDER.id(),1,249);
        action(f,b,job,0);
        var progress=data.progress(f.v.getUUID(),Profession.BUILDER.id());
        check(progress.level()==2&&progress.xp()==250&&BuilderWork.levelGoal(progress.level())==500
                &&BuilderWork.ticksPerBlock(progress.level())==40,
            "The 250th placement did not advance once or expose the Lv2 speed and next milestone");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/builder_receipts")
    public static void replacing_a_removed_cell_does_not_award_the_same_experience_again(GameTestHelper h){
        var f=fixture(h);
        var b=blueprint(f,1);
        var j=job(f,b,false);
        fill(f,Items.STONE,2);
        f.d.charge=8;
        action(f,b,j,0);
        var history=WorkforceData.get(f.l);
        check(history.progress(f.v.getUUID(),Profession.BUILDER.id()).xp()==1,"First placement did not grant experience");
        var restored=BuilderData.load(f.d.save(new CompoundTag()));
        var rebuilt=restored.jobs.get(j.id);
        f.l.getServer().overworld().getDataStorage().set(BuilderData.TYPE,restored);
        f.l.setBlock(f.origin,Blocks.AIR.defaultBlockState(),3);
        rebuilt.done.clear(0);
        action(new F(f.l,restored,f.s,f.v,f.p,f.home,f.origin),b,rebuilt,0);
        check(f.l.getBlockState(f.origin).is(Blocks.STONE)&&history.progress(f.v.getUUID(),Profession.BUILDER.id()).xp()==1
            &&restored.stock.countItem(Items.STONE)==0&&restored.charge==6,"Repair repeated the XP or used free materials");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=6350,environment="residenciasaldeoes:batch/builder_two_story")
    public static void two_workers_erect_a_two_story_house_from_fixed_stands(GameTestHelper h){
        withBuilderYard(h,BuilderGameTests::exerciseTwoStoryHouseWithTwoWorkers);
    }

    private static void exerciseTwoStoryHouseWithTwoWorkers(GameTestHelper h){
        var f=fixture(h);
        var level=f.l;
        var data=f.d;
        // The vanilla GameTest ground sits two blocks below this fixture. Build a
        // continuous exterior grade for both posts and one step around its edge.
        var low=f.s.pos.offset(-6,-1,-6);
        var high=f.origin.offset(12,-1,18);
        for(var at:BlockPos.betweenClosed(low.offset(-1,-1,-1),high.offset(1,-1,1)))
            level.setBlock(at,Blocks.STONE.defaultBlockState(),3);
        for(var at:BlockPos.betweenClosed(low,high))
            level.setBlock(at,Blocks.STONE.defaultBlockState(),3);
        var cells=new LinkedHashMap<BlockPos,BlockState>();
        var roof=Blocks.COBBLESTONE.defaultBlockState();
        var boards=Blocks.OAK_PLANKS.defaultBlockState();
        var base=Blocks.STONE.defaultBlockState();
        for(int x=0;x<6;x++)for(int z=0;z<7;z++){
            cells.put(new BlockPos(x,0,z),base);
            // Leave headroom over both the stairs and the lower landing.
            if(x!=2||z<1||z>4)cells.put(new BlockPos(x,3,z),boards);
            cells.put(new BlockPos(x,6,z),roof);
            if(x==0||x==5||z==0||z==6)for(int y=1;y<=5;y++){
                cells.put(new BlockPos(x,y,z),y==3?boards:Blocks.COBBLESTONE.defaultBlockState());
            }
        }
        var door=Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING,Direction.SOUTH);
        cells.put(new BlockPos(1,1,0),door);
        cells.put(new BlockPos(1,2,0),door.setValue(DoorBlock.HALF,DoubleBlockHalf.UPPER));
        for(int y:new int[]{2,5})for(int x:new int[]{2,3})cells.put(new BlockPos(x,y,6),Blocks.GLASS.defaultBlockState());
        var stair=Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING,Direction.SOUTH);
        for(int n=1;n<=3;n++)cells.put(new BlockPos(2,n,n+1),stair);
        cells.put(new BlockPos(2,1,3),boards);
        cells.put(new BlockPos(2,1,4),boards);
        cells.put(new BlockPos(2,2,4),boards);
        var lantern=Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING,true);
        var lanternCell=new BlockPos(3,5,3);
        cells.put(lanternCell,lantern);
        var schema=new Blueprint(UUID.randomUUID(),"Casa com escada interna",new BlockPos(6,7,7),
            cells.entrySet().stream().map(e->new Blueprint.Cell(e.getKey(),e.getValue())).toList(),"");
        schema=Blueprint.read(schema.save(),schema.name,"");
        var blueprint=schema;
        data.library.put(blueprint.id,blueprint);
        var paper=paper(f,blueprint);
        check(data.start(paper.id,false).equals("Obra iniciada."),"Real house did not start");
        var j=data.jobs.get(paper.job);
        for(var item:blueprint.materials.entrySet())fill(f,item.getKey(),item.getValue());
        data.charge=500;
        var post=f.s.pos.south(7);
        var secondHome=post.west(3);
        level.setBlock(secondHome,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState(),3);
        ((br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)level.getBlockEntity(secondHome)).setDimensions(11, 11);
        level.setBlock(post,WorkModule.BUILDER.get().defaultBlockState(),3);
        var secondStation=((WorkBlockEntity)level.getBlockEntity(post)).station();
        secondStation.setItem(31,new ItemStack(Items.EMERALD,10));
        var second=net.minecraft.world.entity.EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        var arrival=f.origin.north(3).east(3);
        second.setPos(arrival.getX()+.5,arrival.getY(),arrival.getZ()+.5);
        level.addFreshEntity(second);
        check(ResidenceData.get(level).link(level,secondHome,second).equals("ok"),"Second builder residence");
        f.p.setPos(post.getX()+.5,post.getY(),post.getZ()+.75);
        check(Employment.hire(f.p,secondStation,second.getUUID(),Profession.BUILDER).equals("ok"),"Second builder contract");
        var start=f.origin.north(3).west();
        f.v.setPos(start.getX()+.5,start.getY(),start.getZ()+.5);
        f.v.setNoAi(false);
        var progress=WorkforceData.get(level);
        progress.setProgress(f.v.getUUID(),Profession.BUILDER.id(),5,500);
        progress.setProgress(second.getUUID(),Profession.BUILDER.id(),5,500);
        boolean[] concurrent={false};
        boolean[] returned={false,false};
        var stands=new HashMap<UUID,BlockPos>();
        var posts=List.of(f.s.pos,post);
        var previous=new Vec3[]{f.v.position(),second.position()};
        h.onEachTick(()->{
            var lamp=f.origin.offset(lanternCell);
            check(!level.getBlockState(lamp).is(Blocks.LANTERN)||j.done.cardinality()==blueprint.cells.size(),
                "The cooperative window crossed from the structure into finishing");
            var workers=List.of(f.v,second);
            for(int i=0;i<workers.size();i++){
                var worker=workers.get(i);
                check(worker.position().distanceToSqr(previous[i])<4,"Builder teleported between tasks");
                previous[i]=worker.position();
                var stand=j.standingPosition(worker.getUUID());
                if(stand!=null){
                    var initial=stands.putIfAbsent(worker.getUUID(),stand);
                    check(initial==null||initial.equals(stand),"Builder changed stands to reach a different floor");
                }
                if(j.tasks.values().stream().anyMatch(task->task.worker.equals(worker.getUUID())&&task.lastActive>=level.getGameTime()-1))
                    check(stand!=null&&worker.blockPosition().equals(stand),"Active builder left the outside stand");
                check(worker.fallDistance<=3,"Builder was routed into a dangerous drop");
                if(j.verified&&worker.distanceToSqr(Vec3.atCenterOf(posts.get(i)))<=9)returned[i]=true;
            }
            if(j.tasks.values().stream().filter(task->task.lastActive>=level.getGameTime()-4).count()==2)concurrent[0]=true;
        });
        for(int tick=600;tick<6200;tick+=600)h.runAtTickTime(tick,()->System.out.println(
            "BUILDER_HOUSE "+j.done.cardinality()+"/"+blueprint.cells.size()+" "+j.status+" "
                +f.v.blockPosition().toShortString()+" / "+second.blockPosition().toShortString()
                +" stands="+stands+" returned="+Arrays.toString(returned)));
        h.succeedWhen(()->{
            check(j.verified,"Two-story house remains at "+j.done.cardinality()+"/"+blueprint.cells.size()+" "+j.status);
            check(concurrent[0]&&new HashSet<>(stands.values()).size()==2,"Workers did not share the project from different stands");
            for(int i=0;i<blueprint.cells.size();i++)check(BuilderWork.installed(level.getBlockState(BuilderWork.target(blueprint,j,i)),
                BuilderWork.expected(blueprint,j,i)),"Actual house differs at cell "+i);
            check(j.placed==blueprint.cells.size()&&data.charge==500-j.placed,"Material/energy ledger differed from constructed house");
            for(var item:blueprint.materials.keySet())check(data.stock.countItem(item)==0,"Builder duplicated "+item);
            check(progress.progress(f.v.getUUID(),Profession.BUILDER.id()).xp()>500
                &&progress.progress(second.getUUID(),Profession.BUILDER.id()).xp()>500,"One worker did not place anything");
            check(returned[0]&&returned[1],
                "A worker has not walked out of the house and returned to the post");
            f.v.setNoAi(true);
            second.setNoAi(true);
            System.out.println("BUILDER_TWO_STORY_HOUSE_COMPLETED "+j.placed+" blocks with two workers");
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=3400,environment="residenciasaldeoes:batch/builder_small_house")
    public static void one_worker_builds_imported_house_and_collects_its_missing_windows(GameTestHelper h) throws Exception{
        var f=fixture(h);
        groundToPost(f);
        // The entrance is two blocks above the surrounding test terrain.
        f.l.setBlock(f.origin.offset(1,0,-2),Blocks.STONE.defaultBlockState(),3);
        f.l.setBlock(f.origin.offset(1,0,-1),Blocks.STONE.defaultBlockState(),3);
        f.l.setBlock(f.origin.offset(1,1,-1),Blocks.STONE.defaultBlockState(),3);
        var cells=new LinkedHashMap<BlockPos,BlockState>();
        for(int x=0;x<4;x++)for(int z=0;z<4;z++){
            cells.put(new BlockPos(x,0,z),Blocks.STONE.defaultBlockState());
            cells.put(new BlockPos(x,1,z),Blocks.OAK_PLANKS.defaultBlockState());
            cells.put(new BlockPos(x,4,z),Blocks.COBBLESTONE.defaultBlockState());
            if(x==0||x==3||z==0||z==3)for(int y=2;y<=3;y++){
                cells.put(new BlockPos(x,y,z),Blocks.OAK_PLANKS.defaultBlockState());
            }
        }
        var door=Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING,Direction.SOUTH);
        cells.put(new BlockPos(1,2,0),door);
        cells.put(new BlockPos(1,3,0),door.setValue(DoorBlock.HALF,DoubleBlockHalf.UPPER));
        for(int x=1;x<3;x++)cells.put(new BlockPos(x,3,3),Blocks.GLASS.defaultBlockState());
        var schematic=new Blueprint(UUID.randomUUID(),"Casa térrea",new BlockPos(4,5,4),
            cells.entrySet().stream().map(e->new Blueprint.Cell(e.getKey(),e.getValue())).toList(),"");
        var dir=Files.createTempDirectory("kc-house-blueprint");
        var path=dir.resolve("casa.nbt");
        Blueprint b;
        try{
            NbtIo.writeCompressed(schematic.save(),path);
            b=BlueprintLibrary.readFile(dir,path);
        }finally{
            Files.deleteIfExists(path);
            Files.deleteIfExists(dir);
        }
        f.d.library.put(b.id,b);
        var barrelPos=f.s.pos.east(3);
        f.l.setBlock(barrelPos,Blocks.BARREL.defaultBlockState(),3);
        var barrel=(BarrelBlockEntity)f.l.getBlockEntity(barrelPos);
        var plan=new BuilderPlanning.Scan(b,new BuilderPlanning.Placement(f.origin,0,0));
        plan.advance(f.l,f.p,120);
        check(plan.error().isEmpty()&&plan.remaining().equals(b.materials)
            &&b.materials.get(Items.OAK_DOOR)==1&&b.materials.get(Items.GLASS)==2,"Imported house material list");
        var p=paper(f,b);
        plan.save(p);
        check(f.d.start(p.id,false).equals("Obra iniciada."),"Imported house start");
        var j=f.d.jobs.get(p.job);
        for(var entry:b.materials.entrySet())if(entry.getKey()!=Items.GLASS)fill(f,entry.getKey(),entry.getValue());
        f.d.charge=500;
        f.v.setNoAi(false);
        WorkforceData.get(f.l).setProgress(f.v.getUUID(),Profession.BUILDER.id(),5,500);
        var start=f.origin.north(2);
        f.v.setPos(Vec3.atBottomCenterOf(start));
        boolean[] opened={false};
        h.onEachTick(()->opened[0]|=f.l.getBlockState(barrelPos).getValue(BarrelBlock.OPEN));
        h.startSequence().thenWaitUntil(()->check(j.placed>=42&&(j.status.startsWith("Aguardando material:")
                ||j.status.equals("Aguardando materiais."))
                &&f.d.stock.countItem(Items.GLASS)==0,"Builder didn't continue the available house work"))
            .thenExecute(()->barrel.setItem(0,new ItemStack(Items.GLASS,9)))
            .thenWaitUntil(()->check(j.verified,"House unfinished "+j.placed+" "+j.status))
            .thenExecute(()->{
                check(opened[0]&&barrel.getItem(0).getCount()==7&&j.placed==b.cells.size()
                    &&f.d.charge==500-j.placed&&f.d.stock.countItem(Items.GLASS)==0,"Wrong house material or fuel ledger");
                for(int i=0;i<b.cells.size();i++)check(BuilderWork.installed(f.l.getBlockState(BuilderWork.target(b,j,i)),
                    BuilderWork.expected(b,j,i)),"Imported house differs at cell "+i);
                f.v.setNoAi(true);
                System.out.println("BUILDER_IMPORTED_HOUSE_COMPLETED "+j.placed+" blocks with one worker");
            })
            .thenSucceed();
    }

    private static void groundToPost(F f){
        for(var at:BlockPos.betweenClosed(f.s.pos.offset(-3,-1,-4),f.origin.offset(1,-1,10)))
            f.l.setBlock(at,Blocks.STONE.defaultBlockState(),3);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=2500,environment="residenciasaldeoes:batch/builder_shared_foundation")
    public static void four_workers_finish_one_hundred_and_eight_foundation_blocks_without_duplicates(GameTestHelper h){
        withBuilderYard(h,BuilderGameTests::exerciseFourWorkersFinishOneHundred);
    }

    private static void exerciseFourWorkersFinishOneHundred(GameTestHelper h){
        var f=fixture(h);
        groundToPost(f);
        var size=new BlockPos(12,1,9);
        // Earlier batches can leave test residents outside their empty template bounds.
        // Start this cooperation fixture with the planned footprint clear of those residents.
        var footprint=new AABB(net.minecraft.world.phys.Vec3.atLowerCornerOf(f.origin),net.minecraft.world.phys.Vec3.atLowerCornerOf(f.origin.offset(size).above()));
        f.l.getEntitiesOfClass(Villager.class,footprint,worker->worker!=f.v).forEach(Villager::discard);
        var cells=new ArrayList<Blueprint.Cell>();
        var missing=new BlockPos(9,0,0);
        for(int z=0;z<size.getZ();z++)for(int x=0;x<size.getX();x++){
            var offset=new BlockPos(x,0,z);
            cells.add(new Blueprint.Cell(offset,(offset.equals(missing)?Blocks.GLASS:Blocks.STONE).defaultBlockState()));
        }
        var b=new Blueprint(UUID.randomUUID(),"Fundação coletiva",size,cells,"");
        f.d.library.put(b.id,b);
        var paper=paper(f,b);
        check(f.d.start(paper.id,false).equals("Obra iniciada."),"Collective foundation start");
        var job=f.d.jobs.get(paper.job);
        fill(f,Items.STONE,107);
        f.d.charge=500;
        var workers=new ArrayList<Villager>();
        workers.add(f.v);
        for(int i=1;i<4;i++){
            var post=f.s.pos.offset(0,0,4*i);
            var home=post.west(3);
            f.l.setBlock(home,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState(),3);
            ((br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)f.l.getBlockEntity(home)).setDimensions(11, 11);
            f.l.setBlock(post,WorkModule.BUILDER.get().defaultBlockState(),3);
            var station=((WorkBlockEntity)f.l.getBlockEntity(post)).station();
            station.setItem(31,new ItemStack(Items.EMERALD,10));
            var worker=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            worker.setPos(Vec3.atBottomCenterOf(post.south()));
            f.l.addFreshEntity(worker);
            check(ResidenceData.get(f.l).link(f.l,home,worker).equals("ok"),"Collective builder residence");
            f.p.setPos(worker.position());
            check(Employment.hire(f.p,station,worker.getUUID(),Profession.BUILDER).equals("ok"),"Collective builder contract");
            workers.add(worker);
        }
        var progress=WorkforceData.get(f.l);
        for(int i=0;i<workers.size();i++){
            var worker=workers.get(i);
            var arrival=BuilderWork.spot(f.l,b,job,i,worker);
            check(arrival!=null,"Collective foundation arrival");
            worker.setPos(Vec3.atBottomCenterOf(arrival));
            worker.setNoAi(false);
            progress.setProgress(worker.getUUID(),Profession.BUILDER.id(),new int[]{1,3,4,5}[i],500);
        }
        boolean[] simultaneous={false};
        int[] materialWait={0};
        var stands=new HashMap<UUID,BlockPos>();
        h.onEachTick(()->{
            boolean unsatisfied=false;
            for(int row=0;row<size.getZ();row++)for(int column=0;column<size.getX();column++){
                int x=row%2==0?column:size.getX()-1-column;
                var offset=new BlockPos(x,0,row);
                boolean satisfied=f.l.getBlockState(f.origin.offset(offset))
                    .is(offset.equals(missing)?Blocks.GLASS:Blocks.STONE);
                check(!unsatisfied||!satisfied,"A later cell was placed before the sequence advanced: "+offset);
                unsatisfied|=!satisfied;
            }
            if(materialWait[0]<40&&job.placed==9){
                materialWait[0]++;
                check(f.d.charge==491&&f.d.stock.countItem(Items.STONE)==98,
                    "Builders spent materials or energy past the missing glass");
                if(materialWait[0]==40){
                    check(job.status.contains("Vidro")||job.status.contains("Glass"),"Missing glass was not identified: "+job.status);
                    var reloaded=BuilderData.load(f.d.save(new CompoundTag())).jobs.get(job.id);
                    check(reloaded.cursor==9&&reloaded.done.cardinality()==9,"Pending sequence was not persistent");
                    fill(f,Items.GLASS,1);
                }
            }
            check(job.tasks.values().stream().map(task->task.worker).distinct().count()==job.tasks.size(),"Duplicate work assignments");
            for(var task:job.tasks.values())if(task.lastActive>=f.l.getGameTime()-1){
                var worker=(Villager)f.l.getEntity(task.worker);
                var stand=job.standingPosition(task.worker);
                check(stand!=null&&worker.blockPosition().equals(stand),"Active foundation worker walked between blocks");
                var previous=stands.putIfAbsent(task.worker,stand);
                check(previous==null||previous.equals(stand),"Foundation stand changed without an obstruction: "+previous+" -> "+stand);
            }
            simultaneous[0]|=job.tasks.values().stream().filter(task->task.lastActive>=f.l.getGameTime()-3).count()==4;
        });
        h.succeedWhen(()->{
            check(job.verified,"Collective foundation stalled at "+job.placed+" "+job.status);
            check(simultaneous[0]&&new HashSet<>(stands.values()).size()==4,"Four builders did not work from distinct stands at the same time");
            long sum=0;
            for(var worker:workers){
                long done=experienceParts(f.l,worker)-500*12L;
                check(done>0,"A builder did not contribute");
                sum+=done;
            }
            check(materialWait[0]==40&&sum==108*12L&&job.placed==108&&f.d.charge==392&&f.d.stock.countItem(Items.STONE)==0
                &&f.d.stock.countItem(Items.GLASS)==0,"Collective accounting mismatch");
            for(int i=0;i<b.cells.size();i++)check(BuilderWork.matches(f.l.getBlockState(BuilderWork.target(b,job,i)),
                BuilderWork.expected(b,job,i)),"Foundation hole at "+i);
            workers.forEach(worker->worker.setNoAi(true));
            System.out.println("BUILDER_FOUR_WORKERS_FOUNDATION_COMPLETED "+job.placed+" blocks");
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=2600,environment="residenciasaldeoes:batch/builder_resupply")
    public static void one_builder_fetches_fuel_respects_pause_and_returns_from_meal_and_sleep(GameTestHelper h){
        withBuilderYard(h,BuilderGameTests::exerciseOneBuilderFetchesFuelRespects);
    }

    private static void exerciseOneBuilderFetchesFuelRespects(GameTestHelper h){
        var f=fixture(h);
        var level=f.l;
        var data=f.d;
        for(var at:BlockPos.betweenClosed(f.home.offset(-2,-1,-2),f.origin.offset(7,-1,8)))
            level.setBlock(at,Blocks.STONE.defaultBlockState(),3);
        for(var at:BlockPos.betweenClosed(f.home.offset(-4,0,-4),f.home.offset(4,0,4))){
            if(!at.equals(f.home))level.setBlock(at,Blocks.STONE.defaultBlockState(),3);
        }
        var bedPos=f.home.offset(2,1,2);
        var bed=br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).defaultBlockState().setValue(BedBlock.FACING,Direction.EAST);
        level.setBlock(bedPos,bed.setValue(BedBlock.PART,BedPart.FOOT),2);
        level.setBlock(bedPos.east(),bed.setValue(BedBlock.PART,BedPart.HEAD),3);
        var plate=f.home.offset(2,1,-1);
        level.setBlock(plate,ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState(),3);
        var serving=br.com.residenciasaldeoes.block.IronPlateBlock.Food.ROAST;
        br.com.residenciasaldeoes.block.IronPlateBlock.add(level,plate,serving,7);
        var chestPos=f.s.pos.south(3);
        level.setBlock(chestPos,Blocks.BARREL.defaultBlockState(),3);
        var chest=(BarrelBlockEntity)level.getBlockEntity(chestPos);
        chest.setItem(0,new ItemStack(Items.EMERALD,6));
        var discardPos=f.s.pos.north(3);
        level.setBlock(discardPos,Blocks.BARREL.defaultBlockState(),3);
        var discard=(BarrelBlockEntity)level.getBlockEntity(discardPos);
        var binding=UUID.randomUUID();
        br.com.kraftcity.persistence.KraftBlockMetadata.get(discard).store("KraftCityDiscardIdentity", net.minecraft.core.UUIDUtil.CODEC, binding);
        f.s.industry.store("discard_binding_id", net.minecraft.core.UUIDUtil.CODEC,binding);
        f.s.industry.putLong("discard_binding_pos",discardPos.asLong());
        var cells=new ArrayList<Blueprint.Cell>();
        for(int i=0;i<10;i++)cells.add(new Blueprint.Cell(new BlockPos(i%5,0,i/5),
            (i==5||i==6?Blocks.OAK_PLANKS:Blocks.STONE).defaultBlockState()));
        var b=new Blueprint(UUID.randomUUID(),"Piso abastecido",new BlockPos(5,1,2),cells,"");
        data.library.put(b.id,b);
        var j=job(f,b,false);
        fill(f,Items.STONE,8);
        data.charge=0;
        f.v.setNoAi(false);
        WorkforceData.get(level).setProgress(f.v.getUUID(),Profession.BUILDER.id(),5,500);
        var home=ResidenceData.get(level);
        boolean[] opened={false};
        var fixed=new BlockPos[1];
        boolean[] morningAtStand={false};
        h.onEachTick(()->{
            opened[0]|=level.getBlockState(chestPos).getValue(BarrelBlock.OPEN);
            if(fixed[0]==null||j.placed<8||j.tasks.values().stream().noneMatch(task->task.lastActive>=level.getGameTime()-1))return;
            check(fixed[0].equals(j.standingPosition(f.v.getUUID()))&&fixed[0].equals(f.v.blockPosition()),
                "Morning building did not resume from the same fixed stand");
            morningAtStand[0]=true;
        });
        h.startSequence().thenWaitUntil(()->check(j.placed==8,"Builder did not finish available stone: "+j.status+" / "+j.placed))
            .thenExecute(()->{
                fixed[0]=j.standingPosition(f.v.getUUID());
                check(fixed[0]!=null&&f.v.blockPosition().equals(fixed[0]),"Fuel collection did not return to the fixed stand");
                check(chest.getItem(0).getCount()==4&&opened[0]&&data.charge==992,
                    "Two emeralds must be withdrawn physically to fill the bar, remaining="
                        +chest.getItem(0).getCount()+", charge="+data.charge);
                for(int slot=0;slot<BuilderData.STORAGE;slot++)data.stock.setItem(slot,new ItemStack(Items.DIRT,64));
            })
            .thenWaitUntil(()->check(discard.countItem(Items.DIRT)==BuilderData.STORAGE*64
                &&data.stock.countItem(Items.DIRT)==0&&fixed[0].equals(f.v.blockPosition()),
                "Builder did not physically discard excess stock and return to the stand"))
            .thenExecute(()->{
                check(j.placed==8&&fixed[0].equals(j.standingPosition(f.v.getUUID())),"Discard changed the fixed stand or the build");
                System.out.println("BUILDER_STATIONARY_DISCARD_AND_RETURN_PASSED");
                BuilderWork.pause(level,data,j);
                chest.setItem(1,new ItemStack(Items.OAK_PLANKS,9));
            })
            .thenExecuteAfter(40,()->{
                check(j.placed==8&&chest.getItem(1).getCount()==9,"Paused job continued consuming");
                BuilderWork.pause(level,data,j);
                home.setResidentHunger(f.v.getUUID(),8);
                br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 12500);
            })
            .thenWaitUntil(()->check(home.residentHunger(f.v.getUUID())>8
                &&level.getBlockState(plate).getValue(br.com.residenciasaldeoes.block.IronPlateBlock.PORTIONS)<7,
                "Builder did not reach and eat from the residential plate"))
            .thenExecute(()->br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 13100))
            .thenWaitUntil(()->check(f.v.isSleeping(),"Builder did not sleep after the meal"))
            .thenExecute(()->{
                check(j.placed==8&&data.charge==992,"Building progressed overnight");
                br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
            })
            .thenWaitUntil(()->check(j.verified,"Morning construction did not resume: "+j.status+" / "+j.placed))
            .thenExecute(()->{
                check(morningAtStand[0]&&j.placed==10&&data.charge==990&&chest.getItem(1).getCount()==7&&data.stock.countItem(Items.OAK_PLANKS)==0,
                    "Resumed job withdrew the wrong quantity or duplicated materials");
                f.v.setNoAi(true);
                System.out.println("BUILDER_SINGLE_WORKER_SUPPLY_MEAL_SLEEP_RESUME_PASSED");
            })
            .thenSucceed();
    }


    @GameTest(structure="residenciasaldeoes:empty",maxTicks=2100,environment="residenciasaldeoes:batch/builder_repeated_meals")
    public static void builder_returns_after_two_daytime_meals_and_reloads_the_same_project(GameTestHelper h){
        withBuilderYard(h,BuilderGameTests::exerciseBuilderReturnsAfterTwoDaytime);
    }

    private static void exerciseBuilderReturnsAfterTwoDaytime(GameTestHelper h){
        var f=fixture(h);
        var l=f.l;
        for(var at:BlockPos.betweenClosed(f.home.offset(-2,-1,-2),f.origin.offset(10,-1,9)))
            l.setBlock(at,Blocks.STONE.defaultBlockState(),3);
        for(var at:BlockPos.betweenClosed(f.home.offset(-4,0,-4),f.home.offset(4,0,4)))
            if(!at.equals(f.home))l.setBlock(at,Blocks.STONE.defaultBlockState(),3);
        var plate=f.home.offset(2,1,-1);
        l.setBlock(plate,ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState(),3);
        var food=br.com.residenciasaldeoes.block.IronPlateBlock.Food.ROAST;
        br.com.residenciasaldeoes.block.IronPlateBlock.add(l,plate,food,7);
        var b=blueprint(f,30);
        var job=new BuilderData.Job[]{job(f,b,false)};
        var id=f.v.getUUID();
        WorkforceData.get(l).setProgress(id,Profession.BUILDER.id(),3,150);
        var home=ResidenceData.get(l);
        var stand=f.v.blockPosition();
        fill(f,Items.STONE,30);
        f.d.charge=40;
        f.v.setNoAi(false);
        var actions=h.startSequence();
        for(int trip=0;trip<2;trip++){
            int cycle=trip;
            var departed=new int[]{0};
            actions.thenWaitUntil(()->check(job[0].placed>=2+cycle*5&&stand.equals(f.v.blockPosition()),
                "The builder did not work from its original stand: "+job[0].status))
              .thenExecute(()->home.setResidentHunger(id,7))
              .thenWaitUntil(()->check(!stand.equals(f.v.blockPosition())
                    &&br.com.residenciasaldeoes.ResidentialMeals.eating(f.v),"The daytime trip did not start"))
              .thenExecute(()->departed[0]=job[0].placed)
              .thenWaitUntil(()->check(home.residentHunger(id)>8&&job[0].placed==departed[0],
                    "A portion was not consumed or the builder placed a block away from the stand"))
              .thenWaitUntil(()->check(job[0].placed>departed[0]&&stand.equals(f.v.blockPosition())
                    &&f.v.getDirection()==Direction.NORTH&&!br.com.residenciasaldeoes.ResidentialMeals.eating(f.v)
                    &&!f.v.getPersistentData().getBooleanOr("KCIndustrialReturnToPost", false),"The builder did not resume after eating"))
              .thenExecute(()->{
                  br.com.residenciasaldeoes.block.IronPlateBlock.add(l,plate,food,7);
                  var restored=BuilderData.load(f.d.save(new CompoundTag())).jobs.get(job[0].id);
                  check(restored.placed==job[0].placed&&stand.equals(restored.standingPosition(id))
                          &&restored.tasks.size()==job[0].tasks.size(),"Saved placement or stand was lost");
                  f.d.jobs.put(restored.id,restored);
                  job[0]=restored;
              });
        }
        actions.thenWaitUntil(()->check(job[0].verified&&job[0].placed==30
                &&f.d.charge==10&&f.d.stock.countItem(Items.STONE)==0,
            "Builder failed to finish the original work after two meals: "+job[0].placed+" / "+job[0].status))
            .thenExecute(()->{
                f.v.discard();
                System.out.println("BUILDER_TWO_DAYTIME_MEALS_AND_RELOAD_PASSED");
            })
            .thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=2300,environment="residenciasaldeoes:batch/builder_stationary_distance")
    public static void one_builder_finishes_far_and_high_targets_without_leaving_the_front(GameTestHelper h){
        withBuilderYard(h,BuilderGameTests::exerciseOneBuilderFinishesFarAnd);
    }

    private static void exerciseOneBuilderFinishesFarAnd(GameTestHelper h){
        var f=fixture(h);
        groundToPost(f);
        // The neighboring batches can leave residents in the tower's safety footprint.
        var footprint=new AABB(net.minecraft.world.phys.Vec3.atLowerCornerOf(f.origin.offset(-1,0,-1)),net.minecraft.world.phys.Vec3.atLowerCornerOf(f.origin.offset(14,12,12)));
        f.l.getEntitiesOfClass(Villager.class,footprint,resident->resident!=f.v).forEach(Villager::discard);
        var cells=new ArrayList<Blueprint.Cell>();
        for(int x=0;x<13;x++)cells.add(new Blueprint.Cell(new BlockPos(x,0,0),Blocks.STONE.defaultBlockState()));
        for(int z=1;z<11;z++)cells.add(new Blueprint.Cell(new BlockPos(12,0,z),Blocks.STONE.defaultBlockState()));
        for(int y=1;y<10;y++)cells.add(new Blueprint.Cell(new BlockPos(12,y,10),Blocks.STONE.defaultBlockState()));
        var stair=Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING,Direction.WEST);
        cells.add(new Blueprint.Cell(new BlockPos(12,1,2),stair));
        var slab=Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE,SlabType.TOP);
        cells.add(new Blueprint.Cell(new BlockPos(12,10,10),slab));
        var blueprint=new Blueprint(UUID.randomUUID(),"Piso e torre",new BlockPos(13,11,11),cells,"");
        f.d.library.put(blueprint.id,blueprint);
        var paper=paper(f,blueprint);
        check(f.d.start(paper.id,false).equals("Obra iniciada."),"Tall build failed to start");
        var job=f.d.jobs.get(paper.job);
        blueprint.materials.forEach((item,count)->fill(f,item,count));
        f.d.charge=500;
        WorkforceData.get(f.l).setProgress(f.v.getUUID(),Profession.BUILDER.id(),5,500);
        f.v.setNoAi(false);
        var expected=f.origin.offset(6,0,12);
        var workingAt=new Vec3[1];
        h.onEachTick(()->{
            if(job.tasks.values().stream().noneMatch(task->task.lastActive>=f.l.getGameTime()-1))return;
            check(expected.equals(job.standingPosition(f.v.getUUID()))&&expected.equals(f.v.blockPosition()),
                "Builder moved from the front to reach a new block");
            if(workingAt[0]==null)workingAt[0]=f.v.position();
            check(f.v.position().distanceToSqr(workingAt[0])<=.16,"Builder drifted across the job");
        });
        h.succeedWhen(()->{
            check(job.verified,"Stationary tower stalled at "+job.placed+" / "+job.status);
            check(workingAt[0]!=null&&job.placed==blueprint.cells.size()&&f.d.charge==500-job.placed,"Stationary accounting");
            check(BuilderWork.matches(f.l.getBlockState(f.origin.offset(12,10,10)),slab),"Roof slab was not placed at distance");
            check(BuilderWork.matches(f.l.getBlockState(f.origin.offset(12,1,2)),stair),"Directional stair was not preserved");
            for(var item:blueprint.materials.keySet())check(f.d.stock.countItem(item)==0,"Remote placement duplicated stock");
            f.v.setNoAi(true);
            System.out.println("BUILDER_STATIONARY_NEAR_REAR_SIDE_AND_ROOF_PASSED");
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=850,environment="residenciasaldeoes:batch/builder_stationary_obstruction")
    public static void unsafe_stand_stops_work_and_preserves_it_on_a_safe_alternative(GameTestHelper h){
        withBuilderYard(h,BuilderGameTests::exerciseSafeStandReplacement);
    }

    private static void exerciseSafeStandReplacement(GameTestHelper h){
        var f=fixture(h);
        groundToPost(f);
        var b=blueprint(f,5);
        var j=job(f,b,false);
        fill(f,Items.STONE,5);
        f.d.charge=10;
        var original=f.v.blockPosition();
        f.v.setNoAi(false);
        var replacement=new BlockPos[1];
        h.startSequence()
            .thenWaitUntil(()->check(j.placed==1,"Builder never began from the initial stand"))
            .thenExecute(()->{
                check(original.equals(j.standingPosition(f.v.getUUID())),"Initial stand differed from the front");
                f.l.setBlock(original.below(),Blocks.MAGMA_BLOCK.defaultBlockState(),3);
            })
            .thenWaitUntil(()->{
                var current=j.standingPosition(f.v.getUUID());
                if(current==null||current.equals(original)){
                    check(j.placed==1&&f.d.charge==9,"Builder charged materials from a dangerous stand: "
                        +j.placed+" placed, "+f.d.charge+" energy, stand "+current+", worker "+f.v.position());
                    check(false,"Builder has not selected a safe replacement");
                }
                var floor=f.l.getBlockState(current.below());
                check(floor.isFaceSturdy(f.l,current.below(),Direction.UP)
                    &&!floor.is(Blocks.MAGMA_BLOCK)&&!floor.is(Blocks.CACTUS)
                    &&!floor.is(Blocks.POWDER_SNOW)&&floor.getFluidState().isEmpty(),
                    "Replacement has no safe support: "+floor+" at "+current);
                replacement[0]=current;
                var saved=BuilderData.load(f.d.save(new CompoundTag())).jobs.get(j.id);
                check(current.equals(saved.standingPosition(f.v.getUUID())),"Stand changed on saved-data reload");
            })
            .thenWaitUntil(()->check(j.verified,"Job did not resume after the obstruction"))
            .thenExecute(()->{
                check(!original.equals(replacement[0])&&j.placed==5&&f.d.charge==5
                        &&f.d.stock.countItem(Items.STONE)==0,"Relocation lost or duplicated resources");
                f.v.setNoAi(true);
                System.out.println("BUILDER_STATIONARY_UNSAFE_STAND_REPLACED_AND_SAVED");
            }).thenSucceed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1450,environment="residenciasaldeoes:batch/builder_cadence")
    public static void ten_placements_per_level_use_exact_tick_intervals_and_alternate_rows(GameTestHelper h){
        // Keep all five crews outside recruitment range of other GameTest fixtures.
        var area=new IsolatedGameTestArea(h,new BlockPos(22528,0,22528));
        var start=h.absolutePos(new BlockPos(8,2,8)).offset(area.offset).east(12);
        area.include(start.offset(-16,0,-4),start.offset(8,0,62));
        area.whenReady(h,()->exerciseBuilderCadence(h,area));
    }

    private static void exerciseBuilderCadence(GameTestHelper h,IsolatedGameTestArea area){
        var f=fixture(h,area.offset);
        var cells=new ArrayList<Blueprint.Cell>();
        for(int z=0;z<2;z++)for(int x=0;x<5;x++)
            cells.add(new Blueprint.Cell(new BlockPos(x,0,z),Blocks.STONE.defaultBlockState()));
        var b=new Blueprint(UUID.randomUUID(),"Dez blocos por nível",new BlockPos(5,1,2),cells,"");
        f.d.library.put(b.id,b);
        var jobs=new ArrayList<BuilderData.Job>();
        var workers=new ArrayList<Villager>();
        fill(f,Items.STONE,50);
        f.d.charge=500;
        f.s.industry.putLong("builder_retry",Long.MAX_VALUE);
        for(int level=1;level<=5;level++){
            var origin=f.origin.south((level-1)*14);
            for(var at:BlockPos.betweenClosed(origin.offset(-4,-1,-4),origin.offset(8,-1,6))){
                f.l.setBlock(at,Blocks.STONE.defaultBlockState(),3);
                f.l.setBlock(at.above(),Blocks.AIR.defaultBlockState(),3);
                f.l.setBlock(at.above(2),Blocks.AIR.defaultBlockState(),3);
            }
            var paper=paper(f,b);
            paper.origin=origin;
            check(f.d.start(paper.id,false).equals("Obra iniciada."),"Cadence job did not start");
            var job=f.d.jobs.get(paper.job);
            var worker=f.v;
            if(level>1){
                var post=origin.west(12);
                var home=post.west(4);
                f.l.setBlock(home,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState(),3);
                ((br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)f.l.getBlockEntity(home)).setDimensions(11, 11);
                f.l.setBlock(post,WorkModule.BUILDER.get().defaultBlockState(),3);
                var station=((WorkBlockEntity)f.l.getBlockEntity(post)).station();
                station.setItem(31,new ItemStack(Items.EMERALD,10));
                worker=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                worker.setNoAi(true);
                worker.setPos(Vec3.atBottomCenterOf(home.east()));
                f.l.addFreshEntity(worker);
                check(ResidenceData.get(f.l).link(f.l,home,worker).equals("ok"),"Cadence residence");
                f.p.setPos(Vec3.atBottomCenterOf(post.south()));
                check(Employment.hire(f.p,station,worker.getUUID(),Profession.BUILDER).equals("ok"),"Cadence builder hire");
                station.industry.putLong("builder_retry",Long.MAX_VALUE);
            }
            var stand=BuilderWork.spot(f.l,b,job,0,worker);
            check(stand!=null,"Cadence front missing");
            worker.setPos(Vec3.atBottomCenterOf(stand));
            worker.setOnGround(true);
            job.workers.put(worker.getUUID(),0);
            WorkforceData.get(f.l).setProgress(worker.getUUID(),Profession.BUILDER.id(),level,0);
            workers.add(worker);
            jobs.add(job);
        }
        workers.forEach(worker->worker.setNoAi(false));
        int[] placed=new int[5];
        long[] last=new long[5];
        h.onEachTick(()->{
            for(int i=0;i<jobs.size();i++){
                var job=jobs.get(i);
                if(job.placed==placed[i])continue;
                var worker=workers.get(i);
                var progress=WorkforceData.get(f.l).progress(worker.getUUID(),Profession.BUILDER.id());
                check(job.workers.keySet().equals(Set.of(worker.getUUID()))&&progress.level()==i+1
                    &&progress.xp()==job.placed,"Cadence fixture lost its assigned worker or XP at level "+(i+1));
                int expectedX=placed[i]<5?placed[i]:9-placed[i];
                int row=placed[i]/5;
                check(job.placed==placed[i]+1&&f.l.getBlockState(job.origin.offset(expectedX,0,row)).is(Blocks.STONE),
                    "Concurrent or out-of-order placement by level "+(i+1));
                long now=f.l.getGameTime();
                if(placed[i]>0)check(now-last[i]==(5-i)*10,
                    "Level "+(i+1)+" placed after "+(now-last[i])+" ticks");
                last[i]=now;
                placed[i]=job.placed;
            }
        });
        h.succeedWhen(()->{
            check(jobs.stream().allMatch(job->job.verified),"Ten placements per level incomplete "+Arrays.toString(placed)
                +" "+jobs.stream().map(job->job.status).toList());
            check(Arrays.stream(placed).sum()==50&&f.d.charge==450&&f.d.stock.countItem(Items.STONE)==0,"Cadence ledger mismatch");
            workers.forEach(worker->worker.setNoAi(true));
            area.release();
            System.out.println("BUILDER_TEN_BLOCKS_PER_LEVEL_50_40_30_20_10_AND_ZIGZAG_PASSED");
        });
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=700,environment="residenciasaldeoes:batch/builder_active_site_evacuation")
    public static void active_rotated_site_evacuates_three_residents_and_resumes_around_an_occupied_cell(GameTestHelper h){
        withBuilderYard(h,BuilderGameTests::exerciseRotatedSiteEvacuation);
    }

    private static void exerciseRotatedSiteEvacuation(GameTestHelper h){
        var f=fixture(h);
        var cells=List.of(new Blueprint.Cell(new BlockPos(2,0,2),Blocks.STONE.defaultBlockState()),
            new Blueprint.Cell(new BlockPos(2,1,2),Blocks.STONE.defaultBlockState()),
            new Blueprint.Cell(new BlockPos(2,2,2),Blocks.STONE.defaultBlockState()),
            new Blueprint.Cell(new BlockPos(2,3,2),Blocks.STONE.defaultBlockState()),
            new Blueprint.Cell(new BlockPos(0,3,0),Blocks.STONE.defaultBlockState()));
        var blueprint=new Blueprint(UUID.randomUUID(),"Casa rotacionada com residentes",new BlockPos(7,4,5),cells,"");
        f.d.library.put(blueprint.id,blueprint);
        var paper=paper(f,blueprint);
        paper.rotation=1;
        paper.mirror=1;
        var bounds=new AABB(net.minecraft.world.phys.Vec3.atLowerCornerOf(f.origin),net.minecraft.world.phys.Vec3.atLowerCornerOf(f.origin.offset(5,4,7)));
        var residents=new ArrayList<Villager>();
        for(int i=0;i<3;i++){
            var home=f.origin.offset(2+4*i,0,10);
            f.l.setBlock(home,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState(),3);
            var anchor=(br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)f.l.getBlockEntity(home);
            anchor.setDimensions(11, 11);
            var villager=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            villager.setNoAi(true);
            villager.setPos(Vec3.atBottomCenterOf(home.south()));
            f.l.addFreshEntity(villager);
            check(ResidenceData.get(f.l).link(f.l,home,villager).equals("ok"),"evacuation residence");
            villager.setPos(Vec3.atBottomCenterOf(f.origin.offset(1+i,0,3)));
            villager.setOnGround(true);
            check(!BuilderSafety.evacuating(villager),"planning alone restricted a resident");
            residents.add(villager);
        }
        check(f.d.start(paper.id,false).equals("Obra iniciada."),"evacuation job start");
        var job=f.d.jobs.get(paper.job);
        check(residents.stream().allMatch(BuilderSafety::evacuating),"rotated bounds did not cover the residents");
        fill(f,Items.STONE,5);
        f.d.charge=20;
        var stand=BuilderWork.spot(f.l,blueprint,job,0,f.v);
        check(stand!=null&&!bounds.intersects(AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(stand))),"allocator chose a stand inside the site");
        f.v.setPos(Vec3.atBottomCenterOf(stand));
        f.v.setOnGround(true);
        job.workers.put(f.v.getUUID(),0);
        WorkforceData.get(f.l).setProgress(f.v.getUUID(),Profession.BUILDER.id(),5,500);
        f.v.setNoAi(false);
        var animal=net.minecraft.world.entity.EntityType.CHICKEN.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        animal.setNoAi(true);
        var pending=BuilderWork.target(blueprint,job,4);
        f.l.setBlock(pending.below(),Blocks.STONE.defaultBlockState(),3);
        animal.setPos(Vec3.atBottomCenterOf(pending));
        f.l.addFreshEntity(animal);
        var previous=residents.stream().map(Villager::position).toArray(Vec3[]::new);
        var left=new HashSet<UUID>();
        h.onEachTick(()->{
            for(int i=0;i<residents.size();i++){
                var resident=residents.get(i);
                check(resident.isAlive()&&resident.getHealth()==resident.getMaxHealth(),"evacuation harmed a resident");
                check(resident.position().distanceToSqr(previous[i])<4,"evacuation teleported a resident");
                previous[i]=resident.position();
                if(!bounds.intersects(resident.getBoundingBox()))left.add(resident.getUUID());
                else if(!job.verified)check(!left.contains(resident.getUUID())&&job.placed==0,"re-entry or placement around an occupant");
            }
        });
        h.startSequence().thenIdle(35).thenExecute(()->{
            check(job.placed==0&&f.d.charge==20&&job.status.contains("saída segura"),
                "trapped residents did not suspend construction");
            residents.forEach(v->v.setNoAi(false));
        }).thenWaitUntil(()->{
            check(left.size()==3&&job.placed==4&&f.l.getBlockState(pending).isAir(),
                "evacuation or independent placements pending "+left.size()+"/"+job.placed+" "+job.status+" "
                    +residents.stream().map(v->v.position()+"/"+v.getNavigation().getTargetPos()).toList());
            check(f.v.blockPosition().equals(stand)&&f.d.charge==16&&animal.isAlive(),"stationary safety or material debit");
        }).thenExecute(animal::discard).thenWaitUntil(()->{
            check(job.verified&&job.placed==5&&f.d.charge==15&&f.l.getBlockState(pending).is(Blocks.STONE),
                "the released cell was not completed");
            check(BuilderSafety.routingAreas(f.l,f.v,bounds.inflate(4)).isEmpty(),"completed site kept its barrier");
        }).thenExecute(()->{
            f.v.setNoAi(true);
            residents.forEach(v->v.setNoAi(true));
            System.out.println("BUILDER_THREE_RESIDENTS_EVACUATED_AND_SAFE_CELLS_CONTINUED");
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=90,environment="residenciasaldeoes:batch/builder_active_site_routes")
    public static void construction_routes_and_collision_apply_only_to_residents_and_survive_saved_jobs(GameTestHelper h){
        var f=fixture(h);
        var blueprint=new Blueprint(UUID.randomUUID(),"Rota temporária",new BlockPos(5,3,5),
            List.of(new Blueprint.Cell(BlockPos.ZERO,Blocks.STONE.defaultBlockState())),"");
        f.d.library.put(blueprint.id,blueprint);
        var paper=paper(f,blueprint);
        var west=f.origin.offset(-3,0,2);
        var east=f.origin.offset(7,0,2);
        var bounds=new AABB(net.minecraft.world.phys.Vec3.atLowerCornerOf(f.origin),net.minecraft.world.phys.Vec3.atLowerCornerOf(f.origin.offset(5,3,5)));
        f.v.setPos(Vec3.atBottomCenterOf(west));
        f.v.setOnGround(true);
        var navigation=f.v.getNavigation();
        var before=navigation.createPath(east,0);
        check(before!=null&&before.canReach()&&pathEnters(before,bounds),"baseline route did not cross the projected site");
        check(f.d.start(paper.id,false).equals("Obra iniciada."),"route job start");
        var job=f.d.jobs.get(paper.job);
        job.paused=true;
        var restored=BuilderData.load(f.d.save(new CompoundTag()));
        f.l.getServer().overworld().getDataStorage().set(BuilderData.TYPE,restored);
        var detour=navigation.createPath(east,0);
        check(detour!=null&&detour.canReach()&&!pathEnters(detour,bounds)&&east.equals(detour.getTarget()),
            "resident failed to detour to the same destination after reopening");
        f.v.move(MoverType.SELF,new Vec3(4,0,0));
        check(!bounds.intersects(f.v.getBoundingBox()),"non-navigation movement crossed the site boundary");
        var vanilla=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        vanilla.setPos(Vec3.atBottomCenterOf(west.south()));
        f.l.addFreshEntity(vanilla);
        vanilla.move(MoverType.SELF,new Vec3(4,0,0));
        check(bounds.intersects(vanilla.getBoundingBox()),"construction blocked a vanilla villager");
        vanilla.discard();
        restored.jobs.get(job.id).cancelled=true;
        h.runAfterDelay(2,()->{
            f.v.setPos(Vec3.atBottomCenterOf(west));
            f.v.setOnGround(true);
            var route=navigation.createPath(east,0);
            check(route!=null&&route.canReach()&&pathEnters(route,bounds),"cancelled site still blocked the route");
            System.out.println("BUILDER_ACTIVE_SITE_DETOUR_COLLISION_AND_RELOAD_PASSED");
            h.succeed();
        });
    }

    private static boolean pathEnters(net.minecraft.world.level.pathfinder.Path path,AABB bounds){
        for(int i=0;i<path.getNodeCount();i++)
            if(bounds.contains(Vec3.atBottomCenterOf(path.getNode(i).asBlockPos())))return true;
        return false;
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=200,environment="residenciasaldeoes:batch/builder_sequence_support")
    public static void wall_torch_material_is_requested_after_the_structure(GameTestHelper h){
        var f=fixture(h);
        var torch=Blocks.WALL_TORCH.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.EAST);
        var b=new Blueprint(UUID.randomUUID(),"Tocha no início da fileira",new BlockPos(3,1,1),List.of(
            new Blueprint.Cell(BlockPos.ZERO,Blocks.OAK_PLANKS.defaultBlockState()),
            new Blueprint.Cell(new BlockPos(1,0,0),Blocks.STONE.defaultBlockState()),
            new Blueprint.Cell(new BlockPos(2,0,0),torch)),"");
        f.d.library.put(b.id,b);
        var j=job(f,b,false);
        fill(f,Items.STONE,1);
        fill(f,Items.OAK_PLANKS,1);
        f.d.charge=10;
        WorkforceData.get(f.l).setProgress(f.v.getUUID(),Profession.BUILDER.id(),5,0);
        f.v.setNoAi(false);
        var stage=new int[]{0};
        h.onEachTick(()->{
            var support=f.l.getBlockState(f.origin.east()).is(Blocks.STONE);
            var lamp=f.l.getBlockState(f.origin.east(2)).is(Blocks.WALL_TORCH);
            check(!lamp||support,"A wall torch was placed without its planned support");
            check(!lamp||f.l.getBlockState(f.origin).is(Blocks.OAK_PLANKS),"Torch passed an unfinished structural block");
            if(j.placed>0)stage[0]=Math.max(stage[0],j.placed);
        });
        var shortage="Aguardando material: "+Items.TORCH.getDefaultInstance().getHoverName().getString();
        h.startSequence().thenWaitUntil(()->{
            check(j.status.equals(shortage)&&j.placed==2&&f.d.stock.isEmpty()&&f.d.charge==8,
                "Missing torch did not wait for both structural blocks: "+j.status);
        }).thenIdle(20).thenExecute(()->{
            check(j.status.equals(shortage)&&j.placed==2&&j.tasks.isEmpty()&&f.d.charge==8,"Missing torch did not stop finishing");
            fill(f,Items.TORCH,1);
        }).thenWaitUntil(()->check(j.verified&&stage[0]==3&&f.d.charge==7,"Wall torch support did not resume "+j.status))
            .thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=300,environment="residenciasaldeoes:batch/builder_hanging_support")
    public static void hanging_lantern_waits_for_its_ceiling_material_and_resumes_after_reload(GameTestHelper h){
        var f=fixture(h);
        var lantern=Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING,true);
        var pos=f.origin.east(2);
        var ceiling=pos.above();
        var anchor=ceiling.east();
        f.l.setBlockAndUpdate(anchor,Blocks.COBBLESTONE.defaultBlockState());
        var b=supportBlueprint(f,new BlockPos(3,2,1),List.of(
            cell(BlockPos.ZERO,Blocks.OAK_PLANKS),
            new Blueprint.Cell(new BlockPos(2,0,0),lantern),
            cell(new BlockPos(2,1,0),Blocks.STONE)));
        var initial=job(f,b,false);
        var saved=new BuilderData.Job[]{initial};
        fill(f,Items.LANTERN,1);
        fill(f,Items.OAK_PLANKS,1);
        startSupportFixture(f);
        h.onEachTick(()->{
            boolean hung=f.l.getBlockState(pos).is(Blocks.LANTERN);
            check(!hung||f.l.getBlockState(ceiling).is(Blocks.STONE),"Lantern was placed before its ceiling");
            check(!hung||f.l.getBlockState(f.origin).is(Blocks.OAK_PLANKS),"Lantern passed an unfinished structural block");
        });
        var shortage="Aguardando material: "+Items.STONE.getDefaultInstance().getHoverName().getString();
        h.startSequence().thenWaitUntil(()->check(initial.status.equals(shortage),"Waiting for support shortage: "+initial.status))
          .thenIdle(24).thenExecute(()->{
            check(initial.status.equals(shortage)&&initial.placed==1&&initial.tasks.isEmpty()&&f.d.charge==29,
                "Missing ceiling material did not block finishing after the lower layer");
            var save=f.d.save(new CompoundTag());
            var old=save.getListOrEmpty("jobs").getCompoundOrEmpty(0);
            old.remove("southernStands");
            old.remove("phaseCursor");
            old.putInt("cursor",2);
            var reloaded=BuilderData.load(save).jobs.get(initial.id);
            f.d.jobs.put(reloaded.id,reloaded);
            saved[0]=reloaded;
          }).thenWaitUntil(()->{
              check(saved[0].status.equals(shortage)&&saved[0].placed==1,"Structural shortage was lost after reload");
          }).thenExecute(()->fill(f,Items.STONE,1))
          .thenWaitUntil(()->check(saved[0].verified,"The ceiling did not unblock the lantern: "+saved[0].status))
          .thenExecute(()->{
              check(f.l.getBlockState(pos)==lantern&&f.l.getBlockState(anchor).is(Blocks.COBBLESTONE)
                  &&saved[0].placed==3&&saved[0].tasks.isEmpty()&&saved[0].workers.isEmpty()
                  &&f.d.charge==27&&f.d.stock.isEmpty()
                  &&WorkforceData.get(f.l).progress(f.v.getUUID(),Profession.BUILDER.id()).xp()==3,
                  "Support transaction duplicated materials, orientation, energy, XP or tasks");
              System.out.println("BUILDER_HANGING_LANTERN_CEILING_SHORTAGE_RELOAD_AND_PLACEMENT_PASSED");
          }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=260,environment="residenciasaldeoes:batch/builder_external_support")
    public static void missing_external_support_stays_unbuilt_until_the_player_provides_it(GameTestHelper h){
        var f=fixture(h);
        var lamp=f.origin.above(2);
        var external=lamp.above();
        var hanging=Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING,true);
        var b=supportBlueprint(f,new BlockPos(1,3,1),List.of(new Blueprint.Cell(new BlockPos(0,2,0),hanging)));
        var j=job(f,b,false);
        fill(f,Items.LANTERN,1);
        startSupportFixture(f);
        h.startSequence().thenWaitUntil(()->check(j.status.contains("Suporte inválido")
                &&j.status.contains(lamp.toShortString())&&j.status.contains(external.toShortString())
                &&j.status.contains("fora do esquema"),"Unclear external obstruction: "+j.status))
          .thenIdle(30).thenExecute(()->{
              check(j.tasks.isEmpty()&&f.l.isEmptyBlock(lamp)&&f.l.isEmptyBlock(external)&&f.d.charge==30,
                  "Builder placed a floating block or manufactured external support");
              f.l.setBlockAndUpdate(external,Blocks.OAK_PLANKS.defaultBlockState());
          }).thenWaitUntil(()->check(j.verified,"Existing external support was not recognized: "+j.status))
          .thenExecute(()->{
              check(f.l.getBlockState(lamp)==hanging&&f.l.getBlockState(external).is(Blocks.OAK_PLANKS)
                  &&j.placed==1&&f.d.charge==29,"External support was modified or charged");
              System.out.println("BUILDER_EXTERNAL_SUPPORT_REJECTS_FLOATING_AND_RESUMES_PASSED");
          }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=250,environment="residenciasaldeoes:batch/builder_finishing_dependency")
    public static void finishing_promotes_a_supported_upper_vine_before_its_lower_vine(GameTestHelper h){
        var f=fixture(h);
        var upper=f.origin.above(2);
        var lower=upper.below();
        var wall=upper.north();
        var vine=Blocks.VINE.defaultBlockState().setValue(VineBlock.NORTH,true);
        var b=supportBlueprint(f,new BlockPos(2,3,2),List.of(
            new Blueprint.Cell(new BlockPos(0,1,1),vine),
            new Blueprint.Cell(new BlockPos(0,2,1),vine),
            cell(new BlockPos(0,2,0),Blocks.STONE),
            cell(new BlockPos(1,0,1),Blocks.STONE)));
        // Shift the two vines away from the northern edge of the schematic.
        var jobOrigin=f.origin.north();
        var paper=paper(f,b);
        paper.origin=jobOrigin;
        f.l.setBlockAndUpdate(wall.above(),Blocks.COBBLESTONE.defaultBlockState());
        check(f.d.start(paper.id,false).equals("Obra iniciada."),"Vine job setup");
        var j=f.d.jobs.get(paper.job);
        j.workers.put(f.v.getUUID(),0);
        f.v.setPos(Vec3.atBottomCenterOf(BuilderWork.spot(f.l,b,j,0,f.v)));
        f.v.setOnGround(true);
        b.materials.forEach((item,count)->fill(f,item,count));
        startSupportFixture(f);
        var observed=new boolean[1];
        h.onEachTick(()->{
            if(f.l.getBlockState(upper).is(Blocks.VINE)&&f.l.isEmptyBlock(lower))observed[0]=true;
            check(f.l.isEmptyBlock(lower)||f.l.getBlockState(upper).is(Blocks.VINE),"The lower vine preceded its actual support");
        });
        h.succeedWhen(()->check(j.verified&&observed[0]&&j.placed==4&&f.d.charge==26&&f.d.stock.isEmpty(),
            "The finishing support chain did not resolve: "+j.status));
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=260,environment="residenciasaldeoes:batch/builder_circular_support")
    public static void circular_support_reports_the_sites_and_waits_for_a_real_anchor(GameTestHelper h){
        withBuilderYard(h,BuilderGameTests::exerciseSupportCycle);
    }

    private static void exerciseSupportCycle(GameTestHelper h){
        var f=fixture(h);
        var b=supportBlueprint(f,new BlockPos(3,3,1),List.of(
            cell(new BlockPos(2,2,0),Blocks.STONE),cell(new BlockPos(1,2,0),Blocks.STONE)));
        var j=job(f,b,false);
        var anchor=f.origin.above(2);
        fill(f,Items.STONE,2);
        startSupportFixture(f);
        h.startSequence().thenWaitUntil(()->check(j.status.contains("Ciclo de suporte"),"Unreported support cycle: "+j.status))
          .thenIdle(30).thenExecute(()->{
              check(j.status.contains(anchor.east().toShortString())&&j.status.contains(anchor.east(2).toShortString())
                  &&j.placed==0&&j.tasks.isEmpty()&&!j.verified&&f.d.charge==30&&f.d.stock.countItem(Items.STONE)==2,
                  "An impossible support cycle produced work or failed to identify both cells");
              f.l.setBlockAndUpdate(anchor,Blocks.COBBLESTONE.defaultBlockState());
          }).thenWaitUntil(()->check(j.verified,"Anchor did not break the cycle: "+j.status))
          .thenExecute(()->{
              check(j.placed==2&&f.d.charge==28&&f.d.stock.isEmpty(),"Cycle recovery duplicated stock or energy");
              System.out.println("BUILDER_CIRCULAR_SUPPORT_AND_WORLD_ANCHOR_PASSED");
          }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=420,environment="residenciasaldeoes:batch/builder_vanilla_support")
    public static void vanilla_floor_wall_gravity_and_paired_blocks_keep_their_real_support(GameTestHelper h){
        withBuilderYard(h,BuilderGameTests::exerciseVanillaBlockSupport);
    }

    private static void exerciseVanillaBlockSupport(GameTestHelper h){
        var f=fixture(h);
        var door=Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING,Direction.WEST);
        var trap=Blocks.OAK_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.FACING,Direction.EAST);
        var stairs=Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING,Direction.SOUTH);
        var ladderBlock=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("quark","spruce_ladder"));
        if(!(ladderBlock instanceof LadderBlock))ladderBlock=Blocks.LADDER;
        var ladder=ladderBlock.defaultBlockState().setValue(LadderBlock.FACING,Direction.EAST);
        var wallSign=Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING,Direction.SOUTH);
        var button=Blocks.STONE_BUTTON.defaultBlockState().setValue(ButtonBlock.FACE,AttachFace.FLOOR);
        var lever=Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE,AttachFace.WALL)
            .setValue(LeverBlock.FACING,Direction.SOUTH);
        var bed=br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).defaultBlockState().setValue(BedBlock.FACING,Direction.EAST);
        var slab=Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE,SlabType.DOUBLE);
        var cells=List.of(
            cell(BlockPos.ZERO,Blocks.STONE),cell(BlockPos.ZERO.above(),Blocks.TORCH),
            cell(new BlockPos(1,0,0),Blocks.STONE),cell(new BlockPos(1,1,0),Blocks.LANTERN),
            new Blueprint.Cell(new BlockPos(2,0,0),door),
            new Blueprint.Cell(new BlockPos(2,1,0),door.setValue(DoorBlock.HALF,
                net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER)),
            new Blueprint.Cell(new BlockPos(3,0,0),trap),new Blueprint.Cell(new BlockPos(4,0,0),stairs),
            cell(new BlockPos(5,0,0),Blocks.OAK_FENCE),cell(new BlockPos(6,0,0),Blocks.OAK_FENCE_GATE),
            cell(new BlockPos(7,0,0),Blocks.STONE),cell(new BlockPos(7,1,0),Blocks.SAND),
            cell(new BlockPos(8,0,0),Blocks.STONE),cell(new BlockPos(8,1,0),Blocks.GRAVEL),
            new Blueprint.Cell(new BlockPos(9,0,0),ladder),
            new Blueprint.Cell(new BlockPos(0,0,1),wallSign),
            new Blueprint.Cell(new BlockPos(1,0,1),lever),
            new Blueprint.Cell(new BlockPos(4,0,1),button),
            new Blueprint.Cell(new BlockPos(5,0,1),bed),
            new Blueprint.Cell(new BlockPos(6,0,1),bed.setValue(BedBlock.PART,BedPart.HEAD)),
            new Blueprint.Cell(new BlockPos(7,0,1),slab));
        var b=supportBlueprint(f,new BlockPos(10,2,2),cells);
        var j=job(f,b,false);
        for(var material:b.materials.entrySet())fill(f,material.getKey(),material.getValue());
        startSupportFixture(f);
        var finish=Set.of(Blocks.TORCH,Blocks.LANTERN,ladderBlock,Blocks.OAK_WALL_SIGN,Blocks.STONE_BUTTON,Blocks.LEVER);
        h.onEachTick(()->{
            if(cells.stream().filter(cell->finish.contains(cell.state().getBlock()))
                    .noneMatch(cell->!f.l.isEmptyBlock(f.origin.offset(cell.pos()))))return;
            check(cells.stream().filter(cell->!finish.contains(cell.state().getBlock()))
                    .allMatch(cell->f.l.getBlockState(f.origin.offset(cell.pos())).is(cell.state().getBlock())),
                "Finishing was placed before all structural cells");
        });
        h.startSequence().thenWaitUntil(()->check(j.verified,"Vanilla block support did not complete: "+j.status))
          .thenIdle(20).thenExecute(()->{
              for(int i=0;i<b.cells.size();i++){
                  var at=BuilderWork.target(b,j,i);
                  check(BuilderWork.installed(f.l.getBlockState(at),BuilderWork.expected(b,j,i)),
                      "Placement lost its support or orientation at "+at);
              }
              check(j.placed==cells.size()&&f.d.charge==30-cells.size()&&f.d.stock.isEmpty(),
                  "Two-phase support matrix used the wrong amounts");
              System.out.println("BUILDER_PHASE_MATRIX_PASSED ladder="+b.cells.stream()
                  .map(Blueprint.Cell::state).filter(state->state.getBlock() instanceof LadderBlock).findFirst().orElseThrow());
          }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=250,environment="residenciasaldeoes:batch/builder_south_0")
    public static void primary_builds_facing_north_from_south_at_zero_degrees(GameTestHelper h){
        verifySouthernStand(h,0);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=250,environment="residenciasaldeoes:batch/builder_south_90")
    public static void primary_builds_facing_north_from_south_at_ninety_degrees(GameTestHelper h){
        verifySouthernStand(h,1);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=250,environment="residenciasaldeoes:batch/builder_south_180")
    public static void primary_builds_facing_north_from_south_at_one_hundred_eighty_degrees(GameTestHelper h){
        verifySouthernStand(h,2);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=250,environment="residenciasaldeoes:batch/builder_south_270")
    public static void primary_builds_facing_north_from_south_at_two_hundred_seventy_degrees(GameTestHelper h){
        verifySouthernStand(h,3);
    }

    private static void verifySouthernStand(GameTestHelper h,int rotation){
        withBuilderYard(h,fixture->exerciseSouthernStand(fixture,rotation));
    }

    private static void exerciseSouthernStand(GameTestHelper h,int rotation){
        var f=fixture(h);
        var b=supportBlueprint(f,new BlockPos(5,2,2),List.of(
            cell(new BlockPos(0,0,0),Blocks.STONE),
            cell(new BlockPos(4,0,1),Blocks.STONE),
            cell(new BlockPos(4,1,1),Blocks.TORCH)));
        var paper=paper(f,b);
        paper.front=Direction.NORTH;
        paper.rotation=rotation;
        paper.mirror=rotation%3;
        check(f.d.start(paper.id,false).equals("Obra iniciada."),"Rotated job setup");
        var j=f.d.jobs.get(paper.job);
        var size=b.transformedSize(rotation);
        var south=f.origin.offset((size.getX()-1)/2,0,size.getZ()+1);
        var start=south.west(3);
        f.v.setPos(Vec3.atBottomCenterOf(start));
        f.v.setOnGround(true);
        j.workers.put(f.v.getUUID(),0);
        b.materials.forEach((item,count)->fill(f,item,count));
        startSupportFixture(f);
        var previous=new Vec3[]{f.v.position()};
        var atWork=new Vec3[1];
        h.onEachTick(()->{
            check(previous[0].distanceToSqr(f.v.position())<4,"South approach teleported the builder");
            previous[0]=f.v.position();
            if(j.tasks.values().stream().noneMatch(task->task.lastActive>=f.l.getGameTime()-1))return;
            check(south.equals(j.standingPosition(f.v.getUUID()))&&south.equals(f.v.blockPosition())
                    &&f.v.getDirection()==Direction.NORTH&&Direction.fromYRot(f.v.getYHeadRot())==Direction.NORTH,
                "Working outside the centered south stand or facing the wrong way: "+f.v.blockPosition());
            if(atWork[0]==null)atWork[0]=f.v.position();
            check(atWork[0].distanceToSqr(f.v.position())<=.16,"Builder followed the targets during construction");
        });
        h.succeedWhen(()->check(j.verified&&atWork[0]!=null&&j.placed==3&&f.d.charge==27,
            "Rotated project did not finish from the southern stand "+rotation+": "+j.status));
    }

    private static Blueprint supportBlueprint(F f,BlockPos size,List<Blueprint.Cell> cells){
        var blueprint=new Blueprint(UUID.randomUUID(),"Suportes",size,cells,"");
        f.d.library.put(blueprint.id,blueprint);
        return blueprint;
    }

    private static Blueprint.Cell cell(BlockPos pos,Block block){
        return new Blueprint.Cell(pos,block.defaultBlockState());
    }

    private static void startSupportFixture(F f){
        f.d.charge=30;
        WorkforceData.get(f.l).setProgress(f.v.getUUID(),Profession.BUILDER.id(),5,0);
        f.v.setNoAi(false);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=500,environment="residenciasaldeoes:batch/builder_legacy_front")
    public static void legacy_rear_stand_is_migrated_without_charging_or_losing_history(GameTestHelper h){
        var f=fixture(h);
        var b=blueprint(f,3);
        var paper=paper(f,b);
        paper.reference=Direction.WEST;
        paper.rotation=1;
        paper.mirror=2;
        check(f.d.start(paper.id,false).equals("Obra iniciada."),"Legacy job setup");
        var old=f.d.jobs.get(paper.job);
        var rear=f.origin.offset(-2,0,1);
        f.v.setPos(Vec3.atBottomCenterOf(rear));
        f.v.setOnGround(true);
        old.workers.put(f.v.getUUID(),0);
        var task=new BuilderData.Task(1,f.v.getUUID());
        task.elapsed=22;
        old.tasks.put(1,task);
        old.done.set(0);
        old.placed=1;
        var installed=BuilderWork.target(b,old,0);
        f.l.setBlock(installed,Blocks.STONE.defaultBlockState(),3);
        fill(f,Items.STONE,2);
        f.d.charge=19;
        WorkforceData.get(f.l).setProgress(f.v.getUUID(),Profession.BUILDER.id(),4,173);
        var save=f.d.save(new CompoundTag());
        save.getListOrEmpty("papers").getCompoundOrEmpty(0).remove("front");
        var saved=save.getListOrEmpty("jobs").getCompoundOrEmpty(0);
        saved.remove("sequentialWork");
        saved.getListOrEmpty("workers").getCompoundOrEmpty(0).putLong("stand",rear.asLong());
        var restored=BuilderData.load(save);
        f.l.getServer().overworld().getDataStorage().set(BuilderData.TYPE,restored);
        var migrated=restored.jobs.get(old.id);
        check(migrated.standingPosition(f.v.getUUID())==null&&migrated.tasks.get(1).elapsed==11,"Legacy stand/timer validation");
        var front=f.origin.south(4);
        check(front.equals(BuilderWork.spot(f.l,b,migrated,0,f.v)),"Legacy job did not select the geographical south");
        f.v.setNoAi(false);
        var previous=new Vec3[]{f.v.position()};
        var reached=new boolean[]{false};
        h.onEachTick(()->{
            check(previous[0].distanceToSqr(f.v.position())<4,"Legacy migration teleported the worker");
            previous[0]=f.v.position();
            reached[0]|=f.v.blockPosition().equals(front);
            check(f.l.getBlockState(installed).is(Blocks.STONE),"The already installed cell was lost");
            if(!reached[0])check(migrated.placed==1&&restored.charge==19&&restored.stock.countItem(Items.STONE)==2,
                "Legacy migration placed or consumed before reaching the new front");
        });
        h.succeedWhen(()->{
            var progress=WorkforceData.get(f.l).progress(f.v.getUUID(),Profession.BUILDER.id());
            check(reached[0]&&migrated.verified&&migrated.placed==3&&restored.charge==17
                &&restored.stock.countItem(Items.STONE)==0&&progress.level()==4&&progress.xp()==175,
                "Legacy build did not finish with the same history: "+migrated.status+" placed="+migrated.placed
                    +" energy="+restored.charge+" worker="+f.v.position()+" stand="+migrated.standingPosition(f.v.getUUID())
                    +" tasks="+migrated.tasks.keySet()+" experience="+progress);
            System.out.println("BUILDER_LEGACY_REAR_STAND_WALKED_TO_FRONT_AND_PRESERVED_LEDGER");
        });
    }

}
