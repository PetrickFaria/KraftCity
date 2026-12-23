package br.com.kraftcity.industry;

import br.com.kraftcity.compat.WorkerActor;
import static br.com.kraftcity.industry.MinerGameTests.check;

import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.WorkBlockEntity;
import br.com.kraftcity.employment.WorkModule;
import br.com.kraftcity.test.IsolatedGameTestArea;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.ResidentialMeals;
import br.com.residenciasaldeoes.block.IronPlateBlock;
import br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity;
import br.com.residenciasaldeoes.data.ResidenceData;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraftforge.gametest.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraftforge.gametest.GameTestNamespace;
import net.minecraftforge.gametest.GameTestDontPrefix;

@GameTestNamespace("residenciasaldeoes")
@GameTestDontPrefix
public final class MinerContinuityGameTests {
    private record Mine(ServerLevel level,BlockPos post,BlockPos origin,EmploymentData.Station station,Villager worker,WorkerActor boss) {}

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/kc178_miner_vanilla_rate",maxTicks=200)
    public static void miner_uses_vanilla_hardness_and_counts_exactly_one_completed_block(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(47104,0,49152));
        var post=h.absolutePos(new BlockPos(4,5,4)).offset(area.offset);
        area.whenReady(h,()->{
            var mine=setup(h,area,post,10);
            var reference=mine.boss;
            reference.setOnGround(true);
            var tools=java.util.List.of(Items.WOODEN_PICKAXE,Items.STONE_PICKAXE,Items.IRON_PICKAXE,Items.GOLDEN_PICKAXE,
                IndustrialTools.PICKAXE.get(),Items.DIAMOND_PICKAXE,Items.NETHERITE_PICKAXE);
            var blocks=java.util.List.of(Blocks.STONE,Blocks.DEEPSLATE,Blocks.COAL_ORE,Blocks.IRON_ORE,
                Blocks.GOLD_ORE,Blocks.DIAMOND_ORE,Blocks.OBSIDIAN);
            for(var item:tools){
                reference.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(item));
                for(var block:blocks){
                    var state=block.defaultBlockState();
                    int playerTicks=(int)Math.ceil(1.0F/state.getDestroyProgress(reference,mine.level,mine.origin));
                    check(MinerWork.miningTicks(state,reference,mine.origin)==(3*playerTicks+1)/2,
                        "Wrong vanilla-derived duration for "+item+" and "+block);
                }
            }
            var target=post.east(4).above(2);
            mine.level.setBlockAndUpdate(target,Blocks.STONE.defaultBlockState());
            mine.level.setBlockAndUpdate(target.east(),Blocks.BEDROCK.defaultBlockState());
            mine.worker.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(target.west(2).below()));
            var pickaxe=new ItemStack(Items.WOODEN_PICKAXE);
            mine.station.setItem(EmploymentData.TOOL,pickaxe);
            reference.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,pickaxe.copy());
            int ticks=MinerWork.miningTicks(Blocks.STONE.defaultBlockState(),reference,target);
            var data=br.com.kraftcity.workforce.WorkforceData.get(mine.level);
            var worker=mine.worker.getUUID();
            data.setProgress(worker,Profession.MINER.id(),1,99);
            long[] cutTimes={-1,-1};
            java.util.function.Consumer<WorkActionEvent> record=event->{
                if(event.worker!=mine.worker||!event.position.equals(target)||!event.action.equals("harvest"))return;
                long time=mine.level.getGameTime();
                if(cutTimes[0]<0)cutTimes[0]=time;
                cutTimes[1]=time;
            };
            var recordListener = WorkActionEvent.BUS.addListener(record);
            h.runAfterDelay(190,()->WorkActionEvent.BUS.removeListener(recordListener));
            MinerWork.start(mine.station,target,Direction.EAST,3);
            h.startSequence().thenWaitUntil(()->check(mine.station.industry.getCompoundOrEmpty("mining_task").contains("cut"),"Cut not started"))
                .thenExecute(()->check(data.progress(worker,Profession.MINER.id()).xp()==99,"Partial break earned credit"))
                .thenWaitUntil(()->check(mine.level.isEmptyBlock(target),"Mining physical stone"))
                .thenExecute(()->{
                    long measured=cutTimes[1]-cutTimes[0]+1;
                    check(cutTimes[0]>=0&&measured==ticks,"Physical cut took "+measured+" active ticks, expected "+ticks);
                    check(data.progress(worker,Profession.MINER.id()).equals(new br.com.kraftcity.workforce.WorkforceData.Progress(2,100)),
                        "The hundredth mined block did not advance once to Lv2 with exactly 100 XP");
                    check(pickaxe.getDamageValue()>0&&mine.station.countItem(Items.COBBLESTONE)==1,
                        "Durability or stone output incorrect");
                    WorkActionEvent.BUS.removeListener(recordListener);
                    mine.worker.setNoAi(true);
                    area.release();
                }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/kc178_miner_distant_supply",maxTicks=1900)
    public static void miner_with_broken_pickaxe_at_ninety_walks_to_a_post_relative_supplier_and_back(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(47104,0,51200));
        var post=h.absolutePos(new BlockPos(4,5,4)).offset(area.offset);
        area.include(post.offset(-32,0,-5),post.offset(100,0,5));
        area.whenReady(h,()->{
            var mine=setup(h,area,post,99);
            for(var cell:BlockPos.betweenClosed(post.offset(-24,0,-2),post.offset(-6,0,2)))
                mine.level.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
            var supplierPos=post.offset(-22,0,1);
            mine.level.setBlockAndUpdate(supplierPos,WorkModule.PROFESSIONAL.get(Profession.COLLECTOR).get().defaultBlockState());
            var supplier=((WorkBlockEntity)mine.level.getBlockEntity(supplierPos)).station();
            var barrelPos=post.offset(-20,1,1);
            mine.level.setBlockAndUpdate(barrelPos,Blocks.BARREL.defaultBlockState());
            var barrel=(net.minecraft.world.level.block.entity.BarrelBlockEntity)mine.level.getBlockEntity(barrelPos);
            var identity=UUID.randomUUID();
            br.com.kraftcity.persistence.KraftBlockMetadata.get(barrel).store("KraftCityDiscardIdentity", net.minecraft.core.UUIDUtil.CODEC, identity);
            supplier.industry.store("discard_binding_id", net.minecraft.core.UUIDUtil.CODEC,identity);
            supplier.industry.putLong("discard_binding_pos",barrelPos.asLong());
            barrel.setItem(0,new ItemStack(Items.OAK_LOG,3));
            var front=post.east(92).above(2);
            mine.level.setBlockAndUpdate(front,Blocks.STONE.defaultBlockState());
            mine.level.setBlockAndUpdate(front.east(),Blocks.STONE.defaultBlockState());
            mine.level.setBlockAndUpdate(front.east(2),Blocks.BEDROCK.defaultBlockState());
            var worn=new ItemStack(Items.IRON_PICKAXE);
            worn.setDamageValue(worn.getMaxDamage()-1);
            mine.station.setItem(EmploymentData.TOOL,worn);
            mine.worker.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(post.east(90).above()));
            check(mine.worker.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(barrelPos))>10000
                    &&br.com.kraftcity.logistics.ProfessionalSupply.withinRange(post,barrelPos),"Supplier fixture range");
            var supplierAccess=new java.util.concurrent.atomic.AtomicReference<net.minecraft.world.phys.Vec3>();
            java.util.function.Consumer<WorkActionEvent> observe=event->{
                if(event.worker==mine.worker&&event.position.equals(barrelPos)&&event.action.equals("miner_craft_pickaxe_wood"))
                    supplierAccess.set(event.worker.position());
            };
            var observeListener = WorkActionEvent.BUS.addListener(observe);
            h.runAfterDelay(1700,()->WorkActionEvent.BUS.removeListener(observeListener));
            MinerWork.start(mine.station,front,Direction.EAST,3);
            h.startSequence().thenWaitUntil(()->check(mine.level.isEmptyBlock(front)&&worn.isEmpty(),"First cut did not break the worn pickaxe"))
                .thenWaitUntil(()->{
                    check(barrel.countItem(Items.OAK_LOG)==1,"Waiting for two logs from the post-relative supplier: "+mine.worker.position()
                        +" -> "+mine.worker.getNavigation().getTargetPos()+" station="+mine.station.industry);
                    var feet=supplierAccess.get();
                    check(feet!=null&&feet.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(barrelPos))<9,
                        "Transfer did not pass through a physical interaction at the source: "+feet+" / "+barrelPos);
                }).thenWaitUntil(()->{
                    check(mine.level.isEmptyBlock(front.east())&&mine.station.getItem(EmploymentData.TOOL).is(Items.WOODEN_PICKAXE),
                        "Worker did not resume the same tunnel after crafting: "+mine.worker.position()+" "+mine.station.industry);
                    check(mine.station.countItem(Items.COBBLESTONE)==2&&mine.level.getBlockState(front.east(2)).is(Blocks.BEDROCK),
                        "Broken tool recovery changed mining output or hazards");
                }).thenExecute(()->{
                    WorkActionEvent.BUS.removeListener(observeListener);
                    mine.worker.setNoAi(true);area.release();
                }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/kc177_miner_low_ledge",maxTicks=430)
    public static void miner_reaches_a_low_ledge_and_cuts_beneath_a_solid_overhang(GameTestHelper helper) {
        var area = new IsolatedGameTestArea(helper, new BlockPos(34816, 0, 32768));
        var post = helper.absolutePos(new BlockPos(4, 5, 4)).offset(area.offset);
        area.whenReady(helper, () -> {
            var mine = setup(helper, area, post, 16);
            var level = mine.level;
            var front = mine.origin.east(6);
            for (var pos : BlockPos.betweenClosed(front.offset(-3, -3, -4), front.offset(3, 3, 4)))
                level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            for (int x = 4; x <= 7; x++)
                level.setBlockAndUpdate(front.west(x).below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(front.west(3).below(), Blocks.SMOOTH_STONE_SLAB.defaultBlockState());
            var ceiling = front.west(2).above();
            level.setBlockAndUpdate(ceiling, Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(front, Blocks.STONE.defaultBlockState());
            var stop = front.east();
            level.setBlockAndUpdate(stop, Blocks.BEDROCK.defaultBlockState());
            mine.worker.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(front.west(6)));
            MinerGameTests.select(mine.station, mine.boss, front, Direction.EAST, 3);
            var visitedLedge = new boolean[1];
            for (int tick = 0; tick < 400; tick++) helper.runAfterDelay(tick, () -> {
                if (mine.worker.blockPosition().getX() == front.getX()-3
                        && Math.abs(mine.worker.getY()-front.getY()+.5)<.06) visitedLedge[0] = true;
            });
            helper.startSequence().thenWaitUntil(() -> {
                check(level.isEmptyBlock(front), "stone beyond the low ledge was not mined: "+mine.worker.position()
                        +" "+mine.station.industry);
                check(visitedLedge[0],"miner never physically stood on the slab");
                check(level.getBlockState(ceiling).is(Blocks.STONE)&&level.getBlockState(stop).is(Blocks.BEDROCK),
                        "destroyed terrain beyond the selected slice");
                check(mine.station.countItem(Items.COBBLESTONE)==1,"wrong stone accounting");
            }).thenExecute(() -> { mine.worker.setNoAi(true); area.release(); }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/kc177_miner_hazard",maxTicks=300)
    public static void miner_leaves_the_stone_seal_in_place_when_there_is_lava_behind_it(GameTestHelper helper) {
        var area = new IsolatedGameTestArea(helper, new BlockPos(34816, 0, 34816));
        var post = helper.absolutePos(new BlockPos(4, 5, 4)).offset(area.offset);
        area.whenReady(helper, () -> {
            var mine = setup(helper, area, post, 10);
            var stone = mine.origin;
            var lava = stone.east();
            var level = mine.level;
            for (var side : Direction.values())
                level.setBlockAndUpdate(lava.relative(side), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(lava, Blocks.LAVA.defaultBlockState());
            MinerGameTests.select(mine.station, mine.boss, stone, Direction.EAST, 3);
            helper.startSequence().thenWaitUntil(() -> {
                check(mine.station.industry.getStringOr("mining_status", "").contains("lava"),
                        "lava was not identified: "+mine.station.industry);
                check(level.getBlockState(stone).is(Blocks.STONE)&&level.getBlockState(lava).is(Blocks.LAVA),
                        "miner opened the barrier into lava");
                check(mine.station.countItem(Items.COBBLESTONE)==0
                        &&mine.station.getItem(EmploymentData.TOOL).getDamageValue()==0,
                        "waiting safely consumed a tool use or produced drops");
            }).thenExecute(() -> { mine.worker.setNoAi(true); area.release(); }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/kc176_miner_limit",maxTicks=12000)
    public static void miner_digs_to_the_hundredth_block_without_torches(GameTestHelper helper){
        var area=new IsolatedGameTestArea(helper,new BlockPos(32768,0,32768));
        var post=helper.absolutePos(new BlockPos(4,5,4)).offset(area.offset);
        for(int x=0;x<=112;x+=16)area.include(post.east(x));
        area.whenReady(helper,()->{
            var mine=setup(helper,area,post,101);
            var daylight=net.minecraft.world.level.gamerules.GameRules.ADVANCE_TIME;
            var weather=net.minecraft.world.level.gamerules.GameRules.ADVANCE_WEATHER;
            boolean advancesDay=mine.level.getGameRules().get(daylight);
            boolean changesWeather=mine.level.getGameRules().get(weather);
            mine.level.getGameRules().set(daylight,false,mine.level.getServer());
            mine.level.getGameRules().set(weather,false,mine.level.getServer());
            for(int x=4;x<=101;x++)fillFace(mine,3,x);
            MinerGameTests.select(mine.station,mine.boss,mine.origin,Direction.EAST,3);
            var sequence=helper.startSequence();
            for(int distance:new int[]{4,10,20,50,100}){
                sequence.thenWaitUntil(()->{
                    check(faceIsAir(mine,3,distance),"waiting for physical face "+distance+" task="+mine.station.industry
                            +" worker="+mine.worker.position()+" cobble="+mine.station.countItem(Items.COBBLESTONE));
                });
            }
            sequence.thenWaitUntil(()->{
                check(mine.station.industry.getStringOr("mining_status", "").contains("Limite"),"limit message missing");
                check(mine.worker.getX()>=mine.post.getX()+95,"worker never physically reached the end");
                check(mine.station.countItem(Items.COBBLESTONE)==97*9,"missing or duplicated stone drops");
                for(int index=0;index<9;index++)check(mine.level.getBlockState(MinerWork.cell(mine.origin,Direction.EAST,3,97,index))
                        .is(Blocks.STONE),"cut beyond block one hundred");
                check(mine.station.industry.getListOrEmpty(MinerLighting.PENDING).size()==18,
                        "missing pairs after nine intervals without material");
            }).thenExecute(()->{
                mine.level.getGameRules().set(daylight,advancesDay,mine.level.getServer());
                mine.level.getGameRules().set(weather,changesWeather,mine.level.getServer());
                mine.worker.setNoAi(true);
                area.release();
            }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/kc176_miner_lighting",maxTicks=1100)
    public static void miner_relights_saved_points_without_obstructing_excavation(GameTestHelper helper){
        var area=new IsolatedGameTestArea(helper,new BlockPos(32768,0,34816));
        var post=helper.absolutePos(new BlockPos(4,5,4)).offset(area.offset);
        area.include(post.east(32));
        area.whenReady(helper,()->{
            var mine=setup(helper,area,post,35);
            fillFace(mine,3,4);
            fillFace(mine,3,24);
            var sentinel=mine.origin.east(23).north().below();
            mine.level.setBlockAndUpdate(sentinel,Blocks.BEDROCK.defaultBlockState());
            var first=mine.origin.east(9);
            var second=mine.origin.east(19);
            int[] pausedDepth={0};
            MinerGameTests.select(mine.station,mine.boss,mine.origin,Direction.EAST,3);
            helper.startSequence().thenWaitUntil(()->{
                check(faceIsAir(mine,3,24),"mining did not advance to rock beyond the two dark sections: "+mine.station.industry);
                var clone=EmploymentData.load(EmploymentData.get(mine.level).save(new CompoundTag())).station(mine.station.id);
                check(clone.industry.getListOrEmpty(MinerLighting.PENDING).size()==4,"dark positions lost or duplicated in saved data");
                check(clone.industry.getCompoundOrEmpty("mining_task").getIntOr("depth", 0)>=20,"saved progress behind dark sections");
            }).thenExecute(()->{
                pausedDepth[0]=mine.station.industry.getCompoundOrEmpty("mining_task").getIntOr("depth", 0);
                br.com.kraftcity.test.ForgeFixtures.setDayTime(mine.level, 14000);
            }).thenIdle(20).thenExecute(()->{
                check(mine.station.industry.getCompoundOrEmpty("mining_task").getIntOr("depth", 0)==pausedDepth[0]
                        &&mine.station.industry.getListOrEmpty(MinerLighting.PENDING).size()==4,
                        "night moved the active cut or lost its pending lights");
                br.com.kraftcity.test.ForgeFixtures.setDayTime(mine.level, 1200);
                mine.station.setItem(EmploymentData.EQUIPMENT,new ItemStack(Items.TORCH));
            })
              .thenWaitUntil(()->{
                check(torch(mine,first.north(),Direction.SOUTH),"first available torch was not placed on the left");
                check(mine.level.isEmptyBlock(first.south()),"second torch placed without material");
                check(mine.station.industry.getListOrEmpty(MinerLighting.PENDING).size()==3,"wrong one-torch accounting");
            }).thenExecute(()->{
                mine.level.setBlockAndUpdate(second.south(),Blocks.GLASS.defaultBlockState());
                mine.station.setItem(2,new ItemStack(Items.STICK));
                mine.station.setItem(EmploymentData.INPUT_B,new ItemStack(Items.CHARCOAL));
            }).thenWaitUntil(()->{
                check(torch(mine,first.south(),Direction.NORTH)&&torch(mine,second.north(),Direction.SOUTH),
                        "earliest reachable checkpoints were not relit: "+mine.station.industry);
                check(mine.level.getBlockState(second.south()).is(Blocks.GLASS),"destroyed a player's occupied torch position");
                check(!mine.station.industry.contains(MinerLighting.PENDING)&&mine.station.countItem(Items.TORCH)==2,
                        "torch accounting or pending removal is incorrect");
                check(mine.station.countItem(Items.CHARCOAL)==0&&mine.station.countItem(Items.STICK)==0,
                        "torch recipe copied its inputs");
                check(mine.station.countItem(Items.COBBLESTONE)==18,"coal/stick resupply altered previous drops");
            }).thenExecute(()->{
                MinerLighting.plan(mine.level,mine.station,mine.origin,Direction.EAST,3,9);
                check(!mine.station.industry.contains(MinerLighting.PENDING)&&mine.station.countItem(Items.TORCH)==2,
                        "planning a lit pair queued duplicate placement or consumed torches");
                mine.worker.setNoAi(true);
                area.release();
            }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/kc176_miner_discard",maxTicks=720)
    public static void miner_empties_a_full_inventory_and_resumes_the_same_excavation(GameTestHelper helper){
        var area=new IsolatedGameTestArea(helper,new BlockPos(32768,0,43008));
        var post=helper.absolutePos(new BlockPos(4,5,4)).offset(area.offset);
        area.whenReady(helper,()->{
            var mine=setup(helper,area,post,13);
            fillFace(mine,3,4);
            fillFace(mine,3,5);
            var stop=mine.origin.east(2).north().below();
            mine.level.setBlockAndUpdate(stop,Blocks.BEDROCK.defaultBlockState());
            for(int slot=0;slot<EmploymentData.COMMON;slot++)mine.station.setItem(slot,new ItemStack(Items.COBBLESTONE,64));
            var barrelPos=post.west(2).south().above();
            mine.level.setBlockAndUpdate(barrelPos,Blocks.BARREL.defaultBlockState());
            var barrel=(net.minecraft.world.level.block.entity.BarrelBlockEntity)mine.level.getBlockEntity(barrelPos);
            var identity=UUID.randomUUID();
            br.com.kraftcity.persistence.KraftBlockMetadata.get(barrel).store("KraftCityDiscardIdentity", net.minecraft.core.UUIDUtil.CODEC, identity);
            mine.station.industry.store("discard_binding_id", net.minecraft.core.UUIDUtil.CODEC,identity);
            mine.station.industry.putLong("discard_binding_pos",barrelPos.asLong());
            MinerGameTests.select(mine.station,mine.boss,mine.origin,Direction.EAST,3);
            helper.startSequence().thenWaitUntil(()->{
                check(!barrel.isEmpty(),"waiting for a physical inventory transfer");
                check(mine.worker.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(barrelPos))<3,
                        "discard did not require arriving at the barrel");
            }).thenWaitUntil(()->{
                check(faceIsAir(mine,3,4)&&faceIsAir(mine,3,5),"mine did not resume its two faces after unloading");
                check(mine.station.countItem(Items.COBBLESTONE)+barrel.countItem(Items.COBBLESTONE)==64*EmploymentData.COMMON+18,
                        "discard or the resumed excavation lost or copied drops");
            }).thenExecute(()->{mine.worker.setNoAi(true);area.release();}).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/kc176_miner_meal",maxTicks=1000)
    public static void miner_walks_to_eat_and_continues_its_original_cut(GameTestHelper helper){
        var area=new IsolatedGameTestArea(helper,new BlockPos(32768,0,51200));
        var post=helper.absolutePos(new BlockPos(4,5,4)).offset(area.offset);
        area.whenReady(helper,()->{
            var mine=setup(helper,area,post,15);
            for(int distance=4;distance<=6;distance++)fillFace(mine,3,distance);
            mine.level.setBlockAndUpdate(mine.origin.east(3).below().north(),Blocks.BEDROCK.defaultBlockState());
            var home=post.west(4);
            var table=home.south(2).above();
            mine.level.setBlockAndUpdate(table.below(),Blocks.STONE_SLAB.defaultBlockState().setValue(
                    net.minecraft.world.level.block.SlabBlock.TYPE,net.minecraft.world.level.block.state.properties.SlabType.TOP));
            mine.level.setBlockAndUpdate(table,ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
            IronPlateBlock.add(mine.level,table,IronPlateBlock.Food.CAKE,1);
            var residents=ResidenceData.get(mine.level);
            MinerGameTests.select(mine.station,mine.boss,mine.origin,Direction.EAST,3);
            helper.startSequence().thenWaitUntil(()->check(mine.station.countItem(Items.COBBLESTONE)>0,"waiting for the active cut"))
              .thenExecute(()->residents.setResidentHunger(mine.worker.getUUID(),4))
              .thenWaitUntil(()->{
                  check(ResidentialMeals.ownsNavigation(mine.worker),"worker did not leave mining to eat");
                  var task=mine.station.industry.getCompoundOrEmpty("mining_task");
                  check(task.getLongOr("origin", 0L)==mine.origin.asLong()&&task.getStringOr("direction", "").equals("east"),"meal reset the mining task");
              }).thenWaitUntil(()->check(residents.residentHunger(mine.worker.getUUID())==16,"worker did not finish eating"))
              .thenWaitUntil(()->{
                  for(int distance=4;distance<=6;distance++)check(faceIsAir(mine,3,distance),"original cut did not resume after the meal");
                  check(mine.station.countItem(Items.COBBLESTONE)==27,"the resumed cut lost or duplicated mined items");
              }).thenExecute(()->{mine.worker.setNoAi(true);area.release();}).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/kc176_miner_width_5",maxTicks=850)
    public static void miner_cuts_the_edges_of_a_five_wide_section(GameTestHelper helper){
        widerSection(helper,5,36864);
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/kc176_miner_width_7",maxTicks=850)
    public static void miner_cuts_the_edges_of_a_seven_wide_section(GameTestHelper helper){
        widerSection(helper,7,45056);
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/kc176_miner_width_9",maxTicks=850)
    public static void miner_cuts_the_edges_of_a_nine_wide_section(GameTestHelper helper){
        widerSection(helper,9,47104);
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/kc176_miner_width_11",maxTicks=850)
    public static void miner_cuts_the_edges_of_an_eleven_wide_section(GameTestHelper helper){
        widerSection(helper,11,49152);
    }

    private static void widerSection(GameTestHelper helper,int width,int offsetZ){
        var area=new IsolatedGameTestArea(helper,new BlockPos(32768,0,offsetZ));
        var post=helper.absolutePos(new BlockPos(4,5,4)).offset(area.offset);
        area.include(post.east(32));
        area.whenReady(helper,()->{
            var mine=setup(helper,area,post,35);
            var level=mine.level;
            for(int x=4;x<=35;x++)for(var side:new Direction[]{Direction.NORTH,Direction.SOUTH})
                level.removeBlock(post.east(x).above(2).relative(side,2),false);
            int radius=width/2;
            var origin=post.east(14).above(radius+1);
            var edges=new BlockPos[]{origin.north(radius).below(radius),origin.north(radius).above(radius),
                    origin.south(radius).below(radius),origin.south(radius).above(radius),origin};
            var outside=origin.south(radius+1).above(radius+1);
            var stop=origin.east(2).north(radius).below(radius);
            for(var base:BlockPos.betweenClosed(post.offset(-1,0,-7),post.offset(20,0,7)))
                if(!base.equals(post))level.setBlockAndUpdate(base,Blocks.STONE.defaultBlockState());
            // An existing access stairway outside each wall lets the miner reach the high edges.
            for(var side:new Direction[]{Direction.NORTH,Direction.SOUTH})for(int x=5;x<=16;x++){
                int height=Math.min(width-3,x-4);
                for(int offset=radius+1;offset<=radius+2;offset++){
                    var base=post.east(x).relative(side,offset);
                    for(int y=1;y<height;y++)level.setBlockAndUpdate(base.above(y),Blocks.STONE.defaultBlockState());
                    var stair=x-4<=width-3?Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING,Direction.EAST)
                            :Blocks.STONE.defaultBlockState();
                    level.setBlockAndUpdate(base.above(height),stair);
                }
            }
            for(var at:edges){
                level.setBlockAndUpdate(at,Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(at.east(),Blocks.STONE.defaultBlockState());
            }
            level.setBlockAndUpdate(outside,Blocks.GOLD_BLOCK.defaultBlockState());
            level.setBlockAndUpdate(stop,Blocks.BEDROCK.defaultBlockState());
            br.com.kraftcity.workforce.WorkforceData.get(level).setProgress(mine.worker.getUUID(),Profession.MINER.id(),radius,0);
            MinerGameTests.select(mine.station,mine.boss,origin,Direction.EAST,width);
            helper.startSequence().thenWaitUntil(()->{
                check(mine.station.industry.getStringOr("mining_status", "").contains("indestrutível"),
                        "wider mine did not reach the protection stop at "+width+": "+mine.station.industry+" worker="+mine.worker.position());
                for(var at:edges)check(level.isEmptyBlock(at)&&level.isEmptyBlock(at.east()),"incorrect cut at width "+width);
                check(level.getBlockState(outside).is(Blocks.GOLD_BLOCK),"wider cut removed a block outside the section");
            }).thenExecute(()->{mine.worker.setNoAi(true);area.release();}).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/kc176_miner_landing_5",maxTicks=3200)
    public static void miner_descends_and_returns_via_a_five_wide_landing(GameTestHelper helper){
        descending(helper,5,38912);
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/kc176_miner_landing_7",maxTicks=6100)
    public static void miner_descends_and_returns_via_a_seven_wide_landing(GameTestHelper helper){
        descending(helper,7,40960);
    }

    private static void descending(GameTestHelper helper,int size,int offsetZ){
        var area=new IsolatedGameTestArea(helper,new BlockPos(32768,0,offsetZ));
        var post=helper.absolutePos(new BlockPos(4,5,4)).offset(area.offset);
        area.whenReady(helper,()->{
            var mine=setup(helper,area,post,18);
            var origin=mine.post.east(10);
            int radius=size/2;
            int cornerDepth=size-1;
            for(var pos:BlockPos.betweenClosed(origin.offset(-radius-1,-cornerDepth-1,-radius-1),
                    origin.offset(radius+1,0,radius+1)))mine.level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
            // Clear the horizontal scene's side supports at the shaft opening.
            for(int x=4;x<=18;x++)for(var side:new Direction[]{Direction.NORTH,Direction.SOUTH})
                mine.level.removeBlock(post.east(x).above(2).relative(side,2),false);
            var stop=origin.below(cornerDepth+1).offset(-radius,0,-radius);
            mine.level.setBlockAndUpdate(stop,Blocks.BEDROCK.defaultBlockState());
            mine.station.setItem(0,new ItemStack(Items.OAK_STAIRS,64));
            mine.station.setItem(EmploymentData.INPUT_A,new ItemStack(Items.SPRUCE_LOG));
            br.com.kraftcity.workforce.WorkforceData.get(mine.level).setProgress(mine.worker.getUUID(),Profession.MINER.id(),radius,0);
            MinerGameTests.select(mine.station,mine.boss,origin,Direction.DOWN,size);
            var corner=origin.below(cornerDepth).offset(radius,0,-radius);
            helper.startSequence().thenWaitUntil(()->{
                check(mine.worker.getY()<origin.getY()-1,"miner has not physically descended: "+mine.station.industry);
            }).thenWaitUntil(()->{
                check(mine.level.getBlockState(corner).is(Blocks.SPRUCE_PLANKS),"no full spruce landing at "+size+": "+mine.station.industry);
                check(mine.level.getBlockState(corner.west().above()).getBlock() instanceof StairBlock,"lost the step before the corner");
                check(mine.station.countItem(Items.SPRUCE_LOG)==0&&mine.station.countItem(Items.SPRUCE_PLANKS)==3,
                        "the landing did not conserve the other three planks");
                check(mine.level.getBlockState(stop).is(Blocks.BEDROCK),"cut through the protected end of the shaft");
            }).thenWaitUntil(()->check(mine.worker.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(post))<=9,
                    "cannot climb out through the landing: "+mine.worker.position()+" task="+mine.station.industry))
              .thenExecute(()->{mine.worker.setNoAi(true);area.release();}).thenSucceed();
        });
    }

    private static Mine setup(GameTestHelper helper,IsolatedGameTestArea area,BlockPos post,int end){
        var level=helper.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1200);
        level.getServer().setWeatherParameters(10000,0,false,false);
        level.setRainLevel(0);
        level.setThunderLevel(0);
        var origin=post.east(4).above(2);
        for(var pos:BlockPos.betweenClosed(post.offset(-5,0,-2),post.offset(end,0,2)))
            level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
        for(int x=4;x<=end;x++)for(var side:new Direction[]{Direction.NORTH,Direction.SOUTH})
            level.setBlockAndUpdate(post.east(x).above(2).relative(side,2),Blocks.STONE.defaultBlockState());
        var home=post.west(4);
        level.setBlockAndUpdate(home,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
        ((ResidentialAnchorBlockEntity)level.getBlockEntity(home)).setDimensions(9, 9);
        level.setBlockAndUpdate(post,WorkModule.PROFESSIONAL.get(Profession.MINER).get().defaultBlockState());
        var worker=IsolatedGameTestArea.spawnVillager(helper,new BlockPos(5,6,4),area.offset);
        worker.setAge(0);
        check(ResidenceData.get(level).link(level,home,worker).equals("ok"),"could not link miner to home");
        var station=((WorkBlockEntity)level.getBlockEntity(post)).station();
        var boss=WorkerActor.get(level,new GameProfile(UUID.randomUUID(),"MineTest"));
        boss.setPos(worker.position());
        station.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,64));
        check(Employment.hire(boss,station,worker.getUUID(),Profession.MINER).equals("ok"),"could not hire miner");
        station.setItem(EmploymentData.TOOL,new ItemStack(Items.DIAMOND_PICKAXE));
        return new Mine(level,post,origin,station,worker,boss);
    }

    private static void fillFace(Mine mine,int size,int distance){
        for(int index=0;index<size*size;index++)mine.level.setBlockAndUpdate(
                MinerWork.cell(mine.origin,Direction.EAST,size,distance-4,index),Blocks.STONE.defaultBlockState());
    }

    private static boolean faceIsAir(Mine mine,int size,int distance){
        for(int index=0;index<size*size;index++)if(!mine.level.isEmptyBlock(
                MinerWork.cell(mine.origin,Direction.EAST,size,distance-4,index)))return false;
        return true;
    }

    private static boolean torch(Mine mine,BlockPos pos,Direction direction){
        var state=mine.level.getBlockState(pos);
        return state.is(Blocks.WALL_TORCH)&&state.getValue(WallTorchBlock.FACING)==direction;
    }
}
