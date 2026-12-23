package br.com.kraftcity.employment;

import br.com.kraftcity.compat.WorkerActor;
import br.com.kraftcity.builder.Blueprint;
import br.com.kraftcity.builder.BuilderData;
import br.com.kraftcity.industry.IndustrialWork;
import br.com.kraftcity.test.IsolatedGameTestArea;
import br.com.kraftcity.test.ForgeFixtures;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity;
import br.com.residenciasaldeoes.data.ResidenceData;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import br.com.kraftcity.test.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

public final class ResidentWorkplaceGameTests {
    private static void check(boolean condition, String explanation) {
        if (!condition) throw new GameTestAssertException(net.minecraft.network.chat.Component.literal(explanation), 0);
    }

    private static BlockPos center(GameTestHelper helper) {
        var level = helper.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
        level.setWeatherParameters(10000, 0, false, false);
        level.setRainLevel(0);
        level.setThunderLevel(0);
        return helper.absolutePos(new BlockPos(8, 24, 8));
    }

    private static void floor(ServerLevel level, BlockPos min, BlockPos max) {
        for (var pos : BlockPos.betweenClosed(min, max)) level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
    }

    private static Villager villager(ServerLevel level, BlockPos feet) {
        var resident = net.minecraft.world.entity.EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        check(resident != null, "Villager fixture unavailable");
        resident.setAge(0);
        resident.setPos(Vec3.atBottomCenterOf(feet));
        resident.setNoAi(true);
        level.addFreshEntity(resident);
        resident.setOnGround(true);
        return resident;
    }

    private static Villager resident(ServerLevel level, BlockPos feet, BlockPos home) {
        level.setBlockAndUpdate(home, ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
        ((ResidentialAnchorBlockEntity) level.getBlockEntity(home)).setDimensions(11, 11);
        var resident = villager(level, feet);
        var result = ResidenceData.get(level).link(level, home, resident);
        check(result.equals("ok"), "Resident could not link to the fixture home: "+result);
        return resident;
    }

    private static EmploymentData.Station workplace(ServerLevel level, BlockPos post, Profession profession) {
        level.setBlockAndUpdate(post, WorkModule.PROFESSIONAL.get(profession).get().defaultBlockState());
        var work = ((WorkBlockEntity) level.getBlockEntity(post)).station();
        var employee = resident(level,post.east().above(),post.east(3).north(3));
        return hireAt(level,work,employee,profession);
    }

    private static EmploymentData.Station hireAt(ServerLevel level, EmploymentData.Station work,
                                                 Villager employee, Profession profession) {
        var employer = WorkerActor.get(level,new GameProfile(UUID.randomUUID(),"ResidentRoutesTest"));
        employer.setPos(Vec3.atBottomCenterOf(work.pos.west().above()));
        work.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,32));
        check(Employment.hire(employer,work,employee.getUUID(),profession).equals("ok"),"Could not hire "+profession);
        work.industry.putInt("size", 5);
        work.setChanged();
        return work;
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=540, environment="residenciasaldeoes:batch/residential_dusk_recovery")
    public static void worker_recovers_dusk_return_when_the_nearest_rooms_are_sealed(GameTestHelper helper) {
        var level = helper.getLevel();
        var home = center(helper);
        var start = home.west(9).above();
        floor(level, home.offset(-11, 0, -7), home.offset(6, 0, 7));
        var worker = resident(level, start, home);
        for (int z = -6; z <= 6; z++) {
            for (int y = 1; y <= 3; y++) {
                level.setBlockAndUpdate(home.offset(-6, y, z), Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(home.offset(-1, y, z), Blocks.STONE.defaultBlockState());
            }
        }
        for (int x = -6; x <= -1; x++) {
            for (int y = 1; y <= 3; y++) {
                level.setBlockAndUpdate(home.offset(x, y, -6), Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(home.offset(x, y, 6), Blocks.STONE.defaultBlockState());
            }
        }
        var post = home.west(9).south(2);
        level.setBlockAndUpdate(post, WorkModule.PROFESSIONAL.get(Profession.FARMER).get().defaultBlockState());
        hireAt(level, ((WorkBlockEntity) level.getBlockEntity(post)).station(), worker, Profession.FARMER);
        var bed = home.east(2).above();
        var housing = ResidenceData.get(level).owner(worker.getUUID());
        ForgeFixtures.setDayTime(level, 12_790);
        worker.setNoAi(false);
        var previous = new Vec3[]{worker.position()};
        var previousOnMattress = new boolean[1];
        var slept = new boolean[1];
        helper.onEachTick(() -> {
            if (!slept[0]) {
                check(worker.position().distanceToSqr(previous[0]) < 1.0, "Resident skipped part of the physical return route");
            }
            if (worker.isSleeping()) {
                check(previousOnMattress[0], "Lying pose appeared before the resident reached the mattress");
                check(worker.getSleepingPos().orElseThrow().equals(bed), "Resident slept outside the bound home");
                check(worker.position().distanceToSqr(Vec3.atBottomCenterOf(bed).add(0, .6875, 0)) < .0001,
                        "Resident did not align with the bed");
                slept[0] = true;
            }
            previous[0] = worker.position();
            previousOnMattress[0] = worker.blockPosition().equals(bed) && worker.getY() >= bed.getY() + .5;
        });
        helper.startSequence().thenExecuteFor(20, () ->
                check(!housing.contains(worker.blockPosition()), "Worker entered through the sealed wall"))
                .thenWaitUntil(() -> check(housing.contains(worker.blockPosition()), "Worker has not found the open side of the home"))
                .thenExecute(() -> placeBed(level, bed))
                .thenWaitUntil(() -> check(worker.isSleeping(), "Worker did not reach the newly placed bed"))
                .thenExecute(() -> ForgeFixtures.setDayTime(level, 1_000))
                .thenIdle(2)
                .thenWaitUntil(() -> check(!worker.isSleeping(), "Worker did not wake at dawn"))
                .thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=220, environment="residenciasaldeoes:batch/residential_bed_entry")
    public static void unemployed_resident_in_vanilla_bed_range_stays_upright_until_mounting(GameTestHelper helper) {
        var level = helper.getLevel();
        var home = center(helper);
        floor(level, home.offset(-4, 0, -4), home.offset(4, 0, 4));
        var bed = home.east(2).above();
        placeBed(level, bed);
        var worker = resident(level, bed.north(), home);
        var homes = ResidenceData.get(level);
        check(homes.reserveBed(worker.getUUID(), level.dimension(), home, bed), "Bed reservation failed");
        worker.getBrain().setMemory(MemoryModuleType.HOME, net.minecraft.core.GlobalPos.of(level.dimension(), bed));
        worker.getBrain().setActiveActivityIfPossible(net.minecraft.world.entity.schedule.Activity.REST);
        ForgeFixtures.setDayTime(level, 13_200);
        worker.setNoAi(false);
        var previousOnMattress = new boolean[1];
        helper.onEachTick(() -> {
            if (worker.isSleeping()) {
                check(previousOnMattress[0], "Vanilla put a linked resident to sleep off the mattress");
                check(worker.getSleepingPos().orElseThrow().equals(bed), "Resident lost the assigned bed");
            }
            previousOnMattress[0] = worker.blockPosition().equals(bed) && worker.getY() >= bed.getY() + .5;
        });
        helper.startSequence().thenWaitUntil(() ->
                check(worker.isSleeping(), "Unemployed resident never reached the bed")).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=250, environment="residenciasaldeoes:batch/residential_bedside")
    public static void resident_uses_clear_bedside_when_the_mattress_has_a_low_ceiling(GameTestHelper helper) {
        var level = helper.getLevel();
        var home = center(helper);
        floor(level, home.offset(-4, 0, -4), home.offset(4, 0, 4));
        var bed = home.east(2).above();
        placeBed(level, bed);
        level.setBlockAndUpdate(bed.above(2), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(bed.west().above(2), Blocks.STONE.defaultBlockState());
        var worker = resident(level, bed.north(3), home);
        var previous = new Vec3[]{worker.position()};
        ForgeFixtures.setDayTime(level, 13_200);
        worker.setNoAi(false);
        helper.onEachTick(() -> {
            if (worker.isSleeping()) {
                var edge = previous[0].subtract(Vec3.atBottomCenterOf(bed));
                check(edge.horizontalDistanceSqr() <= .85 * .85 && Math.abs(edge.y) < .15,
                        "Resident lay down before reaching the side of the low bed");
                check(worker.getSleepingPos().orElseThrow().equals(bed), "Low ceiling changed the assigned bed");
            }
            previous[0] = worker.position();
        });
        helper.startSequence().thenWaitUntil(() ->
                check(worker.isSleeping(), "Resident could not use a low but unobstructed sleeping space")).thenSucceed();
    }

    private static void placeBed(ServerLevel level, BlockPos head) {
        var bed = ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).defaultBlockState()
                .setValue(net.minecraft.world.level.block.BedBlock.FACING, Direction.EAST);
        level.setBlockAndUpdate(head.west(), bed.setValue(net.minecraft.world.level.block.BedBlock.PART,
                net.minecraft.world.level.block.state.properties.BedPart.FOOT));
        level.setBlockAndUpdate(head, bed.setValue(net.minecraft.world.level.block.BedBlock.PART,
                net.minecraft.world.level.block.state.properties.BedPart.HEAD));
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=500,environment="residenciasaldeoes:batch/residential_vertical_access")
    public static void resident_walks_down_and_up_an_elevated_home_ladder(GameTestHelper h){
        var level=h.getLevel();
        var home=center(h);
        var outside=home.east(7).below(7);
        var inside=home.west(2).above();
        buildElevatedHome(level,home,8);
        var walker=resident(level,inside,home);
        walker.setNoAi(false);
        var previous=new Vec3[]{walker.position()};
        var lowest=new double[]{walker.getY()};
        float initialHealth=walker.getHealth();
        var state=new int[1];
        h.onEachTick(()->{
            if(state[0]==2)return;
            check(walker.position().distanceToSqr(previous[0])<1,"Resident teleported on the ladder");
            previous[0]=walker.position();
            lowest[0]=Math.min(lowest[0],walker.getY());
            var destination=state[0]==0?outside:inside;
            if(br.com.kraftcity.industry.FarmerLogistics.approachWalkableCell(level,walker,destination)==1)state[0]++;
        });
        h.succeedWhen(()->{
            check(state[0]==2,"Round trip still pending at "+walker.position()+" stage "+state[0]);
            check(lowest[0]<=outside.getY()+.1&&walker.getY()>home.getY()&&walker.getHealth()==initialHealth,
                "Resident did not climb safely from the base: lowest="+lowest[0]+" base="+outside.getY()
                    +" current="+walker.position()+" health="+walker.getHealth()+"/"+initialHealth);
            walker.setNoAi(true);
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=650,environment="residenciasaldeoes:batch/residential_upper_floor_commute")
    public static void collector_descends_from_a_floor_above_its_anchor_and_resumes_collection(GameTestHelper h){
        var level=h.getLevel();
        var home=center(h);
        var upperFloor=home.above(5);
        var post=home.east(8).below(12);
        buildElevatedHome(level,home,12);
        floor(level,upperFloor.offset(-4,0,-3),upperFloor.offset(3,0,3));
        for(int y=3;y<=7;y++){
            var rung=home.east(4).above(y);
            level.setBlockAndUpdate(rung.east(),Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(rung,Blocks.LADDER.defaultBlockState().setValue(
                    net.minecraft.world.level.block.LadderBlock.FACING,net.minecraft.core.Direction.WEST));
        }
        var worker=resident(level,upperFloor.west(2).above(),home);
        level.setBlockAndUpdate(post,WorkModule.PROFESSIONAL.get(Profession.COLLECTOR).get().defaultBlockState());
        var station=hireAt(level,((WorkBlockEntity)level.getBlockEntity(post)).station(),worker,Profession.COLLECTOR);
        var cell=Vec3.atBottomCenterOf(post.north().above());
        var drop=new net.minecraft.world.entity.item.ItemEntity(level,cell.x,cell.y,cell.z,new ItemStack(Items.BRICK));
        drop.setDeltaMovement(Vec3.ZERO);
        level.addFreshEntity(drop);
        worker.setNoAi(false);
        var previous=new Vec3[]{worker.position()};
        var lowest=new double[]{worker.getY()};
        var lastAdvance=new long[]{level.getGameTime()};
        float health=worker.getHealth();
        h.onEachTick(()->{
            var position=worker.position();
            check(position.distanceToSqr(previous[0])<1,"Collector teleported during the commute: "
                +previous[0]+" -> "+position+", movement="+worker.getDeltaMovement()
                +", ladder="+ResidentialLadderRoute.active(worker)+", target="+worker.getNavigation().getTargetPos());
            if(position.distanceToSqr(previous[0])>.001)lastAdvance[0]=level.getGameTime();
            check(level.getGameTime()-lastAdvance[0]<180,"Collector stalled on the upper-floor commute at "+position);
            lowest[0]=Math.min(lowest[0],position.y);
            previous[0]=position;
        });
        h.succeedWhen(()->{
            check(!drop.isAlive()&&station.countItem(Items.BRICK)==1,"The collector did not pick up the brick from "+worker.position());
            check(worker.getHealth()==health&&lowest[0]<=post.getY()+1.01,"Unsafe descent from the upper floor");
            worker.setNoAi(true);
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=650,environment="residenciasaldeoes:batch/soldier_vertical_commute")
    public static void soldier_reaches_guard_post_from_a_residential_ladder(GameTestHelper h){
        soldierCommute(h,false);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1000,environment="residenciasaldeoes:batch/soldier_distant_detour")
    public static void apartment_guard_uses_a_ground_floor_exit_facing_away_from_a_distant_post(GameTestHelper h){
        soldierCommute(h,true);
    }

    private static void soldierCommute(GameTestHelper h,boolean detour){
        var chunks=new IsolatedGameTestArea(h,new BlockPos(detour?22016:21760,0,18176));
        var ground=h.absolutePos(new BlockPos(8,24,8)).offset(chunks.offset).below(22);
        if(detour){
            for(int x=0;x<=64;x+=16){
                chunks.include(ground.east(x).north(6));
                chunks.include(ground.east(x).south(6));
            }
            chunks.include(ground.east(55));
        }
        chunks.whenReady(h,()->soldierCommute(h,detour,chunks));
    }

    private static void soldierCommute(GameTestHelper h,boolean detour,IsolatedGameTestArea chunks){
        var level=h.getLevel();
        var home=center(h).offset(chunks.offset);
        buildElevatedHome(level,home,22);
        var inside=home.west(2).above();
        var ground=home.below(22);
        var post=ground.east(detour?55:8);
        if(detour){
            floor(level,ground.offset(-5,0,-6),ground.offset(62,0,6));
            for(var edge:BlockPos.betweenClosed(ground.offset(0,1,-3),ground.offset(8,1,3))){
                if(edge.getX()!=ground.getX()&&edge.getX()!=ground.getX()+8
                        &&Math.abs(edge.getZ()-ground.getZ())!=3)continue;
                level.setBlockAndUpdate(edge,Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(edge.above(),Blocks.STONE.defaultBlockState());
            }
            var door=Blocks.OAK_DOOR.defaultBlockState().setValue(net.minecraft.world.level.block.DoorBlock.FACING,
                net.minecraft.core.Direction.WEST);
            level.setBlockAndUpdate(ground.above(),door);
            level.setBlockAndUpdate(ground.above(2),door.setValue(net.minecraft.world.level.block.DoorBlock.HALF,
                net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        }
        var soldier=resident(level,inside,home);
        level.setBlockAndUpdate(post,WorkModule.PROFESSIONAL.get(Profession.SOLDIER).get().defaultBlockState());
        var station=((WorkBlockEntity)level.getBlockEntity(post)).station();
        var employer=WorkerActor.get(level,new GameProfile(UUID.randomUUID(),"SoldierLadder"));
        employer.setPos(Vec3.atBottomCenterOf(post.south().above()));
        soldier.setPos(employer.position());
        station.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,32));
        var hire=Employment.hire(employer,station,soldier.getUUID(),Profession.SOLDIER);
        check(hire.equals("ok"),"Soldier fixture: "+hire);
        station.military.putString("mode","GUARD");
        station.military.putBoolean("guard_order",true);
        soldier.setPos(Vec3.atBottomCenterOf(inside));
        soldier.setOnGround(true);
        soldier.setNoAi(false);
        var previous=new Vec3[]{soldier.position()};
        var usedExit=new boolean[1];
        h.onEachTick(()->{
            check(soldier.position().distanceToSqr(previous[0])<1,"Soldier teleported from the residence");
            previous[0]=soldier.position();
            usedExit[0]|=soldier.getBlockX()<ground.getX()&&soldier.getBlockY()==ground.getY()+1;
        });
        h.startSequence().thenWaitUntil(()->{
            check(soldier.distanceToSqr(Vec3.atBottomCenterOf(post.above()))<.35,
                "Guard at "+soldier.position()+" did not reach the post at "+post.above()
                    +" with route target "+soldier.getNavigation().getTargetPos());
            check(!detour||usedExit[0],"Guard never used the ground-floor exit opposite the post");
            check(br.com.kraftcity.military.Military.mode(station)==br.com.kraftcity.military.Military.Mode.GUARD,
                "Residential commute changed the military mode");
        }).thenExecute(()->{
            soldier.discard();
            chunks.release();
        }).thenSucceed();
    }

    private enum BuilderDestination { POST, JOB, BLOCKED_JOB }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=650,environment="residenciasaldeoes:batch/builder_vertical_commute")
    public static void builder_descends_from_a_residential_ladder_to_the_idle_post(GameTestHelper h){
        builderCommute(h,BuilderDestination.POST);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=700,environment="residenciasaldeoes:batch/builder_vertical_commute_active")
    public static void builder_descends_from_a_residential_ladder_to_an_active_job(GameTestHelper h){
        builderCommute(h,BuilderDestination.JOB);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=650,environment="residenciasaldeoes:batch/builder_vertical_commute_blocked")
    public static void builder_finishes_the_ladder_route_when_recruited_into_a_blocked_job(GameTestHelper h){
        builderCommute(h,BuilderDestination.BLOCKED_JOB);
    }

    private static void builderCommute(GameTestHelper h,BuilderDestination destination){
        // Existing jobs in the shared GameTest level can otherwise recruit this fixture.
        var area=new IsolatedGameTestArea(h,new BlockPos(21504+destination.ordinal()*128,0,17664));
        area.whenReady(h,()->builderCommute(h,destination,area));
    }

    private static void builderCommute(GameTestHelper h,BuilderDestination destination,IsolatedGameTestArea area){
        var level=h.getLevel();
        var home=center(h).offset(area.offset);
        buildElevatedHome(level,home,20);
        var inside=home.west(2).above();
        var shaft=home.east(4);
        var post=home.east(8).below(20);
        var worker=resident(level,inside,home);
        level.setBlockAndUpdate(post,WorkModule.BUILDER.get().defaultBlockState());
        var station=((WorkBlockEntity)level.getBlockEntity(post)).station();
        var employer=WorkerActor.get(level,new GameProfile(UUID.randomUUID(),"BuilderLadder"));
        employer.setPos(Vec3.atBottomCenterOf(post.south().above()));
        station.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,5));
        check(Employment.hire(employer,station,worker.getUUID(),Profession.BUILDER).equals("ok"),"Builder fixture");
        var construction=post.north(2).above();
        var data=BuilderData.get(level);
        if(destination==BuilderDestination.JOB)startTowerJob(level,data,worker,employer.getUUID(),construction,false);
        worker.setNoAi(false);
        var previous=new Vec3[]{worker.position()};
        var sawLadder=new boolean[1];
        float health=worker.getHealth();
        h.onEachTick(()->{
            var position=worker.position();
            check(position.distanceToSqr(previous[0])<1,"Builder teleported during the commute");
            if(destination==BuilderDestination.POST)
                check(data.assigned(worker.getUUID())==null,"An unrelated job recruited the idle builder fixture");
            if(destination==BuilderDestination.BLOCKED_JOB&&data.assigned(worker.getUUID())==null
                    &&ResidentialLadderRoute.active(worker))
                startTowerJob(level,data,worker,employer.getUUID(),construction,true);
            if(worker.blockPosition().getX()==shaft.getX()&&worker.blockPosition().getZ()==shaft.getZ()
                    &&position.y<home.getY()-3&&position.y>post.getY()+3){
                sawLadder[0]=true;
                float yaw=Direction.EAST.toYRot();
                check(Math.abs(net.minecraft.util.Mth.wrapDegrees(worker.getYHeadRot()-yaw))<1
                        &&Math.abs(net.minecraft.util.Mth.wrapDegrees(worker.yBodyRot-yaw))<1,
                        "Builder looked away from the west-facing ladder while descending");
            }
            previous[0]=position;
        });
        h.startSequence().thenWaitUntil(()->{
            boolean arrived=switch(destination){
                case POST->worker.distanceToSqr(Vec3.atBottomCenterOf(post.above()))<.0625;
                case JOB->level.getBlockState(construction).is(Blocks.BRICKS);
                case BLOCKED_JOB->data.assigned(worker.getUUID())!=null&&worker.getY()<=post.getY()+1.1
                    &&!ResidentialLadderRoute.active(worker)&&!level.getBlockState(worker.blockPosition()).is(Blocks.LADDER);
            };
            check(arrived,"Builder did not reach its destination: "+worker.position());
            check(sawLadder[0]&&worker.getHealth()==health,"Builder did not descend the ladder safely");
        }).thenExecute(()->{
            worker.discard();
            area.release();
        }).thenSucceed();
    }

    private static void startTowerJob(ServerLevel level,BuilderData data,Villager worker,UUID owner,
                                      BlockPos construction,boolean blocked){
        var blueprint=new Blueprint(UUID.randomUUID(),"Commute test",new BlockPos(1,1,1),
            List.of(new Blueprint.Cell(BlockPos.ZERO,Blocks.BRICKS.defaultBlockState())),"fixture:commute");
        data.library.put(blueprint.id,blueprint);
        var paper=new BuilderData.Paper(UUID.randomUUID(),blueprint.id,owner);
        paper.issued=true;
        paper.confirmed=true;
        paper.dimension=level.dimension();
        paper.origin=construction;
        data.papers.put(paper.id,paper);
        check(data.start(paper.id,false).equals("Obra iniciada."),"Construction fixture");
        data.jobs.get(paper.job).workers.put(worker.getUUID(),0);
        if(blocked){
            data.library.remove(blueprint.id);
        }else{
            data.personalStock(worker.getUUID()).setItem(0,new ItemStack(Items.BRICKS));
            data.charge=10;
        }
    }

    private static void buildElevatedHome(ServerLevel level,BlockPos home,int depth){
        floor(level,home.offset(-4,-depth,-4),home.offset(9,-depth,4));
        floor(level,home.offset(-4,0,-3),home.offset(3,0,3));
        for(int y=1-depth;y<=2;y++){
            var at=home.east(4).above(y);
            level.setBlockAndUpdate(at.east(),Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(at,Blocks.LADDER.defaultBlockState().setValue(
                net.minecraft.world.level.block.LadderBlock.FACING,net.minecraft.core.Direction.WEST));
        }
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=240,environment="residenciasaldeoes:batch/residential_ladder_facing")
    public static void residents_face_all_four_ladders_on_ascent_and_descent(GameTestHelper h){
        var level=h.getLevel();
        var home=center(h);
        floor(level,home.offset(-5,0,-5),home.offset(5,0,5));
        floor(level,home.offset(-5,-9,-5),home.offset(5,-9,5));
        var workers=new java.util.LinkedHashMap<Direction,Villager>();
        var observed=new java.util.HashSet<Direction>();
        for(var backing:Direction.Plane.HORIZONTAL){
            var shaft=home.relative(backing,4);
            for(int y=-8;y<=1;y++){
                var rung=shaft.above(y);
                level.setBlockAndUpdate(rung.relative(backing),Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(rung,Blocks.LADDER.defaultBlockState().setValue(
                    net.minecraft.world.level.block.LadderBlock.FACING,backing.getOpposite()));
            }
            var resident=resident(level,shaft.relative(backing.getOpposite()).above(),home);
            resident.setPos(Vec3.atBottomCenterOf(shaft.below(7)));
            resident.setNoAi(false);
            check(ResidentialLadderRoute.startDelivery(level,resident,shaft.relative(backing.getOpposite()).above(),1,pos->true),
                "Could not start the climb toward "+backing);
            workers.put(backing,resident);
        }
        h.onEachTick(()->workers.forEach((backing,resident)->{
            if(!ResidentialLadderRoute.active(resident))return;
            ResidentialLadderRoute.tick(level,resident,1);
            if(resident.getY()<=home.getY()-6||resident.getY()>=home.getY()-1)return;
            check(Math.abs(net.minecraft.util.Mth.wrapDegrees(resident.getYHeadRot()-backing.toYRot()))<1
                    &&Math.abs(net.minecraft.util.Mth.wrapDegrees(resident.yBodyRot-backing.toYRot()))<1,
                "Resident turned away from ladder facing "+backing.getOpposite());
            observed.add(backing);
        }));
        h.startSequence().thenWaitUntil(()->check(observed.size()==4&&workers.values().stream()
                .allMatch(resident->!ResidentialLadderRoute.active(resident)&&resident.getY()>home.getY()),
                "Waiting for four ascents")).thenExecute(()->{
            observed.clear();
            workers.forEach((backing,resident)->{
                ResidentialLadderRoute.takeOverForDelivery(resident);
                var bottom=home.relative(backing,3).below(8);
                check(ResidentialLadderRoute.startDelivery(level,resident,bottom,1,pos->true),
                    "Could not start the descent from the "+backing+" ladder");
            });
        }).thenWaitUntil(()->check(observed.size()==4&&workers.values().stream()
                .allMatch(resident->!ResidentialLadderRoute.active(resident)&&resident.getY()<home.getY()-7),
                "Waiting for four descents")).thenExecute(()->workers.values().forEach(Villager::discard)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=100, environment="residenciasaldeoes:batch/resident_workplace_professions")
    public static void resident_pathfinder_rejects_restricted_professions_and_admits_forestry(GameTestHelper h) {
        var level = h.getLevel();
        var post = center(h);
        floor(level, post.offset(-13,0,-13), post.offset(13,0,13));
        var start = post.west(9).above();
        var walker = resident(level, start, post.west(12));
        var target = post.east(2).above();
        var jobs = List.of(Profession.FARMER, Profession.BUTCHER, Profession.BEEKEEPER, Profession.SHEPHERD,
            Profession.WOLF_TRAINER, Profession.CONFECTIONER, Profession.GRILL_COOK, Profession.BAKER,
            Profession.BREEDER, Profession.FISHERMAN, Profession.LUMBERJACK, Profession.COLLECTOR);
        var sequence = h.startSequence();
        for (var job : jobs) {
            sequence.thenExecute(() -> {
                level.removeBlock(post.east(3).north(3),false);
                workplace(level, post, job);
            }).thenIdle(2).thenExecute(() -> {
                walker.setOnGround(true);
                Path path = walker.getNavigation().createPath(target, 0);
                boolean free = job == Profession.LUMBERJACK || job == Profession.COLLECTOR;
                check(free ? path != null && path.canReach() : path == null, "Wrong access rule for "+job);
            });
        }
        sequence.thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=300, environment="residenciasaldeoes:batch/resident_workplace_overlap_detour")
    public static void resident_walks_around_a_restriction_inside_an_open_workplace(GameTestHelper h) {
        var level = h.getLevel();
        var post = center(h);
        floor(level, post.offset(-12,0,-11), post.offset(12,0,11));
        var farmer = workplace(level, post, Profession.FARMER);
        workplace(level, post.south(2), Profession.LUMBERJACK);
        var butcher = workplace(level, post.south(6), Profession.BUTCHER);
        workplace(level, post.south(8), Profession.COLLECTOR);
        var start = post.west(6).above();
        var walker = resident(level, start, post.west(10));
        var destination = post.east(6).above();
        var farm = IndustrialWork.area(level, farmer);
        var pen = IndustrialWork.area(level, butcher);
        h.startSequence().thenIdle(3).thenExecute(() -> {
            walker.setOnGround(true);
            check(walker.getNavigation().createPath(post.south().above(), 0) == null, "Lumberjack overlap allowed entrance to farmer");
            check(walker.getNavigation().createPath(post.south(5).above(), 0) == null, "Collector overlap allowed entrance to butcher");
            var path = walker.getNavigation().createPath(destination, 0);
            check(path != null && path.canReach(), "The exterior route was lost");
            for (int i=0; i<path.getNodeCount(); i++) {
                var feet = path.getEntityPosAtNode(walker, i);
                check(!farm.contains(feet) && !pen.contains(feet), "The path entered an occupied volume");
            }
            walker.setNoAi(false);
            walker.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(destination, .85F, 0));
            check(walker.getNavigation().moveTo(path, .85), "Could not follow the detour");
        }).thenWaitUntil(() -> {
            check(!farm.contains(walker.position()) && !pen.contains(walker.position()), "The walking resident entered the overlap");
            check(walker.getX() >= destination.getX() - .75, "Waiting for a physical detour, position "+walker.position());
        }).thenExecute(() -> walker.setNoAi(true)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=155, environment="residenciasaldeoes:batch/resident_cancel_restricted_target")
    public static void changing_workplace_permissions_clears_the_route_without_repeated_entrance(GameTestHelper h) {
        var area = new IsolatedGameTestArea(h, new BlockPos(23040,0,18176));
        area.whenReady(h, () -> {
            var level = h.getLevel();
            var post = center(h).offset(area.offset);
            floor(level, post.offset(-10,0,-7), post.offset(10,0,7));
            var job = workplace(level, post, Profession.FARMER);
            job.active = false;
            var start = post.west(5).above();
            var walker = resident(level, start, post.west(8));
            var forbidden = post.east().above();
            var bounds = IndustrialWork.area(level, job);
            h.startSequence().thenIdle(3).thenExecute(() -> {
                // NeoForge can tick the loaded workstation between setup and this sequence step.
                job.active = false;
                walker.setNoAi(false);
                walker.setOnGround(true);
                var original = walker.getNavigation().createPath(forbidden, 0);
                check(original != null && original.canReach() && walker.getNavigation().moveTo(original, .8),
                    "Before activation, the path should be accepted: standing=" + walker.position()
                        + ", target=" + forbidden + ", path=" + original + ", active=" + job.active
                        + ", exclusions=" + ResidentWorkplaceRoutes.exclusions(level, walker)
                        + ", targetSupport=" + level.getBlockState(forbidden.below()));
                walker.getBrain().setMemory(MemoryModuleType.WALK_TARGET,new WalkTarget(forbidden,.8F,0));
                job.active = true;
            }).thenIdle(6).thenExecute(() -> check(walker.getBrain().getMemory(MemoryModuleType.WALK_TARGET)
                .filter(walk -> walk.getTarget().currentBlockPosition().equals(forbidden)).isEmpty(), "Resident kept the invalid destination"))
                .thenExecuteFor(75, () -> {
                    check(!bounds.contains(walker.position()), "Resident attempted to enter after activation");
                    check(walker.getNavigation().createPath(forbidden, 0) == null, "An invalid destination was accepted again");
                }).thenExecute(() -> {
                    walker.discard();
                    area.release();
                }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=110, environment="residenciasaldeoes:batch/resident_necessary_transit")
    public static void resident_can_cross_the_only_route_home_and_use_a_route_to_escape_fire(GameTestHelper h) {
        var level = h.getLevel();
        var post = center(h);
        floor(level, post.west(8), post.east(9));
        for (int y=1; y<=3; y++) {
            floor(level, post.west(8).north().above(y), post.east(9).north().above(y));
            floor(level, post.west(8).south().above(y), post.east(9).south().above(y));
        }
        var home = post.east(7);
        var walker = resident(level, post.west(6).above(), home);
        workplace(level, post, Profession.FARMER);
        h.startSequence().thenIdle(3).thenExecute(() -> {
            walker.setOnGround(true);
            var bedSide = home.above();
            check(walker.getNavigation().createPath(bedSide, 0) == null, "Idle resident crossed the restricted shortcut");
            walker.getPersistentData().putBoolean("residenciasaldeoes_home_return_active", true);
            var homePath = walker.getNavigation().createPath(bedSide, 0);
            check(homePath != null && homePath.canReach() && walker.getNavigation().moveTo(homePath,.8),
                "Necessary physical route home was rejected");
            walker.getNavigation().stop();
            walker.getPersistentData().remove("residenciasaldeoes_home_return_active");
            walker.igniteForSeconds(3);
            var escape = walker.getNavigation().createPath(post.east(4).above(),0);
            check(escape != null && escape.canReach(), "A fire escape was rejected");
            walker.clearFire();
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=180, environment="residenciasaldeoes:batch/resident_observation_one")
    public static void resident_observes_from_one_block_outside(GameTestHelper h) {
        var area = new IsolatedGameTestArea(h, new BlockPos(32768, 0, 24576));
        area.whenReady(h, () -> observation(h,1,false,area));
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=180, environment="residenciasaldeoes:batch/resident_observation_two")
    public static void resident_observes_from_two_blocks_outside(GameTestHelper h) { observation(h,2,false); }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=180, environment="residenciasaldeoes:batch/resident_observation_three")
    public static void resident_observes_from_three_blocks_outside(GameTestHelper h) { observation(h,3,false); }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=100, environment="residenciasaldeoes:batch/resident_observation_gate")
    public static void resident_skips_observation_when_only_a_gate_approach_is_available(GameTestHelper h) { observation(h,1,true); }

    private static void observation(GameTestHelper h, int distance, boolean gate) {
        observation(h,distance,gate,null);
    }

    private static void observation(GameTestHelper h, int distance, boolean gate, IsolatedGameTestArea isolated) {
        var level = h.getLevel();
        var post = center(h);
        if (isolated != null) post = post.offset(isolated.offset);
        floor(level,post.offset(-2,0,-2),post.offset(2,0,2));
        var job = workplace(level,post,Profession.FARMER);
        var lane = post.west(2+distance);
        floor(level,lane.south(gate?2:0),lane.south(5));
        var start = lane.south(4).above();
        var walker = resident(level,start,lane.south(6));
        if (gate) level.setBlockAndUpdate(lane.south().above(),Blocks.OAK_FENCE_GATE.defaultBlockState());
        var bounds = IndustrialWork.area(level,job);
        var sequence = h.startSequence().thenIdle(2).thenExecute(() -> {
            walker.setNoAi(false);
            walker.setOnGround(true);
            walker.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            walker.tickCount = 20;
            ResidentWorkplaceRoutes.tick(level,walker);
            check(ResidentWorkplaceRoutes.ownsNavigation(walker) != gate,
                gate?"Gate approach was selected":"The safe observation point was missed");
            if (!gate) {
                var destination = walker.getNavigation().getTargetPos();
                check(destination != null && destination.getX() == lane.getX()
                    && (int) bounds.minX-destination.getX() == distance, "Incorrect distance from the boundary");
            }
        });
        if (!gate) sequence.thenWaitUntil(() -> {
            check(!bounds.contains(walker.position()), "Observer entered the area");
            check(walker.getZ() <= lane.getZ()+3.3 && walker.getNavigation().isDone()
                && ResidentWorkplaceRoutes.ownsNavigation(walker), "Waiting for the observer to arrive and stop");
        });
        sequence.thenExecute(() -> {
            walker.setNoAi(true);
            if (isolated != null) isolated.release();
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=310, environment="residenciasaldeoes:batch/parity_short_ladder")
    public static void parity_short_ladder_below_the_landing_is_walkable_both_ways(GameTestHelper h) {
        var level = h.getLevel();
        var home = center(h);
        floor(level, home.offset(-3, -3, -3), home.offset(6, -3, 3));
        floor(level, home.offset(-3, 0, -3), home.offset(2, 0, 3));
        var shaft = home.east(3);
        for (int y = -2; y <= 0; y++) {
            var rung = shaft.above(y);
            level.setBlockAndUpdate(rung.east(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(rung, Blocks.LADDER.defaultBlockState().setValue(
                    net.minecraft.world.level.block.LadderBlock.FACING, Direction.WEST));
        }
        var lower = shaft.north().below(2);
        var upper = home.east().above();
        var worker = resident(level, lower, home);
        worker.setNoAi(false);
        var last = new Vec3[]{worker.position()};
        var rungs = new int[1];
        var climbing = new boolean[]{true};
        h.onEachTick(() -> {
            check(last[0].distanceToSqr(worker.position()) < 1, "Ladder route skipped physical movement");
            last[0] = worker.position();
            if (level.getBlockState(worker.blockPosition()).is(Blocks.LADDER))
                rungs[0] |= climbing[0] ? 1 : 2;
            ResidentialLadderRoute.tick(level, worker, 1);
        });
        check(ResidentialLadderRoute.startDelivery(level, worker, upper, 1, pos -> true),
                "The three rungs below the upper landing did not provide a route up");
        h.startSequence().thenWaitUntil(() -> check(!ResidentialLadderRoute.active(worker)
                && worker.getY() > home.getY() && rungs[0] == 1, "Resident did not step onto the upper platform: "+worker.position()))
                .thenExecute(() -> {
                    climbing[0] = false;
                    ResidentialLadderRoute.takeOverForDelivery(worker);
                    check(ResidentialLadderRoute.startDelivery(level, worker, lower, 1, pos -> true),
                            "No route down the three rungs");
                }).thenWaitUntil(() -> check(!ResidentialLadderRoute.active(worker) && rungs[0] == 3
                        && worker.getY() < home.getY() - 1 && worker.getHealth() == worker.getMaxHealth(),
                        "Resident did not safely step off the lower rung: "+worker.position()))
                .thenExecute(worker::discard).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=600, environment="residenciasaldeoes:batch/parity_dusk_obstructions")
    public static void parity_dusk_commute_jumps_and_replans_around_a_new_wall(GameTestHelper h) {
        var level = h.getLevel();
        var home = center(h);
        floor(level, home.offset(-15, 0, -4), home.offset(5, 0, 4));
        var start = home.west(13).above();
        var worker = resident(level, start, home);
        var work = home.west(13).south(2);
        level.setBlockAndUpdate(work, WorkModule.PROFESSIONAL.get(Profession.FARMER).get().defaultBlockState());
        hireAt(level, ((WorkBlockEntity) level.getBlockEntity(work)).station(), worker, Profession.FARMER);
        for (int x = -15; x <= -8; x++) {
            for (int y = 1; y <= 2; y++) {
                level.setBlockAndUpdate(home.offset(x, y, -1), Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(home.offset(x, y, 1), Blocks.STONE.defaultBlockState());
            }
        }
        var step = home.west(10).above();
        level.setBlockAndUpdate(step, Blocks.STONE.defaultBlockState());
        var bed = home.east(2).above();
        placeBed(level, bed);
        var previous = new Vec3[]{worker.position()};
        var jumped = new boolean[1];
        var detoured = new boolean[1];
        h.onEachTick(() -> {
            if (worker.isSleeping()) return;
            check(previous[0].distanceToSqr(worker.position()) < 1, "The home route skipped physical movement");
            previous[0] = worker.position();
            if (worker.getBlockX() == step.getX() && worker.getY() >= step.getY() + .9) jumped[0] = true;
            if (worker.getBlockX() >= home.getX() - 7 && worker.getBlockZ() == home.getZ() + 2) detoured[0] = true;
        });
        ForgeFixtures.setDayTime(level, 12_950);
        worker.setNoAi(false);
        h.startSequence().thenWaitUntil(() -> check(jumped[0], "The resident has not jumped over the one-block step"))
                .thenExecute(() -> {
                    for (int z = -4; z <= 1; z++)for (int y = 1; y <= 3; y++)
                        level.setBlockAndUpdate(home.offset(-6, y, z), Blocks.STONE.defaultBlockState());
                }).thenWaitUntil(() -> check(detoured[0] && worker.isSleeping()
                        && worker.getSleepingPos().filter(bed::equals).isPresent(),
                        "The resident did not lose the stale path, detour and reach its bed: "+worker.position()))
                .thenExecute(worker::discard).thenSucceed();
    }
}
