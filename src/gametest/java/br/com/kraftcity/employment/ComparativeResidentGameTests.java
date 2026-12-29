package br.com.kraftcity.employment;

import br.com.kraftcity.test.ForgeFixtures;
import br.com.kraftcity.test.GameTest;
import br.com.kraftcity.test.IsolatedGameTestArea;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.data.ResidenceData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class ComparativeResidentGameTests {
    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/door_after_saved_waypoint", maxTicks=210)
    public static void resident_reopens_its_occupied_threshold_after_route_restarts(GameTestHelper helper) {
        var level = helper.getLevel();
        ForgeFixtures.setDayTime(level, 1000);
        var home = new BlockPos(11, 1, 2);
        helper.setBlock(home, ResidenciasDosAldeoes.ANCHOR.get());
        for (int x = 3; x <= 11; x++) for (int z = 5; z <= 9; z++)
            helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        var door = helper.absolutePos(new BlockPos(7, 2, 7));
        setDoor(level, door, Direction.WEST);
        var resident = helper.spawn(EntityType.VILLAGER, new BlockPos(7, 2, 7));
        resident.setAge(0);
        helper.assertTrue(ResidenceData.get(level).link(level, helper.absolutePos(home), resident).equals("ok"), "Resident not linked");
        resident.getBrain().removeAllBehaviors();
        var goal = door.east(2);
        var sawOpening = new boolean[1];
        helper.onEachTick(() -> sawOpening[0] |= level.getBlockState(door).getValue(DoorBlock.OPEN));
        helper.startSequence().thenIdle(3).thenExecute(() -> {
            resident.setPos(door.getX() + .51, door.getY(), door.getZ() + .5);
            resident.setOnGround(true);
            // This is the saved-world failure: the first usable waypoint is
            // across the closed leaf, with the villager still in the door cell.
            var route = new net.minecraft.world.level.pathfinder.Path(java.util.List.of(
                new net.minecraft.world.level.pathfinder.Node(goal.getX(), goal.getY(), goal.getZ())), goal, true);
            helper.assertTrue(resident.getNavigation().moveTo(route, .8), "Could not start the recovered route");
        }).thenWaitUntil(() -> helper.assertTrue(sawOpening[0] && resident.getX() > door.getX() + 1.5,
            "Resident still blocked by the door behind its next waypoint: " + resident.position()))
          .thenWaitUntil(() -> helper.assertTrue(!level.getBlockState(door).getValue(DoorBlock.OPEN),
            "Door did not close after the resident cleared the access"))
          .thenExecute(resident::discard).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/three_residents_night_entrance", maxTicks=370)
    public static void three_unemployed_residents_share_one_closed_entrance_at_night(GameTestHelper helper) {
        var level = helper.getLevel();
        var home = new BlockPos(8, 1, 10);
        helper.setBlock(home, ResidenciasDosAldeoes.ANCHOR.get());
        ((br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity) level.getBlockEntity(helper.absolutePos(home))).setDimensions(9, 5);
        for (int x = 3; x <= 12; x++) for (int z = 2; z <= 13; z++) {
            if (!new BlockPos(x, 1, z).equals(home)) helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
            if (z <= 5 && (x == 7 || x == 9) || z == 5 && x != 8) {
                helper.setBlock(new BlockPos(x, 2, z), Blocks.STONE);
                helper.setBlock(new BlockPos(x, 3, z), Blocks.STONE);
            }
        }
        var entrance = helper.absolutePos(new BlockPos(8, 2, 5));
        setDoor(level, entrance, Direction.SOUTH);
        var residents = new java.util.ArrayList<Villager>();
        for (int i = 0; i < 3; i++) {
            var villager = helper.spawn(EntityType.VILLAGER, new BlockPos(8, 2, 2 + i));
            villager.setAge(0);
            helper.assertTrue(ResidenceData.get(level).link(level, helper.absolutePos(home), villager).equals("ok"),
                "Night resident not linked");
            residents.add(villager);
            var bed = helper.absolutePos(new BlockPos(6 + 2 * i, 2, 11));
            var head = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH);
            level.setBlockAndUpdate(bed.north(), head);
            level.setBlockAndUpdate(bed, head.setValue(BedBlock.PART, BedPart.HEAD));
        }
        ForgeFixtures.setDayTime(level, 14500);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(
            residents.stream().allMatch(v -> v.getZ() > entrance.getZ() + 1 && v.isSleeping()),
            "Three residents did not make it from the queue to their own beds: " + residents.stream().map(Villager::position).toList()))
            .thenWaitUntil(() -> helper.assertTrue(!level.getBlockState(entrance).getValue(DoorBlock.OPEN),
                "The entrance stayed open after all residents crossed"))
            .thenExecute(() -> residents.forEach(Villager::discard)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/opposed_residents_one_block_stair", maxTicks=400)
    public static void residents_pass_in_opposite_directions_on_one_block_stairs(GameTestHelper helper) {
        var level = helper.getLevel();
        var home = new BlockPos(7, 2, 4);
        helper.setBlock(home, ResidenciasDosAldeoes.ANCHOR.get());
        ((br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity) level.getBlockEntity(helper.absolutePos(home))).setDimensions(9, 5);
        for (int x = 2; x <= 12; x++) {
            int y = x <= 6 ? 1 : 2;
            helper.setBlock(new BlockPos(x, y, 7), Blocks.STONE);
            for (int z : new int[]{6, 8}) for (int wy = y; wy <= y + 3; wy++)
                helper.setBlock(new BlockPos(x, wy, z), Blocks.STONE);
        }
        level.setBlockAndUpdate(helper.absolutePos(new BlockPos(7, 2, 7)), Blocks.STONE_STAIRS.defaultBlockState()
            .setValue(net.minecraft.world.level.block.StairBlock.FACING, Direction.EAST));
        var eastbound = helper.spawn(EntityType.VILLAGER, new BlockPos(4, 2, 7));
        var westbound = helper.spawn(EntityType.VILLAGER, new BlockPos(10, 3, 7));
        for (var resident : java.util.List.of(eastbound, westbound)) {
            resident.setAge(0);
            helper.assertTrue(ResidenceData.get(level).link(level, helper.absolutePos(home), resident).equals("ok"), "Stair walker not linked");
            resident.getBrain().removeAllBehaviors();
        }
        var eastGoal = helper.absolutePos(new BlockPos(11, 3, 7));
        var westGoal = helper.absolutePos(new BlockPos(3, 2, 7));
        helper.startSequence().thenIdle(3).thenExecute(() -> {
            helper.assertTrue(eastbound.getNavigation().moveTo(eastGoal.getX() + .5, eastGoal.getY(), eastGoal.getZ() + .5, .8),
                "Ascending route unavailable");
            helper.assertTrue(westbound.getNavigation().moveTo(westGoal.getX() + .5, westGoal.getY(), westGoal.getZ() + .5, .8),
                "Descending route unavailable");
        }).thenWaitUntil(() -> helper.assertTrue(eastbound.blockPosition().distSqr(eastGoal) <= 1
                && westbound.blockPosition().distSqr(westGoal) <= 1,
                "Opposite stair traffic did not finish: " + eastbound.position() + ", " + westbound.position()))
          .thenExecute(() -> { eastbound.discard(); westbound.discard(); }).thenSucceed();
    }

    private static void setDoor(net.minecraft.server.level.ServerLevel level, BlockPos door, Direction facing) {
        var closed = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, facing);
        level.setBlockAndUpdate(door, closed);
        level.setBlockAndUpdate(door.above(), closed.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/slime_close_flight", maxTicks=260)
    public static void resident_flees_only_when_slime_reaches_three_blocks(GameTestHelper helper) {
        var level=helper.getLevel();
        var home=new BlockPos(7,2,7);
        for(int x=1;x<=13;x++)for(int z=1;z<=13;z++)helper.setBlock(new BlockPos(x,1,z),Blocks.STONE);
        helper.setBlock(home,ResidenciasDosAldeoes.ANCHOR.get());
        var villager=helper.spawn(EntityType.VILLAGER,new BlockPos(7,2,8));
        villager.setAge(0);
        var data=ResidenceData.get(level);
        helper.assertTrue(data.link(level,helper.absolutePos(home),villager).equals("ok"),"Resident link failed");
        villager.getBrain().removeAllBehaviors();
        var movement=villager.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        double normalSpeed=movement.getBaseValue();
        movement.setBaseValue(0);
        var slime=helper.spawn(EntityType.SLIME,new BlockPos(10,2,8));
        slime.setSize(2,true);
        slime.setNoAi(true);
        slime.setTarget(villager);
        var phase=new int[1];
        var origin=new Vec3[1];
        helper.onEachTick(()->{
            if(phase[0]==2)return;
            // Keep the boundary exact across entity ticks. Restore the resident's
            // movement before checking that the real escape route moves it to safety.
            villager.setDeltaMovement(Vec3.ZERO);
            var position=villager.position();
            slime.setPos(position.x+(phase[0]==0?3.05D:3.0D),position.y,position.z);
            slime.setDeltaMovement(Vec3.ZERO);
            if(phase[0]==0)helper.assertTrue(!Employment.fleeing(villager),"A slime beyond three blocks triggered flight");
        });
        helper.startSequence().thenIdle(35).thenExecute(()->{
            origin[0]=villager.position();
            slime.setTarget(null);
            phase[0]=1;
        }).thenWaitUntil(()->helper.assertTrue(Employment.fleeing(villager),"Resident ignored a visible slime at exactly three blocks"))
            .thenExecute(()->{
                phase[0]=2;
                movement.setBaseValue(normalSpeed);
            })
            .thenWaitUntil(()->helper.assertTrue(villager.position().distanceToSqr(origin[0])>.64
                        &&villager.distanceToSqr(slime)>9,"The resident did not actually move away"))
            .thenExecute(slime::discard).thenWaitUntil(()->helper.assertTrue(!Employment.fleeing(villager),"Flight remained active after danger left"))
            .thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/emergency_archer_evasion",maxTicks=380)
    public static void resident_detours_from_skeleton_shots_then_reaches_refuge(GameTestHelper helper) {
        var level=helper.getLevel();
        ForgeFixtures.setDayTime(level,1000);
        var home=new BlockPos(12,1,7);
        for(int x=1;x<=15;x++)for(int z=3;z<=11;z++)helper.setBlock(new BlockPos(x,1,z),Blocks.STONE);
        helper.setBlock(home,ResidenciasDosAldeoes.ANCHOR.get());
        var anchor=helper.absolutePos(home);
        ((br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)level.getBlockEntity(anchor)).setDimensions(5,5);
        for(int x=10;x<=14;x++)for(int z=5;z<=9;z++){
            if(x==10||x==14||z==5||z==9)
                for(int y=2;y<=3;y++)helper.setBlock(new BlockPos(x,y,z),Blocks.STONE);
            helper.setBlock(new BlockPos(x,4,z),Blocks.STONE);
        }
        var door=helper.absolutePos(new BlockPos(10,2,7));
        setDoor(level,door,Direction.WEST);
        var resident=helper.spawn(EntityType.VILLAGER,new BlockPos(4,2,7));
        resident.getBrain().removeAllBehaviors();
        resident.setAge(0);
        var data=ResidenceData.get(level);
        helper.assertTrue(data.link(level,anchor,resident).equals("ok"),"Resident not linked");
        var skeleton=helper.spawn(EntityType.SKELETON,new BlockPos(1,2,7));
        skeleton.setNoAi(true);
        skeleton.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,new net.minecraft.world.item.ItemStack(
                net.minecraft.world.item.Items.BOW));
        skeleton.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD,new net.minecraft.world.item.ItemStack(
                net.minecraft.world.item.Items.IRON_HELMET));
        skeleton.setTarget(resident);
        var detour=new boolean[1];
        var launched=new boolean[1];
        var street=door.getZ()+.5;
        helper.onEachTick(() -> {
            if (resident.getX()<door.getX() && Employment.fleeing(resident) && Math.abs(resident.getZ()-street)>.55)
                detour[0]=true;
            if (!launched[0] && Employment.fleeing(resident)) {
                skeleton.performRangedAttack(resident,1f);
                launched[0]=true;
            }
        });
        helper.startSequence().thenWaitUntil(()->helper.assertTrue(launched[0] && resident.getX()>door.getX()+1 && resident.isAlive(),
                "Resident did not reach shelter under fire: "+resident.position()))
            .thenExecute(()->helper.assertTrue(detour[0],"Resident never sidestepped on the open street"))
            .thenWaitUntil(()->helper.assertTrue(!level.getBlockState(door).getValue(DoorBlock.OPEN),
                "Refuge door remained open after crossing"))
            .thenExecute(()->{skeleton.discard();resident.discard();}).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/emergency_foreign_refuge",maxTicks=420)
    public static void resident_uses_another_home_when_zombies_block_its_own(GameTestHelper helper) {
        var level=helper.getLevel();
        ForgeFixtures.setDayTime(level, 1000);
        var own=new BlockPos(3,1,6);
        var guest=new BlockPos(10,1,7);
        for(int x=1;x<=13;x++)for(int z=2;z<=10;z++)helper.setBlock(new BlockPos(x,1,z),Blocks.STONE);
        for(var anchor:java.util.List.of(own,guest)){
            helper.setBlock(anchor,ResidenciasDosAldeoes.ANCHOR.get());
            ((br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)level.getBlockEntity(helper.absolutePos(anchor))).setDimensions(5,5);
        }
        for(int x=8;x<=12;x++)for(int z=5;z<=9;z++){
            if(x==8||x==12||z==5||z==9)
                for(int y=2;y<=3;y++)helper.setBlock(new BlockPos(x,y,z),Blocks.STONE);
            helper.setBlock(new BlockPos(x,4,z),Blocks.STONE);
        }
        var door=helper.absolutePos(new BlockPos(8,2,7));
        setDoor(level,door,Direction.WEST);
        var resident=helper.spawn(EntityType.VILLAGER,new BlockPos(6,2,7));
        resident.setAge(0);
        var data=ResidenceData.get(level);
        var origin=helper.absolutePos(own);
        helper.assertTrue(data.link(level,origin,resident).equals("ok"),"Resident not linked");
        resident.getBrain().removeAllBehaviors();
        var first=helper.spawn(EntityType.ZOMBIE,new BlockPos(4,2,6));
        var second=helper.spawn(EntityType.ZOMBIE,new BlockPos(4,2,8));
        for(var mob:java.util.List.of(first,second)){
            mob.setNoAi(true);
            mob.setTarget(resident);
        }
        var refuge=data.home(level.dimension(),helper.absolutePos(guest));
        helper.startSequence().thenWaitUntil(()->helper.assertTrue(Employment.fleeing(resident)
                    &&refuge.contains(resident.blockPosition())&&resident.getX()>door.getX()+1,
                    "Resident did not reach the safe foreign house: "+resident.position()))
              .thenWaitUntil(()->helper.assertTrue(!level.getBlockState(door).getValue(DoorBlock.OPEN),
                    "Emergency entry door remained open"))
              .thenIdle(16).thenExecute(()-> {
                  helper.assertTrue(refuge.contains(resident.blockPosition())&&data.owner(resident.getUUID()).pos.equals(origin),
                      "Resident left the refuge or changed housing while threatened");
                  first.discard();second.discard();
              }).thenWaitUntil(()->helper.assertTrue(!Employment.fleeing(resident),"Danger state persisted without enemies"))
              .thenExecute(resident::discard).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/crowded_shared_passage", maxTicks=420)
    public static void residents_pass_head_on_through_shared_passage(GameTestHelper helper) {
        var level=helper.getLevel();
        for(int x=2;x<=12;x++)for(int z=5;z<=9;z++){
            helper.setBlock(new BlockPos(x,1,z),Blocks.STONE);
            boolean wall=(z!=7 && (x>=4&&x<=10) && !(z==8&&x==7));
            if(wall)for(int y=2;y<=3;y++)helper.setBlock(new BlockPos(x,y,z),Blocks.STONE);
        }
        var home=new BlockPos(7,2,5);
        helper.setBlock(home,ResidenciasDosAldeoes.ANCHOR.get());
        var anchor=(br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)level.getBlockEntity(helper.absolutePos(home));
        anchor.setDimensions(9,5);
        var eastbound=helper.spawn(EntityType.VILLAGER,new BlockPos(5,2,7));
        var westbound=helper.spawn(EntityType.VILLAGER,new BlockPos(9,2,7));
        var data=ResidenceData.get(level);
        for(var villager:new Villager[]{eastbound,westbound}){
            villager.setAge(0);
            helper.assertTrue(data.link(level,helper.absolutePos(home),villager).equals("ok"),"Could not link the corridor resident");
            villager.getBrain().removeAllBehaviors();
        }
        var eastGoal=helper.absolutePos(new BlockPos(11,2,7));
        var westGoal=helper.absolutePos(new BlockPos(3,2,7));
        helper.startSequence().thenIdle(3).thenExecute(()->{
            helper.assertTrue(eastbound.getNavigation().moveTo(eastGoal.getX()+.5,eastGoal.getY(),eastGoal.getZ()+.5,.9),"East route unavailable");
            helper.assertTrue(westbound.getNavigation().moveTo(westGoal.getX()+.5,westGoal.getY(),westGoal.getZ()+.5,.9),"West route unavailable");
        }).thenWaitUntil(()->helper.assertTrue(eastbound.blockPosition().distSqr(eastGoal)<=1
                &&westbound.blockPosition().distSqr(westGoal)<=1,
                "Residents did not finish both routes: "+eastbound.position()+" and "+westbound.position()))
            .thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/resident_detour_around_occupied_lane", maxTicks=360)
    public static void resident_takes_side_route_around_occupied_lane(GameTestHelper helper) {
        var level=helper.getLevel();
        // Use a daytime commute independently of the preceding residential batch.
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
        level.setWeatherParameters(10000, 0, false, false);
        for(int x=3;x<=11;x++)for(int z=5;z<=9;z++){
            helper.setBlock(new BlockPos(x,1,z),Blocks.STONE);
            if(z<=6||z==9||z==8&&(x<6||x>8))
                for(int y=2;y<=3;y++)helper.setBlock(new BlockPos(x,y,z),Blocks.STONE);
        }
        var home=new BlockPos(7,2,5);
        helper.setBlock(home,ResidenciasDosAldeoes.ANCHOR.get());
        ((br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)level.getBlockEntity(helper.absolutePos(home))).setDimensions(9,5);
        var walker=helper.spawn(EntityType.VILLAGER,new BlockPos(5,2,7));
        var occupant=helper.spawn(EntityType.VILLAGER,new BlockPos(7,2,7));
        for(var villager:new Villager[]{walker,occupant}){
            villager.setAge(0);
            helper.assertTrue(ResidenceData.get(level).link(level,helper.absolutePos(home),villager).equals("ok"),"Could not link lane test resident");
            villager.getBrain().removeAllBehaviors();
        }
        var waitingAt=occupant.position();
        var routeTaken=new boolean[1];
        var goal=helper.absolutePos(new BlockPos(10,2,7));
        int side=helper.absolutePos(new BlockPos(7,2,8)).getZ();
        helper.onEachTick(()->{
            if(walker.getBlockZ()==side)routeTaken[0]=true;
            // Keep this resident waiting at the normal obstacle. The walking resident
            // keeps both entity and block collisions and must find its own way.
            occupant.setDeltaMovement(Vec3.ZERO);
        });
        helper.startSequence().thenIdle(3).thenExecute(()->{
            helper.assertTrue(walker.getNavigation().moveTo(goal.getX()+.5,goal.getY(),goal.getZ()+.5,.85),"Initial route unavailable");
        }).thenWaitUntil(()->helper.assertTrue(routeTaken[0]&&walker.blockPosition().distSqr(goal)<=1
                &&occupant.position().distanceToSqr(waitingAt)<1,
                "Approaching resident failed to take the available side passage: "+walker.position()))
            .thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/door_opened_during_natural_sleep", maxTicks=850)
    public static void resident_handles_twilight_door_and_player_reopening_after_sleep(GameTestHelper helper) {
        var area=new IsolatedGameTestArea(helper,BlockPos.ZERO);
        area.whenReady(helper,()->{
            var level=helper.getLevel();
            var home=new BlockPos(7,1,7);
            for(int x=3;x<=11;x++)for(int z=3;z<=11;z++){
                helper.setBlock(new BlockPos(x,1,z),Blocks.STONE);
                if(x==3||x==11||z==3||z==11)for(int y=2;y<=3;y++)
                    helper.setBlock(new BlockPos(x,y,z),Blocks.STONE);
            }
            helper.setBlock(home,ResidenciasDosAldeoes.ANCHOR.get());
            var anchor=(br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)level.getBlockEntity(helper.absolutePos(home));
            anchor.setDimensions(9,5);
            var localBed=new BlockPos(7,2,9);
            var head=Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING,Direction.SOUTH).setValue(BedBlock.PART,BedPart.HEAD);
            level.setBlockAndUpdate(helper.absolutePos(localBed.north()),head.setValue(BedBlock.PART,BedPart.FOOT));
            level.setBlockAndUpdate(helper.absolutePos(localBed),head);
            var door=helper.absolutePos(new BlockPos(7,2,3));
            var initial=Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING,Direction.NORTH).setValue(DoorBlock.OPEN,true);
            level.setBlockAndUpdate(door,initial);
            level.setBlockAndUpdate(door.above(),initial.setValue(DoorBlock.HALF,DoubleBlockHalf.UPPER));
            var villager=helper.spawn(EntityType.VILLAGER,new BlockPos(8,2,8));
            villager.setAge(0);
            var data=ResidenceData.get(level);
            helper.assertTrue(data.link(level,helper.absolutePos(home),villager).equals("ok"),"Resident link failed");
            ForgeFixtures.setDayTime(level,12990);
            var bed=helper.absolutePos(localBed);
            var woke=new boolean[1];
            var approached=new boolean[1];
            var reopened=new boolean[1];
            helper.onEachTick(()->{
                if(!reopened[0]||villager.isSleeping())return;
                woke[0]=true;
                if(villager.distanceToSqr(Vec3.atCenterOf(door))<=4)approached[0]=true;
            });
            helper.startSequence().thenWaitUntil(()->{
                helper.assertTrue(!level.getBlockState(door).getValue(DoorBlock.OPEN),"Dusk did not close the previously open door");
                helper.assertTrue(villager.isSleeping()&&villager.getSleepingPos().filter(bed::equals).isPresent(),
                    "No natural sleep after the dusk door trip: pos="+villager.position()+" bed="+bed
                        +" sleep="+villager.getSleepingPos()+" claim="+data.bedClaim(villager.getUUID())
                        +" tag="+villager.getPersistentData()+" time="+level.getDayTime());
            }).thenIdle(15).thenExecute(()->{
                var player=br.com.kraftcity.compat.WorkerActor.get(level, new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "DoorTester"));
                player.setPos(Vec3.atBottomCenterOf(door.south()));
                var hit=new BlockHitResult(Vec3.atCenterOf(door),Direction.SOUTH,door,false);
                ForgeFixtures.useBlock(level.getBlockState(door),level,door,player,InteractionHand.MAIN_HAND,hit);
                helper.assertTrue(level.getBlockState(door).getValue(DoorBlock.OPEN),"The player's actual use did not open the wooden door");
                reopened[0]=true;
            }).thenWaitUntil(()->helper.assertTrue(woke[0]&&approached[0]
                    &&!level.getBlockState(door).getValue(DoorBlock.OPEN)
                    &&villager.isSleeping()&&villager.getSleepingPos().filter(bed::equals).isPresent(),
                    "Player opening failed to cause a physical trip back to the same bed"))
                .thenExecute(area::release).thenSucceed();
        });
    }
    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/door_closer_fallback", maxTicks=900)
    public static void resident_reassigns_night_door_when_initial_closer_is_blocked(GameTestHelper helper) {
        var area=new IsolatedGameTestArea(helper,BlockPos.ZERO);
        area.whenReady(helper,()->{
            var level=helper.getLevel();
            for(int x=2;x<=12;x++)for(int z=2;z<=12;z++)helper.setBlock(new BlockPos(x,1,z),Blocks.STONE);
            var home=new BlockPos(7,1,7);
            helper.setBlock(home,ResidenciasDosAldeoes.ANCHOR.get());
            ((br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)level.getBlockEntity(helper.absolutePos(home))).setDimensions(11,5);
            var trappedAt=new BlockPos(5,2,8);
            for(var direction:Direction.Plane.HORIZONTAL)for(int y=0;y<=2;y++)
                helper.setBlock(trappedAt.relative(direction).above(y),Blocks.STONE);
            helper.setBlock(trappedAt.above(2),Blocks.STONE);
            var trapped=helper.spawn(EntityType.VILLAGER,trappedAt);
            var available=helper.spawn(EntityType.VILLAGER,new BlockPos(9,2,8));
            var data=ResidenceData.get(level);
            for(var villager:new Villager[]{trapped,available}){
                villager.setAge(0);
                helper.assertTrue(data.link(level,helper.absolutePos(home),villager).equals("ok"),"Could not link door responder");
            }
            var door=helper.absolutePos(new BlockPos(9,2,3));
            var closed=Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING,Direction.NORTH);
            level.setBlockAndUpdate(door,closed);
            level.setBlockAndUpdate(door.above(),closed.setValue(DoorBlock.HALF,DoubleBlockHalf.UPPER));
            ForgeFixtures.setDayTime(level,12990);
            var opened=new boolean[1];
            var initialAttempt=new boolean[1];
            var alternateApproached=new boolean[1];
            var task="residenciasaldeoes_night_door_task";
            helper.onEachTick(()->{
                if(!opened[0])return;
                initialAttempt[0]|=trapped.getPersistentData().contains(task);
                alternateApproached[0]|=available.getPersistentData().contains(task)&&available.distanceToSqr(Vec3.atCenterOf(door))<=4;
            });
            helper.startSequence().thenIdle(30).thenExecute(()->{
                ((DoorBlock)closed.getBlock()).setOpen(null,level,level.getBlockState(door),door,true);
                helper.assertTrue(level.getBlockState(door).getValue(DoorBlock.OPEN),"Fixture did not open the door");
                opened[0]=true;
            }).thenWaitUntil(()->helper.assertTrue(initialAttempt[0]&&alternateApproached[0]
                    &&!level.getBlockState(door).getValue(DoorBlock.OPEN),
                    "The unreachable first assignee prevented another resident from closing the door"))
                .thenExecute(area::release).thenSucceed();
        });
    }

}
