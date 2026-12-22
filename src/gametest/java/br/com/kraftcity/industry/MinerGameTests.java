package br.com.kraftcity.industry;

import br.com.kraftcity.compat.WorkerActor;
import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.WorkBlockEntity;
import br.com.kraftcity.employment.WorkModule;
import br.com.kraftcity.employment.WorkMenu;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity;
import br.com.residenciasaldeoes.data.ResidenceData;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraftforge.gametest.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.gametest.GameTestNamespace;
import net.minecraftforge.gametest.GameTestDontPrefix;

@GameTestNamespace("residenciasaldeoes")
@GameTestDontPrefix
public final class MinerGameTests {
    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/miner_geometry",maxTicks=40)
    public static void mine_cross_sections_follow_world_axes_and_unlock_in_order(GameTestHelper h){
        var origin=h.absolutePos(new BlockPos(3,4,3));
        for(int level=1;level<=5;level++){
            for(int size=3;size<=11;size+=2)
                check(MinerWork.validSize(size,level)==(size<=1+level*2),"incorrect section unlock");
        }
        for(var direction:Direction.values())for(int size=3;size<=11;size+=2){
            var cells=new HashSet<BlockPos>();
            for(int depth=0;depth<size*2;depth++)for(int index=0;index<size*size;index++){
                var pos=MinerWork.cell(origin,direction,size,depth,index);
                int travel=(pos.getX()-origin.getX())*direction.getStepX()
                        +(pos.getY()-origin.getY())*direction.getStepY()
                        +(pos.getZ()-origin.getZ())*direction.getStepZ();
                check(travel==depth&&cells.add(pos),"section has incorrect offset or duplicate");
            }
            check(cells.size()==2*size*size*size,"tunnel stops after the first section");
        }
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/miner_walk",maxTicks=360)
    public static void miner_walks_east_cuts_one_face_and_preserves_bedrock(GameTestHelper h){
        horizontal(h,Direction.EAST);
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/miner_walk_west",maxTicks=420)
    public static void miner_walks_west_and_returns(GameTestHelper h){horizontal(h,Direction.WEST);}

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/miner_walk_north",maxTicks=360)
    public static void miner_walks_north_and_returns(GameTestHelper h){horizontal(h,Direction.NORTH);}

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/miner_walk_south",maxTicks=360)
    public static void miner_walks_south_and_returns(GameTestHelper h){horizontal(h,Direction.SOUTH);}

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/kc177_miner_busy_workshops",maxTicks=360)
    public static void miner_keeps_its_cutting_cadence_with_other_workshops_registered(GameTestHelper h) {
        var level=h.getLevel();
        var registry=EmploymentData.get(level);
        var background=new ArrayList<EmploymentData.Station>();
        for(int index=0;index<55;index++){
            var outside=h.absolutePos(new BlockPos(4,4,4)).offset(65536,0,index*16);
            var station=registry.create(Profession.Sector.INDUSTRIAL,level,outside);
            station.profession=Profession.FARMER;
            station.worker=UUID.randomUUID();
            background.add(station);
        }
        horizontal(h,Direction.NORTH,background);
    }

    private static void horizontal(GameTestHelper h,Direction direction){
        horizontal(h,direction,List.of());
    }

    private static void horizontal(GameTestHelper h,Direction direction,List<EmploymentData.Station> background){
        var level=h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
        level.getServer().setWeatherParameters(10000,0,false,false);
        level.setRainLevel(0);
        level.setThunderLevel(0);
        var post=h.absolutePos(new BlockPos(4,4,4));
        var home=post.west(5);
        var origin=post.relative(direction,4).above(2);
        for(var pos:BlockPos.betweenClosed(post.offset(-7,0,-7),post.offset(8,0,8)))
            level.setBlock(pos,Blocks.STONE.defaultBlockState(),Block.UPDATE_ALL);
        level.setBlock(home,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState(),Block.UPDATE_ALL);
        ((ResidentialAnchorBlockEntity)level.getBlockEntity(home)).setDimensions(9, 9);
        level.setBlock(post,WorkModule.PROFESSIONAL.get(Profession.MINER).get().defaultBlockState(),Block.UPDATE_ALL);
        var worker=h.spawn(net.minecraft.world.entity.EntityTypes.VILLAGER,new BlockPos(4,5,5));
        worker.setAge(0);
        check(ResidenceData.get(level).link(level,home,worker).equals("ok"),"residential link");
        var station=((WorkBlockEntity)level.getBlockEntity(post)).station();
        var boss=WorkerActor.get(level,new GameProfile(UUID.randomUUID(),"MineTest"));
        boss.setPos(worker.position());
        station.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,64));
        check(Employment.hire(boss,station,worker.getUUID(),Profession.MINER).equals("ok"),"hire miner");
        station.setItem(EmploymentData.TOOL,new ItemStack(Items.IRON_PICKAXE));
        for(int depth=0;depth<3;depth++)for(int index=0;index<9;index++)
            level.setBlock(MinerWork.cell(origin,direction,3,depth,index),Blocks.STONE.defaultBlockState(),Block.UPDATE_ALL);
        var protectedBlock=MinerWork.cell(origin,direction,3,3,0);
        level.setBlock(protectedBlock,Blocks.BEDROCK.defaultBlockState(),Block.UPDATE_ALL);
        select(station,boss,origin,direction,3);
        var before=worker.position();
        check(station.countItem(Items.COBBLESTONE)==0&&level.getBlockState(origin).is(Blocks.STONE),"mined remotely at selection");
        h.startSequence().thenWaitUntil(()->{
            check(station.countItem(Items.COBBLESTONE)==27,
                    "could not finish three consecutive faces: count="+station.countItem(Items.COBBLESTONE)
                            +", miner="+worker.position()+", state="+station.industry);
            check(worker.position().distanceToSqr(before)>1,"worker did not walk to the face");
        }).thenWaitUntil(()->{
            check(level.getBlockState(protectedBlock).is(Blocks.BEDROCK),"bedrock removed");
            check(station.industry.getStringOr("mining_status", "").contains("indestrutível"),"did not stop at bedrock");
            var clone=EmploymentData.load(EmploymentData.get(level).save(new CompoundTag())).station(station.id);
            check(clone.countItem(Items.COBBLESTONE)==27&&clone.getItem(EmploymentData.TOOL).getDamageValue()>=27,"loss on save");
        }).thenExecute(()->background.forEach(stationInBackground->stationInBackground.active=false)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/miner_crafting_and_light",maxTicks=1500)
    public static void miner_crafts_a_pickaxe_and_lights_both_walls_at_ten_blocks(GameTestHelper h){
        var area=new br.com.kraftcity.test.IsolatedGameTestArea(h,new BlockPos(0,0,6144));
        area.whenReady(h,()->{
            var level=h.getLevel();
            br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1100);
            level.getServer().setWeatherParameters(10000,0,false,false);
            level.setRainLevel(0);
            level.setThunderLevel(0);
            var post=h.absolutePos(new BlockPos(4,6,4)).offset(area.offset);
            var home=post.west(5);
            var origin=post.east(4).above(2);
            for(var pos:BlockPos.betweenClosed(post.offset(-6,0,-3),post.offset(16,0,3)))
                level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
            for(int depth=0;depth<10;depth++)for(var side:new Direction[]{Direction.NORTH,Direction.SOUTH})
                level.setBlockAndUpdate(origin.east(depth).relative(side,2),Blocks.STONE.defaultBlockState());
            var first=MinerWork.cell(origin,Direction.EAST,3,0,4);
            level.setBlockAndUpdate(first,Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(MinerWork.cell(origin,Direction.EAST,3,10,0),Blocks.BEDROCK.defaultBlockState());
            level.setBlockAndUpdate(home,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
            ((ResidentialAnchorBlockEntity)level.getBlockEntity(home)).setDimensions(9, 9);
            level.setBlockAndUpdate(post,WorkModule.PROFESSIONAL.get(Profession.MINER).get().defaultBlockState());
            var worker=br.com.kraftcity.test.IsolatedGameTestArea.spawnVillager(h,new BlockPos(4,7,5),area.offset);
            worker.setAge(0);
            check(ResidenceData.get(level).link(level,home,worker).equals("ok"),"residential link");
            var station=((WorkBlockEntity)level.getBlockEntity(post)).station();
            var boss=WorkerActor.get(level,new GameProfile(UUID.randomUUID(),"TunnelCraftTest"));
            boss.setPos(worker.position());
            station.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,64));
            String hired=Employment.hire(boss,station,worker.getUUID(),Profession.MINER);
            check(hired.equals("ok"),"could not hire the miner for the lighting test: "+hired);
            station.setItem(EmploymentData.INPUT_A,new ItemStack(Items.OAK_LOG,2));
            station.setItem(EmploymentData.INPUT_B,new ItemStack(Items.COAL));
            var sample=WorkshopMaterials.snapshot(station);
            check(WorkshopMaterials.addBoards(level,sample),"oak log recipe unavailable");
            check(WorkshopMaterials.consume(sample,stack->stack.is(Items.OAK_PLANKS),3)==3,"three boards unavailable");
            check(WorkshopMaterials.sticks(level,sample,2),"cannot craft sticks from remaining logs");
            MinerWork.start(station,origin,Direction.EAST,3);
            h.startSequence().thenWaitUntil(()->{
                var north=level.getBlockState(origin.east(9).north());
                var south=level.getBlockState(origin.east(9).south());
                var facing=net.minecraft.world.level.block.WallTorchBlock.FACING;
                check(north.is(Blocks.WALL_TORCH)&&north.getValue(facing)==Direction.SOUTH
                        &&south.is(Blocks.WALL_TORCH)&&south.getValue(facing)==Direction.NORTH,
                        "paired torches at ten blocks: "+station.industry+" worker="+worker.position()
                                +" tool="+station.getItem(EmploymentData.TOOL)+" wood="+station.getItem(EmploymentData.INPUT_A));
                check(station.getItem(EmploymentData.TOOL).is(Items.WOODEN_PICKAXE)
                        &&station.getItem(EmploymentData.TOOL).getDamageValue()==1
                        &&station.countItem(Items.COBBLESTONE)==1,"pickaxe crafting and wear accounting");
                check(station.countItem(Items.OAK_LOG)==0&&station.countItem(Items.COAL)==0
                        &&station.countItem(Items.OAK_PLANKS)==3&&station.countItem(Items.STICK)==1
                        &&station.countItem(Items.TORCH)==2,"coal, wood, sticks, or remaining torches were lost or duplicated");
            }).thenExecute(()->{
                worker.discard();
                area.release();
            }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/miner_vertical_up",maxTicks=680)
    public static void miner_ascends_three_levels_using_a_wall_stairway(GameTestHelper h){
        vertical(h,Direction.UP);
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/miner_vertical_down",maxTicks=680)
    public static void miner_descends_three_levels_using_a_wall_stairway(GameTestHelper h){
        vertical(h,Direction.DOWN);
    }

    private static void vertical(GameTestHelper h,Direction direction){
        var level=h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1100);
        level.getServer().setWeatherParameters(10000,0,false,false);
        level.setRainLevel(0);
        level.setThunderLevel(0);
        var post=h.absolutePos(new BlockPos(4,8,4));
        var home=post.west(5);
        for(var pos:BlockPos.betweenClosed(post.offset(-6,0,-4),post.offset(10,0,4)))
            level.setBlock(pos,Blocks.STONE.defaultBlockState(),Block.UPDATE_ALL);
        level.setBlock(home,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState(),Block.UPDATE_ALL);
        ((ResidentialAnchorBlockEntity)level.getBlockEntity(home)).setDimensions(9, 9);
        level.setBlock(post,WorkModule.PROFESSIONAL.get(Profession.MINER).get().defaultBlockState(),Block.UPDATE_ALL);
        var worker=h.spawn(net.minecraft.world.entity.EntityTypes.VILLAGER,new BlockPos(6,9,4));
        worker.setAge(0);
        check(ResidenceData.get(level).link(level,home,worker).equals("ok"),"residential link");
        var station=((WorkBlockEntity)level.getBlockEntity(post)).station();
        var boss=WorkerActor.get(level,new GameProfile(UUID.randomUUID(),"ShaftTest"));
        boss.setPos(worker.position());
        station.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,64));
        check(Employment.hire(boss,station,worker.getUUID(),Profession.MINER).equals("ok"),"hire miner");
        station.setItem(EmploymentData.TOOL,new ItemStack(Items.IRON_PICKAXE));
        if(direction==Direction.UP)station.setItem(EmploymentData.INPUT_A,new ItemStack(Items.OAK_LOG,2));
        else station.setItem(0,new ItemStack(Items.OAK_STAIRS,12));
        var origin=post.east(5).above(direction==Direction.UP?3:0);
        for(int depth=0;depth<4;depth++)for(int index=0;index<9;index++)
            level.setBlock(MinerWork.cell(origin,direction,3,depth,index),Blocks.STONE.defaultBlockState(),Block.UPDATE_ALL);
        level.setBlock(MinerWork.cell(origin,direction,3,3,0),Blocks.BEDROCK.defaultBlockState(),Block.UPDATE_ALL);
        MinerWork.start(station,origin,direction,3);
        var sequence=h.startSequence();
        if(direction==Direction.DOWN){
            var corner=origin.below(2).east().north();
            sequence.thenWaitUntil(()->{
                var task=station.industry.getCompoundOrEmpty("mining_task");
                check(task.contains("path_waiting")&&task.getLongOr("path_waiting", 0L)==corner.asLong(),"waiting for a durable landing order");
                check(task.getIntOr("depth", 0)==2&&level.isEmptyBlock(corner),"built an unfunded landing or mined beyond it");
                var clone=EmploymentData.load(EmploymentData.get(level).save(new CompoundTag())).station(station.id);
                check(clone.industry.getCompoundOrEmpty("mining_task").getLongOr("path_waiting", 0L)==corner.asLong(),"landing order was not saved");
            }).thenExecute(()->station.setItem(EmploymentData.INPUT_A,new ItemStack(Items.OAK_LOG)));
        }
        sequence.thenWaitUntil(()->{
            var task=station.industry.getCompoundOrEmpty("mining_task");
            check(task.getIntOr("depth", 0)>=3||station.industry.getStringOr("mining_status", "").contains("indestrutível"),
                    "shaft did not complete three slices: "+direction+" worker="+worker.position()+" status="+station.industry);
            int extracted=direction==Direction.DOWN?25:27;
            int unusedStairs=direction==Direction.UP?1:10;
            check(station.countItem(Items.COBBLESTONE)==extracted&&station.countItem(Items.OAK_STAIRS)==unusedStairs,
                    "shaft extraction or stair accounting: cobble="+station.countItem(Items.COBBLESTONE)
                            +" stairs="+station.countItem(Items.OAK_STAIRS));
            if(direction==Direction.UP)check(station.countItem(Items.OAK_PLANKS)==2,"stair recipe lost the remaining boards");
            else {
                var corner=origin.below(2).east().north();
                check(level.getBlockState(corner).is(Blocks.OAK_PLANKS),"descending turn did not receive a full plank landing");
                check(station.countItem(Items.OAK_LOG)==0&&station.countItem(Items.OAK_PLANKS)==3,
                        "one landing did not use exactly one of four crafted planks");
            }
        }).thenWaitUntil(()->check(worker.distanceToSqr(Vec3.atCenterOf(post))<=9,
                "miner did not return from "+direction+" shaft: "+worker.position()+" post="+post
                        +" task="+station.industry.getCompoundOrEmpty("mining_task")+" route="+worker.getNavigation().getPath())).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/miner_geometry",maxTicks=40)
    public static void old_stock_compacts_preserves_overflow_and_keeps_equipment_indices(GameTestHelper h){
        var level=h.getLevel();
        var post=h.absolutePos(new BlockPos(2,3,2));
        var data=EmploymentData.get(level);
        var station=data.create(Profession.Sector.INDUSTRIAL,level,post);
        station.profession=Profession.MINER;
        for(int slot=0;slot<EmploymentData.COMMON;slot++)station.setItem(slot,new ItemStack(Items.STONE,64));
        station.getItem(0).setCount(60);
        station.setItem(18,new ItemStack(Items.STONE,6));
        var unique=new ItemStack(Items.DIAMOND_PICKAXE);
        unique.setDamageValue(113);
        station.setItem(26,unique);
        station.setItem(EmploymentData.TOOL,new ItemStack(Items.IRON_PICKAXE));
        var first=EmploymentData.load(data.save(new CompoundTag()));
        var saved=first.station(station.id);
        check(saved.getItem(0).getCount()==64&&saved.getItem(18).getCount()==2,"legacy stack accounting");
        check(ItemStack.matches(saved.getItem(26),unique)&&saved.getItem(EmploymentData.TOOL).is(Items.IRON_PICKAXE),"lost special or overflow slot");
        saved.removeItem(1,64);
        var second=EmploymentData.load(first.save(new CompoundTag())).station(station.id);
        check(second.getItem(1).getCount()==2&&ItemStack.matches(second.getItem(26),unique),"overflow changed after reload");
        h.succeed();
    }

    static void select(EmploymentData.Station station,net.minecraft.server.level.ServerPlayer boss,
                       BlockPos origin,Direction direction,int size){
        var face=direction.getOpposite();
        var point=Vec3.atCenterOf(origin).relative(face,.5);
        boss.setPos(origin.getX()+.5+face.getStepX()*2,origin.getY()-1,origin.getZ()+.5+face.getStepZ()*2);
        boss.setYRot(90);
        var menu=new WorkMenu(1,boss.getInventory(),station,false,null);
        MinerWork.configure(boss,menu,station,size,false);
        MinerWork.configure(boss,menu,station,size,true);
        var hit=new BlockHitResult(point,face,origin,false);
        check(net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock.BUS.post(new net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock(boss,InteractionHand.MAIN_HAND,origin,hit)),"world click not used");
        var task=station.industry.getCompoundOrEmpty("mining_task");
        check(task.getStringOr("direction", "").equals(direction.getName())&&task.getIntOr("size", 0)==size,
                "mining must point into the selected face regardless of camera: "+task);
    }

    static void check(boolean condition,String message){
        if(!condition)throw new GameTestAssertException(net.minecraft.network.chat.Component.literal(message), 0);
    }
}
