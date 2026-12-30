package br.com.kraftcity.test;

import net.minecraft.core.registries.BuiltInRegistries;

import br.com.kraftcity.compat.WorkerActor;
import br.com.kraftcity.employment.*;
import br.com.kraftcity.industry.*;
import br.com.kraftcity.logistics.ProfessionalSupply;
import br.com.kraftcity.workforce.*;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.data.ResidenceData;
import com.mojang.authlib.GameProfile;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.*;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.event.level.BlockEvent;
import br.com.kraftcity.test.GameTest;

public final class IndustryGameTests {
    private record F(ServerLevel l,EmploymentData.Station s,Villager v,BlockPos p){}
    private static void check(boolean v,String m){if(!v)throw new GameTestAssertException(net.minecraft.network.chat.Component.literal(m), 0);}
    private static F fixture(GameTestHelper h,Profession profession){
        return fixture(h, profession, post -> {});
    }
    private static F fixture(GameTestHelper h, Profession profession, java.util.function.Consumer<BlockPos> beforeHire){
        return fixture(h,profession,0,beforeHire);
    }
    private static F fixture(GameTestHelper h, Profession profession, int elevation, java.util.function.Consumer<BlockPos> beforeHire){
        return fixture(h,profession,elevation,BlockPos.ZERO,beforeHire);
    }
    private static F fixture(GameTestHelper h, Profession profession, int elevation, BlockPos offset,
                             java.util.function.Consumer<BlockPos> beforeHire){
        var l=h.getLevel();br.com.kraftcity.test.ForgeFixtures.setDayTime(l, 1000);l.setWeatherParameters(10000,0,false,false);
        BlockPos home=h.absolutePos(new BlockPos(2,2+elevation,2)).offset(offset),p=h.absolutePos(new BlockPos(8,2+elevation,8)).offset(offset);
        l.setBlock(home,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState(),3);
        ((br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)l.getBlockEntity(home)).setDimensions(11, 11);
        l.setBlock(p.below(),Blocks.STONE.defaultBlockState(),3);l.setBlock(p,WorkModule.generic(profession.sector).defaultBlockState(),3);
        // Register workers where they will be hired. Crossing a chunk immediately
        // after spawning can otherwise leave the entity tracker between chunks.
        var relative=new BlockPos(8,2+elevation,9);
        var v=offset.equals(BlockPos.ZERO)?h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,relative):IsolatedGameTestArea.spawnVillager(h,relative,offset);
        v.setNoAi(true);v.setAge(0);
        check(ResidenceData.get(l).link(l,home,v).equals("ok"),"residence link");v.setPos(p.getX()+.5,p.getY(),p.getZ()+1.5);
        var player=WorkerActor.get(l,new GameProfile(UUID.randomUUID(),"IndustryTest"));player.setPos(p.getX()+.5,p.getY(),p.getZ()+1.5);
        var s=((WorkBlockEntity)l.getBlockEntity(p)).station();s.setItem(31,new ItemStack(Items.EMERALD,EmploymentConfig.cost(profession.sector)));
        beforeHire.accept(p);
        String result=Employment.hire(player,s,v.getUUID(),profession);
        check(result.equals("ok"),"hire "+profession+": "+result+" at "+p+"; worker loaded="+(l.getEntity(v.getUUID())==v));
        return new F(l,s,v,p);
    }
    private static void step(F f,int n){for(int i=0;i<n;i++)IndustrialWork.tick(f.l,f.s);}
    private static int count(F f,Item item){int n=0;for(int i=0;i<27;i++)if(f.s.getItem(i).is(item))n+=f.s.getItem(i).getCount();return n;}
    private static int index(F f,BlockPos p){int size=IndustrialRules.size(f.l,f.s),r=size/2;return ((p.getZ()-f.p.getZ()+r)*size+p.getX()-f.p.getX()+r)*5+p.getY()-f.p.getY()+(f.s.profession==Profession.FARMER?-1:2);}
    private static BlockPos crop(F f,BlockState state){BlockPos p=f.p.east().above();f.l.setBlock(p.below(),Blocks.FARMLAND.defaultBlockState(),3);f.l.setBlock(p,state,3);f.v.setPos(p.getX()+.5,p.getY(),p.getZ()+.5);return p;}
    private static void level(F f,int level,long xp){WorkforceData.get(f.l).setProgress(f.v.getUUID(),f.s.profession.id(),level,xp);}
    private static <T extends Animal>T animal(F f,EntityType<T> type,boolean baby){var a=type.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);a.setPos(f.p.getX()+1.5,f.p.getY()+(IndustrialRules.husbandry(f.s.profession)?1:0),f.p.getZ()+.5);a.setNoAi(true);a.setAge(baby?-24000:0);a.getPersistentData().store("KCIndustryStation",net.minecraft.core.UUIDUtil.CODEC, f.s.id);f.l.addFreshEntity(a);return a;}

    private static F resourcePen(GameTestHelper h, Profession role) {
        var f = fixture(h, role, 5, post -> {});
        for (var p : BlockPos.betweenClosed(f.p.offset(-4,0,-4), f.p.offset(4,0,4))) {
            if (!p.equals(f.p)) f.l.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
        }
        f.v.setPos(Vec3.atBottomCenterOf(f.p.south().above()));
        return f;
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=950,environment="residenciasaldeoes:batch/audit_armadillo")
    public static void audit_breeder_collects_one_native_armadillo_scute(GameTestHelper h) {
        var f=resourcePen(h,Profession.BREEDER);
        configure(f,HerdQuotas.Species.ARMADILLO,1);
        var animal=penAnimal(f,EntityType.ARMADILLO,f.p.east());
        animal.setNoAi(true);
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(()->check(ButcherWork.recordedAnimalCount(f.s)==1,"Armadillo admission"))
            .thenExecute(()->{
                check(animal.brushOffScute(f.v,new ItemStack(Items.BRUSH)),"Native armadillo brush action");
                var drops=f.l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,animal.getBoundingBox().inflate(3),
                        entity->entity.getItem().is(Items.ARMADILLO_SCUTE));
                check(drops.size()==1&&drops.getFirst().getItem().getCount()==1,"Armadillo did not drop exactly one scute");
                drops.getFirst().setDeltaMovement(Vec3.ZERO);
                animal.setPos(Vec3.atBottomCenterOf(f.p.north(2).above()));
            }).thenWaitUntil(()->check(animal.isAlive()&&count(f,Items.ARMADILLO_SCUTE)==1,"Armadillo scute pickup"))
            .thenExecute(()->f.v.setNoAi(true)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=950,environment="residenciasaldeoes:batch/audit_mooshroom")
    public static void audit_breeder_fills_a_real_bowl_from_a_mooshroom(GameTestHelper h) {
        var f=resourcePen(h,Profession.BREEDER);
        configure(f,HerdQuotas.Species.MOOSHROOM,1);
        var animal=penAnimal(f,EntityType.MOOSHROOM,f.p.east());
        animal.setNoAi(true);
        f.s.setItem(0,new ItemStack(Items.BOWL));
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(()->check(animal.isAlive()&&count(f,Items.MUSHROOM_STEW)==1&&count(f,Items.BOWL)==0,
                "Stew collection failed or did not consume a bowl")).thenExecute(()->f.v.setNoAi(true)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=950,environment="residenciasaldeoes:batch/audit_sheep")
    public static void audit_breeder_shears_a_living_sheep(GameTestHelper h) {
        var f=resourcePen(h,Profession.BREEDER);
        configure(f,HerdQuotas.Species.SHEEP,1);
        var animal=penAnimal(f,EntityType.SHEEP,f.p.east());
        animal.setColor(net.minecraft.world.item.DyeColor.LIGHT_BLUE);
        animal.setNoAi(true);
        f.s.setItem(0,new ItemStack(Items.SHEARS));
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(()->check(animal.isAlive()&&animal.isSheared()&&count(f,Items.LIGHT_BLUE_WOOL)>0
                &&java.util.stream.IntStream.range(0,27).mapToObj(f.s::getItem).anyMatch(tool->tool.is(Items.SHEARS)&&tool.getDamageValue()>0),
                "Breeder sheared="+animal.isSheared()+" wool="+count(f,Items.LIGHT_BLUE_WOOL)+" data="+f.s.industry
                +" stock="+java.util.stream.IntStream.range(0,27).mapToObj(f.s::getItem).filter(stack->!stack.isEmpty()).toList()))
                .thenExecute(()->f.v.setNoAi(true)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1250,environment="residenciasaldeoes:batch/audit_panda")
    public static void audit_butcher_keeps_panda_quota_and_collects_native_bamboo(GameTestHelper h) {
        var f=resourcePen(h,Profession.BUTCHER);
        configure(f,HerdQuotas.Species.PANDA,1);
        var parent=penAnimal(f,EntityType.PANDA,f.p.west(2));
        parent.setNoAi(true);
        f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.IRON_AXE));
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(()->check(ButcherWork.recordedAnimalCount(f.s)==1,"Panda quota not established"))
                .thenExecute(()->{
                    var surplus=penAnimal(f,EntityType.PANDA,f.p.east(2));
                    surplus.setNoAi(true);
                }).thenWaitUntil(()->check(parent.isAlive()&&count(f,Items.BAMBOO)>0&&ButcherWork.recordedAnimalCount(f.s)==1,
                        "Native bamboo not obtained from surplus, or permanent panda lost"))
                .thenExecute(()->f.v.setNoAi(true)).thenSucceed();
    }

    private static void configure(F f,HerdQuotas.Species species,int units){
        for(int i=0;i<units;i++)check(HerdQuotas.adjust(f.l,f.s,species,1),"Herd configuration rejected: "+species);
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/farmer_wooden_hoe")
    public static void farmer_crafts_a_wooden_hoe_from_one_owned_log_and_keeps_two_sticks(GameTestHelper h) {
        var f=fixture(h,Profession.FARMER);
        step(f,1);
        check(f.s.getItem(EmploymentData.TOOL).isEmpty(),"No wood produced a tool");
        f.s.setItem(0,new ItemStack(Items.OAK_LOG,3));
        step(f,1);
        check(f.s.getItem(EmploymentData.TOOL).is(Items.WOODEN_HOE)
            &&count(f,Items.OAK_LOG)==2&&count(f,Items.STICK)==2,"The hoe did not cost exactly one log");
        step(f,1);
        check(count(f,Items.OAK_LOG)==2&&count(f,Items.STICK)==2,"An equipped hoe caused extra consumption");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=360,environment="residenciasaldeoes:batch/farmer_hoe_supplier")
    public static void farmer_walks_to_a_linked_collector_for_one_log(GameTestHelper h) {
        var isolated=new IsolatedGameTestArea(h,new BlockPos(8192,0,-8192));
        isolated.whenReady(h,()->{
            var f=fixture(h,Profession.FARMER,34,isolated.offset,post->{});
            var supply=f.p.east(11);
            for(var floor:BlockPos.betweenClosed(f.p.offset(-3,0,-3),supply.offset(3,0,4)))
                if(!floor.equals(f.p))f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
            f.l.setBlockAndUpdate(supply,WorkModule.PROFESSIONAL.get(Profession.COLLECTOR).get().defaultBlockState());
            var source=((WorkBlockEntity)f.l.getBlockEntity(supply)).station();
            var chest=bindOverlapBarrel(f.l,source,supply.south().above());
            chest.setItem(0,new ItemStack(Items.SPRUCE_LOG,4));
            f.v.setPos(Vec3.atBottomCenterOf(f.p.south().above()));
            check(f.v.distanceToSqr(Vec3.atCenterOf(chest.getBlockPos()))>9,"Farmer started at the chest");
            f.v.setNoAi(false);
            h.startSequence().thenWaitUntil(()->{
                check(chest.countItem(Items.SPRUCE_LOG)==3,"The bound collector did not supply a log");
                check(f.v.distanceToSqr(Vec3.atCenterOf(chest.getBlockPos()))<=9,"The farmer withdrew remotely");
            }).thenWaitUntil(()->check(f.s.getItem(EmploymentData.TOOL).is(Items.WOODEN_HOE)
                &&count(f,Items.SPRUCE_LOG)==0&&count(f,Items.STICK)==2,"The farmer did not craft from the delivered log"))
                .thenExecute(()->{f.v.setNoAi(true);isolated.release();}).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/kc177_exact_tool_recipes")
    public static void wooden_tools_use_vanilla_ingredients_and_preserve_intermediates(GameTestHelper h) {
        var f=fixture(h,Profession.LUMBERJACK);
        var tool=br.com.kraftcity.industry.WorkerTools.Tool.AXE;
        var compatible=(java.util.function.Predicate<ItemStack>)(stack->stack.is(net.minecraft.tags.ItemTags.AXES));
        f.s.setItem(0,new ItemStack(Items.SPRUCE_LOG));
        var result=br.com.kraftcity.industry.WorkerTools.obtain(f.l,f.s,f.v,tool,compatible,"lumberjack_craft_axe");
        check(result==br.com.kraftcity.industry.WorkerTools.Result.UNAVAILABLE
                &&count(f,Items.SPRUCE_LOG)==1&&f.s.getItem(EmploymentData.TOOL).isEmpty(),
                "One log cannot make both three boards and two sticks");
        f.s.setItem(1,new ItemStack(Items.OAK_PLANKS));
        result=br.com.kraftcity.industry.WorkerTools.obtain(f.l,f.s,f.v,tool,compatible,"lumberjack_craft_axe");
        check(result==br.com.kraftcity.industry.WorkerTools.Result.READY
                &&count(f,Items.SPRUCE_LOG)==0&&count(f,Items.OAK_PLANKS)==0
                &&count(f,Items.SPRUCE_PLANKS)==0&&count(f,Items.STICK)==2
                &&f.s.getItem(EmploymentData.TOOL).is(Items.WOODEN_AXE),"Axe recipe lost or duplicated inputs");
        f.s.setItem(EmploymentData.TOOL,ItemStack.EMPTY);
        f.s.setItem(1,new ItemStack(Items.IRON_AXE));
        f.s.setItem(2,new ItemStack(Items.OAK_LOG,2));
        br.com.kraftcity.industry.WorkerTools.obtain(f.l,f.s,f.v,tool,compatible,"lumberjack_craft_axe");
        check(f.s.getItem(EmploymentData.TOOL).is(Items.IRON_AXE)&&count(f,Items.OAK_LOG)==2,
                "Crafted a wooden tool despite the better spare");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/kc177_rod_and_shovel")
    public static void shared_rod_and_shovel_respect_thread_and_save_exact_leftovers(GameTestHelper h) {
        var f=fixture(h,Profession.FISHERMAN);
        f.s.setItem(0,new ItemStack(Items.OAK_LOG,3));
        f.s.setItem(EmploymentData.INPUT_B,new ItemStack(Items.STRING));
        var rod=br.com.kraftcity.industry.WorkerTools.Tool.ROD;
        var compatible=(java.util.function.Predicate<ItemStack>)(stack->stack.getItem() instanceof FishingRodItem);
        br.com.kraftcity.industry.WorkerTools.obtain(f.l,f.s,f.v,rod,compatible,"fisher_craft_rod");
        check(f.s.getItem(EmploymentData.TOOL).isEmpty()&&count(f,Items.OAK_LOG)==3
                &&f.s.getItem(EmploymentData.INPUT_B).getCount()==1,"Consumed wood without two strings");
        f.s.setItem(EmploymentData.INPUT_B,new ItemStack(Items.STRING,2));
        br.com.kraftcity.industry.WorkerTools.obtain(f.l,f.s,f.v,rod,compatible,"fisher_craft_rod");
        var saved=EmploymentData.load(EmploymentData.get(f.l).save(new CompoundTag())).station(f.s.id);
        check(saved.getItem(EmploymentData.TOOL).is(Items.FISHING_ROD)&&saved.countItem(Items.STICK)==1
                &&saved.countItem(Items.OAK_PLANKS)==2&&saved.countItem(Items.OAK_LOG)==2
                &&saved.countItem(Items.STRING)==0,"Rod or leftover totals changed across serialization");
        f.s.setItem(EmploymentData.TOOL,ItemStack.EMPTY);
        f.s.setItem(EmploymentData.INPUT_B,new ItemStack(Items.STICK));
        br.com.kraftcity.industry.WorkerTools.obtain(f.l,f.s,f.v,br.com.kraftcity.industry.WorkerTools.Tool.SHOVEL,
                stack->stack.is(net.minecraft.tags.ItemTags.SHOVELS),"test_shovel");
        check(f.s.getItem(EmploymentData.TOOL).is(Items.WOODEN_SHOVEL)
                &&f.s.countItem(Items.STICK)==0&&f.s.countItem(Items.OAK_PLANKS)==1
                &&f.s.countItem(Items.OAK_LOG)==2,"Shovel recipe did not reuse two sticks and a board");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1800,environment="residenciasaldeoes:batch/kc177_days_and_tools")
    public static void farmer_resumes_two_workdays_after_supplier_trips_and_sleep(GameTestHelper h) {
        var area=new IsolatedGameTestArea(h,new BlockPos(38912,0,32768));
        area.whenReady(h,()->{
            var f=fixture(h,Profession.FARMER,30,area.offset,post->{});
            f.l.setRainLevel(0);
            f.l.setThunderLevel(0);
            var home=ResidenceData.get(f.l).owner(f.v.getUUID()).pos;
            var supply=f.p.east(12);
            for(var floor:BlockPos.betweenClosed(home.offset(-2,0,-2),supply.offset(2,0,4)))
                if(!floor.equals(home)&&!floor.equals(f.p))f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
            f.l.setBlockAndUpdate(supply,WorkModule.PROFESSIONAL.get(Profession.COLLECTOR).get().defaultBlockState());
            var source=((WorkBlockEntity)f.l.getBlockEntity(supply)).station();
            var chest=bindOverlapBarrel(f.l,source,supply.south().above());
            chest.setItem(0,new ItemStack(Items.SPRUCE_LOG,3));
            var crop=f.p.east().above();
            var cropState=Blocks.POTATOES.defaultBlockState().setValue(CropBlock.AGE,7);
            f.l.setBlockAndUpdate(crop.below(),Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE,7));
            f.l.setBlockAndUpdate(crop,cropState);
            var bed=home.east().above();
            var foot=br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.WHITE).defaultBlockState().setValue(BedBlock.FACING,Direction.EAST);
            f.l.setBlockAndUpdate(bed,foot);
            f.l.setBlockAndUpdate(bed.east(),foot.setValue(BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.HEAD));
            f.v.setPos(Vec3.atBottomCenterOf(f.p.south().above()));
            f.v.setNoAi(false);
            h.startSequence().thenWaitUntil(()->{
                check(chest.countItem(Items.SPRUCE_LOG)==2
                        &&f.v.distanceToSqr(Vec3.atCenterOf(chest.getBlockPos()))<4,"waiting for first supplier visit");
            }).thenWaitUntil(()->{
                check(f.s.getItem(EmploymentData.TOOL).is(Items.WOODEN_HOE)
                        &&!f.l.getBlockState(crop).equals(cropState)
                        &&IndustrialWork.area(f.l,f.s).contains(f.v.position().add(0,.125,0)),
                        "farmer did not resume harvest after the first trip: "+f.v.position()+" "+f.s.industry);
            }).thenExecute(()->br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 14000)).thenWaitUntil(()->{
                check(f.v.isSleeping(),"farmer did not sleep between workdays: "+f.v.position());
            }).thenExecute(()->{
                f.s.setItem(EmploymentData.TOOL,ItemStack.EMPTY);
                f.l.setBlockAndUpdate(crop,cropState);
                br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 25200);
            }).thenWaitUntil(()->{
                check(!f.v.isSleeping()&&chest.countItem(Items.SPRUCE_LOG)==1
                        &&f.s.getItem(EmploymentData.TOOL).is(Items.WOODEN_HOE)
                        &&!f.l.getBlockState(crop).equals(cropState)
                        &&IndustrialWork.area(f.l,f.s).contains(f.v.position().add(0,.125,0)),
                        "farmer did not withdraw and resume again after dawn: "+f.v.position()+" "+f.s.industry);
                check(f.s.worker.equals(f.v.getUUID())&&count(f,Items.STICK)==0&&count(f,Items.SPRUCE_PLANKS)==2,
                        "employment or leftovers changed across the two trips");
            }).thenExecute(()->{f.v.setNoAi(true);area.release();}).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1750,environment="residenciasaldeoes:batch/kc177_soldier_weapon")
    public static void soldier_fetches_only_the_wood_needed_and_returns_before_equipping(GameTestHelper h) {
        var area=new IsolatedGameTestArea(h,new BlockPos(40960,0,32768));
        var post=h.absolutePos(new BlockPos(8,32,8)).offset(area.offset);
        for(int x=0;x<=64;x+=16)area.include(post.east(x));
        area.whenReady(h,()->{
            var f=fixture(h,Profession.SOLDIER,30,area.offset,unused->{});
            var supply=f.p.east(54);
            for(var floor:BlockPos.betweenClosed(f.p.offset(-2,0,-2),supply.offset(2,0,2)))
                if(!floor.equals(f.p))f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
            f.l.setBlockAndUpdate(supply,WorkModule.PROFESSIONAL.get(Profession.COLLECTOR).get().defaultBlockState());
            var source=((WorkBlockEntity)f.l.getBlockEntity(supply)).station();
            var chest=bindOverlapBarrel(f.l,source,supply.south().above());
            chest.setItem(0,new ItemStack(Items.SPRUCE_LOG,4));
            f.v.setPos(Vec3.atBottomCenterOf(f.p.south().above()));
            f.v.setNoAi(false);
            h.startSequence().thenWaitUntil(()->{
                check(chest.countItem(Items.SPRUCE_LOG)==3
                        &&f.v.distanceToSqr(Vec3.atCenterOf(chest.getBlockPos()))<4
                        &&f.s.equipment.getItem(0).isEmpty(),"soldier did not physically withdraw one log: "+f.v.position());
            }).thenWaitUntil(()->{
                check(f.s.equipment.getItem(0).is(Items.WOODEN_SWORD)&&f.v.getMainHandItem().is(Items.WOODEN_SWORD)
                        &&f.v.distanceToSqr(Vec3.atCenterOf(f.p))<=9,"soldier did not return and equip: "+f.v.position());
                check(chest.countItem(Items.SPRUCE_LOG)==3&&count(f,Items.SPRUCE_LOG)==0&&count(f,Items.STICK)==3,
                        "sword ingredients or leftovers did not balance");
            }).thenExecute(()->{f.v.setNoAi(true);area.release();}).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=200,environment="residenciasaldeoes:batch/butcher_unrestricted_pickup")
    public static void butcher_collects_more_than_five_meats_on_the_same_day(GameTestHelper h){
        var f=fixture(h,Profession.BUTCHER);
        for(var at:BlockPos.betweenClosed(f.p.offset(-3,0,-3),f.p.offset(3,0,3)))
            if(!at.equals(f.p))f.l.setBlockAndUpdate(at,Blocks.STONE.defaultBlockState());
        f.v.setPos(Vec3.atBottomCenterOf(f.p.south().above()));
        f.v.setNoAi(false);
        var beef=looseMeat(f,f.p.south(2).above(),Items.BEEF,3);
        var mutton=looseMeat(f,f.p.south().east().above(),Items.MUTTON,2);
        var pork=looseMeat(f,f.p.south().west().above(),Items.PORKCHOP,3);
        h.startSequence().thenWaitUntil(()->{
            check(count(f,Items.BEEF)==3&&count(f,Items.MUTTON)==2&&count(f,Items.PORKCHOP)==3,
                "Butcher did not collect all eight meats on the same day at "+f.v.position()+" stock="
                    +count(f,Items.BEEF)+"/"+count(f,Items.MUTTON)+"/"+count(f,Items.PORKCHOP));
            check(!beef.isAlive()&&!mutton.isAlive()&&!pork.isAlive(),"The world still has counted drops");
        }).thenExecute(()->f.v.setNoAi(true)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=220,environment="residenciasaldeoes:batch/butcher_collection_margin")
    public static void butcher_collects_only_the_one_block_margin_after_using_the_opening(GameTestHelper h){
        exerciseCollectionMargin(h,Profession.BUTCHER,Items.BEEF);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=220,environment="residenciasaldeoes:batch/breeder_collection_margin")
    public static void breeder_collects_only_the_one_block_margin_after_using_the_opening(GameTestHelper h){
        exerciseCollectionMargin(h,Profession.BREEDER,Items.EGG);
    }

    private static void exerciseCollectionMargin(GameTestHelper h,Profession profession,Item item){
        var f=fixture(h,profession,27,post->{});
        for(var cell:BlockPos.betweenClosed(f.p.offset(-7,0,-7),f.p.offset(7,0,7)))
            if(!cell.equals(f.p)&&!f.l.getBlockState(cell).is(ResidenciasDosAldeoes.ANCHOR.get()))
                f.l.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
        var wall=f.p.east(3).above();
        for(var cell:BlockPos.betweenClosed(wall.north(2),wall.south(2).above(2)))
            f.l.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
        var start=Vec3.atBottomCenterOf(wall.west());
        f.v.setPos(start);
        f.v.setNoAi(false);
        var near=looseMeat(f,wall.east(),item,2);
        var far=looseMeat(f,wall.east(2),item,3);
        h.startSequence().thenIdle(10).thenExecute(()->check(near.isAlive()&&count(f,item)==0,
                "Pickup reached through the wall"))
            .thenWaitUntil(()->check(!near.isAlive()&&count(f,item)==2&&f.v.distanceToSqr(start)>4,
                "The worker did not route to the one-block margin: "+f.v.position()))
            .thenIdle(25).thenExecute(()->{
                check(far.isAlive()&&far.getItem().getCount()==3&&count(f,item)==2,"Two-block margin was collected or duplicated");
                check(IndustrialWork.area(f.l,f.s).getXsize()==7,"Pickup changed the work area");
                f.v.setNoAi(true);
            }).thenSucceed();
    }

    private static ItemEntity looseMeat(F f,BlockPos pos,Item item,int units){
        var at=Vec3.atBottomCenterOf(pos);
        var drop=new ItemEntity(f.l,at.x,at.y,at.z,new ItemStack(item,units));
        drop.setDeltaMovement(Vec3.ZERO);
        check(f.l.addFreshEntity(drop),"Could not place the loose meat");
        return drop;
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=60,environment="residenciasaldeoes:batch/residential_route_preference")
    public static void professional_path_prefers_exterior_and_keeps_required_residential_access(GameTestHelper h){
        var f=fixture(h,Profession.COLLECTOR);
        var home=f.p.west();
        var start=home.west(6).above();
        var destination=home.east(6).above();
        for(var floor:BlockPos.betweenClosed(home.offset(-7,0,-4),home.offset(7,0,4)))
            if(!floor.equals(home)&&!floor.equals(f.p))f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        f.v.setPos(Vec3.atBottomCenterOf(start));
        f.v.setOnGround(true);
        var navigation=f.v.getNavigation();
        var vanilla=navigation.createPath(destination,0);
        check(vanilla!=null&&vanilla.canReach()&&ResidentialRoutes.prefersExterior(f.l,f.v),"Straight route fixture");
        // Register a residence across the original path, keeping the professional post in place.
        var homes=ResidenceData.get(f.l);
        f.l.setBlockAndUpdate(home,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
        var overlap=homes.home(f.l,home);
        var detour=navigation.createPath(destination,0);
        check(detour!=null&&detour.canReach()&&ResidentialRoutes.exposure(f.l,detour)==0
            &&ResidentialRoutes.exposure(f.l,vanilla)>0,"Worker did not take the nearby exterior route, direct exposure="+ResidentialRoutes.exposure(f.l,vanilla)
                +", chosen="+(detour==null?"missing":detour.canReach()+" / "+ResidentialRoutes.exposure(f.l,detour)
                    +" via "+java.util.stream.IntStream.range(0,detour.getNodeCount())
                        .mapToObj(i->detour.getNode(i).asBlockPos().toShortString()).toList()));
        check(homes.setSize(overlap,5)&&ResidentialRoutes.inside(f.l,home.offset(2,1,2)),
            "Residential index did not refresh after resizing");
        for(var wall:List.of(home.north(),home.south()))
            for(var floor:BlockPos.betweenClosed(wall.west(7),wall.east(7)))
                for(int y=1;y<=3;y++)f.l.setBlockAndUpdate(floor.above(y),Blocks.STONE.defaultBlockState());
        var gatePos=home.east().above();
        f.l.setBlockAndUpdate(gatePos,Blocks.OAK_FENCE_GATE.defaultBlockState()
            .setValue(FenceGateBlock.FACING,Direction.EAST));
        var required=navigation.createPath(destination,0);
        check(required!=null&&required.canReach()&&ResidentialRoutes.exposure(f.l,required)>0,
            "The only available route through the residence and its closed gate was blocked");
        var access=navigation.createPath(home.above(),0);
        check(access!=null&&access.canReach()&&access.getTarget().equals(home.above()),
            "A legitimate destination in the residence was blocked");
        homes.unlinkAll(f.l.dimension(),home);
        check(!ResidentialRoutes.inside(f.l,home.above()),"Removed residence stayed in the index");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=60,environment="residenciasaldeoes:batch/residential_idle_preference")
    public static void idle_workers_prefer_free_cells_and_keep_work_in_fully_overlapping_areas(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        for(var soil:BlockPos.betweenClosed(f.p.offset(-2,0,-2),f.p.offset(2,0,2)))
            if(!soil.equals(f.p))f.l.setBlockAndUpdate(soil,Blocks.STONE.defaultBlockState());
        var residence=f.p.east(2);
        f.l.setBlockAndUpdate(residence,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
        var anchor=(br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)f.l.getBlockEntity(residence);
        var start=f.p.above();
        f.v.setPos(Vec3.atBottomCenterOf(start));
        f.v.setOnGround(true);
        f.v.setNoAi(false);
        f.v.getRandom().setSeed(2L);
        IndustrialIdle.tick(f.l,f.s,f.v);
        var path=f.v.getNavigation().getPath();
        check(path!=null&&path.canReach()&&!ResidentialRoutes.inside(f.l,path.getTarget())
                &&IndustrialWork.area(f.l,f.s).contains(Vec3.atBottomCenterOf(path.getTarget())),
            "Idle farmer did not find exterior ground in the overlap");
        IndustrialIdle.interrupt(f.v);
        check(anchor.setDimensions(11, 11),"Whole-area overlap fixture");
        IndustrialIdle.tick(f.l,f.s,f.v);
        check(f.v.getNavigation().isDone(),"Idle worker chose residential ground when all destinations overlap");
        var work=f.p.west().above();
        var workRoute=f.v.getNavigation().createPath(work,0);
        check(workRoute!=null&&workRoute.canReach()&&ResidentialRoutes.inside(f.l,work),
            "Fully overlapping work area became inaccessible");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void farmer_mature_only_replants_same_species_and_progresses_at_25_50_75_100(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);f.s.setItem(27,new ItemStack(Items.NETHERITE_HOE));f.s.setItem(0,new ItemStack(Items.WHEAT_SEEDS,64));
        BlockPos p=crop(f,Blocks.WHEAT.defaultBlockState());step(f,1);check(count(f,Items.WHEAT)==0,"immature crop harvested");
        for(int i=1;i<=100;i++){
            f.l.setBlock(p,Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE,7),3);f.s.industry.putInt("cursor",index(f,p));step(f,1);
            check(f.l.getBlockState(p).is(Blocks.WHEAT)&&f.l.getBlockState(p).getValue(CropBlock.AGE)==0,"crop not replanted #"+i);
            var progress=WorkforceData.get(f.l).progress(f.v.getUUID(),Profession.FARMER.id());check(progress.xp()==i,"harvest xp #"+i);
            step(f,3);
            if(i%25==0)check(progress.level()==Math.min(5,1+i/25),"wrong level threshold #"+i);
        }
        check(IndustrialRules.size(f.l,f.s)==5,"level progression changed the chosen area");h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void farmer_automatic_inputs_irrigation_and_no_source_water(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);f.s.setItem(0,new ItemStack(Items.IRON_HOE));f.s.setItem(1,new ItemStack(Items.BONE_MEAL,8));f.s.setItem(2,new ItemStack(Items.WATER_BUCKET));
        var p=crop(f,Blocks.WHEAT.defaultBlockState());step(f,1);
        check(f.s.getItem(27).is(Items.IRON_HOE)&&f.s.getItem(28).is(Items.BONE_MEAL)&&f.s.getItem(30).is(Items.WATER_BUCKET),"input migration");
        check(f.s.getItem(28).getCount()==7,"bone meal not consumed exactly once");check(Irrigation.hydrates(f.l,p.below()),"hydration missing");
        level(f,5,100);
        for(int size:new int[]{5,13,7,11,9,5}){
            int edge=size/2;
            check(IndustrialRules.selectSize(f.l,f.s,size),"irrigation size "+size);
            check(Irrigation.hydrates(f.l,f.p.offset(edge,0,edge))
                &&Irrigation.hydrates(f.l,f.p.offset(-edge,2,-edge))
                &&!Irrigation.hydrates(f.l,f.p.offset(edge+1,0,0))
                &&!Irrigation.hydrates(f.l,f.p.offset(0,3,0)),"incorrect irrigation boundary for "+size);
        }
        check(f.l.getFluidState(f.p).isEmpty(),"created water source");
        f.s.setItem(30,ItemStack.EMPTY);check(!Irrigation.hydrates(f.l,p.below()),"ghost irrigation");h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void farmer_sows_soil_but_leaves_dirt_path_in_zigzag(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        var pathBlocks=List.of(f.p.north(),f.p.south());
        var soils=List.of(f.p.east(),f.p.west(),f.p.south().east());
        for(var pos:pathBlocks)f.l.setBlockAndUpdate(pos,Blocks.DIRT_PATH.defaultBlockState());
        for(int i=0;i<soils.size();i++)f.l.setBlockAndUpdate(soils.get(i),
            List.of(Blocks.DIRT,Blocks.GRASS_BLOCK,Blocks.FARMLAND).get(i).defaultBlockState());
        f.s.setItem(0,new ItemStack(Items.WHEAT_SEEDS,12));
        f.s.setItem(27,new ItemStack(Items.IRON_HOE));
        f.s.setItem(30,new ItemStack(Items.WATER_BUCKET));
        for(var pos:soils){
            var feet=Vec3.atBottomCenterOf(pos.above());
            f.v.setPos(feet.x,feet.y,feet.z);
            step(f,8);
            check(f.l.getBlockState(pos).is(Blocks.FARMLAND)&&f.l.getBlockState(pos.above()).is(Blocks.WHEAT),
                "Valid plot remained unplanted: "+pos);
        }
        for(var pos:pathBlocks){
            var feet=Vec3.atBottomCenterOf(pos.above());
            f.v.setPos(feet.x,feet.y,feet.z);
            step(f,12);
            check(f.l.getBlockState(pos).is(Blocks.DIRT_PATH)&&f.l.isEmptyBlock(pos.above()),"Dirt path was cultivated");
        }
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/farmer_hoe_permissions")
    public static void farmer_prepares_coarse_and_rooted_soil_and_respects_hoe_protection(GameTestHelper h){
        // The adjacent structure's builder can retain a protected job at ground level.
        var f=fixture(h,Profession.FARMER,48,post->{});
        f.l.setRainLevel(0);
        f.l.setThunderLevel(0);
        var coarse=f.p.east();
        var rooted=f.p.west();
        var covered=f.p.north();
        var protectedSoil=f.p.south();
        var outside=f.p.east(3);
        for(var soil:List.of(covered,protectedSoil,outside))f.l.setBlockAndUpdate(soil,Blocks.DIRT.defaultBlockState());
        f.l.setBlockAndUpdate(coarse,Blocks.COARSE_DIRT.defaultBlockState());
        f.l.setBlockAndUpdate(rooted,Blocks.ROOTED_DIRT.defaultBlockState());
        f.l.setBlockAndUpdate(covered.above(),Blocks.CHEST.defaultBlockState());
        var hoe=new ItemStack(Items.IRON_HOE);
        f.s.setItem(EmploymentData.TOOL,hoe);
        f.s.setItem(0,new ItemStack(Items.WHEAT_SEEDS,2));
        var deny = br.com.kraftcity.test.ForgeFixtures.veto(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock.class, event -> { return event.getPos().equals(protectedSoil); });
        try{
            f.v.setPos(Vec3.atBottomCenterOf(protectedSoil.above()));
            step(f,6);
            check(f.l.getBlockState(protectedSoil).is(Blocks.DIRT)&&hoe.getDamageValue()==0,
                "Cancelled hoe modification changed the soil or wore the hoe");
            for(var soil:List.of(coarse,rooted)){
                f.v.setPos(Vec3.atBottomCenterOf(soil.above()));
                step(f,12);
                check(f.l.getBlockState(soil).is(Blocks.FARMLAND)&&f.l.getBlockState(soil.above()).is(Blocks.WHEAT),
                    "Soil was not prepared and planted: "+soil);
            }
            check(hoe.getDamageValue()==6,"Expected four uses at 1.5 durability per use for a level-one farmer");
            check(f.l.getBlockState(covered).is(Blocks.DIRT)&&f.l.getBlockState(covered.above()).is(Blocks.CHEST)
                &&f.l.getBlockState(outside).is(Blocks.DIRT),"Farmer cultivated covered or out-of-area dirt");
        }finally{
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(deny);
        }
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void farmer_legacy_input_is_saved_until_stock_has_room(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        for(int i=0;i<EmploymentData.COMMON;i++)f.s.setItem(i,new ItemStack(Items.STONE,64));
        f.s.setItem(EmploymentData.INPUT_B,new ItemStack(Items.BEETROOT_SEEDS,7));
        IndustrialWork.restoreFarmerInput(f.s);
        var saved=EmploymentData.get(f.l).save(new net.minecraft.nbt.CompoundTag());
        var restored=EmploymentData.load(saved).station(f.s.id);
        check(restored.getItem(EmploymentData.INPUT_B).getCount()==7,"Full stock lost the legacy slot after save");
        restored.setItem(0,ItemStack.EMPTY);
        IndustrialWork.restoreFarmerInput(restored);
        IndustrialWork.restoreFarmerInput(restored);
        check(restored.getItem(0).is(Items.BEETROOT_SEEDS)&&restored.getItem(0).getCount()==7
            &&restored.getItem(EmploymentData.INPUT_B).isEmpty(),"Legacy stock was lost or duplicated");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=60,environment="residenciasaldeoes:batch/farmer_yield_subproducts")
    public static void wooden_hoe_yield_keeps_potato_subproducts_and_replanting(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        var potatoes=(CropBlock)Blocks.POTATOES;
        var mature=potatoes.getStateForAge(potatoes.getMaxAge());
        var target=crop(f,mature);
        var neighbor=target.south();
        var immature=potatoes.getStateForAge(2);
        f.l.setBlockAndUpdate(neighbor.below(),Blocks.FARMLAND.defaultBlockState());
        f.l.setBlockAndUpdate(neighbor,immature);
        f.s.setItem(30,new ItemStack(Items.WATER_BUCKET));
        int trials=0;
        for(int i=0;i<800&&count(f,Items.POISONOUS_POTATO)==0;i++){
            f.s.setItem(27,new ItemStack(Items.WOODEN_HOE));
            f.l.setBlockAndUpdate(target,mature);
            step(f,4);
            check(f.l.getBlockState(target)==potatoes.getStateForAge(0),"a potato was not reserved for replanting");
            check(f.l.getBlockState(neighbor)==immature,"harvesting potatoes changed the adjacent crop");
            check(count(f,Items.POTATO)==++trials,"wooden hoe did not credit exactly one product");
        }
        check(count(f,Items.POISONOUS_POTATO)==1,"vanilla poisonous-potato subproduct was not retained");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void farmer_never_tills_without_seed_and_preserves_full_inventory_harvest(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);f.s.setItem(27,new ItemStack(Items.IRON_HOE));BlockPos p=f.p.east().above();f.l.setBlock(p.below(),Blocks.DIRT.defaultBlockState(),3);step(f,30);
        check(f.l.getBlockState(p.below()).is(Blocks.DIRT),"tilled without plantables");
        p=crop(f,Blocks.CARROTS.defaultBlockState().setValue(CropBlock.AGE,7));for(int i=0;i<EmploymentData.COMMON;i++)f.s.setItem(i,new ItemStack(Items.STONE,64));
        step(f,1);check(f.l.getBlockState(p).getValue(CropBlock.AGE)==7,"lost crop when full");h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=390,environment="residenciasaldeoes:batch/butcher_herd")
    public static void butcher_slaughters_unlinked_surplus_adults_and_preserves_babies(GameTestHelper h){
        var f=butcherPen(h);
        configure(f,HerdQuotas.Species.COW,2);
        f.s.setItem(27,new ItemStack(Items.IRON_AXE));
        var cows=new ArrayList<Cow>();
        for(int i=0;i<4;i++){
            var cow=penAnimal(f,net.minecraft.world.entity.EntityType.COW,f.p.south(2).east(i%3-1));
            cow.setNoAi(true);
            cows.add(cow);
        }
        cows.get(3).setBaby(true);
        h.runAfterDelay(270,()->{
            check(cows.subList(0,3).stream().filter(Cow::isAlive).count()==2,"Expected only the surplus adult to be slaughtered");
            check(cows.get(3).isAlive()&&cows.get(3).isBaby(),"The calf was slaughtered or replaced");
            check(f.s.industry.getListOrEmpty("butcher_herd").size()==2,"wrong Lv1 capacity");
            h.succeed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=620,environment="residenciasaldeoes:batch/butcher_herd")
    public static void butcher_keeps_an_absent_member_and_preserves_mixed_species(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(34816,0,20480));
        area.whenReady(h,()->exerciseMixedHerd(h,area));
    }

    private static void exerciseMixedHerd(GameTestHelper h, IsolatedGameTestArea area){
        var f=animalPen(fixture(h,Profession.BUTCHER,0,area.offset,post->{}));
        configure(f,HerdQuotas.Species.COW,1);
        configure(f,HerdQuotas.Species.CHICKEN,1);
        var cow=penAnimal(f,net.minecraft.world.entity.EntityType.COW,f.p.south(2).west());
        var chicken=penAnimal(f,net.minecraft.world.entity.EntityType.CHICKEN,f.p.south(2).east());
        cow.setNoAi(true);
        chicken.setNoAi(true);
        f.s.setItem(27,new ItemStack(Items.IRON_AXE));
        f.s.setItem(28,new ItemStack(Items.WHEAT,2));
        var replacement=new Cow[1];
        h.startSequence().thenWaitUntil(()->{
            check(cow.getPersistentData().read("KCHerdWorker", net.minecraft.core.UUIDUtil.CODEC).isPresent()&&chicken.getPersistentData().read("KCHerdWorker", net.minecraft.core.UUIDUtil.CODEC).isPresent(),
                    "mixed pair was not admitted");
        }).thenExecute(()->{
            check(f.s.getItem(EmploymentData.INPUT_B).is(Items.WHEAT)
                &&f.s.getItem(EmploymentData.INPUT_B).getCount()==2&&cow.isAlive()&&chicken.isAlive(),"mixed pair was processed");
            chicken.setPos(Vec3.atBottomCenterOf(f.p.east(5).above()));
        }).thenIdle(50).thenExecute(()->{
            replacement[0]=penAnimal(f,net.minecraft.world.entity.EntityType.COW,f.p.south(2).east());
            replacement[0].setNoAi(true);
        }).thenIdle(250).thenExecute(()->{
            check(chicken.isAlive()&&f.v.getUUID().equals(chicken.getPersistentData().read("KCHerdWorker", net.minecraft.core.UUIDUtil.CODEC).orElseThrow()),
                    "A live animal lost its reserved space outside the pen");
            check(!replacement[0].getPersistentData().read("KCHerdWorker", net.minecraft.core.UUIDUtil.CODEC).isPresent(),"Another cow filled a reserved or different species slot");
            area.release();
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=280,environment="residenciasaldeoes:batch/butcher_herd")
    public static void butcher_overlapping_posts_admit_once_and_ignore_a_pass_through(GameTestHelper h){
        var f=butcherPen(h);
        var secondPos=f.p.east(2);
        f.l.setBlockAndUpdate(secondPos,WorkModule.INDUSTRIAL.get().defaultBlockState());
        var second=((WorkBlockEntity)f.l.getBlockEntity(secondPos)).station();
        var worker=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        worker.setPos(Vec3.atBottomCenterOf(secondPos.south().above()));
        f.l.addFreshEntity(worker);
        var home=ResidenceData.get(f.l).owner(f.v.getUUID()).pos;
        check(ResidenceData.get(f.l).link(f.l,home,worker).equals("ok"),"second butcher residence");
        var player=WorkerActor.get(f.l,new GameProfile(UUID.randomUUID(),"ButcherOverlap"));
        player.setPos(worker.position());
        second.setItem(31,new ItemStack(Items.EMERALD,EmploymentConfig.cost(second.sector)));
        check(Employment.hire(player,second,worker.getUUID(),Profession.BUTCHER).equals("ok"),"second butcher hire");
        configure(f,HerdQuotas.Species.COW,1);
        check(HerdQuotas.adjust(f.l,second,HerdQuotas.Species.COW,1),"Second cow quota");
        var stayed=penAnimal(f,net.minecraft.world.entity.EntityType.COW,f.p.south(2));
        stayed.setNoAi(true);
        var passing=penAnimal(f,net.minecraft.world.entity.EntityType.CHICKEN,f.p.south(2).east());
        passing.setNoAi(true);
        h.runAfterDelay(35,()->passing.setPos(Vec3.atBottomCenterOf(f.p.east(6))));
        h.runAfterDelay(220,()->{
            int firstCount=f.s.industry.getListOrEmpty("butcher_herd").size();
            int secondCount=second.industry.getListOrEmpty("butcher_herd").size();
            check(firstCount+secondCount==1&&stayed.getPersistentData().read("KCHerdWorker", net.minecraft.core.UUIDUtil.CODEC).isPresent(),"overlap granted duplicate or missing ownership");
            check(!passing.getPersistentData().read("KCHerdWorker", net.minecraft.core.UUIDUtil.CODEC).isPresent(),"transient animal registered");
            h.succeed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1100,environment="residenciasaldeoes:batch/butcher_breeding")
    public static void butcher_feeds_pair_and_waits_for_vanilla_birth_and_growth(GameTestHelper h){
        var f=butcherPen(h);
        configure(f,HerdQuotas.Species.COW,2);
        f.s.setItem(27,new ItemStack(Items.IRON_AXE));
        f.s.setItem(28,new ItemStack(Items.WHEAT));
        f.s.setItem(29,new ItemStack(Items.WHEAT));
        var first=penAnimal(f,net.minecraft.world.entity.EntityType.COW,f.p.south(2).west());
        var second=penAnimal(f,net.minecraft.world.entity.EntityType.COW,f.p.south(2));
        var offspring = new ArrayList<Cow>();
        h.startSequence().thenWaitUntil(()->{
            var calves = f.l.getEntitiesOfClass(Cow.class, IndustrialWork.area(f.l,f.s), Cow::isBaby);
            check(calves.size()==1,"vanilla calf not born");
            check(first.isAlive()&&second.isAlive()&&f.s.countItem(Items.WHEAT)==0,"breeding resource debit");
            offspring.add(calves.get(0));
            f.s.setItem(29,new ItemStack(Items.WHEAT,2));
        }).thenIdle(110).thenExecute(()->{
            check(first.getAge()>0&&second.getAge()>0&&f.s.countItem(Items.WHEAT)==2,
                "the worker fed the parents during vanilla cooldown");
            check(offspring.get(0).isAlive()&&offspring.get(0).isBaby(),"aborted growth");
            // Move both genuine parent cooldowns to their last tick for this fixture.
            first.setAge(1);
            second.setAge(1);
        }).thenWaitUntil(()->{
            var calves = f.l.getEntitiesOfClass(Cow.class, IndustrialWork.area(f.l,f.s), Cow::isBaby);
            check(calves.size()==2&&calves.contains(offspring.get(0)),
                "the same adults did not breed while their first calf was alive and young");
            check(ButcherWork.recordedAnimalCount(f.s)==2&&f.s.countItem(Items.WHEAT)==0,"offspring used quota or wheat was not debited");
            offspring.add(calves.stream().filter(calf->calf!=offspring.get(0)).findFirst().orElseThrow());
        }).thenExecute(()->offspring.get(0).setAge(-1)).thenWaitUntil(()->{
            check(!offspring.get(0).isAlive()&&count(f,Items.BEEF)>0,"the first grown calf was not slaughtered and collected");
            check(offspring.get(1).isAlive()&&offspring.get(1).isBaby(),"the second calf was slaughtered before adulthood");
        }).thenExecute(()->offspring.get(1).setAge(-1)).thenWaitUntil(()->{
            check(first.isAlive()&&second.isAlive()&&offspring.stream().noneMatch(Cow::isAlive),"permanent herd or pending calf");
            check(count(f,Items.BEEF)>1&&f.s.industry.getListOrEmpty("butcher_cycles").isEmpty(),
                "the second grown calf's drops or its ledger entry were not processed");
        }).thenExecute(()->f.v.setNoAi(true)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1450,environment="residenciasaldeoes:batch/butcher_six_breeders")
    public static void butcher_keeps_six_regular_cows_and_grown_offspring_can_fill_a_vacancy(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(-16384,0,-12288));
        area.whenReady(h,()->{
            var f=fixture(h,Profession.BUTCHER,4,area.offset,post->{});
            level(f,5,100);
            check(IndustrialRules.selectSize(f.l,f.s,15),"fixture could not select the six-cow area");
            configure(f,HerdQuotas.Species.COW,6);
            for(var floor:BlockPos.betweenClosed(f.p.offset(-8,0,-8),f.p.offset(8,0,8))){
                if(!floor.equals(f.p)&&!f.l.getBlockState(floor).is(ResidenciasDosAldeoes.ANCHOR.get()))
                    f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
                if(Math.max(Math.abs(floor.getX()-f.p.getX()),Math.abs(floor.getZ()-f.p.getZ()))==8)
                    f.l.setBlockAndUpdate(floor.above(),Blocks.OAK_FENCE.defaultBlockState());
            }
            var adults=new ArrayList<Cow>();
            // Each pair has room to court without a nearby pair blocking its approach.
            for (var paddock : List.of(f.p.offset(-6,0,-5), f.p.offset(4,0,-5), f.p.offset(-6,0,5))) {
                for (int x=0; x<2; x++) {
                    var cow=penAnimal(f,net.minecraft.world.entity.EntityType.COW,paddock.east(x));
                    cow.setNoAi(true);
                    adults.add(cow);
                }
            }
            f.v.setPos(Vec3.atBottomCenterOf(f.p.south().above()));
            f.v.setNoAi(false);
            f.s.setItem(27,new ItemStack(Items.IRON_AXE));
            var calves=new ArrayList<Cow>();
            var pen=IndustrialWork.area(f.l,f.s);
            h.startSequence().thenWaitUntil(()->check(ButcherWork.recordedAnimalCount(f.s)==6,"the original adults were not all admitted"))
                .thenExecute(()->f.s.setItem(28,new ItemStack(Items.WHEAT,6)))
                .thenWaitUntil(()->{
                    var fed=adults.stream().filter(Cow::isInLove).toList();
                    if(fed.size()>=2)fed.forEach(cow->cow.setNoAi(false));
                    var young=f.l.getEntitiesOfClass(Cow.class,pen,Cow::isBaby);
                    check(young.size()==3&&adults.stream().allMatch(Cow::isAlive),"the three pairs must breed before any calf matures");
                    check(f.s.countItem(Items.WHEAT)==0&&ButcherWork.recordedAnimalCount(f.s)==6,"calves changed the six slots or the food count");
                    calves.addAll(young);
                }).thenExecute(()->{
                    adults.get(0).discard();
                    calves.get(0).setAge(0);
                }).thenWaitUntil(()->{
                    check(ButcherWork.recordedAnimalCount(f.s)==6&&calves.get(0).isAlive(),"grown offspring did not replace a missing breeder");
                    check(f.s.industry.getListOrEmpty("butcher_herd").stream().map(tag->(CompoundTag)tag)
                        .anyMatch(entry->entry.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(calves.get(0).getUUID())),"replacement lacks a persistent adult slot");
                }).thenExecute(()->calves.get(1).setAge(0))
                .thenWaitUntil(()->{
                    check(!calves.get(1).isAlive(),"the surplus descendant was not processed");
                    check(calves.get(0).isAlive()&&calves.get(2).isBaby()&&adults.subList(1,6).stream().allMatch(Cow::isAlive),
                            "professional slaughter hit a breeder or a calf");
                }).thenExecute(()->{f.v.setNoAi(true);area.release();}).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1800,environment="residenciasaldeoes:batch/butcher_five_descendants")
    public static void butcher_completes_five_independent_descendants_after_serialization(GameTestHelper h) {
        var isolated = new IsolatedGameTestArea(h, new BlockPos(12288, 0, 4096));
        isolated.whenReady(h, () -> {
            exerciseFiveDescendants(h, isolated);
            var level=h.getLevel();
            var post=h.absolutePos(new BlockPos(8,2,8)).offset(isolated.offset);
            var station=((WorkBlockEntity)level.getBlockEntity(post)).station();
            var unloadingReady=new boolean[]{false};
            h.onEachTick(()->{
                if(unloadingReady[0]||!station.industry.read("discard_binding_id", net.minecraft.core.UUIDUtil.CODEC).isPresent())return;
                // Start the unloading leg in a clear aisle. Random movement
                // during the five births may otherwise leave a breeder in it.
                var worker=(Villager)level.getEntity(station.worker);
                var start=Vec3.atBottomCenterOf(post.west(3).south(3).above());
                var breeders=station.industry.getListOrEmpty("butcher_herd");
                check(breeders.size()==2,"unloading must preserve both breeders");
                for(int i=0;i<breeders.size();i++){
                    var breeder=level.getEntity(breeders.getCompoundOrEmpty(i).read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
                    check(breeder instanceof Cow&&breeder.isAlive(),"breeder missing before unloading");
                    breeder.setPos(Vec3.atBottomCenterOf(post.east(3).south(1+2*i).above()));
                }
                worker.getNavigation().stop();
                worker.setPos(start);
                check(worker.distanceToSqr(Vec3.atCenterOf(post.west(2).above()))>9,
                    "worker must walk to the discard barrel");
                unloadingReady[0]=true;
            });
        });
    }

    private static void exerciseFiveDescendants(GameTestHelper h, IsolatedGameTestArea isolated) {
        var f=animalPen(fixture(h,Profession.BUTCHER,0,isolated.offset,post->{}));
        configure(f,HerdQuotas.Species.COW,2);
        f.s.setItem(29,new ItemStack(Items.WHEAT,10));
        var firstCell=f.p.south(2).west();
        var secondCell=f.p.south(2);
        var first=penAnimal(f,net.minecraft.world.entity.EntityType.COW,firstCell);
        var second=penAnimal(f,net.minecraft.world.entity.EntityType.COW,secondCell);
        var parents=List.of(first,second);
        parents.forEach(parent->parent.setNoAi(true));
        var offspring=new ArrayList<Cow>();
        var sequence=h.startSequence();
        for(int index=0;index<5;index++){
            int expected=index+1;
            sequence.thenWaitUntil(()->{
                letFedPairMove(parents);
                var calves=f.l.getEntitiesOfClass(Cow.class,IndustrialWork.area(f.l,f.s),Cow::isBaby);
                check(calves.size()==expected,"waiting for naturally spawned calf "+expected);
                check(calves.containsAll(offspring)&&ButcherWork.recordedAnimalCount(f.s)==2,"temporary calves affected the permanent herd");
                var calf=calves.stream().filter(child->!offspring.contains(child)).findFirst().orElseThrow();
                offspring.add(calf);
                // Keep the previous calves in the pen while leaving space for the next real birth.
                calf.setNoAi(true);
                calf.setPos(Vec3.atBottomCenterOf(f.p.offset(expected-3,1,-2)));
                check(f.s.countItem(Items.WHEAT)==10-expected*2,"incorrect amount of food consumed");
                // Five coexisting calves need accelerated parent cooldowns in this fixture.
                parents.forEach(parent->parent.setNoAi(true));
                first.setPos(Vec3.atBottomCenterOf(firstCell.above()));
                second.setPos(Vec3.atBottomCenterOf(secondCell.above()));
                first.setAge(1);
                second.setAge(1);
            });
        }
        sequence.thenExecute(()->{
            var saved=EmploymentData.load(EmploymentData.get(f.l).save(new CompoundTag())).station(f.s.id);
            var pending=saved.industry.getListOrEmpty("butcher_cycles");
            check(pending.size()==5,"saving did not preserve every calf");
            var ids=new HashSet<UUID>();
            for(var entry:pending){
                var cycle=(CompoundTag)entry;
                ids.add(cycle.read("child", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
                var pair=Set.of(cycle.read("first", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(),cycle.read("second", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
                check(pair.equals(Set.of(first.getUUID(),second.getUUID()))&&cycle.read("worker", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(f.v.getUUID())
                    &&cycle.getLongOr("born", 0L)>0&&cycle.getStringOr("species", "").equals("minecraft:cow"),"incorrect offspring provenance");
            }
            check(ids.equals(new HashSet<>(offspring.stream().map(Entity::getUUID).toList())),"offspring identities duplicated or missing");
            f.s.industry.put("butcher_cycles",pending);
            for(var calf:offspring){
                check(calf.isAlive()&&calf.isBaby(),"a calf was expelled or slaughtered");
                calf.setAge(-1);
            }
            var barrel=bindOverlapBarrel(f.l,f.s,f.p.west(2).above());
            for(int slot=0;slot<EmploymentData.COMMON;slot++)f.s.setItem(slot,new ItemStack(Items.BEEF,64));
            f.s.setItem(27,new ItemStack(Items.IRON_AXE));
            f.s.setItem(29,new ItemStack(Items.WHEAT));
            check(barrel.isEmpty(),"unexpected initial discard stock");
        }).thenWaitUntil(()->{
            check(offspring.stream().noneMatch(Cow::isAlive),"the worker did not process all five grown descendants after restoring the ledger: "+f.s.industry
                +" worker="+f.v.position()+" remaining="+offspring.stream().filter(Cow::isAlive).map(Cow::position).toList());
            check(count(f,Items.BEEF)>=5&&f.s.industry.getListOrEmpty("butcher_cycles").isEmpty(),
                "physical drops not collected or adult records not removed");
            var barrel=(BarrelBlockEntity)f.l.getBlockEntity(f.p.west(2).above());
            check(barrel.countItem(Items.BEEF)==EmploymentData.COMMON*64,"warehouse transfer lost or duplicated existing stock");
            check(first.isAlive()&&second.isAlive()&&ButcherWork.recordedAnimalCount(f.s)==2
                &&f.s.countItem(Items.WHEAT)==1&&f.s.getItem(27).is(Items.IRON_AXE),"unloading or slaughter changed breeders, food or tool");
        }).thenExecute(()->{f.v.setNoAi(true);isolated.release();}).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1400,environment="residenciasaldeoes:batch/butcher_mixed_descendants")
    public static void butcher_breeds_pigs_and_chickens_again_with_their_first_young_present(GameTestHelper h) {
        var isolated = new IsolatedGameTestArea(h, new BlockPos(-49152, 0, 49152));
        isolated.whenReady(h, () -> exerciseMixedDescendants(h, isolated));
    }

    private static void exerciseMixedDescendants(GameTestHelper h, IsolatedGameTestArea isolated) {
        var f=fixture(h,Profession.BUTCHER,0,isolated.offset,post->{});
        level(f,5,100);
        for(var pos:BlockPos.betweenClosed(f.p.offset(-8,0,-8),f.p.offset(8,0,8))){
            if(!pos.equals(f.p)&&!f.l.getBlockState(pos).is(ResidenciasDosAldeoes.ANCHOR.get()))
                f.l.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
            int radius=Math.max(Math.abs(pos.getX()-f.p.getX()),Math.abs(pos.getZ()-f.p.getZ()));
            if(radius==8)f.l.setBlockAndUpdate(pos.above(),Blocks.OAK_FENCE.defaultBlockState());
        }
        f.v.setPos(Vec3.atBottomCenterOf(f.p.south().above()));
        f.v.setNoAi(false);
        check(IndustrialRules.selectSize(f.l,f.s,15),"expanded pen");
        configure(f,HerdQuotas.Species.PIG,2);
        configure(f,HerdQuotas.Species.CHICKEN,2);
        configure(f,HerdQuotas.Species.COW,2);
        var pigs=List.of(penAnimal(f,net.minecraft.world.entity.EntityType.PIG,f.p.south(2).west()),penAnimal(f,net.minecraft.world.entity.EntityType.PIG,f.p.south(2)));
        var chickens=List.of(penAnimal(f,net.minecraft.world.entity.EntityType.CHICKEN,f.p.south(2).east()),penAnimal(f,net.minecraft.world.entity.EntityType.CHICKEN,f.p.south(3).east()));
        var cows=List.of(penAnimal(f,net.minecraft.world.entity.EntityType.COW,f.p.north(2)),penAnimal(f,net.minecraft.world.entity.EntityType.COW,f.p.north(2).east()));
        var area=IndustrialWork.area(f.l,f.s);
        var parents=List.<List<? extends Animal>>of(cows,pigs,chickens);
        var offspring=new ArrayList<Animal>();
        var repeatPositions = new HashMap<Animal, Vec3>();
        for (var pair : List.of(pigs, chickens))
            for (var parent : pair) repeatPositions.put(parent, parent.position());
        parents.forEach(pair->pair.forEach(animal->animal.setNoAi(true)));
        for(var chicken:chickens)chicken.eggTime=10000;
        f.s.setItem(28,new ItemStack(Items.WHEAT_SEEDS,2));
        f.s.setItem(29,new ItemStack(Items.WHEAT,2));
        f.s.setItem(30,new ItemStack(Items.CARROT,2));
        h.startSequence().thenWaitUntil(()->{
            for(var pair:parents)letFedPairMove(pair);
            var babies=f.l.getEntitiesOfClass(Animal.class,area,Animal::isBaby);
            check(babies.size()==3,"the three species did not breed independently: "+f.s.industry.get("butcher_cycles")
                +" adults="+ButcherWork.recordedAnimalCount(f.s)+" worker="+f.v.position());
            check(ButcherWork.recordedAnimalCount(f.s)==6,"the regular six lost their capacity slots");
            offspring.addAll(babies);
        }).thenExecute(()->{
            // The next feeding starts on the same clear floor even if the adults
            // wandered while the remaining species completed its first birth.
            repeatPositions.forEach((parent, position) -> {
                parent.setNoAi(true);
                parent.getNavigation().stop();
                parent.setPos(position);
                parent.setDeltaMovement(Vec3.ZERO);
                parent.setAge(0);
            });
            f.s.setItem(28,new ItemStack(Items.WHEAT_SEEDS,2));
            f.s.setItem(30,new ItemStack(Items.CARROT,2));
        }).thenWaitUntil(()->{
            letFedPairMove(pigs);
            letFedPairMove(chickens);
            check(f.l.getEntitiesOfClass(Pig.class,area,Pig::isBaby).size()==2
                &&f.l.getEntitiesOfClass(Chicken.class,area,Chicken::isBaby).size()==2,
                "existing young blocked another cycle for pigs or chickens: "+f.s.industry.get("butcher_cycles"));
            check(offspring.stream().allMatch(child->child.isAlive()&&child.isBaby())
                &&ButcherWork.recordedAnimalCount(f.s)==6
                &&f.s.countItem(Items.WHEAT_SEEDS)==0&&f.s.countItem(Items.WHEAT)==0&&f.s.countItem(Items.CARROT)==0,
                "existing young were harmed or an ingredient was not debited exactly");
        }).thenExecute(()->{
            f.v.setNoAi(true);
            isolated.release();
        }).thenSucceed();
    }

    private static void letFedPairMove(List<? extends Animal> pair) {
        if (pair.stream().allMatch(Animal::isInLove)) pair.forEach(animal->animal.setNoAi(false));
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=900,environment="residenciasaldeoes:batch/kc175_butcher_reserve")
    public static void butcher_returns_with_exact_deficits_and_refills_after_breeding(GameTestHelper h){
        var isolated=new IsolatedGameTestArea(h,new BlockPos(-49152,0,-49152));
        isolated.whenReady(h,()->{
            var f=animalPen(fixture(h,Profession.BUTCHER,30,isolated.offset,post->{}));
            var sourcePost=f.p.west(7);
            for(var floor:BlockPos.betweenClosed(sourcePost.offset(-1,0,-2),f.p.offset(-5,0,2)))
                f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
            f.l.setBlockAndUpdate(f.p.west(4).above(),Blocks.OAK_FENCE_GATE.defaultBlockState()
                .setValue(FenceGateBlock.FACING,Direction.WEST));
            f.l.setBlockAndUpdate(sourcePost,WorkModule.PROFESSIONAL.get(Profession.COLLECTOR).get().defaultBlockState());
            var source=((WorkBlockEntity)f.l.getBlockEntity(sourcePost)).station();
            var other=bindOverlapBarrel(f.l,source,sourcePost.south().above());
            var own=bindOverlapBarrel(f.l,f.s,f.p.east(3).above());
            own.setItem(0,new ItemStack(Items.WHEAT,6));
            other.setItem(0,new ItemStack(Items.WHEAT,12));
            other.setItem(1,new ItemStack(Items.CARROT,3));
            other.setItem(2,new ItemStack(Items.WHEAT_SEEDS,16));
            f.s.setItem(EmploymentData.INPUT_B,new ItemStack(Items.WHEAT,4));
            f.s.setItem(EmploymentData.EQUIPMENT,new ItemStack(Items.CARROT,5));
            f.s.setItem(0,new ItemStack(Items.CARROT,2));
            f.v.setNoAi(false);
            h.startSequence().thenWaitUntil(()->{
                check(!ButcherWork.reservedFoodInTransit(f.s).isEmpty(),"no physical withdrawal from own barrel");
                check(own.isEmpty()&&other.countItem(Items.WHEAT)==12&&f.s.countItem(Items.WHEAT)==4,
                    "wheat was not sourced from own barrel first, or committed before returning");
                var saved=EmploymentData.load(EmploymentData.get(f.l).save(new CompoundTag())).station(f.s.id);
                check(ItemStack.matches(ButcherWork.reservedFoodInTransit(saved),new ItemStack(Items.WHEAT,6)),
                    "saving did not preserve the six items in transit");
            }).thenWaitUntil(()->{
                check(f.s.countItem(Items.WHEAT)==10&&f.s.countItem(Items.CARROT)==10
                    &&f.s.countItem(Items.WHEAT_SEEDS)==10,"partial stocks did not reach ten: "+f.v.position());
                check(other.countItem(Items.WHEAT)==12&&other.countItem(Items.CARROT)==0
                    &&other.countItem(Items.WHEAT_SEEDS)==6,"supplies withdrew more than the deficits");
            }).thenExecute(()->{
                configure(f,HerdQuotas.Species.COW,2);
                penAnimal(f,net.minecraft.world.entity.EntityType.COW,f.p.south(2).west()).setNoAi(true);
                penAnimal(f,net.minecraft.world.entity.EntityType.COW,f.p.south(2)).setNoAi(true);
            }).thenWaitUntil(()->{
                var cows=f.l.getEntitiesOfClass(Cow.class,IndustrialWork.area(f.l,f.s));
                letFedPairMove(cows.stream().filter(cow->!cow.isBaby()).toList());
                check(cows.stream().filter(Cow::isBaby).count()==1,"no natural calf");
            }).thenWaitUntil(()->{
                check(f.s.countItem(Items.WHEAT)==10&&other.countItem(Items.WHEAT)==10,"two used wheat were not replaced exactly");
                check(f.s.countItem(Items.CARROT)==10&&f.s.countItem(Items.WHEAT_SEEDS)==10,"independent reserves changed");
            }).thenExecute(()->{
                f.s.setItem(EmploymentData.INPUT_B,new ItemStack(Items.WHEAT,13));
                f.s.setItem(7,new ItemStack(Items.WHEAT,4));
                br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 12000);
            }).thenWaitUntil(()->{
                check(own.countItem(Items.WHEAT)==7&&f.s.countItem(Items.WHEAT)==10,
                    "Expected seven surplus in the barrel and ten kept, found "+own.countItem(Items.WHEAT)+"/"
                        +f.s.countItem(Items.WHEAT)+" at "+f.v.position()+" with station "+f.s.industry
                        +" and resident "+f.v.getPersistentData());
                check(f.s.countItem(Items.CARROT)==10&&f.s.countItem(Items.WHEAT_SEEDS)==10,"evening discard touched other reserves");
            }).thenExecute(()->{f.v.setNoAi(true);isolated.release();}).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=560,environment="residenciasaldeoes:batch/kc175_butcher_sole_gate")
    public static void butcher_finishes_restored_supply_trip_through_a_gate_on_the_far_side(GameTestHelper h){
        var isolated=new IsolatedGameTestArea(h,new BlockPos(-45056,0,-49152));
        var enclosure = h.absolutePos(new BlockPos(8, 36, 8)).offset(isolated.offset);
        // The worker starts 17 blocks north, two chunks away when the post is on a chunk edge.
        isolated.include(enclosure.offset(-11, 0, -18), enclosure.offset(11, 0, 11));
        isolated.whenReady(h,()->{
            var f=fixture(h,Profession.BUTCHER,34,isolated.offset,post->{});
            level(f,5,100);
            check(IndustrialRules.selectSize(f.l,f.s,15),"Fifteen-block butcher area");
            var home=ResidenceData.get(f.l).owner(f.v.getUUID()).pos;
            for(var cell:BlockPos.betweenClosed(f.p.offset(-11,0,-18),f.p.offset(11,0,11))){
                if(!cell.equals(f.p)&&!cell.equals(home))f.l.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
                if(Math.max(Math.abs(cell.getX()-f.p.getX()),Math.abs(cell.getZ()-f.p.getZ()))==8)
                    f.l.setBlockAndUpdate(cell.above(),Blocks.OAK_FENCE.defaultBlockState());
            }
            var gate=f.p.south(8).above();
            f.l.setBlockAndUpdate(gate,Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING,Direction.SOUTH));
            f.s.setItem(EmploymentData.EQUIPMENT,new ItemStack(Items.CARROT,6));
            f.s.industry.put("butcher_food_cargo",br.com.kraftcity.persistence.ItemStackNbt.write(new ItemStack(Items.CARROT,4)));
            f.v.setPos(Vec3.atBottomCenterOf(f.p.north(17).west(3).above()));
            f.v.setNoAi(false);
            var crossed=new boolean[1];
            h.startSequence().thenWaitUntil(()->{
                if(f.l.getBlockState(gate).getValue(FenceGateBlock.OPEN))crossed[0]=true;
                if(!IndustrialWork.area(f.l,f.s).contains(f.v.position()))
                    check(f.s.countItem(Items.CARROT)==6,"Carrots were deposited before entering the pen");
                check(f.s.countItem(Items.CARROT)==10,"Food cargo did not arrive from across the pen at "+f.v.position());
                check(crossed[0]&&ButcherWork.reservedFoodInTransit(f.s).isEmpty(),"Gate traversal or conservation failed");
            }).thenExecute(()->{f.v.setNoAi(true);isolated.release();}).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=1250, environment="residenciasaldeoes:batch/kc177_long_professional_return")
    public static void butcher_returns_from_the_residence_around_a_fenced_pen(GameTestHelper h) {
        var isolated = new IsolatedGameTestArea(h,new BlockPos(-53248,0,-57344));
        var post = h.absolutePos(new BlockPos(8,36,8)).offset(isolated.offset);
        for (int x=-48;x<=16;x+=16)
            for (int z=-64;z<=16;z+=16) isolated.include(post.offset(x,0,z));
        isolated.whenReady(h,()->{
            var f = fixture(h,Profession.BUTCHER,34,isolated.offset,unused->{});
            level(f,5,100);
            check(IndustrialRules.selectSize(f.l,f.s,15),"Fifteen-block butcher area");
            var home = ResidenceData.get(f.l).owner(f.v.getUUID()).pos;
            var start = f.p.offset(-34,1,-54);
            for (var floor : BlockPos.betweenClosed(f.p.offset(-42,0,-61),f.p.offset(11,0,11))) {
                if (!floor.equals(f.p)&&!floor.equals(home)) f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
                int penEdge = Math.max(Math.abs(floor.getX()-f.p.getX()),Math.abs(floor.getZ()-f.p.getZ()));
                int homeEdge = Math.max(Math.abs(floor.getX()-start.getX()),Math.abs(floor.getZ()-start.getZ()));
                if (penEdge==8||homeEdge==5) f.l.setBlockAndUpdate(floor.above(),Blocks.OAK_FENCE.defaultBlockState());
            }
            var homeGate = start.south(5).east(2);
            var penGate = f.p.south(8).above();
            var gate = Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING,Direction.SOUTH);
            f.l.setBlockAndUpdate(homeGate,gate);
            f.l.setBlockAndUpdate(penGate,gate);
            f.v.setPos(Vec3.atBottomCenterOf(start));
            f.v.setNoAi(false);
            ProfessionalReturn.request(f.l,f.s,f.v,"residential_delivery");
            var gatesCrossed = new boolean[2];
            h.startSequence().thenWaitUntil(()->{
                if (f.l.getBlockState(homeGate).getValue(FenceGateBlock.OPEN)) gatesCrossed[0]=true;
                if (f.l.getBlockState(penGate).getValue(FenceGateBlock.OPEN)) gatesCrossed[1]=true;
                check(IndustrialWork.area(f.l,f.s).contains(f.v.position())&&!ProfessionalReturn.pending(f.s,f.v),
                        "butcher did not finish returning from the residence: "+f.v.position());
                check(gatesCrossed[0]&&gatesCrossed[1],"butcher did not walk through both gates");
            }).thenExecute(()->{f.v.setNoAi(true);isolated.release();}).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1100,environment="residenciasaldeoes:batch/butcher_offspring_wolf_protection")
    public static void butcher_protects_young_and_grown_descendants_on_the_trainer_blacklist(GameTestHelper h) {
        var area = new IsolatedGameTestArea(h, new BlockPos(65536,0,36864));
        area.whenReady(h, () -> {
            var f=animalPen(fixture(h,Profession.BUTCHER,0,area.offset,post->{}));
            configure(f,HerdQuotas.Species.COW,2);
            f.s.setItem(29,new ItemStack(Items.WHEAT,2));
            var trainerPost=f.p.east(5);
            f.l.setBlockAndUpdate(trainerPost,WorkModule.generic(Profession.WOLF_TRAINER.sector).defaultBlockState());
            var trainer=((WorkBlockEntity)f.l.getBlockEntity(trainerPost)).station();
            var caretaker=IsolatedGameTestArea.spawnVillager(h,new BlockPos(13,3,9),area.offset);
            caretaker.setAge(0);
            caretaker.setNoAi(true);
            var home=ResidenceData.get(f.l).owner(f.v.getUUID());
            check(ResidenceData.get(f.l).link(f.l,home.pos,caretaker).equals("ok"),"trainer residence");
            var player=WorkerActor.get(f.l,new GameProfile(UUID.randomUUID(),"OffspringDefense"));
            player.setPos(Vec3.atBottomCenterOf(trainerPost.south().above()));
            trainer.setItem(31,new ItemStack(Items.EMERALD,EmploymentConfig.cost(Profession.WOLF_TRAINER.sector)));
            String hired=Employment.hire(player,trainer,caretaker.getUUID(),Profession.WOLF_TRAINER);
            check(hired.equals("ok"),"trainer hire "+hired+" (caretaker loaded: "+(f.l.getEntity(caretaker.getUUID())==caretaker)+")");
            check(WolfTrainerWork.toggleEnemy(trainer,net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(net.minecraft.world.entity.EntityType.COW)),"cow blacklist");
            var wolf=penAnimal(f,net.minecraft.world.entity.EntityType.WOLF,f.p.east(2));
            wolf.getPersistentData().store("KraftCityCaretaker", net.minecraft.core.UUIDUtil.CODEC,caretaker.getUUID());
            wolf.setTame(true, true);
            wolf.setNoAi(true);
            var first=penAnimal(f,net.minecraft.world.entity.EntityType.COW,f.p.south(2).west());
            var second=penAnimal(f,net.minecraft.world.entity.EntityType.COW,f.p.south(2));
            var offspring=new Cow[1];
            h.startSequence().thenWaitUntil(()->{
                offspring[0]=f.l.getEntitiesOfClass(Cow.class,IndustrialWork.area(f.l,f.s),Cow::isBaby)
                    .stream().findFirst().orElse(null);
                check(offspring[0]!=null,"waiting for the legitimate calf");
            }).thenExecute(()->{
                var calf=offspring[0];
                check(WolfTrainerWork.managed(f.l,wolf),"wolf not protected by the trainer's routine");
                check(!calf.hurtServer((net.minecraft.server.level.ServerLevel) calf.level(), wolf.damageSources().mobAttack(wolf),1),"trained wolf damaged a calf");
                calf.setAge(-1);
            }).thenWaitUntil(()->{
                var adult=offspring[0];
                check(!adult.isBaby(),"waiting for the calf to grow");
                check(adult.isAlive()&&!adult.hurtServer((net.minecraft.server.level.ServerLevel) adult.level(), wolf.damageSources().mobAttack(wolf),1)
                    &&adult.getHealth()==adult.getMaxHealth(),"trained wolf damaged the pending adult descendant");
                check(first.isAlive()&&second.isAlive()&&ButcherWork.recordedAnimalCount(f.s)==2,"the permanent herd changed");
            }).thenExecute(()->{
                wolf.discard();
                f.v.setNoAi(true);
                area.release();
            }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void butcher_area_choices_are_level_gated_and_do_not_grow_automatically(GameTestHelper h) {
        var f=fixture(h,Profession.BUTCHER);
        for(int n=1;n<=5;n++){
            int width=5+2*n;
            level(f,n,(n-1)*25);
            check(IndustrialRules.size(f.l,f.s)==(n==1?7:width-2),"automatic expansion at "+n);
            check(IndustrialRules.butcherCapacity(n)==n+1,"capacity at "+n);
            check(IndustrialRules.selectSize(f.l,f.s,width)&&!IndustrialRules.selectSize(f.l,f.s,width+2),"invalid size selection");
            var box=IndustrialWork.area(f.l,f.s);
            check(box.getXsize()==width&&box.getZsize()==width&&box.getYsize()==5
                &&box.getCenter().equals(Vec3.atCenterOf(f.p.above(3))),"area dimensions or center at "+n);
        }
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1100,environment="residenciasaldeoes:batch/butcher_breeding")
    public static void butcher_preserves_lone_cow_and_chicken_broodstock_without_milking(GameTestHelper h){
        var f=butcherPen(h);
        level(f,2,25);
        check(IndustrialRules.selectSize(f.l,f.s,9),"Lv2 area not selectable");
        configure(f,HerdQuotas.Species.COW,1);
        configure(f,HerdQuotas.Species.CHICKEN,2);
        f.s.setItem(0,new ItemStack(Items.BUCKET));
        f.s.setItem(27,new ItemStack(Items.IRON_AXE));
        f.s.setItem(28,new ItemStack(Items.WHEAT_SEEDS,2));
        var cow=penAnimal(f,net.minecraft.world.entity.EntityType.COW,f.p.south(2).west());
        cow.setNoAi(true);
        var first=penAnimal(f,net.minecraft.world.entity.EntityType.CHICKEN,f.p.south(2));
        var second=penAnimal(f,net.minecraft.world.entity.EntityType.CHICKEN,f.p.south(2).east());
        first.setNoAi(true);
        second.setNoAi(true);
        first.eggTime=10000;
        second.eggTime=10000;
        var baby=new Chicken[1];
        h.startSequence().thenWaitUntil(()->{
            check(first.isInLove()&&second.isInLove(),"worker did not feed both managed chickens");
        }).thenExecute(()->{
            first.setNoAi(false);
            second.setNoAi(false);
        }).thenWaitUntil(()->{
            baby[0]=f.l.getEntitiesOfClass(Chicken.class,IndustrialWork.area(f.l,f.s),Chicken::isBaby).stream().findFirst().orElse(null);
            check(baby[0]!=null,"vanilla chick not born");
        }).thenIdle(85).thenExecute(()->{
            check(first.isAlive()&&second.isAlive()&&baby[0].isBaby(),"chicken slaughtered during growth");
            baby[0].setAge(-1);
        }).thenWaitUntil(()->check(count(f,Items.EGG)==0&&count(f,Items.MILK_BUCKET)==0&&count(f,Items.BUCKET)==1
                &&cow.isAlive()&&first.isAlive()&&second.isAlive()&&!baby[0].isAlive(),"Butcher changed a bucket, or missed the adult descendant"))
                .thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=420,environment="residenciasaldeoes:batch/shepherd_recovers_wrong_axis_gate")
    public static void shepherd_adds_an_exit_without_replacing_the_manual_gate(GameTestHelper h){
        var f=fixture(h,Profession.SHEPHERD);
        var home=ResidenceData.get(f.l).owner(f.v.getUUID()).pos;
        buildWalkableFloor(f,home);
        var bed=placeBed(f.l,home.west().above());
        f.l.setBlockAndUpdate(f.p,f.l.getBlockState(f.p).setValue(WorkBlock.FACING,Direction.WEST));
        var manual=f.p.south(4).above();
        var exit=f.p.west(4).above();
        var owned=new CompoundTag();
        for(var floor:BlockPos.betweenClosed(f.p.offset(-6,0,-6),f.p.offset(6,0,6))){
            if(!floor.equals(f.p)&&!floor.equals(home))f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
            if(Math.max(Math.abs(floor.getX()-f.p.getX()),Math.abs(floor.getZ()-f.p.getZ()))!=4)continue;
            var fence=floor.above();
            f.l.setBlockAndUpdate(fence,Blocks.OAK_FENCE.defaultBlockState());
            if(!fence.equals(manual))owned.putString(Long.toString(fence.asLong()),"minecraft:oak_fence");
        }
        var original=Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING,Direction.WEST);
        f.l.setBlockAndUpdate(manual,original);
        f.s.industry.put("husbandry_fence_placements",owned);
        f.s.setItem(0,new ItemStack(Items.OAK_FENCE_GATE));
        f.v.setPos(Vec3.atBottomCenterOf(f.p.west(3).above()));
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(()->{
            var placed=f.l.getBlockState(exit);
            check(placed.is(Blocks.OAK_FENCE_GATE)&&placed.getValue(FenceGateBlock.FACING).getAxis()==Direction.Axis.X,
                "The worker did not create a walkable exit from its own fence: worker="+f.v.position()
                    +" exit="+exit+" block="+placed+" post="+f.l.getBlockState(f.p)
                    +" adjacent="+f.l.getBlockState(exit.east())+"/"+f.l.getBlockState(exit.west())
                    +" stock="+f.s.getItem(0)+" state="+f.s.industry);
            check(f.l.getBlockState(manual)==original&&f.s.countItem(Items.OAK_FENCE_GATE)==0,
                "Repair changed the player's gate or failed to consume the new gate");
            var recovered=f.s.industry.getListOrEmpty("husbandry_fence_parts");
            check(recovered.size()==1&&br.com.kraftcity.persistence.ItemStackNbt.read(recovered.getCompoundOrEmpty(0)).is(Items.OAK_FENCE),
                "The replaced fence was lost");
        }).thenExecute(()->br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 13000)).thenWaitUntil(()->check(
            f.v.getX()<exit.getX()-.1,
            "The worker did not cross its completed exit at "+exit+": "+f.v.position()
                +" path="+f.v.getNavigation().getTargetPos()+" home="+home+" state="+f.v.getPersistentData()))
          .thenWaitUntil(()->check(f.v.getSleepingPos().filter(bed::equals).isPresent(),
            "The worker crossed the gate but did not reach bed "+bed+" at "+f.v.position()
                +" path="+f.v.getNavigation().getTargetPos()+" claim="+ResidenceData.get(f.l).bedClaim(f.v.getUUID())))
          .thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1100,environment="residenciasaldeoes:batch/butcher_breeding")
    public static void shepherd_crafts_oak_gate_and_repairs_existing_fence_from_bound_lumberjack(GameTestHelper h){
        var f=animalPen(h,Profession.SHEPHERD);
        f.l.setBlockAndUpdate(f.p,f.l.getBlockState(f.p).setValue(WorkBlock.FACING,Direction.NORTH));
        for(var floor:BlockPos.betweenClosed(f.p.offset(-7,0,-7),f.p.offset(7,0,7)))
            if(!floor.equals(f.p)&&!f.l.getBlockState(floor).is(ResidenciasDosAldeoes.ANCHOR.get()))f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        var gap=f.p.north(4).above();
        var corner=f.p.north(4).east(4).above();
        f.l.removeBlock(gap,false);
        f.l.removeBlock(corner,false);
        var source=f.p.east(6).above();
        var chestPos=source.south(2);
        f.l.setBlockAndUpdate(source,WorkModule.PROFESSIONAL.get(Profession.LUMBERJACK).get().defaultBlockState());
        var lumberjack=((WorkBlockEntity)f.l.getBlockEntity(source)).station();
        f.l.setBlockAndUpdate(chestPos,Blocks.BARREL.defaultBlockState());
        var chest=(BarrelBlockEntity)f.l.getBlockEntity(chestPos);
        UUID token=UUID.randomUUID();
        br.com.kraftcity.persistence.KraftBlockMetadata.get(chest).store("KraftCityDiscardIdentity", net.minecraft.core.UUIDUtil.CODEC, token);
        lumberjack.industry.store("discard_binding_id", net.minecraft.core.UUIDUtil.CODEC,token);
        lumberjack.industry.putLong("discard_binding_pos",chestPos.asLong());
        br.com.kraftcity.logistics.DiscardChests.invalidate(f.l);
        chest.setItem(0,new ItemStack(Items.OAK_LOG,8));
        var passedThrough=new boolean[1];
        for (int tick=40;tick<1000;tick+=4) h.runAfterDelay(tick,()->{
            var gate=f.l.getBlockState(gap);
            if (gate.is(Blocks.OAK_FENCE_GATE)&&gate.getValue(FenceGateBlock.OPEN)
                    &&f.v.distanceToSqr(Vec3.atCenterOf(gap))<4) passedThrough[0]=true;
        });
        h.startSequence().thenWaitUntil(()->{
            check(f.l.getBlockState(gap).is(Blocks.OAK_FENCE_GATE),"oak gate missing");
            check(f.l.getBlockState(corner).is(Blocks.OAK_FENCE),"oak fence repair missing, worker="+f.v.position()
                    +" gap="+gap+" corner="+corner+" target="+f.v.getNavigation().getTargetPos()+" logs="+chest.countItem(Items.OAK_LOG)
                    +" gate="+f.l.getBlockState(gap)+" stock="+f.s.industry);
            check(chest.countItem(Items.OAK_LOG)==7,"wrong lumber withdrawal");
        }).thenExecute(()->{
            var destination=gap.north(3);
            var path=f.v.getNavigation().createPath(destination,0);
            check(path!=null&&path.canReach()&&f.v.getNavigation().moveTo(path,.8),"no route through new gate");
        }).thenWaitUntil(()->check(passedThrough[0]&&!f.l.getBlockState(gap).getValue(FenceGateBlock.OPEN),
                "worker gate did not open for passage and close again")).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=200,environment="residenciasaldeoes:batch/manual_husbandry_butcher")
    public static void butcher_preserves_manual_and_formerly_owned_fences(GameTestHelper h){
        manualHusbandry(h,Profession.BUTCHER);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=200,environment="residenciasaldeoes:batch/manual_husbandry_breeder")
    public static void breeder_preserves_manual_and_formerly_owned_fences(GameTestHelper h){
        manualHusbandry(h,Profession.BREEDER);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/manual_husbandry_unstaffed")
    public static void unstaffed_husbandry_post_releases_old_materials_on_load(GameTestHelper h){
        var level=h.getLevel();
        var pos=h.absolutePos(new BlockPos(3,3,3));
        level.setBlockAndUpdate(pos,WorkModule.PROFESSIONAL.get(Profession.BREEDER).get().defaultBlockState());
        var block=(WorkBlockEntity)level.getBlockEntity(pos);
        var station=block.station();
        station.industry.put("butcher_gate",br.com.kraftcity.persistence.ItemStackNbt.write(new ItemStack(Items.SPRUCE_FENCE_GATE,2)));
        station.industry.putInt("husbandry_logs_needed",3);
        station.setChanged();
        block.onLoad();
        block.onLoad();
        check(station.worker==null&&!station.industry.contains("butcher_gate")&&!station.industry.contains("husbandry_logs_needed"),
                "an unstaffed station retained obsolete fence work");
        int gates=0;
        for(int slot=0;slot<EmploymentData.COMMON;slot++){
            var stack=station.getItem(slot);
            if(stack.is(Items.SPRUCE_FENCE_GATE))gates+=stack.getCount();
        }
        check(gates==2,"loading the station twice lost or duplicated reserved gates");
        h.succeed();
    }

    private static void manualHusbandry(GameTestHelper h,Profession profession){
        var f=fixture(h,profession,24,post->{});
        var fence=f.p.east(4).above();
        var gate=f.p.south(4).above();
        for(var floor:BlockPos.betweenClosed(f.p.offset(-8,0,-8),f.p.offset(8,0,8)))
            if(!floor.equals(f.p)&&!f.l.getBlockState(floor).is(ResidenciasDosAldeoes.ANCHOR.get()))
                f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        var owned=new CompoundTag();
        owned.putString(Long.toString(fence.asLong()),"minecraft:oak_fence");
        owned.putString(Long.toString(gate.asLong()),"minecraft:oak_fence_gate");
        f.l.setBlockAndUpdate(fence,Blocks.OAK_FENCE.defaultBlockState());
        f.l.setBlockAndUpdate(gate,Blocks.OAK_FENCE_GATE.defaultBlockState());
        f.s.industry.put("husbandry_fence_placements",owned);
        f.s.industry.putInt("husbandry_previous_radius",4);
        f.s.industry.putInt("husbandry_logs_needed",3);
        f.s.industry.put("butcher_gate",br.com.kraftcity.persistence.ItemStackNbt.write(new ItemStack(Items.SPRUCE_FENCE_GATE,2)));
        var reserved=new ListTag();
        reserved.add(br.com.kraftcity.persistence.ItemStackNbt.write(new ItemStack(Items.OAK_FENCE,7)));
        f.s.industry.put("husbandry_fence_parts",reserved);
        f.s.setItem(0,new ItemStack(Items.OAK_LOG,40));
        for(int slot=1;slot<EmploymentData.COMMON;slot++)f.s.setItem(slot,new ItemStack(Items.COBBLESTONE,64));
        level(f,2,25);
        check(IndustrialRules.selectSize(f.l,f.s,9),"could not expand the work area");
        step(f,1);
        var saved=EmploymentData.load(EmploymentData.get(f.l).save(new CompoundTag())).station(f.s.id);
        check(saved.industry.getListOrEmpty("husbandry_retired_stock").size()==2,
                "full storage did not retain its existing fence materials");
        check(!saved.industry.contains("husbandry_logs_needed")&&!saved.industry.contains("husbandry_previous_radius")
                &&!saved.industry.contains("husbandry_fence_placements")&&!saved.industry.contains("butcher_gate"),
                "construction tasks survived migration");
        f.s.setItem(1,ItemStack.EMPTY);
        f.s.setItem(2,ItemStack.EMPTY);
        f.v.setNoAi(false);
        h.startSequence().thenIdle(60).thenExecute(()->{
            check(IndustrialRules.selectSize(f.l,f.s,7),"could not restore the seven-block work area");
            check(f.l.getBlockState(fence).is(Blocks.OAK_FENCE)&&f.l.getBlockState(gate).is(Blocks.OAK_FENCE_GATE)
                    &&f.l.isEmptyBlock(f.p.east(5).above()),"profession changed the existing enclosure");
            check(count(f,Items.SPRUCE_FENCE_GATE)==2&&count(f,Items.OAK_FENCE)==7&&count(f,Items.OAK_LOG)==40,
                    "migration lost, duplicated or consumed material");
            check(!f.s.industry.contains("husbandry_retired_stock"),"returned materials remained reserved");
        }).thenIdle(40).thenExecute(()->{
            check(f.l.isEmptyBlock(f.p.east(5).above())&&!f.s.industry.contains("husbandry_fence_parts"),"fence work restarted");
            f.v.setNoAi(true);
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=260,environment="residenciasaldeoes:batch/husbandry_gate_admission")
    public static void fully_occupied_pen_blocks_new_animals_at_the_open_gate(GameTestHelper h){
        var f=butcherPen(h);
        configure(f,HerdQuotas.Species.COW,2);
        var gate=f.p.north(4).above();
        var open=Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.OPEN,true)
                .setValue(FenceGateBlock.FACING,Direction.SOUTH);
        f.l.setBlockAndUpdate(gate,open);
        var first=penAnimal(f,net.minecraft.world.entity.EntityType.COW,f.p.south());
        var second=penAnimal(f,net.minecraft.world.entity.EntityType.COW,f.p.south(2));
        first.setNoAi(true);second.setNoAi(true);
        var outside=penAnimal(f,net.minecraft.world.entity.EntityType.CHICKEN,f.p.north(5));
        outside.setNoAi(true);
        f.v.setPos(Vec3.atBottomCenterOf(f.p.east().above()));
        h.startSequence().thenWaitUntil(() -> check(ButcherWork.recordedAnimalCount(f.s) == 2, "test pen not full"))
            .thenExecute(() -> {
                var outsider=net.minecraft.world.phys.shapes.CollisionContext.of(outside);
                var resident=net.minecraft.world.phys.shapes.CollisionContext.of(first);
                var worker=net.minecraft.world.phys.shapes.CollisionContext.of(f.v);
                check(!open.getCollisionShape(f.l,gate,outsider).isEmpty(),"extra animal could enter an occupied pen");
                check(open.getCollisionShape(f.l,gate,resident).isEmpty()&&open.getCollisionShape(f.l,gate,worker).isEmpty(),
                        "gate blocked an admitted animal or the worker");
            }).thenSucceed();
    }

    // Preparing and placing forty pieces alone needs 1,600 ticks. This
    // fixture adds a chest detour and a return through three gates to recover.
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=3000,environment="residenciasaldeoes:batch/butcher_nested_fence_resize")
    public static void shepherd_expands_through_aligned_legacy_gates_before_recovering_its_piece(GameTestHelper h){
        var f=animalPen(h,Profession.SHEPHERD);
        f.l.setBlockAndUpdate(f.p,f.l.getBlockState(f.p).setValue(WorkBlock.FACING,Direction.SOUTH));
        for(var pos:BlockPos.betweenClosed(f.p.offset(-7,0,-7),f.p.offset(7,0,7)))
            if(!pos.equals(f.p)&&!f.l.getBlockState(pos).is(ResidenciasDosAldeoes.ANCHOR.get()))
                f.l.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
        for(var pos:BlockPos.betweenClosed(f.p.offset(-3,1,-3),f.p.offset(3,1,3))){
            if(Math.max(Math.abs(pos.getX()-f.p.getX()),Math.abs(pos.getZ()-f.p.getZ()))==3)
                f.l.setBlockAndUpdate(pos,Blocks.OAK_FENCE.defaultBlockState());
        }
        for(int radius:new int[]{3,4})
            f.l.setBlockAndUpdate(f.p.south(radius).above(),Blocks.OAK_FENCE_GATE.defaultBlockState());
        // The player's chest blocks the direct exterior stand for one piece.
        var chest=f.p.south(6).east(2).above();
        f.l.setBlockAndUpdate(chest,Blocks.BARREL.defaultBlockState());
        ((BarrelBlockEntity)f.l.getBlockEntity(chest)).setItem(0,new ItemStack(Items.DIAMOND,3));
        var recover=f.p.south(4).east().above();
        var owned=new CompoundTag();
        owned.putString(Long.toString(recover.asLong()),"minecraft:oak_fence");
        f.s.industry.put("husbandry_fence_placements",owned);
        f.s.setItem(0,new ItemStack(Items.OAK_LOG,8));
        level(f,2,25);
        check(IndustrialRules.selectSize(f.l,f.s,9),"could not select the next pen size");
        var ring=new ArrayList<BlockPos>();
        for(var pos:BlockPos.betweenClosed(f.p.offset(-5,1,-5),f.p.offset(5,1,5))){
            if(Math.max(Math.abs(pos.getX()-f.p.getX()),Math.abs(pos.getZ()-f.p.getZ()))==5)
                ring.add(pos.immutable());
        }
        h.startSequence().thenWaitUntil(()->{
            long pieces=ring.stream().filter(pos->f.l.getBlockState(pos).is(Blocks.OAK_FENCE)
                ||f.l.getBlockState(pos).is(Blocks.OAK_FENCE_GATE)).count();
            check(pieces==40,"waiting for exterior ring, pieces="+pieces+" worker="+f.v.position());
            check(f.l.getBlockState(f.p.south(5).above()).is(Blocks.OAK_FENCE_GATE),"new gate did not align with the existing passage");
        }).thenWaitUntil(()->{
            check(f.l.isEmptyBlock(recover)&&count(f,Items.OAK_FENCE)==1,
                "owned piece was not recovered exactly once, worker="+f.v.position());
            check(f.l.getBlockState(f.p.south(3).above()).is(Blocks.OAK_FENCE_GATE)
                &&f.l.getBlockState(f.p.south(4).above()).is(Blocks.OAK_FENCE_GATE),"an existing manual gate was removed");
            check(f.l.getBlockEntity(chest) instanceof BarrelBlockEntity stock&&stock.countItem(Items.DIAMOND)==3,
                "the worker changed the container blocking direct access");
        }).thenExecute(()->f.v.setNoAi(true)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=200,environment="residenciasaldeoes:batch/butcher_gate_waypoint")
    public static void shepherd_crosses_opening_from_before_waypoint_to_recover_legacy_piece(GameTestHelper h){
        var f=animalPen(h,Profession.SHEPHERD);
        f.l.setBlockAndUpdate(f.p,f.l.getBlockState(f.p).setValue(WorkBlock.FACING,Direction.SOUTH));
        level(f,2,25);
        check(IndustrialRules.selectSize(f.l,f.s,9),"nine-block fixture area");
        for(var floor:BlockPos.betweenClosed(f.p.offset(-7,0,-7),f.p.offset(7,0,7))){
            if(!floor.equals(f.p)&&!f.l.getBlockState(floor).is(ResidenciasDosAldeoes.ANCHOR.get()))
                f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
            int radius=Math.max(Math.abs(floor.getX()-f.p.getX()),Math.abs(floor.getZ()-f.p.getZ()));
            if(radius>=3&&radius<=5)f.l.setBlockAndUpdate(floor.above(),Blocks.OAK_FENCE.defaultBlockState());
        }
        for(int radius:new int[]{3,4,5})f.l.setBlockAndUpdate(f.p.south(radius).above(),
            Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING,Direction.SOUTH));
        var recover=f.p.south(4).east().above();
        var owned=new CompoundTag();
        owned.putString(Long.toString(recover.asLong()),"minecraft:oak_fence");
        f.s.industry.put("husbandry_fence_placements",owned);
        // Physically outside the gate and already within vanilla's waypoint completion tolerance.
        f.v.setPos(f.p.getX()+.60,f.p.getY()+1,f.p.getZ()+6.10);
        h.startSequence().thenWaitUntil(()->{
            check(f.l.isEmptyBlock(recover)&&count(f,Items.OAK_FENCE)==1,"gate approach did not recover the owned piece");
            for(int radius:new int[]{3,4,5})check(f.l.getBlockState(f.p.south(radius).above())
                .is(Blocks.OAK_FENCE_GATE),"a gate was lost while recovering a fence");
        }).thenExecute(()->f.v.setNoAi(true)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=365,environment="residenciasaldeoes:batch/butcher_fence_top_landing")
    public static void shepherd_steps_down_from_existing_fences_to_complete_the_outer_ring(GameTestHelper h){
        var f=fixture(h,Profession.SHEPHERD);
        level(f,2,25);
        check(IndustrialRules.selectSize(f.l,f.s,9),"nine-block fixture area");
        for(var at:BlockPos.betweenClosed(f.p.offset(-8,0,-8),f.p.offset(8,0,8))){
            if(!at.equals(f.p)&&!f.l.getBlockState(at).is(ResidenciasDosAldeoes.ANCHOR.get()))
                f.l.setBlockAndUpdate(at,Blocks.STONE.defaultBlockState());
            int radius=Math.max(Math.abs(at.getX()-f.p.getX()),Math.abs(at.getZ()-f.p.getZ()));
            if(radius>=3&&radius<=5)f.l.setBlockAndUpdate(at.above(),Blocks.OAK_FENCE.defaultBlockState());
        }
        for(int radius:new int[]{3,4,5})
            f.l.setBlockAndUpdate(f.p.south(radius).above(),Blocks.OAK_FENCE_GATE.defaultBlockState());
        var missing=f.p.east(2).south(5).above();
        f.l.setBlockAndUpdate(missing,Blocks.AIR.defaultBlockState());
        var chest=missing.south();
        f.l.setBlockAndUpdate(chest,Blocks.BARREL.defaultBlockState());
        ((BarrelBlockEntity)f.l.getBlockEntity(chest)).setItem(0,new ItemStack(Items.DIAMOND,3));
        f.s.industry.put("butcher_fences",br.com.kraftcity.persistence.ItemStackNbt.write(new ItemStack(Items.OAK_FENCE)));
        f.s.industry.putInt("butcher_fence_y",missing.getY());
        f.v.setPos(f.p.getX()+4.78,f.p.getY()+2.5,f.p.getZ()+4.35);
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(()->{
            check(f.l.getBlockState(missing).is(Blocks.OAK_FENCE),"worker did not reach the final exterior piece from "+f.v.position());
            check(Math.abs(f.v.getY()-missing.getY())<.1,"worker completed the work without stepping down");
            check(f.l.getBlockEntity(chest) instanceof BarrelBlockEntity stock&&stock.countItem(Items.DIAMOND)==3,
                "the descent disturbed the player's container");
        }).thenExecute(()->f.v.setNoAi(true)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=365,environment="residenciasaldeoes:batch/husbandry_safe_reduction")
    public static void butcher_guides_an_admitted_cow_before_reducing_the_area(GameTestHelper h){
        var f=fixture(h,Profession.BUTCHER);
        configure(f,HerdQuotas.Species.COW,1);
        for(var at:BlockPos.betweenClosed(f.p.offset(-7,0,-7),f.p.offset(7,0,7))){
            if(!at.equals(f.p)&&!f.l.getBlockState(at).is(ResidenciasDosAldeoes.ANCHOR.get()))
                f.l.setBlockAndUpdate(at,Blocks.STONE.defaultBlockState());
            if(Math.max(Math.abs(at.getX()-f.p.getX()),Math.abs(at.getZ()-f.p.getZ()))==5)
                f.l.setBlockAndUpdate(at.above(),Blocks.OAK_FENCE.defaultBlockState());
        }
        var oldGate=f.p.south(5).above();
        f.l.setBlockAndUpdate(oldGate,Blocks.OAK_FENCE_GATE.defaultBlockState());
        level(f,2,25);
        check(IndustrialRules.selectSize(f.l,f.s,9),"nine-block fixture area");
        var cow=penAnimal(f,net.minecraft.world.entity.EntityType.COW,f.p.east(4));
        cow.setNoAi(true);
        f.v.setPos(Vec3.atBottomCenterOf(f.p.east(2).above()));
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(()->check(f.s.industry.getListOrEmpty("butcher_herd").size()==1,"cow admission"))
            .thenExecute(()->{
                check(!IndustrialRules.selectSize(f.l,f.s,7)&&IndustrialRules.size(f.l,f.s)==9,
                    "area shrank while a registered cow was outside");
                cow.setNoAi(false);
            }).thenWaitUntil(()->{
                check(IndustrialRules.size(f.l,f.s)==7&&IndustrialWork.area(f.l,f.s).contains(cow.position())
                    &&f.s.industry.getListOrEmpty("butcher_herd").getCompoundOrEmpty(0).read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(cow.getUUID()),
                    "pending reduction did not preserve and guide its cow at "+cow.position());
                check(f.l.getBlockState(oldGate).is(Blocks.OAK_FENCE_GATE)&&cow.isAlive(),"previous containment was lost");
            }).thenExecute(()->f.v.setNoAi(true)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=620,environment="residenciasaldeoes:batch/kc155_farmer_pressure")
    public static void farmer_unloads_blocked_wheat_despite_room_for_unrelated_crop(GameTestHelper h){
        var f=fixture(h,Profession.FARMER,36,post->{});
        var home=ResidenceData.get(f.l).owner(f.v.getUUID()).pos;
        buildWalkableFloor(f,home);
        for(var cell:BlockPos.betweenClosed(f.p.offset(7,0,-6),f.p.offset(9,0,6)))
            f.l.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
        var collectorPost=f.p.west(6);
        f.l.setBlockAndUpdate(collectorPost,WorkModule.INDUSTRIAL.get().defaultBlockState());
        var collector=((WorkBlockEntity)f.l.getBlockEntity(collectorPost)).station();
        var collectorWorker=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        collectorWorker.setPos(Vec3.atBottomCenterOf(collectorPost.south().above()));
        collectorWorker.setNoAi(true);
        check(f.l.addFreshEntity(collectorWorker)&&ResidenceData.get(f.l).link(f.l,home,collectorWorker).equals("ok"),
                "overlapping collector residency");
        var employer=WorkerActor.get(f.l,new GameProfile(UUID.randomUUID(),"OverlapEmployer"));
        employer.setPos(collectorWorker.position());
        collector.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,EmploymentConfig.cost(Profession.Sector.INDUSTRIAL)));
        check(Employment.hire(employer,collector,collectorWorker.getUUID(),Profession.COLLECTOR).equals("ok"),
                "overlapping collector employment");
        var harvest=f.p.east().above();
        f.l.setBlockAndUpdate(harvest.below(),Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE,7));
        var ripe=Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE,7);
        f.l.setBlockAndUpdate(harvest,ripe);
        var target=f.p.east(6).above();
        check(IndustrialWork.area(f.l,collector).contains(Vec3.atCenterOf(target)),"discard is outside the overlapping site");
        f.l.setBlockAndUpdate(target,Blocks.BARREL.defaultBlockState());
        var barrel=(BarrelBlockEntity)f.l.getBlockEntity(target);
        var id=UUID.randomUUID();
        br.com.kraftcity.persistence.KraftBlockMetadata.get(barrel).store("KraftCityDiscardIdentity", net.minecraft.core.UUIDUtil.CODEC, id);
        f.s.industry.store("discard_binding_id", net.minecraft.core.UUIDUtil.CODEC,id);
        f.s.industry.putLong("discard_binding_pos",target.asLong());
        f.s.setItem(27,new ItemStack(Items.DIAMOND_HOE));
        for(int slot=0;slot<EmploymentData.COMMON;slot++)f.s.setItem(slot,new ItemStack(Items.WHEAT,64));
        f.s.setItem(0,new ItemStack(Items.PUMPKIN));
        f.s.setItem(1,new ItemStack(Items.WHEAT_SEEDS,64));
        f.v.setPos(Vec3.atBottomCenterOf(f.p.east(2).north().above()));
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(()->{
            check(barrel.countItem(Items.WHEAT)==(EmploymentData.COMMON-2)*64,"wheat did not physically reach the bound barrel: "+f.v.position());
            check(f.v.distanceToSqr(Vec3.atCenterOf(target))<=2.73,"remote deposit");
            check(count(f,Items.WHEAT_SEEDS)>=10&&f.s.getItem(27).is(Items.DIAMOND_HOE),"reserve or tool lost");
        }).thenWaitUntil(()->{
            check(f.l.getBlockState(harvest).is(Blocks.WHEAT)&&f.l.getBlockState(harvest).getValue(CropBlock.AGE)==0
                &&count(f,Items.WHEAT)>=1,"farmer did not resume harvesting and replant");
        }).thenExecute(()->f.v.setNoAi(true)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=180,environment="residenciasaldeoes:batch/kc175_farmer_recovery")
    public static void farmer_plants_when_stock_cannot_be_discarded(GameTestHelper h){
        var f=fixture(h,Profession.FARMER,36,post->{});
        var target=f.p.east().above();
        var mature=f.p.north().above();
        for(var cell:BlockPos.betweenClosed(f.p.offset(-2,0,-2),f.p.offset(2,0,2)))
            if(!cell.equals(f.p))f.l.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
        for(var pos:List.of(target,mature))f.l.setBlockAndUpdate(pos.below(),
            Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE,7));
        f.l.setBlockAndUpdate(mature,Blocks.CARROTS.defaultBlockState().setValue(CropBlock.AGE,7));
        for(int slot=0;slot<EmploymentData.COMMON;slot++)f.s.setItem(slot,new ItemStack(Items.WHEAT,64));
        f.s.setItem(0,new ItemStack(Items.WHEAT_SEEDS));
        f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.DIAMOND_HOE));
        f.v.setPos(Vec3.atBottomCenterOf(f.p.east().north().above()));
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(()->{
            check(f.l.getBlockState(target).is(Blocks.WHEAT),
                "Farmer with full stock never sowed its seed, worker="+f.v.position()+", seeds="+count(f,Items.WHEAT_SEEDS));
            check(count(f,Items.WHEAT_SEEDS)==0,"Farmer did not consume the sown seed");
        }).thenWaitUntil(()->check(f.l.getBlockState(mature).getValue(CropBlock.AGE)==0,
            "Farmer did not revisit the previously blocked crop"))
            .thenExecute(()->f.v.setNoAi(true)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=200,environment="residenciasaldeoes:batch/kc175_farmer_return")
    public static void farmer_resumes_inside_field_when_post_approach_is_blocked(GameTestHelper h){
        var f=fixture(h,Profession.FARMER,36,post->{});
        level(f,4,75);
        check(IndustrialRules.selectSize(f.l,f.s,11),"Farmer fixture area");
        var workCell=f.p.west(5).south(5).above();
        for(var cell:BlockPos.betweenClosed(f.p.offset(-6,0,3),f.p.offset(-3,0,5)))
            f.l.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
        for(var cell:BlockPos.betweenClosed(f.p.offset(-2,0,-2),f.p.offset(2,3,2)))
            if(!cell.equals(f.p))f.l.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
        f.l.setBlockAndUpdate(workCell.below(),Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE,7));
        f.l.setBlockAndUpdate(workCell,Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE,7));
        f.s.setItem(0,new ItemStack(Items.WHEAT_SEEDS,10));
        f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.WOODEN_HOE));
        f.v.setPos(Vec3.atBottomCenterOf(workCell).subtract(0,.0625,0));
        f.v.getPersistentData().putBoolean("KCIndustrialReturnToPost",true);
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(()->{
            check(!f.v.getPersistentData().getBooleanOr("KCIndustrialReturnToPost", false)
                    &&f.l.getBlockState(workCell).getValue(CropBlock.AGE)==0,
                "Returning farmer did not produce inside its field: "+f.v.position());
            check(EmploymentData.get(f.l).assigned(f.v.getUUID())==f.s
                    &&WorkforceData.get(f.l).progress(f.v.getUUID(),Profession.FARMER.id()).xp()==76,
                "Field recovery changed employment or skipped advancement");
        }).thenExecute(()->f.v.setNoAi(true)).thenSucceed();
    }

    // Six admissions at twenty-tick decision intervals precede four sequential gate crossings.
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1300,environment="residenciasaldeoes:batch/kc155_herd_reduction")
    public static void butcher_reduces_six_registered_animals_peacefully(GameTestHelper h){
        var isolated=new IsolatedGameTestArea(h,new BlockPos(12288,0,8192));
        isolated.whenReady(h,()->exerciseSixAnimalReduction(h,isolated));
    }

    private static void exerciseSixAnimalReduction(GameTestHelper h,IsolatedGameTestArea isolated){
        var f=animalPen(fixture(h,Profession.BUTCHER,0,isolated.offset,post->{}));
        level(f,5,100);
        check(IndustrialRules.selectSize(f.l,f.s,15),"15×15 area");
        configure(f,HerdQuotas.Species.COW,2);
        configure(f,HerdQuotas.Species.PIG,2);
        configure(f,HerdQuotas.Species.CHICKEN,2);
        for(var cell:BlockPos.betweenClosed(f.p.offset(-10,0,-10),f.p.offset(10,0,10))){
            if(!cell.equals(f.p)&&!f.l.getBlockState(cell).is(ResidenciasDosAldeoes.ANCHOR.get()))
                f.l.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
            int ring=Math.max(Math.abs(cell.getX()-f.p.getX()),Math.abs(cell.getZ()-f.p.getZ()));
            if(ring==4)f.l.removeBlock(cell.above(),false);
            if(ring==8)f.l.setBlockAndUpdate(cell.above(),Blocks.OAK_FENCE.defaultBlockState());
        }
        var gate=f.p.south(8).above();
        f.l.setBlockAndUpdate(gate,Blocks.OAK_FENCE_GATE.defaultBlockState());
        var first=penAnimal(f,net.minecraft.world.entity.EntityType.COW,f.p.south(2).west());
        var second=penAnimal(f,net.minecraft.world.entity.EntityType.COW,f.p.south(2).east());
        var extras=List.<Animal>of(penAnimal(f,net.minecraft.world.entity.EntityType.PIG,f.p.south(6).west()),
            penAnimal(f,net.minecraft.world.entity.EntityType.PIG,f.p.south(6).east()),penAnimal(f,net.minecraft.world.entity.EntityType.CHICKEN,f.p.south(5).west()),
            penAnimal(f,net.minecraft.world.entity.EntityType.CHICKEN,f.p.south(5).east()));
        first.setNoAi(true);
        second.setNoAi(true);
        extras.forEach(animal->animal.setNoAi(true));
        var crossed=new HashSet<UUID>();
        var neighbor=new Villager[1];
        var firstOpening=new double[]{Double.NaN};
        h.startSequence().thenWaitUntil(()->check(first.getPersistentData().read("KCHerdWorker", net.minecraft.core.UUIDUtil.CODEC).isPresent()
            &&second.getPersistentData().read("KCHerdWorker", net.minecraft.core.UUIDUtil.CODEC).isPresent(),"Waiting for the first two cow registrations"))
            .thenExecute(()->{
                // Reproduce the approach blocked in the narrow aisle by the cow already in the herd.
                f.v.getNavigation().stop();
                f.v.setPos(second.getX(),second.getY(),second.getZ()-.92);
                f.v.setDeltaMovement(Vec3.ZERO);
            }).thenWaitUntil(()->check(f.s.industry.getListOrEmpty("butcher_herd").size()==6,
                "Waiting for six animal registrations from "+f.v.position())).thenExecute(()->{
                check(!IndustrialRules.selectSize(f.l,f.s,7),"Shrank before regularizing the herd");
                check(HerdQuotas.total(f.s)==2&&HerdQuotas.configured(f.s,HerdQuotas.Species.COW)==2,
                    "Area change did not clamp species limits deterministically");
                // A one-block aisle ends at the gate, with open standing room one block farther in.
                for (int side : new int[]{-2,-1,1,2})
                    f.l.setBlockAndUpdate(gate.north().east(side),Blocks.OAK_FENCE.defaultBlockState());
                f.v.getNavigation().stop();
                f.v.setDeltaMovement(Vec3.ZERO);
                var center=Vec3.atBottomCenterOf(gate);
                f.v.setPos(center.add(0,0,-1.7));
                f.v.getMoveControl().setWantedPosition(f.v.getX(),f.v.getY(),f.v.getZ(),0);
                neighbor[0]=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l,net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                neighbor[0].setNoAi(true);
                neighbor[0].setPos(center.add(0,0,-2.58));
                check(f.l.addFreshEntity(neighbor[0]),"Could not place the resident behind the butcher");
                // A wide animal can reach the neighborhood of the opening while still off center.
                extras.get(0).setPos(gate.getX()+.63,gate.getY(),gate.getZ()-.39);
                for(var animal:extras){
                    var goals=((br.com.residenciasaldeoes.mixin.MobGoalsAccessor)animal).kraftcity$goals();
                    for(var goal:List.copyOf(goals.getAvailableGoals()))
                        if(goal.getGoal() instanceof net.minecraft.world.entity.ai.goal.RandomStrollGoal)
                            goals.removeGoal(goal.getGoal());
                    animal.setNoAi(false);
                }
            }).thenWaitUntil(()->{
                if (Double.isNaN(firstOpening[0]) && f.l.getBlockState(gate).getValue(FenceGateBlock.OPEN))
                    firstOpening[0]=Math.abs(f.v.getX()-gate.getX()-.5);
                for(var animal:extras)
                    if(Math.abs(animal.getX()-gate.getX()-.5)<.5
                            &&animal.getZ()>gate.getZ()+.5&&animal.getZ()<gate.getZ()+1.5)
                        crossed.add(animal.getUUID());
                check(IndustrialRules.size(f.l,f.s)==7&&f.s.industry.getListOrEmpty("butcher_herd").size()==2,
                    "The reduction is still pending: worker="+f.v.position()+" gate="+f.l.getBlockState(gate)
                        +" extras="+extras.stream().map(animal->animal.position()+" / "+animal.getNavigation().getTargetPos()).toList()
                        +" herd="+f.s.industry.getListOrEmpty("butcher_herd"));
                check(first.isAlive()&&second.isAlive()&&extras.stream().allMatch(animal->animal.isAlive()
                    &&!animal.getPersistentData().read("KCHerdWorker", net.minecraft.core.UUIDUtil.CODEC).isPresent()),"Removal damaged the herd or retained an excess link");
                check(crossed.size()==extras.size(),"An excess animal was not observed walking out through the gate");
                check(firstOpening[0]>.60,"The butcher did not use the lateral position at the first opening: "+firstOpening[0]);
            }).thenWaitUntil(()->check(!f.l.getBlockState(gate).getValue(FenceGateBlock.OPEN),"Exit gate stayed open"))
            .thenExecute(()->{neighbor[0].discard();f.v.setNoAi(true);isolated.release();}).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1600,environment="residenciasaldeoes:batch/kc178_butcher_surplus")
    public static void butcher_slaughters_selected_surplus_and_guides_unselected_animals_out(GameTestHelper h){
        var isolated=new IsolatedGameTestArea(h,new BlockPos(40960,0,45056));
        isolated.whenReady(h,()->{
            var f=fixture(h,Profession.BUTCHER,5,isolated.offset,post->{});
            level(f,5,100);
            check(IndustrialRules.selectSize(f.l,f.s,15),"Area with six permanent slots");
            configure(f,HerdQuotas.Species.PIG,4);
            configure(f,HerdQuotas.Species.CHICKEN,2);
            for(var cell:BlockPos.betweenClosed(f.p.offset(-10,0,-10),f.p.offset(10,0,10))){
                if(!cell.equals(f.p)&&!f.l.getBlockState(cell).is(ResidenciasDosAldeoes.ANCHOR.get()))
                    f.l.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
                if(Math.max(Math.abs(cell.getX()-f.p.getX()),Math.abs(cell.getZ()-f.p.getZ()))==8)
                    f.l.setBlockAndUpdate(cell.above(),Blocks.OAK_FENCE.defaultBlockState());
            }
            var gate=f.p.south(8).above();
            f.l.setBlockAndUpdate(gate,Blocks.OAK_FENCE_GATE.defaultBlockState());
            f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.IRON_AXE));
            var pigs=new ArrayList<Pig>();
            var chickens=new ArrayList<Chicken>();
            for(int i=0;i<5;i++){
                pigs.add(penAnimal(f,net.minecraft.world.entity.EntityType.PIG,f.p.offset(-4+i*2,0,2)));
                chickens.add(penAnimal(f,net.minecraft.world.entity.EntityType.CHICKEN,f.p.offset(-4+i*2,0,4)));
            }
            var outsider=penAnimal(f,net.minecraft.world.entity.EntityType.COW,f.p.south(7));
            var sheep=penAnimal(f,net.minecraft.world.entity.EntityType.SHEEP,f.p.south(6).east());
            // Reproduce a wide animal arriving off-center beside the gate frame.
            outsider.setPos(gate.getX()+1.03,gate.getY(),gate.getZ()-.075);
            var pet=penAnimal(f,net.minecraft.world.entity.EntityType.WOLF,f.p.north(3));
            pet.setOwnerReference(net.minecraft.world.entity.EntityReference.of(UUID.randomUUID()));pet.setTame(true, true);pet.setOrderedToSit(true);
            var baby=penAnimal(f,net.minecraft.world.entity.EntityType.PIG,f.p.north(5));
            baby.setAge(-24000);
            f.v.setPos(Vec3.atBottomCenterOf(f.p.south().above()));
            f.v.setNoAi(false);
            var animals = new ArrayList<Animal>();
            animals.addAll(pigs);
            animals.addAll(chickens);
            animals.addAll(List.of(outsider,sheep,baby));
            for(var animal:animals){
                // Keep the initial herd layout and the off-center approach reproducible.
                // The butcher still has to walk, attack, collect drops, and guide both outsiders through the gate.
                var goals=((br.com.residenciasaldeoes.mixin.MobGoalsAccessor)animal).kraftcity$goals();
                for(var goal:List.copyOf(goals.getAvailableGoals()))
                    if(goal.getGoal() instanceof net.minecraft.world.entity.ai.goal.RandomStrollGoal)
                        goals.removeGoal(goal.getGoal());
            }
            // An animal kept out of the world observes exclusive admission without affecting either animal's route.
            var admissionProbe=net.minecraft.world.entity.EntityType.SHEEP.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            check(admissionProbe!=null,"Could not create the gate admission probe");
            admissionProbe.setPos(Vec3.atBottomCenterOf(gate.north(3)));
            var pauseAt=new long[]{-1};
            h.onEachTick(()->{
                if(pauseAt[0]==-1&&f.l.getBlockState(gate).getValue(FenceGateBlock.OPEN)
                        &&outsider.getZ()<gate.getZ()+.5
                        &&ButcherWork.blocksGateEntry(f.l,gate,admissionProbe)
                        &&!ButcherWork.blocksGateEntry(f.l,gate,outsider)){
                    pauseAt[0]=f.l.getGameTime();
                    f.v.setNoAi(true);
                }else if(pauseAt[0]>0&&f.l.getGameTime()>=pauseAt[0]+72){
                    check(outsider.getZ()>gate.getZ()+.7,"A valid crossing stopped while the worker was unavailable");
                    f.v.setNoAi(false);
                    pauseAt[0]=Long.MIN_VALUE;
                }
            });
            h.startSequence().thenWaitUntil(()->{
                var area=IndustrialWork.area(f.l,f.s);
                long pigsAlive = pigs.stream().filter(Entity::isAlive).count();
                long chickensAlive = chickens.stream().filter(Entity::isAlive).count();
                check(pigsAlive==4&&chickensAlive==2,
                    "Unexpected surplus result: pigs="+pigsAlive+" chickens="+chickensAlive+" worker="+f.v.position()
                        +" pen="+f.p+" herd="+ButcherWork.recordedAnimalCount(f.s)+" crossing="+pauseAt[0]);
                check(outsider.isAlive()&&!area.contains(outsider.position())&&sheep.isAlive()&&!area.contains(sheep.position()),
                    "Unselected species were not guided out alive: cow="+outsider.position()+" sheep="+sheep.position()
                        +" gate="+gate+" / "+f.l.getBlockState(gate)+" worker="+f.v.position()
                    +" cow target="+outsider.getNavigation().getTargetPos());
                check(pet.isAlive()&&area.contains(pet.position())&&baby.isAlive()&&area.contains(baby.position()),
                    "Pet or young animal was disturbed");
                check(ButcherWork.recordedAnimalCount(f.s)==6,"Permanent count changed");
                check(count(f,Items.PORKCHOP)>0&&count(f,Items.CHICKEN)>0,"Did not collect slaughter drops");
            }).thenWaitUntil(()->check(!f.l.getBlockState(gate).getValue(FenceGateBlock.OPEN),
                "Gate left open at "+gate+" worker="+f.v.position()+" leases="
                +java.util.Arrays.toString(f.s.industry.getLongArray("herd_gate_leases").orElseGet(() -> new long[0]))+" nearby="
                +f.l.getEntitiesOfClass(LivingEntity.class,AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(gate)).inflate(1)).stream()
                    .map(entity->entity.getType()+" "+entity.position()).toList()))
                .thenExecute(()->{
                    check(pauseAt[0]==Long.MIN_VALUE,"The test did not exercise a crossing during the worker's pause");
                    f.v.setNoAi(true);
                    isolated.release();
                }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1600,environment="residenciasaldeoes:batch/kc178_butcher_return_breeder")
    public static void butcher_recovers_sixth_breeder_before_processing_four_surplus_cows(GameTestHelper h){
        var isolated=new IsolatedGameTestArea(h,new BlockPos(43008,0,45056));
        isolated.whenReady(h,()->{
            var f=fixture(h,Profession.BUTCHER,5,isolated.offset,post->{});
            level(f,5,100);
            check(IndustrialRules.selectSize(f.l,f.s,15),"Area for six cows");
            configure(f,HerdQuotas.Species.COW,6);
            for(var cell:BlockPos.betweenClosed(f.p.offset(-10,0,-10),f.p.offset(10,0,13))){
                if(!cell.equals(f.p)&&!f.l.getBlockState(cell).is(ResidenciasDosAldeoes.ANCHOR.get()))
                    f.l.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
                if(Math.max(Math.abs(cell.getX()-f.p.getX()),Math.abs(cell.getZ()-f.p.getZ()))==8)
                    f.l.setBlockAndUpdate(cell.above(),Blocks.OAK_FENCE.defaultBlockState());
            }
            var gate=f.p.south(8).above();
            f.l.setBlockAndUpdate(gate,Blocks.OAK_FENCE_GATE.defaultBlockState());
            f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.IRON_AXE));
            var breeders=new ArrayList<Cow>();
            var surplus=new ArrayList<Cow>();
            for(int i=0;i<6;i++)breeders.add(penAnimal(f,net.minecraft.world.entity.EntityType.COW,f.p.offset(-4+4*(i%3),0,2+3*(i/3))));
            f.v.setPos(Vec3.atBottomCenterOf(f.p.south().above()));
            f.v.setNoAi(false);
            var escaped=breeders.get(5);
            var area=IndustrialWork.area(f.l,f.s);
            h.startSequence().thenWaitUntil(()->check(ButcherWork.recordedAnimalCount(f.s)==6,"Six breeders were not admitted"))
                .thenExecute(()->{
                    var records=f.s.industry.getListOrEmpty("butcher_herd");
                    records.add(0,records.getCompoundOrEmpty(0).copy());
                    escaped.getPersistentData().remove("KCIndustryStation");
                    escaped.getPersistentData().remove("KCHerdWorker");
                    f.l.setBlockAndUpdate(gate,f.l.getBlockState(gate).setValue(FenceGateBlock.OPEN,true));
                    escaped.setPos(Vec3.atBottomCenterOf(gate.south(3)));
                    for(int i=0;i<4;i++)surplus.add(penAnimal(f,net.minecraft.world.entity.EntityType.COW,f.p.offset(-3+2*i,0,-3)));
                }).thenWaitUntil(()->{
                    if(!area.contains(escaped.position())){
                        check(surplus.stream().allMatch(Entity::isAlive),"Slaughter started before recovering the sixth breeder");
                        check(false,"The sixth breeder has not walked back into the pen: "+escaped.position()+" worker="+f.v.position());
                    }
                }).thenWaitUntil(()->{
                    check(surplus.stream().noneMatch(Entity::isAlive),"Four surplus cows were not slaughtered");
                    check(breeders.stream().allMatch(cow->cow.isAlive()&&area.contains(cow.position())),"A permanent breeder was lost");
                    check(ButcherWork.recordedAnimalCount(f.s)==6&&f.s.industry.getListOrEmpty("butcher_herd").size()==6,
                        "The restored herd did not have six unique permanent records");
                    check(!f.l.getBlockState(gate).getValue(FenceGateBlock.OPEN),"The initially open gate was left open");
                    check(count(f,Items.BEEF)>0,"The worker did not collect beef");
                }).thenExecute(()->{f.v.setNoAi(true);isolated.release();}).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=1600,
            environment="residenciasaldeoes:batch/distant_breeder_return")
    public static void butcher_recovers_a_cow_from_beyond_vanilla_path_range(GameTestHelper h) {
        // Keep the coordinates that reproduced the interrupted recovery in the diagnostic replay.
        var fixtureOrigin = new BlockPos(4367384, -59, -10238744);
        var isolated = new IsolatedGameTestArea(h, fixtureOrigin.subtract(h.absolutePos(BlockPos.ZERO)));
        var expected = h.absolutePos(new BlockPos(8, 7, 8)).offset(isolated.offset);
        isolated.include(expected.offset(-9, 0, -27), expected.offset(9, 0, 9));
        isolated.whenReady(h, () -> {
            var f = fixture(h, Profession.BUTCHER, 5, isolated.offset, post -> {});
            configure(f, HerdQuotas.Species.COW, 1);
            var breeder = penAnimal(f, EntityType.COW, f.p.east());
            breeder.setNoAi(true);
            for (var cell : BlockPos.betweenClosed(f.p.offset(-9, 0, -27), f.p.offset(9, 0, 9))) {
                if (!cell.equals(f.p) && !f.l.getBlockState(cell).is(ResidenciasDosAldeoes.ANCHOR.get()))
                    f.l.setBlockAndUpdate(cell, Blocks.STONE.defaultBlockState());
                int dx=cell.getX()-f.p.getX();
                int dz=cell.getZ()-f.p.getZ();
                // Keep the cow on the test platform while its native goals are active.
                if (Math.max(Math.abs(dx),Math.abs(dz))==3 || Math.abs(dx)==9 || dz==-27 || dz==9)
                    f.l.setBlockAndUpdate(cell.above(), Blocks.OAK_FENCE.defaultBlockState());
            }
            var gate = f.p.south(3).above();
            var landing = gate.south();
            f.l.setBlockAndUpdate(gate, Blocks.OAK_FENCE_GATE.defaultBlockState());
            f.v.setPos(Vec3.atBottomCenterOf(f.p.south().above()));
            f.v.setNoAi(false);
            h.startSequence().thenWaitUntil(() ->
                check(ButcherWork.recordedAnimalCount(f.s) == 1, "The permanent cow must be registered")
            ).thenExecute(() -> {
                // Start from a saved-world equivalent with the cow already outside the pen.
                var escape = f.p.north(22).above();
                breeder.setPos(Vec3.atBottomCenterOf(escape));
                breeder.setNoAi(false);
                f.v.getNavigation().stop();
                f.v.setPos(Vec3.atBottomCenterOf(escape.west(2)));
            }).thenWaitUntil(() -> {
                var path = breeder.getNavigation().getPath();
                check(path != null && path.canReach() && path.getTarget().equals(landing)
                                && breeder.distanceToSqr(Vec3.atBottomCenterOf(landing)) > 16 * 16,
                        "No complete recovery path from beyond vanilla range: cow=" + breeder.position()
                                + ", target=" + breeder.getNavigation().getTargetPos());
            }).thenWaitUntil(() -> {
                check(breeder.isAlive() && IndustrialWork.area(f.l, f.s).contains(breeder.position()),
                        "The cow did not walk through the gate into the pen: " + breeder.position());
                check(ButcherWork.recordedAnimalCount(f.s) == 1, "The original herd record must survive");
            }).thenExecute(() -> {
                f.v.discard();
                breeder.discard();
                isolated.release();
            }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=950,environment="residenciasaldeoes:batch/breeder_goat_resources")
    public static void breeder_keeps_goats_and_collects_real_milk_and_horns(GameTestHelper h) {
        var f = fixture(h, Profession.BREEDER, 5, post -> {});
        for (var floor : BlockPos.betweenClosed(f.p.offset(-3,0,-3), f.p.offset(3,0,3))) {
            if (!floor.equals(f.p)) f.l.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        }
        // The older integer representation must still load after high ordinals are added.
        f.s.industry.putInt("herd_quotas", 1);
        check(HerdQuotas.configured(f.s, HerdQuotas.Species.COW) == 1, "Legacy cow quota was lost");
        check(HerdQuotas.adjust(f.l, f.s, HerdQuotas.Species.COW, -1), "Could not update the previous representation");
        configure(f, HerdQuotas.Species.GOAT, 1);
        check(HerdQuotas.configured(f.s, HerdQuotas.Species.GOAT) == 1 && HerdQuotas.configured(f.s, HerdQuotas.Species.COW) == 0,
                "Goat quota collided with an old species");
        var goat = penAnimal(f, EntityType.GOAT, f.p.east());
        goat.setNoAi(true);
        f.v.setPos(Vec3.atBottomCenterOf(f.p.south().above()));
        f.v.setNoAi(false);
        f.s.setItem(0, new ItemStack(Items.BUCKET));
        h.startSequence().thenWaitUntil(() -> {
            check(ButcherWork.recordedAnimalCount(f.s) == 1 && count(f, Items.MILK_BUCKET) == 1, "Goat was not admitted and milked");
        }).thenExecute(() -> {
            check(goat.dropHorn(), "Vanilla did not remove a horn");
            var horns = f.l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, goat.getBoundingBox().inflate(3),
                    drop -> drop.getItem().is(Items.GOAT_HORN));
            check(horns.size() == 1 && f.s.id.equals(horns.getFirst().getPersistentData().read(br.com.kraftcity.industry.FarmerLogistics.HARVEST_STATION, net.minecraft.core.UUIDUtil.CODEC).orElse(null)),
                    "The native horn was duplicated or did not retain its source");
            // Keep the authentic drop inside the test pen independently of the randomized throw direction.
            horns.getFirst().setDeltaMovement(Vec3.ZERO);
            goat.setPos(Vec3.atBottomCenterOf(f.p.north(2).above()));
        }).thenWaitUntil(() -> check(count(f, Items.GOAT_HORN) == 1 && goat.isAlive(), "Native horn was not collected from the living goat"))
          .thenExecute(() -> f.v.setNoAi(true)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1050,environment="residenciasaldeoes:batch/breeder_gate_returns")
    public static void breeder_returns_a_bound_escapee_and_leaves_released_stock_outside(GameTestHelper h) {
        var f = fixture(h, Profession.BREEDER, 5, post -> {});
        configure(f, HerdQuotas.Species.COW, 1);
        configure(f, HerdQuotas.Species.CHICKEN, 1);
        // Leave a walkable yard beyond the working gate. A wandering cow
        // could otherwise fall from the raised fixture to the flat world's floor.
        for (var floor : BlockPos.betweenClosed(f.p.offset(-10, 0, -10), f.p.offset(10, 0, 10))) {
            if (!floor.equals(f.p) && !f.l.getBlockState(floor).is(ResidenciasDosAldeoes.ANCHOR.get())) {
                f.l.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
            }
            int radius = Math.max(Math.abs(floor.getX() - f.p.getX()), Math.abs(floor.getZ() - f.p.getZ()));
            if (radius == 4 || radius == 10) {
                f.l.setBlockAndUpdate(floor.above(), Blocks.OAK_FENCE.defaultBlockState());
            }
        }
        var gate = f.p.south(4).above();
        f.l.setBlockAndUpdate(gate, Blocks.OAK_FENCE_GATE.defaultBlockState());
        var cow = penAnimal(f, EntityType.COW, f.p.south(2));
        var chicken = penAnimal(f, EntityType.CHICKEN, f.p.east(2));
        cow.setNoAi(true);
        chicken.setNoAi(true);
        f.v.setPos(Vec3.atBottomCenterOf(f.p.south().above()));
        f.v.setNoAi(false);
        var area = IndustrialWork.area(f.l, f.s);
        h.startSequence().thenWaitUntil(() -> check(ButcherWork.recordedAnimalCount(f.s) == 2, "Initial stock was not admitted"))
                .thenExecute(() -> {
                    check(HerdQuotas.adjust(f.l, f.s, HerdQuotas.Species.CHICKEN, -1), "Could not release the chicken's quota");
                    cow.setNoAi(false);
                    cow.setPos(Vec3.atBottomCenterOf(gate.south(2)));
                    chicken.setPos(Vec3.atBottomCenterOf(gate.south(3).east(2)));
                }).thenWaitUntil(() -> {
                    check(area.contains(cow.position()) && !f.l.getBlockState(gate).getValue(FenceGateBlock.OPEN),
                            "Breeder has not walked the cow through the gate and closed it: cow=" + cow.position()
                            + " worker=" + f.v.position() + " workData=" + f.s.industry);
                    check(!area.contains(chicken.position()) && chicken.isAlive() && !chicken.getPersistentData().contains("KCIndustryStation"),
                            "Released chicken was recovered with the cow");
                }).thenExecute(() -> f.v.setNoAi(true)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=140,environment="residenciasaldeoes:batch/herd_gate_lease")
    public static void eviction_gate_waits_for_crossing_and_closes_with_animals_clear(GameTestHelper h){
        var f=fixture(h,Profession.BUTCHER);
        var gate=f.p.south(3).above();
        for(var floor:BlockPos.betweenClosed(gate.offset(-2,-1,-2),gate.offset(2,-1,3)))
            f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        f.l.setBlockAndUpdate(gate,Blocks.OAK_FENCE_GATE.defaultBlockState()
            .setValue(FenceGateBlock.FACING,Direction.SOUTH).setValue(FenceGateBlock.OPEN,true));
        var nearby=penAnimal(f,net.minecraft.world.entity.EntityType.CHICKEN,gate.south().below());
        nearby.setNoAi(true);
        check(WorkerGates.restoreFenceGateLease(f.l,f.v,gate,f.l.getGameTime()+30),"Could not restore crossing lease");
        h.startSequence().thenIdle(20).thenExecute(()->{
            check(f.l.getBlockState(gate).getValue(FenceGateBlock.OPEN),"Closed before the scheduled crossing");
            nearby.setPos(Vec3.atBottomCenterOf(gate));
        }).thenIdle(25).thenExecute(()->{
            check(f.l.getBlockState(gate).getValue(FenceGateBlock.OPEN),"Closed on an animal in the opening");
            nearby.setPos(Vec3.atBottomCenterOf(gate.south()));
        }).thenWaitUntil(()->{
            check(!f.l.getBlockState(gate).getValue(FenceGateBlock.OPEN),"A nearby animal outside the opening prevented closure");
            check(nearby.isAlive()&&nearby.blockPosition().equals(gate.south()),"Closing displaced or hurt the animal");
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=45,environment="residenciasaldeoes:batch/kc153_bounds")
    public static void collector_area_choices_are_exact_and_persist(GameTestHelper h){
        var f=fixture(h,Profession.COLLECTOR);
        int[] widths={25,55,75,100,125};
        for(int n=1;n<=5;n++){
            level(f,n,(n-1)*25L);
            if(n>1)check(IndustrialRules.size(f.l,f.s)==widths[n-2],"level automatically expanded the area");
            for(int locked=n;locked<widths.length;locked++)
                check(!IndustrialRules.selectSize(f.l,f.s,widths[locked]),"collector accepted a locked area");
            int width=widths[n-1];
            check(IndustrialRules.collectorOption(width)==n-1,"screen selection index did not match the configured width");
            check(IndustrialRules.selectSize(f.l,f.s,width),"collector width not selectable");
            var area=IndustrialWork.area(f.l,f.s);
            check(area.getXsize()==width&&area.getZsize()==width&&area.getYsize()==15,"incorrect collector bounds");
            check(area.minX==f.p.getX()-width/2&&area.maxX==f.p.getX()+width-width/2,"incorrect centering");
            var copy=EmploymentData.load(EmploymentData.get(f.l).save(new CompoundTag())).station(f.s.id);
            check(IndustrialRules.size(f.l,copy)==width,"collector selection failed to persist");
        }
        check(!IndustrialRules.selectSize(f.l,f.s,101)&&IndustrialRules.size(f.l,f.s)==125,"accepted an unsupported width");
        check(IndustrialRules.selectSize(f.l,f.s,25)&&IndustrialRules.size(f.l,f.s)==25,"unlocked collector could not select smaller area");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=400,environment="residenciasaldeoes:batch/collector_bound_freight")
    public static void collector_walks_between_the_manually_bound_source_and_destination(GameTestHelper h){
        var isolated=new IsolatedGameTestArea(h,new BlockPos(-8192,0,-8192));
        isolated.whenReady(h,()->{
            var f=fixture(h,Profession.COLLECTOR,52,isolated.offset,post->{});
            for(var floor:BlockPos.betweenClosed(f.p.offset(-7,0,-3),f.p.offset(7,0,4))){
                if(!floor.equals(f.p))f.l.setBlock(floor,Blocks.STONE.defaultBlockState(),3);
                for(int above=1;above<=4;above++)f.l.setBlock(floor.above(above),Blocks.AIR.defaultBlockState(),3);
            }
            var origin=f.p.west(5).above();
            var destination=f.p.east(5).above();
            var incoming=bindOverlapBarrel(f.l,f.s,origin);
            var outgoing=bindOverlapBarrel(f.l,f.s,destination);
            var offered=new ItemStack(Items.AMETHYST_SHARD,7);
            br.com.kraftcity.persistence.ItemMetadata.update(offered, data -> data.putString("test", "transport"));
            incoming.setItem(0,offered.copy());
            f.s.industry.putLong("collector_source_pos",origin.asLong());
            f.s.industry.store("collector_source_id", net.minecraft.core.UUIDUtil.CODEC,br.com.kraftcity.persistence.KraftBlockMetadata.get(incoming).read("KraftCityDiscardIdentity", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
            var restored=EmploymentData.load(EmploymentData.get(f.l).save(new CompoundTag())).station(f.s.id);
            check(origin.equals(br.com.kraftcity.logistics.DiscardBinding.sourcePosition(f.l,restored))
                &&destination.equals(br.com.kraftcity.logistics.DiscardBinding.boundPosition(f.l,restored)),"Saved links changed");
            f.v.setPos(Vec3.atBottomCenterOf(f.p.south().above()));
            f.v.setNoAi(false);
            h.startSequence().thenIdle(5).thenExecute(()->{
                check(incoming.countItem(Items.AMETHYST_SHARD)==7&&outgoing.isEmpty(),"Remote transport");
            }).thenWaitUntil(()->{
                check(incoming.isEmpty()&&count(f,Items.AMETHYST_SHARD)==7,"No physical withdrawal at "+f.v.position());
                check(f.v.distanceToSqr(Vec3.atCenterOf(origin))<=9&&outgoing.isEmpty(),"Withdrawal did not precede travel");
            }).thenWaitUntil(()->{
                check(ItemStack.matches(outgoing.getItem(0),offered)&&count(f,Items.AMETHYST_SHARD)==0,
                    "The collector did not deliver the exact tagged stack. Worker "+f.v.position()
                        +" carrying "+count(f,Items.AMETHYST_SHARD)+", deposit "+br.com.kraftcity.persistence.ItemStackNbt.write(outgoing.getItem(0)));
                check(f.v.distanceToSqr(Vec3.atCenterOf(destination))<=9,"Remote deposit");
            }).thenExecute(()->{
                f.s.industry.putLong("collector_source_pos",destination.asLong());
                f.s.industry.store("collector_source_id", net.minecraft.core.UUIDUtil.CODEC,br.com.kraftcity.persistence.KraftBlockMetadata.get(outgoing).read("KraftCityDiscardIdentity", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
            }).thenIdle(45).thenExecute(()->{
                check(ItemStack.matches(outgoing.getItem(0),offered)&&count(f,Items.AMETHYST_SHARD)==0,"Same inventory cycled");
                f.v.setNoAi(true);
                isolated.release();
            }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=300,environment="residenciasaldeoes:batch/kc153_collector_edges")
    public static void collector_picks_up_corner_items_but_leaves_adjacent_outside_items(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(45056,0,43008));
        var post=h.absolutePos(new BlockPos(8,222,8)).offset(area.offset);
        for(int width:new int[]{25,55,75,100,125}){
            int min=-width/2,max=width-width/2-1;
            area.include(post.offset(min-1,0,min-1),post.offset(min+1,0,min+1));
            area.include(post.offset(max-1,0,max-1),post.offset(max+1,0,max+1));
            area.include(post.offset(min-1,0,max-1),post.offset(min+1,0,max+1));
            area.include(post.offset(max-1,0,min-1),post.offset(max+1,0,min+1));
        }
        area.whenReady(h,()->exerciseCollectorCorners(h,area));
    }

    private static void exerciseCollectorCorners(GameTestHelper h,IsolatedGameTestArea area){
        var f=fixture(h,Profession.COLLECTOR,220,area.offset,post->{});
        int[] widths={25,55,75,100,125};
        var directions=List.of(Direction.NORTH,Direction.SOUTH,Direction.WEST,Direction.EAST);
        var cells=new ArrayList<BlockPos>();
        for(int width:widths){
            int min=-width/2,max=width-width/2-1;
            cells.addAll(List.of(f.p.offset(min,1,min),f.p.offset(max,1,max),
                f.p.offset(min,1,max),f.p.offset(max,1,min)));
        }
        var outsideCells=new ArrayList<BlockPos>();
        for(int i=0;i<cells.size();i++){
            var cell=cells.get(i);
            var outside=cell.relative(directions.get(i%4));
            outsideCells.add(outside);
        }
        h.startSequence().thenWaitUntil(()->check(cells.stream().allMatch(f.l::isPositionEntityTicking)
            &&outsideCells.stream().allMatch(f.l::isPositionEntityTicking),"corner chunks did not start ticking"))
            .thenExecute(()->{
                for(int n=1;n<=widths.length;n++){
                    level(f,n,(n-1)*25L);
                    int width=widths[n-1];
                    check(IndustrialRules.selectSize(f.l,f.s,width),"collector width");
                    for(int i=(n-1)*4;i<n*4;i++){
                        var cell=cells.get(i);
                        var outside=outsideCells.get(i);
                        f.l.setBlockAndUpdate(cell.below(),Blocks.STONE.defaultBlockState());
                        f.l.setBlockAndUpdate(outside.below(),Blocks.STONE.defaultBlockState());
                        var permitted=loose(f,cell,Items.COBBLESTONE);
                        var excluded=loose(f,outside,Items.DIRT);
                        f.v.setPos(Vec3.atBottomCenterOf(cell));
                        int before=count(f,Items.COBBLESTONE);
                        check(br.com.kraftcity.industry.FarmerLogistics.collect(f.l,f.s,f.v)
                            &&!permitted.isAlive()&&count(f,Items.COBBLESTONE)==before+1,
                            "collector missed corner "+width+" at "+cell);
                        check(excluded.isAlive()&&count(f,Items.DIRT)==0,"collector collected beyond width "+width);
                        excluded.discard();
                    }
                }
            }).thenExecute(area::release).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=650,environment="residenciasaldeoes:batch/kc153_collector_travel")
    public static void collector_walks_to_a_far_drop_at_maximum_area_with_many_candidates(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,BlockPos.ZERO);
        var post=h.absolutePos(new BlockPos(8,252,8));
        area.include(post.offset(0,0,-2),post.offset(64,0,22));
        area.whenReady(h,()->{
            var f=fixture(h,Profession.COLLECTOR,250,unused->{});
            level(f,5,100);
            check(IndustrialRules.selectSize(f.l,f.s,125),"collector width");
            for(var floor:BlockPos.betweenClosed(f.p.offset(0,0,-2),f.p.offset(62,0,2))){
                if(!floor.equals(f.p))f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
            }
            var targetPos=f.p.east(48).above();
            var center=Vec3.atBottomCenterOf(targetPos);
            var target=new net.minecraft.world.entity.item.ItemEntity(f.l,center.x,center.y,center.z,new ItemStack(Items.COBBLESTONE));
            target.setDeltaMovement(Vec3.ZERO);
            target.setNoGravity(true);
            f.v.setPos(Vec3.atBottomCenterOf(f.p.east(2).above()));
            check(f.l.addFreshEntity(target)&&count(f,Items.COBBLESTONE)==0,"drop did not start on the floor");
            for(int i=0;i<220;i++){
                var item=loose(f,f.p.offset(52+i%11,1,3+i/11),Items.DIRT);
                item.setNoGravity(true);
            }
            f.v.setNoAi(false);
            h.startSequence().thenWaitUntil(()->check(!target.isAlive()&&count(f,Items.COBBLESTONE)==1
                    &&f.v.distanceToSqr(target.position())<4,"collector did not physically reach the distant drop: "+f.v.position()))
                .thenExecute(()->{
                    f.v.setNoAi(true);
                    area.release();
                }).thenSucceed();
        });
    }

    private static void keepCollectorTestChunk(F f,BlockPos pos,Set<ChunkPos> tickets){
        var chunk=new ChunkPos(pos);
        if(f.l.setChunkForced(chunk.x,chunk.z,true))tickets.add(chunk);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=45,environment="residenciasaldeoes:batch/kc153_collector_sharing")
    public static void two_collectors_cannot_take_the_same_drop(GameTestHelper h){
        var f=fixture(h,Profession.COLLECTOR,32,post->{});
        var secondPost=f.p.east(4);
        f.l.setBlockAndUpdate(secondPost,WorkModule.INDUSTRIAL.get().defaultBlockState());
        var second=((WorkBlockEntity)f.l.getBlockEntity(secondPost)).station();
        var worker=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        worker.setNoAi(true);
        worker.setAge(0);
        var shared=f.p.east(2).above();
        f.l.setBlockAndUpdate(shared.below(),Blocks.STONE.defaultBlockState());
        worker.setPos(Vec3.atBottomCenterOf(shared));
        f.l.addFreshEntity(worker);
        var home=ResidenceData.get(f.l).owner(f.v.getUUID());
        check(ResidenceData.get(f.l).link(f.l,home.pos,worker).equals("ok"),"second collector residence");
        var employer=WorkerActor.get(f.l,new GameProfile(UUID.randomUUID(),"SharedCollector"));
        employer.setPos(worker.position());
        second.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,EmploymentConfig.cost(Profession.Sector.INDUSTRIAL)));
        check(Employment.hire(employer,second,worker.getUUID(),Profession.COLLECTOR).equals("ok"),"second collector hiring");
        f.v.setPos(Vec3.atBottomCenterOf(shared));
        var item=loose(f,shared,Items.COBBLESTONE);
        check(br.com.kraftcity.industry.FarmerLogistics.collect(f.l,f.s,f.v),"first collector did not pick up");
        check(!br.com.kraftcity.industry.FarmerLogistics.collect(f.l,second,worker)
            &&!item.isAlive()&&count(f,Items.COBBLESTONE)==1&&second.countItem(Items.COBBLESTONE)==0,
            "overlapping collectors duplicated the drop");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=45,environment="residenciasaldeoes:batch/kc153_bounds")
    public static void husbandry_capacity_follows_selected_width(GameTestHelper h){
        var f=fixture(h,Profession.BUTCHER);
        check(!IndustrialRules.selectSize(f.l,f.s,9),"level one unlocked nine-block area");
        level(f,5,100);
        check(IndustrialRules.husbandryCapacity(f.l,f.s)==2,"level expanded capacity");
        for(int width:new int[]{7,9,11,13,15}){
            check(IndustrialRules.selectSize(f.l,f.s,width),"unavailable width "+width);
            check(IndustrialRules.husbandryCapacity(f.l,f.s)==(width-3)/2,"capacity for width "+width);
        }
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=180,environment="residenciasaldeoes:batch/kc153_stock")
    public static void shepherd_preserves_hidden_items_when_stock_is_full(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(8192,0,8192));
        area.whenReady(h,()->{
            var f=fixture(h,Profession.SHEPHERD,0,area.offset,post->{});
            for(int i=0;i<EmploymentData.COMMON;i++)f.s.setItem(i,new ItemStack(Items.STONE,64));
            f.s.setItem(29,new ItemStack(Items.DIAMOND,11));
            f.s.setItem(30,new ItemStack(Items.BUCKET,2));
            IndustrialWork.replenish(f.s);
            check(f.s.getItem(29).getCount()==11&&f.s.getItem(30).getCount()==2,"full stock lost legacy items");
            f.s.setItem(0,ItemStack.EMPTY);
            f.s.setItem(1,ItemStack.EMPTY);
            IndustrialWork.replenish(f.s);
            IndustrialWork.replenish(f.s);
            check(f.s.getItem(29).isEmpty()&&f.s.getItem(30).isEmpty()
                &&count(f,Items.DIAMOND)==11&&count(f,Items.BUCKET)==2,"legacy items were not conserved");
            area.release();
            h.succeed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=45,environment="residenciasaldeoes:batch/kc153_shifts")
    public static void butcher_waits_for_the_evening_bound_chest(GameTestHelper h){
        checksEveningDiscard(h,Profession.BUTCHER,Items.EGG);
    }

    // Each test controls the shared world clock through the end of its shift.
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=45,environment="residenciasaldeoes:batch/kc153_shepherd_shift")
    public static void shepherd_waits_for_the_evening_bound_chest(GameTestHelper h){
        checksEveningDiscard(h,Profession.SHEPHERD,br.com.kraftcity.test.ForgeFixtures.wool(net.minecraft.world.item.DyeColor.WHITE).asItem());
    }

    private static void checksEveningDiscard(GameTestHelper h,Profession profession,Item product){
        var f=fixture(h,profession);
        var at=f.p.east().above();
        f.l.setBlockAndUpdate(at,Blocks.BARREL.defaultBlockState());
        var barrel=(BarrelBlockEntity)f.l.getBlockEntity(at);
        var token=UUID.randomUUID();
        br.com.kraftcity.persistence.KraftBlockMetadata.get(barrel).store("KraftCityDiscardIdentity", net.minecraft.core.UUIDUtil.CODEC, token);
        f.s.industry.store("discard_binding_id", net.minecraft.core.UUIDUtil.CODEC,token);
        f.s.industry.putLong("discard_binding_pos",at.asLong());
        f.v.setPos(Vec3.atBottomCenterOf(at.south()));
        f.v.setNoAi(false);
        f.s.setItem(0,new ItemStack(product,5));
        for(long time:new long[]{1000,11000}){
            br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, time);
            IndustrialWork.deposit(f.l,f.s,f.v);
            FarmerLogistics.beforeHome(f.l,f.v);
            check(barrel.isEmpty()&&count(f,product)==5,"daytime discard");
        }
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 12000);
        // The full batch can place the test across a chunk edge. The server must
        // update the villager's section before the residence tick can own its route.
        h.startSequence().thenWaitUntil(()->check(barrel.countItem(product)==5&&count(f,product)==0,
            "evening discard missing")).thenExecute(()->{
                f.s.setItem(0,new ItemStack(product,1));
                FarmerLogistics.beforeHome(f.l,f.v);
                check(barrel.countItem(product)==5&&count(f,product)==1,"duplicate evening departure");
                f.s.industry.putLong("farmer_discard_until",f.l.getGameTime());
                check(!FarmerLogistics.beforeHome(f.l,f.v)&&count(f,product)==1
                    &&f.s.industry.getCompoundOrEmpty("alerts").contains("discard_pending"),"expired delivery lost stock or warning");
                f.v.setNoAi(true);
            }).thenIdle(4).thenExecute(()->br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 1000)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=50,environment="residenciasaldeoes:batch/kc153_front")
    public static void automatic_gate_uses_four_facings_and_moves_an_old_owned_gate(GameTestHelper h){
        var f=animalPen(h,Profession.SHEPHERD);
        for(var at:BlockPos.betweenClosed(f.p.offset(-5,0,-5),f.p.offset(5,0,5)))
            if(!at.equals(f.p)&&!f.l.getBlockState(at).is(ResidenciasDosAldeoes.ANCHOR.get()))
                f.l.setBlockAndUpdate(at,Blocks.STONE.defaultBlockState());
        for(var facing:Direction.Plane.HORIZONTAL){
            f.l.setBlockAndUpdate(f.p,f.l.getBlockState(f.p).setValue(WorkBlock.FACING,facing));
            var front=f.p.relative(facing,4).above();
            var rear=f.p.relative(facing.getOpposite(),4).above();
            f.v.setPos(Vec3.atBottomCenterOf(front.relative(facing.getOpposite())));
            f.l.removeBlock(front,false);
            f.s.industry.put("butcher_gate",br.com.kraftcity.persistence.ItemStackNbt.write(new ItemStack(Items.OAK_FENCE_GATE)));
            IndustrialWork.tick(f.l,f.s);
            check(f.l.getBlockState(front).is(Blocks.OAK_FENCE_GATE),"new gate did not face "+facing);
            f.l.setBlockAndUpdate(front,Blocks.OAK_FENCE.defaultBlockState());
            f.l.setBlockAndUpdate(rear,Blocks.OAK_FENCE_GATE.defaultBlockState()
                .setValue(FenceGateBlock.FACING,facing));
            var owned=new CompoundTag();
            owned.putString(Long.toString(front.asLong()),"minecraft:oak_fence");
            owned.putString(Long.toString(rear.asLong()),"minecraft:oak_fence_gate");
            f.s.industry.put("husbandry_fence_placements",owned);
            IndustrialWork.tick(f.l,f.s);
            check(f.l.getBlockState(front).is(Blocks.OAK_FENCE_GATE)
                &&f.l.getBlockState(rear).is(Blocks.OAK_FENCE),"closed gate relocation failed for "+facing);
            f.l.setBlockAndUpdate(front,Blocks.OAK_FENCE.defaultBlockState());
        }
        f.v.setNoAi(true);
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=950,environment="residenciasaldeoes:batch/kc153_three_cows")
    public static void three_cow_pen_blocks_a_fourth_and_respects_breeding_cooldown(GameTestHelper h){
        var f=butcherPen(h);
        for(var pos:BlockPos.betweenClosed(f.p.offset(-7,0,-7),f.p.offset(7,0,7))){
            if(!pos.equals(f.p)&&!f.l.getBlockState(pos).is(ResidenciasDosAldeoes.ANCHOR.get()))
                f.l.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
            int radius=Math.max(Math.abs(pos.getX()-f.p.getX()),Math.abs(pos.getZ()-f.p.getZ()));
            if(radius==4||radius==5)f.l.setBlockAndUpdate(pos.above(),Blocks.OAK_FENCE.defaultBlockState());
        }
        var gate=f.p.north(5).above();
        f.l.setBlockAndUpdate(gate,Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.OPEN,true)
            .setValue(FenceGateBlock.FACING,Direction.SOUTH));
        level(f,2,25);
        check(IndustrialRules.selectSize(f.l,f.s,9),"nine-block area");
        configure(f,HerdQuotas.Species.COW,3);
        f.s.setItem(27,new ItemStack(Items.IRON_AXE));
        var first=penAnimal(f,net.minecraft.world.entity.EntityType.COW,f.p.south(2).west());
        var second=penAnimal(f,net.minecraft.world.entity.EntityType.COW,f.p.south(2));
        var third=penAnimal(f,net.minecraft.world.entity.EntityType.COW,f.p.south(2).east());
        var fourth=penAnimal(f,net.minecraft.world.entity.EntityType.COW,f.p.north(6));
        fourth.setNoAi(true);
        var child=new Cow[1];
        h.startSequence().thenWaitUntil(()->{
            check(f.s.industry.getListOrEmpty("butcher_herd").size()==3,"waiting for three cows");
            check(first.isAlive()&&second.isAlive()&&third.isAlive(),"initial herd changed");
        }).thenExecute(()->{
            fourth.move(net.minecraft.world.entity.MoverType.SELF,new Vec3(0,0,1.25));
            check(fourth.getZ()<gate.getZ()+.5,"fourth adult moved through the open gate");
            fourth.setPos(Vec3.atBottomCenterOf(f.p.east(3).above()));
            f.s.setItem(28,new ItemStack(Items.WHEAT,8));
        }).thenWaitUntil(()->{
            child[0]=f.l.getEntitiesOfClass(Cow.class,IndustrialWork.area(f.l,f.s),Cow::isBaby)
                .stream().findFirst().orElse(null);
            check(child[0]!=null,"waiting for the calf");
        }).thenIdle(125).thenExecute(()->{
            check(!fourth.getPersistentData().read("KCHerdWorker", net.minecraft.core.UUIDUtil.CODEC).isPresent(),"forced adult admitted as a breeder");
            check(f.l.getEntitiesOfClass(Cow.class,IndustrialWork.area(f.l,f.s),Cow::isBaby).size()==1
                &&f.s.getItem(EmploymentData.INPUT_B).is(Items.WHEAT)
                &&f.s.getItem(EmploymentData.INPUT_B).getCount()==6,"same species started a second cycle during vanilla cooldown");
            var saved=EmploymentData.load(EmploymentData.get(f.l).save(new CompoundTag())).station(f.s.id);
            var cycles=saved.industry.getListOrEmpty("butcher_cycles");
            check(cycles.size()==1&&cycles.getCompoundOrEmpty(0).read("child", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(child[0].getUUID()),"lost saved cycle");
            child[0].setAge(-1);
        }).thenWaitUntil(()->{
            check(first.isAlive()&&second.isAlive()&&third.isAlive()
                &&!fourth.isAlive()&&!child[0].isAlive()&&!child[0].isBaby()
                &&f.s.industry.getListOrEmpty("butcher_herd").size()==3,
                "expected the forced surplus and adult descendant to be slaughtered while keeping three breeders");
        }).thenExecute(()->f.v.setNoAi(true)).thenSucceed();
    }

    private static F butcherPen(GameTestHelper h){return animalPen(h,Profession.BUTCHER);}

    private static F animalPen(GameTestHelper h,Profession profession){
        return animalPen(fixture(h,profession));
    }

    private static F animalPen(F f){
        for(var pos:BlockPos.betweenClosed(f.p.offset(-5,0,-5),f.p.offset(5,0,5)))
            if(!pos.equals(f.p))f.l.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
        for(var pos:BlockPos.betweenClosed(f.p.offset(-4,1,-4),f.p.offset(4,1,4)))
            if(Math.abs(pos.getX()-f.p.getX())==4||Math.abs(pos.getZ()-f.p.getZ())==4)
                f.l.setBlockAndUpdate(pos,Blocks.OAK_FENCE.defaultBlockState());
        f.v.setPos(Vec3.atBottomCenterOf(f.p.south().above()));
        f.v.setNoAi(false);
        return f;
    }

    private static <T extends Animal> T penAnimal(F f,EntityType<T> type,BlockPos pos){
        var animal=type.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        animal.setPos(Vec3.atBottomCenterOf(pos.above()));
        animal.setAge(0);
        f.l.addFreshEntity(animal);
        return animal;
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void shepherd_shears_never_kills_and_expansion_only_breeding(GameTestHelper h){
        var f=fixture(h,Profession.SHEPHERD);f.s.setItem(27,new ItemStack(Items.SHEARS));f.s.setItem(28,new ItemStack(Items.WHEAT,4));
        var a=animal(f,net.minecraft.world.entity.EntityType.SHEEP,false);var b=animal(f,net.minecraft.world.entity.EntityType.SHEEP,false);step(f,2);
        check(a.isSheared()&&b.isSheared()&&a.isAlive()&&b.isAlive(),"shepherd killed or failed to shear");step(f,1);
        check(f.s.getItem(28).getCount()==4,"bred at adult capacity");
        level(f,2,25);step(f,1);
        check(f.s.getItem(28).getCount()==4,"level alone expanded the selected pasture");
        check(IndustrialRules.selectSize(f.l,f.s,9),"could not expand the selected pasture");
        step(f,1);check(f.l.getEntitiesOfClass(Sheep.class,IndustrialWork.area(f.l,f.s),Sheep::isBaby).size()==1,"expansion failed breeding");h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void shepherd_progress_thresholds_and_broken_tool_stop(GameTestHelper h){
        var f=fixture(h,Profession.SHEPHERD);var sheep=animal(f,net.minecraft.world.entity.EntityType.SHEEP,false);f.s.setItem(27,new ItemStack(Items.SHEARS));
        for(int i=1;i<=100;i++){sheep.setSheared(false);step(f,1);var p=WorkforceData.get(f.l).progress(f.v.getUUID(),Profession.SHEPHERD.id());check(p.xp()==i&&p.level()==Math.min(5,1+i/25),"shearing progression #"+i);}
        var tool=new ItemStack(Items.SHEARS);tool.setDamageValue(tool.getMaxDamage()-1);f.s.setItem(27,tool);sheep.setSheared(false);
        step(f,1);sheep.setSheared(false);step(f,1);check(f.s.getItem(27).isEmpty(),"tool did not break");sheep.setSheared(false);step(f,1);check(!sheep.isSheared(),"worked with broken tool");h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void fractional_wear_is_exact_for_every_level_and_survives_nbt(GameTestHelper h){
        var f=fixture(h,Profession.SHEPHERD);
        for(int level=1;level<=5;level++){
            level(f,level,0);var tool=new ItemStack(Items.SHEARS);
            for(int i=0;i<3;i++)IndustrialRules.wear(f.l,f.s,tool);
            tool=br.com.kraftcity.persistence.ItemStackNbt.read(br.com.kraftcity.persistence.ItemStackNbt.write(tool));IndustrialRules.wear(f.l,f.s,tool);
            check(tool.getDamageValue()==7-level&&br.com.kraftcity.persistence.ItemMetadata.copyOrEmpty(tool).getIntOr("KraftCityWearQuarters", 0)==0,"fractional wear Lv"+level);
        }h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=420,environment="residenciasaldeoes:batch/universal_professional_supply")
    public static void farmer_walks_to_own_bound_discard_and_replants_without_taking_other_goods(GameTestHelper h){
        var f=fixture(h,Profession.FARMER,4,post->{});
        for(var pos:BlockPos.betweenClosed(f.p.offset(-4,-1,-4),f.p.offset(12,-1,4)))
            f.l.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
        var planting=f.p.east().above();
        f.l.setBlockAndUpdate(planting.below(),Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE,7));
        f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.IRON_HOE));
        var chest=bindOverlapBarrel(f.l,f.s,f.p.east(6));
        check(chest.getBlockPos().equals(br.com.kraftcity.logistics.DiscardBinding.boundPosition(f.l,f.s)),"fixture discard is not valid");
        chest.setItem(0,new ItemStack(Items.WHEAT_SEEDS,2));
        chest.setItem(1,new ItemStack(Items.BEETROOT,16));
        f.v.setNoAi(false);
        h.startSequence().thenExecuteAfter(10,()->check(chest.countItem(Items.WHEAT_SEEDS)==2,"seed was taken at a distance"))
                .thenWaitUntil(()->{
                    check(f.l.getBlockState(planting).is(Blocks.WHEAT),"farmer did not plant reclaimed seed: "
                            +f.v.position()+" chest="+chest.countItem(Items.WHEAT_SEEDS)
                            +" stock="+count(f,Items.WHEAT_SEEDS)+" soil="+f.l.getBlockState(planting.below())
                            +" crop="+f.l.getBlockState(planting));
                    check(chest.countItem(Items.WHEAT_SEEDS)==1&&chest.countItem(Items.BEETROOT)==16,
                            "more than the needed seed was withdrawn");
                }).thenSucceed();
    }

    private static BlockPos fishingWater(F f){
        var center=f.p.below(2);
        for(var pos:BlockPos.betweenClosed(center.offset(-2,-1,-2),center.offset(2,1,2)))
            f.l.setBlock(pos,Blocks.WATER.defaultBlockState(),Block.UPDATE_CLIENTS);
        f.v.setPos(Vec3.atBottomCenterOf(f.p.above()));
        return center;
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/fisher_water_sources")
    public static void fisher_validates_source_sheet_falling_columns_and_submerged_supports(GameTestHelper h) {
        var f=fixture(h,Profession.FISHERMAN);
        var center=fishingWater(f);
        check(IndustrialWork.validWater(f.l,center),"75 source positions rejected");
        var middle=center.west().north();
        f.l.setBlock(middle,Blocks.WATER.defaultBlockState()
                .setValue(net.minecraft.world.level.block.LiquidBlock.LEVEL,8),Block.UPDATE_CLIENTS);
        check(IndustrialWork.validWater(f.l,center),"Source-fed full falling column rejected");
        f.l.setBlock(middle.above(),Blocks.WATER.defaultBlockState()
                .setValue(net.minecraft.world.level.block.LiquidBlock.LEVEL,8),Block.UPDATE_CLIENTS);
        check(!IndustrialWork.validWater(f.l,center),"Falling water accepted as part of the source surface");
        f.l.setBlock(middle.above(),Blocks.WATER.defaultBlockState(),Block.UPDATE_CLIENTS);
        f.l.setBlock(middle,Blocks.OAK_FENCE.defaultBlockState()
                .setValue(net.minecraft.world.level.block.FenceBlock.WATERLOGGED,true),Block.UPDATE_CLIENTS);
        check(!IndustrialWork.validWater(f.l,center),"Waterlogged pillar accepted inside open volume");
        f.l.setBlock(middle,Blocks.WATER.defaultBlockState(),Block.UPDATE_CLIENTS);
        var edge=center.offset(2,-1,-2);
        f.l.setBlock(edge,Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS);
        check(!IndustrialWork.validWater(f.l,center),"Incomplete lower corner accepted");
        f.l.setBlock(edge,Blocks.WATER.defaultBlockState(),Block.UPDATE_CLIENTS);
        check(IndustrialWork.validWater(f.l,center),"Repaired open volume still rejected");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=150,environment="residenciasaldeoes:batch/fisher_stock_revision")
    public static void fisher_requires_complete_water_and_completes_real_fish_table(GameTestHelper h){
        var f=fixture(h,Profession.FISHERMAN);
        f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.FISHING_ROD));
        var center=fishingWater(f);
        check(IndustrialWork.validWater(f.l,center),"water 5x5x3 rejected");
        level(f,1,24);
        int duration=FishermanWork.duration(1);
        int interval=EmploymentConfig.ACTION_TICKS.get();
        f.s.industry.putInt("fish_elapsed",duration-2*interval);
        step(f,1);
        h.startSequence().thenWaitUntil(()->{
            step(f,1);
            check(f.s.industry.getIntOr("fish_elapsed", 0)>=duration-interval,"active cycle did not advance");
        }).thenExecute(()->{
            f.l.setBlock(center.east(2),Blocks.STONE.defaultBlockState(),Block.UPDATE_CLIENTS);
            check(!IndustrialWork.validWater(f.l,center),"incomplete water accepted");
        }).thenIdle(2*interval).thenExecute(()->{
            check(f.s.industry.getIntOr("fish_elapsed", 0)==duration-interval&&countFish(f)==0,"invalid water advanced a cycle");
            f.l.setBlock(center.east(2),Blocks.WATER.defaultBlockState(),Block.UPDATE_CLIENTS);
            step(f,1);
            check(countFish(f)==0,"fish granted immediately after resuming");
        }).thenWaitUntil(()->{
            step(f,1);
            check(countFish(f)==1&&f.s.industry.getIntOr("fish_elapsed", 0)<interval,"Lv1 catch or cycle reset failed");
            var progress=WorkforceData.get(f.l).progress(f.v.getUUID(),Profession.FISHERMAN.id());
            check(progress.equals(new WorkforceData.Progress(2,25)),"The 25th real catch did not increase the level");
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=240,environment="residenciasaldeoes:batch/fisher_stock_revision")
    public static void fisher_levels_use_five_durations_and_all_seven_rods_land_one_fish(GameTestHelper h){
        var f=fixture(h,Profession.FISHERMAN);
        fishingWater(f);
        var rods=IndustrialTools.matrix().get(4);
        var durations=new int[]{6000,4800,3600,2400,1200};
        var sequence=h.startSequence();
        for(int tier=0;tier<rods.size();tier++){
            int level=Math.min(5,tier+1);
            int captures=(level-1)*25;
            var rod=rods.get(tier);
            int duration=durations[level-1];
            sequence.thenExecute(()->{
                check(FishermanWork.duration(level)==duration,"incorrect duration at Lv"+level);
                level(f,level,captures);
                f.s.setItem(EmploymentData.TOOL,new ItemStack(rod));
                for(int slot=0;slot<EmploymentData.COMMON;slot++)f.s.setItem(slot,ItemStack.EMPTY);
                f.s.industry.putInt("fish_duration",duration);
                f.s.industry.putInt("fish_elapsed",duration-EmploymentConfig.ACTION_TICKS.get());
                step(f,1);
            }).thenWaitUntil(()->{
                step(f,1);
                check(countFish(f)==1,"expected one fish with "+rod+" at Lv"+level);
                var result=WorkforceData.get(f.l).progress(f.v.getUUID(),Profession.FISHERMAN.id());
                check(result.xp()==captures+1&&result.level()==level,"a real catch must add exactly one capture");
            });
        }
        sequence.thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=280,environment="residenciasaldeoes:batch/kc178_fisher_discard")
    public static void fisher_stores_four_catches_and_walks_to_discard_the_fifth(GameTestHelper h){
        var f=fixture(h,Profession.FISHERMAN,8,post->{});
        fishingWater(f);
        for(int x=1;x<=5;x++)f.l.setBlockAndUpdate(f.p.east(x),Blocks.OAK_PLANKS.defaultBlockState());
        var chest=bindOverlapBarrel(f.l,f.s,f.p.east(4).above());
        f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.FISHING_ROD));
        f.s.setItem(EmploymentData.INPUT_A,new ItemStack(Items.STRING,3));
        for(int i=1;i<=4;i++){
            f.s.industry.put("fish_pending",br.com.kraftcity.persistence.ItemStackNbt.write(new ItemStack(Items.COD)));
            step(f,1);
            check(countFish(f)==i&&f.s.industry.getIntOr("fish_since_discard", 0)==i,"Expected one stored catch");
        }
        var restored=EmploymentData.load(EmploymentData.get(f.l).save(new CompoundTag())).station(f.s.id);
        check(restored.industry.getIntOr("fish_since_discard", 0)==4,"Saved station lost its discard counter");
        f.v.setNoAi(false);
        h.startSequence().thenIdle(25).thenExecute(()->{
            check(chest.countItem(Items.COD)==0&&countFish(f)==4,"Discard happened before five catches");
            f.s.industry.put("fish_pending",br.com.kraftcity.persistence.ItemStackNbt.write(new ItemStack(Items.COD)));
            step(f,1);
        }).thenWaitUntil(()->{
            check(chest.countItem(Items.COD)==5&&countFish(f)==0,"Waiting for five catches in the bound chest");
            check(f.v.distanceToSqr(Vec3.atCenterOf(chest.getBlockPos()))<3,"Deposited remotely");
            check(f.s.industry.getIntOr("fish_since_discard", 0)==0&&f.s.countItem(Items.STRING)==3
                    &&f.s.getItem(EmploymentData.TOOL).is(Items.FISHING_ROD),"Discard lost equipment or counter");
        }).thenWaitUntil(()->check(f.p.above().distToCenterSqr(f.v.position())<2.5,"Fisher did not return to the dock"))
            .thenExecute(()->f.v.setNoAi(true)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=360,environment="residenciasaldeoes:batch/kc178_fisher_early_discard")
    public static void fisher_discards_when_full_or_at_sunset_and_preserves_stock_if_blocked(GameTestHelper h){
        var f=fixture(h,Profession.FISHERMAN,8,post->{});
        fishingWater(f);
        for(int x=1;x<=5;x++)f.l.setBlockAndUpdate(f.p.east(x),Blocks.OAK_PLANKS.defaultBlockState());
        var chest=bindOverlapBarrel(f.l,f.s,f.p.east(4).above());
        f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.FISHING_ROD));
        for(int i=0;i<EmploymentData.COMMON;i++)f.s.setItem(i,new ItemStack(Items.COD,64));
        for(int i=0;i<chest.getContainerSize();i++)chest.setItem(i,new ItemStack(Items.COBBLESTONE,64));
        f.s.industry.putInt("fish_since_discard",1);
        f.v.setNoAi(false);
        int total=64*EmploymentData.COMMON;
        h.startSequence().thenIdle(25).thenExecute(()->{
            check(countFish(f)==total&&f.s.industry.getIntOr("fish_since_discard", 0)==1,"Blocked discard lost stock or progress");
            chest.clearContent();
        }).thenWaitUntil(()->{
            check(chest.countItem(Items.COD)==total&&countFish(f)==0,"Stock pressure failed to bypass the five catches");
            check(f.s.industry.getIntOr("fish_since_discard", 0)==0,"Successful early discard left the counter unchanged");
        }).thenExecute(()->{
            chest.clearContent();
            f.s.setItem(0,new ItemStack(Items.SALMON));
            f.s.industry.putInt("fish_since_discard",1);
            br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 12000);
        }).thenWaitUntil(()->check(chest.countItem(Items.SALMON)==1&&countFish(f)==0
                    &&f.s.getItem(EmploymentData.TOOL).is(Items.FISHING_ROD)
                    &&f.s.industry.getIntOr("fish_since_discard", 0)==0,"Sunset did not safely deliver the remaining fish"))
            .thenExecute(()->{br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 1000);f.v.setNoAi(true);}).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=130,environment="residenciasaldeoes:batch/fisher_bite_boundaries")
    public static void fishing_bite_is_limited_to_the_final_two_hundred_active_ticks(GameTestHelper h){
        var f=fixture(h,Profession.FISHERMAN,8,post->{});
        fishingWater(f);
        f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.FISHING_ROD));
        f.v.setPos(Vec3.atBottomCenterOf(f.p.above()));
        var durations=new int[]{6000,4800,3600,2400,1200};
        for(int level=1;level<=5;level++){
            int duration=durations[level-1],bite=duration-200;
            check(FishermanWork.duration(level)==duration&&!FishermanWork.biting(bite-1,duration)
                &&FishermanWork.biting(bite,duration)&&FishermanWork.biting(duration-1,duration)
                &&!FishermanWork.biting(duration,duration),"Wrong bite state at level "+level);
        }
        h.startSequence().thenExecute(()->{
            f.s.industry.putInt("fish_elapsed",5799);
            step(f,1);
            check(f.s.industry.getIntOr("fish_elapsed", 0)==5799&&countFish(f)==0,"Did not preserve saved progress");
        }).thenIdle(1).thenExecute(()->{
            step(f,1);
            check(f.s.industry.getIntOr("fish_elapsed", 0)==5800&&countFish(f)==0,"A catch started instead of the bite");
            f.s.industry.putInt("fish_elapsed",5998);
        }).thenIdle(1).thenExecute(()->{
            step(f,1);
            check(f.s.industry.getIntOr("fish_elapsed", 0)==5999&&countFish(f)==0,"Catch was awarded a tick early");
        }).thenIdle(1).thenExecute(()->{
            step(f,1);
            check(f.s.industry.getIntOr("fish_elapsed", 0)==0&&countFish(f)==1,"Catch was not stored at exactly 6000 ticks");
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100,environment="residenciasaldeoes:batch/fisher_upgrade_and_pending")
    public static void fisher_rescales_active_progress_and_retries_an_old_catch_without_duplication(GameTestHelper h){
        var f=fixture(h,Profession.FISHERMAN,8,post->{});
        fishingWater(f);
        f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.FISHING_ROD));
        f.v.setPos(Vec3.atBottomCenterOf(f.p.above()));
        f.s.industry.putInt("fish_elapsed",5900);
        step(f,1);
        level(f,2,25);
        step(f,1);
        check(f.s.industry.getIntOr("fish_elapsed", 0)==4720&&countFish(f)==0,"changing level restarted or instantly finished the cast");
        for(int slot=0;slot<EmploymentData.COMMON;slot++)f.s.setItem(slot,new ItemStack(Items.COBBLESTONE,64));
        // The earlier release could persist a multi-fish catch while the output was full.
        f.s.industry.put("fish_pending",br.com.kraftcity.persistence.ItemStackNbt.write(new ItemStack(Items.COD,3)));
        step(f,1);
        check(countFish(f)==0&&br.com.kraftcity.persistence.ItemStackNbt.read(f.s.industry.getCompoundOrEmpty("fish_pending")).getCount()==1,
                "a blocked legacy catch was lost, duplicated, or not normalized");
        f.s.setItem(0,ItemStack.EMPTY);
        step(f,1);
        step(f,1);
        check(countFish(f)==1&&!f.s.industry.contains("fish_pending")&&WorkforceData.get(f.l)
                .progress(f.v.getUUID(),Profession.FISHERMAN.id()).xp()==26,"catch retry or counter applied more than once");
        h.succeed();
    }

    private static int countFish(F f){
        return count(f,Items.COD)+count(f,Items.SALMON)+count(f,Items.PUFFERFISH)+count(f,Items.TROPICAL_FISH);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=5100,environment="residenciasaldeoes:batch/fisher_complete_cycle")
    public static void fisher_diagram_one_north(GameTestHelper h){fullFishingExample(h,1,Direction.NORTH);}

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=5100,environment="residenciasaldeoes:batch/fisher_complete_cycle")
    public static void fisher_diagram_two_east(GameTestHelper h){fullFishingExample(h,2,Direction.EAST);}

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=5100,environment="residenciasaldeoes:batch/fisher_complete_cycle")
    public static void fisher_diagram_three_south(GameTestHelper h){fullFishingExample(h,3,Direction.SOUTH);}

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=5100,environment="residenciasaldeoes:batch/fisher_complete_cycle")
    public static void fisher_diagram_four_west(GameTestHelper h){fullFishingExample(h,4,Direction.WEST);}

    private static void fullFishingExample(GameTestHelper h,int depth,Direction front){
        var f=fixture(h,Profession.FISHERMAN,8,post->{});
        int rank=depth+1;
        level(f,rank,(rank-1)*25);
        var surface=f.p.below(depth);
        f.l.setBlock(f.p,f.l.getBlockState(f.p).setValue(WorkBlock.FACING,front),Block.UPDATE_CLIENTS);
        for(var pos:BlockPos.betweenClosed(surface.offset(-3,-3,-3),surface.offset(3,0,3))){
            int dx=Math.abs(pos.getX()-surface.getX());
            int dz=Math.abs(pos.getZ()-surface.getZ());
            var block=dx==3||dz==3||pos.getY()==surface.getY()-3?Blocks.STONE:Blocks.WATER;
            f.l.setBlock(pos,block.defaultBlockState(),Block.UPDATE_CLIENTS);
        }
        if(depth>1)f.l.setBlock(f.p.below(),Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS);
        f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.FISHING_ROD));
        f.v.setPos(Vec3.atBottomCenterOf(f.p.above()));
        f.v.setNoAi(false);
        var start=new long[]{-1};
        var target=FishermanWork.workingFeet(f.p,front,f.v.getBbWidth());
        h.startSequence().thenWaitUntil(()->{
            int elapsed=f.s.industry.getIntOr("fish_elapsed", 0);
            check(elapsed>0,"The fisherman did not start at depth "+depth+" facing "+front+": "+f.v.position());
            check(f.v.position().distanceToSqr(target)<.01,"Feet misaligned on "+front+": "+f.v.position());
            check(net.minecraft.util.Mth.wrapDegrees(f.v.getYRot()-front.toYRot())==0,"Wrong body orientation on "+front);
            start[0]=f.l.getGameTime()-elapsed;
        }).thenWaitUntil(()->{
            check(countFish(f)==1,"No catch in diagram "+depth);
            check(f.v.position().distanceToSqr(target)<.01,"The fisherman left the casting edge during the cycle");
            long elapsed=f.l.getGameTime()-start[0];
            int duration=FishermanWork.duration(rank);
            var rod=f.s.getItem(EmploymentData.TOOL);
            check(elapsed>=duration&&elapsed<=duration+2&&rod.getDamageValue()*4
                    +br.com.kraftcity.persistence.ItemMetadata.copyOrEmpty(rod).getIntOr("KraftCityWearQuarters", 0)==7-rank,"Cycle duration or rod wear at Lv"+rank+": "+elapsed);
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=3500,environment="residenciasaldeoes:batch/fisher_original_dock")
    public static void fisher_casts_into_open_water_beyond_the_intact_dock(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(30720,0,16384));
        testFishingDock(h,area,false);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1800,environment="residenciasaldeoes:batch/fisher_dock_after_swimming")
    public static void fisher_exits_the_pool_returns_up_the_intact_dock_and_catches_one_fish(GameTestHelper h){
        // Put the waking side of the bed on the other side of a chunk boundary.
        int dockZ = h.absolutePos(new BlockPos(8, 0, 8)).getZ() + 17408;
        var area = new IsolatedGameTestArea(h, new BlockPos(30720, 0, 17408 - Math.floorMod(dockZ, 16)));
        testFishingDock(h, area, true);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1800,environment="residenciasaldeoes:batch/fisher_night_from_dock")
    public static void fisher_leaves_the_raised_dock_and_climbs_home_from_the_ground(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(30720,0,18432));
        var level=h.getLevel();
        var post=h.absolutePos(new BlockPos(8,30,8)).offset(area.offset);
        var ground=post.below(4);
        var home=post.offset(8,13,-42);
        var shaft=home.south(4);
        for(int z=-50;z<=8;z+=8){
            area.include(post.offset(-6,0,z));
            area.include(post.offset(6,0,z));
            area.include(post.offset(13,0,z));
        }
        area.whenReady(h,()->{
            for(var cell:BlockPos.betweenClosed(ground.offset(-6,0,-50),ground.offset(13,0,8)))
                level.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
            for(var cell:BlockPos.betweenClosed(ground.offset(-4,-3,-4),ground.offset(4,0,4))){
                var block=cell.getY()==ground.getY()-3?Blocks.STONE:Blocks.WATER;
                level.setBlock(cell,block.defaultBlockState(),Block.UPDATE_CLIENTS);
            }
            for(var cell:BlockPos.betweenClosed(post.offset(-2,0,0),post.offset(2,0,2)))
                if(!cell.equals(post))level.setBlockAndUpdate(cell,Blocks.OAK_PLANKS.defaultBlockState());
            for(int index=0;index<4;index++){
                var step=post.offset(0,-index,3+index);
                level.setBlockAndUpdate(step,Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING,Direction.NORTH));
            }
            for(var floor:BlockPos.betweenClosed(home.offset(-3,0,-3),home.offset(3,0,3)))
                level.setBlockAndUpdate(floor,Blocks.OAK_PLANKS.defaultBlockState());
            for(var rung:BlockPos.betweenClosed(shaft.atY(ground.getY()+1),shaft.above())){
                level.setBlockAndUpdate(rung.east(),Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(rung,Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING,Direction.WEST));
            }
            // It is a valid landing at dock height, but its only access is the shaft.
            level.setBlockAndUpdate(shaft.west().atY(post.getY()),Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(home,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
            ((br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)level.getBlockEntity(home)).setDimensions(7,5);
            var bed=placeBed(level,home.east(2).above());
            level.setBlockAndUpdate(post,WorkModule.PROFESSIONAL.get(Profession.FISHERMAN).get().defaultBlockState()
                    .setValue(WorkBlock.FACING,Direction.SOUTH));
            var worker=net.minecraft.world.entity.EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            worker.setPos(Vec3.atBottomCenterOf(post.east().above()).add(0,0,-.38));
            level.addFreshEntity(worker);
            check(ResidenceData.get(level).link(level,home,worker).equals("ok"),"Could not link the raised residence");
            var station=((WorkBlockEntity)level.getBlockEntity(post)).station();
            var player=WorkerActor.get(level,new GameProfile(UUID.randomUUID(),"DockNightReturn"));
            player.setPos(worker.position());
            station.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,10));
            check(Employment.hire(player,station,worker.getUUID(),Profession.FISHERMAN).equals("ok"),"Could not hire the fisherman");
            station.setItem(EmploymentData.TOOL,new ItemStack(Items.FISHING_ROD));
            worker.setHealth(1);
            br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 13000);
            var previous=new Vec3[]{worker.position()};
            var reachedGround=new boolean[1];
            h.onEachTick(()->{
                var current=worker.position();
                check(worker.isAlive()&&!worker.isInWater(),
                        "The fisherman used the flooded shortcut or died leaving his dock: "+current);
                check(current.distanceToSqr(previous[0])<4,"The fisherman was teleported");
                if(current.y<=ground.getY()+1.01&&current.distanceToSqr(Vec3.atCenterOf(post))>=25)reachedGround[0]=true;
                previous[0]=current;
            });
            h.startSequence().thenWaitUntil(()->{
                check(reachedGround[0]&&worker.getSleepingPos().filter(bed::equals).isPresent(),
                        "The fisherman has not reached his raised bed on foot: "+worker.position());
            }).thenExecute(()->br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 23000)).thenWaitUntil(()->{
                check(!worker.isSleeping()&&worker.distanceToSqr(Vec3.atBottomCenterOf(post.above()))<.6,
                        "The fisherman has not returned to the dock at dawn: "+worker.position());
            }).thenExecute(area::release).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=680,environment="residenciasaldeoes:batch/fisher_intermediate_landing")
    public static void fisher_descends_from_an_intermediate_landing_and_resumes_fishing(GameTestHelper h){
        var level=h.getLevel();
        var post=h.absolutePos(new BlockPos(18,30,8));
        var home=post.west(12).above(14);
        var shaft=home.east(4);
        for(var floor:BlockPos.betweenClosed(home.offset(-4,-14,-3),post.offset(-1,0,3)))
            level.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        for(var floor:BlockPos.betweenClosed(home.offset(-3,-8,-2),home.offset(3,-8,2)))
            level.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        for(int y=-13;y<=2;y++){
            var rung=shaft.above(y);
            level.setBlockAndUpdate(rung.east(),Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(rung,Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING,Direction.WEST));
        }
        level.setBlockAndUpdate(home,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
        level.setBlockAndUpdate(post,WorkModule.PROFESSIONAL.get(Profession.FISHERMAN).get().defaultBlockState()
                .setValue(WorkBlock.FACING,Direction.EAST));
        var worker=net.minecraft.world.entity.EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        worker.setPos(Vec3.atBottomCenterOf(post.west().above()));
        worker.setNoAi(true);
        worker.setAge(0);
        level.addFreshEntity(worker);
        check(ResidenceData.get(level).link(level,home,worker).equals("ok"),"Could not link the fisherman to his raised home");
        var station=((WorkBlockEntity)level.getBlockEntity(post)).station();
        var player=WorkerActor.get(level,new GameProfile(UUID.randomUUID(),"IntermediateLanding"));
        player.setPos(worker.position());
        station.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,10));
        check(Employment.hire(player,station,worker.getUUID(),Profession.FISHERMAN).equals("ok"),"Could not hire fisherman");
        var f=new F(level,station,worker,post);
        for(var cell:BlockPos.betweenClosed(post.offset(-3,-4,-3),post.offset(3,-1,3)))
            if(cell.getY()==post.getY()-4||Math.abs(cell.getX()-post.getX())==3||Math.abs(cell.getZ()-post.getZ())==3)
                level.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
        fishingWater(f);
        station.setItem(EmploymentData.TOOL,new ItemStack(Items.FISHING_ROD));
        worker.setPos(Vec3.atBottomCenterOf(home.east(2).below(7)));
        ProfessionalReturn.request(level,station,worker,"residential_delivery");
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
        worker.setNoAi(false);
        var previous=new Vec3[]{worker.position()};
        var descended=new boolean[1];
        h.onEachTick(()->{
            var current=worker.position();
            check(current.distanceToSqr(previous[0])<=1,"Fisherman teleported instead of walking to the dock");
            if(worker.getY()<home.getY()-9&&level.getBlockState(worker.blockPosition()).is(Blocks.LADDER))
                descended[0]=true;
            previous[0]=current;
        });
        h.startSequence().thenWaitUntil(()->{
            check(descended[0]&&worker.blockPosition().equals(post.above())
                    &&station.industry.getIntOr("fish_elapsed", 0)>0&&!ProfessionalReturn.pending(station,worker),
                    "Fisherman did not resume fishing after the intermediate floor: "+worker.position());
            worker.setNoAi(true);
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=680,environment="residenciasaldeoes:batch/fisher_safe_stair_descent")
    public static void fisher_takes_the_complete_staircase_instead_of_an_unsafe_drop(GameTestHelper h){
        testFishingStairDescent(h,2,false);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=680,environment="residenciasaldeoes:batch/fisher_supported_stair_start")
    public static void fisher_with_one_health_walks_from_an_overhang_without_falling(GameTestHelper h){
        testFishingStairDescent(h,5,true);
    }

    private static void testFishingStairDescent(GameTestHelper h,int height,boolean overhang){
        var area=new IsolatedGameTestArea(h,BlockPos.ZERO);
        area.include(h.absolutePos(new BlockPos(3,0,-14)),h.absolutePos(new BlockPos(13,0,13)));
        area.whenReady(h,()->exerciseFishingStairDescent(h,height,overhang,area));
    }

    private static void exerciseFishingStairDescent(GameTestHelper h,int height,boolean overhang,IsolatedGameTestArea area){
        var f=fixture(h,Profession.FISHERMAN,36,post->{});
        var supplier=f.p.north(14);
        for(var floor:BlockPos.betweenClosed(f.p.offset(-4,0,-21),f.p.offset(4,0,4))){
            if(Math.abs(floor.getX()-f.p.getX())<=2&&Math.abs(floor.getZ()-f.p.getZ())<=2
                    &&floor.getX()<=f.p.getX())continue;
            f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        }
        var step=Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING,Direction.SOUTH);
        for(int offset=1;offset<=height;offset++)
            f.l.setBlockAndUpdate(supplier.north(offset).above(height-offset+1),step);
        var start=supplier.above(height+1);
        f.l.setBlockAndUpdate(start.below(),Blocks.OAK_PLANKS.defaultBlockState());
        f.l.setBlockAndUpdate(start.east().below(),Blocks.OAK_PLANKS.defaultBlockState());
        f.l.setBlockAndUpdate(start.east(),Blocks.CHEST.defaultBlockState());
        f.l.setBlockAndUpdate(f.p,f.l.getBlockState(f.p).setValue(WorkBlock.FACING,Direction.WEST));
        for(var cell:BlockPos.betweenClosed(f.p.offset(-3,-4,-3),f.p.offset(3,-1,3)))
            if(cell.getY()==f.p.getY()-4||Math.abs(cell.getX()-f.p.getX())==3||Math.abs(cell.getZ()-f.p.getZ())==3)
                f.l.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
        fishingWater(f);
        f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.FISHING_ROD));
        f.v.setPos(Vec3.atBottomCenterOf(start).add(overhang?-.74:0,0,0));
        f.v.setOnGround(true);
        var shortcut=br.com.kraftcity.commerce.BakerWork.withLongPathSearch(f.v,
                ()->f.v.getNavigation().createPath(f.p.above(),0));
        check(shortcut!=null&&shortcut.canReach(),"The test needs a path over the stair corner");
        boolean drop=false;
        for(int i=1;i<shortcut.getNodeCount();i++)
            if(shortcut.getNode(i-1).y-shortcut.getNode(i).y>1)drop=true;
        if(overhang){
            check(f.v.blockPosition().equals(start.west())
                    &&f.l.isEmptyBlock(start.west().below()),"Expected an unsupported center at the edge of the supplier");
            f.v.setHealth(1);
        }else check(drop,"The unrestricted route must take the shortcut drop");
        float initialHealth=f.v.getHealth();
        ProfessionalReturn.request(f.l,f.s,f.v,"residential_delivery");
        f.v.setNoAi(false);
        var walkedAtBottom=new boolean[1];
        h.onEachTick(()->{
            if(f.v.getBlockZ()<=supplier.getZ()-height&&f.v.getY()<=supplier.getY()+2)
                walkedAtBottom[0]=true;
        });
        h.startSequence().thenWaitUntil(()->{
            check(walkedAtBottom[0]&&f.v.blockPosition().equals(f.p.above())
                    &&f.s.industry.getIntOr("fish_elapsed", 0)>0&&f.v.getHealth()>=initialHealth,
                    "Fisherman did not follow the staircase and resume fishing: "+f.v.position());
            f.v.setNoAi(true);
            area.release();
        }).thenSucceed();
    }

    private static void testFishingDock(GameTestHelper h, IsolatedGameTestArea area, boolean fall){
        int elevation = 24;
        var dock = h.absolutePos(new BlockPos(8, 2 + elevation, 8)).offset(area.offset);
        // Waking on the north side of the bed can cross a second chunk boundary.
        // Keep the same floor active that the worker must use to return to the dock.
        area.include(dock.offset(-8, 0, -17), dock.offset(17, 0, 10));
        area.whenReady(h,()->{
            var f=fixture(h, Profession.FISHERMAN, elevation, area.offset, post -> {});
            int rank=fall?5:4;
            level(f,rank,fall?100:75);
            var post=f.p;
            var surface=post.below(4);
            var source=Blocks.WATER.defaultBlockState();
            var falling=source.setValue(net.minecraft.world.level.block.LiquidBlock.LEVEL,8);
            for(var ground:BlockPos.betweenClosed(surface.offset(-8,0,-17),surface.offset(17,0,10)))
                f.l.setBlock(ground,Blocks.GRASS_BLOCK.defaultBlockState(),Block.UPDATE_CLIENTS);
            for(var pos:BlockPos.betweenClosed(surface.offset(-4,-3,-4),surface.offset(4,0,4)))
                f.l.setBlock(pos,pos.getY()==surface.getY()?source:pos.getY()==surface.getY()-3?Blocks.STONE.defaultBlockState():falling,Block.UPDATE_CLIENTS);
            for(int row=0;row<=2;row++)for(int x=row-4;x<=4-row;x++)
                if(x!=0||row!=0)f.l.setBlock(post.offset(x,0,row),Blocks.OAK_PLANKS.defaultBlockState(),Block.UPDATE_CLIENTS);
            f.l.setBlock(post.offset(2,1,1),Blocks.CHEST.defaultBlockState(),Block.UPDATE_CLIENTS);
            for(int x:new int[]{-4,4})for(int depth=1;depth<=3;depth++)
                f.l.setBlock(post.offset(x,-depth,0),Blocks.OAK_FENCE.defaultBlockState(),Block.UPDATE_CLIENTS);
            for(int x=-1;x<=1;x++)for(int step=0;step<4;step++){
                var stairs=Blocks.OAK_STAIRS.defaultBlockState();
                f.l.setBlock(post.offset(x,-step,3+step),stairs.setValue(net.minecraft.world.level.block.StairBlock.FACING,Direction.NORTH),Block.UPDATE_CLIENTS);
                if(step<3)f.l.setBlock(post.offset(x,-step-1,3+step),stairs.setValue(net.minecraft.world.level.block.StairBlock.FACING,Direction.SOUTH)
                        .setValue(net.minecraft.world.level.block.StairBlock.HALF,net.minecraft.world.level.block.state.properties.Half.TOP),Block.UPDATE_CLIENTS);
            }
            f.l.setBlock(post,f.l.getBlockState(post).setValue(WorkBlock.FACING,Direction.SOUTH),Block.UPDATE_CLIENTS);
            var feet=Vec3.atBottomCenterOf(post.above()).add(0,0,.24);
            f.v.setPos(feet);
            var preferred=f.l.clip(new net.minecraft.world.level.ClipContext(f.v.getEyePosition(),Vec3.atCenterOf(surface.south(2)),
                    net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,f.v));
            check(preferred.getBlockPos().equals(post.south())&&f.l.getBlockState(preferred.getBlockPos()).is(Blocks.OAK_PLANKS),
                    "original front cast should hit the oak deck: "+preferred.getBlockPos());
            check(IndustrialWork.validWater(f.l,surface.below()),"the original water volume was rejected");
            f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.FISHING_ROD));
            f.v.setPos(Vec3.atBottomCenterOf(post.offset(12,-3,-14)));
            var bed=post.offset(12,-3,-16);
            if(fall){
                placeBed(f.l,bed);
                f.v.setYRot(Direction.SOUTH.toYRot());
                f.v.startSleeping(bed);
            }
            f.v.setNoAi(false);
            long start=f.l.getGameTime();
            var sequence=h.startSequence();
            if(fall){
                sequence.thenWaitUntil(()->check(!f.v.isSleeping()&&f.v.distanceToSqr(Vec3.atCenterOf(bed))>4
                        &&f.s.industry.getIntOr("fish_elapsed", 0)==0,"the rested fisherman did not begin returning toward the dock"))
                    .thenExecute(()->{
                        f.v.setPos(Vec3.atBottomCenterOf(surface.offset(1,-2,-1)).add(0,.05,0));
                        f.v.setAirSupply(100);
                    }).thenWaitUntil(()->{
                        check(ResidentWaterEscape.active(f.v)&&f.v.isInWater()
                                &&f.s.industry.getIntOr("fish_elapsed", 0)==0,"the swimmer failed to interrupt fishing and take control");
                    }).thenWaitUntil(()->{
                        check(!ResidentWaterEscape.active(f.v)&&!f.v.isInWater()&&f.v.onGround()
                                &&f.v.getHealth()==f.v.getMaxHealth(),"no dry exit from the original pool: "+f.v.position());
                    });
            }
            sequence.thenWaitUntil(()->{
                check(f.s.industry.getIntOr("fish_elapsed", 0)>0&&Math.abs(f.v.getYRot())>90,
                        "fisherman did not turn toward the exposed side of the same pool");
                check(f.v.position().distanceToSqr(FishermanWork.workingFeet(post,Direction.NORTH,f.v.getBbWidth()))<.01,
                        "fisherman did not stay over the original post on the open edge");
            }).thenWaitUntil(()->{
                check(countFish(f)==1&&f.l.getGameTime()-start>=FishermanWork.duration(rank),"the intact dock did not yield a real catch");
                check(f.l.getBlockState(post.south()).is(Blocks.OAK_PLANKS)&&f.l.getBlockState(post.offset(0,0,3)).is(Blocks.OAK_STAIRS)
                        &&f.l.getBlockState(post.offset(4,-3,0)).is(Blocks.OAK_FENCE),"the dock or support changed");
            }).thenExecute(area::release).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=60,environment="residenciasaldeoes:batch/fisher_invalid_geometry")
    public static void fisher_rejects_thin_narrow_falling_or_obstructed_pools(GameTestHelper h){
        var f=fixture(h,Profession.FISHERMAN,8,post->{});
        var center=fishingWater(f);
        var surface=center.above();
        var source=Blocks.WATER.defaultBlockState();
        var falling=source.setValue(net.minecraft.world.level.block.LiquidBlock.LEVEL,8);
        for(int[] dimensions:new int[][]{{5,5,1},{5,5,2},{5,4,3},{4,5,3},{5,5,3}}){
            for(var pos:BlockPos.betweenClosed(center.offset(-2,-1,-2),center.offset(2,1,2))){
                boolean inVolume=pos.getX()<center.getX()-2+dimensions[0]
                        &&pos.getZ()<center.getZ()-2+dimensions[1]&&surface.getY()-pos.getY()<dimensions[2];
                f.l.setBlock(pos,inVolume?(dimensions[0]==5&&dimensions[1]==5&&dimensions[2]==3?falling:source)
                        :Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS);
            }
            check(!IndustrialWork.validWater(f.l,center),"Accepted invalid water "+java.util.Arrays.toString(dimensions));
        }
        for(var pos:BlockPos.betweenClosed(center.offset(-4,-8,-4),center.offset(5,1,5)))
            f.l.setBlock(pos,source,Block.UPDATE_CLIENTS);
        check(IndustrialWork.validWater(f.l,center),"A larger aligned pool was rejected");
        f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.FISHING_ROD));
        for(var pos:BlockPos.betweenClosed(f.p.offset(-2,0,-2),f.p.offset(2,0,2)))
            if(!pos.equals(f.p))f.l.setBlock(pos,Blocks.STONE.defaultBlockState(),Block.UPDATE_CLIENTS);
        h.startSequence().thenExecute(()->step(f,1)).thenIdle(22).thenExecute(()->{
            step(f,1);
            check(f.s.industry.getIntOr("fish_elapsed", 0)==0,"A completely blocked hook advanced the fishing cycle");
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=6500,environment="residenciasaldeoes:batch/fisher_complete_cycle")
    public static void fisher_crafts_a_rod_and_fishes_for_six_thousand_active_ticks(GameTestHelper h){
        var f=fixture(h,Profession.FISHERMAN);
        var data=EmploymentData.get(f.l);
        var busyQueue=new ArrayList<EmploymentData.Station>();
        for(int i=0;i<96;i++){
            var station=data.create(Profession.Sector.INDUSTRIAL,f.l,f.p.offset(4096+i*16,0,4096));
            station.profession=Profession.SHEPHERD;
            station.worker=UUID.randomUUID();
            busyQueue.add(station);
        }
        f.s.setItem(EmploymentData.INPUT_A,new ItemStack(Items.OAK_LOG));
        f.s.setItem(EmploymentData.INPUT_B,new ItemStack(Items.STRING,2));
        fishingWater(f);
        f.v.setNoAi(false);
        long[] cast={-1};
        h.startSequence().thenWaitUntil(()->{
            int elapsed=f.s.industry.getIntOr("fish_elapsed", 0);
            check(elapsed>0,"the fisher did not craft the rod and cast: "+f.v.position()+" "+f.s.industry);
            check(f.s.getItem(EmploymentData.TOOL).is(Items.FISHING_ROD)
                    &&f.s.getItem(EmploymentData.TOOL).getDamageValue()==0
                    &&count(f,Items.OAK_PLANKS)==2&&count(f,Items.STICK)==1
                    &&f.s.getItem(EmploymentData.INPUT_B).isEmpty(),"incorrect rod ingredient balance");
            cast[0]=f.l.getGameTime()-elapsed;
        }).thenWaitUntil(()->{
            check(countFish(f)==1,"first physical catch has not been stored: "+f.s.industry);
            long ticks=f.l.getGameTime()-cast[0];
            check(ticks>=6000&&ticks<=6020&&f.s.getItem(EmploymentData.TOOL).getDamageValue()==1,
                    "incorrect active duration or rod wear: "+ticks);
        }).thenExecute(()->busyQueue.forEach(station->station.active=false)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=650,environment="residenciasaldeoes:batch/trainer_taming")
    public static void trainer_logical_caretaker_no_player_owner_and_no_theft(GameTestHelper h){
        var f=fixture(h,Profession.WOLF_TRAINER);
        f.s.setItem(28,new ItemStack(Items.BONE,64));
        var wild=animal(f,net.minecraft.world.entity.EntityType.WOLF,false);
        var owned=animal(f,net.minecraft.world.entity.EntityType.WOLF,false);
        var owner=UUID.randomUUID();
        owned.setTame(true, true);
        owned.setOwnerReference(net.minecraft.world.entity.EntityReference.of(owner));
        for(int at=1;at<625;at+=6)h.runAfterDelay(at,()->step(f,1));
        h.succeedWhen(()->{
            check(wild.getPersistentData().read("KraftCityCaretaker", net.minecraft.core.UUIDUtil.CODEC).isPresent()&&wild.getPersistentData().read("KraftCityCaretaker", net.minecraft.core.UUIDUtil.CODEC).orElseThrow()
                .equals(f.v.getUUID()),"logical taming failed");
            check(wild.isTame()&&br.com.kraftcity.test.ForgeFixtures.ownerId(wild)==null&&owner.equals(br.com.kraftcity.test.ForgeFixtures.ownerId(owned)),"invalid or stolen player ownership");
            var restored=net.minecraft.world.entity.EntityType.WOLF.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            br.com.kraftcity.test.ForgeFixtures.loadEntity(restored, br.com.kraftcity.test.ForgeFixtures.saveEntity(wild));
            check(restored.getPersistentData().read("KraftCityCaretaker", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(f.v.getUUID()),"caretaker not persistent");
        });
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void trainer_fills_capacity_with_real_wolf_offspring(GameTestHelper h){
        var f=fixture(h,Profession.WOLF_TRAINER);level(f,2,25);f.s.setItem(29,new ItemStack(Items.BEEF,4));
        var a=animal(f,net.minecraft.world.entity.EntityType.WOLF,false);var b=animal(f,net.minecraft.world.entity.EntityType.WOLF,false);for(var w:List.of(a,b)){w.setTame(true, true);w.getPersistentData().store("KraftCityCaretaker", net.minecraft.core.UUIDUtil.CODEC,f.v.getUUID());}
        step(f,1);
        check(count(f,Items.BEEF)==4&&f.s.getItem(29).isEmpty(),"wolf meat migration changed capacity or lost meat");
        check(!IndustrialRules.selectSize(f.l,f.s,9),"trainer area could still expand");
        check(f.l.getEntitiesOfClass(Wolf.class,IndustrialWork.area(f.l,f.s),Wolf::isBaby).isEmpty(),
            "Lv2 bred a third wolf");
        level(f,3,50);
        step(f,1);check(f.l.getEntitiesOfClass(Wolf.class,IndustrialWork.area(f.l,f.s),Wolf::isBaby).size()==1,"no real wolf child");
        check(count(f,Items.BEEF)==2,"wolf food consumed incorrectly");h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=420,environment="residenciasaldeoes:batch/trainer_rest_positions")
    public static void trainer_wolves_walk_to_four_rotated_blue_cells_and_resume_at_dawn(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(272384,0,200704));
        area.include(h.absolutePos(new BlockPos(-12,0,-4)).offset(area.offset),
            h.absolutePos(new BlockPos(27,0,20)).offset(area.offset));
        area.whenReady(h,()->exerciseFourRotatedWolfPositions(h,area));
    }

    private static void exerciseFourRotatedWolfPositions(GameTestHelper h,IsolatedGameTestArea area){
        var f=fixture(h,Profession.WOLF_TRAINER,22,area.offset,post->{});
        level(f,4,75);
        check(IndustrialRules.selectSize(f.l,f.s,7),"Trainer area");
        for(var floor:BlockPos.betweenClosed(f.p.offset(-18,0,-10),f.p.offset(18,0,10)))
            if(!floor.equals(f.p)&&!f.l.getBlockState(floor).is(ResidenciasDosAldeoes.ANCHOR.get()))
                f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        f.l.setBlockAndUpdate(f.p,f.l.getBlockState(f.p).setValue(WorkBlock.FACING,Direction.EAST));
        var wolves=new ArrayList<Wolf>();
        var initial=new HashMap<UUID,Vec3>();
        for(int i=0;i<4;i++){
            var wolf=penAnimal(f,net.minecraft.world.entity.EntityType.WOLF,f.p.west(12+i));
            wolf.setTame(true, true);
            wolf.setPersistenceRequired();
            wolf.getPersistentData().store("KraftCityCaretaker", net.minecraft.core.UUIDUtil.CODEC,f.v.getUUID());
            wolves.add(wolf);
            initial.put(wolf.getUUID(),wolf.position());
        }
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 11999);
        var expected=Set.of(f.p.offset(2,1,-2),f.p.offset(2,1,0),f.p.offset(2,1,2),f.p.offset(-2,1,0));
        h.startSequence().thenWaitUntil(()->{
            check(wolves.stream().allMatch(IndustryGameTests::sittingAtRest),
                "Wolves still returning: "+wolves.stream().map(wolf->wolf.getPose()+" "+wolf.position()).toList());
            check(wolves.stream().map(Entity::blockPosition).collect(java.util.stream.Collectors.toSet()).equals(expected),
                "Wolves missed the rotated blue squares");
            for(var wolf:wolves)check(wolf.distanceToSqr(Vec3.atBottomCenterOf(wolf.blockPosition()))<=.0025
                    &&Math.abs(net.minecraft.util.Mth.wrapDegrees(wolf.getYRot()-Direction.EAST.toYRot()))<1
                    &&wolf.distanceToSqr(initial.get(wolf.getUUID()))>36&&!wolf.isOrderedToSit(),
                "Wolf did not finish centered, facing east in a distinct resting pose");
        }).thenExecute(()->br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 23000)).thenWaitUntil(()->check(
            wolves.stream().noneMatch(Wolf::isInSittingPose),"Wolves did not leave the resting pose at dawn"))
            .thenExecute(()->{
                wolves.forEach(Entity::discard);
                f.v.discard();
                area.release();
            }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=560,environment="residenciasaldeoes:batch/trainer_rest_six")
    public static void six_wolves_return_over_mixed_floor_at_dusk(GameTestHelper h){
        exerciseNightReturn(h,Direction.NORTH,5,7,6,Set.of(
                new BlockPos(-2,1,-2),new BlockPos(0,1,-2),new BlockPos(2,1,-2),
                new BlockPos(-2,1,0),new BlockPos(2,1,0)));
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=430,environment="residenciasaldeoes:batch/trainer_rest_two")
    public static void two_wolves_return_to_south_facing_post_at_dusk(GameTestHelper h){
        exerciseNightReturn(h,Direction.SOUTH,2,7,2,Set.of(new BlockPos(-2,1,2),new BlockPos(2,1,2)));
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=400,environment="residenciasaldeoes:batch/trainer_rest_single")
    public static void one_wolf_returns_to_west_facing_post_at_dusk(GameTestHelper h){
        exerciseNightReturn(h,Direction.WEST,1,7,1,Set.of(new BlockPos(-2,1,0)));
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=430,environment="residenciasaldeoes:batch/trainer_rest_three")
    public static void three_wolves_return_to_distinct_blue_cells_at_dusk(GameTestHelper h){
        exerciseNightReturn(h,Direction.NORTH,3,7,3,Set.of(
            new BlockPos(-2,1,-2),new BlockPos(2,1,-2),new BlockPos(0,1,-2)));
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=510,environment="residenciasaldeoes:batch/trainer_rest_five")
    public static void five_wolves_return_to_distinct_blue_cells_at_dusk(GameTestHelper h){
        exerciseNightReturn(h,Direction.NORTH,5,7,5,Set.of(
            new BlockPos(-2,1,-2),new BlockPos(0,1,-2),new BlockPos(2,1,-2),
            new BlockPos(-2,1,0),new BlockPos(2,1,0)));
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=540,environment="residenciasaldeoes:batch/trainer_rest_changes")
    public static void a_growing_wolf_pack_preserves_the_shared_blue_cells(GameTestHelper h) {
        var area=new IsolatedGameTestArea(h,new BlockPos(263168,0,196608));
        area.whenReady(h,()->{
            var f=fixture(h,Profession.WOLF_TRAINER,24,area.offset,post->{});
            for(var pos:BlockPos.betweenClosed(f.p.offset(-5,0,-6),f.p.offset(5,0,6)))
                if(!pos.equals(f.p))f.l.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
            f.l.setBlockAndUpdate(f.p,f.l.getBlockState(f.p).setValue(WorkBlock.FACING,Direction.NORTH));
            level(f,3,50);
            br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 13000);
            var wolves=new ArrayList<Wolf>();
            for(int x=-2;x<=2;x+=2)wolves.add(restWolf(f,f.p.offset(x,0,3)));
            var settled=new HashMap<UUID,BlockPos>();
            var front=Set.of(f.p.offset(-2,1,-2),f.p.offset(0,1,-2),f.p.offset(2,1,-2));
            var four=new HashSet<>(front);
            four.add(f.p.offset(0,1,2));
            var five=new HashSet<>(front);
            five.add(f.p.offset(-2,1,0));
            five.add(f.p.offset(2,1,0));
            h.startSequence().thenWaitUntil(()->restFormation(wolves,front))
                .thenExecute(()->{
                    for(var wolf:wolves)settled.put(wolf.getUUID(),wolf.blockPosition());
                    level(f,4,75);
                    wolves.add(restWolf(f,f.p.east(3)));
                }).thenWaitUntil(()->restFormation(wolves,four))
                .thenExecute(()->{
                    level(f,5,100);
                    wolves.add(restWolf(f,f.p.west(3)));
                }).thenWaitUntil(()->restFormation(wolves,five))
                .thenExecute(()->{
                    check(wolves.stream().limit(3).allMatch(wolf->wolf.blockPosition().equals(settled.get(wolf.getUUID()))),
                        "Promotions moved wolves whose blue cells never changed");
                    wolves.remove(4).discard();
                }).thenWaitUntil(()->restFormation(wolves,four))
                .thenExecute(()->{wolves.forEach(Entity::discard); f.v.discard(); area.release();}).thenSucceed();
        });
    }

    private static Wolf restWolf(F f, BlockPos start) {
        var wolf=penAnimal(f,net.minecraft.world.entity.EntityType.WOLF,start);
        wolf.setTame(true, true);
        wolf.getPersistentData().store("KraftCityCaretaker", net.minecraft.core.UUIDUtil.CODEC,f.v.getUUID());
        return wolf;
    }

    private static void restFormation(List<Wolf> wolves, Set<BlockPos> expected) {
        check(wolves.stream().allMatch(IndustryGameTests::sittingAtRest)
            &&wolves.stream().map(Entity::blockPosition).collect(java.util.stream.Collectors.toSet()).equals(expected),
            "Wolves have not settled in the updated formation: "+wolves.stream().map(Wolf::position).toList());
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=440,environment="residenciasaldeoes:batch/trainer_rest_gate")
    public static void resting_wolves_enter_a_closed_pen_and_release_its_gate(GameTestHelper h){
        var f=fixture(h,Profession.WOLF_TRAINER,22,post->{});
        level(f,2,0);
        check(IndustrialRules.selectSize(f.l,f.s,7),"Trainer area");
        for(var floor:BlockPos.betweenClosed(f.p.offset(-12,0,-8),f.p.offset(9,0,8)))
            if(!floor.equals(f.p)&&!f.l.getBlockState(floor).is(ResidenciasDosAldeoes.ANCHOR.get()))
                f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        for(var edge:BlockPos.betweenClosed(f.p.offset(-3,1,-3),f.p.offset(3,1,3)))
            if(Math.abs(edge.getX()-f.p.getX())==3||Math.abs(edge.getZ()-f.p.getZ())==3)
                f.l.setBlockAndUpdate(edge,Blocks.OAK_FENCE.defaultBlockState());
        var gate=f.p.west(3).above();
        var gateBlock=net.minecraft.world.level.block.FenceGateBlock.FACING;
        f.l.setBlockAndUpdate(gate,Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(gateBlock,Direction.WEST));
        var wolves=new ArrayList<Wolf>();
        for(var start:List.of(f.p.west(8).north(2),f.p.west(8).south(2))){
            var wolf=penAnimal(f,net.minecraft.world.entity.EntityType.WOLF,start);
            wolf.setTame(true, true);
            wolf.getPersistentData().store("KraftCityCaretaker", net.minecraft.core.UUIDUtil.CODEC,f.v.getUUID());
            wolves.add(wolf);
        }
        var previous=new HashMap<UUID,Vec3>();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 12000);
        h.onEachTick(()->wolves.forEach(wolf->{
            var last=previous.put(wolf.getUUID(),wolf.position());
            check(last==null||last.distanceToSqr(wolf.position())<1,"A wolf jumped to its rest spot");
        }));
        h.startSequence().thenWaitUntil(()->{
            check(wolves.stream().allMatch(IndustryGameTests::sittingAtRest),
                "Wolves did not sit inside the pen: "+wolves.stream().map(Wolf::position).toList());
            check(wolves.stream().allMatch(wolf->wolf.getBlockX()>gate.getX()&&!wolf.isOrderedToSit()),
                "Wolves rested outside or received a permanent sit order");
        }).thenWaitUntil(()->check(!f.l.getBlockState(gate).getValue(net.minecraft.world.level.block.FenceGateBlock.OPEN),
            "The pen gate did not close after the wolves crossed"))
            .thenExecute(()->br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 23000))
            .thenWaitUntil(()->check(wolves.stream().noneMatch(Wolf::isInSittingPose),"Wolves remained seated at dawn"))
            .thenExecute(()->wolves.forEach(Entity::discard)).thenSucceed();
    }

    private static boolean sittingAtRest(Wolf wolf){
        return wolf.isInSittingPose()&&wolf.getPose()==Pose.STANDING
                &&((br.com.kraftcity.industry.WolfSleeping)wolf).kraftcity$isResting();
    }

    private static void exerciseNightReturn(GameTestHelper h,Direction front,int rank,int size,int number,Set<BlockPos> slots) {
        var area=new IsolatedGameTestArea(h,new BlockPos(274432+rank*2048+number*128,0,200704));
        area.include(h.absolutePos(new BlockPos(-12,0,-4)).offset(area.offset),
            h.absolutePos(new BlockPos(23,0,20)).offset(area.offset));
        area.whenReady(h,()->exerciseNightReturn(h,front,rank,size,number,slots,area));
    }

    private static void exerciseNightReturn(GameTestHelper h,Direction front,int rank,int size,int number,
            Set<BlockPos> slots,IsolatedGameTestArea area) {
        var f=fixture(h,Profession.WOLF_TRAINER,22,area.offset,post->{});
        level(f,rank,50);
        check(IndustrialRules.selectSize(f.l,f.s,size),"Trainer area");
        for(var floor:BlockPos.betweenClosed(f.p.offset(-20,0,-12),f.p.offset(15,0,12))){
            if(floor.equals(f.p)||f.l.getBlockState(floor).is(ResidenciasDosAldeoes.ANCHOR.get()))continue;
            var material = floor.getX() < f.p.getX()-1 ? Blocks.GRASS_BLOCK
                    : floor.getX() > f.p.getX()+1 ? Blocks.OAK_PLANKS : Blocks.STONE;
            f.l.setBlockAndUpdate(floor,material.defaultBlockState());
        }
        f.l.setBlockAndUpdate(f.p,f.l.getBlockState(f.p).setValue(WorkBlock.FACING,front));
        for(int z=-2;z<=2;z++)
            f.l.setBlockAndUpdate(f.p.offset(-8,1,z),Blocks.OAK_FENCE.defaultBlockState());
        var pack=new ArrayList<Wolf>();
        for(int i=0;i<number;i++){
            var wolf=penAnimal(f,net.minecraft.world.entity.EntityType.WOLF,f.p.offset(-13-i/3,0,(i%3-1)*2));
            wolf.setTame(true, true);
            wolf.getPersistentData().store("KraftCityCaretaker", net.minecraft.core.UUIDUtil.CODEC,f.v.getUUID());
            wolf.setPersistenceRequired();
            pack.add(wolf);
        }
        var expected=slots.stream().map(f.p::offset).collect(java.util.stream.Collectors.toSet());
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 12000);
        h.startSequence().thenWaitUntil(()->{
            check(pack.stream().allMatch(wolf->sittingAtRest(wolf)
                    &&wolf.distanceToSqr(Vec3.atBottomCenterOf(wolf.blockPosition()))<=.0025
                    &&Math.abs(net.minecraft.util.Mth.wrapDegrees(wolf.getYRot()-front.toYRot()))<1),
                    "Rest or heading missing "+pack.stream().map(wolf->wolf.position()+" "+wolf.getPose()).toList());
            var occupied = pack.stream().map(Entity::blockPosition).collect(java.util.stream.Collectors.toSet());
            check(occupied.size()==number&&occupied.containsAll(expected)
                    &&pack.stream().allMatch(wolf->IndustrialWork.area(f.l,f.s).contains(wolf.position())),
                "Incorrect or overlapping individual positions: "+occupied);
        }).thenExecute(()->br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 23000)).thenWaitUntil(()->check(
                pack.stream().filter(Wolf::isInSittingPose).count()==Math.max(0,number-rank),
                "Active wolves did not wake or a legacy excess wolf lost its orphan rest: time="+f.l.getDayTime()
                    +" worker="+f.s.worker+" level="+IndustrialRules.level(f.l,f.s)
                    +" wolves="+pack.stream().map(wolf->wolf.position()+" sit="+wolf.isInSittingPose()+" ordered="
                        +wolf.isOrderedToSit()+" managed="+WolfTrainerWork.managed(f.l,wolf)
                        +" night="+((br.com.kraftcity.industry.WolfSleeping)wolf).kraftcity$isResting()).toList()
                    +" roster="+f.s.industry.getListOrEmpty("butcher_herd")))
                .thenExecute(()->{
                    pack.forEach(Entity::discard);
                    f.v.discard();
                    area.release();
                }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/trainer_remote_capacity")
    public static void trainer_counts_unloaded_patrol_and_sitting_wolves_before_breeding(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(26624,0,19456));
        var patrol=h.absolutePos(new BlockPos(28,3,8)).offset(area.offset);
        area.include(patrol);
        area.whenReady(h,()->{
            var f=fixture(h,Profession.WOLF_TRAINER,0,area.offset,post->{});
            // Clearing the weather schedule does not immediately clear the preceding batch's storm.
            f.l.setRainLevel(0);
            f.l.setThunderLevel(0);
            f.s.setItem(0,new ItemStack(Items.BEEF,4));
            level(f,3,0);
            var onPost=animal(f,net.minecraft.world.entity.EntityType.WOLF,false);
            var onPatrol=net.minecraft.world.entity.EntityType.WOLF.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            onPatrol.setPos(Vec3.atBottomCenterOf(patrol));
            onPatrol.setNoAi(true);
            onPatrol.setAge(-24000);
            check(f.l.addFreshEntity(onPatrol)&&f.l.getEntity(onPatrol.getUUID())==onPatrol,
                    "The patrol wolf was not registered in the loaded chunk");
            for(var wolf:List.of(onPost,onPatrol)){
                wolf.setTame(true, true);
                wolf.getPersistentData().store("KraftCityCaretaker",net.minecraft.core.UUIDUtil.CODEC, f.v.getUUID());
            }
            WolfTrainerWork.tick(f.l,onPatrol);
            var initial=f.s.industry.getListOrEmpty("butcher_herd");
            check(initial.stream().anyMatch(tag->((CompoundTag)tag).read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(onPatrol.getUUID())),
                    "The loaded patrol was never recorded before unloading");
            onPatrol.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            var seated=animal(f,net.minecraft.world.entity.EntityType.WOLF,false);
            seated.setTame(true, true);
            seated.setOrderedToSit(true);
            seated.getPersistentData().store("KraftCityCaretaker", net.minecraft.core.UUIDUtil.CODEC,f.v.getUUID());
            step(f,1);
            check(count(f,Items.BEEF)==4&&f.s.industry.getListOrEmpty("butcher_herd").size()==3,
                "Unloaded or sitting wolves were lost from the capacity ledger");
            check(seated.isOrderedToSit(),"Trainer cleared a persistent sit order");
            area.release();
            h.succeed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=300,environment="residenciasaldeoes:batch/trainer_managed_livestock")
    public static void trainer_protects_a_cow_crossing_into_a_breeders_area_before_admission(GameTestHelper h){
        var f=fixture(h,Profession.WOLF_TRAINER,24,post->{});
        var post=f.p.east(9);
        for(var cell:BlockPos.betweenClosed(f.p.offset(-5,0,-5),post.offset(6,0,6)))
            if(!cell.equals(f.p)&&!f.l.getBlockState(cell).is(ResidenciasDosAldeoes.ANCHOR.get()))
                f.l.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
        f.l.setBlockAndUpdate(post,WorkModule.INDUSTRIAL.get().defaultBlockState());
        var breeder=((WorkBlockEntity)f.l.getBlockEntity(post)).station();
        var breederWorker=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        breederWorker.setAge(0);
        breederWorker.setNoAi(true);
        breederWorker.setPos(Vec3.atBottomCenterOf(post.south().above()));
        f.l.addFreshEntity(breederWorker);
        check(ResidenceData.get(f.l).link(f.l,ResidenceData.get(f.l).owner(f.v.getUUID()).pos,breederWorker).equals("ok"),"Breeder residence");
        var player=WorkerActor.get(f.l,new GameProfile(UUID.randomUUID(),"TrainerDefense"));
        player.setPos(breederWorker.position());
        breeder.setItem(31,new ItemStack(Items.EMERALD,30));
        check(Employment.hire(player,breeder,breederWorker.getUUID(),Profession.BREEDER).equals("ok"),"Breeder hire");
        check(HerdQuotas.adjust(f.l,breeder,HerdQuotas.Species.COW,1),"Cow quota");
        var cow=penAnimal(f,net.minecraft.world.entity.EntityType.COW,post.west(5).south());
        cow.setNoAi(true);
        var wolf=penAnimal(f,net.minecraft.world.entity.EntityType.WOLF,post.west(4).south());
        wolf.setTame(true, true);
        wolf.getPersistentData().store("KraftCityCaretaker", net.minecraft.core.UUIDUtil.CODEC,f.v.getUUID());
        check(WolfTrainerWork.toggleEnemy(f.s,net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(net.minecraft.world.entity.EntityType.COW)),"Cow blacklist");
        float health=cow.getHealth();
        var inside=Vec3.atBottomCenterOf(post.west().south().above());
        h.startSequence().thenWaitUntil(()->check(wolf.getTarget()==cow,"Blacklisted wild cow outside the pen was never pursued"))
            .thenExecute(()->{
                cow.setPos(inside);
                check(!cow.getPersistentData().read("KCHerdWorker", net.minecraft.core.UUIDUtil.CODEC).isPresent(),"Cow must cross the boundary before admission");
            }).thenWaitUntil(()->check(wolf.getTarget()!=cow,"Wolf held its reservation inside the protected area"))
            .thenExecute(()->{
                check(!wolf.doHurtTarget((net.minecraft.server.level.ServerLevel) wolf.level(), cow)&&cow.getHealth()==health,"A cow inside the area must be protected before admission");
                check(!cow.hurtServer((net.minecraft.server.level.ServerLevel) cow.level(), wolf.damageSources().mobAttack(wolf),1),
                        "Direct wolf damage bypassed the area's protection");
                breederWorker.setNoAi(false);
            }).thenWaitUntil(()->check(cow.getPersistentData().read("KCHerdWorker", net.minecraft.core.UUIDUtil.CODEC).isPresent()
                &&breederWorker.getUUID().equals(cow.getPersistentData().read("KCHerdWorker", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())&&wolf.getTarget()!=cow,"Wolf continued targeting the admitted cow"))
            .thenExecute(()->{
                check(!wolf.doHurtTarget((net.minecraft.server.level.ServerLevel) wolf.level(), cow)&&cow.getHealth()==health,"Bite damaged the protected cow");
            }).thenIdle(30).thenExecute(()->{
                check(cow.isAlive()&&cow.getHealth()==health,"Wolf re-acquired a protected animal");
                wolf.discard();
                cow.discard();
                breederWorker.setNoAi(true);
            }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=160,environment="residenciasaldeoes:batch/wolf_butcher_boundary")
    public static void unregistered_cow_is_protected_at_the_butchers_boundary_until_it_leaves(GameTestHelper h){
        var f=fixture(h,Profession.WOLF_TRAINER,24,post->{});
        var post=f.p.east(9);
        for(var cell:BlockPos.betweenClosed(f.p.offset(-3,0,-4),post.offset(6,0,4)))
            if(!cell.equals(f.p)&&!f.l.getBlockState(cell).is(ResidenciasDosAldeoes.ANCHOR.get()))
                f.l.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
        f.l.setBlockAndUpdate(post,WorkModule.INDUSTRIAL.get().defaultBlockState());
        var butcher=((WorkBlockEntity)f.l.getBlockEntity(post)).station();
        var worker=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        worker.setAge(0);
        worker.setNoAi(true);
        worker.setPos(Vec3.atBottomCenterOf(post.south().above()));
        f.l.addFreshEntity(worker);
        check(ResidenceData.get(f.l).link(f.l,ResidenceData.get(f.l).owner(f.v.getUUID()).pos,worker).equals("ok"),
            "Butcher residence");
        var player=WorkerActor.get(f.l,new GameProfile(UUID.randomUUID(),"TrainerBoundary"));
        player.setPos(worker.position());
        butcher.setItem(31,new ItemStack(Items.EMERALD,30));
        check(Employment.hire(player,butcher,worker.getUUID(),Profession.BUTCHER).equals("ok"),"Butcher hire");
        var cow=penAnimal(f,net.minecraft.world.entity.EntityType.COW,post.west(3).south());
        cow.setNoAi(true);
        var wolf=penAnimal(f,net.minecraft.world.entity.EntityType.WOLF,post.west(6).south());
        wolf.setTame(true, true);
        wolf.setNoAi(true);
        wolf.getPersistentData().store("KraftCityCaretaker", net.minecraft.core.UUIDUtil.CODEC,f.v.getUUID());
        check(WolfTrainerWork.toggleEnemy(f.s,net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(net.minecraft.world.entity.EntityType.COW)),"Cow blacklist");
        float health=cow.getHealth();
        h.startSequence().thenIdle(20).thenExecute(()->{
            check(wolf.getTarget()==null&&cow.getHealth()==health
                    &&!cow.hurtServer((net.minecraft.server.level.ServerLevel) cow.level(), wolf.damageSources().mobAttack(wolf),1),
                "A cow on the valid pen boundary was not protected");
            cow.setPos(Vec3.atBottomCenterOf(post.west(5).south().above()));
        }).thenWaitUntil(()->check(wolf.getTarget()==cow,"A cow outside the pen should be eligible again"))
            .thenExecute(()->{
                wolf.discard();
                cow.discard();
                worker.discard();
            }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100,environment="residenciasaldeoes:batch/trainer_restored_taming")
    public static void trained_wolves_remain_active_after_loading_without_a_vanilla_owner(GameTestHelper h){
        var f=fixture(h,Profession.WOLF_TRAINER);
        level(f,2,0);
        var patrol=restoreTamedWolf(f,f.p.east(9),false,null);
        var seated=restoreTamedWolf(f,f.p.east(2),true,null);
        var playerOwner=UUID.randomUUID();
        var pet=restoreTamedWolf(f,f.p.west(2),true,playerOwner);
        check(patrol.isTame()&&seated.isTame(),"Ownerless professional wolves lost taming during load");
        check(patrol.getHealth()==7&&seated.getHealth()==7,"Restoring professional taming healed the wolves");
        check(patrol.getMaxHealth()==24&&patrol.getAttributeBaseValue(Attributes.ATTACK_DAMAGE)==6,
            "Restoring professional taming reset saved attributes");
        check(seated.isOrderedToSit()&&!patrol.isOrderedToSit(),"Restore changed the owner's sit orders");
        check(pet.isTame()&&pet.isOrderedToSit()&&playerOwner.equals(br.com.kraftcity.test.ForgeFixtures.ownerId(pet))
                &&!WolfTrainerWork.managed(f.l,pet),"Restore modified a player's pet");
        h.startSequence().thenWaitUntil(()->{
            check(WolfTrainerWork.managed(f.l,patrol)&&WolfTrainerWork.managed(f.l,seated),"Restored wolves are not active");
            check(f.s.industry.getListOrEmpty("butcher_herd").size()==2,
                "The live professional wolves did not rejoin the records");
        }).thenExecute(()->List.of(patrol,seated,pet).forEach(Entity::discard)).thenSucceed();
    }

    private static Wolf restoreTamedWolf(F f,BlockPos position,boolean sitting,UUID playerOwner){
        var original=net.minecraft.world.entity.EntityType.WOLF.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        original.setPos(Vec3.atBottomCenterOf(position.above()));
        original.setTame(true, true);
        original.setOwnerReference(playerOwner==null?null:net.minecraft.world.entity.EntityReference.of(playerOwner));
        original.setOrderedToSit(sitting);
        original.getAttribute(Attributes.MAX_HEALTH).setBaseValue(24);
        original.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(6);
        original.setHealth(7);
        original.getPersistentData().store("KraftCityCaretaker",net.minecraft.core.UUIDUtil.CODEC, f.v.getUUID());
        var restored=net.minecraft.world.entity.EntityType.WOLF.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        br.com.kraftcity.test.ForgeFixtures.loadEntity(restored, br.com.kraftcity.test.ForgeFixtures.saveEntity(original));
        check(f.l.addFreshEntity(restored),"Could not load the saved wolf into Forge");
        return restored;
    }

    private static BlockPos hive(F f,boolean safe){
        var p=f.p.east().above();
        f.l.setBlock(p,Blocks.BEEHIVE.defaultBlockState().setValue(BeehiveBlock.HONEY_LEVEL,5),3);
        if(safe)f.l.setBlock(p.below(),Blocks.CAMPFIRE.defaultBlockState(),3);
        return p;
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void beekeeper_bottles_before_shears_no_lost_consumables(GameTestHelper h){
        var f=fixture(h,Profession.BEEKEEPER);
        f.s.setItem(0,new ItemStack(Items.GLASS_BOTTLE,2));
        f.s.setItem(1,new ItemStack(Items.SHEARS));
        var pos=hive(f,true);
        for(int i=0;i<2;i++){
            f.l.setBlock(pos,f.l.getBlockState(pos).setValue(BeehiveBlock.HONEY_LEVEL,5),3);
            step(f,1);
        }
        check(count(f,Items.HONEY_BOTTLE)==2&&count(f,Items.HONEYCOMB)==0&&f.s.getItem(28).isEmpty(),"bottle priority failed");
        f.l.setBlock(pos,f.l.getBlockState(pos).setValue(BeehiveBlock.HONEY_LEVEL,5),3);
        step(f,1);
        check(count(f,Items.HONEYCOMB)==3&&f.l.getBlockState(pos).is(Blocks.BEEHIVE)
            &&f.s.getItem(27).getDamageValue()==1,"honeycomb, shears or hive preservation");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/apiary_outputs")
    public static void beekeeper_full_inventory_preserves_bottle_and_honey_then_collects_without_smoke(GameTestHelper h){
        var f=fixture(h,Profession.BEEKEEPER);
        f.s.setItem(28,new ItemStack(Items.GLASS_BOTTLE));
        var pos=hive(f,false);
        for(int i=0;i<EmploymentData.COMMON;i++)f.s.setItem(i,new ItemStack(Items.STONE,64));
        step(f,1);
        check(f.l.getBlockState(pos).getValue(BeehiveBlock.HONEY_LEVEL)==5&&f.s.getItem(28).getCount()==1,"full inventory lost honey/bottle");
        f.s.setItem(0,ItemStack.EMPTY);
        step(f,1);
        check(count(f,Items.HONEY_BOTTLE)==1&&f.s.getItem(28).isEmpty()
            &&f.l.getBlockState(pos).getValue(BeehiveBlock.HONEY_LEVEL)==0,"smokeless collection failed");
        h.succeed();
    }

    private static Bee apiaryBee(F f,int remaining){
        var bee=animal(f,net.minecraft.world.entity.EntityType.BEE,false);
        bee.setPos(f.p.getX()+1.25,f.p.getY()+1.25,f.p.getZ()+1.25);
        var attempt=new CompoundTag();
        attempt.store("station", net.minecraft.core.UUIDUtil.CODEC,f.s.id);
        attempt.putInt("remaining",remaining);
        bee.getPersistentData().put("KCApiaryAttempt",attempt);
        return bee;
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=50,environment="residenciasaldeoes:batch/apiary_tame")
    public static void beekeeper_bonds_bees_after_one_three_and_five_flowers(GameTestHelper h){
        var f=fixture(h,Profession.BEEKEEPER);
        for(int required:new int[]{1,3,5}){
            var bee=apiaryBee(f,required);
            f.s.setItem(29,new ItemStack(Items.DANDELION,required-1));
            step(f,Math.max(1,required-1));
            check(!bee.getPersistentData().read("KCApiary", net.minecraft.core.UUIDUtil.CODEC).isPresent()&&f.s.getItem(29).isEmpty(),"Early bond or wrong flower consumption");
            var serialized=br.com.kraftcity.test.ForgeFixtures.saveEntity(bee);
            br.com.kraftcity.test.ForgeFixtures.loadEntity(bee, serialized);
            check(bee.getPersistentData().getCompoundOrEmpty("KCApiaryAttempt").getIntOr("remaining", 0)==1,"Incomplete attempt was lost");
            f.s.setItem(29,new ItemStack(Items.DANDELION));
            step(f,1);
            check(bee.getPersistentData().read("KCApiary", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(f.s.id)&&f.s.getItem(29).isEmpty(),"Final flower did not bond bee");
        }
        var excess=apiaryBee(f,1);
        f.s.setItem(29,new ItemStack(Items.DANDELION));
        step(f,1);
        check(!excess.getPersistentData().read("KCApiary", net.minecraft.core.UUIDUtil.CODEC).isPresent()&&f.s.getItem(29).getCount()==1,"Bond overflow");
        var restored=EmploymentData.load(EmploymentData.get(f.l).save(new CompoundTag())).station(f.s.id);
        check(restored.industry.getCompoundOrEmpty("apiary_bees").size()==3,"Bee roster did not survive saving");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=180,environment="residenciasaldeoes:batch/apiary_breeding")
    public static void beekeeper_breeds_bees_without_destroying_hives(GameTestHelper h){
        var f=fixture(h,Profession.BEEKEEPER);
        var hive=f.p.west(2).above();
        f.l.setBlockAndUpdate(hive,Blocks.BEEHIVE.defaultBlockState());
        var first=apiaryBee(f,1);
        var second=apiaryBee(f,1);
        f.s.setItem(29,new ItemStack(Items.DANDELION,4));
        step(f,3);
        check(first.isInLove()&&second.isInLove()&&f.s.getItem(29).isEmpty(),"Natural breeding was not requested");
        first.setNoAi(false);
        second.setNoAi(false);
        var bounds=IndustrialWork.area(f.l,f.s).inflate(4);
        h.succeedWhen(()->{
            var chicks=f.l.getEntitiesOfClass(Bee.class,bounds,Bee::isBaby);
            check(chicks.size()==1&&f.s.industry.getCompoundOrEmpty("apiary_bees").size()==3
                &&chicks.get(0).getPersistentData().read("KCApiary", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(f.s.id),"Waiting for the natural linked offspring");
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=110,environment="residenciasaldeoes:batch/apiary_live_capacity")
    public static void apiary_counts_only_live_hives_and_physical_occupants(GameTestHelper h){
        var f=fixture(h,Profession.BEEKEEPER,32,post->{});
        level(f,5,100);
        check(IndustrialRules.selectSize(f.l,f.s,19),"Select maximum apiary");
        var first=apiaryBee(f,1);
        var second=apiaryBee(f,1);
        var third=apiaryBee(f,1);
        f.s.setItem(29,new ItemStack(Items.DANDELION,3));
        step(f,3);
        check(f.s.industry.getCompoundOrEmpty("apiary_bees").size()==3,"Expected three bound bees before considering reproduction");
        f.s.setItem(29,new ItemStack(Items.DANDELION,2));
        f.s.setItem(30,new ItemStack(Items.BEEHIVE));
        var hive=f.p.west(2).above();
        var out=f.p.east(10).above();
        f.l.setBlock(out,Blocks.BEEHIVE.defaultBlockState(),3);
        step(f,1);
        check(!first.isInLove()&&!second.isInLove()&&f.s.getItem(29).getCount()==2,
            "An inventory hive or a hive outside the area counted as available");
        f.l.setBlock(hive,Blocks.BEEHIVE.defaultBlockState(),3);
        br.com.kraftcity.test.ForgeFixtures.storeBee(((BeehiveBlockEntity)f.l.getBlockEntity(hive)), third, false, 0);
        step(f,1);
        check(!first.isInLove()&&!second.isInLove()&&f.s.getItem(29).getCount()==2,
            "One placed hive counted as more than three spaces or forgot the housed bee");
        var secondHive=f.p.west(3).above();
        f.l.setBlock(secondHive,Blocks.BEEHIVE.defaultBlockState(),3);
        var other=(BeehiveBlockEntity)f.l.getBlockEntity(secondHive);
        for(int i=0;i<3;i++)br.com.kraftcity.test.ForgeFixtures.storeBee(other, net.minecraft.world.entity.EntityType.BEE.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND), false, 0);
        step(f,1);
        check(!first.isInLove()&&!second.isInLove()&&f.s.getItem(29).getCount()==2,
            "Wild occupants did not reserve real spaces");
        f.l.setBlock(secondHive,Blocks.BEE_NEST.defaultBlockState(),3);
        step(f,1);
        check(first.isInLove()&&second.isInLove()&&f.s.getItem(29).isEmpty(),
            "A second usable hive did not enable reproduction");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=50,environment="residenciasaldeoes:batch/apiary_area")
    public static void apiary_dimensions_and_hive_limits_follow_manual_selection(GameTestHelper h){
        var isolated=new IsolatedGameTestArea(h,new BlockPos(57344,0,-40960));
        isolated.whenReady(h,()->{
            try {
                var f=fixture(h,Profession.BEEKEEPER,20,isolated.offset,post->{});
                f.l.setRainLevel(0);
                f.l.setThunderLevel(0);
                check(IndustrialRules.size(f.l,f.s)==11&&!IndustrialRules.selectSize(f.l,f.s,7)
                    &&!IndustrialRules.selectSize(f.l,f.s,13),"Wrong initial or locked apiary width");
                for(int legacy=7;legacy<=15;legacy+=2){
                    f.s.industry.remove("apiary_width");
                    f.s.industry.putInt("size",legacy);
                    check(IndustrialRules.size(f.l,f.s)==legacy+4&&!f.s.industry.contains("size")
                        &&IndustrialRules.size(f.l,f.s)==legacy+4,"Legacy selection did not migrate exactly once");
                }
                check(IndustrialRules.selectSize(f.l,f.s,11),"Reset first selection for hive checks");
                var near=hive(f,true);
                var extra=f.p.west().above();
                for(var alternative:List.of(extra,f.p.north().above(),f.p.south().above(),
                        f.p.north(2).above(),f.p.south(2).above()))
                    f.l.setBlock(alternative,Blocks.BEE_NEST.defaultBlockState(),3);
                step(f,1);
                var initialHives=f.s.industry.getListOrEmpty("apiary_hives");
                check(initialHives.size()==1,"Lv1 must manage one hive, got "+initialHives.size()
                        +"; raining="+f.l.isRaining()+", thundering="+f.l.isThundering());
                for(int lv=1;lv<=5;lv++){
                    int selected=IndustrialRules.size(f.l,f.s);
                    level(f,lv,25*(lv-1));
                    check(IndustrialRules.size(f.l,f.s)==selected,"Level increased selected area");
                    int next=IndustrialRules.maximumSize(Profession.BEEKEEPER,lv);
                    check(IndustrialRules.selectSize(f.l,f.s,next),"Cannot select unlocked area");
                    var area=IndustrialWork.area(f.l,f.s);
                    check(area.getXsize()==next&&area.getZsize()==next&&area.getYsize()==7&&area.minY==f.p.getY()+1,"Incorrect apiary bounds");
                    step(f,1);
                    for(int tier=1;tier<=lv;tier++){
                        check(IndustrialRules.selectSize(f.l,f.s,9+2*tier),"Cannot select legal width");
                        step(f,1);
                        check(f.s.industry.getListOrEmpty("apiary_hives").size()==tier,"Wrong hive cap at level "+lv+" / tier "+tier);
                    }
                }
                f.l.removeBlock(near,false);
                step(f,1);
                var hives=f.s.industry.getListOrEmpty("apiary_hives");
                check(hives.size()==5&&!hives.contains(net.minecraft.nbt.LongTag.valueOf(near.asLong()))
                    &&f.l.getBlockState(extra).is(Blocks.BEE_NEST),"Destroyed hive was retained or nest ignored");
                check(IndustrialRules.selectSize(f.l,f.s,11),"Larger apiary could not select a smaller width");
                h.succeed();
            } finally {
                isolated.release();
            }
        });
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100,environment="residenciasaldeoes:batch/apiary_nectar")
    public static void apiary_uses_vanilla_nectar_and_protects_only_its_bonded_bees(GameTestHelper h){
        var f=fixture(h,Profession.BEEKEEPER);
        f.l.setRainLevel(0);
        var bee=apiaryBee(f,1);
        var wild=apiaryBee(f,1);
        wild.getPersistentData().remove("KCApiaryAttempt");
        wild.getPersistentData().store("KCApiary", net.minecraft.core.UUIDUtil.CODEC,UUID.randomUUID());
        f.s.setItem(29,new ItemStack(Items.DANDELION));
        step(f,1);
        check(bee.getPersistentData().read("KCApiary", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(f.s.id),"Bonded bee fixture");
        check(!wild.getPersistentData().read("KCApiary", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(f.s.id),"Foreign bee was adopted");
        var pos=f.p.east().above();
        f.l.setBlock(pos,Blocks.BEE_NEST.defaultBlockState().setValue(BeehiveBlock.HONEY_LEVEL,4),3);
        var hive=(net.minecraft.world.level.block.entity.BeehiveBlockEntity)f.l.getBlockEntity(pos);
        var nectar=br.com.kraftcity.test.ForgeFixtures.saveEntity(bee);
        nectar.putBoolean("HasNectar",true);
        br.com.kraftcity.test.ForgeFixtures.loadEntity(bee, nectar);
        br.com.kraftcity.test.ForgeFixtures.storeBee(hive, bee, true, 2401);
        h.startSequence().thenWaitUntil(()->{
            check(f.l.getBlockState(pos).getValue(BeehiveBlock.HONEY_LEVEL)==5,"Waiting for vanilla nectar deposit");
        }).thenExecute(()->{
            f.s.setItem(28,new ItemStack(Items.GLASS_BOTTLE));
            step(f,1);
            check(count(f,Items.HONEY_BOTTLE)==1,"Vanilla nectar did not produce the bottle");
            var linked=f.l.getEntitiesOfClass(Bee.class,IndustrialWork.area(f.l,f.s).inflate(8),
                b->b.getPersistentData().read("KCApiary", net.minecraft.core.UUIDUtil.CODEC).isPresent()&&b.getPersistentData().read("KCApiary", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(f.s.id));
            check(linked.size()==1&&!linked.get(0).isAngry(),"Bonded bee duplication or attack");
            var bonded=linked.get(0);
            check(((br.com.kraftcity.industry.ApiaryBeeAppearance)bonded).kraftcity$isBonded(),"Stored bee lost its visual bond");
            bonded.setTarget(f.v);
            check(bonded.getTarget()!=f.v,"Bonded bee could reselect its own worker");
            var health=f.v.getHealth();
            bonded.doHurtTarget((net.minecraft.server.level.ServerLevel) bonded.level(), f.v);
            check(f.v.getHealth()==health&&!bonded.hasStung(),"Bonded bee could sting during its own harvest");
            check(!wild.isAngry()&&wild.getTarget()!=f.v,"Professional collection angered a bee that belonged to no hive");
            wild.setTarget(f.v);
            check(wild.getTarget()==f.v,"Foreign bee lost its ability to retaliate independently");
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/apiary_harvest_safety")
    public static void apiary_waits_for_stored_and_outdoor_wild_bees_per_hive(GameTestHelper h){
        var isolated=new IsolatedGameTestArea(h,new BlockPos(41472,0,47104));
        isolated.include(h.absolutePos(new BlockPos(28,5,8)).offset(isolated.offset));
        isolated.whenReady(h,()->{
            var f=fixture(h,Profession.BEEKEEPER,0,isolated.offset,post->{});
            level(f,2,25);
            check(IndustrialRules.selectSize(f.l,f.s,13),"could not register two hives");
            var wildPos=hive(f,false);
            f.v.setPos(Vec3.atBottomCenterOf(f.p.above()));
            f.l.setBlock(wildPos,f.l.getBlockState(wildPos).setValue(BeehiveBlock.FACING,Direction.WEST),3);
            var clearPos=f.p.west().above();
            f.l.setBlock(clearPos,Blocks.BEEHIVE.defaultBlockState().setValue(BeehiveBlock.HONEY_LEVEL,5),3);
            var hive=(BeehiveBlockEntity)f.l.getBlockEntity(wildPos);
            br.com.kraftcity.test.ForgeFixtures.storeBee(hive, net.minecraft.world.entity.EntityType.BEE.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND), false, 600);
            f.s.setItem(28,new ItemStack(Items.GLASS_BOTTLE,2));
            step(f,3);
            check(hive.getOccupantCount()==1&&f.l.getBlockState(wildPos).getValue(BeehiveBlock.HONEY_LEVEL)==5
                    &&count(f,Items.HONEY_BOTTLE)==1,"blocked hive prevented safe independent collection or was harvested");
            var loaded=hive.saveWithFullMetadata(hive.getLevel().registryAccess());
            br.com.kraftcity.test.ForgeFixtures.loadBlockEntity(hive, loaded);
            step(f,1);
            check(hive.getOccupantCount()==1&&count(f,Items.HONEY_BOTTLE)==1,"reloaded hive lost the pending occupant");
            f.s.setItem(29,new ItemStack(Items.DANDELION,10));
            h.startSequence().thenWaitUntil(()->check(hive.isEmpty(),"Waiting for the wild bee to leave naturally"))
                    .thenWaitUntil(()->{
                        step(f,1);
                        check(count(f,Items.HONEY_BOTTLE)==2,"Waiting for a tame bee and its first safe harvest");
                    })
                    .thenExecute(()->{
                        var bees=f.l.getEntitiesOfClass(Bee.class,IndustrialWork.area(f.l,f.s).inflate(3));
                        check(bees.stream().anyMatch(bee->bee.getPersistentData().read("KCApiary", net.minecraft.core.UUIDUtil.CODEC).isPresent()
                                &&bee.getPersistentData().read("KCApiary", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(f.s.id)&&!bee.isAngry()),
                                "harvest occurred without a valid calm replacement bee");
                        var distant=net.minecraft.world.entity.EntityType.BEE.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                        distant.setPos(Vec3.atBottomCenterOf(f.p.east(20).above(3)));
                        var saved=br.com.kraftcity.test.ForgeFixtures.saveEntity(distant);
                        saved.put(Bee.TAG_HIVE_POS,net.minecraft.core.BlockPos.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE,wildPos).getOrThrow());
                        br.com.kraftcity.test.ForgeFixtures.loadEntity(distant, saved);
                        check(f.l.addFreshEntity(distant)&&f.l.getEntity(distant.getUUID())==distant,
                                "The distant bee did not enter a tracked chunk");
                        f.s.setItem(29,ItemStack.EMPTY);
                        f.s.setItem(28,new ItemStack(Items.GLASS_BOTTLE));
                        f.l.setBlock(wildPos,hive.getBlockState().setValue(BeehiveBlock.HONEY_LEVEL,5),3);
                        step(f,1);
                        check(count(f,Items.HONEY_BOTTLE)==2,"Distant associated bee did not block collection");
                        distant.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                        step(f,1);
                        check(count(f,Items.HONEY_BOTTLE)==2,"Unloading the bee incorrectly cleared the association");
                        var returned=net.minecraft.world.entity.EntityType.BEE.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                        br.com.kraftcity.test.ForgeFixtures.loadEntity(returned, saved);
                        check(f.l.addFreshEntity(returned)&&f.l.getEntity(returned.getUUID())==returned,
                                "The returning bee was not tracked before permanent removal");
                        returned.discard();
                        step(f,1);
                        check(count(f,Items.HONEY_BOTTLE)==3,"A permanently removed bee left a false block");
                    }).thenExecute(isolated::release).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=360,environment="residenciasaldeoes:batch/apiary_hive_path")
    public static void apiary_walks_around_a_wall_to_reach_a_hive(GameTestHelper h){
        var f=fixture(h,Profession.BEEKEEPER);
        buildWalkableFloor(f,ResidenceData.get(f.l).owner(f.v.getUUID()).pos);
        var near=Vec3.atBottomCenterOf(f.p.above());
        var pos=f.p.east(2).above();
        f.v.setPos(near);
        for(var at:BlockPos.betweenClosed(f.p.offset(1,1,-1),f.p.offset(1,3,1)))
            f.l.setBlock(at,Blocks.STONE.defaultBlockState(),3);
        f.l.setBlock(pos,Blocks.BEEHIVE.defaultBlockState().setValue(BeehiveBlock.HONEY_LEVEL,5),3);
        f.s.setItem(28,new ItemStack(Items.GLASS_BOTTLE));
        step(f,1);
        check(f.s.getItem(28).getCount()==1,"Worker harvested through a wall");
        f.v.setNoAi(false);
        h.succeedWhen(()->check(count(f,Items.HONEY_BOTTLE)==1&&f.v.position().distanceToSqr(near)>1,
            "Waiting for a physical approach around the wall"));
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=60,environment="residenciasaldeoes:batch/apiary_held_tools")
    public static void apiary_hand_prefers_flower_then_bottle_then_shears(GameTestHelper h){
        var f=fixture(h,Profession.BEEKEEPER);
        f.v.setPos(Vec3.atBottomCenterOf(f.p.above()));
        var shears=new ItemStack(Items.SHEARS);
        shears.setDamageValue(7);
        f.s.setItem(27,shears);
        step(f,1);
        check(f.v.getMainHandItem().is(Items.SHEARS)&&shears.getDamageValue()==7,"Idle shears not shown");
        f.s.setItem(28,new ItemStack(Items.GLASS_BOTTLE,3));
        step(f,1);
        check(f.v.getMainHandItem().is(Items.GLASS_BOTTLE)&&f.s.getItem(28).getCount()==3,"Bottle visual priority changed stock");
        var bee=apiaryBee(f,3);
        f.s.setItem(29,new ItemStack(Items.DANDELION));
        step(f,1);
        check(f.v.getMainHandItem().is(Items.DANDELION)&&f.s.getItem(29).isEmpty(),"Feeding did not show and consume flower");
        check(!((br.com.kraftcity.industry.ApiaryBeeAppearance)bee).kraftcity$isBonded(),"Unfinished bond changed appearance");
        var saved=br.com.kraftcity.test.ForgeFixtures.saveEntity(f.v);
        check(br.com.kraftcity.persistence.ItemStackNbt.read(saved.getCompoundOrEmpty("equipment").getCompoundOrEmpty("mainhand")).isEmpty(),
            "Visual mirror became durable equipment in the saved villager");
        h.runAfterDelay(10,()->{
            step(f,1);
            check(f.v.getMainHandItem().is(Items.GLASS_BOTTLE),"Hand did not return to bottle after the swing");
            f.s.setItem(28,ItemStack.EMPTY);
            f.s.setItem(27,ItemStack.EMPTY);
            step(f,1);
            check(f.v.getMainHandItem().isEmpty(),"Missing supplies left a phantom display");
            h.succeed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=420,environment="residenciasaldeoes:batch/apiary_lure")
    public static void apiary_lures_at_ten_blocks_and_bonds_only_inside(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,BlockPos.ZERO);
        area.include(h.absolutePos(new BlockPos(19,0,8)));
        area.whenReady(h,()->exerciseApiaryLure(h));
    }

    private static void exerciseApiaryLure(GameTestHelper h){
        var f=fixture(h,Profession.BEEKEEPER);
        buildWalkableFloor(f,ResidenceData.get(f.l).owner(f.v.getUUID()).pos);
        f.l.setRainLevel(0);
        var start=Vec3.atBottomCenterOf(f.p.above());
        f.v.setPos(start);
        var bee=apiaryBee(f,1);
        bee.setPos(start.add(11,0,0));
        f.s.setItem(29,new ItemStack(Items.DANDELION));
        step(f,1);
        check(f.v.getMainHandItem().isEmpty()&&f.s.getItem(29).getCount()==1,"Detected eleven blocks");
        bee.setPos(start.add(10,0,0));
        step(f,1);
        check(f.v.getMainHandItem().is(Items.DANDELION)&&f.s.getItem(29).getCount()==1,"Ten-block lure failed or fed outside");
        bee.setNoAi(false);
        var area=IndustrialWork.area(f.l,f.s);
        h.succeedWhen(()->check(((br.com.kraftcity.industry.ApiaryBeeAppearance)bee).kraftcity$isBonded()
            &&area.contains(bee.position())&&area.contains(f.v.position())&&f.s.getItem(29).isEmpty(),
            "Waiting for the bee to fly into the apiary for one flower: "+bee.position()));
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1000,environment="residenciasaldeoes:batch/apiary_scheduled_no_hive")
    public static void apiary_scheduled_taming_without_hive_around_obstacle(GameTestHelper h){
        scheduledTaming(h,Items.POPPY,5,false,true);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1000,environment="residenciasaldeoes:batch/apiary_scheduled_hive")
    public static void apiary_scheduled_taming_with_hive(GameTestHelper h){
        scheduledTaming(h,Items.DANDELION,9,true,false);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1000,environment="residenciasaldeoes:batch/apiary_scheduled_close")
    public static void apiary_scheduled_taming_at_two_blocks(GameTestHelper h){
        scheduledTaming(h,Items.CORNFLOWER,2,false,false);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=160,environment="residenciasaldeoes:batch/apiary_scheduled_protection")
    public static void apiary_taming_uses_flower_in_forge_interaction(GameTestHelper h){
        var f=fixture(h,Profession.BEEKEEPER);
        var start=Vec3.atBottomCenterOf(f.p.above());
        f.v.setPos(start);
        var bee=apiaryBee(f,1);
        f.s.setItem(27,new ItemStack(Items.SHEARS));
        f.s.setItem(29,new ItemStack(Items.POPPY));
        var actualItem=new boolean[1];
        var protection = br.com.kraftcity.test.ForgeFixtures.veto(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteractSpecific.class, event -> {
            if (event.getTarget() != bee) return false;
            actualItem[0] = event.getItemStack().is(Items.POPPY);
            return !actualItem[0];
        });
        try{
            step(f,1);
            check(actualItem[0]&&((ApiaryBeeAppearance)bee).kraftcity$isBonded(),"Forge did not see the offered flower");
        }finally{
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(protection);
        }
        h.succeed();
    }

    private static void scheduledTaming(GameTestHelper h,Item flower,int distance,boolean withHive,boolean obstacle){
        var f=fixture(h,Profession.BEEKEEPER);
        f.l.setRainLevel(0);
        f.l.setThunderLevel(0);
        check(IndustrialRules.selectSize(f.l,f.s,11),"Could not select the initial apiary");
        for(var floor:BlockPos.betweenClosed(f.p.offset(-4,-1,-5),f.p.offset(12,-1,5)))
            f.l.setBlock(floor,Blocks.STONE.defaultBlockState(),3);
        if(withHive)f.l.setBlock(f.p.north(2).above(),Blocks.BEEHIVE.defaultBlockState(),3);
        if(obstacle)for(int y=0;y<=2;y++)f.l.setBlock(f.p.offset(2,y,1),Blocks.STONE.defaultBlockState(),3);
        var start=Vec3.atBottomCenterOf(f.p.south());
        f.v.setPos(start);
        var bee=net.minecraft.world.entity.EntityType.BEE.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        bee.setPos(start.add(distance,.25,0));
        bee.setNoAi(true);
        f.l.addFreshEntity(bee);
        check(!obstacle||!f.v.hasLineOfSight(bee),"Wall failed to hide the bee");
        h.startSequence().thenIdle(45).thenExecute(()->{
            check(!f.v.getMainHandItem().is(flower)&&!bee.getPersistentData().contains("KCApiaryAttempt"),"Taming began with an empty flower slot");
            f.s.setItem(29,new ItemStack(flower,64));
        }).thenWaitUntil(()->check(f.v.getMainHandItem().is(flower),"Waiting for visible flower"))
            .thenExecute(()->{bee.setNoAi(false);f.v.setNoAi(false);})
            .thenWaitUntil(()->{
                check(((ApiaryBeeAppearance)bee).kraftcity$isBonded(),"Waiting for scheduled taming: "+bee.position()+" worker="+f.v.position());
                check(IndustrialWork.area(f.l,f.s).contains(bee.position()),"Bee bonded outside");
                int remaining=f.s.getItem(29).getCount();
                check(remaining>=59&&remaining<=63&&f.s.industry.getCompoundOrEmpty("apiary_bees").size()==1,
                    "Expected 1–5 flowers and one recorded bee");
            }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1200,environment="residenciasaldeoes:batch/apiary_three_wild")
    public static void three_wild_bees_with_mob_griefing_disabled(GameTestHelper h){
        var f=fixture(h,Profession.BEEKEEPER);
        buildWalkableFloor(f,ResidenceData.get(f.l).owner(f.v.getUUID()).pos);
        f.l.setRainLevel(0);
        var start=Vec3.atBottomCenterOf(f.p.above());
        f.v.setPos(start);
        var rule=net.minecraft.world.level.gamerules.GameRules.MOB_GRIEFING;
        f.l.getGameRules().set(rule,false,f.l.getServer());
        h.runAfterDelay(1150,()->f.l.getGameRules().set(rule,true,f.l.getServer()));
        var bees=new ArrayList<Bee>();
        for(var offset:List.of(new Vec3(2,.1,0),new Vec3(0,.15,2),new Vec3(1,.25,-2))){
            var bee=net.minecraft.world.entity.EntityType.BEE.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);bee.setPos(start.add(offset));f.l.addFreshEntity(bee);bees.add(bee);
        }
        f.s.setItem(29,new ItemStack(Items.POPPY,64));
        h.startSequence().thenWaitUntil(()->{
            check(bees.stream().allMatch(bee->((ApiaryBeeAppearance)bee).kraftcity$isBonded()),"Waiting for three natural bonds");
            int consumed=64-f.s.getItem(29).getCount();
            check(consumed>=3&&consumed<=15&&f.s.industry.getCompoundOrEmpty("apiary_bees").size()==3,"Incorrect slots or population");
        }).thenExecute(()->{
            var excess=net.minecraft.world.entity.EntityType.BEE.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);excess.setPos(start.add(-2,0,0));f.l.addFreshEntity(excess);bees.add(excess);
        }).thenIdle(75).thenExecute(()->{
            check(!((ApiaryBeeAppearance)bees.get(3)).kraftcity$isBonded()&&!bees.get(3).getPersistentData().contains("KCApiaryAttempt"),"Fourth bee interacted at capacity");
            f.l.getGameRules().set(rule,true,f.l.getServer());
            System.out.println("KC127_THREE_NORMAL_BONDS_AT_CAPACITY_WITHOUT_MOB_GRIEFING");
        }).thenSucceed();
    }


    @GameTest(structure="residenciasaldeoes:empty",maxTicks=230,environment="residenciasaldeoes:batch/apiary_roster_repair")
    public static void apiary_repairs_missing_records_without_touching_live_or_housed_bees(GameTestHelper h){
        var f=fixture(h,Profession.BEEKEEPER);
        f.l.setRainLevel(0);
        var worker=Vec3.atBottomCenterOf(f.p.above());
        f.v.setPos(worker);
        var live=apiaryBee(f,1);
        f.s.setItem(29,new ItemStack(Items.POPPY,2));
        step(f,1);
        var housed=apiaryBee(f,1);
        step(f,1);
        var liveId=live.getPersistentData().read("KCApiaryBee", net.minecraft.core.UUIDUtil.CODEC).orElseThrow();
        var housedId=housed.getPersistentData().read("KCApiaryBee", net.minecraft.core.UUIDUtil.CODEC).orElseThrow();
        var hivePos=f.p.east().above();
        f.l.setBlock(hivePos,Blocks.BEEHIVE.defaultBlockState(),3);
        br.com.kraftcity.test.ForgeFixtures.storeBee(((BeehiveBlockEntity)f.l.getBlockEntity(hivePos)), housed, false, 0);
        var orphan=UUID.randomUUID();
        var roster=f.s.industry.getCompoundOrEmpty("apiary_bees");
        roster.putBoolean(orphan.toString(),true);
        var command="kraftcity apiario reparar "+f.p.getX()+" "+f.p.getY()+" "+f.p.getZ()+" ";
        var server=f.l.getServer();
        var source=server.createCommandSourceStack().withLevel(f.l).withSuppressedOutput();
        var area=IndustrialWork.area(f.l,f.s).inflate(8);
        var first=new ChunkPos(BlockPos.containing(area.minX,0,area.minZ));
        var last=new ChunkPos(BlockPos.containing(area.maxX,0,area.maxZ));
        h.startSequence().thenWaitUntil(()->{
            for(int x=first.x;x<=last.x;x++)for(int z=first.z;z<=last.z;z++)
                check(f.l.getChunkSource().getChunkNow(x,z)!=null&&f.l.areEntitiesLoaded(ChunkPos.asLong(x,z)),
                    "Waiting for apiary surroundings");
        }).thenExecute(()->{
            check(br.com.kraftcity.test.ForgeFixtures.runCommand(source,command+orphan+" "+liveId)==0&&roster.size()==3,
                "Repair removed a loaded bee or partially applied");
            check(br.com.kraftcity.test.ForgeFixtures.runCommand(source,command+housedId)==0&&roster.size()==3,
                "Repair removed a bee inside a hive");
            check(br.com.kraftcity.test.ForgeFixtures.runCommand(source,command+orphan)==1&&roster.size()==2
                &&f.s.industry.getCompoundOrEmpty("apiary_retired_bees").contains(orphan.toString()),"Missing bond was not archived");
            var arriving=apiaryBee(f,1);
            arriving.setPos(worker.add(0,.35,1.2));
            f.s.setItem(29,new ItemStack(Items.DANDELION));
            step(f,1);
            check(((ApiaryBeeAppearance)arriving).kraftcity$isBonded()&&f.s.getItem(29).isEmpty(),
                "Archived record still prevents taming");
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=350,environment="residenciasaldeoes:batch/kc130_idle")
    public static void idle_industrial_worker_walks_and_stops_for_work(GameTestHelper h){
        // The GameTest runner keeps other fixtures' stations in the same level.
        // Vertically separate this farm from large neighboring lumberjack areas.
        var f=fixture(h,Profession.FARMER,12,post->{});
        buildWalkableFloor(f,ResidenceData.get(f.l).owner(f.v.getUUID()).pos);
        var start=Vec3.atBottomCenterOf(f.p.west().above());
        f.v.setPos(start);
        f.v.setNoAi(false);
        f.s.setItem(27,new ItemStack(Items.IRON_HOE));
        var area=IndustrialWork.area(f.l,f.s);
        var crop=f.p.east().above();
        var mature=Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE,7);
        long initialXp=WorkforceData.get(f.l).progress(f.v.getUUID(),Profession.FARMER.id()).xp();
        h.startSequence().thenWaitUntil(()->{
            check(area.contains(f.v.position()),"Idle walk escaped professional area");
            check(f.v.distanceToSqr(start)>1,"Waiting for a spontaneous industrial walk");
        }).thenExecute(()->{
            f.l.setBlock(crop.below(),Blocks.FARMLAND.defaultBlockState(),3);
            f.l.setBlock(crop,mature,3);
        }).thenWaitUntil(()->{
            var state=f.l.getBlockState(crop);
            long xp=WorkforceData.get(f.l).progress(f.v.getUUID(),Profession.FARMER.id()).xp();
            check(xp==initialXp+1&&(state.isAir()||
                state.is(Blocks.WHEAT)&&state.getValue(CropBlock.AGE)<7),"Idle path blocked a ripe crop");
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=90,environment="residenciasaldeoes:batch/kc130_bond")
    public static void apiary_worker_death_releases_colony_and_replacement_tames_same_bees(GameTestHelper h){
        verifyApiaryReplacement(h,true);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=90,environment="residenciasaldeoes:batch/apiary_replacement_dismiss")
    public static void apiary_dismissal_requires_replacement_to_tame_before_harvest(GameTestHelper h){
        verifyApiaryReplacement(h,false);
    }

    private static void verifyApiaryReplacement(GameTestHelper h,boolean death){
        var f=fixture(h,Profession.BEEKEEPER);
        var start=Vec3.atBottomCenterOf(f.p.above());
        f.v.setPos(start);
        var colony=new ArrayList<Bee>();
        for(int i=0;i<3;i++){
            var bee=apiaryBee(f,1);
            f.s.setItem(29,new ItemStack(Items.POPPY));
            step(f,1);
            check(((ApiaryBeeAppearance)bee).kraftcity$isBonded(),"Initial colony failed");
            colony.add(bee);
        }
        var hivePos=f.p.north().above();
        f.l.setBlock(hivePos,Blocks.BEEHIVE.defaultBlockState().setValue(BeehiveBlock.FACING,Direction.SOUTH)
                .setValue(BeehiveBlock.HONEY_LEVEL,5),3);
        var hive=(BeehiveBlockEntity)f.l.getBlockEntity(hivePos);
        br.com.kraftcity.test.ForgeFixtures.storeBee(hive, colony.get(2), false, 0);
        var home=ResidenceData.get(f.l).owner(f.v.getUUID()).pos;
        var player=WorkerActor.get(f.l,new GameProfile(UUID.randomUUID(),"ApiaryReplacement"));
        player.setPos(start);
        if(death)f.v.hurtServer((net.minecraft.server.level.ServerLevel) f.v.level(), net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().overworld().damageSources().fellOutOfWorld(),200);
        else {
            check(Employment.dismiss(player,f.s,Employment.epoch(f.s)),"Dismissal failed");
            f.v.setPos(Vec3.atBottomCenterOf(home));
        }
        check(f.s.worker==null&&f.s.industry.getCompoundOrEmpty("apiary_bees").isEmpty(),"Ended contract retained a colony");
        for(int i=0;i<2;i++)check(colony.get(i).isAlive()&&!((ApiaryBeeAppearance)colony.get(i)).kraftcity$isBonded(),
            "Living bee was lost or kept its owner's bond");
        check(hive.getOccupantCount()==1,"Death expelled a resident bee");
        var replacement=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        replacement.setNoAi(true);replacement.setPos(start);f.l.addFreshEntity(replacement);
        check(ResidenceData.get(f.l).link(f.l,home,replacement).equals("ok"),"Replacement home");
        f.s.setItem(31,new ItemStack(Items.EMERALD,64));
        check(Employment.hire(player,f.s,replacement.getUUID(),Profession.BEEKEEPER).equals("ok"),"Replacement hire");
        f.s.setItem(28,new ItemStack(Items.GLASS_BOTTLE));
        IndustrialWork.tick(f.l,f.s);
        check(hive.getOccupantCount()==1&&hive.getBlockState().getValue(BeehiveBlock.HONEY_LEVEL)==5,
                "Replacement harvested while the former bee was still inside");
        hive.emptyAllLivingFromHive(null,hive.getBlockState(),BeehiveBlockEntity.BeeReleaseStatus.EMERGENCY);
        var released=f.l.getEntitiesOfClass(Bee.class,AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(hivePos)).inflate(2),bee->!colony.contains(bee));
        check(released.size()==1&&!((ApiaryBeeAppearance)released.get(0)).kraftcity$isBonded(),"Stored bee did not return wild");
        IndustrialWork.tick(f.l,f.s);
        check(hive.getBlockState().getValue(BeehiveBlock.HONEY_LEVEL)==5&&!released.get(0).isAngry(),
                "Replacement harvested as soon as the wild bee left");
        f.s.setItem(29,new ItemStack(Items.POPPY,16));
        for(int i=0;i<16;i++)IndustrialWork.tick(f.l,f.s);
        check(count(f,Items.HONEY_BOTTLE)==1,"The fully domesticated hive never reopened for harvesting");
        check(f.s.industry.getCompoundOrEmpty("apiary_bees").size()==3&&released.get(0).getPersistentData()
            .read("KCApiaryWorker", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(replacement.getUUID()),"Replacement failed to tame the former colony");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=270,environment="residenciasaldeoes:batch/kc130_hive_stock")
    public static void apiary_saves_occupied_nest_and_replaces_it_on_an_isolated_fence(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(102400,0,106496));
        var expectedPost=h.absolutePos(new BlockPos(8,70,8)).offset(area.offset);
        area.include(expectedPost.offset(-10,0,-10),expectedPost.offset(6,0,6));
        area.whenReady(h,()->{
            // The wider apiary can otherwise see fences and hives left by nearby batches.
            var f=fixture(h,Profession.BEEKEEPER,68,area.offset,post->{});
            f.l.setRainLevel(0);
            f.l.setThunderLevel(0);
            buildWalkableFloor(f,ResidenceData.get(f.l).owner(f.v.getUUID()).pos);
            // The active hive hides the extra nest from the post. Start on the floor
            // beside the nest so collection does not spend the placement test's route budget.
            var active=f.p.east().above(2);
            var extra=f.p.east(2).above(2);
            f.v.setPos(Vec3.atBottomCenterOf(extra.north().below()));
            for(var support:List.of(active.below(),extra.below()))
                f.l.setBlockAndUpdate(support,Blocks.STONE.defaultBlockState());
            var fence=f.p.south(2).above();
            f.l.setBlock(active,Blocks.BEEHIVE.defaultBlockState(),3);
            f.l.setBlock(extra,Blocks.BEE_NEST.defaultBlockState().setValue(BeehiveBlock.HONEY_LEVEL,3),3);
            var honey=(BeehiveBlockEntity)f.l.getBlockEntity(extra);
            br.com.kraftcity.test.ForgeFixtures.storeBee(honey, net.minecraft.world.entity.EntityType.BEE.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND), false, 0);
            step(f,1);
            f.v.setNoAi(false);
            h.startSequence().thenWaitUntil(()->{
                check(f.l.isEmptyBlock(extra)&&count(f,Items.BEE_NEST)==1,"Waiting for occupied nest to reach stock");
                check(f.l.getBlockState(active).is(Blocks.BEEHIVE),"The active hive was removed");
            }).thenExecute(()->{
                var saved=f.s.getItem(0);
                check(saved.get(net.minecraft.core.component.DataComponents.BEES).bees().size()==1,"Nest occupant lost");
                check(saved.get(net.minecraft.core.component.DataComponents.BLOCK_STATE).properties().get("honey_level").equals("3"),"Nest honey lost");
                level(f,2,25);
                f.l.setBlock(f.p,f.l.getBlockState(f.p).setValue(br.com.kraftcity.employment.WorkBlock.FACING,Direction.EAST),3);
                f.l.setBlock(fence,Blocks.OAK_FENCE.defaultBlockState(),3);
            }).thenIdle(30).thenExecute(()->{
                check(f.l.isEmptyBlock(fence.above()),"Promotion alone placed a second hive");
                check(IndustrialRules.selectSize(f.l,f.s,13),"Lv2 could not select 13x13");
                f.l.setBlock(fence.east(),Blocks.OAK_FENCE.defaultBlockState(),3);
            }).thenIdle(30).thenExecute(()->{
                check(f.l.isEmptyBlock(fence.above())&&f.l.isEmptyBlock(fence.east().above()),"A connected fence was used");
                f.l.removeBlock(fence.east(),false);
            }).thenWaitUntil(()->{
                check(f.l.getBlockState(fence.above()).is(Blocks.BEE_NEST),"Waiting for an isolated fence placement"
                    +" worker="+f.v.position()+" stock="+count(f,Items.BEE_NEST)
                    +" active hives="+f.s.industry.getListOrEmpty("apiary_hives"));
                check(f.l.getBlockState(fence.above()).getValue(BeehiveBlock.FACING)==Direction.EAST,"hive did not face the work block front");
                check(count(f,Items.BEE_NEST)==0&&f.l.getBlockState(fence.above()).getValue(BeehiveBlock.HONEY_LEVEL)==3
                    &&((BeehiveBlockEntity)f.l.getBlockEntity(fence.above())).getOccupantCount()==1,"Placement lost data or duplicated stock");
            }).thenExecute(()->{
                f.v.discard();
                area.release();
            }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=360,environment="residenciasaldeoes:batch/apiary_hive_front")
    public static void apiary_places_the_hive_facing_each_work_block_front(GameTestHelper h){
        var f=fixture(h,Profession.BEEKEEPER);
        buildWalkableFloor(f,ResidenceData.get(f.l).owner(f.v.getUUID()).pos);
        var fence=f.p.south(2).above();
        var hive=fence.above();
        f.l.setBlockAndUpdate(fence,Blocks.OAK_FENCE.defaultBlockState());
        f.v.setPos(Vec3.atBottomCenterOf(f.p.south().above()));
        f.v.setNoAi(false);
        var sequence=h.startSequence();
        for(var direction:Direction.Plane.HORIZONTAL){
            sequence.thenExecute(()->{
                f.l.setBlockAndUpdate(f.p,f.l.getBlockState(f.p).setValue(br.com.kraftcity.employment.WorkBlock.FACING,direction));
                f.s.setItem(0,new ItemStack(Items.BEEHIVE));
            }).thenWaitUntil(()->{
                var state=f.l.getBlockState(hive);
                check(state.is(Blocks.BEEHIVE),"waiting for a hive facing "+direction);
                check(state.getValue(BeehiveBlock.FACING)==direction&&f.s.getItem(0).isEmpty(),"wrong hive front or stock for "+direction);
            }).thenExecute(()->f.l.removeBlock(hive,false));
        }
        sequence.thenExecute(()->f.v.setNoAi(true)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=450,environment="residenciasaldeoes:batch/kc131_hive_reduction")
    public static void apiary_shrinks_waits_for_its_bee_and_recognizes_existing_hives_on_expansion(GameTestHelper h){
        var f=fixture(h,Profession.BEEKEEPER);
        buildWalkableFloor(f,ResidenceData.get(f.l).owner(f.v.getUUID()).pos);
        f.v.setPos(Vec3.atBottomCenterOf(f.p.above()));
        level(f,3,50);
        check(IndustrialRules.selectSize(f.l,f.s,15),"Select Lv3 area");
        var near=f.p.west().above();
        var inner=f.p.east(2).above();
        var outer=f.p.north(7).above();
        for(var pos:List.of(near,inner,outer))f.l.setBlock(pos,Blocks.BEE_NEST.defaultBlockState(),3);
        f.l.setBlock(inner,f.l.getBlockState(inner).setValue(BeehiveBlock.HONEY_LEVEL,3),3);
        var bee=apiaryBee(f,1);
        f.s.setItem(29,new ItemStack(Items.POPPY));
        step(f,1);
        var bond=bee.getPersistentData().read("KCApiaryBee", net.minecraft.core.UUIDUtil.CODEC).orElseThrow();
        ApiaryWork.recordHive(f.l,bee.getPersistentData(),inner);
        check(IndustrialRules.selectSize(f.l,f.s,11),"Shrink apiary");
        f.v.setNoAi(false);
        h.startSequence().thenIdle(90).thenExecute(()->{
            var registered=f.s.industry.getListOrEmpty("apiary_hives");
            check(registered.size()==1&&registered.get(0).equals(net.minecraft.nbt.LongTag.valueOf(near.asLong())),
                "Shrink did not preserve nearest nest");
            check(f.l.getBlockState(inner).is(Blocks.BEE_NEST)&&bee.isAlive()&&count(f,Items.BEE_NEST)==0,
                "A nest was taken while its bee was outdoors");
            check(ApiaryWork.canDiscoverHive(f.l,bee,inner)&&!ApiaryWork.canDiscoverHive(f.l,bee,outer),
                "The habitual bee could not rediscover its nest or acquired a nest outside its area");
            br.com.kraftcity.test.ForgeFixtures.storeBee(((BeehiveBlockEntity)f.l.getBlockEntity(inner)), bee, false, 0);
        }).thenWaitUntil(()->{
            check(f.l.isEmptyBlock(inner)&&count(f,Items.BEE_NEST)==1,"Waiting for the returned bee and nest to reach stock");
            check(f.l.getBlockState(outer).is(Blocks.BEE_NEST),"Worker collected outside its current selection");
            var item=f.s.getItem(0);
            var occupant = item.get(net.minecraft.core.component.DataComponents.BEES).bees().getFirst();
            check(occupant.entityData().copyTagWithoutId().getCompoundOrEmpty(br.com.kraftcity.persistence.KraftEntityMetadata.NATIVE_KEY).read("KCApiaryBee", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(bond)
                &&item.get(net.minecraft.core.component.DataComponents.BLOCK_STATE).properties().get("honey_level").equals("3"),"Stored identity or honey lost");
        }).thenExecute(()->{
            f.l.setBlock(f.p.south(2).above(),Blocks.OAK_FENCE.defaultBlockState(),3);
            check(IndustrialRules.selectSize(f.l,f.s,15),"Expand without another promotion");
        }).thenWaitUntil(()->{
            var placed=f.p.south(2).above(2);
            check(f.l.getBlockState(placed).is(Blocks.BEE_NEST)&&count(f,Items.BEE_NEST)==0,"Waiting for stocked nest");
            check(f.s.industry.getListOrEmpty("apiary_hives").size()==3
                &&f.l.getBlockState(outer).is(Blocks.BEE_NEST),"Existing outer nest was not recognized");
            var hive=(BeehiveBlockEntity)f.l.getBlockEntity(placed);
            check(hive.getOccupantCount()==1&&f.l.getBlockState(placed).getValue(BeehiveBlock.HONEY_LEVEL)==3,"Replaced nest lost content");
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=700,environment="residenciasaldeoes:batch/kc131_hive_craft")
    public static void apiary_crafts_only_for_open_capacity_and_consumes_exact_split_ingredients(GameTestHelper h){
        var f=fixture(h,Profession.BEEKEEPER);
        buildWalkableFloor(f,ResidenceData.get(f.l).owner(f.v.getUUID()).pos);
        f.v.setPos(Vec3.atBottomCenterOf(f.p.above()));
        f.l.setBlock(f.p.east().above(),Blocks.BEEHIVE.defaultBlockState(),3);
        setHiveCraftStock(f, false, new ItemStack(Items.HONEYCOMB,6),
                new ItemStack(Items.OAK_PLANKS,2), new ItemStack(Items.BIRCH_PLANKS));
        level(f,2,25);
        f.v.setNoAi(false);
        h.startSequence().thenIdle(90).thenExecute(()->{
            check(count(f,Items.BEEHIVE)==0&&count(f,Items.HONEYCOMB)==6,"Promotion alone authorized crafting");
            check(IndustrialRules.selectSize(f.l,f.s,13),"Expand to crafting capacity");
            setHiveCraftStock(f, false, new ItemStack(Items.HONEYCOMB,6), new ItemStack(Items.OAK_PLANKS,2));
        }).thenIdle(45).thenExecute(()->{
            check(count(f,Items.BEEHIVE)==0&&count(f,Items.HONEYCOMB)==6,"Two planks authorized crafting");
            setHiveCraftStock(f, false, new ItemStack(Items.HONEYCOMB,5),
                    new ItemStack(Items.OAK_PLANKS,2), new ItemStack(Items.BIRCH_PLANKS));
        }).thenIdle(45).thenExecute(()->{
            check(count(f,Items.BEEHIVE)==0&&count(f,Items.HONEYCOMB)==5,"Five combs authorized crafting");
            setHiveCraftStock(f, false, new ItemStack(Items.HONEYCOMB,10), new ItemStack(Items.OAK_PLANKS,2),
                    new ItemStack(Items.BIRCH_PLANKS), new ItemStack(Items.BEE_NEST));
        }).thenIdle(90).thenExecute(()->{
            check(count(f,Items.HONEYCOMB)==10&&count(f,Items.BEEHIVE)==0,"Existing stored nest did not suppress crafting");
            setHiveCraftStock(f, true, new ItemStack(Items.HONEYCOMB,10), new ItemStack(Items.OAK_PLANKS,4));
        }).thenIdle(90).thenExecute(()->{
            check(count(f,Items.HONEYCOMB)==10&&count(f,Items.OAK_PLANKS)==4&&count(f,Items.BEEHIVE)==0,"Full storage lost resources");
            setHiveCraftStock(f, true, new ItemStack(Items.HONEYCOMB,10),
                    new ItemStack(Items.OAK_PLANKS,2), new ItemStack(Items.BIRCH_PLANKS));
        }).thenWaitUntil(()->{
            check(count(f,Items.BEEHIVE)==1&&count(f,Items.HONEYCOMB)==4,"Waiting for exactly one hive from mixed planks");
            check(count(f,Items.OAK_PLANKS)+count(f,Items.BIRCH_PLANKS)==0,"Recipe used the wrong number of planks");
        }).thenExecute(()->{
            // The player takes the first craft and supplies materials for another.
            setHiveCraftStock(f, false, new ItemStack(Items.HONEYCOMB,6), new ItemStack(Items.OAK_PLANKS,3));
        }).thenWaitUntil(()->{
            check(count(f,Items.BEEHIVE)==1&&count(f,Items.HONEYCOMB)==0,"Six reserved combs were not sufficient");
        }).thenExecute(()->{
            f.s.setItem(27,new ItemStack(Items.SHEARS));
            hive(f,true);
        }).thenWaitUntil(()->{
            check(count(f,Items.HONEYCOMB)==3,"First real harvest has not replenished the reserve");
        }).thenExecute(()->{
            var pos=f.p.east().above();
            f.l.setBlock(pos,f.l.getBlockState(pos).setValue(BeehiveBlock.HONEY_LEVEL,5),3);
        }).thenWaitUntil(()->{
            check(count(f,Items.HONEYCOMB)==6&&count(f,Items.BEEHIVE)==1,"Second real harvest or anti-duplication failed");
        }).thenSucceed();
    }

    private static void setHiveCraftStock(F f, boolean full, ItemStack... ingredients){
        // Each phase establishes quantities after the live sorter may have moved them.
        int slot=0;
        for(var stack:ingredients)f.s.setItem(slot++,stack);
        for(;slot<EmploymentData.COMMON;slot++)
            f.s.setItem(slot,full?new ItemStack(Items.COBBLESTONE,64):ItemStack.EMPTY);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/kc131_comb_reserve")
    public static void apiary_discards_only_combs_above_the_shared_reserve(GameTestHelper h){
        var f=fixture(h,Profession.BEEKEEPER);
        var pos=f.p.west().above();
        f.l.setBlock(pos,Blocks.BARREL.defaultBlockState(),3);
        var barrel=(BarrelBlockEntity)f.l.getBlockEntity(pos);
        f.s.industry.putLong("discard",pos.asLong());
        f.v.setPos(Vec3.atBottomCenterOf(f.p.above()));
        for(int total:new int[]{0,4,6,10,20}){
            barrel.clearContent();
            f.s.setItem(0,new ItemStack(Items.HONEYCOMB,Math.min(4,total)));
            f.s.setItem(1,new ItemStack(Items.HONEYCOMB,Math.max(0,total-4)));
            f.s.setItem(2,new ItemStack(Items.BEE_NEST));
            IndustrialWork.deposit(f.l,f.s,f.v);
            check(count(f,Items.HONEYCOMB)==Math.min(total,6)&&barrel.countItem(Items.HONEYCOMB)==Math.max(0,total-6)
                &&count(f,Items.BEE_NEST)==1,"Reserve or conservation at "+total);
        }
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=200,environment="residenciasaldeoes:batch/kc130_hive_cycle")
    public static void apiary_nectar_visit_shortens_only_for_a_bound_bee(GameTestHelper h){
        var f=fixture(h,Profession.BEEKEEPER);
        f.l.setRainLevel(0);f.l.setThunderLevel(0);br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 1000);
        f.v.setPos(Vec3.atBottomCenterOf(f.p.above()));
        var tame=apiaryBee(f,1);
        f.s.setItem(29,new ItemStack(Items.POPPY));
        step(f,1);
        var id=tame.getPersistentData().read("KCApiaryBee", net.minecraft.core.UUIDUtil.CODEC).orElseThrow();
        var hivePos=f.p.east().above();
        var control=hivePos.east(4);
        for(var pos:List.of(hivePos,control))f.l.setBlock(pos,Blocks.BEEHIVE.defaultBlockState().setValue(BeehiveBlock.FACING,Direction.SOUTH),3);
        var hive=(BeehiveBlockEntity)f.l.getBlockEntity(hivePos);
        var vanilla=(BeehiveBlockEntity)f.l.getBlockEntity(control);
        ForgeFixtures.storeBee(hive, tame, true, 0);
        var wild = net.minecraft.world.entity.EntityType.BEE.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        ForgeFixtures.storeBee(vanilla, wild, true, 0);
        h.runAfterDelay(90,()->check(hive.getOccupantCount()==1,"Bonded bee left too early"));
        h.succeedWhen(()->{
            check(hive.isEmpty()&&vanilla.getOccupantCount()==1,"Normal visit or wild control");
            check(f.l.getBlockState(hivePos).getValue(BeehiveBlock.HONEY_LEVEL)>0
                &&f.l.getBlockState(control).getValue(BeehiveBlock.HONEY_LEVEL)==0,"Vanilla nectar release not preserved");
            var bee=f.l.getEntitiesOfClass(Bee.class,AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(hivePos)).inflate(4),b->b.getPersistentData().read("KCApiaryBee", net.minecraft.core.UUIDUtil.CODEC).isPresent()
                &&b.getPersistentData().read("KCApiaryBee", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(id)).stream().findFirst().orElseThrow();
            long outdoors=bee.getPersistentData().getLongOr(ApiaryWork.POLLINATE_AFTER, 0L)-f.l.getGameTime();
            check(outdoors>=2290&&outdoors<=2300,"Missing outdoor balance: "+outdoors);
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/apiary_boundaries")
    public static void apiary_bonded_movement_is_bounded_on_all_six_faces(GameTestHelper h){
        var f=fixture(h,Profession.BEEKEEPER);
        var bee=apiaryBee(f,1);
        f.s.setItem(29,new ItemStack(Items.DANDELION));
        step(f,1);
        var area=IndustrialWork.area(f.l,f.s);
        check(((br.com.kraftcity.industry.ApiaryBeeAppearance)bee).kraftcity$isBonded(),"No test bond");
        for(var side:Direction.values()){
            bee.setPos(area.getCenter());
            bee.move(net.minecraft.world.entity.MoverType.SELF,new Vec3(side.getStepX()*12,side.getStepY()*12,side.getStepZ()*12));
            var bounds=bee.getBoundingBox();
            check(bounds.minX>=area.minX&&bounds.maxX<=area.maxX&&bounds.minY>=area.minY
                &&bounds.maxY<=area.maxY&&bounds.minZ>=area.minZ&&bounds.maxZ<=area.maxZ,"Bee flew past "+side);
        }
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void all_jobs_keep_shared_inventory_and_additive_save_data(GameTestHelper h){
        for(Profession p:Profession.values())if(p.sector==Profession.Sector.INDUSTRIAL){
            var f=fixture(h,p);
            if(p==Profession.AQUARIST){
                f.s.setItem(0,new ItemStack(Items.AXOLOTL_BUCKET));
                f.s.setItem(br.com.kraftcity.aquarium.AquaristWork.KELP,new ItemStack(Items.KELP,7));
                var aquarium=new CompoundTag();
                aquarium.putInt("phase_elapsed",42);
                f.s.industry.put("aquarium",aquarium);
            }else{
                f.s.setItem(26,new ItemStack(Items.DIAMOND,7));
                f.s.industry.putLong("fish_elapsed",42);
                f.s.industry.putBoolean("preview",true);
            }
            var restored=EmploymentData.load(EmploymentData.get(f.l).save(new CompoundTag())).station(f.s.id);
            check(restored.worker.equals(f.v.getUUID()),"persist worker "+p);
            if(p==Profession.AQUARIST){
                check(restored.getItem(0).is(Items.AXOLOTL_BUCKET)
                        &&ItemStack.matches(restored.getItem(br.com.kraftcity.aquarium.AquaristWork.KELP),new ItemStack(Items.KELP,7))
                        &&restored.getItem(16).isEmpty()
                        &&restored.industry.getCompoundOrEmpty("aquarium").getIntOr("phase_elapsed", 0)==42,"persist aquarium slots and cycle");
            }else check(restored.getItem(0).getCount()==7&&restored.getItem(26).isEmpty()
                    &&restored.industry.getLongOr("fish_elapsed", 0L)==42,"persist "+p);
            var player=WorkerActor.get(f.l,new GameProfile(UUID.randomUUID(),"SharedJob"));var a=new WorkMenu(1,player.getInventory(),f.s,false,null);var b=new WorkMenu(2,player.getInventory(),f.s,false,f.v.getUUID());
            int expectedSlots=switch(p){
                case AQUARIST->52;
                case BUTCHER->58;
                case WOLF_TRAINER->55;
                case FARMER,BEEKEEPER->57;
                case LUMBERJACK,SHEPHERD,BREEDER->56;
                case COLLECTOR->54;
                default->59;
            };
            check(a.inventory==b.inventory&&a.slots.size()==expectedSlots&&b.slots.size()==expectedSlots,"dual menu "+p);
            ResidenceData.get(f.l).unlink(f.l,f.v.getUUID());
            f.v.discard();
        }h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void farmer_xp_bar_tracks_cumulative_thresholds_and_maximum(GameTestHelper h){
        check(IndustrialRules.farmerXpBarWidth(1,0,182)==0,"empty experience");
        check(IndustrialRules.farmerXpBarWidth(2,38,182)==94,"proportional experience");
        check(IndustrialRules.farmerXpBarWidth(3,50,182)==0,"experience reset at level boundary");
        check(IndustrialRules.farmerXpBarWidth(5,100,182)==182
            &&IndustrialRules.farmerXpBarWidth(5,Long.MAX_VALUE,182)==182,"full maximum level bar");
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void legacy_employment_schema_loads_without_reset_or_inventory_migration(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);f.s.setItem(0,new ItemStack(Items.APPLE,13));var tag=EmploymentData.get(f.l).save(new CompoundTag());
        for(Tag raw:tag.getListOrEmpty("stations"))((CompoundTag)raw).remove("industry");
        var old=EmploymentData.load(tag).station(f.s.id);check(old.getItem(0).getCount()==13&&old.industry.isEmpty()&&old.worker.equals(f.v.getUUID()),"schema1 compatibility");h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void area_selection_respects_level_and_lv5_smaller_options(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        for(int lv=1;lv<=5;lv++){
            level(f,lv,0);
            check(IndustrialRules.size(f.l,f.s)==5,"level expanded the selected area");
            check(!IndustrialRules.selectSize(f.l,f.s,5+lv*2),"locked area accepted");
            check(IndustrialRules.selectSize(f.l,f.s,3+lv*2),"unlocked area rejected");
            check(IndustrialRules.size(f.l,f.s)==3+lv*2,"manual size did not take effect");
            check(IndustrialRules.selectSize(f.l,f.s,5),"cannot reselect the smallest area");
        }
        f.s.industry.remove("size");
        f.s.industry.putInt("zigzag_size",11);
        check(IndustrialRules.size(f.l,f.s)==11,"legacy active area lost during migration");
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void discard_keeps_plantable_reserve_and_transfers_excess_exactly(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);BlockPos p=f.p.west();f.l.setBlock(p,Blocks.BARREL.defaultBlockState(),3);f.s.industry.putLong("discard",p.asLong());
        f.s.setItem(0,new ItemStack(Items.WHEAT_SEEDS,40));f.s.setItem(1,new ItemStack(Items.WHEAT,20));
        IndustrialWork.deposit(f.l,f.s,f.v);var chest=(BarrelBlockEntity)f.l.getBlockEntity(p);
        check(f.s.getItem(0).getCount()==10&&count(f,Items.WHEAT)==0,"reserve/excess");int seeds=0,wheat=0;for(int i=0;i<27;i++){if(chest.getItem(i).is(Items.WHEAT_SEEDS))seeds+=chest.getItem(i).getCount();if(chest.getItem(i).is(Items.WHEAT))wheat+=chest.getItem(i).getCount();}
        check(seeds==30&&wheat==20,"discard duplication/loss");IndustrialWork.deposit(f.l,f.s,f.v);check(f.s.getItem(0).getCount()==10,"reserve deposited twice");h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void automatic_discard_prioritizes_boundary_left_and_partial_fallback(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        var nearLeft=f.p.west(3);
        var nearRight=f.p.east(3);
        var far=f.p.west(5);
        var protectedPos=f.p.west(3).north();
        var sealed=f.p.north(3);
        for(var pos:List.of(nearLeft,nearRight,far,protectedPos,sealed))f.l.setBlock(pos,Blocks.BARREL.defaultBlockState(),3);
        for(var side:Direction.values())f.l.setBlock(sealed.relative(side),Blocks.STONE.defaultBlockState(),3);
        var left=(BarrelBlockEntity)f.l.getBlockEntity(nearLeft);
        var right=(BarrelBlockEntity)f.l.getBlockEntity(nearRight);
        var distant=(BarrelBlockEntity)f.l.getBlockEntity(far);
        var blocked=(BarrelBlockEntity)f.l.getBlockEntity(protectedPos);
        var area=IndustrialWork.area(f.l,f.s);
        var order=br.com.kraftcity.logistics.DiscardChests.destinations(f.l,f.s,area);
        check(order.equals(List.of(protectedPos,nearLeft,nearRight,far)),"unexpected destination order: "+order);
        var platform=f.l.getBlockState(f.p);
        f.l.setBlock(f.p,platform.setValue(WorkBlock.FACING,Direction.SOUTH),3);
        check(br.com.kraftcity.logistics.DiscardChests.destinations(f.l,f.s,area).get(0).equals(nearRight),"left did not follow post rotation");
        f.l.setBlock(f.p,platform,3);
        for(int slot=0;slot<27;slot++)left.setItem(slot,new ItemStack(Items.STONE,64));
        left.setItem(0,new ItemStack(Items.CARROT,62));
        f.s.industry.putLong("discard",far.asLong());
        f.s.setItem(0,new ItemStack(Items.CARROT,15));
        var protection = br.com.kraftcity.test.ForgeFixtures.veto(WorkActionEvent.class, event -> { return event.position.equals(protectedPos); });
        try{
            f.v.setPos(Vec3.atBottomCenterOf(nearLeft.east().north()));
            IndustrialWork.deposit(f.l,f.s,f.v);
            check(blocked.isEmpty()&&distant.isEmpty()&&left.countItem(Items.CARROT)==64
                &&right.isEmpty()&&count(f,Items.CARROT)==13,"First visit lost the remainder or opened a remote chest");
            f.v.setPos(Vec3.atBottomCenterOf(nearRight.west()));
            IndustrialWork.deposit(f.l,f.s,f.v);
            check(distant.isEmpty()&&right.countItem(Items.CARROT)==3&&count(f,Items.CARROT)==10,
                "Second visit did not deposit the remainder while preserving the reserve");
        }finally{net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(protection);}
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void protection_cancels_without_consuming_and_alert_is_throttled(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);f.s.setItem(27,new ItemStack(Items.IRON_HOE));f.s.setItem(0,new ItemStack(Items.WHEAT_SEEDS,10));var p=crop(f,Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE,7));
        var listener = br.com.kraftcity.test.ForgeFixtures.veto(WorkActionEvent.class, event -> { return event.station.id.equals(f.s.id); });
        try{step(f,2);check(f.l.getBlockState(p).getValue(CropBlock.AGE)==7&&f.s.getItem(27).getDamageValue()==0,"protection bypass");long at=f.s.industry.getCompoundOrEmpty("alerts").getLongOr("protection", 0L);step(f,1);check(f.s.industry.getCompoundOrEmpty("alerts").getLongOr("protection", 0L)==at,"alert spam");}finally{net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(listener);}h.succeed();
    }
    private static List<Item> hoeMaterials() {
        return List.of(Items.WOODEN_HOE, Items.STONE_HOE, Items.IRON_HOE, Items.GOLDEN_HOE,
            IndustrialTools.HOE.get(), Items.DIAMOND_HOE, Items.NETHERITE_HOE);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/kraftcity_material_equipment")
    public static void farmer_registered_hoes_harvest_and_preserve_wear(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        f.s.setItem(0,new ItemStack(Items.WHEAT_SEEDS,20));
        var target=crop(f,Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE,7));
        int[] maximum={1,1,2,3,4,5,7};
        var materials=hoeMaterials();
        var player=WorkerActor.get(f.l,new GameProfile(UUID.randomUUID(),"MaterialLoadout"));
        var menu=new WorkMenu(1,player.getInventory(),f.s,false,null);
        for(var hoe : materials) {
            var offered=new ItemStack(hoe);
            var placed=menu.getSlot(EmploymentData.COMMON).safeInsert(offered);
            check(placed.isEmpty()&&f.s.getItem(27).is(hoe),"Farmer menu rejected a usable hoe: "+hoe);
            f.s.setItem(27,ItemStack.EMPTY);
        }
        check(menu.getSlot(EmploymentData.COMMON+1).mayPlace(new ItemStack(Items.BONE_MEAL))
            &&menu.getSlot(EmploymentData.COMMON+2).mayPlace(new ItemStack(Items.WATER_BUCKET))
            &&!menu.getSlot(EmploymentData.COMMON).mayPlace(new ItemStack(Items.WATER_BUCKET)),"Farmer input filters use the wrong menu indices");
        for(int workerLevel : List.of(1,5)){
            level(f,workerLevel,0);
            for(int i=0;i<materials.size();i++){
                var tool=new ItemStack(materials.get(i));
                f.s.setItem(27,tool);
                f.l.setBlockAndUpdate(target,Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE,7));
                int before=count(f,Items.WHEAT);
                step(f,4);
                int harvested=count(f,Items.WHEAT)-before;
                check(harvested>=1 && (i==3 ? harvested<=3 || harvested==4 || harvested==6 : harvested<=maximum[i]),
                    "Unexpected harvest for "+tool+" at level "+workerLevel+": "+harvested);
                check(f.l.getBlockState(target).getValue(CropBlock.AGE)==0,"Wheat was not replanted");
                check(tool.getDamageValue()>0 || br.com.kraftcity.persistence.ItemMetadata.copy(tool).getIntOr("KraftCityWearQuarters", 0)>0,
                    "Tool did not incur wear: "+tool);
            }
        }
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/kraftcity_material_equipment")
    public static void material_yields_are_uniform_and_gold_is_a_single_ten_percent_roll(GameTestHelper h) {
        int[] maxima={1,1,2,3,4,5,7};
        var random=net.minecraft.util.RandomSource.create(6192);
        var materials=hoeMaterials();
        int trials=20000;
        for(int i=0;i<materials.size();i++){
            var tool=new ItemStack(materials.get(i));
            int[] counts=new int[maxima[i]+1];
            int doubles=0;
            for(int attempt=0;attempt<trials;attempt++){
                int unit=ProfessionalToolOutput.cropYield(tool,random);
                check(unit>=1&&unit<=maxima[i],"Yield outside range: "+tool);
                counts[unit]++;
                int multiplier=ProfessionalToolOutput.goldMultiplier(tool,random);
                check(multiplier==1||multiplier==2,"More than one bonus on the operation");
                if(multiplier==2)doubles++;
            }
            int expected=trials/maxima[i];
            for(int n=1;n<counts.length;n++)
                check(Math.abs(counts[n]-expected)<trials/50,"Yield is not uniform: "+tool+" "+Arrays.toString(counts));
            check(i==3 ? doubles>=1800&&doubles<=2200 : doubles==0,"Gold bonus distribution: "+tool+" "+doubles);
        }
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void custom_tool_recipes_tiers_and_variants_are_registered(GameTestHelper h){
        check(IndustrialTools.tier(new ItemStack(IndustrialTools.HOE.get()))==3,"emerald tier");
        for(String id:List.of("emerald_hoe","emerald_axe","emerald_sword","iron_fishing_rod","gold_fishing_rod","emerald_fishing_rod","diamond_fishing_rod","netherite_fishing_rod","stone_fishing_rod"))
            check(h.getLevel().getServer().getRecipeManager().byKey(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE, net.minecraft.resources.Identifier.fromNamespaceAndPath("residenciasaldeoes",id))).isPresent(),"missing recipe "+id);
        check(Items.SHEARS.getDefaultInstance().getMaxDamage()==238&&Items.FISHING_ROD.getDefaultInstance().getMaxDamage()==64,"vanilla overwritten");h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void seven_materials_and_stone_stack_data(GameTestHelper h){
        var rows=IndustrialTools.matrix();
        var unique=new HashSet<Item>();
        for(var row:rows){
            check(row.size()==(row==rows.get(3)?1:7),"Incomplete material coverage");
            check(row.stream().allMatch(unique::add),"Duplicate item in tool matrix");
        }
        check(rows.size()==5&&unique.size()==29&&rows.get(3).equals(List.of(Items.SHEARS))
            &&rows.get(4).get(0)==Items.FISHING_ROD,"Missing tool or changed vanilla identity");
        var rod=new ItemStack(rows.get(4).get(1));
        for(var tool:List.of(rod)){
            check(tool.getMaxDamage()==Items.STONE_AXE.getDefaultInstance().getMaxDamage()&&tool.isValidRepairItem(new ItemStack(Items.COBBLESTONE)),
                "Stone durability or repair material");
            tool.setDamageValue(10);
            br.com.kraftcity.persistence.ItemMetadata.update(tool, data -> data.putString("GameTest", "stone"));
            check(ItemStack.matches(tool,br.com.kraftcity.persistence.ItemStackNbt.read(br.com.kraftcity.persistence.ItemStackNbt.write(tool))),"Stone tool lost NBT");
        }
        var player=WorkerActor.get(h.getLevel(),new GameProfile(UUID.randomUUID(),"StoneToolCrafting"));
        var menu=new net.minecraft.world.inventory.CraftingMenu(0,player.getInventory());
        var grid=new net.minecraft.world.inventory.TransientCraftingContainer(menu,3,3);
        grid.setItem(1,new ItemStack(Items.COBBLESTONE));
        grid.setItem(3,new ItemStack(Items.COBBLESTONE));
        check(h.getLevel().getServer().getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING,
            grid.asCraftInput(), h.getLevel()).isEmpty(), "Stone shears can still be crafted");
        grid.clearContent();
        for(int index:new int[]{2,4,6})grid.setItem(index,new ItemStack(Items.COBBLESTONE));
        for(int index:new int[]{5,8})grid.setItem(index,new ItemStack(Items.STRING));
        checkStoneRecipe(h,grid,"stone_fishing_rod",rod.getItem());
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=40, environment="residenciasaldeoes:batch/kc129_shears_migration")
    public static void legacy_shears_preserve_enchantments_wear_and_inventory_slots(GameTestHelper h) {
        var f = fixture(h, Profession.SHEPHERD);
        var ops = f.l.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
        var template = new ItemStack(Items.SHEARS);
        template.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Tesoura original"));
        template.enchant(ForgeFixtures.enchantment(f.l, net.minecraft.world.item.enchantment.Enchantments.UNBREAKING), 2);
        String[] removed = {"wood", "stone", "gold", "emerald", "diamond", "netherite"};
        int[] durabilities = {59, 131, 131, 1024, 1561, 2031};
        for (int i = 0; i < removed.length; i++) {
            String id = "residenciasaldeoes:" + removed[i] + "_shears";
            var oldId = net.minecraft.resources.Identifier.parse(id);
            check(!net.minecraft.core.registries.BuiltInRegistries.ITEM.keySet().contains(oldId), "A removed item is still registered: " + id);
            var oldSave = br.com.kraftcity.persistence.ItemStackNbt.write(ops, template);
            oldSave.putString("id", id);
            oldSave.getCompoundOrEmpty("components").putInt("minecraft:damage", durabilities[i] / 2);
            var migrated = ItemStack.OPTIONAL_CODEC.parse(ops, oldSave).getOrThrow();
            check(migrated.is(Items.SHEARS) && migrated.getMaxDamage() == 238 && migrated.getDamageValue() >= 116
                && migrated.getDamageValue() <= 119 && migrated.getHoverName().getString().equals("Tesoura original")
                && net.minecraft.world.item.enchantment.EnchantmentHelper.getItemEnchantmentLevel(
                    ForgeFixtures.enchantment(f.l, net.minecraft.world.item.enchantment.Enchantments.UNBREAKING), migrated) == 2,
                "Legacy stack lost its wear, enchantment or name: " + id + " -> " + migrated.getDamageValue());
            f.s.setItem(i, migrated);
        }
        var restored = EmploymentData.load(EmploymentData.get(f.l).save(new CompoundTag())).station(f.s.id);
        for (int i = 0; i < removed.length; i++) {
            var retained = restored.getItem(i);
            check(ItemStack.matches(f.s.getItem(i), retained), "Resaving changed stack in slot " + i);
            check(br.com.kraftcity.persistence.ItemStackNbt.write(ops, retained).getStringOr("id", "").equals("minecraft:shears"),
                "A converted stack was saved with its old id");
        }
        h.succeed();
    }

    private static void checkStoneRecipe(GameTestHelper h,net.minecraft.world.inventory.CraftingContainer grid,String id,Item item){
        var recipe=h.getLevel().getServer().getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING,grid.asCraftInput(),h.getLevel()).orElseThrow();
        check(recipe.id().identifier().equals(net.minecraft.resources.Identifier.fromNamespaceAndPath("residenciasaldeoes",id))
            &&recipe.value().assemble(grid.asCraftInput(),h.getLevel().registryAccess()).is(item),"Stone recipe did not craft "+id);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void shepherd_works_with_vanilla_shears(GameTestHelper h){
        var shears=new ItemStack(Items.SHEARS);
        var shepherd=fixture(h,Profession.SHEPHERD);
        shepherd.s.setItem(27,shears);
        var sheep=animal(shepherd,net.minecraft.world.entity.EntityType.SHEEP,false);
        step(shepherd,1);
        check(sheep.isSheared()&&sheep.isAlive()&&shears.getDamageValue()>0,"Vanilla shears failed professional work");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=600,environment="residenciasaldeoes:batch/apiary_bound_wood_supply")
    public static void apiary_walks_to_bound_lumberjack_and_crafts_from_one_log(GameTestHelper h){
        var f=fixture(h,Profession.BEEKEEPER);
        for(var cell:BlockPos.betweenClosed(f.p.offset(-3,0,-2),f.p.offset(3,0,13)))
            if(!cell.equals(f.p))f.l.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
        var post=f.p.south(11);
        f.l.setBlockAndUpdate(post,WorkModule.PROFESSIONAL.get(Profession.LUMBERJACK).get().defaultBlockState());
        var lumberjack=((WorkBlockEntity)f.l.getBlockEntity(post)).station();
        var barrelPos=post.north().above();
        f.l.setBlockAndUpdate(barrelPos,Blocks.BARREL.defaultBlockState());
        var barrel=(BarrelBlockEntity)f.l.getBlockEntity(barrelPos);
        var id=UUID.randomUUID();
        br.com.kraftcity.persistence.KraftBlockMetadata.get(barrel).store("KraftCityDiscardIdentity", net.minecraft.core.UUIDUtil.CODEC, id);
        lumberjack.industry.store("discard_binding_id", net.minecraft.core.UUIDUtil.CODEC,id);
        lumberjack.industry.putLong("discard_binding_pos",barrelPos.asLong());
        barrel.setItem(0,new ItemStack(Items.SPRUCE_LOG,2));
        barrel.setItem(1,new ItemStack(Items.COAL));
        f.s.setItem(0,new ItemStack(Items.HONEYCOMB,6));
        f.v.setPos(Vec3.atBottomCenterOf(f.p.south().above()));
        f.v.setNoAi(false);
        step(f,1);
        check(barrel.countItem(Items.SPRUCE_LOG)==2,"apiary extracted wood remotely");
        h.startSequence().thenWaitUntil(()->{
            check(barrel.countItem(Items.SPRUCE_LOG)==1,"apiary did not take one log");
            check(f.v.distanceToSqr(Vec3.atCenterOf(barrelPos))<=9,"apiary too far from the supplier");
        }).thenWaitUntil(()->{
            check(count(f,Items.BEEHIVE)==1,"apiary did not complete its hive");
            check(count(f,Items.SPRUCE_PLANKS)==1&&count(f,Items.HONEYCOMB)==0
                &&barrel.countItem(Items.SPRUCE_LOG)==1&&barrel.countItem(Items.COAL)==1,
                "incorrect ingredients, wood species or quantity");
            check(IndustrialWork.area(f.l,f.s).expandTowards(0,-1,0).contains(f.v.position()),
                "apiary completed its hive without returning");
        }).thenExecute(()->f.v.setNoAi(true)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=280,environment="residenciasaldeoes:batch/shepherd_bound_supply")
    public static void shepherd_walks_to_bound_farmer_supply_without_remote_transfer(GameTestHelper h){
        var f=fixture(h,Profession.SHEPHERD);
        for(var pos:BlockPos.betweenClosed(f.p.offset(-3,0,-2),f.p.offset(3,0,12))){
            if(!pos.equals(f.p))f.l.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
        }
        var farmer=f.p.south(10);
        f.l.setBlockAndUpdate(farmer,WorkModule.PROFESSIONAL.get(Profession.FARMER).get().defaultBlockState());
        var source=((WorkBlockEntity)f.l.getBlockEntity(farmer)).station();
        var barrel=farmer.north().above();
        f.l.setBlockAndUpdate(barrel,Blocks.BARREL.defaultBlockState());
        var chest=(BarrelBlockEntity)f.l.getBlockEntity(barrel);
        UUID id=UUID.randomUUID();
        br.com.kraftcity.persistence.KraftBlockMetadata.get(chest).store("KraftCityDiscardIdentity", net.minecraft.core.UUIDUtil.CODEC, id);
        source.industry.store("discard_binding_id", net.minecraft.core.UUIDUtil.CODEC,id);
        source.industry.putLong("discard_binding_pos",barrel.asLong());
        chest.setItem(0,new ItemStack(Items.WHEAT,20));
        chest.setItem(1,new ItemStack(Items.CARROT,20));
        var first=animal(f,net.minecraft.world.entity.EntityType.SHEEP,false);
        var second=animal(f,net.minecraft.world.entity.EntityType.SHEEP,false);
        second.setPos(first.position().add(1,0,0));
        f.v.setPos(Vec3.atBottomCenterOf(f.p.south().above()));
        f.v.setNoAi(false);
        step(f,1);
        check(chest.getItem(0).getCount()==20,"dawn teleported wheat");
        h.succeedWhen(()->check(chest.getItem(0).getCount()==18&&chest.getItem(1).getCount()==20
            &&f.v.distanceToSqr(Vec3.atCenterOf(barrel))<=9,"physical wheat supply not received"));
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1050,environment="residenciasaldeoes:batch/industry_supply_limit_walk")
    public static void shepherd_walks_to_supply_at_100_and_leaves_a_chest_at_101_intact(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(12288,0,-12288));
        area.whenReady(h,()->{
            var f=fixture(h,Profession.SHEPHERD,66,area.offset,post->{});
            var tickets=new HashSet<ChunkPos>();
            for(int x=8;x<=120;x+=16)keepCollectorTestChunk(f,f.p.east(x),tickets);
            for(var floor:BlockPos.betweenClosed(f.p.offset(-2,-1,-2),f.p.offset(104,-1,2)))
                f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
            for(var platform:BlockPos.betweenClosed(f.p.offset(-2,0,-2),f.p.offset(3,0,2)))
                if(!platform.equals(f.p))f.l.setBlockAndUpdate(platform,Blocks.STONE.defaultBlockState());
            var accepted=f.p.east(100);
            var rejected=f.p.east(101);
            var nearby=accepted.south(2);
            var distant=rejected.north(2);
            for(var post:List.of(nearby,distant))
                f.l.setBlockAndUpdate(post,WorkModule.PROFESSIONAL.get(Profession.FARMER).get().defaultBlockState());
            var origin=bindOverlapBarrel(f.l,((WorkBlockEntity)f.l.getBlockEntity(nearby)).station(),accepted);
            var outside=bindOverlapBarrel(f.l,((WorkBlockEntity)f.l.getBlockEntity(distant)).station(),rejected);
            origin.setItem(0,new ItemStack(Items.WHEAT,2));
            origin.setItem(1,new ItemStack(Items.CARROT));
            outside.setItem(0,new ItemStack(Items.WHEAT,8));
            var first=animal(f,net.minecraft.world.entity.EntityType.SHEEP,false);
            var second=animal(f,net.minecraft.world.entity.EntityType.SHEEP,false);
            second.setPos(first.position().add(1,0,0));
            var start=Vec3.atBottomCenterOf(f.p.east(2).above());
            f.v.setPos(start);
            f.v.setNoAi(false);
            h.startSequence().thenIdle(15).thenExecute(()->check(origin.countItem(Items.WHEAT)==2,"Remote delivery"))
                .thenWaitUntil(()->{
                    check(origin.countItem(Items.WHEAT)==0,"Waiting for the shepherd at "+f.v.position()+" targeting "+f.v.getNavigation().getTargetPos());
                    check(f.v.distanceToSqr(Vec3.atCenterOf(accepted))<=9&&f.v.distanceToSqr(start)>75*75,
                        "The shepherd did not walk to the supplier");
                    check(outside.countItem(Items.WHEAT)==8&&origin.countItem(Items.CARROT)==1
                        &&count(f,Items.WHEAT)==2,"Wrong source or contents changed");
                }).thenExecute(()->{
                    f.v.setNoAi(true);
                    for(var chunk:tickets)f.l.setChunkForced(chunk.x,chunk.z,false);
                    area.release();
                }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=270,environment="residenciasaldeoes:batch/industry_shepherd_night_delivery")
    public static void night_stops_production_deposits_once_and_keeps_home(GameTestHelper h){
        var f=fixture(h,Profession.SHEPHERD,32,post->{});
        buildWalkableFloor(f,ResidenceData.get(f.l).owner(f.v.getUUID()).pos);
        f.s.setItem(27,new ItemStack(Items.SHEARS));
        var sheep=animal(f,net.minecraft.world.entity.EntityType.SHEEP,false);
        var pos=f.p.west(5).above();
        f.l.setBlockAndUpdate(pos,Blocks.BARREL.defaultBlockState());
        var barrel=(BarrelBlockEntity)f.l.getBlockEntity(pos);
        var identity=UUID.randomUUID();
        br.com.kraftcity.persistence.KraftBlockMetadata.get(barrel).store("KraftCityDiscardIdentity", net.minecraft.core.UUIDUtil.CODEC, identity);
        f.s.industry.putLong("discard_binding_pos",pos.asLong());
        f.s.industry.store("discard_binding_id", net.minecraft.core.UUIDUtil.CODEC,identity);
        f.s.setItem(0,new ItemStack(br.com.kraftcity.test.ForgeFixtures.wool(net.minecraft.world.item.DyeColor.WHITE).asItem(),9));
        f.v.setPos(Vec3.atBottomCenterOf(f.p.east(2).above()));
        f.v.setNoAi(false);
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 12000);
        step(f,1);
        check(!sheep.isSheared()&&count(f,br.com.kraftcity.test.ForgeFixtures.wool(net.minecraft.world.item.DyeColor.WHITE).asItem())==9,"night produced wool or deposited remotely");
        h.startSequence().thenWaitUntil(()->{
            check(barrel.countItem(br.com.kraftcity.test.ForgeFixtures.wool(net.minecraft.world.item.DyeColor.WHITE).asItem())==9&&f.v.distanceToSqr(Vec3.atCenterOf(pos))<=2.73,
                "waiting for physical night delivery, barrel="+barrel.countItem(br.com.kraftcity.test.ForgeFixtures.wool(net.minecraft.world.item.DyeColor.WHITE).asItem())+" worker="+f.v.position()+" closing="+f.s.industry);
        }).thenIdle(20).thenExecute(()->{
            check(!sheep.isSheared()&&count(f,br.com.kraftcity.test.ForgeFixtures.wool(net.minecraft.world.item.DyeColor.WHITE).asItem())==0&&barrel.countItem(br.com.kraftcity.test.ForgeFixtures.wool(net.minecraft.world.item.DyeColor.WHITE).asItem())==9,
                "night production or repeated deposit");
            check(ResidenceData.get(f.l).owner(f.v.getUUID())!=null&&f.s.worker.equals(f.v.getUUID()),"night lost home/job");
            f.v.setNoAi(true);
            br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 1000);
        }).thenSucceed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=90,environment="residenciasaldeoes:batch/trainer_care")
    public static void trainer_care_keeps_bones_at_or_above_half_and_heals_below(GameTestHelper h){
        var f=fixture(h,Profession.WOLF_TRAINER);
        var wolf=animal(f,net.minecraft.world.entity.EntityType.WOLF,false);
        var second=animal(f,net.minecraft.world.entity.EntityType.WOLF,false);
        for(var cared:List.of(wolf,second)){
            cared.setTame(true, true);
            cared.setOrderedToSit(true);
            cared.setHealth(cared.getMaxHealth());
            cared.getPersistentData().store("KraftCityCaretaker", net.minecraft.core.UUIDUtil.CODEC,f.v.getUUID());
        }
        f.s.setItem(28,new ItemStack(Items.BONE,3));
        for(int delay=1;delay<=45;delay+=4)h.runAfterDelay(delay,()->step(f,1));
        h.startSequence().thenIdle(48).thenExecute(()->{
            check(f.s.getItem(28).getCount()==3,"two healthy sitting wolves depleted the bones");
            for(float ratio:new float[]{.8F,.5F}){
                wolf.setHealth(wolf.getMaxHealth()*ratio);
                step(f,1);
                check(f.s.getItem(28).getCount()==3,"a wolf at or above half health used a bone");
            }
            float before=wolf.getMaxHealth()*.49F;
            wolf.setHealth(before);
            step(f,1);
            check(wolf.getHealth()>before&&wolf.isOrderedToSit()&&f.s.getItem(28).getCount()==2,"legitimate seated healing");
            check(WorkforceData.get(f.l).progress(f.v.getUUID(),Profession.WOLF_TRAINER.id()).xp()==1,"care progression");
            step(f,5);
            check(f.s.getItem(28).getCount()==2,"care cooldown bypass");
        }).thenSucceed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void two_posts_cannot_shear_or_harvest_same_target_twice(GameTestHelper h){
        var f=fixture(h,Profession.SHEPHERD);f.s.setItem(27,new ItemStack(Items.SHEARS));var sheep=animal(f,net.minecraft.world.entity.EntityType.SHEEP,false);step(f,1);int n=count(f,br.com.kraftcity.test.ForgeFixtures.wool(net.minecraft.world.item.DyeColor.WHITE).asItem());
        var pos=f.p.east(2);f.l.setBlock(pos,WorkModule.INDUSTRIAL.get().defaultBlockState(),3);
        var second=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);second.setAge(0);second.setNoAi(true);second.setPos(pos.getX()+.5,pos.getY(),pos.getZ()+.5);f.l.addFreshEntity(second);
        check(ResidenceData.get(f.l).link(f.l,ResidenceData.get(f.l).owner(f.v.getUUID()).pos,second).equals("ok"),"second home");
        var post=((WorkBlockEntity)f.l.getBlockEntity(pos)).station();post.setItem(31,new ItemStack(Items.EMERALD,10));
        var player=WorkerActor.get(f.l,new GameProfile(UUID.randomUUID(),"SecondJob"));player.setPos(pos.getX()+.5,pos.getY(),pos.getZ()+.5);
        check(Employment.hire(player,post,second.getUUID(),Profession.SHEPHERD).equals("ok"),"second job");post.setItem(27,new ItemStack(Items.SHEARS));IndustrialWork.tick(f.l,post);
        int extra=0;for(int i=0;i<27;i++)if(post.getItem(i).is(br.com.kraftcity.test.ForgeFixtures.wool(net.minecraft.world.item.DyeColor.WHITE).asItem()))extra+=post.getItem(i).getCount();
        check(n>0&&count(f,br.com.kraftcity.test.ForgeFixtures.wool(net.minecraft.world.item.DyeColor.WHITE).asItem())==n&&extra==0,"duplicate shared target action");h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=270,environment="residenciasaldeoes:batch/breeder_milk")
    public static void milk_exchange_reuses_freed_slot_and_respects_cooldown(GameTestHelper h){
        var f=animalPen(h,Profession.BREEDER);
        configure(f,HerdQuotas.Species.COW,1);
        var cow=penAnimal(f,net.minecraft.world.entity.EntityType.COW,f.p.south(2));
        cow.setNoAi(true);
        for(int slot=0;slot<EmploymentData.COMMON;slot++)f.s.setItem(slot,new ItemStack(Items.STONE,64));
        f.s.setItem(0,new ItemStack(Items.BUCKET));
        h.startSequence().thenWaitUntil(()->check(count(f,Items.MILK_BUCKET)==1&&count(f,Items.BUCKET)==0,"full-inventory bucket exchange"))
                .thenExecute(()->f.s.setItem(1,new ItemStack(Items.BUCKET))).thenIdle(45)
                .thenExecute(()->check(count(f,Items.MILK_BUCKET)==1&&count(f,Items.BUCKET)==1,"milk cooldown bypass")).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=420,environment="residenciasaldeoes:batch/breeder_chickens")
    public static void breeder_walks_for_eggs_and_breeds_chickens_without_slaughter(GameTestHelper h){
        var isolated=new IsolatedGameTestArea(h,new BlockPos(606720,0,155648));
        var post=h.absolutePos(new BlockPos(8,6,8)).offset(isolated.offset);
        isolated.include(post.offset(-6,0,-6),post.offset(6,2,6));
        isolated.whenReady(h,()->exerciseBreederEggs(h,isolated));
    }

    private static void exerciseBreederEggs(GameTestHelper h,IsolatedGameTestArea isolated){
        // Other GameTest structures can reset adjacent entities during their setup.
        var f=animalPen(fixture(h,Profession.BREEDER,4,isolated.offset,pos->{}));
        level(f,2,25);
        check(IndustrialRules.selectSize(f.l,f.s,9),"Breeder room for two parents and one child");
        configure(f,HerdQuotas.Species.CHICKEN,3);
        var first=penAnimal(f,net.minecraft.world.entity.EntityType.CHICKEN,f.p.south(2));
        var second=penAnimal(f,net.minecraft.world.entity.EntityType.CHICKEN,f.p.south(2).east());
        first.setPersistenceRequired();
        second.setPersistenceRequired();
        first.eggTime=10_000;
        second.eggTime=10_000;
        f.s.setItem(29,new ItemStack(Items.WHEAT_SEEDS,2));
        f.s.setItem(27,new ItemStack(Items.IRON_AXE));
        var eggCell=f.p.west(2).south(2).above();
        var start=Vec3.atBottomCenterOf(f.p.east(2).above());
        var laid=new ItemEntity[1];
        h.startSequence().thenWaitUntil(()->{
            check(f.l.getEntitiesOfClass(Chicken.class,IndustrialWork.area(f.l,f.s),Chicken::isBaby).size()==1,
                "The pair was not bred at the adult capacity");
            check(f.s.getItem(29).isEmpty(),"Breeding did not debit two seeds");
        }).thenExecute(()->{
            // Separate the real egg-laying event from random mating movement and fence corners.
            first.setNoAi(true);
            first.setPos(Vec3.atBottomCenterOf(eggCell));
            first.setDeltaMovement(Vec3.ZERO);
            f.v.getNavigation().stop();
            f.v.setPos(start);
            f.v.setDeltaMovement(Vec3.ZERO);
            first.eggTime=6;
        }).thenWaitUntil(()->{
            laid[0]=f.l.getEntitiesOfClass(ItemEntity.class,AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(eggCell)).inflate(1),
                item->item.getItem().is(Items.EGG)&&item.getPersistentData().read(FarmerLogistics.HARVEST_STATION, net.minecraft.core.UUIDUtil.CODEC).isPresent()
                    &&item.getPersistentData().read(FarmerLogistics.HARVEST_STATION, net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(f.s.id)).stream().findFirst().orElse(null);
            check(laid[0]!=null,"The managed chicken did not lay a tagged egg in the pen");
        }).thenWaitUntil(()->check(count(f,Items.EGG)==1&&!laid[0].isAlive()&&f.v.distanceToSqr(start)>4,
            "The breeder did not physically take the laid egg from "+eggCell+" at "+f.v.position()))
            .thenExecute(()->{
                check(first.isAlive()&&second.isAlive()&&count(f,Items.CHICKEN)==0,"The breeder slaughtered a chicken");
                f.v.discard();
                first.discard();
                second.discard();
                isolated.release();
            }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=780,environment="residenciasaldeoes:batch/breeder_replacements")
    public static void escaped_cow_and_chicken_release_their_places_for_live_replacements(GameTestHelper h){
        var isolated=new IsolatedGameTestArea(h,new BlockPos(267264,0,196608));
        var expectedPost=h.absolutePos(new BlockPos(8,26,8)).offset(isolated.offset);
        isolated.include(expectedPost.offset(-6,0,-6),expectedPost.offset(6,0,9));
        isolated.whenReady(h,()->{
            var f=fixture(h,Profession.BREEDER,24,isolated.offset,post->{});
            var home=ResidenceData.get(f.l).owner(f.v.getUUID()).pos;
            for(var cell:BlockPos.betweenClosed(f.p.offset(-6,0,-6),f.p.offset(6,0,9))){
                if(!cell.equals(f.p)&&!cell.equals(home))f.l.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
                // Keep escaped livestock on the elevated test yard while they move with native AI.
                if(Math.abs(cell.getX()-f.p.getX())==6||cell.getZ()==f.p.getZ()-6||cell.getZ()==f.p.getZ()+9){
                    f.l.setBlockAndUpdate(cell.above(),Blocks.STONE.defaultBlockState());
                    f.l.setBlockAndUpdate(cell.above(2),Blocks.STONE.defaultBlockState());
                }
            }
            for(var cell:BlockPos.betweenClosed(f.p.offset(-3,1,-3),f.p.offset(3,1,3)))
                if(Math.abs(cell.getX()-f.p.getX())==3||Math.abs(cell.getZ()-f.p.getZ())==3)
                    f.l.setBlockAndUpdate(cell,Blocks.OAK_FENCE.defaultBlockState());
            var gate=f.p.south(3).above();
            var gateState=Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING,Direction.SOUTH);
            f.l.setBlockAndUpdate(gate,gateState);
            configure(f,HerdQuotas.Species.COW,1);
            configure(f,HerdQuotas.Species.CHICKEN,1);
            var oldCow=penAnimal(f,net.minecraft.world.entity.EntityType.COW,f.p.south(2));
            var oldHen=penAnimal(f,net.minecraft.world.entity.EntityType.CHICKEN,f.p.south(1).east());
            oldCow.setNoAi(true);
            oldHen.setNoAi(true);
            f.v.setPos(Vec3.atBottomCenterOf(f.p.east().above()));
            f.v.setNoAi(false);
            var area=IndustrialWork.area(f.l,f.s);
            h.startSequence().thenWaitUntil(()->check(linkedHerd(f,oldCow)&&linkedHerd(f,oldHen),"Original pair not admitted"))
                .thenExecute(()->{
                    check(h.getTick()<=210,"Initial admission exceeded the pen's three-second observation and walk");
                    f.v.setNoAi(true);
                    f.l.setBlockAndUpdate(gate,gateState.setValue(FenceGateBlock.OPEN,true));
                    for(var animal:List.of(oldCow,oldHen)){
                        animal.setPos(Vec3.atBottomCenterOf(gate.north()));
                        // Model the player's open gate with ordinary collision-checked movement.
                        for(int i=0;i<10;i++)animal.move(MoverType.SELF,new Vec3(0,0,.3));
                        check(!area.contains(animal.position()),"Original animal failed to leave through the open gate");
                    }
                    f.l.setBlockAndUpdate(gate,gateState);
                    oldCow.setNoAi(false);
                    oldHen.setNoAi(false);
                    f.v.setNoAi(false);
                }).thenWaitUntil(()->check(area.contains(oldCow.position())&&area.contains(oldHen.position()),
                    "The breeder did not retrieve both escaped animals: "+oldCow.position()+" / "+oldHen.position()))
                .thenWaitUntil(()->check(!f.l.getBlockState(gate).getValue(FenceGateBlock.OPEN),
                    "Recovery left the gate open: worker="+f.v.position()+" cow="+oldCow.position()+" hen="+oldHen.position()
                    +" route="+f.v.getNavigation().getTargetPos()
                    +" leased="+br.com.kraftcity.employment.WorkerGates.leasedBy(f.l,gate,f.v.getUUID())))
                .thenExecute(()->{
                    check(h.getTick()<=600,"The two separate gate crossings did not finish within the recovery window");
                    var recoveredGate=f.l.getBlockState(gate);
                    // Vanilla can face the opener when the gate swings. Verify that
                    // later work preserves the actual gate that closed after recovery.
                    check(recoveredGate.is(Blocks.OAK_FENCE_GATE)
                        &&recoveredGate.getValue(FenceGateBlock.FACING).getAxis()==Direction.Axis.Z
                        &&!recoveredGate.getValue(FenceGateBlock.POWERED),"Recovery changed the manual pen entrance");
                    oldCow.hurtServer((net.minecraft.server.level.ServerLevel) oldCow.level(), net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().overworld().damageSources().fellOutOfWorld(),100);
                    oldHen.hurtServer((net.minecraft.server.level.ServerLevel) oldHen.level(), net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().overworld().damageSources().fellOutOfWorld(),100);
                    check(br.com.kraftcity.industry.ButcherWork.recordedAnimalCount(f.s)==0,"Death left a ghost quota");
                    var newCow=penAnimal(f,net.minecraft.world.entity.EntityType.COW,f.p.east().north());
                    var newHen=penAnimal(f,net.minecraft.world.entity.EntityType.CHICKEN,f.p.east().south());
                    newCow.setNoAi(true);
                    newHen.setNoAi(true);
                    long replacementStarted=f.l.getGameTime();
                    h.startSequence().thenWaitUntil(()->check(linkedHerd(f,newCow)&&linkedHerd(f,newHen),
                        "Replacements were not admitted within "+(f.l.getGameTime()-replacementStarted)+" ticks: worker="+f.v.position()+" path="+
                        f.v.getNavigation().getTargetPos()+" cow="+newCow.position()+newCow.getPersistentData()+
                        " hen="+newHen.position()+newHen.getPersistentData()+" visible="+f.v.hasLineOfSight(newHen)+
                        " ground="+f.v.onGround()+" nav="+!f.v.getNavigation().isDone()+" owned="+IndustrialWork.ownsNavigation(f.v)+
                        " items="+f.l.getEntitiesOfClass(ItemEntity.class,area.inflate(2)).stream().map(item->item.getItem().toString()).toList()+
                        " worker_data="+f.v.getPersistentData()+" station="+f.s.industry))
                        .thenExecute(()->{
                            long elapsed=f.l.getGameTime()-replacementStarted;
                            check(elapsed<=170,"Replacement admission exceeded observation and approach time: "+elapsed
                                +" ticks, worker="+f.v.position()+", cow="+newCow.position()+", hen="+newHen.position());
                            var loaded=EmploymentData.load(EmploymentData.get(f.l).save(new CompoundTag())).station(f.s.id);
                            check(br.com.kraftcity.industry.ButcherWork.recordedAnimalCount(loaded)==2,
                                "Replacement herd did not persist in the station");
                            check(area.contains(newCow.position())&&area.contains(newHen.position()),
                                "A replacement escaped: "+newCow.position()+" / "+newHen.position());
                        }).thenWaitUntil(()->{
                            var state=f.l.getBlockState(gate);
                            // The breeder can still be crossing when the second replacement links.
                            check(state.is(recoveredGate.getBlock())
                                    &&state.getValue(FenceGateBlock.FACING).getAxis()==recoveredGate.getValue(FenceGateBlock.FACING).getAxis()
                                    &&state.setValue(FenceGateBlock.FACING,recoveredGate.getValue(FenceGateBlock.FACING)).equals(recoveredGate),
                                "Manual gate did not settle after replacements: "+state+" worker="+f.v.position()
                                +" route="+f.v.getNavigation().getTargetPos()
                                +" leased="+br.com.kraftcity.employment.WorkerGates.leasedBy(f.l,gate,f.v.getUUID()));
                        }).thenExecute(()->{
                            newCow.discard();newHen.discard();f.v.discard();isolated.release();
                        }).thenSucceed();
                });
        });
    }

    private static boolean linkedHerd(F fixture,Animal animal){
        var data=animal.getPersistentData();
        return data.read("KCIndustryStation", net.minecraft.core.UUIDUtil.CODEC).isPresent()&&fixture.s.id.equals(data.read("KCIndustryStation", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())
            &&data.read("KCHerdWorker", net.minecraft.core.UUIDUtil.CODEC).isPresent()&&fixture.v.getUUID().equals(data.read("KCHerdWorker", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=340,environment="residenciasaldeoes:batch/breeder_interrupted_gate")
    public static void breeder_gate_closes_after_interruption_and_a_denied_interaction(GameTestHelper h){
        var isolated=new IsolatedGameTestArea(h,new BlockPos(268800,0,196608));
        isolated.whenReady(h,()->{
            var f=fixture(h,Profession.BREEDER,24,isolated.offset,post->{});
            for(var cell:BlockPos.betweenClosed(f.p.offset(-4,0,-4),f.p.offset(4,0,6)))
                if(!cell.equals(f.p))f.l.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
            for(int x:new int[]{-2,-1,1,2})f.l.setBlockAndUpdate(f.p.offset(x,1,3),Blocks.OAK_FENCE.defaultBlockState());
            var gate=f.p.south(3).above();
            f.l.setBlockAndUpdate(gate,Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING,Direction.SOUTH));
            f.v.setPos(Vec3.atBottomCenterOf(gate.north().east()));
            f.v.setNoAi(false);
            check(br.com.kraftcity.employment.WorkerGates.openFenceGate(f.l,f.v,gate),"Worker failed to open the gate");
            for(var animal:List.of(penAnimal(f,net.minecraft.world.entity.EntityType.COW,gate.north().below()),
                                   penAnimal(f,net.minecraft.world.entity.EntityType.CHICKEN,gate.north().below()))){
                for(int i=0;i<10;i++)animal.move(MoverType.SELF,new Vec3(0,0,.24));
                check(animal.getZ()<gate.getZ()+.5,"Livestock left through a gate opened by the worker");
                animal.discard();
            }
            var denied=new java.util.concurrent.atomic.AtomicBoolean();
            var denyOnce = br.com.kraftcity.test.ForgeFixtures.veto(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock.class, event ->
                event.getLevel() == f.l && event.getPos().equals(gate) && denied.compareAndSet(false, true));
            h.runAfterDelay(280, () -> net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(denyOnce));
            f.v.setNoAi(true);
            h.startSequence().thenWaitUntil(()->check(denied.get(),"Gate closure was never attempted after interruption"))
                .thenExecute(()->check(f.l.getBlockState(gate).getValue(FenceGateBlock.OPEN),"The closure bypassed protection"))
                .thenWaitUntil(()->check(!f.l.getBlockState(gate).getValue(FenceGateBlock.OPEN),"The interrupted gate never closed on retry"))
                .thenExecute(()->{
                    net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(denyOnce);
                    f.v.discard();isolated.release();
                }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=370,environment="residenciasaldeoes:batch/wolf_patrol_gate")
    public static void blacklisted_cow_is_reached_through_the_closed_trainer_gate(GameTestHelper h){
        var isolated=new IsolatedGameTestArea(h,new BlockPos(269312,0,196608));
        isolated.whenReady(h,()->{
            var f=fixture(h,Profession.WOLF_TRAINER,24,isolated.offset,post->{});
            var home=ResidenceData.get(f.l).owner(f.v.getUUID()).pos;
            for(var cell:BlockPos.betweenClosed(f.p.offset(-6,0,-6),f.p.offset(6,0,12)))
                if(!cell.equals(f.p)&&!cell.equals(home))f.l.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
            for(var cell:BlockPos.betweenClosed(f.p.offset(-3,1,-3),f.p.offset(3,1,3)))
                if(Math.abs(cell.getX()-f.p.getX())==3||Math.abs(cell.getZ()-f.p.getZ())==3)
                    f.l.setBlockAndUpdate(cell,Blocks.OAK_FENCE.defaultBlockState());
            var gate=f.p.south(3).above();
            f.l.setBlockAndUpdate(gate,Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING,Direction.SOUTH));
            var cow=penAnimal(f,net.minecraft.world.entity.EntityType.COW,f.p.south(8));
            cow.setNoAi(true);
            var wolf=restWolf(f,f.p.south());
            check(WolfTrainerWork.toggleEnemy(f.s,net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(net.minecraft.world.entity.EntityType.COW)),"Cow was not added to the blacklist");
            h.startSequence().thenWaitUntil(()->check(f.l.getBlockState(gate).getValue(FenceGateBlock.OPEN)
                ||wolf.getZ()>gate.getZ()+1,"The wolf did not open a route through its closed gate: "+wolf.position()))
                .thenWaitUntil(()->check(cow.getPersistentData().getCompoundOrEmpty("KraftCityWolfTerritories").contains(f.s.id.toString()),
                    "The wolf did not bark beyond the gate: "+wolf.position()))
                .thenWaitUntil(()->check(!f.l.getBlockState(gate).getValue(FenceGateBlock.OPEN),"The patrol left the gate open"))
                .thenExecute(()->{
                    check(wolf.getZ()>gate.getZ()+1&&cow.isAlive()&&cow.getHealth()==cow.getMaxHealth(),
                        "The patrol did not reach the cow unharmed");
                    wolf.discard();cow.discard();f.v.discard();isolated.release();
                }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=440,environment="residenciasaldeoes:batch/wolf_three_blacklisted_species")
    public static void wolves_expulse_cows_chickens_and_pigs_without_biting(GameTestHelper h){
        var isolated=new IsolatedGameTestArea(h,new BlockPos(268288,0,196608));
        for(int x=36;x<=68;x+=8)for(int z=-8;z<=8;z+=8)
            isolated.include(h.absolutePos(new BlockPos(8+x,24,8+z)).offset(isolated.offset));
        isolated.whenReady(h,()->{
            var f=fixture(h,Profession.WOLF_TRAINER,24,isolated.offset,post->{});
            level(f,5,0);
            for(var cell:BlockPos.betweenClosed(f.p.offset(38,0,-8),f.p.offset(65,0,8)))
                f.l.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
            var animals=List.of(penAnimal(f,net.minecraft.world.entity.EntityType.COW,f.p.offset(47,0,-4)),
                penAnimal(f,net.minecraft.world.entity.EntityType.CHICKEN,f.p.offset(47,0,0)),penAnimal(f,net.minecraft.world.entity.EntityType.PIG,f.p.offset(47,0,4)));
            var wolves=new ArrayList<Wolf>();
            for(var animal:animals){
                animal.setNoAi(true);
                check(WolfTrainerWork.toggleEnemy(f.s,net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(animal.getType())),"Blacklist failed to save a species");
            }
            for(int i=-4;i<=4;i+=2)wolves.add(restWolf(f,f.p.offset(44,0,i)));
            var center=Vec3.atCenterOf(f.p);
            h.startSequence().thenWaitUntil(()->check(animals.stream().allMatch(animal->animal.getPersistentData()
                    .getCompoundOrEmpty("KraftCityWolfTerritories").contains(f.s.id.toString())),"Not all three species were marked"))
                .thenExecute(()->animals.forEach(animal->animal.setNoAi(false)))
                .thenWaitUntil(()->check(animals.stream().allMatch(animal->animal.distanceToSqr(center)>2500),
                    "The three animals did not walk out of the boundary"))
                .thenExecute(()->{
                    for(var animal:animals){
                        check(animal.isAlive()&&animal.getHealth()==animal.getMaxHealth(),"Territorial barking injured an animal");
                        var step=center.subtract(animal.position()).multiply(1,0,1).normalize()
                            .scale(animal.position().distanceTo(center)-48);
                        animal.move(MoverType.SELF,step);
                        check(animal.distanceToSqr(center)>2500,"Territorial mark allowed an immediate return");
                        check(WolfTrainerWork.toggleEnemy(f.s,net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(animal.getType())),"Blacklist did not clear a species");
                        animal.move(MoverType.SELF,step);
                        check(animal.distanceToSqr(center)<2500,"Removed species was still blocked");
                    }
                    f.v.discard();wolves.forEach(Entity::discard);animals.forEach(Entity::discard);isolated.release();
                }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=560,environment="residenciasaldeoes:batch/orphan_wolf_reassociation")
    public static void new_trainer_recovers_old_wolves_before_a_wild_wolf(GameTestHelper h) {
        var area=new IsolatedGameTestArea(h,new BlockPos(262144,0,196608));
        area.whenReady(h,()->{
            var f=fixture(h,Profession.WOLF_TRAINER,24,area.offset,post->{});
            level(f,2,0);
            var oldId=f.v.getUUID();
            var house=ResidenceData.get(f.l).owner(oldId).pos;
            for(var pos:BlockPos.betweenClosed(f.p.offset(-8,0,-9),f.p.offset(8,0,13)))
                if(!pos.equals(f.p)&&!pos.equals(house))f.l.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
            f.l.setBlockAndUpdate(f.p,f.l.getBlockState(f.p).setValue(WorkBlock.FACING,Direction.NORTH));
            for(var edge:BlockPos.betweenClosed(f.p.offset(-3,1,-3),f.p.offset(3,1,3)))
                if(Math.abs(edge.getX()-f.p.getX())==3||Math.abs(edge.getZ()-f.p.getZ())==3)
                    f.l.setBlockAndUpdate(edge,Blocks.OAK_FENCE.defaultBlockState());
            var gate=f.p.south(3).above();
            f.l.setBlockAndUpdate(gate,Blocks.OAK_FENCE_GATE.defaultBlockState()
                .setValue(net.minecraft.world.level.block.FenceGateBlock.FACING,Direction.SOUTH));
            var pack=new ArrayList<Wolf>();
            for(int x:new int[]{-2,2}){
                var wolf=penAnimal(f,net.minecraft.world.entity.EntityType.WOLF,f.p.offset(x,0,10));
                wolf.getPersistentData().store("KraftCityCaretaker", net.minecraft.core.UUIDUtil.CODEC,oldId);
                wolf.setTame(true, true);
                // A saved 1.19.2 wolf had 20 maximum health. Native 26.4.1
                // wolves have 40, which would also trigger the healing routine.
                wolf.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(20);
                wolf.setHealth(17);
                ((br.com.residenciasaldeoes.mixin.WolfCollarAccessor) wolf).kraftcity$setCollar(DyeColor.BLUE);
                wolf.setCustomName(Component.literal("Lobo original "+x));
                WolfTrainerWork.tick(f.l,wolf);
                pack.add(wolf);
            }
            var ids=pack.stream().map(Entity::getUUID).collect(java.util.stream.Collectors.toSet());
            var wild=penAnimal(f,net.minecraft.world.entity.EntityType.WOLF,f.p.east());
            wild.setNoAi(true);
            check(pack.stream().allMatch(wolf->WolfTrainerWork.managed(f.l,wolf)),"The original wolves were never assigned");
            f.v.hurtServer((net.minecraft.server.level.ServerLevel) f.v.level(), net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().overworld().damageSources().fellOutOfWorld(),100);
            check(f.s.worker==null,"Death did not release the professional post");
            var blue=Set.of(f.p.offset(-2,1,-2),f.p.offset(2,1,-2));
            var storedWolf=new CompoundTag();
            var next=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            next.setNoAi(true);
            next.setPos(Vec3.atBottomCenterOf(f.p.north().above()));
            h.startSequence().thenWaitUntil(()->check(pack.stream().allMatch(Wolf::isInSittingPose)
                    && pack.stream().noneMatch(wolf->((br.com.kraftcity.industry.WolfSleeping)wolf).kraftcity$isResting())
                    &&pack.stream().map(Entity::blockPosition).collect(java.util.stream.Collectors.toSet()).equals(blue),
                    "Orphans did not return and sit awake in daylight: "+pack.stream()
                        .map(wolf -> wolf.position()+" / "+wolf.getNavigation().getTargetPos()).toList()
                        +" gate="+gate+" / "+f.l.getBlockState(gate)+" spots="+blue))
                .thenWaitUntil(()->check(!f.l.getBlockState(gate).getValue(net.minecraft.world.level.block.FenceGateBlock.OPEN),
                    "The pen gate remained open after the orphans crossed"))
                .thenExecute(()->br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 13500))
                .thenWaitUntil(()->check(pack.stream().allMatch(IndustryGameTests::sittingAtRest),"Orphans did not close their eyes at night"))
                .thenExecute(()->{
                    var saved=EmploymentData.load(EmploymentData.get(f.l).save(new CompoundTag())).station(f.s.id);
                    check(saved.worker==null&&saved.industry.getListOrEmpty("butcher_herd").stream()
                        .filter(tag->((CompoundTag)tag).getBooleanOr("wolf_orphan", false)).count()==2,"Orphan roster was lost on save");
                    br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 1000);
                    var unloading=pack.get(1);
                    storedWolf.merge(br.com.kraftcity.test.ForgeFixtures.saveEntity(unloading));
                    unloading.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                    check(f.l.addFreshEntity(next)&&ResidenceData.get(f.l).link(f.l,house,next).equals("ok"),"Replacement residence");
                    f.s.setItem(31,new ItemStack(Items.EMERALD,64));
                    var player=WorkerActor.get(f.l,new GameProfile(UUID.randomUUID(),"ReplacementTrainer"));
                    player.setPos(Vec3.atBottomCenterOf(f.p.south().above()));
                    check(Employment.hire(player,f.s,next.getUUID(),Profession.WOLF_TRAINER).equals("ok"),"Replacement hire");
                    next.setPos(Vec3.atBottomCenterOf(f.p.north(2).above()));
                    f.s.setItem(EmploymentData.INPUT_A,new ItemStack(Items.BONE,2));
                    IndustrialWork.tick(f.l,f.s);
                    IndustrialWork.tick(f.l,f.s);
                    check(pack.stream().filter(wolf->WolfTrainerWork.managed(f.l,wolf)).count()==1
                        &&f.s.countItem(Items.BONE)==1&&!wild.isTame(),
                        "Lv1 did not reassign one orphan: stock="+f.s.countItem(Items.BONE)
                        +" roster="+f.s.industry.getListOrEmpty("butcher_herd")
                        +" worker="+next.position()+" wolf="+pack.getFirst().position());
                    WorkforceData.get(f.l).setProgress(next.getUUID(),Profession.WOLF_TRAINER.id(),2,0);
                    IndustrialWork.tick(f.l,f.s);
                    check(f.s.countItem(Items.BONE)==1&&!wild.isTame(),
                        "The unloaded orphan lost its reserved chance to be adopted");
                }).thenIdle(2).thenExecute(()->{
                    var returned=net.minecraft.world.entity.EntityType.WOLF.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                    br.com.kraftcity.test.ForgeFixtures.loadEntity(returned, storedWolf);
                    check(f.l.addFreshEntity(returned),"Could not reload the orphan from its saved entity data");
                    pack.set(1,returned);
                    IndustrialWork.tick(f.l,f.s);
                    check(pack.stream().allMatch(wolf->WolfTrainerWork.managed(f.l,wolf)&&br.com.kraftcity.test.ForgeFixtures.ownerId(wolf)==null
                        &&wolf.getCollarColor()==DyeColor.BLUE&&wolf.getMaxHealth()==20&&wolf.getHealth()==17&&wolf.hasCustomName())
                        &&f.s.countItem(Items.BONE)==0&&!wild.isTame(),"Second adoption lost an original wolf or charged incorrectly");
                    check(pack.stream().map(Entity::getUUID).collect(java.util.stream.Collectors.toSet()).equals(ids),
                        "Adoption replaced an original UUID");
                }).thenWaitUntil(()->check(pack.stream().noneMatch(Wolf::isInSittingPose),"Rest pose survived reassociation"))
                .thenExecute(()->{pack.forEach(Entity::discard); wild.discard(); next.discard(); area.release();})
                .thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/trainer_bounds")
    public static void trainer_has_fixed_area_and_capacity_matching_each_rank(GameTestHelper h){
        var f=fixture(h,Profession.WOLF_TRAINER);
        f.s.industry.putInt("butcher_width",15);
        f.s.industry.putInt("husbandry_pending_width",13);
        for(int current=1;current<=5;current++){
            level(f,current,(current-1)*25);
            check(IndustrialRules.size(f.l,f.s)==7,"Level changed the fixed trainer area");
            check(!IndustrialRules.selectSize(f.l,f.s,9),"Trainer accepted a larger area");
            check(IndustrialWork.area(f.l,f.s).equals(new AABB(net.minecraft.world.phys.Vec3.atLowerCornerOf(f.p.offset(-3,1,-3)),net.minecraft.world.phys.Vec3.atLowerCornerOf(f.p.offset(4,6,4)))),
                "Trainer volume is not 7×7×5");
            check(IndustrialRules.husbandryCapacity(f.l,f.s)==current,"Incorrect level capacity");
        }
        var restored=EmploymentData.load(EmploymentData.get(f.l).save(new CompoundTag())).station(f.s.id);
        check(IndustrialRules.size(f.l,restored)==7&&restored.worker.equals(f.v.getUUID()),
            "Legacy width overrode the fixed area or the saved employment was lost");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/trainer_legacy_migration")
    public static void legacy_wolf_profession_retains_post_inventory_and_progress(GameTestHelper h){
        var f=fixture(h,Profession.BREEDER);
        level(f,3,50);
        f.s.setItem(28,new ItemStack(Items.BONE,6));
        var oldPosts=EmploymentData.get(f.l).save(new CompoundTag());
        oldPosts.remove("wolf_trainer_split");
        var migrated=EmploymentData.load(oldPosts).station(f.s.id);
        check(migrated.profession==Profession.WOLF_TRAINER&&migrated.worker.equals(f.v.getUUID())
            &&migrated.getItem(28).getCount()==6&&migrated.pos.equals(f.p),"Legacy post lost its owner or stock");
        var oldHistory=WorkforceData.get(f.l).save(new CompoundTag());
        oldHistory.remove("wolf_trainer_split");
        var history=WorkforceData.load(oldHistory);
        check(history.progress(f.v.getUUID(),Profession.WOLF_TRAINER.id()).xp()==50
            &&history.worker(f.v.getUUID()).orElseThrow().workstation().orElseThrow().type().equals(Profession.WOLF_TRAINER.id()),
            "Wolf profession migration lost experience or active assignment");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=120,environment="residenciasaldeoes:batch/professional_routines")
    public static void worker_chest_openers_share_a_lid_and_barrel_closes(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        var second=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        var pos=f.p.south(2).above();
        f.l.setBlockAndUpdate(pos,Blocks.CHEST.defaultBlockState());
        f.l.setBlockAndUpdate(pos.east(),Blocks.BARREL.defaultBlockState());
        f.v.setPos(Vec3.atBottomCenterOf(pos.south()));
        second.setNoAi(true);
        second.setPos(Vec3.atBottomCenterOf(pos.west()));
        f.l.addFreshEntity(second);
        br.com.kraftcity.logistics.DiscardLids.afterApproval(f.l,f.l.getBlockEntity(pos),f.v);
        check(ChestBlockEntity.getOpenCount(f.l,pos)>0,"villager did not open the vanilla chest");
        h.startSequence().thenIdle(10).thenExecute(()->{
            br.com.kraftcity.logistics.DiscardLids.afterApproval(f.l,f.l.getBlockEntity(pos),second);
            f.v.setPos(Vec3.atBottomCenterOf(pos.south(2).east()));
            br.com.kraftcity.logistics.DiscardLids.afterApproval(f.l,f.l.getBlockEntity(pos.east()),f.v);
            check(f.l.getBlockState(pos.east()).getValue(BarrelBlock.OPEN),"barrel has no vanilla open state");
        }).thenIdle(8).thenExecute(()->check(ChestBlockEntity.getOpenCount(f.l,pos)>0,"first villager closed the chest on second"))
            .thenIdle(14).thenExecute(()->{
                check(ChestBlockEntity.getOpenCount(f.l,pos)==0,"chest retained an opener");
                check(!f.l.getBlockState(pos.east()).getValue(BarrelBlock.OPEN),"barrel remained open");
            }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/professional_container_transfer")
    public static void only_real_nearby_transfer_opens_both_halves_of_a_trapped_chest(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        var first=f.p.south(3).above();
        var second=first.east();
        var facing=Blocks.TRAPPED_CHEST.defaultBlockState().setValue(ChestBlock.FACING,Direction.SOUTH);
        f.l.setBlock(first,facing.setValue(ChestBlock.TYPE,net.minecraft.world.level.block.state.properties.ChestType.RIGHT),2);
        f.l.setBlock(second,facing.setValue(ChestBlock.TYPE,net.minecraft.world.level.block.state.properties.ChestType.LEFT),2);
        var chest=br.com.kraftcity.logistics.DiscardChests.at(f.l,first);
        check(chest!=null&&chest.getContainerSize()==54,"Expected a trapped double chest");
        f.s.setItem(0,new ItemStack(Items.WHEAT,3));
        int[] offered=new int[]{3};
        f.v.setPos(Vec3.atBottomCenterOf(first.south(5)));
        br.com.kraftcity.logistics.DiscardChests.deposit(f.l,f.s,f.v,first,offered,"deposit");
        check(offered[0]==3&&ChestBlockEntity.getOpenCount(f.l,first)==0,"Remote deposit opened a chest");
        f.v.setPos(Vec3.atBottomCenterOf(first.south()));
        for(int i=0;i<chest.getContainerSize();i++)chest.setItem(i,new ItemStack(Items.DIRT,64));
        br.com.kraftcity.logistics.DiscardChests.deposit(f.l,f.s,f.v,first,offered,"deposit");
        check(offered[0]==3&&ChestBlockEntity.getOpenCount(f.l,first)==0,"Full chest showed an interaction");
        chest.setItem(0,ItemStack.EMPTY);
        br.com.kraftcity.logistics.DiscardChests.deposit(f.l,f.s,f.v,first,offered,"deposit");
        check(offered[0]==0&&f.s.getItem(0).isEmpty()&&chest.countItem(Items.WHEAT)==3
            &&ChestBlockEntity.getOpenCount(f.l,first)==1&&ChestBlockEntity.getOpenCount(f.l,second)==1,
            "The real deposit did not open both trapped halves");
        h.startSequence().thenIdle(23).thenExecute(()->check(
            ChestBlockEntity.getOpenCount(f.l,first)==0&&ChestBlockEntity.getOpenCount(f.l,second)==0,
            "Double chest retained a worker")).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/professional_routines")
    public static void saved_worker_barrel_closes_after_chunk_load(GameTestHelper h){
        var level=h.getLevel();
        var pos=h.absolutePos(new BlockPos(3,3,3));
        level.setBlockAndUpdate(pos,Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.OPEN,true));
        var barrel=(BarrelBlockEntity)level.getBlockEntity(pos);
        barrel.setItem(0,new ItemStack(Items.COOKED_BEEF,35));
        br.com.kraftcity.persistence.KraftBlockMetadata.get(barrel).putBoolean("KCDiscardWorkerBarrel",true);
        br.com.kraftcity.logistics.DiscardLids.loadChunk(new net.neoforged.neoforge.event.level.ChunkEvent.Load(level.getChunkAt(pos), false));
        check(level.getBlockState(pos).getValue(BarrelBlock.OPEN),"barrel was touched inside its chunk-load callback");
        h.succeedWhen(()->{
            check(!level.getBlockState(pos).getValue(BarrelBlock.OPEN),"saved barrel remained open");
            check(!br.com.kraftcity.persistence.KraftBlockMetadata.get(barrel).contains("KCDiscardWorkerBarrel"),"barrel retained its stale worker marker");
            check(barrel.countItem(Items.COOKED_BEEF)==35,"barrel recovery changed its stock");
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=340,environment="residenciasaldeoes:batch/trainer_supplier")
    public static void trainer_walks_to_a_soldiers_bound_barrel_for_bones(GameTestHelper h){
        var f=fixture(h,Profession.WOLF_TRAINER);
        for(var floor:BlockPos.betweenClosed(f.p.offset(-4,0,-4),f.p.offset(4,0,15)))
            if(!floor.equals(f.p))f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        var supplier=f.p.south(12);
        f.l.setBlockAndUpdate(supplier,WorkModule.PROFESSIONAL.get(Profession.SOLDIER).get().defaultBlockState());
        var destination=supplier.north(2).above();
        var chest=bindOverlapBarrel(f.l,((WorkBlockEntity)f.l.getBlockEntity(supplier)).station(),destination);
        chest.setItem(0,new ItemStack(Items.BONE,20));
        chest.setItem(1,new ItemStack(Items.CARROT,3));
        var wolf=animal(f,net.minecraft.world.entity.EntityType.WOLF,false);
        wolf.setPos(Vec3.atBottomCenterOf(f.p.east().above()));
        var start=Vec3.atBottomCenterOf(f.p.south().above());
        f.v.setPos(start);
        f.v.setNoAi(false);
        h.startSequence().thenIdle(8).thenExecute(()->check(chest.countItem(Items.BONE)==20,"remote bone transfer"))
            .thenWaitUntil(()->{
                check(chest.countItem(Items.BONE)<20&&f.v.distanceToSqr(start)>25,"trainer did not acquire bones on site");
                check(chest.countItem(Items.CARROT)==3,"trainer extracted an unrelated item");
            }).thenWaitUntil(()->{
                check(wolf.getPersistentData().contains("KCNextTame"),"waiting for a real taming attempt after supply. Wolf="
                    +wolf.position()+" worker="+f.v.position()+" remaining bones="+chest.countItem(Items.BONE)
                    +" return="+f.s.industry.getBooleanOr("trainer_return_with_bones", false));
                check(f.v.distanceToSqr(wolf)<9&&chest.countItem(Items.BONE)==19,"taming was remote or consumed the wrong stock");
            }).thenExecute(()->f.v.setNoAi(true)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=450,environment="residenciasaldeoes:batch/wolf_intimidation")
    public static void one_wolf_claims_a_passive_target_and_the_pack_retaliates_at_full_damage(GameTestHelper h){
        var f=fixture(h,Profession.WOLF_TRAINER);
        level(f,3,0);
        var first=animal(f,net.minecraft.world.entity.EntityType.WOLF,false);
        var second=animal(f,net.minecraft.world.entity.EntityType.WOLF,false);
        var third=animal(f,net.minecraft.world.entity.EntityType.WOLF,false);
        third.setPos(first.position().add(0,0,5));
        for(var wolf:List.of(first,second,third)){
            wolf.setTame(true, true);
            wolf.getPersistentData().store("KraftCityCaretaker", net.minecraft.core.UUIDUtil.CODEC,f.v.getUUID());
        }
        var target=animal(f,net.minecraft.world.entity.EntityType.COW,false);
        target.setPos(first.position().add(1,0,0));
        second.setPos(first.position().add(-4,0,0));
        check(WolfTrainerWork.toggleEnemy(f.s,net.minecraft.resources.Identifier.parse("minecraft:cow")),"cow policy");
        float max=target.getHealth();
        WolfTrainerWork.tick(f.l,first);
        check(first.getTarget()==target&&second.getTarget()!=target&&third.getTarget()!=target,
                "the single target was not reserved by the closest wolf");
        h.startSequence().thenIdle(205).thenExecute(()->{
            check(!first.doHurtTarget((net.minecraft.server.level.ServerLevel) first.level(), target)&&!second.doHurtTarget((net.minecraft.server.level.ServerLevel) second.level(), target)&&target.getHealth()==max,
                "territorial pursuit must not escalate into repeated attacks");
            check(first.hurtServer((net.minecraft.server.level.ServerLevel) first.level(), target.damageSources().mobAttack(target),1),"retaliation failed");
            var retaliation=WolfTrainerWork.territorialBite(second,target);
            check(retaliation==null&&List.of(first,second,third).stream().allMatch(wolf->wolf.getTarget()==target),
                "real incoming damage did not trigger collective defense");
            target.invulnerableTime=0;
            float defense=(float)second.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
            check(second.doHurtTarget((net.minecraft.server.level.ServerLevel) second.level(), target)&&target.getHealth()==max-defense,"defensive strike did not use normal damage");
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=280,environment="residenciasaldeoes:batch/kc178_wolf_flight")
    public static void three_wolves_claim_different_animals_and_drive_one_past_the_border(GameTestHelper h){
        var isolated=new IsolatedGameTestArea(h,new BlockPos(43008,0,45056));
        // The far side of the pasture can straddle a chunk border on either Z edge.
        for(int x=16;x<70;x+=12)for(int z=-8;z<=8;z+=8)
            isolated.include(h.absolutePos(new BlockPos(8+x,0,8+z)).offset(isolated.offset));
        isolated.whenReady(h,()->exercisePack(h,isolated));
    }

    private static void exercisePack(GameTestHelper h,IsolatedGameTestArea isolated){
        var f=fixture(h,Profession.WOLF_TRAINER,8,isolated.offset,post->{});
        level(f,3,0);
        for(var floor:BlockPos.betweenClosed(f.p.offset(-4,0,-8),f.p.offset(59,0,8)))
            if(!floor.equals(f.p))f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        var wolves=new ArrayList<Wolf>();
        var cows=new ArrayList<Cow>();
        for(int i=0;i<3;i++){
            var wolf=penAnimal(f,net.minecraft.world.entity.EntityType.WOLF,f.p.offset(i==0?44:4,0,-4+i*4));
            wolf.setTame(true, true);
            wolf.setNoAi(true);
            wolf.getPersistentData().store("KraftCityCaretaker", net.minecraft.core.UUIDUtil.CODEC,f.v.getUUID());
            wolves.add(wolf);
        }
        var outward=penAnimal(f,net.minecraft.world.entity.EntityType.COW,f.p.offset(46,0,-4));
        wolves.get(0).setNoAi(false);
        cows.add(outward);
        for(int i=0;i<9;i++){
            var cow=penAnimal(f,net.minecraft.world.entity.EntityType.COW,f.p.offset(9+i,0,i%4+1));
            cow.setNoAi(true);
            cows.add(cow);
        }
        check(WolfTrainerWork.toggleEnemy(f.s,net.minecraft.resources.Identifier.parse("minecraft:cow")),"cow policy");
        var leading=wolves.get(0);
        var center=Vec3.atCenterOf(f.p);
        WolfTrainerWork.tick(f.l,leading);
        h.startSequence().thenExecute(()->{
            check(leading.getTarget()==outward&&outward.getHealth()==outward.getMaxHealth(),
                "the closest wolf did not take the near-border cow without attacking");
            check(wolves.stream().map(Wolf::getTarget).filter(Objects::nonNull).distinct().count()==3,
                "three wolves did not claim distinct animals");
        }).thenWaitUntil(()->check(outward.distanceToSqr(center)>2500&&outward.isAlive(),
            "frightened animal did not cross the territorial border: "+outward.position()))
            .thenWaitUntil(()->check(leading.getTarget()!=outward&&outward.getHealth()==outward.getMaxHealth(),
                "wolf retained or damaged the fleeing mob outside the territory"))
            .thenExecute(()->{
                check(outward.getPersistentData().getCompoundOrEmpty("KraftCityWolfTerritories").contains(f.s.id.toString()),
                    "The mark vanished as soon as the animal escaped");
                var distance=outward.position().distanceTo(center);
                var inward=center.subtract(outward.position()).multiply(1,0,1).normalize()
                        .scale(Math.max(1.5,distance-48));
                outward.move(net.minecraft.world.entity.MoverType.SELF,inward);
                check(outward.distanceToSqr(center)>2500,"The marked animal passed back through the boundary");
                check(WolfTrainerWork.toggleEnemy(f.s,net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(net.minecraft.world.entity.EntityType.COW)),"Could not remove the cow policy");
                outward.move(net.minecraft.world.entity.MoverType.SELF,inward);
                check(outward.distanceToSqr(center)<2500&&outward.getHealth()==outward.getMaxHealth(),
                    "Removing the species did not restore ordinary movement");
            }).thenExecute(()->{cows.forEach(Entity::discard);wolves.forEach(Entity::discard);isolated.release();}).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=250,environment="residenciasaldeoes:batch/butcher_egg_pickup")
    public static void butcher_walks_to_an_egg_inside_the_pen_and_stores_it_once(GameTestHelper h){
        var f=butcherPen(h);
        var pos=f.p.east(2).south(2).above();
        var egg=new ItemEntity(f.l,pos.getX()+.5,pos.getY(),pos.getZ()+.5,new ItemStack(Items.EGG));
        egg.setDeltaMovement(Vec3.ZERO);
        f.l.addFreshEntity(egg);
        f.v.setPos(Vec3.atBottomCenterOf(f.p.west(2).north().above()));
        var start=f.v.position();
        h.succeedWhen(()->check(!egg.isAlive()&&count(f,Items.EGG)==1&&f.v.distanceToSqr(start)>4,
            "a valid egg inside the butcher's pen was not collected physically"));
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/professional_routines")
    public static void husbandry_professional_slots_preserve_legacy_items(GameTestHelper h){
        var f=fixture(h,Profession.BUTCHER);
        f.s.setItem(28,new ItemStack(Items.CARROT,3));
        f.s.setItem(29,new ItemStack(Items.WHEAT_SEEDS,4));
        f.s.setItem(30,new ItemStack(Items.WHEAT,5));
        f.s.setItem(27,new ItemStack(Items.DIAMOND_AXE));
        IndustrialWork.normalizeHusbandryInputs(f.s);
        check(f.s.getItem(27).is(Items.DIAMOND_AXE)&&f.s.getItem(28).is(Items.WHEAT_SEEDS)
            &&f.s.getItem(29).is(Items.WHEAT)&&f.s.getItem(30).is(Items.CARROT),"butcher input types or ordering");
        check(f.s.getItem(28).getCount()==4&&f.s.getItem(29).getCount()==5&&f.s.getItem(30).getCount()==3,
            "migration discarded items");
        check(Arrays.equals(IndustrialWork.husbandrySlots(Profession.WOLF_TRAINER),new int[]{EmploymentData.INPUT_A})
            &&Arrays.equals(IndustrialWork.husbandrySlots(Profession.BREEDER),new int[]{EmploymentData.INPUT_B,EmploymentData.INPUT_A}),
            "unexpected visible special slots");
        check(!IndustrialWork.husbandryInput(Profession.WOLF_TRAINER,EmploymentData.INPUT_A,new ItemStack(Items.BEEF)),
            "the bone slot accepts meat");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=200,environment="residenciasaldeoes:batch/husbandry_fence_bulk")
    public static void shepherd_starts_only_after_reserving_material_for_all_thirty_two_pieces(GameTestHelper h){
        var f=fixture(h,Profession.SHEPHERD,33,post->{});
        for(var floor:BlockPos.betweenClosed(f.p.offset(-6,0,-6),f.p.offset(6,0,6)))
            if(!floor.equals(f.p)&&!f.l.getBlockState(floor).is(ResidenciasDosAldeoes.ANCHOR.get()))f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        f.v.setPos(Vec3.atBottomCenterOf(f.p.south().above()));
        f.v.setNoAi(false);
        f.s.setItem(0,new ItemStack(Items.OAK_LOG,3));
        h.startSequence().thenWaitUntil(()->{
            var placed=f.s.industry.getCompoundOrEmpty("husbandry_fence_placements");
            check(placed.isEmpty(),"construction began before enough stock was available: "+placed);
            check(f.s.industry.getIntOr("husbandry_logs_needed", 0)==1,
                "the exact material shortage was not recorded: "+f.s.industry);
        }).thenIdle(20).thenExecute(()->{
            check(f.s.industry.getCompoundOrEmpty("husbandry_fence_placements").isEmpty(),
                "the worker began construction with only three logs");
            check(ButcherWork.reservedFencePieces(f.s).stream().mapToInt(ItemStack::getCount).sum()==30,
                "materials were lost while the worker awaited the missing log");
            f.s.setItem(0,new ItemStack(Items.OAK_LOG));
        }).thenWaitUntil(()->{
            var placed=f.s.industry.getCompoundOrEmpty("husbandry_fence_placements");
            check(!placed.isEmpty(),"worker did not start the planned perimeter");
            var pieces=ButcherWork.reservedFencePieces(f.s).stream().mapToInt(ItemStack::getCount).sum();
            for(String key:List.of("butcher_fences","butcher_gate"))pieces+=br.com.kraftcity.persistence.ItemStackNbt.read(f.s.industry.getCompoundOrEmpty(key)).getCount();
            check(pieces+placed.size()==32&&ButcherWork.remainingFencePieces(f.l,f.s).getCount()==8&&count(f,Items.OAK_LOG)==0,
                "four logs must cover 31 fences, one gate and eight spare pieces");
        }).thenExecute(()->f.v.setNoAi(true)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=180,environment="residenciasaldeoes:batch/wolf_day_patrol")
    public static void linked_wolf_patrols_and_physically_intimidates_a_selected_mob(GameTestHelper h){
        var f=fixture(h,Profession.WOLF_TRAINER);
        for(var floor:BlockPos.betweenClosed(f.p.offset(-10,0,-10),f.p.offset(10,0,10)))
            if(!floor.equals(f.p)&&!f.l.getBlockState(floor).is(ResidenciasDosAldeoes.ANCHOR.get()))f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        var wolf=animal(f,net.minecraft.world.entity.EntityType.WOLF,false);
        wolf.setTame(true, true);
        wolf.getPersistentData().store("KraftCityCaretaker", net.minecraft.core.UUIDUtil.CODEC,f.v.getUUID());
        wolf.setPos(Vec3.atBottomCenterOf(f.p.east(2).above()));
        wolf.setNoAi(false);
        var start=wolf.position();
        var cow=animal(f,net.minecraft.world.entity.EntityType.COW,false);
        cow.setPos(Vec3.atBottomCenterOf(f.p.east(6).above()));
        var health=cow.getHealth();
        h.startSequence().thenWaitUntil(()->check(wolf.distanceToSqr(start)>1,"linked wolf did not patrol. pos="
            +wolf.position()+" ordered="+wolf.isOrderedToSit()+" pose="+wolf.isInSittingPose()+" managed="
            +WolfTrainerWork.managed(f.l,wolf)+" age="+wolf.tickCount+" day="+f.l.getDayTime()+" goal="
            +((br.com.residenciasaldeoes.mixin.MobGoalsAccessor)wolf).kraftcity$goals().getAvailableGoals().stream().filter(net.minecraft.world.entity.ai.goal.WrappedGoal::isRunning).map(goal->
                goal.getGoal().getClass().getName()).toList()+" path="+wolf.getNavigation().getPath()))
            .thenExecute(()->{
                check(cow.getHealth()==health,"wolf hit an unselected passive animal");
                // Patrol is random. Choose a target on the supported part of the yard,
                // far enough away to require an approach from either side of the post.
                var east = Vec3.atBottomCenterOf(f.p.east(5).above());
                var west = Vec3.atBottomCenterOf(f.p.west(5).above());
                cow.setPos(wolf.distanceToSqr(east) > wolf.distanceToSqr(west) ? east : west);
                check(WolfTrainerWork.toggleEnemy(f.s,net.minecraft.resources.Identifier.parse("minecraft:cow")),"cow blacklist");
            }).thenWaitUntil(()->check(wolf.getTarget()==cow&&wolf.distanceToSqr(cow)<=4.41,
                "wolf did not approach a listed animal to within two blocks"))
            .thenExecute(()->cow.setNoAi(false))
            .thenWaitUntil(()->check(cow.getNavigation().getTargetPos()!=null&&cow.getHealth()==health,
                "the cow did not begin fleeing without damage")).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=340,environment="residenciasaldeoes:batch/breeder_wheat_supply")
    public static void breeder_brings_wheat_from_farmer_and_uses_it_to_make_a_calf(GameTestHelper h){
        var f=fixture(h,Profession.BREEDER);
        level(f,2,25);
        check(IndustrialRules.selectSize(f.l,f.s,9),"Breeder room for two parents and one child");
        configure(f,HerdQuotas.Species.COW,3);
        for(var floor:BlockPos.betweenClosed(f.p.offset(-4,0,-4),f.p.offset(4,0,15)))
            if(!floor.equals(f.p))f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        var unassigned=f.p.west(3);
        f.l.setBlockAndUpdate(unassigned,WorkModule.INDUSTRIAL.get().defaultBlockState());
        var emptyPost=((WorkBlockEntity)f.l.getBlockEntity(unassigned)).station();
        check(emptyPost.profession==null,"The spare generic post must remain unassigned during supply search");
        var supplier=f.p.south(12);
        f.l.setBlockAndUpdate(supplier,WorkModule.PROFESSIONAL.get(Profession.FARMER).get().defaultBlockState());
        var destination=supplier.north(2).above();
        var chest=bindOverlapBarrel(f.l,((WorkBlockEntity)f.l.getBlockEntity(supplier)).station(),destination);
        chest.setItem(0,new ItemStack(Items.WHEAT,10));
        chest.setItem(1,new ItemStack(Items.CARROT,4));
        var first=animal(f,net.minecraft.world.entity.EntityType.COW,false);
        var second=animal(f,net.minecraft.world.entity.EntityType.COW,false);
        second.setPos(first.position().add(0,0,1));
        var start=Vec3.atBottomCenterOf(f.p.south().above());
        f.v.setPos(start);
        f.v.setNoAi(false);
        h.startSequence().thenIdle(8).thenExecute(()->check(chest.countItem(Items.WHEAT)==10,"remote wheat transfer"))
            .thenWaitUntil(()->check(chest.countItem(Items.WHEAT)==8&&f.v.distanceToSqr(start)>24,"wheat was not collected physically"))
            .thenWaitUntil(()->{
                check(f.l.getEntitiesOfClass(Cow.class,IndustrialWork.area(f.l,f.s),Cow::isBaby).size()==1,
                    "the worker did not return and use the wheat");
                check(chest.countItem(Items.CARROT)==4&&count(f,Items.WHEAT)==0
                    &&f.s.getItem(EmploymentData.INPUT_A).isEmpty(),"ingredients were duplicated or the wrong goods were collected");
            }).thenExecute(()->f.v.setNoAi(true)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100,environment="residenciasaldeoes:batch/worker_sunset")
    public static void working_villager_starts_toward_home_at_sunset_before_bedtime(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(28672,0,-16384));
        area.whenReady(h,()->{
            var f=fixture(h,Profession.LUMBERJACK,24,area.offset,post->{});
            var home=ResidenceData.get(f.l).owner(f.v.getUUID());
            for(var floor:BlockPos.betweenClosed(home.pos.offset(-4,0,-4),f.p.offset(10,0,5)))
                if(!floor.equals(f.p)&&!floor.equals(home.pos))f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
            var start=Vec3.atBottomCenterOf(f.p.east(8).above());
            f.v.setPos(start);
            f.v.setNoAi(false);
            br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 12000);
            var homeCenter=Vec3.atCenterOf(home.pos);
            h.startSequence().thenWaitUntil(()->{
                check(f.l.getDayTime()<13000,"residential movement waited for the night");
                check(f.v.distanceToSqr(start)>4&&f.v.distanceToSqr(homeCenter)<start.distanceToSqr(homeCenter)-15,
                        "lumberjack did not start moving toward home at sunset: worker="+f.v.position()
                                +", home="+home.pos+", path="+f.v.getNavigation().getTargetPos());
            }).thenExecute(area::release).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=130,environment="residenciasaldeoes:batch/trainer_territory")
    public static void trainer_wolves_respect_territorial_distance_and_player_pets(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(-8192,0,-8192));
        area.whenReady(h,()->{
            var f=fixture(h,Profession.WOLF_TRAINER,38,area.offset,post->{});
            var wolf=animal(f,net.minecraft.world.entity.EntityType.WOLF,false);
            wolf.setTame(true, true);
            wolf.getPersistentData().store("KraftCityCaretaker", net.minecraft.core.UUIDUtil.CODEC,f.v.getUUID());
            var pet=animal(f,net.minecraft.world.entity.EntityType.WOLF,false);
            var owner=UUID.randomUUID();
            pet.setTame(true, true);
            pet.setOwnerReference(net.minecraft.world.entity.EntityReference.of(owner));
            var creeper=net.minecraft.world.entity.EntityType.CREEPER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            creeper.setNoAi(true);
            creeper.setPos(wolf.getX()+2,wolf.getY(),wolf.getZ());
            check(f.l.addFreshEntity(creeper),"Creeper fixture");
            WolfTrainerWork.tick(f.l,wolf);
            check(wolf.getTarget()!=creeper,"A default creeper overrode trainer policy");
            check(!WolfTrainerWork.toggleEnemy(f.s,net.minecraft.resources.Identifier.parse("minecraft:creeper")),"Hostile type entered the territorial blacklist");
            var oldPolicy=new CompoundTag();
            oldPolicy.putBoolean("minecraft:creeper",true);
            oldPolicy.putBoolean("minecraft:cow",true);
            f.s.industry.put("wolf_blacklist",oldPolicy);
            ((br.com.kraftcity.employment.WorkBlockEntity)f.l.getBlockEntity(f.p)).onLoad();
            check(!WolfTrainerWork.selected(f.s,net.minecraft.world.entity.EntityType.CREEPER)&&WolfTrainerWork.selected(f.s,net.minecraft.world.entity.EntityType.COW),
                    "Legacy migration kept a hostile type or erased a valid species");
            WolfTrainerWork.changeCollar(f.s,1);
            WolfTrainerWork.tick(f.l,wolf);
            check(wolf.getTarget()!=creeper&&wolf.getCollarColor()==DyeColor.BLACK,"Territorial exclusion or collar not applied");
            creeper.setPos(f.p.getX()+51.5,wolf.getY(),wolf.getZ());
            WolfTrainerWork.tick(f.l,wolf);
            WolfTrainerWork.tick(f.l,pet);
            check(wolf.getTarget()!=creeper&&pet.getTarget()==null&&owner.equals(br.com.kraftcity.test.ForgeFixtures.ownerId(pet))
                    &&pet.getCollarColor()==DyeColor.RED,"Territory or pet safety changed");
            area.release();
            h.succeed();
        });
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void every_job_stops_without_its_indispensable_consumables(GameTestHelper h){
        for(Profession p:Profession.values())if(p.sector==Profession.Sector.INDUSTRIAL){
            var f=fixture(h,p);
            switch(p){
                case FARMER->crop(f,Blocks.CARROTS.defaultBlockState().setValue(CropBlock.AGE,7));
                case BUTCHER->{animal(f,net.minecraft.world.entity.EntityType.COW,false);animal(f,net.minecraft.world.entity.EntityType.COW,false);animal(f,net.minecraft.world.entity.EntityType.COW,false);}
                case SHEPHERD->animal(f,net.minecraft.world.entity.EntityType.SHEEP,false);
                case FISHERMAN->fishingWater(f);
                case BREEDER->animal(f,net.minecraft.world.entity.EntityType.COW,false);
                case WOLF_TRAINER->animal(f,net.minecraft.world.entity.EntityType.WOLF,false);
                case BEEKEEPER->hive(f,true);
                case LUMBERJACK->{
                    lumberTree(f,f.p.east(2),Blocks.OAK_LOG,Blocks.OAK_LEAVES,5);
                    f.v.setNoAi(false);
                }
                default->{}
            }
            step(f,1);check(WorkforceData.get(f.l).progress(f.v.getUUID(),p.id()).xp()==0,"free progress without requirement "+p);
            if(p==Profession.AQUARIST){
                f.v.setNoAi(false);
                f.l.setBlockAndUpdate(f.p.above(),Blocks.AIR.defaultBlockState());
                check(!br.com.kraftcity.aquarium.AquaristWork.tick(f.l,f.s,f.v) && br.com.kraftcity.aquarium.AquaristWork.status(f.s).contains("Falta água")
                        && WorkforceData.get(f.l).progress(f.v.getUUID(),p.id()).xp()==0,
                        "Dry aquarist must report missing water without earning experience");
            }else check(f.s.industry.getCompoundOrEmpty("alerts").isEmpty()==(p==Profession.COLLECTOR||p==Profession.BUTCHER||p==Profession.BREEDER||p==Profession.MINER),
                    "indispensable supply warning did not match profession "+p);
            ResidenceData.get(f.l).unlink(f.l,f.v.getUUID());
            f.v.discard();
        }h.succeed();
    }


    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void farmer_zigzag_starts_northwest_and_crosses_each_row(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        var firstRow=FarmerWork.zigzag(f.p,5);
        check(firstRow.get(0).equals(f.p.offset(-2,1,-2))&&firstRow.get(4).equals(f.p.offset(2,1,-2))
            &&firstRow.get(5).equals(f.p.offset(2,1,-1)),"route must start northwest and alternate east/west");
        for(int width:new int[]{5,13}){
            var path=FarmerWork.zigzag(f.p,width);
            check(path.size()==width*width&&new java.util.HashSet<>(path).size()==path.size(),"repeated or missing zigzag cell");
            check(path.get(path.size()-1).equals(f.p.offset(f.p.getX()-path.get(0).getX(),1,f.p.getZ()-path.get(0).getZ())),"zigzag did not finish at opposite corner");
            for(int n=1;n<path.size();n++)check(path.get(n).distManhattan(path.get(n-1))==1,"zigzag jumped a cell");
        }
        f.s.setItem(27,new ItemStack(Items.IRON_HOE));f.s.setItem(0,new ItemStack(Items.WHEAT_SEEDS,1));
        step(f,1);check(f.s.industry.getIntOr("zigzag_size", 0)==5,"missing saved size");
        level(f,5,100);step(f,1);
        check(f.s.industry.getIntOr("zigzag_size", 0)==5,"level reset the selected zigzag");
        check(IndustrialRules.selectSize(f.l,f.s,13),"level-five size still locked");
        step(f,1);
        check(f.s.industry.getIntOr("zigzag_size", 0)==13,"zigzag not invalidated by manual resize");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void farmer_height_and_single_mature_crop_preserve_manual_neighbors(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        var area=IndustrialWork.area(f.l,f.s);
        check(area.minY==f.p.getY()+1&&area.maxY==f.p.getY()+4,"incorrect farmer height");
        check(!area.contains(net.minecraft.world.phys.Vec3.atCenterOf(f.p)),"farmer block included");
        f.s.setItem(27,new ItemStack(Items.IRON_HOE));
        f.s.setItem(0,new ItemStack(Items.WHEAT_SEEDS,4));
        var center=crop(f,Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE,7));
        var near=center.south();
        f.l.setBlock(near.below(),Blocks.FARMLAND.defaultBlockState(),3);
        var carrots=Blocks.CARROTS.defaultBlockState().setValue(CropBlock.AGE,2);
        f.l.setBlock(near,carrots,3);
        step(f,1);
        check(f.l.getBlockState(center).is(Blocks.WHEAT)&&f.l.getBlockState(center).getValue(CropBlock.AGE)==0,"iron hoe did not replant wheat");
        check(f.l.getBlockState(near)==carrots,"manual adjacent crop damaged");
        step(f,3);
        check(count(f,Items.WHEAT)>=1&&count(f,Items.WHEAT)<=3,"incorrect iron hoe yield");
        check(f.l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,net.minecraft.world.phys.AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(center)).inflate(1)).isEmpty(),"duplicate world drops");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void farmer_collects_crop_items_at_border(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        var at=f.p.east(3).above();
        f.v.setPos(at.getX()+.5,at.getY(),at.getZ()+.5);
        var inside=new net.minecraft.world.entity.item.ItemEntity(f.l,at.getX()+.5,at.getY(),at.getZ()+.5,new ItemStack(Items.CARROT,3));
        var outside=new net.minecraft.world.entity.item.ItemEntity(f.l,at.getX()+1.5,at.getY(),at.getZ()+.5,new ItemStack(Items.CARROT));
        f.l.addFreshEntity(inside);f.l.addFreshEntity(outside);
        var unrelated=loose(f,at,Items.COD);
        step(f,1);
        check(!inside.isAlive()&&count(f,Items.CARROT)==3&&outside.isAlive(),"wrong pickup boundary or conservation");
        step(f,1);
        check(unrelated.isAlive()&&count(f,Items.COD)==0,"farmer picked up a non-crop");
        unrelated.discard();
        outside.discard();
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void farmer_rejects_virtual_cane_and_fruit_keeps_roots_and_neighbor(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        f.s.setItem(27,new ItemStack(Items.IRON_HOE));f.s.setItem(30,new ItemStack(Items.WATER_BUCKET));
        var root=f.p.east().above();
        f.l.setBlock(root.below(),Blocks.SAND.defaultBlockState(),3);
        check(!Blocks.SUGAR_CANE.defaultBlockState().canSurvive(f.l,root),"bucket acted as adjoining water");
        check(f.l.getFluidState(f.p).isEmpty(),"virtual irrigation placed water");
        var fruit=f.p.west().above();
        var stem=fruit.north();
        f.l.setBlock(stem.below(),Blocks.FARMLAND.defaultBlockState(),3);
        f.l.setBlock(fruit.below(),Blocks.DIRT.defaultBlockState(),3);
        f.l.setBlock(fruit,Blocks.PUMPKIN.defaultBlockState(),3);
        f.l.setBlock(stem,Blocks.ATTACHED_PUMPKIN_STEM.defaultBlockState().setValue(AttachedStemBlock.FACING,Direction.SOUTH),3);
        f.v.setPos(fruit.getX()+.5,fruit.getY(),fruit.getZ()+1.5);
        f.s.industry.putInt("cursor",index(f,fruit));
        step(f,1);
        step(f,2);
        check(f.l.getBlockState(fruit).isAir()&&count(f,Items.PUMPKIN)==1,"fruit did not go to shared inventory");
        check(f.l.getBlockState(stem).is(Blocks.PUMPKIN_STEM),"fruit harvest destroyed its stem");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void farmer_night_jump_attempts_one_discard_and_keeps_each_seed_type(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        var at=f.p.south().west();
        f.l.setBlock(at,Blocks.BARREL.defaultBlockState(),3);
        var barrel=(BarrelBlockEntity)f.l.getBlockEntity(at);
        f.s.industry.putLong("discard",at.asLong());
        f.s.setItem(0,new ItemStack(Items.WHEAT_SEEDS,40));
        f.s.setItem(1,new ItemStack(Items.MELON_SEEDS,2));
        f.s.setItem(2,new ItemStack(Items.STICK,7));
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 12001);f.v.setNoAi(false);
        FarmerLogistics.beforeHome(f.l,f.v);
        check(count(f,Items.WHEAT_SEEDS)==10&&count(f,Items.MELON_SEEDS)==2&&count(f,Items.STICK)==0,"night transfer/reserve");
        f.s.setItem(2,new ItemStack(Items.STICK,3));
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 1000);br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 12001);
        FarmerLogistics.beforeHome(f.l,f.v);
        check(count(f,Items.STICK)==3&&!barrel.isEmpty(),"night jump repeated the same discard");
        f.v.setNoAi(true);br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 1000);
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void farmer_discards_to_forge_inventory_and_keeps_rejected_items(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        var at=f.p.south().west();
        f.l.setBlock(at,Blocks.HOPPER.defaultBlockState(),3);
        var hopper=(HopperBlockEntity)f.l.getBlockEntity(at);
        check(FarmerLogistics.supports(f.l,at),"missing Forge item capability");
        f.s.industry.putLong("discard",at.asLong());
        f.s.setItem(0,new ItemStack(Items.APPLE,5));
        IndustrialWork.deposit(f.l,f.s,f.v);
        check(hopper.countItem(Items.APPLE)==5&&count(f,Items.APPLE)==0,"Forge transfer failed");
        for(int i=0;i<hopper.getContainerSize();i++)hopper.setItem(i,new ItemStack(Items.STONE,64));
        f.s.setItem(0,new ItemStack(Items.APPLE,3));
        IndustrialWork.deposit(f.l,f.s,f.v);
        check(count(f,Items.APPLE)==3&&hopper.countItem(Items.STONE)==320,"full Forge inventory lost items");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void farmer_reserves_the_only_lateral_fruit_cell(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        var stem=f.p.offset(2,1,1);
        var fruit=stem.west();
        f.l.setBlock(stem.below(),Blocks.FARMLAND.defaultBlockState(),3);
        f.l.setBlock(fruit.below(),Blocks.DIRT.defaultBlockState(),3);
        f.s.setItem(27,new ItemStack(Items.IRON_HOE));
        f.s.setItem(0,new ItemStack(Items.MELON_SEEDS,1));
        // Seed an initial orientation/cursor at the stem cell. Position the
        // worker adjacent so the assertions exercise the real placement step.
        var route=FarmerWork.zigzag(f.p,5);
        f.s.industry.putInt("zigzag_size",5);
        f.s.industry.putInt("zigzag_plant",route.indexOf(stem)*FarmerWork.HEIGHT);
        f.v.setPos(stem.getX()+.5,stem.getY(),stem.getZ()+.5);
        step(f,1);
        check(f.l.getBlockState(stem).is(Blocks.MELON_STEM),"failed to plant melon seed");
        f.s.setItem(0,new ItemStack(Items.WHEAT_SEEDS,5));
        f.s.industry.putInt("zigzag_plant",route.indexOf(fruit)*FarmerWork.HEIGHT);
        f.v.setPos(fruit.getX()+.5,fruit.getY(),fruit.getZ()+.5);
        step(f,1);
        check(f.l.getBlockState(fruit).isAir()&&f.l.getBlockState(fruit.below()).is(Blocks.DIRT),"tilled the reserved fruit cell");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void farmer_five_by_five_reaps_one_and_preserves_twenty_four_neighbors(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        // Place the 5x5 crop layer above the post and preserve the entire support layer.
        var center=f.p.above(2);
        f.s.setItem(27,new ItemStack(Items.IRON_HOE));
        for(var species:List.of(Blocks.WHEAT,Blocks.CARROTS,Blocks.POTATOES,Blocks.BEETROOTS)){
            var crop=(CropBlock)species;
            for(var at:BlockPos.betweenClosed(center.offset(-2,0,-2),center.offset(2,0,2))){
                f.l.setBlock(at.below(),Blocks.FARMLAND.defaultBlockState(),3);
                f.l.setBlock(at,crop.getStateForAge(at.equals(center)?crop.getMaxAge():0),3);
            }
            f.s.setItem(0,new ItemStack(species==Blocks.WHEAT?Items.WHEAT_SEEDS:species==Blocks.CARROTS?Items.CARROT:species==Blocks.POTATOES?Items.POTATO:Items.BEETROOT_SEEDS,4));
            f.v.setPos(center.getX()+2.5,center.getY(),center.getZ()+2.5);
            long xp=WorkforceData.get(f.l).progress(f.v.getUUID(),Profession.FARMER.id()).xp();
            step(f,1);
            check(crop.isMaxAge(f.l.getBlockState(center)),"worked a distant block");
            f.v.setPos(center.getX()+.5,center.getY(),center.getZ()+.5);
            step(f,1);
            check(WorkforceData.get(f.l).progress(f.v.getUUID(),Profession.FARMER.id()).xp()==xp+1,"more or fewer than one harvest");
            step(f,3);
            for(var at:BlockPos.betweenClosed(center.offset(-2,0,-2),center.offset(2,0,2))){
                check(f.l.getBlockState(at)==crop.getStateForAge(0),"neighbor crop changed: "+at);
                check(f.l.getBlockState(at.below()).is(Blocks.FARMLAND),"neighbor soil changed: "+at);
            }
        }
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=220,environment="residenciasaldeoes:batch/industry")
    public static void walking_farmer_harvests_only_target_wheat(GameTestHelper h){walkingHarvest(h,Blocks.WHEAT);}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=220,environment="residenciasaldeoes:batch/industry")
    public static void walking_farmer_harvests_only_target_carrots(GameTestHelper h){walkingHarvest(h,Blocks.CARROTS);}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=220,environment="residenciasaldeoes:batch/industry")
    public static void walking_farmer_harvests_only_target_potatoes(GameTestHelper h){walkingHarvest(h,Blocks.POTATOES);}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=220,environment="residenciasaldeoes:batch/industry")
    public static void walking_farmer_harvests_only_target_beetroot(GameTestHelper h){walkingHarvest(h,Blocks.BEETROOTS);}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=220,environment="residenciasaldeoes:batch/industry")
    public static void walking_farmer_harvests_only_target_melon(GameTestHelper h){walkingHarvest(h,Blocks.MELON);}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=220,environment="residenciasaldeoes:batch/industry")
    public static void walking_farmer_harvests_only_target_pumpkin(GameTestHelper h){walkingHarvest(h,Blocks.PUMPKIN);}

    private static void walkingHarvest(GameTestHelper h,Block kind){
        var f=fixture(h,Profession.FARMER);
        boolean regular=kind instanceof CropBlock;
        int height=regular?1:0;
        var target=regular?f.p.above(2):f.p.offset(-2,1,-2);
        var start=f.p.offset(2,1+height,2);
        for(var floor:BlockPos.betweenClosed(f.p.offset(-4,-1,-4),f.p.offset(4,-1,4))){
            f.l.setBlock(floor,Blocks.STONE.defaultBlockState(),3);
        }
        var soil=Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE,7);
        var crop=kind instanceof CropBlock selected?selected:(CropBlock)Blocks.WHEAT;
        var stem=target.east();
        for(var base:FarmerWork.zigzag(f.p,5)){
            var pos=base.above(height);
            if(pos.below().equals(f.p))continue;
            if(regular&&!base.below().equals(f.p))f.l.setBlock(base.below(),Blocks.STONE.defaultBlockState(),3);
            f.l.setBlock(pos.below(),soil,3);
            if(pos.equals(target)||pos.equals(stem)&&!regular)continue;
            f.l.setBlock(pos,crop.getStateForAge(0),3);
        }
        if(kind instanceof CropBlock){
            // This raised layer is above the water bucket's irrigation height.
            // Feed both edges with actual water so moisture is stable during the audit.
            for(int z:new int[]{-3,3}){
                var water=f.p.offset(0,1,z);
                f.l.setBlock(water.below(),Blocks.STONE.defaultBlockState(),3);
                f.l.setBlock(water,Blocks.WATER.defaultBlockState(),3);
            }
            f.l.setBlock(target,crop.getStateForAge(crop.getMaxAge()),3);
        }else{
            f.l.setBlock(target.below(),Blocks.DIRT.defaultBlockState(),3);
            f.l.setBlock(target,kind.defaultBlockState(),3);
            var attached=kind==Blocks.MELON?Blocks.ATTACHED_MELON_STEM:Blocks.ATTACHED_PUMPKIN_STEM;
            f.l.setBlock(stem,attached.defaultBlockState().setValue(AttachedStemBlock.FACING,Direction.WEST),3);
        }
        var before=new HashMap<BlockPos,BlockState>();
        for(var base:FarmerWork.zigzag(f.p,5)){
            var pos=base.above(height);
            before.put(pos,f.l.getBlockState(pos));
            before.put(pos.below(),f.l.getBlockState(pos.below()));
        }
        f.s.setItem(27,new ItemStack(Items.IRON_HOE));
        for(int i=0;i<4;i++)f.s.setItem(i,new ItemStack(List.of(Items.WHEAT_SEEDS,Items.CARROT,Items.POTATO,Items.BEETROOT_SEEDS).get(i),4));
        f.s.setItem(30,new ItemStack(Items.WATER_BUCKET));
        var from=Vec3.atBottomCenterOf(start);
        f.v.setPos(from.x,from.y,from.z);
        f.v.setNoAi(false);
        Runnable audit=()->{
            for(var entry:before.entrySet()){
                var pos=entry.getKey();
                if(pos.equals(target))continue;
                var actual=f.l.getBlockState(pos);
                if(!(kind instanceof CropBlock)&&pos.equals(stem)){
                    check(actual.is(kind==Blocks.MELON?Blocks.MELON_STEM:Blocks.PUMPKIN_STEM)
                        &&actual.getValue(StemBlock.AGE)==7,"fruit harvest damaged the mature stem");
                }else{
                    var expected=entry.getValue();
                    boolean naturalGrowth=expected.getBlock() instanceof CropBlock adjacent
                        &&actual.getBlock()==adjacent&&adjacent.getAge(actual)>=adjacent.getAge(expected);
                    if(actual!=expected&&!naturalGrowth)com.mojang.logging.LogUtils.getLogger().error(
                        "After harvest at {} by worker at {}, neighbor {} changed from {} to {}",
                        target,f.v.position(),pos,entry.getValue(),actual);
                    check(actual==expected||naturalGrowth,"harvest changed neighbor "+pos+" from "+entry.getValue()+" to "+actual);
                }
            }
        };
        var produce=kind==Blocks.WHEAT?Items.WHEAT:kind==Blocks.CARROTS?Items.CARROT:
            kind==Blocks.POTATOES?Items.POTATO:kind==Blocks.BEETROOTS?Items.BEETROOT:
            kind==Blocks.MELON?Items.MELON_SLICE:Items.PUMPKIN;
        var stock=new int[1];
        var actualDrops=new java.util.ArrayList<net.minecraft.world.entity.item.ItemEntity>();
        h.startSequence().thenWaitUntil(()->{
            check(WorkforceData.get(f.l).progress(f.v.getUUID(),Profession.FARMER.id()).xp()>0,"Farm worker has not harvested at "+f.v.position());
            check(f.v.distanceToSqr(from)>4,"harvest did not require walking");
            check(f.v.distanceToSqr(Vec3.atCenterOf(target))<3,"worker was not at the harvest target: "+f.v.position());
            if(regular)check(f.l.getBlockState(target).is(kind)&&!crop.isMaxAge(f.l.getBlockState(target)),
                "Selected crop was not harvested at "+target);
            com.mojang.logging.LogUtils.getLogger().info("Harvest target {} by worker at {}: {} -> {} ({} plot/soil states checked)",
                target,f.v.position(),before.get(target),f.l.getBlockState(target),before.size());
            audit.run();
            stock[0]=count(f,produce);
            actualDrops.addAll(f.l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                net.minecraft.world.phys.AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(target)).inflate(1),e->e.getItem().is(produce)));
            check(!actualDrops.isEmpty(),"no actual harvest drops at "+target);
        }).thenWaitUntil(()->{
            check(actualDrops.stream().noneMatch(net.minecraft.world.entity.item.ItemEntity::isAlive)
                &&count(f,produce)>stock[0],"worker did not collect the drops produced by harvest");
            audit.run();
        }).thenExecuteFor(15,audit).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void farmer_works_in_rain_and_pauses_in_thunder(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        f.s.setItem(27,new ItemStack(Items.IRON_HOE));
        f.s.setItem(0,new ItemStack(Items.WHEAT_SEEDS,4));
        var ripe=Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE,7);
        var at=crop(f,ripe);
        float rain=f.l.getRainLevel(1),thunder=f.l.getThunderLevel(1);
        try{
            f.l.setRainLevel(1);f.l.setThunderLevel(1);
            step(f,1);check(f.l.getBlockState(at)==ripe,"worked during thunder");
            f.l.setThunderLevel(0);
            step(f,1);check(f.l.getBlockState(at).is(Blocks.WHEAT)&&f.l.getBlockState(at).getValue(CropBlock.AGE)==0,"did not resume in ordinary rain");
        }finally{
            f.l.setRainLevel(rain);f.l.setThunderLevel(thunder);
        }
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=180,environment="residenciasaldeoes:batch/industry")
    public static void worker_walks_through_fence_gate_and_shuts_it(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        for(var floor:BlockPos.betweenClosed(f.p.offset(-4,0,-4),f.p.offset(4,0,4))){
            if(!floor.equals(f.p))f.l.setBlock(floor,Blocks.STONE.defaultBlockState(),3);
        }
        var gate=f.p.offset(-2,1,0);
        for(int x=-4;x<=4;x++){
            if(x!=-2)f.l.setBlock(f.p.offset(x,1,0),Blocks.OAK_FENCE.defaultBlockState(),3);
        }
        f.l.setBlock(gate,Blocks.OAK_FENCE_GATE.defaultBlockState(),3);
        var start=Vec3.atBottomCenterOf(gate.south(2));
        f.v.setPos(start.x,start.y,start.z);
        f.v.setNoAi(false);
        f.s.setItem(27,new ItemStack(Items.IRON_HOE));
        var crop=gate.north(2);
        f.l.setBlock(crop.below(),Blocks.FARMLAND.defaultBlockState(),3);
        f.l.setBlock(crop,Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE,7),3);
        h.startSequence().thenWaitUntil(()->check(f.l.getBlockState(gate).getValue(FenceGateBlock.OPEN),
            "worker has not opened the gate: position="+f.v.position()+" target="+f.v.getNavigation().getTargetPos()))
        .thenWaitUntil(()->{
            check(f.l.getBlockState(crop).getValue(CropBlock.AGE)==0,"farmer did not reach the crop behind the gate");
            check(f.v.getZ()<gate.getZ(),"farmer did not cross the gate");
            check(!f.l.getBlockState(gate).getValue(FenceGateBlock.OPEN),"gate did not close after passage");
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=220,environment="residenciasaldeoes:batch/kc179_shared_gate_interrupt")
    public static void fence_gate_waits_for_occupants_and_closes_even_if_the_worker_disappears(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(57344,0,45056));
        area.whenReady(h,()->{
            var f=fixture(h,Profession.COLLECTOR,0,area.offset,post->{});
            var gate=f.p.south(4).above();
            var manual=gate.east(3);
            for(var floor:BlockPos.betweenClosed(gate.offset(-2,-1,-2),manual.offset(2,-1,3)))
                f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
            f.l.setBlockAndUpdate(gate,Blocks.OAK_FENCE_GATE.defaultBlockState());
            f.l.setBlockAndUpdate(manual,Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.OPEN,true));
            f.v.setPos(Vec3.atBottomCenterOf(gate.south()));
            f.v.setNoAi(false);
            check(WorkerGates.openFenceGate(f.l,f.v,gate),"Collector could not open the gate");
            var other=IsolatedGameTestArea.spawnVillager(h,new BlockPos(8,3,12),area.offset);
            other.setPos(Vec3.atBottomCenterOf(gate));
            other.setNoAi(true);
            var nearby=penAnimal(f,net.minecraft.world.entity.EntityType.CHICKEN,gate.south().east().below());
            nearby.setNoAi(true);
            f.v.getNavigation().stop();
            f.v.discard();
            h.startSequence().thenIdle(35).thenExecute(()->{
                check(f.l.getBlockState(gate).getValue(FenceGateBlock.OPEN),"Gate closed on another villager");
                other.setPos(Vec3.atBottomCenterOf(gate.north(2)));
            }).thenWaitUntil(()->{
                check(!f.l.getBlockState(gate).getValue(FenceGateBlock.OPEN),"Interrupted opener left its gate open");
                check(f.l.getBlockState(manual).getValue(FenceGateBlock.OPEN),"Manually opened gate was modified");
                check(nearby.isAlive()&&other.isAlive(),"Gate closure harmed an occupant");
            }).thenExecute(area::release).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=200,environment="residenciasaldeoes:batch/industry")
    public static void farmer_flees_within_field_and_returns_to_work(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(249856,0,196608));
        area.whenReady(h,()->{
            var f=fixture(h,Profession.FARMER,30,area.offset,post->{});
            var home=ResidenceData.get(f.l).owner(f.v.getUUID()).pos;
            for(var pos:BlockPos.betweenClosed(f.p.offset(-9,0,-9),f.p.offset(9,0,9))){
                if(pos.equals(f.p)||pos.equals(home))continue;
                int distance=Math.max(Math.abs(pos.getX()-f.p.getX()),Math.abs(pos.getZ()-f.p.getZ()));
                f.l.setBlock(pos.below(Math.max(0,distance-7)),Blocks.STONE.defaultBlockState(),3);
            }
            // Exercise the local field retreat with the linked home inaccessible.
            // Other cases cover using the home when its route is available.
            for(var pos:BlockPos.betweenClosed(home.offset(-5,0,-5),home.offset(5,4,5)))
                if(Math.abs(pos.getX()-home.getX())==5||Math.abs(pos.getZ()-home.getZ())==5)
                    f.l.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
            var wheat=crop(f,Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE,7));
            var start=Vec3.atBottomCenterOf(f.p.south().above());
            f.v.setPos(start.x,start.y+.25,start.z);
            f.v.setNoAi(false);
            var zombie=net.minecraft.world.entity.EntityType.ZOMBIE.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            zombie.setNoAi(true);zombie.setInvulnerable(true);zombie.setPersistenceRequired();
            zombie.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.IRON_HELMET));
            zombie.setPos(start.x+1.5,start.y,start.z);zombie.setTarget(f.v);
            h.startSequence().thenWaitUntil(()->check(f.v.onGround(),"farmer has not settled on the field"))
            .thenExecute(()->{
                var retreat=f.v.getNavigation().createPath(f.p.south().west().above(),0);
                check(br.com.kraftcity.employment.ResidentThreats.safePath(f.v,zombie,retreat),
                    "The field retreat fixture has no clear retreat away from the zombie: worker="+f.v.position()
                    +" path="+(retreat==null?"none":retreat.getNodeCount()+" nodes, reached="+retreat.canReach()));
                check(!br.com.residenciasaldeoes.VillagerResidenceEvents.seekResidentialSafety(f.l,f.v,zombie),
                    "The field retreat fixture unexpectedly offered an accessible shelter");
                f.l.addFreshEntity(zombie);
                f.s.setItem(27,new ItemStack(Items.IRON_HOE));f.s.setItem(0,new ItemStack(Items.WHEAT_SEEDS,4));
            }).thenWaitUntil(()->check(Employment.fleeing(f.v),
                "worker did not detect zombie: worker="+f.v.position()+" zombie="+zombie.position()
                +" alive="+zombie.isAlive()+" target="+zombie.getTarget()))
            .thenWaitUntil(()->{
                var field=IndustrialWork.area(f.l,f.s);
                var route=f.v.getNavigation().getPath();
                check(field.contains(f.v.position().add(0,.125,0)),"worker fled beyond the field: start="+start
                    +" worker="+f.v.position()+" field="+field+" time="+f.l.getDayTime()
                    +" route="+(route==null?"none":route.getTarget()));
                check(f.v.distanceToSqr(start)>.9,"worker has not moved away from the zombie");
                check(f.l.getBlockState(wheat).getValue(CropBlock.AGE)==7,"harvest continued during danger");
            }).thenExecuteFor(10,()->{
                check(IndustrialWork.area(f.l,f.s).contains(f.v.position().add(0,.125,0)),"worker left the field during danger");
                check(f.l.getBlockState(wheat).getValue(CropBlock.AGE)==7,"harvest continued during danger");
            }).thenExecute(zombie::discard).thenWaitUntil(()->{
                check(!Employment.fleeing(f.v),"worker resumed before the danger expired");
                check(f.l.getBlockState(wheat).getValue(CropBlock.AGE)==0,"worker did not return to harvest");
        }).thenExecute(()->{f.v.discard();area.release();}).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=150,environment="residenciasaldeoes:batch/kc154_pressure")
    public static void shepherd_unloads_only_when_useful_stock_fills_in_daylight(GameTestHelper h){
        var f=fixture(h,Profession.SHEPHERD,32,post->{});
        buildWalkableFloor(f,ResidenceData.get(f.l).owner(f.v.getUUID()).pos);
        var destination=f.p.east(4).above();
        f.l.setBlockAndUpdate(destination,Blocks.BARREL.defaultBlockState());
        var barrel=(BarrelBlockEntity)f.l.getBlockEntity(destination);
        var identity=UUID.randomUUID();
        br.com.kraftcity.persistence.KraftBlockMetadata.get(barrel).store("KraftCityDiscardIdentity", net.minecraft.core.UUIDUtil.CODEC, identity);
        f.s.industry.store("discard_binding_id", net.minecraft.core.UUIDUtil.CODEC,identity);
        f.s.industry.putLong("discard_binding_pos",destination.asLong());
        for(int slot=0;slot<EmploymentData.COMMON;slot++)f.s.setItem(slot,new ItemStack(br.com.kraftcity.test.ForgeFixtures.wool(net.minecraft.world.item.DyeColor.WHITE).asItem(),64));
        f.s.setItem(0,new ItemStack(br.com.kraftcity.test.ForgeFixtures.wool(net.minecraft.world.item.DyeColor.WHITE).asItem(),63));
        f.s.setItem(27,new ItemStack(Items.SHEARS));
        f.s.setItem(28,new ItemStack(Items.WHEAT,4));
        f.v.setPos(Vec3.atBottomCenterOf(f.p.east().above()));
        f.v.setNoAi(false);
        h.startSequence().thenIdle(10).thenExecute(()->{
            check(barrel.isEmpty(),"partial output stack triggered a trip");
            check(count(f,br.com.kraftcity.test.ForgeFixtures.wool(net.minecraft.world.item.DyeColor.WHITE).asItem())==EmploymentData.COMMON*64-1,"partial stock changed before filling it");
            check(IndustrialWork.insert(f.s,new ItemStack(br.com.kraftcity.test.ForgeFixtures.wool(net.minecraft.world.item.DyeColor.WHITE).asItem()),true),"last piece did not fill the remaining space");
        }).thenWaitUntil(()->check(barrel.countItem(br.com.kraftcity.test.ForgeFixtures.wool(net.minecraft.world.item.DyeColor.WHITE).asItem())==EmploymentData.COMMON*64,"full stock did not reach the bound barrel"))
            .thenExecute(()->{
                check(count(f,br.com.kraftcity.test.ForgeFixtures.wool(net.minecraft.world.item.DyeColor.WHITE).asItem())==0&&f.s.getItem(27).is(Items.SHEARS)
                    &&f.s.getItem(28).getCount()==4,"closing removed professional tools or inputs");
                check(f.v.distanceToSqr(Vec3.atCenterOf(destination))<=2.73,"discard transferred remotely");
                f.v.setNoAi(true);
            }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=45,environment="residenciasaldeoes:batch/kc154_modded_supply")
    public static void bound_capability_supply_does_not_require_a_farmer(GameTestHelper h){
        var f=fixture(h,Profession.BUTCHER);
        var pos=f.p.east().above();
        var mod=new ModInventory();
        f.l.setBlock(pos,Blocks.BEACON.defaultBlockState(),3);
        mod.attach(f.l.getBlockEntity(pos));
        var tile=f.l.getBlockEntity(pos);
        var identity=UUID.randomUUID();
        br.com.kraftcity.persistence.KraftBlockMetadata.get(tile).store("KraftCityDiscardIdentity", net.minecraft.core.UUIDUtil.CODEC, identity);
        f.s.industry.store("discard_binding_id", net.minecraft.core.UUIDUtil.CODEC,identity);
        f.s.industry.putLong("discard_binding_pos",pos.asLong());
        for(var item:List.of(Items.BEEF,Items.MILK_BUCKET)){
            mod.set(new ItemStack(item));
            var handler=br.com.kraftcity.logistics.DiscardChests.supplyHandler(f.l,tile,f.v,f.s,Direction.EAST);
            check(handler!=null&&handler.extractItem(0,1,true).is(item),"butcher output unavailable on capability side");
        }
        check(br.com.kraftcity.logistics.DiscardChests.supplyHandler(f.l,tile,f.v,f.s,Direction.NORTH)==null,
            "sided capability was bypassed");
        f.s.industry.store("discard_binding_id", net.minecraft.core.UUIDUtil.CODEC,UUID.randomUUID());
        check(br.com.kraftcity.logistics.DiscardChests.supplyHandler(f.l,tile,f.v,f.s,Direction.EAST)==null,
            "stale chest identity was accepted");
        h.succeed();
    }

    @net.neoforged.fml.common.EventBusSubscriber(modid = "residenciasaldeoes")
    public static final class ModInventory {
        private static final java.util.Map<BlockEntity, ModInventory> HANDLERS = new java.util.WeakHashMap<>();
        final net.neoforged.neoforge.transfer.item.ItemStacksResourceHandler storage =
                new net.neoforged.neoforge.transfer.item.ItemStacksResourceHandler(1) {
                    @Override public boolean isValid(int slot, net.neoforged.neoforge.transfer.item.ItemResource resource) {
                        return resource.is(Items.CARROT);
                    }
                };
        private final net.neoforged.neoforge.transfer.item.ItemStacksResourceHandler rejectingFace =
                new net.neoforged.neoforge.transfer.item.ItemStacksResourceHandler(1) {
                    @Override public boolean isValid(int slot, net.neoforged.neoforge.transfer.item.ItemResource resource) {
                        return false;
                    }
                };

        @net.neoforged.bus.api.SubscribeEvent
        public static void register(net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent event) {
            event.registerBlockEntity(net.neoforged.neoforge.capabilities.Capabilities.Item.BLOCK,
                    net.minecraft.world.level.block.entity.BlockEntityType.BEACON, (tile, side) -> {
                        var fixture = HANDLERS.get(tile);
                        if (fixture == null) return null;
                        if (side == Direction.EAST) return fixture.storage;
                        return side == Direction.WEST ? fixture.rejectingFace : null;
                    });
        }

        void attach(BlockEntity tile) {
            HANDLERS.put(tile, this);
        }

        void set(ItemStack stack) {
            storage.set(0, net.neoforged.neoforge.transfer.item.ItemResource.of(stack), stack.getCount());
        }

        int count() {
            return storage.getAmountAsInt(0);
        }
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void farmer_discovers_sided_mod_inventory_and_reserves_ten_across_stacks(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        var pos=f.p.east().south();
        var mod=new ModInventory();
        f.l.setBlock(pos,Blocks.BEACON.defaultBlockState(),3);
        mod.attach(f.l.getBlockEntity(pos));
        f.s.setItem(0,new ItemStack(Items.CARROT,8));
        f.s.setItem(1,new ItemStack(Items.CARROT,7));
        f.s.setItem(2,new ItemStack(Items.STICK,3));
        f.s.setItem(3,new ItemStack(Items.BONE_MEAL,4));
        f.v.setPos(pos.getX()+1.5,pos.getY(),pos.getZ()+.5);
        IndustrialWork.deposit(f.l,f.s,f.v);
        check(mod.count()==5&&count(f,Items.CARROT)==10,"sided storage or combined reserve failed");
        check(count(f,Items.STICK)==3&&count(f,Items.BONE_MEAL)==4,"filter or functional input was ignored");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void farmer_plants_one_cane_only_with_real_water(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        f.s.setItem(27,new ItemStack(Items.IRON_HOE));
        var root=f.p.east().above();
        for(boolean virtual:new boolean[]{false,true}){
            f.l.setBlock(root,Blocks.AIR.defaultBlockState(),3);
            f.l.setBlock(root.below(2),Blocks.STONE.defaultBlockState(),3);
            f.l.setBlock(root.below(),Blocks.SAND.defaultBlockState(),3);
            f.l.setBlock(root.below().south(),virtual?Blocks.STONE.defaultBlockState():Blocks.WATER.defaultBlockState(),3);
            f.s.setItem(30,virtual?new ItemStack(Items.WATER_BUCKET):ItemStack.EMPTY);
            f.s.setItem(0,new ItemStack(Items.SUGAR_CANE,2));
            f.v.setPos(root.getX()+.5,root.getY(),root.getZ()+.5);
            step(f,1);
            check(f.l.getBlockState(root).is(Blocks.SUGAR_CANE)==!virtual&&count(f,Items.SUGAR_CANE)==(virtual?2:1),"cane planting failed, virtual="+virtual);
        }
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void farmer_collects_before_harvest_and_harvests_before_sowing(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        f.s.setItem(27,new ItemStack(Items.IRON_HOE));f.s.setItem(0,new ItemStack(Items.WHEAT_SEEDS,4));
        var wheat=crop(f,Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE,7));
        var empty=wheat.south();
        f.l.setBlock(empty.below(),Blocks.FARMLAND.defaultBlockState(),3);
        var item=new net.minecraft.world.entity.item.ItemEntity(f.l,f.v.getX(),f.v.getY(),f.v.getZ(),new ItemStack(Items.WHEAT));
        f.l.addFreshEntity(item);
        step(f,1);
        check(!item.isAlive()&&count(f,Items.WHEAT)==1&&f.l.getBlockState(wheat).getValue(CropBlock.AGE)==7,"harvest outranked pickup");
        step(f,1);
        check(f.l.getBlockState(wheat).getValue(CropBlock.AGE)==0&&f.l.getBlockState(empty).isAir(),"sowing outranked harvest");
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=500,environment="residenciasaldeoes:batch/farmer_night_lifecycle")
    public static void farmer_discards_carrots_then_sleeps_until_dawn(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        var home=ResidenceData.get(f.l).owner(f.v.getUUID()).pos;
        buildWalkableFloor(f, home);
        var bed=home.east(2).above();
        var state=br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).defaultBlockState().setValue(BedBlock.FACING,Direction.EAST);
        f.l.setBlock(bed.west(),state.setValue(BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.FOOT),3);
        f.l.setBlock(bed,state.setValue(BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.HEAD),3);
        var chestPos=f.p.east(4).above();
        f.l.setBlock(chestPos,Blocks.CHEST.defaultBlockState(),3);
        var chest=(ChestBlockEntity)f.l.getBlockEntity(chestPos);
        f.s.setItem(0,new ItemStack(Items.CARROT,15));
        var ripe=crop(f,((CropBlock)Blocks.WHEAT).getStateForAge(7));
        var start=Vec3.atBottomCenterOf(f.p.south().above());
        f.v.setPos(start.x,start.y,start.z);
        f.s.setItem(27,new ItemStack(Items.IRON_HOE));
        f.v.setNoAi(false);
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 12000);
        h.startSequence().thenWaitUntil(()->{
            check(chest.countItem(Items.CARROT)==5&&count(f,Items.CARROT)==10,
                "Farmer did not discard five surplus carrots during Sunset");
            check(!f.v.isSleeping(),"Farmer fell asleep during Sunset");
        }).thenExecute(()->br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 13000)).thenWaitUntil(()->{
            check(f.v.getSleepingPos().filter(bed::equals).isPresent(),"waiting for actual bed sleep, worker at "+f.v.position()
                +" target "+f.v.getNavigation().getTargetPos()+" claim "+ResidenceData.get(f.l).bedClaim(f.v.getUUID()));
            check(chest.countItem(Items.CARROT)==5&&count(f,Items.CARROT)==10,"farmer slept before discarding carrots: chest="+chest.countItem(Items.CARROT)+" stock="+count(f,Items.CARROT)
                +" checked day="+f.s.industry.getLongOr("farmer_discard_day", 0L));
        }).thenExecuteFor(35,()->{
            check(f.v.isSleeping(),"farmer woke during the night");
            check(f.l.getBlockState(ripe).getValue(CropBlock.AGE)==7,"harvest during rest");
        }).thenExecute(()->br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 23000)).thenWaitUntil(()->{
            check(!f.v.isSleeping(),"farmer still sleeping at dawn");
            check(f.l.getBlockState(ripe).getValue(CropBlock.AGE)<7,"farmer did not resume work");
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1500,environment="residenciasaldeoes:batch/kc175_farmer_multiday")
    public static void farmer_repeats_discard_sleep_and_harvest_over_three_days(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        var home=ResidenceData.get(f.l).owner(f.v.getUUID()).pos;
        buildWalkableFloor(f,home);
        var bed=placeBed(f.l,home.east(2).above());
        var barrel=bindOverlapBarrel(f.l,f.s,f.p.east(4).above());
        var wheat=crop(f,Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE,7));
        var hoe=new ItemStack(Items.IRON_HOE);
        f.s.setItem(EmploymentData.TOOL,hoe);
        f.s.setItem(0,new ItemStack(Items.WHEAT_SEEDS,10));
        f.v.setNoAi(false);
        var sequence=h.startSequence();
        for(int day=0;day<3;day++){
            int completed=day+1;
            sequence.thenWaitUntil(()->{
                check(f.l.getBlockState(wheat).is(Blocks.WHEAT)&&f.l.getBlockState(wheat).getValue(CropBlock.AGE)<7,
                    "Daily ripe wheat was not harvested and replanted on day "+completed+" at "+f.v.position());
                check(WorkforceData.get(f.l).progress(f.v.getUUID(),Profession.FARMER.id()).xp()==completed,
                    "Harvest XP did not advance exactly once");
                check(EmploymentData.get(f.l).assigned(f.v.getUUID())==f.s
                        &&4*hoe.getDamageValue()+br.com.kraftcity.persistence.ItemMetadata.copyOrEmpty(hoe).getIntOr("KraftCityWearQuarters", 0)==6*completed,
                    "Failed to retain the worker, workstation, or tool history");
            }).thenExecute(()->{
                check(IndustrialWork.insert(f.s,new ItemStack(Items.CARROT,15-count(f,Items.CARROT)),true),
                    "Fixture could not top up carrots for the evening discard");
                br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 12000+24000L*(completed-1));
            }).thenWaitUntil(()->{
                check(barrel.countItem(Items.CARROT)==5*completed,"Sunset delivery did not reach the barrel");
            }).thenExecute(()->br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 13000+24000L*(completed-1))).thenWaitUntil(()->{
                check(f.v.getSleepingPos().filter(bed::equals).isPresent(),"Did not return to bed on day "+completed);
                check(barrel.countItem(Items.CARROT)==5*completed&&f.s.countItem(Items.CARROT)==10,
                    "Evening discard on day "+completed+" put "+barrel.countItem(Items.CARROT)+" in the barrel and kept "+count(f,Items.CARROT));
            }).thenExecute(()->{
                if(completed<3){
                    f.l.setBlockAndUpdate(wheat,Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE,7));
                    br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 24000L*completed+1000);
                }
            });
        }
        sequence.thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=550,environment="residenciasaldeoes:batch/farmer_blocked_home_recovery")
    public static void stranded_farmer_waits_for_a_real_route_to_the_bed(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        var homes=ResidenceData.get(f.l);
        var home=homes.owner(f.v.getUUID()).pos;
        buildWalkableFloor(f,home);
        var bed=placeBed(f.l,home.east(2).above());
        var feet=f.p.above();
        for(var dir:Direction.Plane.HORIZONTAL){
            f.l.setBlockAndUpdate(feet.relative(dir),Blocks.STONE.defaultBlockState());
            f.l.setBlockAndUpdate(feet.relative(dir).above(),Blocks.STONE.defaultBlockState());
        }
        f.l.setBlockAndUpdate(feet.above(2),Blocks.STONE.defaultBlockState());
        var start=Vec3.atBottomCenterOf(feet);
        f.v.setPos(start.x,start.y,start.z);
        f.v.setNoAi(false);
        f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.IRON_HOE));
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 13000);
        h.startSequence().thenExecuteFor(320,()->{
            check(f.v.position().distanceToSqr(start)<4&&!f.v.isSleeping(),"The closed route was bypassed");
        }).thenExecute(()->{
            f.l.removeBlock(feet.north(),false);
            f.l.removeBlock(feet.north().above(),false);
        }).thenWaitUntil(()->{
            check(f.v.getSleepingPos().filter(bed::equals).isPresent(),"Waiting for physical residential return after opening the passage");
        }).thenExecute(()->check(EmploymentData.get(f.l).assigned(f.v.getUUID())==f.s
            &&f.s.getItem(EmploymentData.TOOL).is(Items.IRON_HOE)&&homes.owner(f.v.getUUID()).pos.equals(home),
            "Emergency recovery changed profession, home or tools")).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=850,environment="residenciasaldeoes:batch/farmer_long_home_return_20")
    public static void farmer_discards_and_walks_twenty_blocks_home(GameTestHelper h){verifyLongHomeReturn(h,20,32);}

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=850,environment="residenciasaldeoes:batch/farmer_long_home_return_45")
    public static void farmer_discards_and_walks_forty_five_blocks_home(GameTestHelper h){verifyLongHomeReturn(h,45,40);}

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=850,environment="residenciasaldeoes:batch/farmer_long_home_return_64")
    public static void farmer_discards_and_walks_sixty_four_blocks_home(GameTestHelper h){verifyLongHomeReturn(h,64,48);}

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=850,environment="residenciasaldeoes:batch/farmer_long_home_return_90")
    public static void farmer_discards_and_walks_ninety_blocks_home(GameTestHelper h){verifyLongHomeReturn(h,90,56);}

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=850,environment="residenciasaldeoes:batch/farmer_long_home_return_100")
    public static void farmer_discards_and_walks_to_linked_home_a_hundred_blocks_away(GameTestHelper h){verifyLongHomeReturn(h,100,64);}

    private static void verifyLongHomeReturn(GameTestHelper h,int distance,int height){
        verifyLongHomeReturn(h,distance,height,Profession.FARMER);
    }

    private static void verifyLongHomeReturn(GameTestHelper h,int distance,int height,Profession profession){
        var post=h.absolutePos(new BlockPos(8,2,8)).above(height);
        var area=new IsolatedGameTestArea(h,BlockPos.ZERO);
        area.include(post.west(distance).offset(-4,0,-4),post.offset(3,0,4));
        area.whenReady(h,()->runLongHomeReturn(h,post,distance,profession));
    }

    private static void runLongHomeReturn(GameTestHelper h,BlockPos post,int distance,Profession profession){
        var level=h.getLevel();
        var home=post.west(distance);
        for(var pos:BlockPos.betweenClosed(home.offset(-4,0,-4),post.offset(3,0,4))){
            level.setBlockAndUpdate(pos,Blocks.SEA_LANTERN.defaultBlockState());
            for(int y=1;y<=3;y++)level.setBlockAndUpdate(pos.above(y),Blocks.AIR.defaultBlockState());
        }
        level.setBlockAndUpdate(home,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
        ((br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)level.getBlockEntity(home)).setDimensions(9, 9);
        var bed=placeBed(level,home.east(2).above());
        level.setBlockAndUpdate(post,WorkModule.INDUSTRIAL.get().defaultBlockState());
        var station=((WorkBlockEntity)level.getBlockEntity(post)).station();
        var worker=net.minecraft.world.entity.EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        var start=Vec3.atBottomCenterOf(post.above());
        worker.setPos(start.x,start.y,start.z);
        level.addFreshEntity(worker);
        worker.setAge(0);
        check(ResidenceData.get(level).link(level,home,worker).equals("ok"),"Long-range home link failed");
        var employer=WorkerActor.get(level,new GameProfile(UUID.randomUUID(),"LongFarmRoute"));
        employer.setPos(worker.getX(),worker.getY(),worker.getZ());
        station.setItem(31,new ItemStack(Items.EMERALD,EmploymentConfig.cost(Profession.Sector.INDUSTRIAL)));
        check(Employment.hire(employer,station,worker.getUUID(),profession).equals("ok"),"Long-range hire failed");
        var target=post.north().above();
        level.setBlockAndUpdate(target,Blocks.BARREL.defaultBlockState());
        var barrel=(BarrelBlockEntity)level.getBlockEntity(target);
        station.setItem(0,new ItemStack(Items.COBBLESTONE,3));
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 12000);
        var previous=new Vec3[]{worker.position()};
        h.startSequence().thenWaitUntil(()->check(barrel.countItem(Items.COBBLESTONE)==3,"No twilight discard"))
            .thenExecute(()->br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 13000))
            .thenWaitUntil(()->{
                var current=worker.position();
                if(!worker.isSleeping()&&current.distanceToSqr(previous[0])>300
                    &&Math.abs(current.x-previous[0].x)>30)check(false,"Worker skipped the long path");
                if(current.distanceToSqr(previous[0])>1)previous[0]=current;
                check(worker.getSleepingPos().filter(bed::equals).isPresent(),"Long walk still in progress at "+worker.position()+" bed="+bed+" state="+level.getBlockState(bed)
                    +" claim="+ResidenceData.get(level).bedClaim(worker.getUUID())+" target="+worker.getNavigation().getTargetPos()
                    +" done="+worker.getNavigation().isDone()+" homeSize="+ResidenceData.get(level).owner(worker.getUUID()).size);
            }).thenExecute(()->check(station.getItem(0).isEmpty()&&ResidenceData.get(level).owner(worker.getUUID()).pos.equals(home),
                "Long return altered the link or inventory")).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=500,environment="residenciasaldeoes:batch/farmer_natural_twilight")
    public static void blocked_and_full_discard_do_not_delay_bed_or_break_next_route(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        var home=ResidenceData.get(f.l).owner(f.v.getUUID()).pos;
        buildWalkableFloor(f,home);
        var bed=home.east(2).above();
        var state=br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).defaultBlockState().setValue(BedBlock.FACING,Direction.EAST);
        f.l.setBlock(bed.west(),state.setValue(BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.FOOT),3);
        f.l.setBlock(bed,state.setValue(BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.HEAD),3);
        var blocked=f.p.east(4).above();
        f.l.setBlock(blocked,Blocks.BARREL.defaultBlockState(),3);
        for(var side:Direction.Plane.HORIZONTAL){
            f.l.setBlock(blocked.relative(side),Blocks.STONE.defaultBlockState(),3);
            f.l.setBlock(blocked.relative(side).above(),Blocks.STONE.defaultBlockState(),3);
        }
        var fullPos=f.p.south(4).above();
        f.l.setBlock(fullPos,Blocks.BARREL.defaultBlockState(),3);
        var full=(BarrelBlockEntity)f.l.getBlockEntity(fullPos);
        for(int i=0;i<full.getContainerSize();i++)full.setItem(i,new ItemStack(Items.COBBLESTONE,64));
        f.s.setItem(0,new ItemStack(Items.CARROT,15));
        f.s.setItem(27,new ItemStack(Items.IRON_HOE));
        var ripe=crop(f,((CropBlock)Blocks.WHEAT).getStateForAge(7));
        var start=Vec3.atBottomCenterOf(blocked.east(2));
        f.v.setPos(start.x,start.y,start.z);
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 11999);
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(()->check(f.s.industry.getLongOr("farmer_discard_day", 0L)>0,"Twilight did not start closing"))
            .thenExecute(()->br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 13001))
            .thenWaitUntil(()->{
                check(f.v.getSleepingPos().filter(bed::equals).isPresent(),"worker never reached bed after inaccessible discard");
                check(count(f,Items.CARROT)==15,"discard lost carrots");
            }).thenExecute(()->br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 23000)).thenWaitUntil(()->{
                check(!f.v.isSleeping()&&f.l.getBlockState(ripe).getValue(CropBlock.AGE)<7,
                    "worker did not resume farming after failed discard");
            }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=300,environment="residenciasaldeoes:batch/worker_bed_builder")
    public static void builder_walks_to_registered_residential_bed(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(-16384,0,8192));
        area.whenReady(h,()->workerSleeps(h,Profession.BUILDER,area.offset,area::release));
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=300,environment="residenciasaldeoes:batch/worker_bed_breeder")
    public static void breeder_leaves_at_sunset_and_sleeps_in_the_registered_bed(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(-16384,0,12288));
        area.whenReady(h,()->workerSleeps(h,Profession.BREEDER,area.offset,area::release));
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=300,environment="residenciasaldeoes:batch/worker_bed_commerce")
    public static void baker_walks_to_registered_residential_bed(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(16384,0,-8192));
        area.whenReady(h,()->workerSleeps(h,Profession.BAKER,area.offset,area::release));
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=220,environment="residenciasaldeoes:batch/worker_bed_blocked_route_retry")
    public static void worker_keeps_reserved_bed_and_sleeps_after_wall_opens(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(-32768,0,8192));
        area.whenReady(h,()->{
            var f=fixture(h,Profession.BAKER,0,area.offset,post->{});
            var data=ResidenceData.get(f.l);
            var home=data.owner(f.v.getUUID()).pos;
            buildWalkableFloor(f,home);
            var bed=placeBed(f.l,home.east(3).above());
            var obstruction=new ArrayList<BlockPos>();
            for(var block:BlockPos.betweenClosed(bed.offset(-2,0,-1),bed.offset(1,1,1))){
                if(block.equals(bed)||block.equals(bed.west()))continue;
                obstruction.add(block.immutable());
                f.l.setBlockAndUpdate(block,Blocks.STONE.defaultBlockState());
            }
            check(data.reserveBed(f.v.getUUID(),f.l.dimension(),home,bed),"Could not reserve test bed");
            f.v.setPos(Vec3.atBottomCenterOf(home.west(2).above()));
            f.v.setNoAi(false);
            br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 13001);
            h.startSequence().thenExecuteFor(30,()->{
                check(!f.v.isSleeping(),"Worker slept through the wall");
                check(data.ownsBed(f.l.dimension(),bed,f.v.getUUID()),"Blocked route released the bed");
            }).thenExecute(()->{
                for(var block:obstruction)f.l.removeBlock(block,false);
            }).thenWaitUntil(()->{
                check(f.v.getSleepingPos().filter(bed::equals).isPresent(),"Worker did not retry after the obstruction was removed"
                        +" at "+f.v.position()+", target="+f.v.getNavigation().getTargetPos()+", age="+f.v.tickCount
                        +", bed="+bed+", phase="+f.l.getDayTime()+", reserved="+data.ownsBed(f.l.dimension(),bed,f.v.getUUID()));
                check(data.ownsBed(f.l.dimension(),bed,f.v.getUUID()),"Recovered route lost the bed");
            }).thenExecute(()->{
                br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 1000);
                area.release();
            }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=300,environment="residenciasaldeoes:batch/worker_bed_military")
    public static void off_duty_soldier_walks_to_registered_residential_bed(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(16384,0,8192));
        area.whenReady(h,()->workerSleeps(h,Profession.SOLDIER,area.offset,area::release));
    }

    private static void workerSleeps(GameTestHelper h,Profession profession,BlockPos offset,Runnable cleanup){
        var f=fixture(h,profession,0,offset,post->{});
        var home=ResidenceData.get(f.l).owner(f.v.getUUID()).pos;
        buildWalkableFloor(f,home);
        var head=home.east(2).above();
        var bed=br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).defaultBlockState().setValue(BedBlock.FACING,Direction.EAST);
        f.l.setBlock(head.west(),bed.setValue(BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.FOOT),3);
        f.l.setBlock(head,bed.setValue(BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.HEAD),3);
        var start=Vec3.atBottomCenterOf(f.p.south().above());
        f.v.setPos(start.x,start.y,start.z);
        f.v.setNoAi(false);
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 12001);
        h.startSequence().thenWaitUntil(()->{
            check(f.v.position().distanceToSqr(start)>1,"Worker did not begin returning during Sunset");
            check(f.l.getDayTime()<13000&&!f.v.isSleeping(),"Worker slept before Night");
        }).thenExecute(()->br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 13001)).thenWaitUntil(()->{
            check(f.v.getSleepingPos().filter(head::equals).isPresent(),profession+" has not reached bed "+head
                +" from "+f.v.position()+" (entityTicks="+f.v.tickCount+", navigation="+f.v.getNavigation().getTargetPos()
                +", time="+f.l.getDayTime()+", rest="+br.com.residenciasaldeoes.VillagerResidenceEvents.ownsWorkerRest(f.v)
                +", ground="+f.v.onGround()+", data="+f.v.getPersistentData()+")");
            check(f.l.getBlockState(head).getValue(BedBlock.OCCUPIED),"registered bed not occupied");
        }).thenExecuteFor(20,()->check(f.v.isSleeping(),profession+" is not staying asleep"))
            .thenExecute(()->br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 23000))
            .thenWaitUntil(()->check(!f.v.isSleeping(),profession+" did not wake at dawn")).thenExecute(cleanup).thenSucceed();
    }

    private static void buildWalkableFloor(F f,BlockPos home){
        for(var floor:BlockPos.betweenClosed(home.offset(-4,0,-4),f.p.offset(6,0,6))){
            if(floor.equals(home)||floor.equals(f.p))continue;
            // Lighting gives the navigation and rest scenarios a deterministic field
            // while the separate threat test continues to exercise real zombies.
            boolean lamp=Math.floorMod(floor.getX(),4)==0&&Math.floorMod(floor.getZ(),4)==0;
            f.l.setBlock(floor,(lamp?Blocks.SEA_LANTERN:Blocks.STONE).defaultBlockState(),3);
        }
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=220,environment="residenciasaldeoes:batch/industry")
    public static void farmer_jumps_physically_on_only_one_empty_cell_beside_mature_stem(GameTestHelper h){
        exerciseFarmerFruitSoil(h,false);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=220,environment="residenciasaldeoes:batch/farmer_fruit_soil_edge")
    public static void farmer_centers_the_jump_when_the_farmland_borders_a_full_height_block(GameTestHelper h){
        exerciseFarmerFruitSoil(h,true);
    }

    private static void exerciseFarmerFruitSoil(GameTestHelper h,boolean startsAtEdge){
        var f=fixture(h,Profession.FARMER);
        buildWalkableFloor(f,ResidenceData.get(f.l).owner(f.v.getUUID()).pos);
        var stem=f.p.offset(-2,1,0);
        var empty=stem.north();
        var neighbor=stem.south();
        var soil=Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE,7);
        f.l.setBlockAndUpdate(stem.west(3).below(),Blocks.WATER.defaultBlockState());
        for(var pos:List.of(stem,empty,neighbor))f.l.setBlock(pos.below(),soil,3);
        var mature=Blocks.MELON_STEM.defaultBlockState().setValue(StemBlock.AGE,7);
        var crop=Blocks.CARROTS.defaultBlockState();
        f.l.setBlock(stem,mature,3);
        f.l.setBlock(neighbor,crop,3);
        var start=Vec3.atBottomCenterOf(f.p.east(2).north(2).above());
        if (startsAtEdge) {
            f.l.setBlock(empty.west().below(),Blocks.STONE.defaultBlockState(),3);
            start=Vec3.atBottomCenterOf(empty).add(-.45,0,0);
        }
        f.v.setPos(start.x,start.y,start.z);
        f.s.setItem(27,new ItemStack(Items.IRON_HOE));
        f.s.setItem(30,new ItemStack(Items.WATER_BUCKET));
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(()->{
            check(!f.v.onGround()&&f.v.getY()>empty.getY()+.3&&f.v.getX()>=empty.getX()
                &&f.v.getX()<empty.getX()+1&&f.v.getZ()>=empty.getZ()&&f.v.getZ()<empty.getZ()+1,"waiting for physical jump");
        }).thenWaitUntil(()->{
            check(f.l.getBlockState(empty.below()).is(Blocks.DIRT),"jump did not convert the selected cell");
            check(f.l.getBlockState(neighbor.below())==soil&&f.l.getBlockState(neighbor).is(Blocks.CARROTS),
                "jump damaged adjacent crop/soil: "+f.l.getBlockState(neighbor)+" on "+f.l.getBlockState(neighbor.below()));
            check(f.l.getBlockState(stem).is(Blocks.MELON_STEM),"jump damaged the stem");
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=160,environment="residenciasaldeoes:batch/industry")
    public static void idle_visitor_leaves_occupied_field_while_farmer_stays(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        buildWalkableFloor(f,ResidenceData.get(f.l).owner(f.v.getUUID()).pos);
        var visitor=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        var start=Vec3.atBottomCenterOf(f.p.west().above());
        visitor.setPos(start.x,start.y,start.z);
        f.l.addFreshEntity(visitor);
        var bounds=IndustrialWork.area(f.l,f.s);
        check(bounds.contains(visitor.position()),"visitor did not start inside");
        var ownerStart=Vec3.atBottomCenterOf(f.p.south().above());
        f.v.setPos(ownerStart.x,ownerStart.y,ownerStart.z);
        f.v.setNoAi(false);
        h.succeedWhen(()->{
            check(!bounds.contains(visitor.position().add(0,.125,0)),"visitor has not left at "+visitor.position());
            check(bounds.contains(f.v.position().add(0,.125,0)),"worker was displaced from the field");
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=160,environment="residenciasaldeoes:batch/workplace_overlap")
    public static void another_worker_leaves_foreign_field_but_can_idle_in_its_overlap(GameTestHelper h){
        // Nearby batches leave active posts that can eliminate every legal exit from the field.
        var area=new IsolatedGameTestArea(h,new BlockPos(19456,0,19456));
        area.whenReady(h,()->{
            var f=fixture(h,Profession.FARMER,0,area.offset,post->{});
            // A previous weather scenario can leave rain interpolating after the sky is cleared.
            // This fixture observes daytime workplace boundaries without a shelter order.
            f.l.setRainLevel(0);
            f.l.setThunderLevel(0);
            var home=ResidenceData.get(f.l).owner(f.v.getUUID()).pos;
            buildWalkableFloor(f,home);
            // A 15-block bakery centered here overlaps the east side of the field.
            var workplace=f.p.east(6);
            f.l.setBlock(workplace,WorkModule.COMMERCIAL.get().defaultBlockState(),3);
            var baker=((WorkBlockEntity)f.l.getBlockEntity(workplace)).station();
            var guest=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            var start=Vec3.atBottomCenterOf(f.p.west(2).above());
            guest.setPos(start.x,start.y,start.z);
            check(f.l.addFreshEntity(guest),"could not spawn the visiting baker");
            check(ResidenceData.get(f.l).link(f.l,home,guest).equals("ok"),"link guest to existing home");
            var player=WorkerActor.get(f.l,new GameProfile(UUID.randomUUID(),"WorkplaceVisitTest"));
            player.setPos(Vec3.atBottomCenterOf(workplace.south()));
            baker.setItem(31,new ItemStack(Items.EMERALD,EmploymentConfig.cost(Profession.Sector.COMMERCIAL)));
            check(Employment.hire(player,baker,guest.getUUID(),Profession.BAKER).equals("ok"),"hire visiting baker");
            // A removed recipe pauses production and supply runs, so the test
            // observes the idle worker even with other test batches' stock loaded.
            baker.commerce.putString("recipe","residenciasaldeoes:removed_fixture_recipe");
            baker.setChanged();
            var farmArea=IndustrialWork.area(f.l,f.s);
            var bakeryArea=IndustrialWork.area(f.l,baker);
            var overlap=Vec3.atBottomCenterOf(f.p.east(2).above());
            check(farmArea.contains(start)&&!bakeryArea.contains(start)&&farmArea.contains(overlap)&&bakeryArea.contains(overlap),
                "fixture did not establish exclusive and overlapping areas");
            h.startSequence().thenWaitUntil(()->check(!farmArea.contains(guest.position()),"baker did not vacate the field at "+guest.position()+" target="+guest.getNavigation().getTargetPos()))
                .thenExecute(()->{
                    guest.getNavigation().stop();
                    guest.setPos(overlap.x,overlap.y,overlap.z);
                    guest.setDeltaMovement(Vec3.ZERO);
                    guest.getMoveControl().setWantedPosition(overlap.x,overlap.y,overlap.z,0);
                }).thenExecuteFor(30,()->{
                    var feet=guest.position().add(0,.125,0);
                    check(farmArea.contains(feet)&&bakeryArea.contains(feet)&&!WorkplaceVisits.leaving(guest),
                        "authorized worker left overlap at "+guest.position()+" navigation "+guest.getNavigation().getTargetPos()
                        +" commercial state "+baker.commerce.getStringOr("status", ""));
                }).thenExecute(()->{
                    guest.discard();
                    f.v.discard();
                    area.release();
                }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=280,environment="residenciasaldeoes:batch/farmer_forge_closing")
    public static void farmer_walks_to_sided_forge_inventory_to_discard_at_twilight(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        buildWalkableFloor(f,ResidenceData.get(f.l).owner(f.v.getUUID()).pos);
        var pos=f.p.east(4).above();
        var mod=new ModInventory();
        f.l.setBlock(pos,Blocks.BEACON.defaultBlockState(),3);
        mod.attach(f.l.getBlockEntity(pos));
        f.s.setItem(0,new ItemStack(Items.CARROT,15));
        var start=Vec3.atBottomCenterOf(f.p.south().above());
        f.v.setPos(start.x,start.y,start.z);
        f.v.setNoAi(false);
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 11999);
        h.startSequence().thenWaitUntil(()->{
            check(mod.count()==5&&count(f,Items.CARROT)==10,"waiting for Forge discard");
            check(f.v.getX()>pos.getX()+1&&f.v.distanceToSqr(start)>9,"discard without reaching the accessible side");
        }).thenExecute(()->br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 1000)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=300,environment="residenciasaldeoes:batch/forge_partial_after_obstacle")
    public static void farmer_walks_around_rejecting_face_and_preserves_unaccepted_excess(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        buildWalkableFloor(f,ResidenceData.get(f.l).owner(f.v.getUUID()).pos);
        var pos=f.p.east(4).above();
        var mod=new ModInventory();
        mod.set(new ItemStack(Items.CARROT,62));
        f.l.setBlock(pos,Blocks.BEACON.defaultBlockState(),3);
        mod.attach(f.l.getBlockEntity(pos));
        f.l.setBlock(pos.west(),Blocks.STONE.defaultBlockState(),3);
        f.l.setBlock(pos.west().above(),Blocks.STONE.defaultBlockState(),3);
        f.s.setItem(0,new ItemStack(Items.CARROT,15));
        f.s.setItem(1,new ItemStack(Items.STICK,3));
        var start=Vec3.atBottomCenterOf(f.p.south().above());
        f.v.setPos(start.x,start.y,start.z);
        f.v.setNoAi(false);
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 12001);
        h.startSequence().thenWaitUntil(()->{
            check(mod.count()==64,"waiting for partial insertion from east");
            check(count(f,Items.CARROT)==13&&count(f,Items.STICK)==3,"partial acceptance lost or duplicated items");
            check(f.v.getX()>pos.getX()+1,"farmer did not walk around the blocked side");
        }).thenExecute(()->br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 1000)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100,environment="residenciasaldeoes:batch/industry")
    public static void falling_visitor_cannot_destroy_a_crop_in_an_occupied_field(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        var crop=crop(f,Blocks.CARROTS.defaultBlockState());
        var control=crop.south(4);
        f.v.setPos(f.p.getX()+.5,f.p.getY()+1,f.p.getZ()-1.5);
        f.l.setBlock(crop.below(2),Blocks.STONE.defaultBlockState(),3);
        f.l.setBlock(control.below(2),Blocks.STONE.defaultBlockState(),3);
        f.l.setBlock(control.below(),Blocks.FARMLAND.defaultBlockState(),3);
        f.l.setBlock(control,Blocks.CARROTS.defaultBlockState(),3);
        var visitors=new ArrayList<Villager>();
        for(var pos:List.of(crop,control)){
            var center=Vec3.atBottomCenterOf(pos);
            var villager=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            villager.setPos(center.x,center.y+5,center.z);
            villager.setDeltaMovement(0,-.5,0);
            f.l.addFreshEntity(villager);
            visitors.add(villager);
        }
        h.startSequence().thenWaitUntil(()->check(visitors.stream().allMatch(v->v.getY()<=crop.getY()+.1),
                "visitors have not landed: "+visitors.stream().map(Villager::position).toList()))
            .thenExecute(()->{
                var soil=f.l.getBlockState(crop.below());
                var result=f.l.getBlockState(crop);
                com.mojang.logging.LogUtils.getLogger().info("Villager landings at {} and {}, farmer at {}, protected plot {}/{} and control {}/{}",
                    visitors.get(0).position(),visitors.get(1).position(),f.v.position(),soil,result,
                    f.l.getBlockState(control.below()),f.l.getBlockState(control));
                check(soil.is(Blocks.FARMLAND)&&result.is(Blocks.CARROTS),"physical visitor fall damaged the plot");
                check(f.l.getBlockState(control.below()).is(Blocks.DIRT)&&f.l.getBlockState(control).isAir(),
                    "Control fall did not reproduce soil conversion and loss of the crop above");
            }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=420,environment="residenciasaldeoes:batch/farmer_water_at_night")
    public static void farmer_climbs_out_of_flowing_channel_and_sleeps(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        var home=ResidenceData.get(f.l).owner(f.v.getUUID()).pos;
        buildWalkableFloor(f,home);
        var bed=placeBed(f.l,home.east(2).above());
        var source=f.p.east().south();
        for(int n=0;n<3;n++){
            var channel=source.south(n);
            f.l.setBlock(channel.below(),Blocks.STONE.defaultBlockState(),3);
            f.l.setBlock(channel,Blocks.AIR.defaultBlockState(),3);
        }
        f.l.setBlock(source,Blocks.WATER.defaultBlockState(),3);
        h.startSequence().thenWaitUntil(()->check(f.l.getFluidState(source.south(2)).is(net.minecraft.tags.FluidTags.WATER),
            "water source did not feed both lower cells")).thenExecute(()->{
            var center=Vec3.atBottomCenterOf(source.south());
            f.v.setPos(center.x,center.y+.05,center.z);
            f.v.setNoAi(false);
            br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 13001);
        }).thenWaitUntil(()->{
            check(f.v.getSleepingPos().filter(bed::equals).isPresent(),"worker failed to climb and reach bed from "+f.v.position()
                +" water "+f.v.isInWater()+" target "+f.v.getNavigation().getTargetPos());
        }).thenExecute(()->br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 1000)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=380,environment="residenciasaldeoes:batch/farmer_three_sleepers")
    public static void three_farmers_share_one_residence_without_sharing_beds(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(12288,0,-8192));
        area.whenReady(h,()->exerciseThreeSleepers(h,area));
    }

    private static void exerciseThreeSleepers(GameTestHelper h,IsolatedGameTestArea area){
        var f=fixture(h,Profession.FARMER,0,area.offset,post->{});
        var home=ResidenceData.get(f.l).owner(f.v.getUUID()).pos;
        buildWalkableFloor(f,home);
        var beds=new HashSet<BlockPos>();
        for(int z=-2;z<=2;z+=2)beds.add(placeBed(f.l,home.east(2).above().south(z)));
        var workers=new ArrayList<Villager>();
        workers.add(f.v);
        for(int i=1;i<=2;i++){
            var post=f.p.east(i*2);
            f.l.setBlock(post,WorkModule.PROFESSIONAL.get(Profession.FARMER).get().defaultBlockState(),3);
            var station=((WorkBlockEntity)f.l.getBlockEntity(post)).station();
            var worker=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            worker.setPos(post.getX()+.5,post.getY()+1,post.getZ()+1.5);
            f.l.addFreshEntity(worker);
            check(ResidenceData.get(f.l).link(f.l,home,worker).equals("ok"),"shared residence rejected farmer");
            var player=WorkerActor.get(f.l,new GameProfile(UUID.randomUUID(),"ThreeFarmers"));
            player.setPos(worker.getX(),worker.getY(),worker.getZ());
            station.setItem(31,new ItemStack(Items.EMERALD,10));
            check(Employment.hire(player,station,worker.getUUID(),Profession.FARMER).equals("ok"),"farmer hire in shared home");
            workers.add(worker);
        }
        f.v.setPos(f.p.getX()+.5,f.p.getY()+1,f.p.getZ()+1.5);
        f.v.setNoAi(false);
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 13001);
        h.startSequence().thenWaitUntil(()->{
            var actual=new HashSet<BlockPos>();
            for(var worker:workers){
                var bed=worker.getSleepingPos().orElse(null);
                check(worker.isSleeping()&&bed!=null,"awake farmer at "+worker.position()+" navigation="+worker.getNavigation().getTargetPos()+" state="+worker.getPersistentData());
                check(actual.add(bed)&&ResidenceData.get(f.l).ownsBed(f.l.dimension(),bed,worker.getUUID()),"bed conflict");
            }
            check(actual.equals(beds),"workers did not occupy the three assigned beds");
        }).thenExecute(()->{
            br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 1000);
            area.release();
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=350,environment="residenciasaldeoes:batch/farmer_homeward_escape")
    public static void farmer_heads_home_when_pursued_at_night_and_sleeps_after_safety(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(20480,0,10240));
        area.whenReady(h,()->exerciseFarmerNightEscape(h,area));
    }

    private static void exerciseFarmerNightEscape(GameTestHelper h,IsolatedGameTestArea area){
        var f=fixture(h,Profession.FARMER,0,area.offset,post->{});
        var home=ResidenceData.get(f.l).owner(f.v.getUUID()).pos;
        buildWalkableFloor(f,home);
        var bed=placeBed(f.l,home.east(2).above());
        var start=Vec3.atBottomCenterOf(f.p.south().above());
        f.v.setPos(start.x,start.y,start.z);
        f.v.setNoAi(false);
        var pursuer=net.minecraft.world.entity.EntityType.ZOMBIE.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        pursuer.setNoAi(true);
        pursuer.setInvulnerable(true);
        pursuer.setPersistenceRequired();
        pursuer.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.IRON_HELMET));
        pursuer.setPos(start.x+2,start.y,start.z+1);
        f.l.addFreshEntity(pursuer);
        pursuer.setTarget(f.v);
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 13001);
        var center=Vec3.atCenterOf(home);
        h.startSequence().thenWaitUntil(()->check(Employment.fleeing(f.v),"worker has not reacted to the zombie at "
            +pursuer.position()+" alive="+pursuer.isAlive()+" target="+pursuer.getTarget()+" worker="+f.v.position()))
            .thenWaitUntil(()->check(f.v.position().distanceToSqr(center)<start.distanceToSqr(center)*.7,
                "night escape has not approached the residence: "+f.v.position()))
            .thenExecute(pursuer::discard).thenWaitUntil(()->{
            check(f.v.getSleepingPos().filter(bed::equals).isPresent(),"farmer did not sleep after fleeing");
            check(f.l.getEntity(f.v.getUUID())==f.v,"residential return replaced the entity");
        }).thenExecute(()->{br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 1000);area.release();}).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=320,environment="residenciasaldeoes:batch/farmer_ground_drop_before_bed")
    public static void closing_worker_physically_collects_item_below_farmland_grid_height(GameTestHelper h){
        // Keep the sole bed and its vanilla HOME ticket away from other active villagers.
        var area=new IsolatedGameTestArea(h,new BlockPos(8192,0,4096));
        area.whenReady(h,()->exerciseFarmlandPickupBeforeBed(h,area));
    }

    private static void exerciseFarmlandPickupBeforeBed(GameTestHelper h,IsolatedGameTestArea area){
        var f=fixture(h,Profession.FARMER,0,area.offset,post->{});
        var home=ResidenceData.get(f.l).owner(f.v.getUUID()).pos;
        buildWalkableFloor(f,home);
        var bed=placeBed(f.l,home.east(2).above());
        var soil=f.p.east(2).north();
        f.l.setBlock(soil,Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE,7),3);
        var item=new net.minecraft.world.entity.item.ItemEntity(f.l,soil.getX()+.5,soil.getY()+.9375,
            soil.getZ()+.5,new ItemStack(Items.BEETROOT,6));
        item.setDeltaMovement(Vec3.ZERO);
        f.l.addFreshEntity(item);
        var chest=f.p.west(4).above();
        f.l.setBlock(chest,Blocks.BARREL.defaultBlockState(),3);
        var barrel=(BarrelBlockEntity)f.l.getBlockEntity(chest);
        var start=Vec3.atBottomCenterOf(f.p.south(2).above());
        f.v.setPos(start.x,start.y,start.z);
        f.v.setNoAi(false);
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 12001);
        h.startSequence().thenWaitUntil(()->{
            check(!item.isAlive()&&barrel.countItem(Items.BEETROOT)==6,"Sunset pickup did not reach the barrel");
        }).thenExecute(()->br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 13001)).thenWaitUntil(()->{
            check(f.v.getSleepingPos().filter(bed::equals).isPresent(),"worker did not get to bed: "+f.v.position()
                +" target="+f.v.getNavigation().getTargetPos()+" state="+f.v.getPersistentData());
            check(!item.isAlive()&&barrel.countItem(Items.BEETROOT)==6,"drop on farmland did not reach the barrel");
        }).thenExecute(()->{
            br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 1000);
            area.release();
        }).thenSucceed();
    }

    private static BlockPos placeBed(ServerLevel level,BlockPos head){
        var bed=br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).defaultBlockState().setValue(BedBlock.FACING,Direction.EAST);
        level.setBlock(head.west(),bed.setValue(BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.FOOT),3);
        level.setBlock(head,bed.setValue(BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.HEAD),3);
        return head;
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=400,environment="residenciasaldeoes:batch/farmer_day_linked_discard")
    public static void closing_shared_inventory_accepts_only_authorized_excess_and_worker_returns_to_harvest(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        buildWalkableFloor(f,ResidenceData.get(f.l).owner(f.v.getUUID()).pos);
        var wheat=crop(f,((CropBlock)Blocks.WHEAT).getStateForAge(7));
        f.s.setItem(27,new ItemStack(Items.IRON_HOE));
        f.s.setItem(0,new ItemStack(Items.CARROT,15));
        f.s.setItem(1,new ItemStack(Items.STICK,2));
        f.s.setItem(2,new ItemStack(Items.WHEAT_SEEDS,4));
        var shared=new net.neoforged.neoforge.items.ItemStackHandler(1){
            @Override public boolean isItemValid(int slot,ItemStack item){return item.is(Items.CARROT);}
        };
        shared.setStackInSlot(0,new ItemStack(Items.CARROT,62));
        var denied=f.p.east(2).south().above();
        var open=f.p.east(4).above();
        var alias=f.p.east(4).south(2).above();
        putLinked(f.l,denied,shared,UUID.randomUUID());
        putLinked(f.l,open,shared,f.v.getUUID());
        putLinked(f.l,alias,shared,f.v.getUUID());
        var offers=new int[27];
        offers[0]=5;
        var unloaded=open.offset(1600,0,1600);
        check(!f.l.hasChunkAt(unloaded),"unloaded recipient fixture already loaded");
        check(!br.com.kraftcity.logistics.DiscardChests.accepts(f.l,f.s,f.v,unloaded,offers)
            &&!f.l.hasChunkAt(unloaded),"discard forced an unloaded chunk");
        check(!br.com.kraftcity.logistics.DiscardChests.accepts(f.l,f.s,f.v,denied,offers),"private channel offered automation");
        check(br.com.kraftcity.logistics.DiscardChests.accepts(f.l,f.s,f.v,alias,offers),"second linked endpoint did not expose shared storage");
        var start=Vec3.atBottomCenterOf(f.p.south().above());
        f.v.setPos(start.x,start.y,start.z);
        f.v.setNoAi(false);
        h.startSequence().thenExecuteFor(35,()->{
            check(shared.getStackInSlot(0).getCount()==62&&count(f,Items.CARROT)==15,"a farmer discarded during the day");
        }).thenExecute(()->br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 12000)).thenWaitUntil(()->{
            check(shared.getStackInSlot(0).getCount()==64,"waiting for physical partial transfer into linked channel");
            check(count(f,Items.CARROT)==13&&count(f,Items.STICK)==2,"linked endpoints consumed the rejected items");
        }).thenExecute(()->{
            f.l.setBlock(wheat,((CropBlock)Blocks.WHEAT).getStateForAge(7),3);
            br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 23000);
        }).thenWaitUntil(()->{
            check(f.l.getBlockState(wheat).getValue(CropBlock.AGE)==0,"worker did not leave linked chest to resume harvest");
            check(IndustrialWork.area(f.l,f.s).contains(f.v.position().add(0,.125,0)),"worker stayed outside the field");
            check(count(f,Items.CARROT)==13&&shared.getStackInSlot(0).getCount()==64,"shared aliases duplicated transfer");
        }).thenSucceed();
    }

    private static final class LinkedBeacon extends BeaconBlockEntity implements br.com.kraftcity.logistics.WorkerDiscardAccess {
        private final net.neoforged.neoforge.items.IItemHandler shared;
        private final UUID allowedWorker;

        LinkedBeacon(BlockPos pos,net.neoforged.neoforge.items.IItemHandler shared,UUID allowedWorker){
            super(pos,Blocks.BEACON.defaultBlockState());
            this.shared=shared;
            this.allowedWorker=allowedWorker;
        }

        @Override public net.neoforged.neoforge.items.IItemHandler discardInventory(Villager worker,Direction face){
            return face==Direction.EAST&&allowedWorker.equals(worker.getUUID())?shared:null;
        }
    }

    private static void putLinked(ServerLevel level,BlockPos pos,net.neoforged.neoforge.items.IItemHandler shared,UUID allowed){
        level.setBlock(pos,Blocks.BEACON.defaultBlockState(),3);
        level.removeBlockEntity(pos);
        level.setBlockEntity(new LinkedBeacon(pos,shared,allowed));
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=320,environment="residenciasaldeoes:batch/farmer_escapes_after_discard")
    public static void farmer_flees_without_damage_after_leaving_discard_container(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        buildWalkableFloor(f,ResidenceData.get(f.l).owner(f.v.getUUID()).pos);
        var chest=f.p.east(4).above();
        f.l.setBlock(chest,Blocks.BARREL.defaultBlockState(),3);
        var barrel=(BarrelBlockEntity)f.l.getBlockEntity(chest);
        f.s.setItem(0,new ItemStack(Items.COBBLESTONE,3));
        var start=Vec3.atBottomCenterOf(f.p.south().above());
        f.v.setPos(start.x,start.y,start.z);
        f.v.setNoAi(false);
        var zombie=net.minecraft.world.entity.EntityType.ZOMBIE.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        zombie.setInvulnerable(true);
        zombie.setNoAi(true);
        zombie.setPersistenceRequired();
        zombie.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.IRON_HELMET));
        var atTransfer=new Vec3[1];
        float health=f.v.getHealth();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 12000);
        h.startSequence().thenWaitUntil(()->check(barrel.countItem(Items.COBBLESTONE)==3,"closing discard did not reach the barrel"))
            .thenExecute(()->{
                atTransfer[0]=f.v.position();
                zombie.setPos(f.v.getX()+1.5,f.v.getY(),f.v.getZ()+1.5);
                f.l.addFreshEntity(zombie);
                zombie.setTarget(f.v);
            }).thenWaitUntil(()->{
                check(Employment.fleeing(f.v)&&f.v.distanceToSqr(atTransfer[0])>4,
                    "farmer remained stopped at the barrel: start="+atTransfer[0]+", position="+f.v.position()
                    +", fleeing="+Employment.fleeing(f.v)+", path="+f.v.getNavigation().getTargetPos()
                    +", path finished="+f.v.getNavigation().isDone());
                check(f.v.getHealth()==health&&f.v.getLastHurtByMob()==null,"escape depended on damage");
            }).thenExecute(()->{zombie.discard();br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 1000);}).thenSucceed();
    }

    public static final class PlacementObserver {
        final F fixture;
        final BlockPos target,neighbor;
        final BlockState mature;
        boolean observed;

        PlacementObserver(F fixture,BlockPos target,BlockPos neighbor,BlockState mature){
            this.fixture=fixture;
            this.target=target;
            this.neighbor=neighbor;
            this.mature=mature;
        }

        public boolean onProposedCrop(net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent event){
            if(event.getLevel()!=fixture.l||!event.getPos().equals(target)||event.getEntity()==null
                ||!event.getEntity().getUUID().equals(fixture.v.getUUID()))return false;
            observed=true;
            var during=fixture.l.getBlockState(target);
            com.mojang.logging.LogUtils.getLogger().info("Replant preflight worker={} target={} live={} proposed={} neighbor={} state={}",
                fixture.v.position(),target,during,event.getPlacedBlock(),neighbor,fixture.l.getBlockState(neighbor));
            // Model a listener reacting to a replacement that is already visible
            // in the world before it has decided whether to allow the operation.
            if(during!=mature)fixture.l.removeBlock(neighbor,false);
            return true;
        }
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=240,environment="residenciasaldeoes:batch/farmer_replant_preflight")
    public static void real_harvest_route_never_exposes_a_temporary_replant_to_forge(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        buildWalkableFloor(f,ResidenceData.get(f.l).owner(f.v.getUUID()).pos);
        var mature=((CropBlock)Blocks.WHEAT).getStateForAge(7);
        var target=crop(f,mature);
        var neighbor=target.north();
        var soil=Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE,7);
        var immature=Blocks.CARROTS.defaultBlockState();
        f.l.setBlock(neighbor.below(),soil,3);
        f.l.setBlock(neighbor,immature,3);
        f.s.setItem(27,new ItemStack(Items.IRON_HOE));
        f.s.setItem(30,new ItemStack(Items.WATER_BUCKET));
        var start=Vec3.atBottomCenterOf(f.p.south(2).above());
        f.v.setPos(start.x,start.y,start.z);
        f.v.setNoAi(false);
        var observer=new PlacementObserver(f,target,neighbor,mature);
        var listener = br.com.kraftcity.test.ForgeFixtures.veto(BlockEvent.EntityPlaceEvent.class, observer::onProposedCrop);
        h.runAfterDelay(210, () -> net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(listener));
        h.succeedWhen(()->{
            check(observer.observed&&f.v.distanceToSqr(start)>4,"worker did not physically reach the crop preflight");
            check(f.l.getBlockState(target)==mature&&f.l.getBlockState(neighbor)==immature
                &&f.l.getBlockState(neighbor.below())==soil,"cancelled replant temporarily affected the adjoining plot");
            check(count(f,Items.WHEAT)==0,"cancelled replant credited an uncommitted harvest");
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(listener);
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=220,environment="residenciasaldeoes:batch/farmer_cane_column")
    public static void farmer_harvests_only_the_center_cane_and_collects_both_segments(GameTestHelper h){
        caneColumns(h,new int[]{2,3,2});
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=220,environment="residenciasaldeoes:batch/farmer_cane_column")
    public static void farmer_preserves_other_adjacent_cane_of_multiple_heights(GameTestHelper h){
        caneColumns(h,new int[]{1,2,3,2,1});
    }

    private static void caneColumns(GameTestHelper h,int[] heights){
        var f=fixture(h,Profession.FARMER);
        buildWalkableFloor(f,ResidenceData.get(f.l).owner(f.v.getUUID()).pos);
        var middle=f.p.north(2).above();
        var cane=Blocks.SUGAR_CANE.defaultBlockState();
        for(int i=0;i<heights.length;i++){
            var root=middle.east(i-heights.length/2);
            f.l.setBlock(root.below(2),Blocks.STONE.defaultBlockState(),3);
            f.l.setBlock(root.below(2).north(),Blocks.STONE.defaultBlockState(),3);
            f.l.setBlock(root.below(),Blocks.SAND.defaultBlockState(),3);
            f.l.setBlock(root.below().north(),Blocks.WATER.defaultBlockState(),3);
            check(cane.canSurvive(f.l,root),"invalid cane fixture at "+root);
            for(int y=0;y<heights[i];y++)f.l.setBlock(root.above(y),cane,3);
        }
        f.s.setItem(27,new ItemStack(Items.IRON_HOE));
        var start=Vec3.atBottomCenterOf(f.p.south(2).above());
        f.v.setPos(start.x,start.y,start.z);
        f.v.setNoAi(false);
        Runnable audit=()->{
            for(int i=0;i<heights.length;i++){
                var root=middle.east(i-heights.length/2);
                int expected=i==heights.length/2?1:heights[i];
                for(int y=0;y<3;y++)check(f.l.getBlockState(root.above(y)).is(Blocks.SUGAR_CANE)==(y<expected),
                    "cane at "+root.above(y)+" is "+f.l.getBlockState(root.above(y))+" with support "+f.l.getBlockState(root.below())
                    +" and water "+f.l.getFluidState(root.below().north())+" differs from expected height "+expected);
                check(f.l.getBlockState(root.below()).is(Blocks.SAND),"cane support changed");
            }
        };
        h.startSequence().thenWaitUntil(()->{
            check(f.l.getBlockState(middle.above()).isAir(),"selected cane has not been harvested");
            check(f.v.distanceToSqr(start)>4,"worker did not walk to the cane");
            audit.run();
        }).thenWaitUntil(()->{
            check(count(f,Items.SUGAR_CANE)==2,"worker has not picked up both actual cane drops");
            audit.run();
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void farmer_post_drops_generic_block_and_contents_and_keeps_history(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        level(f,2,36);
        f.s.setItem(0,new ItemStack(Items.CARROT,15));
        f.s.setItem(27,new ItemStack(Items.IRON_HOE));
        check(f.l.destroyBlock(f.p,true),"farmer post could not be removed");
        var drops=f.l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,net.minecraft.world.phys.AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(f.p)).inflate(2));
        check(drops.stream().filter(e->e.getItem().is(WorkModule.INDUSTRIAL.get().asItem())).mapToInt(e->e.getItem().getCount()).sum()==1,
            "missing or duplicated industrial block");
        check(drops.stream().filter(e->e.getItem().is(Items.CARROT)).mapToInt(e->e.getItem().getCount()).sum()==15,"lost or duplicated carrots");
        check(drops.stream().filter(e->e.getItem().is(Items.IRON_HOE)).count()==1,"lost or duplicated tool");
        check(drops.stream().noneMatch(e->e.getItem().is(WorkModule.PROFESSIONAL.get(Profession.FARMER).get().asItem())),"professional token still dropped");
        check(EmploymentData.get(f.l).station(f.s.id)==null&&!Employment.active(f.v),"stale station identity");
        check(WorkforceData.get(f.l).progress(f.v.getUUID(),Profession.FARMER.id()).xp()==36,"employment history was lost");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=230,environment="residenciasaldeoes:batch/farmer_water_day_deep")
    public static void farmer_surfaces_from_two_blocks_of_water_and_resumes_work(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        var home=ResidenceData.get(f.l).owner(f.v.getUUID()).pos;
        buildWalkableFloor(f,home);
        var ripe=crop(f,((CropBlock)Blocks.WHEAT).getStateForAge(7));
        f.s.setItem(27,new ItemStack(Items.IRON_HOE));
        f.s.setItem(0,new ItemStack(Items.WHEAT_SEEDS,3));
        var bottom=f.p.south(2).below();
        for(var at:BlockPos.betweenClosed(bottom.offset(-1,0,-1),bottom.offset(1,1,1))){
            var wall=!at.equals(bottom)&&!at.equals(bottom.above());
            f.l.setBlock(at,wall?Blocks.STONE.defaultBlockState():Blocks.WATER.defaultBlockState(),3);
        }
        f.l.setBlock(bottom.below(),Blocks.STONE.defaultBlockState(),3);
        var start=Vec3.atBottomCenterOf(bottom);
        f.v.setPos(start.x,start.y+.05,start.z);
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(()->{
            check(!f.v.isInWater()&&f.v.getY()>start.y+1.8,"farmer has not surfaced from the deep channel at "+f.v.position());
        }).thenWaitUntil(()->check(f.l.getBlockState(ripe).getValue(CropBlock.AGE)==0,"farmer did not return to work after surfacing"))
            .thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=300,environment="residenciasaldeoes:batch/resident_raised_pond_bank")
    public static void worker_climbs_the_raised_pond_bank_and_returns_to_bed(GameTestHelper h){
        var f=fixture(h,Profession.BUTCHER);
        var home=ResidenceData.get(f.l).owner(f.v.getUUID()).pos;
        buildWalkableFloor(f,home);
        var bed=placeBed(f.l,home.east(2).above());
        var water=f.p.offset(4,-1,0);
        for(var block:BlockPos.betweenClosed(water.offset(-1,-2,-1),water.offset(1,1,1))){
            boolean shaft=block.getX()==water.getX()&&block.getZ()==water.getZ();
            var state=shaft&&block.getY()>=water.getY()-1
                    ?block.getY()==water.getY()+1?Blocks.AIR:Blocks.WATER:Blocks.STONE;
            f.l.setBlockAndUpdate(block,state.defaultBlockState());
        }
        for(var side:List.of(Direction.NORTH,Direction.SOUTH,Direction.WEST))
            f.l.setBlockAndUpdate(water.relative(side).above(2),Blocks.OAK_FENCE.defaultBlockState());
        f.v.setPos(Vec3.atBottomCenterOf(water).add(0,.7,0));
        f.v.setNoAi(false);
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 13000);
        h.startSequence().thenWaitUntil(()->check(ResidentWaterEscape.active(f.v),"The worker did not enter the pond"))
            .thenWaitUntil(()->check(!f.v.isInWater()&&f.v.onGround()&&f.v.getY()>=water.getY()+2,
                "The worker could not climb the raised bank: "+f.v.position()))
            .thenWaitUntil(()->check(f.v.getSleepingPos().filter(bed::equals).isPresent(),
                "The worker left the water but did not return to bed: "+f.v.position()))
            .thenExecute(()->check(f.v.getHealth()==f.v.getMaxHealth(),"The worker was injured leaving the pond"))
            .thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=360,environment="residenciasaldeoes:batch/residents_deep_pool")
    public static void residents_surface_with_low_air_and_swim_around_walls_to_the_only_bank(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(30720,0,18432));
        area.whenReady(h,()->{
            var f=fixture(h,Profession.FARMER,28,area.offset,post->{});
            var home=ResidenceData.get(f.l).owner(f.v.getUUID()).pos;
            var second=IsolatedGameTestArea.spawnVillager(h,new BlockPos(8,30,10),area.offset);
            check(ResidenceData.get(f.l).link(f.l,home,second).equals("ok"),"second resident not linked");
            Employment.release(f.l,f.v.getUUID());
            check(!Employment.active(f.v)&&!Employment.active(second),"pool tests two unemployed residents");
            var surface=f.p.offset(4,0,0);
            for(var pos:BlockPos.betweenClosed(surface.offset(-1,-10,-1),surface.offset(10,0,10))){
                int x=pos.getX()-surface.getX(), z=pos.getZ()-surface.getZ();
                boolean wall=x<0||x>9||z<0||z>9||pos.getY()<surface.getY()-9;
                f.l.setBlock(pos,(wall?Blocks.STONE:Blocks.WATER).defaultBlockState(),Block.UPDATE_CLIENTS);
            }
            for(var pos:BlockPos.betweenClosed(surface.offset(-1,1,-1),surface.offset(10,2,10))){
                int x=pos.getX()-surface.getX(), z=pos.getZ()-surface.getZ();
                if(x<0||x>9||z<0||z>9){
                    boolean bank=z==10&&x>=2&&x<=7;
                    f.l.setBlock(pos,bank?Blocks.AIR.defaultBlockState():
                        (pos.getY()==surface.getY()+1&&x!=3?Blocks.OAK_FENCE:Blocks.STONE).defaultBlockState(),Block.UPDATE_CLIENTS);
                }
            }
            var workers=List.of(f.v,second);
            for(int i=0;i<workers.size();i++){
                var worker=workers.get(i);
                worker.setPos(Vec3.atBottomCenterOf(surface.offset(3+i*3,-9,2+i*2)).add(0,.05,0));
                worker.setAirSupply(120);
                worker.setNoAi(false);
            }
            var climbed=new HashSet<UUID>();
            h.startSequence().thenWaitUntil(()->{
                check(workers.stream().allMatch(ResidentWaterEscape::active),"both residents must swim");
            }).thenWaitUntil(()->{
                for(var worker:workers){
                    if(!worker.isInWater()&&worker.onGround()&&worker.getZ()>surface.getZ()+10.2
                            &&worker.getHealth()==worker.getMaxHealth()&&worker.getAirSupply()>120) climbed.add(worker.getUUID());
                }
                check(climbed.size()==2,"both residents must climb the only bank unharmed: "+workers.stream().map(Villager::position).toList());
            }).thenExecute(area::release).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=140,environment="residenciasaldeoes:batch/resident_vanilla_air")
    public static void sealed_water_preserves_vanilla_drowning_and_ignores_unregistered_villagers(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(30720,0,19456));
        area.whenReady(h,()->testSealedWater(h,area));
    }

    private static void testSealedWater(GameTestHelper h, IsolatedGameTestArea area){
        var f=fixture(h,Profession.FARMER,14,area.offset,post->{});
        var chamber=f.p.offset(0,-6,3);
        for(var pos:BlockPos.betweenClosed(chamber.offset(-1,-1,-1),chamber.offset(2,3,1))){
            boolean water=pos.getZ()==chamber.getZ()&&pos.getX()>=chamber.getX()&&pos.getX()<=chamber.getX()+1
                &&pos.getY()>=chamber.getY()&&pos.getY()<chamber.getY()+3;
            f.l.setBlock(pos,(water?Blocks.WATER:Blocks.STONE).defaultBlockState(),Block.UPDATE_CLIENTS);
        }
        var vanilla=IsolatedGameTestArea.spawnVillager(h,h.relativePos(chamber.east().subtract(area.offset)),area.offset);
        f.v.setPos(Vec3.atBottomCenterOf(chamber).add(0,.05,0));
        vanilla.setPos(Vec3.atBottomCenterOf(chamber.east()).add(0,.05,0));
        f.v.setAirSupply(5);
        vanilla.setAirSupply(5);
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(()->{
            check(ResidentWaterEscape.active(f.v),"employed resident did not attempt to escape");
            check(!ResidentWaterEscape.active(vanilla),"vanilla villager unexpectedly controlled by KraftCity");
        }).thenWaitUntil(()->{
            check(f.v.getHealth()<f.v.getMaxHealth()&&vanilla.getHealth()<vanilla.getMaxHealth(),"sealed pool must cause vanilla damage");
            check(f.v.isEyeInFluid(net.minecraft.tags.FluidTags.WATER)&&f.v.getAirSupply()<=0,"air restored under a sealed roof");
        }).thenExecute(area::release).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/supplier_live_membership")
    public static void supplier_lookup_observes_post_destruction_and_chest_rebinding(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(30720,0,20480));
        area.whenReady(h,()->testLiveSupplier(h,area));
    }

    private static void testLiveSupplier(GameTestHelper h, IsolatedGameTestArea area){
        var f=fixture(h,Profession.FARMER,0,area.offset,post->{});
        var data=EmploymentData.get(f.l);
        var post=f.p.east(3);
        var first=post.south();
        var second=post.north();
        var membership=data.stations();
        f.l.setBlockAndUpdate(post,WorkModule.PROFESSIONAL.get(Profession.COLLECTOR).get().defaultBlockState());
        var supplier=((WorkBlockEntity)f.l.getBlockEntity(post)).station();
        supplier.profession=Profession.COLLECTOR;
        bindOverlapBarrel(f.l,supplier,first);
        Supplier<List<ProfessionalSupply.Source>> sources=()->ProfessionalSupply.sources(f.l,f.p,f.s,s->s==supplier);
        check(!membership.contains(supplier)&&data.stations().contains(supplier),"station creation did not update membership");
        check(sources.get().size()==1&&sources.get().get(0).pos().equals(first),"initial source unavailable");
        var stale=sources.get().get(0);
        bindOverlapBarrel(f.l,supplier,second);
        check(!ProfessionalSupply.valid(f.l,stale),"rebound source retained the old chest");
        check(sources.get().size()==1&&sources.get().get(0).pos().equals(second),"the search did not see the new chest");
        f.l.removeBlock(second,false);
        check(sources.get().isEmpty(),"destroyed chest was still offered");
        f.l.destroyBlock(post,true);
        check(!data.stations().contains(supplier),"destroyed source remained registered");
        area.release();
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=200,environment="residenciasaldeoes:batch/farmer_pickup_by_fence")
    public static void farmer_collects_a_moving_item_at_a_fence_corner_without_collecting_through_wall(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        buildWalkableFloor(f,ResidenceData.get(f.l).owner(f.v.getUUID()).pos);
        var fence=f.p.east(2).north().above();
        f.l.setBlock(fence,Blocks.OAK_FENCE.defaultBlockState(),3);
        f.l.setBlock(fence.north(),Blocks.OAK_FENCE.defaultBlockState(),3);
        var stone=fence.east(2);
        f.l.setBlock(stone,Blocks.STONE.defaultBlockState(),3);
        f.l.setBlock(stone.above(),Blocks.STONE.defaultBlockState(),3);
        var start=Vec3.atBottomCenterOf(f.p.west().south().above());
        f.v.setPos(start.x,start.y,start.z);
        f.v.setNoAi(false);
        var moved=new net.minecraft.world.entity.item.ItemEntity(f.l,fence.getX()-.8,fence.getY()+.1,fence.getZ()+.12,new ItemStack(Items.WHEAT));
        moved.setDeltaMovement(.17,0,0);
        f.l.addFreshEntity(moved);
        var buried=new net.minecraft.world.entity.item.ItemEntity(f.l,stone.getX()+.5,stone.getY()+.5,stone.getZ()+.5,new ItemStack(Items.POTATO));
        buried.setNoGravity(true);
        buried.setDeltaMovement(Vec3.ZERO);
        f.l.addFreshEntity(buried);
        h.startSequence().thenWaitUntil(()->{
            check(!moved.isAlive()&&count(f,Items.WHEAT)==1,"moving item near fence was not reached");
            check(f.v.distanceToSqr(start)>2,"worker collected from its starting position");
            check(count(f,Items.POTATO)==0,"worker collected through the solid barrier");
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=260,environment="residenciasaldeoes:batch/farmer_residential_escape")
    public static void farmer_evades_zombie_inside_residence_and_then_sleeps(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(24576,0,-12288));
        area.whenReady(h,()->exerciseResidentialEscape(h,area));
    }

    private static void exerciseResidentialEscape(GameTestHelper h,IsolatedGameTestArea area){
        var f=fixture(h,Profession.FARMER,0,area.offset,post->{});
        var home=ResidenceData.get(f.l).owner(f.v.getUUID());
        buildWalkableFloor(f,home.pos);
        var bed=placeBed(f.l,home.pos.east(2).above());
        var start=Vec3.atBottomCenterOf(home.pos.south(3).above());
        f.v.setPos(start.x,start.y,start.z);
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 13000);
        f.v.setNoAi(false);
        var zombie=net.minecraft.world.entity.EntityType.ZOMBIE.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        zombie.setNoAi(true);
        zombie.setPersistenceRequired();
        zombie.setInvulnerable(true);
        zombie.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.IRON_HELMET));
        zombie.setPos(start.x,start.y,start.z-1.5);
        f.l.addFreshEntity(zombie);
        zombie.setTarget(f.v);
        Runnable bounds=()->{
            double limit=home.size/2+.5;
            check(Math.abs(f.v.getX()-home.pos.getX()-.5)<limit&&Math.abs(f.v.getZ()-home.pos.getZ()-.5)<limit,
                "worker left the residential boundary at "+f.v.position());
        };
        h.startSequence().thenWaitUntil(()->{
            bounds.run();
            check(Employment.fleeing(f.v)&&f.v.distanceToSqr(start)>1,"night worker did not evade the zombie, farmer="+f.v.position()
                +" threatAlive="+zombie.isAlive()+" target="+zombie.getTarget()+" day="+f.l.getDayTime());
            check(f.v.getLastHurtByMob()==null,"escape required damage");
        }).thenExecuteFor(15,bounds).thenExecute(zombie::discard).thenWaitUntil(()->{
            bounds.run();
            check(f.v.getSleepingPos().filter(bed::equals).isPresent(),"farmer did not return to its bed");
        }).thenExecute(()->{
            br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 1000);
            area.release();
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=340,environment="residenciasaldeoes:batch/farmer_collect_in_current")
    public static void farmer_reaches_item_carried_by_a_current_from_the_bank(GameTestHelper h){
        // Water and the active villager can reach beyond the template box.
        // Use a freshly loaded platform away from the posts left by earlier batches.
        var area=new IsolatedGameTestArea(h,new BlockPos(12288,0,8192));
        area.whenReady(h,()->{
            var f=fixture(h,Profession.FARMER,34,area.offset,post->{});
            buildWalkableFloor(f,ResidenceData.get(f.l).owner(f.v.getUUID()).pos);
            var source=f.p.east(2).north(2);
            for(int i=0;i<4;i++){
                var water=source.south(i);
                f.l.setBlock(water,Blocks.AIR.defaultBlockState(),3);
                f.l.setBlock(water.below(),Blocks.STONE.defaultBlockState(),3);
            }
            f.l.setBlock(source,Blocks.WATER.defaultBlockState(),3);
            var start=Vec3.atBottomCenterOf(f.p.west(2).above());
            f.v.setPos(start.x,start.y,start.z);
            var drop=new ItemEntity(f.l,source.getX()+.5,source.getY()+.65,source.getZ()+1.3,new ItemStack(Items.WHEAT));
            drop.setDeltaMovement(0,0,0);
            // Keep the original scenario deadline once the isolated chunks are ready.
            h.runAfterDelay(240,()->h.fail("Current pickup timed out: farmer="+f.v.position()
                +" item="+drop.position()+" alive="+drop.isAlive()+" stored wheat="+count(f,Items.WHEAT)));
            h.startSequence().thenWaitUntil(()->check(f.l.getFluidState(source.south(2)).is(net.minecraft.tags.FluidTags.WATER),"no flowing water"))
                .thenExecute(()->check(f.l.addFreshEntity(drop),"could not spawn the drifting wheat")).thenWaitUntil(()->{
                    check(drop.getZ()>source.getZ()+1.38,"item has not moved along the current: "+drop.position());
                }).thenExecute(()->f.v.setNoAi(false)).thenWaitUntil(()->{
                    check(!drop.isAlive()&&count(f,Items.WHEAT)==1,"worker at "+f.v.position()+" did not reach drifting item at "+drop.position());
                    check(f.v.distanceToSqr(start)>2,"distant water pickup bypassed walking");
                }).thenExecute(()->{f.v.setNoAi(true);area.release();}).thenSucceed();
        });
    }

    /** Models a Forge subscriber that expands a player hoe break to adjoining crops. */
    public static final class AreaHoeSubscriber {
        private final BlockPos target;
        private final ServerLevel level;
        private boolean veto=true;
        private boolean vetoed;
        private boolean observed;
        private boolean sawHoe;

        AreaHoeSubscriber(ServerLevel level,BlockPos target){
            this.target=target;
            this.level=level;
        }

        public boolean vetoBreak(BlockEvent.BreakEvent event) {
            if (!veto || event.getLevel() != level || !event.getPos().equals(target)) return false;
            vetoed = true;
            return true;
        }

        public void onBreak(net.neoforged.neoforge.event.level.BlockEvent.BreakEvent event){
            if(event.getLevel()!=level||!event.getPos().equals(target))return;
            observed=true;
            sawHoe=event.getPlayer().getMainHandItem().is(net.minecraft.tags.ItemTags.HOES);
            if(!sawHoe||net.neoforged.fml.ModList.get().isLoaded("quark"))return;
            for(var pos:BlockPos.betweenClosed(target.offset(-1,0,-1),target.offset(1,0,1))){
                if(!pos.equals(target)&&level.getBlockState(pos).getBlock() instanceof CropBlock)level.destroyBlock(pos,true,event.getPlayer());
            }
        }
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=240,environment="residenciasaldeoes:batch/farmer_area_hoe")
    public static void a_player_hoe_subscriber_cannot_expand_a_real_farmer_harvest(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        buildWalkableFloor(f,ResidenceData.get(f.l).owner(f.v.getUUID()).pos);
        var wheat=(CropBlock)Blocks.WHEAT;
        var target=f.p.east().north().above();
        var soil=Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE,7);
        var neighbors=new java.util.LinkedHashMap<BlockPos,BlockState>();
        for(var cell:BlockPos.betweenClosed(target.offset(-1,0,-1),target.offset(1,0,1))){
            if(cell.below().equals(f.p))continue;
            f.l.setBlock(cell.below(),soil,3);
            var state=cell.equals(target)?wheat.getStateForAge(7):wheat.getStateForAge(1);
            f.l.setBlock(cell,state,3);
            if(!cell.equals(target))neighbors.put(cell.immutable(),state);
        }
        f.s.setItem(0,new ItemStack(Items.WHEAT_SEEDS,4));
        f.s.setItem(27,new ItemStack(IndustrialTools.HOE.get()));
        f.s.setItem(30,new ItemStack(Items.WATER_BUCKET));
        var start=Vec3.atBottomCenterOf(f.p.south(2).above());
        f.v.setPos(start.x,start.y,start.z);
        var observer=new AreaHoeSubscriber(f.l,target);
        var veto = br.com.kraftcity.test.ForgeFixtures.veto(BlockEvent.BreakEvent.class, net.neoforged.bus.api.EventPriority.HIGH, observer::vetoBreak);
        var listener = br.com.kraftcity.test.ForgeFixtures.observe(BlockEvent.BreakEvent.class, observer::onBreak);
        Runnable unsubscribe = () -> {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(veto);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(listener);
        };
        h.runAfterDelay(210, unsubscribe);
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(()->{
            check(observer.vetoed,"waiting for the Forge veto");
            check(f.l.getBlockState(target)==wheat.getStateForAge(7)&&count(f,Items.WHEAT)==0,
                "Forge veto was ignored");
            for(var plot:neighbors.entrySet())check(f.l.getBlockState(plot.getKey())==plot.getValue(),"veto did not protect a neighboring crop");
        }).thenExecute(()->observer.veto=false).thenWaitUntil(()->{
            check(observer.observed&&f.v.distanceToSqr(start)>4,"waiting for real farmer arrival and Forge event");
            for(var plot:neighbors.entrySet()){
                var cell=plot.getKey();
                check(f.l.getBlockState(cell)==plot.getValue()&&f.l.getBlockState(cell.below())==soil,
                    "Forge area harvest changed neighboring crop or support at "+cell+" with hoe="+observer.sawHoe);
            }
            check(f.l.getBlockState(target)==wheat.getStateForAge(0),"target harvest not committed");
        }).thenWaitUntil(()->check(count(f,Items.WHEAT)>0,"farmer did not collect wheat"))
            .thenExecute(unsubscribe).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=120,environment="residenciasaldeoes:batch/industry")
    public static void contracted_farmer_never_breeds_and_neighbor_cannot_pocket_tagged_food(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        var normal=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        normal.setAge(0);
        normal.setCanPickUpLoot(true);
        var at=Vec3.atBottomCenterOf(f.p.east().above());
        normal.setPos(at.x,at.y,at.z);
        f.l.setBlock(f.p.east(),Blocks.STONE.defaultBlockState(),3);
        f.l.addFreshEntity(normal);
        f.v.getInventory().setItem(0,new ItemStack(Items.CARROT,24));
        for(int slot=0;slot<EmploymentData.COMMON;slot++)f.s.setItem(slot,new ItemStack(Items.STONE,64));
        normal.getInventory().setItem(0,new ItemStack(Items.CARROT,24));
        check(!f.v.canBreed()&&normal.canBreed(),"employment changed ordinary villager breeding or allowed hired villager");
        var drop=new net.minecraft.world.entity.item.ItemEntity(f.l,at.x,at.y+.05,at.z,new ItemStack(Items.CARROT,3));
        drop.getPersistentData().store(br.com.kraftcity.industry.FarmerLogistics.HARVEST_STATION, net.minecraft.core.UUIDUtil.CODEC,f.s.id);
        drop.setDeltaMovement(Vec3.ZERO);
        f.l.addFreshEntity(drop);
        h.startSequence().thenExecuteFor(4,()->check(drop.isAlive()&&normal.getInventory().countItem(Items.CARROT)==24,
            "nearby villager took the tagged professional drop")).thenExecute(()->{
                f.v.setPos(at.x,at.y,at.z);
                f.v.setCanPickUpLoot(true);
                f.s.setItem(0,new ItemStack(Items.CARROT,63));
            }).thenWaitUntil(()->{
                check(count(f,Items.CARROT)==64&&drop.getItem().getCount()==2&&drop.isAlive(),
                    "partial pickup stock="+count(f,Items.CARROT)+" drop="+drop.getItem()+" alive="+drop.isAlive());
                check(f.v.getInventory().countItem(Items.CARROT)==24,"professional pickup used private inventory");
            }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/industry")
    public static void bordering_farmer_picks_from_own_field_and_leaves_neighbor_items(GameTestHelper h){
        var f=fixture(h,Profession.FARMER);
        var otherPos=f.p.east(5);
        f.l.setBlock(otherPos,WorkModule.INDUSTRIAL.get().defaultBlockState(),3);
        var other=((WorkBlockEntity)f.l.getBlockEntity(otherPos)).station();
        other.profession=Profession.FARMER;
        other.worker=UUID.randomUUID();
        other.industry.putInt("size",5);
        var border=f.p.east(2).above();
        f.v.setPos(border.getX()+.9,border.getY(),border.getZ()+.5);
        var own=new net.minecraft.world.entity.item.ItemEntity(f.l,border.getX()+.7,border.getY(),border.getZ()+.5,new ItemStack(Items.WHEAT));
        var foreign=new net.minecraft.world.entity.item.ItemEntity(f.l,border.getX()+1.1,border.getY(),border.getZ()+.5,new ItemStack(Items.CARROT));
        f.l.addFreshEntity(own);
        f.l.addFreshEntity(foreign);
        step(f,2);
        check(!own.isAlive()&&count(f,Items.WHEAT)==1&&foreign.isAlive()&&count(f,Items.CARROT)==0,"farmer stole the neighbor's core drop");
        h.succeed();
    }

    public static final class FarmYieldAudit {
        final F farm;
        final Map<BlockPos,net.minecraft.sounds.SoundEvent> breakSounds=new HashMap<>();
        final Map<Item,Integer> drops=new HashMap<>();
        int sounds;

        FarmYieldAudit(F farm,Set<BlockPos> targets){
            this.farm=farm;
            for(var pos:targets)breakSounds.put(pos,farm.l.getBlockState(pos).getSoundType(farm.l,pos,farm.v).getBreakSound());
        }

        Runnable subscribe() {
            var drops = br.com.kraftcity.test.ForgeFixtures.observe(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent.class, this::drop);
            var sounds = br.com.kraftcity.test.ForgeFixtures.observe(net.neoforged.neoforge.event.PlayLevelSoundEvent.AtPosition.class, this::sound);
            return () -> {
                net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(drops);
                net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(sounds);
            };
        }

        public void drop(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent event){
            if(event.getLevel()!=farm.l||!(event.getEntity() instanceof net.minecraft.world.entity.item.ItemEntity entity))return;
            var data=entity.getPersistentData();
            var key=br.com.kraftcity.industry.FarmerLogistics.HARVEST_STATION;
            if(data.read(key, net.minecraft.core.UUIDUtil.CODEC).isPresent()&&data.read(key, net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(farm.s.id))drops.merge(entity.getItem().getItem(),entity.getItem().getCount(),Integer::sum);
        }

        public void sound(net.neoforged.neoforge.event.PlayLevelSoundEvent.AtPosition event){
            if(event.getLevel()==farm.l&&event.getSound()!=null&&event.getSource()==net.minecraft.sounds.SoundSource.BLOCKS
                &&event.getSound().value().equals(breakSounds.get(BlockPos.containing(event.getPosition()))))sounds++;
        }
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1800,environment="residenciasaldeoes:batch/farmer_yield_conservation")
    public static void physical_harvest_conserves_ten_carrots_ten_potatoes_and_wheat_separately(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(45056,0,49152));
        area.whenReady(h,()->exercisePhysicalHarvestConservation(h,area));
    }

    private static void exercisePhysicalHarvestConservation(GameTestHelper h,IsolatedGameTestArea area){
        var f=fixture(h,Profession.FARMER,0,area.offset,post->{});
        buildWalkableFloor(f,ResidenceData.get(f.l).owner(f.v.getUUID()).pos);
        var soil=Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE,7);
        var plots=new LinkedHashMap<BlockPos,Block>();
        for(var pos:FarmerWork.zigzag(f.p,5)){
            if(pos.below().equals(f.p))continue;
            int index=plots.size();
            if(index==21)break;
            var crop=(CropBlock)(index<10?Blocks.CARROTS:index<20?Blocks.POTATOES:Blocks.WHEAT);
            plots.put(pos,crop);
            f.l.setBlock(pos.below(),soil,3);
            f.l.setBlock(pos,crop.getStateForAge(crop.getMaxAge()),3);
        }
        f.s.setItem(27,new ItemStack(Items.IRON_HOE));
        f.s.setItem(30,new ItemStack(Items.WATER_BUCKET));
        level(f,1,4);
        var secondPos=f.p.east(5);
        f.l.setBlock(secondPos,WorkModule.INDUSTRIAL.get().defaultBlockState(),3);
        var second=((WorkBlockEntity)f.l.getBlockEntity(secondPos)).station();
        var caneWorker=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        var caneStart=Vec3.atBottomCenterOf(secondPos.south(2).above());
        caneWorker.setPos(caneStart.x,caneStart.y,caneStart.z);
        f.l.addFreshEntity(caneWorker);
        check(ResidenceData.get(f.l).link(f.l,ResidenceData.get(f.l).owner(f.v.getUUID()).pos,caneWorker).equals("ok"),"second farmer has no home");
        var player=WorkerActor.get(f.l,new GameProfile(UUID.randomUUID(),"HarvestAudit"));
        player.setPos(caneStart.x,caneStart.y,caneStart.z);
        second.setItem(31,new ItemStack(Items.EMERALD,10));
        check(Employment.hire(player,second,caneWorker.getUUID(),Profession.FARMER).equals("ok"),"second farmer was not hired");
        second.setItem(27,new ItemStack(Items.IRON_HOE));
        var cane=secondPos.east().north().above();
        f.l.setBlock(cane.below(2),Blocks.STONE.defaultBlockState(),3);
        f.l.setBlock(cane.below().north().below(),Blocks.STONE.defaultBlockState(),3);
        f.l.setBlock(cane.below().north(),Blocks.WATER.defaultBlockState(),3);
        f.l.setBlock(cane.below(),Blocks.SAND.defaultBlockState(),3);
        for(int y=0;y<3;y++)f.l.setBlock(cane.above(y),Blocks.SUGAR_CANE.defaultBlockState(),3);
        var caneFarm=new F(f.l,second,caneWorker,secondPos);
        var caneAudit=new FarmYieldAudit(caneFarm,Set.of(cane.above()));
        Runnable unsubscribecaneAudit = caneAudit.subscribe();
        var audit=new FarmYieldAudit(f,plots.keySet());
        Runnable unsubscribeaudit = audit.subscribe();
        var start=Vec3.atBottomCenterOf(f.p.south(3).above());
        f.v.setPos(start.x,start.y,start.z);
        f.v.setNoAi(false);
        br.com.kraftcity.test.ForgeFixtures.onCleanup(h, passed->{
            unsubscribeaudit.run();
            unsubscribecaneAudit.run();
        });
        h.startSequence().thenWaitUntil(()->{
            check(caneAudit.sounds==1&&count(caneFarm,Items.SUGAR_CANE)==2&&f.l.getBlockState(cane).is(Blocks.SUGAR_CANE),
                "second farmer did not complete a physical cane harvest with one sound and two drops");
            check(count(f,Items.SUGAR_CANE)==0&&count(caneFarm,Items.CARROT)==0&&!f.v.canBreed()&&!caneWorker.canBreed(),
                "workers crossed harvest ownership or could breed");
            check(audit.sounds==21,"expected one break sound per committed harvest, heard "+audit.sounds);
            check(plots.keySet().stream().allMatch(pos->f.l.getBlockState(pos.below())==soil),"field supports were changed");
            for(var item:List.of(Items.CARROT,Items.POTATO,Items.WHEAT,Items.WHEAT_SEEDS)){
                check(count(f,item)==audit.drops.getOrDefault(item,0),"stock differs from physical drops for "+item);
            }
            check(count(f,Items.CARROT)>=10&&count(f,Items.POTATO)>=10&&count(f,Items.WHEAT)>0,
                "some of the mature crops did not produce items");
            check(IndustrialRules.level(f.l,f.s)==2&&IndustrialRules.size(f.l,f.s)==5,"area changed when the worker reached Lv2");
            check(IndustrialRules.selectSize(f.l,f.s,7)&&IndustrialRules.size(f.l,f.s)==7,"manual resize to 7 failed");
        }).thenExecute(()->{
            f.v.setNoAi(true);
            caneWorker.setNoAi(true);
            area.release();
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=850,environment="residenciasaldeoes:batch/apiary_route")
    public static void apiary_discards_and_walks_to_bed(GameTestHelper h){
        verifyLongHomeReturn(h,20,32,Profession.BEEKEEPER);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=480,environment="residenciasaldeoes:batch/apiary_storm")
    public static void apiary_returns_during_thunder_and_works_again_when_clear(GameTestHelper h){
        var f=fixture(h,Profession.BEEKEEPER);
        var home=ResidenceData.get(f.l).owner(f.v.getUUID()).pos;
        buildWalkableFloor(f,home);
        var start=Vec3.atBottomCenterOf(f.p.south().above());
        f.v.setPos(start);
        f.v.setNoAi(false);
        var pos=hive(f,true);
        f.s.setItem(28,ItemStack.EMPTY);
        f.l.setWeatherParameters(0,10000,true,true);
        f.l.setRainLevel(1);
        f.l.setThunderLevel(1);
        h.startSequence().thenWaitUntil(()->{
            check(f.l.isThundering(),"Storm not active");
            check(f.v.position().distanceToSqr(Vec3.atCenterOf(home))<22,"Apiarist did not return during storm");
        }).thenExecute(()->{
            check(f.l.getBlockState(pos).getValue(BeehiveBlock.HONEY_LEVEL)==5&&!f.v.isSleeping(),"Storm consumed a hive or caused daytime sleep");
            f.l.setWeatherParameters(10000,0,false,false);
            f.l.setRainLevel(0);
            f.l.setThunderLevel(0);
            f.s.setItem(28,new ItemStack(Items.GLASS_BOTTLE));
        }).thenWaitUntil(()->check(count(f,Items.HONEY_BOTTLE)==1,"Apiarist did not return to harvest"))
        .thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=800,environment="residenciasaldeoes:batch/apiary_elevated_commute")
    public static void beekeeper_descends_from_residence_and_harvests_a_ready_hive(GameTestHelper h){
        var f=fixture(h,Profession.BEEKEEPER,38,post->{});
        var home=ResidenceData.get(f.l).owner(f.v.getUUID()).pos;
        var low=home.west(5).south(10);
        for(var floor:BlockPos.betweenClosed(low.offset(-2,-1,-2),f.p.offset(5,-1,5)))
            f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        for(int rise=0;rise<6;rise++){
            var step=low.north(rise).above(rise);
            f.l.setBlockAndUpdate(step,Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING,Direction.NORTH));
            f.l.setBlockAndUpdate(step.east(),Blocks.OAK_PLANKS.defaultBlockState());
            f.l.setBlockAndUpdate(step.west(),Blocks.OAK_PLANKS.defaultBlockState());
            f.l.setBlockAndUpdate(step.east().above(),Blocks.OAK_FENCE.defaultBlockState());
            f.l.setBlockAndUpdate(step.west().above(),Blocks.OAK_FENCE.defaultBlockState());
        }
        var landing=low.north(6).above(5);
        for(var floor:BlockPos.betweenClosed(landing.north(3),landing))
            f.l.setBlockAndUpdate(floor,Blocks.OAK_PLANKS.defaultBlockState());
        var hive=hive(f,true);
        f.s.setItem(28,new ItemStack(Items.GLASS_BOTTLE));
        f.v.setPos(Vec3.atBottomCenterOf(landing.north(2).above()));
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(()->{
            check(count(f,Items.HONEY_BOTTLE)==1,"Waiting for beekeeper at "+f.v.position()
                    +" with destination "+f.v.getNavigation().getTargetPos());
            check(f.l.getBlockState(hive).getValue(BeehiveBlock.HONEY_LEVEL)==0,"Harvest did not update the hive");
            check(f.s.getItem(28).isEmpty(),"Harvest did not consume the bottle");
        }).thenExecute(()->f.v.setNoAi(true)).thenSucceed();
    }

    private static BlockPos lumberTree(F f, BlockPos root, Block log, Block leaf, int height) {
        f.l.setBlockAndUpdate(root.below(),Blocks.DIRT.defaultBlockState());
        for (int y=0;y<height;y++) f.l.setBlockAndUpdate(root.above(y),log.defaultBlockState());
        var foliage=leaf.defaultBlockState().setValue(LeavesBlock.DISTANCE,1);
        var crown=root.above(height-1);
        for (var direction:Direction.Plane.HORIZONTAL) f.l.setBlockAndUpdate(crown.relative(direction),foliage);
        f.l.setBlockAndUpdate(crown.above(),foliage);
        return root;
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/lumberjack_axe_slot")
    public static void lumberjack_menu_accepts_all_seven_axe_tiers(GameTestHelper h){
        var f=fixture(h,Profession.LUMBERJACK);
        var player=WorkerActor.get(f.l,new GameProfile(UUID.randomUUID(),"LumberjackMenu"));
        player.setPos(Vec3.atBottomCenterOf(f.p.south()));
        var menu=new WorkMenu(1,player.getInventory(),f.s,false,null);
        for(var item:List.of(Items.WOODEN_AXE,Items.STONE_AXE,Items.IRON_AXE,Items.GOLDEN_AXE,
                IndustrialTools.AXE.get(),Items.DIAMOND_AXE,Items.NETHERITE_AXE)){
            var axe=new ItemStack(item);
            axe.setDamageValue(7);
            menu.setCarried(axe.copy());
            menu.clicked(EmploymentData.COMMON,0,net.minecraft.world.inventory.ClickType.PICKUP,player);
            check(menu.getCarried().isEmpty()&&ItemStack.matches(f.s.getItem(27),axe),"axe did not reach the tool slot: "+item);
            menu.clicked(EmploymentData.COMMON,0,net.minecraft.world.inventory.ClickType.PICKUP,player);
            check(f.s.getItem(27).isEmpty()&&ItemStack.matches(menu.getCarried(),axe),"axe was lost, duplicated or changed");
        }
        menu.setCarried(new ItemStack(Items.OAK_SAPLING));
        menu.clicked(EmploymentData.COMMON,0,net.minecraft.world.inventory.ClickType.PICKUP,player);
        check(f.s.getItem(27).isEmpty()&&menu.getCarried().is(Items.OAK_SAPLING),"sapling accepted by tool slot");
        f.s.setItem(0,new ItemStack(Items.IRON_AXE));
        IndustrialWork.replenish(f.s);
        check(f.s.getItem(0).isEmpty()&&f.s.getItem(27).is(Items.IRON_AXE),"shared inventory no longer supplies the tool slot");
        h.succeed();
    }

    // The seeded 26.4.1 tree has 21 logs at 100 ticks per cut. Allow
    // navigation, pickups, and the existing 100-tick growth setup as well.
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=3250,environment="residenciasaldeoes:batch/lumberjack_vanilla_growth")
    public static void lumberjack_finishes_an_oak_grown_after_hiring_beside_its_post(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(-24576,0,24576));
        area.whenReady(h,()->assertLumberjackFellsVanillaTree(h,area,false));
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1100,environment="residenciasaldeoes:batch/lumberjack_vanilla_growth")
    public static void lumberjack_finishes_bonemealed_birch_at_area_edge(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(-24576,0,-24576));
        area.whenReady(h,()->assertLumberjackFellsVanillaTree(h,area,true));
    }

    // The 21-log fixture includes 180 setup ticks and physical pickup between
    // cuts. Budget each log for a 100-tick Netherite cut and up to 45 ticks of handling.
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=3250,environment="residenciasaldeoes:batch/lumberjack_vanilla_branched")
    public static void lumberjack_waits_for_shift_and_axe_then_cuts_preexisting_branched_oak(GameTestHelper h){
        var level = h.getLevel();
        var logs = new ArrayList<BlockPos>();
        var f = fixture(h, Profession.LUMBERJACK, post -> {
            for (var floor : BlockPos.betweenClosed(post.offset(-9,-1,-10),post.offset(8,-1,9))) {
                level.setBlockAndUpdate(floor, Blocks.DIRT.defaultBlockState());
            }
            var root = post.east(2);
            var feature = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.CONFIGURED_FEATURE).getOrThrow(net.minecraft.data.worldgen.features.TreeFeatures.FANCY_OAK).value();
            check(feature.place(level, level.getChunkSource().getGenerator(), net.minecraft.util.RandomSource.create(1), root),
                    "Could not generate a vanilla fancy oak");
            for (var pos : BlockPos.betweenClosed(root.offset(-4,0,-4),root.offset(4,20,4))) {
                if (level.getBlockState(pos).is(Blocks.OAK_LOG)) logs.add(pos.immutable());
            }
            level.setBlockAndUpdate(root.east(),Blocks.STONE.defaultBlockState());
            check(logs.stream().anyMatch(pos -> pos.getY() > post.getY() + 4
                    && (pos.getX() != root.getX() || pos.getZ() != root.getZ())), "Generated oak did not have a high branch");
        });
        var approach=Vec3.atBottomCenterOf(f.p.west(2).north(2));
        f.v.setPos(approach);
        f.s.setItem(EmploymentData.TOOL, new ItemStack(Items.NETHERITE_AXE));
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 13000);
        f.v.setNoAi(false);
        h.startSequence().thenExecuteAfter(90, () -> {
            check(logs.stream().allMatch(pos -> level.getBlockState(pos).is(Blocks.OAK_LOG)), "Cut started at night");
            f.s.setItem(EmploymentData.TOOL, ItemStack.EMPTY);
            br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
        }).thenExecuteAfter(90, () -> {
            check(logs.stream().allMatch(pos -> level.getBlockState(pos).is(Blocks.OAK_LOG)), "Cut started without an axe");
            f.v.getNavigation().stop();
            f.v.setPos(approach);
            f.s.setItem(EmploymentData.TOOL, new ItemStack(Items.NETHERITE_AXE));
        }).thenWaitUntil(() -> {
            var remaining=logs.stream().filter(pos->level.getBlockState(pos).is(Blocks.OAK_LOG)).toList();
            check(remaining.isEmpty(),"Vanilla fancy oak left uncut logs "+remaining+" at worker "+f.v.position());
            check(f.s.getItem(EmploymentData.TOOL).getDamageValue()==logs.size(),"wrong durability for branched oak");
        }).thenIdle(20).thenExecute(()->decayUnsupportedLeaves(level,f.p.east(2))).thenWaitUntil(()->{
            check(count(f,Items.OAK_LOG)==logs.size(),"logs still missing after the canopy decayed");
        }).thenExecute(() -> f.v.setNoAi(true)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1100,environment="residenciasaldeoes:batch/lumberjack_vanilla_short_oak")
    public static void lumberjack_reaches_down_from_its_own_post_when_oak_grows_beside_it(GameTestHelper h){
        var f = fixture(h, Profession.LUMBERJACK);
        var root = f.p.east();
        f.l.setBlockAndUpdate(root.below(), Blocks.DIRT.defaultBlockState());
        f.v.setPos(Vec3.atBottomCenterOf(f.p.above()).add(0, 0, .1));
        f.s.setItem(EmploymentData.TOOL, new ItemStack(Items.NETHERITE_AXE));
        var feature = f.l.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.CONFIGURED_FEATURE).getOrThrow(net.minecraft.data.worldgen.features.TreeFeatures.OAK).value();
        check(feature.place(f.l, f.l.getChunkSource().getGenerator(), net.minecraft.util.RandomSource.create(0), root),
                "Could not generate short vanilla oak");
        var logs = new ArrayList<BlockPos>();
        for (var pos : BlockPos.betweenClosed(root, root.above(8))) {
            if (f.l.getBlockState(pos).is(Blocks.OAK_LOG)) logs.add(pos.immutable());
        }
        check(logs.size() == 4, "Expected a four-log oak");
        f.v.setNoAi(false);
        h.succeedWhen(() -> {
            check(logs.stream().noneMatch(pos -> f.l.getBlockState(pos).is(Blocks.OAK_LOG)), "Short oak had uncut logs");
            check(count(f, Items.OAK_LOG) == logs.size(), "Missing short oak logs");
            check(f.l.getBlockState(f.p).is(WorkModule.PROFESSIONAL.get(Profession.LUMBERJACK).get()), "Worker cut its own post");
            f.v.setNoAi(true);
        });
    }

    private static void assertLumberjackFellsVanillaTree(GameTestHelper h, IsolatedGameTestArea isolated, boolean boneMeal) {
        var f = fixture(h, Profession.LUMBERJACK, 24, isolated.offset, post -> {});
        var home=ResidenceData.get(f.l).owner(f.v.getUUID()).pos;
        // The full suite reuses ground-level fixtures. Supply an isolated footing
        // through the worker's bounds, including the canopy's possible landing cells.
        for (var cell : BlockPos.betweenClosed(f.p.offset(-7,-1,-7),f.p.offset(7,12,7))) {
            if (cell.getY() == f.p.getY() - 1) {
                f.l.setBlockAndUpdate(cell, Blocks.DIRT.defaultBlockState());
            } else if (!cell.equals(f.p) && !cell.equals(home) && !f.l.isEmptyBlock(cell)) {
                f.l.removeBlock(cell, false);
            }
        }
        var root = f.p.east(boneMeal ? 2 : 1);
        var start = boneMeal
                ? Vec3.atBottomCenterOf(f.p.west(2).north(2)).add(-.4, 0, -.4)
                : Vec3.atBottomCenterOf(f.p.west(2)).add(0, 0, .17);
        f.v.setPos(start);
        f.s.setItem(EmploymentData.TOOL, new ItemStack(Items.NETHERITE_AXE));
        f.v.setNoAi(false);
        var log=boneMeal?Blocks.BIRCH_LOG:Blocks.OAK_LOG;
        var wood=boneMeal?Items.BIRCH_LOG:Items.OAK_LOG;
        var sapling=(SaplingBlock)(boneMeal?Blocks.BIRCH_SAPLING:Blocks.OAK_SAPLING);
        if (boneMeal) {
            var previousBuilder=WorkerActor.get(f.l,new GameProfile(UUID.randomUUID(),"PreviousBuilder"));
            f.l.setBlockAndUpdate(root,Blocks.OAK_LOG.defaultBlockState());
            var snapshot=net.neoforged.neoforge.common.util.BlockSnapshot.create(f.l.dimension(),f.l,root);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent(
                    snapshot,f.l.getBlockState(root.below()),previousBuilder));
        }
        f.l.setBlockAndUpdate(root, sapling.defaultBlockState());
        var random = net.minecraft.util.RandomSource.create(9);
        var logs = new ArrayList<BlockPos>();
        h.startSequence().thenExecuteAfter(100, () -> {
            // Exercise detection during the shift from a known approach rather than a random idle position.
            f.v.getNavigation().stop();
            f.v.setPos(start);
            for (int attempt = 0; attempt < 100 && f.l.getBlockState(root).is(sapling); attempt++) {
                var state = f.l.getBlockState(root);
                if (boneMeal) {
                    var actor=WorkerActor.get(f.l,new GameProfile(f.v.getUUID(),"LumberjackGrower"));
                    actor.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(Items.BONE_MEAL,64));
                    var hit=new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(root),Direction.UP,root,false);
                    net.neoforged.neoforge.common.CommonHooks.onPlaceItemIntoWorld(
                        new net.minecraft.world.item.context.UseOnContext(actor,net.minecraft.world.InteractionHand.MAIN_HAND,hit));
                } else state.randomTick(f.l, root, random);
            }
            check(f.l.getBlockState(root).is(log), "Vanilla sapling did not grow");
            for (var pos : BlockPos.betweenClosed(root.offset(-4,0,-4),root.offset(4,16,4))) {
                if (f.l.getBlockState(pos).is(log)) logs.add(pos.immutable());
            }
            check(logs.size() >= 4, "Vanilla tree had fewer than four logs");
            f.l.setBlockAndUpdate(root.east(),Blocks.STONE.defaultBlockState());
        }).thenWaitUntil(() -> {
            var remaining = logs.stream().filter(pos -> f.l.getBlockState(pos).is(log)).toList();
            check(remaining.isEmpty(), "Vanilla tree left uncut logs " + remaining + " at post " + f.p
                    + " with worker at " + f.v.position() + " and axe damage " + f.s.getItem(EmploymentData.TOOL).getDamageValue());
            check(f.v.position().distanceToSqr(start) > 1, "Worker never approached the trunk");
        }).thenIdle(20).thenExecute(()->{
            // The low oak canopy can physically seal drops beside the post.
            // Run vanilla random ticks on already unsupported leaves to exercise collection after decay.
            decayUnsupportedLeaves(f.l,root);
        }).thenWaitUntil(()->{
            check(count(f, wood) == logs.size(), "Some generated logs were not physically collected after decay");
            check(f.s.getItem(EmploymentData.TOOL).getDamageValue() == logs.size(), "Durability did not match actual cuts");
            check(f.l.getBlockState(f.p).is(WorkModule.PROFESSIONAL.get(Profession.LUMBERJACK).get()), "Tree cut affected the work post");
        }).thenExecute(() -> {f.v.setNoAi(true);isolated.release();}).thenSucceed();
    }

    private static void decayUnsupportedLeaves(ServerLevel level,BlockPos root){
        for(var pos:BlockPos.betweenClosed(root.offset(-7,0,-7),root.offset(7,20,7))){
            var state=level.getBlockState(pos);
            if(state.getBlock() instanceof LeavesBlock&&state.getValue(LeavesBlock.DISTANCE)==7)
                state.randomTick(level,pos,level.getRandom());
        }
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=60,environment="residenciasaldeoes:batch/lumberjack_bounds")
    public static void lumberjack_area_is_exact_manual_and_survives_save(GameTestHelper h){
        var f=fixture(h,Profession.LUMBERJACK);
        check(f.l.getBlockState(f.p).is(WorkModule.PROFESSIONAL.get(Profession.LUMBERJACK).get()),"station conversion");
        check(f.s.getItem(EmploymentData.PAYMENT).isEmpty(),"ten emeralds");
        check(!IndustrialRules.selectSize(f.l,f.s,25),"level one unlocked the second option");
        for(int level=1;level<=5;level++){
            level(f,level,(level-1)*25L);
            check(IndustrialRules.size(f.l,f.s)==15+10*Math.max(0,level-2),"level expanded area");
            int width=15+10*(level-1);
            var legacy=EmploymentData.load(EmploymentData.get(f.l).save(new CompoundTag())).station(f.s.id);
            legacy.industry.remove("lumberjack_width");
            legacy.industry.putInt("size",level*5);
            check(IndustrialRules.size(f.l,legacy)==width && IndustrialRules.size(f.l,legacy)==width,"legacy option migrated incorrectly");
            check(IndustrialRules.selectSize(f.l,f.s,width),"could not select "+width);
            var bounds=IndustrialWork.area(f.l,f.s);
            check(bounds.getXsize()==width&&bounds.getYsize()==21&&bounds.getZsize()==width,"wrong dimensions "+bounds);
            check(bounds.minX==f.p.getX()-width/2&&bounds.maxX==f.p.getX()+width/2+1
                    &&bounds.minZ==f.p.getZ()-width/2&&bounds.maxZ==f.p.getZ()+width/2+1
                    &&bounds.minY==f.p.getY()-5&&bounds.maxY==f.p.getY()+16,"incorrect centering");
            for(int dx:new int[]{-width/2,0,width/2})for(int dz:new int[]{-width/2,0,width/2}){
                check(bounds.contains(Vec3.atBottomCenterOf(f.p.offset(dx,-5,dz))),"bottom boundary missing");
                check(bounds.contains(Vec3.atBottomCenterOf(f.p.offset(dx,15,dz))),"top boundary missing");
            }
            check(!bounds.contains(Vec3.atBottomCenterOf(f.p.east(width/2+1))),"outside horizontal boundary");
            check(!bounds.contains(Vec3.atBottomCenterOf(f.p.above(16)))
                    &&!bounds.contains(Vec3.atBottomCenterOf(f.p.below(6))),"outside vertical boundary");
        }
        var restored=EmploymentData.load(EmploymentData.get(f.l).save(new CompoundTag())).station(f.s.id);
        check(restored!=null&&restored.worker.equals(f.v.getUUID())&&restored.profession==Profession.LUMBERJACK
                &&restored.industry.getIntOr("lumberjack_width", 0)==55,"saved lumberjack state");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=750,environment="residenciasaldeoes:batch/lumberjack_upper_corner")
    public static void lumberjack_cuts_eligible_tree_through_upper_corner(GameTestHelper h){
        // Exactly two of the four logs are inside the working volume.
        var area=new IsolatedGameTestArea(h,new BlockPos(8192,0,8192));
        area.whenReady(h,()->assertLumberjackCutsAtCorner(h,14,area));
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=400,environment="residenciasaldeoes:batch/lumberjack_upper_corner_reject")
    public static void lumberjack_rejects_tree_with_only_its_root_at_upper_corner(GameTestHelper h) {
        var area=new IsolatedGameTestArea(h,new BlockPos(-8192,0,8192));
        area.whenReady(h,()->assertLumberjackRejectsUpperCorner(h,area));
    }

    private static void assertLumberjackRejectsUpperCorner(GameTestHelper h,IsolatedGameTestArea area) {
        var f=fixture(h,Profession.LUMBERJACK,48,area.offset,post->{});
        var edge=f.p.offset(7,15,7);
        clearTreeTerrace(f,edge);
        for(var floor:BlockPos.betweenClosed(f.p.offset(0,14,3),edge.below()))
            f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        var root=lumberTree(f,edge,Blocks.OAK_LOG,Blocks.OAK_LEAVES,4);
        var above=lumberTree(f,f.p.offset(-5,16,7),Blocks.SPRUCE_LOG,Blocks.SPRUCE_LEAVES,4);
        var below=lumberTree(f,f.p.offset(1,-9,7),Blocks.BIRCH_LOG,Blocks.BIRCH_LEAVES,4);
        f.v.setPos(Vec3.atBottomCenterOf(root.west(5).north(2)));
        f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.NETHERITE_AXE));
        f.v.setNoAi(false);
        h.startSequence().thenIdle(200).thenExecute(()->{
            for(int y=0;y<4;y++)check(f.l.getBlockState(root.above(y)).is(Blocks.OAK_LOG),"25% tree at the upper corner was cut");
            check(f.l.getBlockState(above).is(Blocks.SPRUCE_LOG),"Cut a tree entirely above the volume");
            check(f.l.getBlockState(below.above(3)).is(Blocks.BIRCH_LOG),"Cut a tree entirely below the volume");
            check(!f.s.industry.contains("lumberjack_tree"),"Outside tree was assigned");
            f.v.setNoAi(true);
            area.release();
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=750,environment="residenciasaldeoes:batch/lumberjack_lower_corner")
    public static void lumberjack_cuts_tree_starting_at_lower_corner(GameTestHelper h){
        assertLumberjackCutsAtCorner(h,-5,null);
    }

    private static void assertLumberjackCutsAtCorner(GameTestHelper h,int height,IsolatedGameTestArea area){
        // Keep the whole lower terrace above the superflat base layers.
        var f=fixture(h,Profession.LUMBERJACK,area==null?24:60,area==null?BlockPos.ZERO:area.offset,post->{});
        var edge=f.p.offset(7,height,7);
        var outside=f.p.offset(-8,height,7);
        if(area!=null)clearTreeTerrace(f,edge);
        for(var floor:BlockPos.betweenClosed(f.p.offset(-8,height-1,3),edge.below()))
            f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        var root=lumberTree(f,edge,Blocks.OAK_LOG,Blocks.OAK_LEAVES,4);
        lumberTree(f,outside,Blocks.OAK_LOG,Blocks.OAK_LEAVES,4);
        var start=Vec3.atBottomCenterOf(root.west(5).north(2));
        f.v.setPos(start);
        f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.NETHERITE_AXE));
        f.v.setNoAi(false);
        h.succeedWhen(()->{
            check(count(f,Items.OAK_LOG)==4,"worker did not finish the boundary tree at "+root+" from "+f.v.position()+" state="+f.s.industry);
            check(f.v.distanceToSqr(start)>1,"worker did not approach the boundary tree");
            check(f.l.isEmptyBlock(root)&&f.l.isEmptyBlock(root.above(3)),"boundary tree left logs");
            check(f.l.getBlockState(outside).is(Blocks.OAK_LOG),"cut an independent tree outside the area");
            f.v.setNoAi(true);
            if(area!=null)area.release();
        });
    }

    private static void clearTreeTerrace(F f,BlockPos edge){
        for(var position:BlockPos.betweenClosed(edge.offset(-16,0,-6),edge.offset(2,6,2)))
            f.l.removeBlock(position,false);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1350,environment="residenciasaldeoes:batch/lumberjack_opposite_corners")
    public static void lumberjack_crosses_selected_fifty_five_block_square_to_cut_and_replant(GameTestHelper h) {
        var f=fixture(h,Profession.LUMBERJACK,106,post->{});
        level(f,5,100);
        check(IndustrialRules.selectSize(f.l,f.s,55),"Could not select 55×55");
        for(var cell:BlockPos.betweenClosed(f.p.offset(-27,-1,-27),f.p.offset(27,-1,27)))
            f.l.setBlockAndUpdate(cell,Blocks.DIRT.defaultBlockState());
        var tickets=new HashSet<ChunkPos>();
        for(int x=-27;x<=43;x+=16)for(int z=-27;z<=43;z+=16){
            var chunk=new ChunkPos(f.p.offset(x,0,z));
            if(f.l.setChunkForced(chunk.x,chunk.z,true))tickets.add(chunk);
        }
        var root=f.p.offset(25,0,25);
        var sapling=(SaplingBlock)Blocks.BIRCH_SAPLING;
        recordSaplingPlacement(f,root,sapling);
        var random=net.minecraft.util.RandomSource.create(9);
        sapling.advanceTree(f.l,root,f.l.getBlockState(root),random);
        sapling.advanceTree(f.l,root,f.l.getBlockState(root),random);
        check(f.l.getBlockState(root).is(Blocks.BIRCH_LOG),"Opposite-corner tree did not grow");
        f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.NETHERITE_AXE));
        f.s.setItem(EmploymentData.INPUT_A,new ItemStack(Items.BIRCH_SAPLING,4));
        var from=Vec3.atBottomCenterOf(f.p.offset(-27,0,-27));
        f.v.setPos(from);
        f.v.setNoAi(false);
        h.succeedWhen(()->{
            check(f.l.getBlockState(root).is(Blocks.BIRCH_SAPLING),"Distant tree not replanted: "+f.v.position());
            check(count(f,Items.BIRCH_LOG)>0&&f.v.distanceToSqr(from)>3600,"Distant trunk was not physically reached and collected");
            f.v.setNoAi(true);
            for(var chunk:tickets)f.l.setChunkForced(chunk.x,chunk.z,false);
        });
    }

    private static int cutWork(F f) {
        return f.s.industry.getCompoundOrEmpty("lumberjack_tree").getListOrEmpty("logs")
            .getCompoundOrEmpty(0).getIntOr("cut_work", 0);
    }

    private static F timberFixture(GameTestHelper h,Item axe,int workerLevel){
        var f=fixture(h,Profession.LUMBERJACK);
        level(f,workerLevel,0);
        for(var p:BlockPos.betweenClosed(f.p.offset(-2,-1,-2),f.p.offset(2,-1,2)))
            f.l.setBlockAndUpdate(p,Blocks.DIRT.defaultBlockState());
        lumberTree(f,f.p.east(2),Blocks.OAK_LOG,Blocks.OAK_LEAVES,6);
        f.v.setPos(f.p.getX()+1.5,f.p.getY(),f.p.getZ()+1.5);
        f.s.setItem(EmploymentData.TOOL,new ItemStack(axe));
        f.v.setNoAi(false);
        return f;
    }

    private static void lumberTime(GameTestHelper h,Item axe,int ticks,int workerLevel){
        var f=timberFixture(h,axe,workerLevel);
        var root=f.p.east(2);
        long[] firstStroke={-1}, firstCut={-1}, secondStroke={-1};
        h.succeedWhen(()->{
            long now=f.l.getGameTime();
            if(firstStroke[0]<0&&cutWork(f)>0)firstStroke[0]=now;
            check(f.l.isEmptyBlock(root),"Waiting for first cut");
            if(firstCut[0]<0){
                firstCut[0]=now;
                if(firstStroke[0]<0||now-firstStroke[0]+1!=ticks)
                    h.fail("Incorrect number of ticks on the first log: "+(now-firstStroke[0]+1)+" with "+axe);
            }
            if(secondStroke[0]<0&&cutWork(f)>0&&!f.l.isEmptyBlock(root.above()))secondStroke[0]=now;
            check(f.l.isEmptyBlock(root.above()),"Waiting for second cut");
            if(secondStroke[0]<0||now-secondStroke[0]+1!=ticks)
                h.fail("Incorrect number of ticks on the second log: "+(now-secondStroke[0]+1)+" with "+axe);
            int ground=f.l.getEntitiesOfClass(ItemEntity.class,IndustrialWork.area(f.l,f.s),
                    item->item.getItem().is(Items.OAK_LOG)).stream().mapToInt(item->item.getItem().getCount()).sum();
            check(ground>=2&&ground<=(axe==Items.GOLDEN_AXE?4:2)&&count(f,Items.OAK_LOG)==0
                &&f.s.getItem(27).getDamageValue()==2,"Expected physical log drops and two uses after two cuts: "+ground);
            f.v.setNoAi(true);
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1480,environment="residenciasaldeoes:batch/lumberjack_timing")
    public static void lumberjack_wood_700_ticks_at_level_five(GameTestHelper h){lumberTime(h,Items.WOODEN_AXE,700,5);}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1280,environment="residenciasaldeoes:batch/lumberjack_timing")
    public static void lumberjack_stone_600_ticks(GameTestHelper h){lumberTime(h,Items.STONE_AXE,600,1);}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1080,environment="residenciasaldeoes:batch/lumberjack_timing")
    public static void lumberjack_iron_500_ticks(GameTestHelper h){lumberTime(h,Items.IRON_AXE,500,1);}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=880,environment="residenciasaldeoes:batch/lumberjack_timing")
    public static void lumberjack_gold_400_ticks(GameTestHelper h){lumberTime(h,Items.GOLDEN_AXE,400,1);}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=680,environment="residenciasaldeoes:batch/lumberjack_timing")
    public static void lumberjack_emerald_300_ticks(GameTestHelper h){lumberTime(h,IndustrialTools.AXE.get(),300,1);}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=480,environment="residenciasaldeoes:batch/lumberjack_timing")
    public static void lumberjack_diamond_200_ticks(GameTestHelper h){lumberTime(h,Items.DIAMOND_AXE,200,1);}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=280,environment="residenciasaldeoes:batch/lumberjack_timing")
    public static void lumberjack_netherite_100_ticks_at_level_one(GameTestHelper h){lumberTime(h,Items.NETHERITE_AXE,100,1);}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1480,environment="residenciasaldeoes:batch/lumberjack_timing")
    public static void lumberjack_wood_700_ticks_at_level_one(GameTestHelper h){lumberTime(h,Items.WOODEN_AXE,700,1);}

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=640,environment="residenciasaldeoes:batch/lumberjack_swap_night")
    public static void lumberjack_axe_swap_and_night_preserve_the_saved_fraction(GameTestHelper h){
        var f=timberFixture(h,Items.WOODEN_AXE,1);
        var root=f.p.east(2);
        var wood=f.s.getItem(27);
        var replacement=new ItemStack(Items.NETHERITE_AXE);
        int[] completed={0};
        long[] changed={0};
        h.startSequence().thenWaitUntil(()->check(cutWork(f)>=21000,"Waiting for half of the wooden cut"))
            .thenExecute(()->{
                completed[0]=cutWork(f);
                var serialized=EmploymentData.get(f.l).save(new CompoundTag());
                var restored=EmploymentData.load(serialized).station(f.s.id);
                check(restored.industry.equals(f.s.industry),"In-progress cut did not serialize");
                br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 13000);
            }).thenIdle(40).thenExecute(()->{
                check(cutWork(f)==completed[0]&&f.l.getBlockState(root).is(Blocks.OAK_LOG),"Night changed unfinished work");
                f.s.setItem(27,replacement);
                f.v.getNavigation().stop();
                f.v.setPos(Vec3.atBottomCenterOf(f.p.offset(1,0,1)));
                br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 1000);
            }).thenWaitUntil(()->check(cutWork(f)>completed[0],"Waiting for first replacement stroke"))
            .thenExecute(()->{
                changed[0]=f.l.getGameTime();
                check(f.l.getBlockState(root).is(Blocks.OAK_LOG),"Axe swap broke the log immediately");
            }).thenWaitUntil(()->check(f.l.isEmptyBlock(root),"Waiting for continued cut"))
            .thenExecute(()->{
                int remaining=(42000-completed[0]+419)/420;
                check(f.l.getGameTime()-changed[0]+1==remaining,"Replacement axe did not retain accrued work");
                check(wood.getDamageValue()==0&&replacement.getDamageValue()==1
                    &&f.s.industry.getLongOr("lumberjack_cut_count", 0L)==1,"Tool replacement duplicated the cut or wear");
                f.v.setNoAi(true);
            }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1060,environment="residenciasaldeoes:batch/lumberjack_tall")
    public static void lumberjack_netherite_and_tall_tree_leave_outside_and_decorative_logs(GameTestHelper h){
        var f=fixture(h,Profession.LUMBERJACK);
        for(var p:BlockPos.betweenClosed(f.p.offset(-2,-1,-2),f.p.offset(2,-1,2))) f.l.setBlockAndUpdate(p,Blocks.DIRT.defaultBlockState());
        f.v.setPos(f.p.getX()+1.5,f.p.getY(),f.p.getZ()+1.5);
        var root=lumberTree(f,f.p.east(2),Blocks.SPRUCE_LOG,Blocks.SPRUCE_LEAVES,8);
        var outside=lumberTree(f,f.p.west(3),Blocks.BIRCH_LOG,Blocks.BIRCH_LEAVES,5);
        var decorated=f.p.south(2).west();
        for(int y=0;y<3;y++) f.l.setBlockAndUpdate(decorated.above(y),Blocks.OAK_LOG.defaultBlockState());
        f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.NETHERITE_AXE));
        f.v.setNoAi(false);
        long[] first={-1};
        h.succeedWhen(()->{
            check(f.l.isEmptyBlock(root),"waiting for first cut");
            if(first[0]<0)first[0]=f.l.getGameTime();
            if(f.l.getGameTime()-first[0]<100&&f.l.isEmptyBlock(root.above()))h.fail("netherite cut before its full duration");
            check(f.l.isEmptyBlock(root.above(7)),"waiting for the top log");
            check(count(f,Items.SPRUCE_LOG)==8&&f.s.getItem(27).getDamageValue()==8,"tall tree count or wear");
            check(f.l.getBlockState(outside).is(Blocks.BIRCH_LOG)&&f.l.getBlockState(decorated).is(Blocks.OAK_LOG),"outside tree or decor changed");
            check(f.l.isEmptyBlock(root.east().above(7)), "unsupported canopy remained after tree completion");
            f.v.setNoAi(true);
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=2000,environment="residenciasaldeoes:batch/lumberjack_giant_threshold")
    public static void lumberjack_fells_all_logs_of_a_tree_exactly_half_inside(GameTestHelper h) {
        var f=fixture(h,Profession.LUMBERJACK,36,post->{});
        for(var soil:BlockPos.betweenClosed(f.p.offset(-6,-1,-6),f.p.offset(6,-1,6)))
            f.l.setBlockAndUpdate(soil,Blocks.STONE.defaultBlockState());
        var root=lumberTree(f,f.p.east(2),Blocks.SPRUCE_LOG,Blocks.SPRUCE_LEAVES,16);
        f.v.setPos(Vec3.atBottomCenterOf(root.south()));
        f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.NETHERITE_AXE));
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(()->{
            for(int y=0;y<16;y++)
                check(!f.l.getBlockState(root.above(y)).is(Blocks.SPRUCE_LOG),"Uncut giant tree log at height "+y);
            check(f.s.industry.getLongOr("lumberjack_cut_count", 0L)==16,"Incomplete or duplicated tree cut");
        }).thenExecute(()->f.v.setNoAi(true)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=260,environment="residenciasaldeoes:batch/lumberjack_giant_threshold")
    public static void lumberjack_rejects_a_tree_with_less_than_half_inside(GameTestHelper h) {
        var f=fixture(h,Profession.LUMBERJACK,36,post->{});
        for(var soil:BlockPos.betweenClosed(f.p.offset(-6,17,-6),f.p.offset(6,17,6)))
            f.l.setBlockAndUpdate(soil,Blocks.STONE.defaultBlockState());
        var root=lumberTree(f,f.p.east(2).above(18),Blocks.SPRUCE_LOG,Blocks.SPRUCE_LEAVES,17);
        f.v.setPos(Vec3.atBottomCenterOf(root.south()));
        f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.NETHERITE_AXE));
        f.v.setNoAi(false);
        h.startSequence().thenIdle(200).thenExecute(()->{
            for(int y=0;y<17;y++)
                check(f.l.getBlockState(root.above(y)).is(Blocks.SPRUCE_LOG),"Ineligible tree was cut");
            check(!f.s.industry.contains("lumberjack_tree"),"Ineligible tree was assigned");
            f.v.setNoAi(true);
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=2000,environment="residenciasaldeoes:batch/lumberjack_giant_threshold")
    public static void lumberjack_collects_its_own_logs_outside_the_horizontal_boundary(GameTestHelper h) {
        var f=fixture(h,Profession.LUMBERJACK,36,post->{});
        var root=f.p.east(8);
        for(var floor:BlockPos.betweenClosed(f.p.offset(-3,-1,-4),root.offset(3,-1,4)))
            f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        f.l.setBlockAndUpdate(root.below(),Blocks.DIRT.defaultBlockState());
        var logs=new ArrayList<BlockPos>();
        for(int y=0;y<6;y++) {
            logs.add(root.above(y));
            logs.add(root.west().above(y+2));
        }
        for(var pos:logs)f.l.setBlockAndUpdate(pos,Blocks.OAK_LOG.defaultBlockState());
        var crown=root.west().above(7);
        var leaf=Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE,1);
        for(var direction:Direction.Plane.HORIZONTAL)f.l.setBlockAndUpdate(crown.relative(direction),leaf);
        f.l.setBlockAndUpdate(crown.above(),leaf);
        f.v.setPos(Vec3.atBottomCenterOf(root.south()));
        f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.NETHERITE_AXE));
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(()->{
            check(logs.stream().noneMatch(pos->f.l.getBlockState(pos).is(Blocks.OAK_LOG)),"border tree still has logs");
            check(count(f,Items.OAK_LOG)==12,"missing timber from the tree outside the area");
        }).thenExecute(()->f.v.setNoAi(true)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=280,environment="residenciasaldeoes:batch/lumberjack_minimum_replant")
    public static void lumberjack_never_plants_arbitrary_saplings(GameTestHelper h){
        var f=fixture(h,Profession.LUMBERJACK,36,post->{});
        var root=f.p.east(4).south(3);
        for(var soil:BlockPos.betweenClosed(f.p.offset(-7,-1,-7),f.p.offset(7,-1,7)))
            f.l.setBlockAndUpdate(soil,Blocks.STONE.defaultBlockState());
        lumberClearance(f,root);
        f.l.setBlockAndUpdate(root.below(),Blocks.DIRT.defaultBlockState());
        f.s.setItem(EmploymentData.INPUT_A,new ItemStack(Items.OAK_SAPLING,5));
        f.v.setNoAi(false);
        h.startSequence().thenIdle(200).thenExecute(()->{
            check(f.l.isEmptyBlock(root)&&f.s.getItem(EmploymentData.INPUT_A).getCount()==5
                &&f.s.industry.getLongOr("lumberjack_plant_count", 0L)==0,"Free planting consumed stock");
            f.v.setNoAi(true);
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=430,environment="residenciasaldeoes:batch/lumberjack_extra_forest_drops")
    public static void lumberjack_physically_collects_only_forest_drops_up_to_three_blocks_beyond_the_edge(GameTestHelper h){
        var loaded=new IsolatedGameTestArea(h,BlockPos.ZERO);
        var post=h.absolutePos(new BlockPos(8,38,8));
        loaded.include(post.offset(-6,0,-13),post.offset(18,0,10));
        loaded.whenReady(h,()->exerciseForestDrops(h,loaded));
    }

    private static void exerciseForestDrops(GameTestHelper h,IsolatedGameTestArea loaded){
        var f=fixture(h,Profession.LUMBERJACK,36,post->{});
        for(var floor:BlockPos.betweenClosed(f.p.offset(-3,-1,-7),f.p.offset(13,-1,10)))
            f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        var area=IndustrialWork.area(f.l,f.s);
        var inner=looseMeat(f,f.p.east(5),Items.OAK_SAPLING,1);
        var one=looseMeat(f,f.p.east(8).south(),Items.SPRUCE_SAPLING,2);
        var two=looseMeat(f,f.p.east(9).south(),Items.BIRCH_SAPLING,3);
        var three=looseMeat(f,f.p.east(10).south(),Items.JUNGLE_SAPLING,4);
        var four=looseMeat(f,f.p.east(11).south(3),Items.ACACIA_SAPLING,5);
        var log=looseMeat(f,f.p.east(9).south(2),Items.DARK_OAK_LOG,2);
        var stick=looseMeat(f,f.p.east(8),Items.STICK,3);
        var apple=looseMeat(f,f.p.east(10).south(4),Items.APPLE,4);
        var unrelated=looseMeat(f,f.p.east(9).south(3),Items.DIAMOND,1);

        var neighbor=f.p.east(9).south(8).below();
        f.l.setBlockAndUpdate(neighbor,WorkModule.PROFESSIONAL.get(Profession.FARMER).get().defaultBlockState());
        var other=((WorkBlockEntity) f.l.getBlockEntity(neighbor)).station();
        var farmer=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        farmer.setPos(Vec3.atBottomCenterOf(neighbor.south().above()));
        farmer.setNoAi(true);
        f.l.addFreshEntity(farmer);
        check(ResidenceData.get(f.l).link(f.l,ResidenceData.get(f.l).owner(f.v.getUUID()).pos,farmer).equals("ok"),
            "Could not link the neighboring worker");
        other.active=true;
        other.worker=farmer.getUUID();
        other.industry.putInt("size",5);
        other.setChanged();
        var reserved=looseMeat(f,f.p.east(9).south(6),Items.BIRCH_SAPLING,8);
        reserved.getPersistentData().store(FarmerLogistics.HARVEST_STATION, net.minecraft.core.UUIDUtil.CODEC,other.id);

        var trap=f.p.east(9).north(5);
        for(var direction:Direction.Plane.HORIZONTAL)
            for(int height=0;height<3;height++)
                f.l.setBlockAndUpdate(trap.relative(direction).above(height),Blocks.STONE.defaultBlockState());
        f.l.setBlockAndUpdate(trap.above(3),Blocks.STONE.defaultBlockState());
        var blocked=looseMeat(f,trap,Items.DARK_OAK_SAPLING,6);

        for(var floor:BlockPos.betweenClosed(f.p.offset(7,-1,-13),f.p.offset(18,-1,-4)))
            f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        var neighboringPost=f.p.offset(15,0,-11);
        f.l.setBlockAndUpdate(neighboringPost,WorkModule.PROFESSIONAL.get(Profession.LUMBERJACK).get().defaultBlockState());
        var forester=((WorkBlockEntity) f.l.getBlockEntity(neighboringPost)).station();
        var second=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        second.setPos(Vec3.atBottomCenterOf(neighboringPost.south()));
        f.l.addFreshEntity(second);
        check(ResidenceData.get(f.l).link(f.l,ResidenceData.get(f.l).owner(f.v.getUUID()).pos,second).equals("ok"),
            "Could not link the second lumberjack");
        forester.worker=second.getUUID();
        forester.setChanged();
        var overlapping=looseMeat(f,f.p.east(10).north(4),Items.ACACIA_SAPLING,7);

        var start=Vec3.atBottomCenterOf(f.p.east(3));
        f.v.setPos(start);
        f.v.setNoAi(false);
        var outside=new boolean[1];
        h.startSequence().thenWaitUntil(()->{
            outside[0]|=!area.contains(f.v.position());
            var outstanding=List.of(inner,one,two,three,log,stick,apple,overlapping).stream()
                .filter(ItemEntity::isAlive).toList();
            check(outstanding.isEmpty(),
                "Worker did not finish legitimate pickups from "+f.v.position()+" at "+f.v.getNavigation().getTargetPos()
                +" remaining="+outstanding.stream().map(item->item.getItem()+" at "+item.position()).toList()
                +" second="+second.position()+" at "+second.getNavigation().getTargetPos());
        }).thenWaitUntil(()->check(outside[0]&&area.contains(f.v.position()),"Worker did not leave and return physically"))
            .thenExecuteFor(50,()->{
                check(List.of(four,reserved,blocked,unrelated).stream().allMatch(ItemEntity::isAlive),
                    "Ineligible stock removed, fourth="+four.isAlive()+" reserved="+reserved.isAlive()
                        +" blocked="+blocked.isAlive()+" unrelated="+unrelated.isAlive());
                check(f.s.countItem(Items.OAK_SAPLING)==1&&f.s.countItem(Items.SPRUCE_SAPLING)==2&&f.s.countItem(Items.BIRCH_SAPLING)==3
                    &&f.s.countItem(Items.JUNGLE_SAPLING)==4&&count(f,Items.DARK_OAK_LOG)==2
                    &&count(f,Items.APPLE)==4&&count(f,Items.STICK)==3,"Wrong collected counts or duplicated drops");
                check(forester.countItem(Items.ACACIA_SAPLING)==7&&f.s.countItem(Items.ACACIA_SAPLING)==0,
                    "The second lumberjack lost its drop or the two workers duplicated it");
                check(IndustrialWork.area(f.l,f.s).equals(area),"Collection expanded the chopping volume");
            }).thenExecute(()->{
                f.v.setNoAi(true);
                second.setNoAi(true);
                loaded.release();
            }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=290,environment="residenciasaldeoes:batch/lumberjack_vertical_forest_drops")
    public static void lumberjack_collects_at_both_vertical_margins_and_rejects_the_fourth_layer(GameTestHelper h){
        var f=fixture(h,Profession.LUMBERJACK,36,post->{});
        int[] margins={18,-8};
        var sequence=h.startSequence();
        for(int edge:margins){
            var takeAt=f.p.offset(5,edge,0);
            var leaveAt=f.p.offset(5,edge+(edge>0?1:-1),3);
            var start=takeAt.west(5);
            ItemStack stack=new ItemStack(edge>0?Items.SPRUCE_SAPLING:Items.BIRCH_SAPLING);
            var drops=new ItemEntity[2];
            sequence.thenExecute(()->{
                for(var p:BlockPos.betweenClosed(start.offset(-1,-1,-1),takeAt.offset(1,-1,1)))
                    f.l.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
                f.l.setBlockAndUpdate(leaveAt.below(),Blocks.STONE.defaultBlockState());
                drops[0]=looseMeat(f,takeAt,stack.getItem(),1);
                drops[1]=looseMeat(f,leaveAt,Items.ACACIA_SAPLING,1);
                f.v.getNavigation().stop();
                f.v.setPos(Vec3.atBottomCenterOf(start));
                f.v.setDeltaMovement(Vec3.ZERO);
                f.v.setNoAi(false);
            }).thenWaitUntil(()->check(!drops[0].isAlive()&&count(f,stack.getItem())==1,
                "No physical forest pickup at Y"+edge+" from "+f.v.position()))
                .thenExecute(()->check(drops[1].isAlive(),"Fourth vertical layer was collected"));
        }
        sequence.thenExecute(()->f.v.setNoAi(true)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1050,environment="residenciasaldeoes:batch/lumberjack_replant_from_extra_margin")
    public static void lumberjack_replants_from_a_sapling_recovered_outside_the_workplace(GameTestHelper h){
        var f=fixture(h,Profession.LUMBERJACK,36,post->{});
        for(var floor:BlockPos.betweenClosed(f.p.offset(-7,-1,-7),f.p.offset(12,-1,7)))
            f.l.setBlockAndUpdate(floor,Blocks.DIRT.defaultBlockState());
        var root=f.p.east(6);
        var sapling=(SaplingBlock) Blocks.BIRCH_SAPLING;
        recordSaplingPlacement(f,root,sapling);
        var random=net.minecraft.util.RandomSource.create(9);
        sapling.advanceTree(f.l,root,f.l.getBlockState(root),random);
        sapling.advanceTree(f.l,root,f.l.getBlockState(root),random);
        check(f.l.getBlockState(root).is(Blocks.BIRCH_LOG),"Tree fixture did not grow");
        f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.NETHERITE_AXE));
        reserveStorageForLogs(f,Items.BIRCH_LOG);
        f.v.setPos(Vec3.atBottomCenterOf(root.west(2)));
        f.v.setNoAi(false);
        var external=new ItemEntity[1];
        h.startSequence().thenWaitUntil(()->check(f.s.industry.contains("lumberjack_next_tree")
            &&!f.s.industry.contains("lumberjack_tree"),"Waiting for the full natural cut"))
            .thenExecute(()->{
                for(var drop:f.l.getEntitiesOfClass(ItemEntity.class,IndustrialWork.area(f.l,f.s).inflate(5),
                        item->item.getItem().is(Items.BIRCH_SAPLING)))drop.discard();
                f.s.setItem(1,ItemStack.EMPTY);
                external[0]=looseMeat(f,f.p.east(10).south(2),Items.BIRCH_SAPLING,1);
            }).thenWaitUntil(()->{
                check(!external[0].isAlive()&&f.l.getBlockState(root).is(Blocks.BIRCH_SAPLING),
                    "Waiting for the original position to be replanted from the external sapling");
                check(count(f,Items.BIRCH_SAPLING)==0&&f.s.getItem(EmploymentData.INPUT_A).isEmpty(),
                    "Replanting duplicated or failed to consume the recovered sapling");
            }).thenExecute(()->f.v.setNoAi(true)).thenSucceed();
    }

    private static void recordSaplingPlacement(F f,BlockPos root,SaplingBlock sapling){
        var player=new net.minecraft.server.level.ServerPlayer(f.l.getServer(),f.l,
            new GameProfile(UUID.randomUUID(),"ForestryTest"),net.minecraft.server.level.ClientInformation.createDefault());
        f.l.setBlockAndUpdate(root,sapling.defaultBlockState());
        var snapshot=net.neoforged.neoforge.common.util.BlockSnapshot.create(f.l.dimension(),f.l,root);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent(
            snapshot,f.l.getBlockState(root.below()),player));
    }

    private static void reserveStorageForLogs(F f,Item log){
        for(int slot=0;slot<EmploymentData.COMMON;slot++)f.s.setItem(slot,new ItemStack(Items.COBBLESTONE,64));
        f.s.setItem(0,new ItemStack(log));
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1300,environment="residenciasaldeoes:batch/lumberjack_replant")
    public static void lumberjack_replants_only_the_original_species_after_completion(GameTestHelper h){
        var area = new IsolatedGameTestArea(h, new BlockPos(65536,0,32768));
        area.whenReady(h, () -> {
            var f=fixture(h,Profession.LUMBERJACK,36,area.offset,post->{});
            var root=f.p.east(6);
            lumberClearance(f,root);
            for(var soil:BlockPos.betweenClosed(f.p.offset(-7,-1,-7),f.p.offset(7,-1,7)))
                f.l.setBlockAndUpdate(soil,Blocks.DIRT.defaultBlockState());
            var sapling=(SaplingBlock)Blocks.BIRCH_SAPLING;
            recordSaplingPlacement(f,root,sapling);
            var random=net.minecraft.util.RandomSource.create(9);
            sapling.advanceTree(f.l,root,f.l.getBlockState(root),random);
            sapling.advanceTree(f.l,root,f.l.getBlockState(root),random);
            check(f.l.getBlockState(root).is(Blocks.BIRCH_LOG),"Fixture failed to grow the recorded tree");
            f.v.setPos(Vec3.atBottomCenterOf(root.west(2)));
            f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.NETHERITE_AXE));
            f.s.setItem(EmploymentData.INPUT_A,new ItemStack(Items.OAK_SAPLING,4));
            // Allow timber pickup while leaving all dropped seedlings on the ground.
            reserveStorageForLogs(f,Items.BIRCH_LOG);
            f.v.setNoAi(false);
            h.startSequence().thenWaitUntil(()->check(f.s.industry.contains("lumberjack_next_tree")
                &&!f.s.industry.contains("lumberjack_tree"),"Waiting for the full registered trunk cut"))
                .thenExecute(()->{
                    f.l.setBlockAndUpdate(root,Blocks.STONE.defaultBlockState());
                }).thenIdle(130).thenExecute(()->{
                    check(f.l.getBlockState(root).is(Blocks.STONE)
                        &&f.s.getItem(EmploymentData.INPUT_A).getCount()==4,"Blocked plot or wrong species was used");
                    f.s.setItem(EmploymentData.INPUT_A,new ItemStack(Items.BIRCH_SAPLING));
                }).thenIdle(75).thenExecute(()->{
                    check(f.l.getBlockState(root).is(Blocks.STONE)&&f.s.getItem(EmploymentData.INPUT_A).getCount()==1,
                        "Replanting replaced a player block");
                    f.l.removeBlock(root,false);
                    f.l.setBlockAndUpdate(root.south(),Blocks.STONE.defaultBlockState());
                }).thenWaitUntil(()->check(f.l.getBlockState(root).is(Blocks.BIRCH_SAPLING)
                    &&f.s.getItem(EmploymentData.INPUT_A).isEmpty(),"Waiting for exact replant near an obstacle and boundary"))
                .thenExecute(()->{
                    f.v.discard();
                    area.release();
                }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=3600,environment="residenciasaldeoes:batch/lumberjack_three_complete_cycles")
    public static void lumberjack_picks_up_replants_and_then_starts_the_next_tree(GameTestHelper h){
        var f=fixture(h,Profession.LUMBERJACK,64,post->{});
        // Other batches leave an emerald chest within courier range. Keep this worker
        // on the forestry shift so unrelated residential trips cannot consume its test budget.
        f.v.getPersistentData().putLong("residenciasaldeoes_courier_retry_after",f.l.getGameTime()+2600);
        var roots=List.of(f.p.east(4),f.p.east(4).south(5),f.p.east(4).north(5));
        var sapling=(SaplingBlock)Blocks.BIRCH_SAPLING;
        int[] trunks=new int[roots.size()];
        for(var root:roots)lumberClearance(f,root);
        for(var soil:BlockPos.betweenClosed(f.p.offset(-12,-1,-12),f.p.offset(12,-1,12)))
            f.l.setBlockAndUpdate(soil,Blocks.DIRT.defaultBlockState());
        for(int tree=0;tree<roots.size();tree++){
            var root=roots.get(tree);
            recordSaplingPlacement(f,root,sapling);
            var random=net.minecraft.util.RandomSource.create(9);
            sapling.advanceTree(f.l,root,f.l.getBlockState(root),random);
            sapling.advanceTree(f.l,root,f.l.getBlockState(root),random);
            check(f.l.getBlockState(root).is(Blocks.BIRCH_LOG),"tree fixture did not grow");
            while(f.l.getBlockState(root.above(trunks[tree])).is(Blocks.BIRCH_LOG))trunks[tree]++;
        }
        var chest=f.p.west(3);
        f.l.setBlockAndUpdate(chest,Blocks.BARREL.defaultBlockState());
        var barrel=(BarrelBlockEntity)f.l.getBlockEntity(chest);
        var identity=UUID.randomUUID();
        br.com.kraftcity.persistence.KraftBlockMetadata.get(barrel).store("KraftCityDiscardIdentity", net.minecraft.core.UUIDUtil.CODEC, identity);
        f.s.industry.store("discard_binding_id", net.minecraft.core.UUIDUtil.CODEC,identity);
        f.s.industry.putLong("discard_binding_pos",chest.asLong());
        f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.NETHERITE_AXE));
        f.s.setItem(EmploymentData.INPUT_A,new ItemStack(Items.BIRCH_SAPLING,3));
        f.v.setPos(Vec3.atBottomCenterOf(roots.get(0).west(2)));
        f.v.setNoAi(false);
        int totalLogs=Arrays.stream(trunks).sum();
        var interruptedDrop=new ItemEntity[1];
        h.onEachTick(()->{
            if(f.s.industry.getLongOr("lumberjack_plant_count", 0L)==0)
                check(barrel.isEmpty(),"timber was unloaded before the first replant");
            if(!f.l.getBlockState(roots.get(0)).is(Blocks.BIRCH_SAPLING))
                check(roots.subList(1,3).stream().allMatch(root->f.l.getBlockState(root).is(Blocks.BIRCH_LOG)),
                    "a second trunk was started before first replant");
            long cut=f.s.industry.getLongOr("lumberjack_cut_count", 0L);
            if(cut>trunks[0])check(barrel.countItem(Items.BIRCH_LOG)>=trunks[0],"the second tree started before the first deposit");
            if(cut>trunks[0]+trunks[1])
                check(barrel.countItem(Items.BIRCH_LOG)>=trunks[0]+trunks[1],"the third tree started before the second deposit");
        });
        h.startSequence().thenWaitUntil(()->{
            check(f.l.getBlockState(roots.get(0)).is(Blocks.BIRCH_SAPLING),"waiting for the first exact replant");
            check(count(f,Items.BIRCH_LOG)>0,"first plot was replanted before collecting timber");
        }).thenWaitUntil(()->check(roots.stream().allMatch(root->f.l.getBlockState(root).is(Blocks.BIRCH_SAPLING)),
            "waiting for exact replants, worker at "+f.v.position()+" roots="+roots.stream().map(f.l::getBlockState).toList()
                +" seeds="+f.s.getItem(EmploymentData.INPUT_A)+" finishing="+f.s.industry.getCompoundOrEmpty("lumberjack_finishing")))
          .thenWaitUntil(()->check(barrel.countItem(Items.BIRCH_LOG)==totalLogs&&count(f,Items.BIRCH_LOG)==0,
              "all three replanting cycles must deposit exactly their harvested timber"))
          .thenExecute(()->{
              for(int slot=0;slot<EmploymentData.COMMON;slot++)f.s.setItem(slot,new ItemStack(Items.BIRCH_LOG,64));
              // Recreate a drop from this station at the location of the last replant.
              var drop=loose(f,f.v.blockPosition(),Items.STICK);
              drop.getPersistentData().store(FarmerLogistics.HARVEST_STATION, net.minecraft.core.UUIDUtil.CODEC,f.s.id);
              interruptedDrop[0]=drop;
          }).thenWaitUntil(()->{
              check(barrel.countItem(Items.BIRCH_LOG)>totalLogs,"waiting for delivery caused by a blocked pickup");
              check(!interruptedDrop[0].isAlive()&&count(f,Items.STICK)>0,"waiting for the interrupted pickup to resume");
              check(f.s.getItem(EmploymentData.TOOL).is(Items.NETHERITE_AXE),"delivery moved the worker's axe");
          }).thenExecute(()->f.v.setNoAi(true)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=3300,environment="residenciasaldeoes:batch/lumberjack_protection")
    public static void lumberjack_rejects_placed_pillars_and_resumes_after_axe_break(GameTestHelper h){
        var f=fixture(h,Profession.LUMBERJACK);
        for(var cell:BlockPos.betweenClosed(f.p.offset(-2,-1,-2),f.p.offset(2,-1,2)))
            f.l.setBlockAndUpdate(cell,Blocks.DIRT.defaultBlockState());
        var good=lumberTree(f,f.p.east(2),Blocks.BIRCH_LOG,Blocks.BIRCH_LEAVES,5);
        var placed=lumberTree(f,f.p.west(2),Blocks.OAK_LOG,Blocks.OAK_LEAVES,5);
        var actor=WorkerActor.get(f.l,new GameProfile(UUID.randomUUID(),"LumberjackBuilder"));
        var snapshot=net.neoforged.neoforge.common.util.BlockSnapshot.create(f.l.dimension(),f.l,placed.above(2));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent(
                snapshot,f.l.getBlockState(placed.below()),actor));
        f.s.setItem(1,new ItemStack(Items.BIRCH_PLANKS));
        var lastUse=new ItemStack(Items.NETHERITE_AXE);
        lastUse.setDamageValue(lastUse.getMaxDamage()-1);
        f.s.setItem(27,lastUse);
        f.v.setPos(f.p.getX()+1.5,f.p.getY(),f.p.getZ()+1.5);
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(()->{
            check(f.l.isEmptyBlock(good)&&f.s.getItem(27).isEmpty(),"first cut did not break axe");
            check(count(f,Items.BIRCH_LOG)==1,"waiting for first physical pickup");
        }).thenWaitUntil(()->{
            check(f.s.getItem(27).is(Items.WOODEN_AXE),"waiting for the salvaged log to become an axe");
            check(count(f,Items.BIRCH_LOG)==0&&count(f,Items.BIRCH_PLANKS)==0&&count(f,Items.STICK)==2,
                "a log plus one board made the axe without preserving the correct stick remainder");
            check(f.l.getBlockState(placed).is(Blocks.OAK_LOG),"constructed trunk changed");
        }).thenWaitUntil(()->{
            check(f.l.isEmptyBlock(good.above(4)),"waiting for resumed tree");
            check(count(f,Items.BIRCH_LOG)==4&&f.s.getItem(27).getDamageValue()==4,"resumed tree duplicated output or wear");
            check(f.l.getBlockState(placed).is(Blocks.OAK_LOG),"constructed trunk changed");
            f.v.setNoAi(true);
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=800,environment="residenciasaldeoes:batch/lumberjack_recovery")
    public static void lumberjack_recovers_only_an_explicitly_confirmed_legacy_tree(GameTestHelper h){
        var f=fixture(h,Profession.LUMBERJACK);
        for(var cell:BlockPos.betweenClosed(f.p.offset(-2,-1,-2),f.p.offset(2,-1,2))){
            f.l.setBlockAndUpdate(cell,Blocks.DIRT.defaultBlockState());
        }
        var legacy=lumberTree(f,f.p.east(2),Blocks.BIRCH_LOG,Blocks.BIRCH_LEAVES,4);
        var construction=lumberTree(f,f.p.west(2),Blocks.OAK_LOG,Blocks.OAK_LEAVES,4);
        var actor=WorkerActor.get(f.l,new GameProfile(UUID.randomUUID(),"LegacyLumberjackTree"));
        for(var pos:List.of(legacy,legacy.above(),legacy.above(2),legacy.above(3),construction)){
            var snapshot=net.neoforged.neoforge.common.util.BlockSnapshot.create(f.l.dimension(),f.l,pos);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent(
                snapshot,f.l.getBlockState(pos.below()),actor));
        }
        var server=f.l.getServer();
        var source=server.createCommandSourceStack().withLevel(f.l);
        var command="kraftcity lenhador recuperar_arvore "+f.p.getX()+" "+f.p.getY()+" "+f.p.getZ()+" ";
        var legacyCommand=command+legacy.getX()+" "+legacy.getY()+" "+legacy.getZ()+" confirmar";
        var constructionCommand=command+construction.getX()+" "+construction.getY()+" "+construction.getZ()+" confirmar";
        f.s.setItem(27,new ItemStack(Items.NETHERITE_AXE));
        f.v.setPos(Vec3.atBottomCenterOf(f.p.south()));
        f.v.setNoAi(false);
        h.startSequence().thenExecuteAfter(60,()->{
            check(f.l.getBlockState(legacy).is(Blocks.BIRCH_LOG),"Legacy mark did not protect the root");
            check(br.com.kraftcity.test.ForgeFixtures.runCommand(br.com.kraftcity.test.ForgeFixtures.withPermission(source, net.minecraft.server.permissions.PermissionLevel.MODERATORS),legacyCommand)==0,
                "Recovery accepted a source without operator permission");
            check(br.com.kraftcity.test.ForgeFixtures.runCommand(source,constructionCommand)==0,
                "Recovery accepted a partially marked trunk");
            check(br.com.kraftcity.test.ForgeFixtures.runCommand(source,legacyCommand)==4,"Legacy recovery failed");
            check(br.com.kraftcity.test.ForgeFixtures.runCommand(source,legacyCommand)==0,"Recovery was not idempotent");
        }).thenWaitUntil(()->{
            check(count(f,Items.BIRCH_LOG)==4,"Waiting for all recovered logs to be cut");
            check(f.l.getBlockState(construction).is(Blocks.OAK_LOG),"Unconfirmed construction changed");
            check(f.s.getItem(27).getDamageValue()==4,"Incorrect axe wear");
            f.v.setNoAi(true);
        }).thenSucceed();
    }

    private static void lumberClearance(F f,BlockPos root){
        for(var pos:BlockPos.betweenClosed(root.offset(-6,0,-6),root.offset(7,8,7))){
            if(pos.distSqr(f.p)<1)continue;
            if(!f.l.isEmptyBlock(pos))f.l.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
        }
    }

    // Preserve the 2,400-tick fixture's allowance per log after changing
    // Netherite cuts from 40 to 100 ticks. The generated tree exceeded 35 logs.
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=6000,environment="residenciasaldeoes:batch/lumberjack_dark_oak")
    public static void lumberjack_dark_oak_waits_for_four_saplings(GameTestHelper h){
        var f=fixture(h,Profession.LUMBERJACK,36,post->{});
        level(f,5,100);
        check(IndustrialRules.selectSize(f.l,f.s,25),"select dark oak area");
        var root=f.p.east(8);
        for(var cell:BlockPos.betweenClosed(f.p.offset(-12,-1,-12),f.p.offset(12,-1,12)))
            f.l.setBlockAndUpdate(cell,Blocks.DIRT.defaultBlockState());
        lumberClearance(f,root);
        var square=List.of(root,root.east(),root.south(),root.south().east());
        var sapling=(SaplingBlock)Blocks.DARK_OAK_SAPLING;
        for(var cell:square)recordSaplingPlacement(f,cell,sapling);
        var random=net.minecraft.util.RandomSource.create(11);
        var trigger=root.south().east();
        sapling.advanceTree(f.l,trigger,f.l.getBlockState(trigger),random);
        sapling.advanceTree(f.l,trigger,f.l.getBlockState(trigger),random);
        check(square.stream().allMatch(cell->f.l.getBlockState(cell).is(Blocks.DARK_OAK_LOG)),
            "Fixture failed to grow the four registered saplings");
        f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.NETHERITE_AXE));
        f.s.setItem(EmploymentData.INPUT_A,new ItemStack(Items.DARK_OAK_SAPLING));
        f.v.setPos(Vec3.atBottomCenterOf(root.west(2)));
        reserveStorageForLogs(f,Items.DARK_OAK_LOG);
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(()->check(f.s.industry.contains("lumberjack_next_tree")
            &&!f.s.industry.contains("lumberjack_tree"),"Waiting for the full 2x2 trunk cut: "+f.s.industry.getLongOr("lumberjack_cut_count", 0L)))
            .thenIdle(120).thenExecute(()->{
                check(square.stream().allMatch(f.l::isEmptyBlock)
                    &&f.s.getItem(EmploymentData.INPUT_A).getCount()==1,"Dark oak used a partial footprint");
                f.s.setItem(EmploymentData.INPUT_A,new ItemStack(Items.DARK_OAK_SAPLING,4));
            }).thenWaitUntil(()->check(square.stream().allMatch(cell->f.l.getBlockState(cell).is(Blocks.DARK_OAK_SAPLING))
                &&f.s.getItem(EmploymentData.INPUT_A).isEmpty(),"Waiting for exact 2x2 replant"))
            .thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=360,environment="residenciasaldeoes:batch/lumberjack_reduce")
    public static void lumberjack_resize_cancels_cutting_outside_the_new_area(GameTestHelper h){
        var f=fixture(h,Profession.LUMBERJACK);
        for(var cell:BlockPos.betweenClosed(f.p.offset(-5,-1,-5),f.p.offset(9,-1,4)))
            f.l.setBlockAndUpdate(cell,Blocks.DIRT.defaultBlockState());
        level(f,2,25);
        check(IndustrialRules.selectSize(f.l,f.s,25),"select initial larger area");
        var root=lumberTree(f,f.p.east(8),Blocks.OAK_LOG,Blocks.OAK_LEAVES,5);
        f.s.setItem(27,new ItemStack(Items.NETHERITE_AXE));
        f.v.setPos(f.p.getX()+7.5,f.p.getY(),f.p.getZ()+1.5);
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(()->check(f.l.isEmptyBlock(root)&&count(f,Items.OAK_LOG)==0,"waiting for first cut without pickup"))
            .thenExecute(()->check(IndustrialRules.selectSize(f.l,f.s,15),"shrink area"))
            .thenIdle(85).thenExecute(()->{
                check(f.l.getBlockState(root.above()).is(Blocks.OAK_LOG)&&count(f,Items.OAK_LOG)==0,"cut or collected outside new area");
                f.v.setNoAi(true);
            }).thenSucceed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=380,environment="residenciasaldeoes:batch/lumberjack_physical")
    public static void lumberjack_walks_to_forest_drops(GameTestHelper h){
        var f=fixture(h,Profession.LUMBERJACK,12,post->{});
        level(f,2,25);
        check(IndustrialRules.selectSize(f.l,f.s,25),"select larger collection area");
        buildWalkableFloor(f,ResidenceData.get(f.l).owner(f.v.getUUID()).pos);
        for(var floor:BlockPos.betweenClosed(f.p.offset(1,0,-2),f.p.offset(11,0,2)))
            f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        var start=Vec3.atBottomCenterOf(f.p.east().above());
        var target=Vec3.atBottomCenterOf(f.p.east(11).above());
        f.v.setPos(start);
        f.v.setNoAi(false);
        var item=new net.minecraft.world.entity.item.ItemEntity(f.l,target.x,target.y,target.z,new ItemStack(Items.STICK,3));
        item.setDeltaMovement(Vec3.ZERO);
        f.l.addFreshEntity(item);
        h.runAfterDelay(2,()->check(item.isAlive()&&count(f,Items.STICK)==0,"remote pickup"));
        h.succeedWhen(()->{
            check(count(f,Items.STICK)==3,"waiting for physical pickup");
            check(!item.isAlive()&&f.v.distanceToSqr(target)<2.25,"items were collected without reaching them");
            f.v.setNoAi(true);
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=850,environment="residenciasaldeoes:batch/lumberjack_resume")
    public static void lumberjack_resumes_remaining_trunk_after_night_and_storm(GameTestHelper h){
        var f=fixture(h,Profession.LUMBERJACK,12,post->{});
        buildWalkableFloor(f,ResidenceData.get(f.l).owner(f.v.getUUID()).pos);
        var root=lumberTree(f,f.p.east(2).above(),Blocks.OAK_LOG,Blocks.OAK_LEAVES,4);
        f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.NETHERITE_AXE));
        f.v.setPos(Vec3.atBottomCenterOf(f.p.west().above()));
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(()->check(f.l.isEmptyBlock(root),"waiting for first cut"))
            .thenExecute(()->br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 13000))
            .thenIdle(55).thenExecute(()->{
                check(f.l.getBlockState(root.above()).is(Blocks.OAK_LOG)&&f.s.industry.contains("lumberjack_tree"),"night discarded the pending cut");
                br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 1000);
                f.l.setWeatherParameters(0,400,true,true);
                f.l.setRainLevel(1);
                f.l.setThunderLevel(1);
            }).thenIdle(55).thenExecute(()->{
                check(f.l.getBlockState(root.above()).is(Blocks.OAK_LOG)&&f.s.industry.contains("lumberjack_tree"),"storm discarded the pending cut");
                f.l.setWeatherParameters(400,0,false,false);
                f.l.setRainLevel(0);
                f.l.setThunderLevel(0);
            }).thenWaitUntil(()->{
                check(f.l.isEmptyBlock(root.above(3))&&count(f,Items.OAK_LOG)==4,"waiting for remaining trunk and drops");
                f.v.setNoAi(true);
            }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=2450,environment="residenciasaldeoes:batch/spruce_resume_two_by_two")
    public static void lumberjack_finishes_two_by_two_spruce_after_an_external_cut_and_broken_axe(GameTestHelper h){
        var f=fixture(h,Profession.LUMBERJACK,28,post->{});
        buildWalkableFloor(f,ResidenceData.get(f.l).owner(f.v.getUUID()).pos);
        var root=f.p.east(2).above();
        var logs=new ArrayList<BlockPos>();
        for(int x=0;x<2;x++)for(int z=0;z<2;z++){
            var base=root.offset(x,0,z);
            f.l.setBlockAndUpdate(base.below(),Blocks.DIRT.defaultBlockState());
            for(int y=0;y<5;y++){
                var log=base.above(y);
                f.l.setBlockAndUpdate(log,Blocks.SPRUCE_LOG.defaultBlockState());
                logs.add(log);
            }
        }
        for(var leaf:BlockPos.betweenClosed(root.offset(-1,3,-1),root.offset(2,5,2)))
            if(f.l.isEmptyBlock(leaf))f.l.setBlockAndUpdate(leaf,Blocks.SPRUCE_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE,1));
        var outside=root.west(2).above(4);
        f.l.setBlockAndUpdate(outside,Blocks.SPRUCE_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT,true));
        var axe=new ItemStack(Items.NETHERITE_AXE);
        axe.setDamageValue(axe.getMaxDamage()-1);
        f.s.setItem(EmploymentData.TOOL,axe);
        f.v.setPos(Vec3.atBottomCenterOf(f.p.north().above()));
        f.v.setNoAi(false);
        var removed=root.east().south().above(4);
        h.startSequence().thenWaitUntil(()->check(f.s.getItem(EmploymentData.TOOL).isEmpty()
            &&logs.stream().filter(f.l::isEmptyBlock).count()==1,"waiting for the first physical cut and tool break"))
            .thenExecute(()->{
                check(f.s.industry.contains("lumberjack_tree"),"Broken axe invalidated the spruce task");
                f.l.destroyBlock(removed,false);
                f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.NETHERITE_AXE));
            }).thenWaitUntil(()->check(logs.stream().allMatch(f.l::isEmptyBlock),"waiting for all spruce columns"))
            .thenExecute(()->{
                check(f.s.industry.getLongOr("lumberjack_cut_count", 0L)==19,"The tree was abandoned or the external cut was counted");
                check(f.l.getBlockState(outside).is(Blocks.SPRUCE_LEAVES),"Player foliage was removed");
                f.v.setNoAi(true);
            }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=7600,environment="residenciasaldeoes:batch/spruce_vanilla_mega_resume")
    public static void lumberjack_resumes_the_same_generated_mega_spruce_after_a_storm(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,BlockPos.ZERO);
        area.include(h.absolutePos(new BlockPos(-4,0,-4)),h.absolutePos(new BlockPos(24,0,24)));
        area.whenReady(h,()->exerciseGeneratedSpruceAfterStorm(h,area));
    }

    private static void exerciseGeneratedSpruceAfterStorm(GameTestHelper h,IsolatedGameTestArea area){
        var f=fixture(h,Profession.LUMBERJACK,44,post->{});
        var root=f.p.east(3).above();
        var home=ResidenceData.get(f.l).owner(f.v.getUUID()).pos;
        for(var floor:BlockPos.betweenClosed(f.p.offset(-12,0,-12),f.p.offset(12,0,12)))
            if(!floor.equals(f.p)&&!floor.equals(home))f.l.setBlockAndUpdate(floor,Blocks.DIRT.defaultBlockState());
        var spruce=f.l.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.CONFIGURED_FEATURE).getOrThrow(net.minecraft.data.worldgen.features.TreeFeatures.MEGA_SPRUCE).value();
        check(spruce.place(f.l,f.l.getChunkSource().getGenerator(),net.minecraft.util.RandomSource.create(17),root),
            "Vanilla mega spruce did not generate");
        var logs=new ArrayList<BlockPos>();
        for(var block:BlockPos.betweenClosed(root.offset(-6,0,-6),root.offset(6,32,6)))
            if(f.l.getBlockState(block).is(Blocks.SPRUCE_LOG))logs.add(block.immutable());
        check(logs.stream().filter(block->block.getY()==root.getY()).count()==4
            &&logs.stream().anyMatch(block->block.getY()>f.p.getY()+7),"Fixture lacks 2×2 roots or an upper trunk");
        f.v.setPos(Vec3.atBottomCenterOf(root.north(2)));
        f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.NETHERITE_AXE));
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(()->check(f.s.industry.getLongOr("lumberjack_cut_count", 0L)==1,"waiting for the first real cut"))
            .thenExecute(()->{
                br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 13000);
                f.l.setWeatherParameters(0,1200,true,true);
                f.l.setRainLevel(1);
                f.l.setThunderLevel(1);
            }).thenIdle(45).thenExecute(()->{
                check(f.s.industry.getLongOr("lumberjack_cut_count", 0L)==1&&f.s.industry.contains("lumberjack_tree"),
                    "The interruption discarded or advanced the saved tree");
                br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 1000);
                f.l.setWeatherParameters(12000,0,false,false);
                f.l.setRainLevel(0);
                f.l.setThunderLevel(0);
            }).thenWaitUntil(()->check(logs.stream().allMatch(f.l::isEmptyBlock),"waiting for the remaining spruce logs"))
            .thenWaitUntil(()->check(count(f,Items.SPRUCE_LOG)==logs.size(),"waiting for physical pickup of every log"))
            .thenExecute(()->{
                check(f.s.industry.getLongOr("lumberjack_cut_count", 0L)==logs.size(),"The resumed task lost or duplicated a cut");
                f.v.setNoAi(true);
                area.release();
            }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1100,environment="residenciasaldeoes:batch/lumberjack_plant_buffer")
    public static void lumberjack_replants_and_deposits_before_cutting_the_next_natural_tree(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(15360,0,-9216));
        area.whenReady(h,()->{
            var f=fixture(h,Profession.LUMBERJACK,32,area.offset,post->{});
            buildWalkableFloor(f,ResidenceData.get(f.l).owner(f.v.getUUID()).pos);
            var root=lumberTree(f,f.p.east(2).above(),Blocks.BIRCH_LOG,Blocks.BIRCH_LEAVES,4);
            var next=lumberTree(f,f.p.west(5).above(),Blocks.OAK_LOG,Blocks.OAK_LEAVES,4);
            var box=f.p.south(4).above();
            f.l.setBlockAndUpdate(box,Blocks.BARREL.defaultBlockState());
            var barrel=(BarrelBlockEntity)f.l.getBlockEntity(box);
            var identity=UUID.randomUUID();
            br.com.kraftcity.persistence.KraftBlockMetadata.get(barrel).store("KraftCityDiscardIdentity", net.minecraft.core.UUIDUtil.CODEC, identity);
            f.s.industry.putLong("discard_binding_pos",box.asLong());
            f.s.industry.store("discard_binding_id", net.minecraft.core.UUIDUtil.CODEC,identity);
            f.v.setPos(Vec3.atBottomCenterOf(root.south()));
            f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.NETHERITE_AXE));
            f.s.setItem(EmploymentData.INPUT_A,new ItemStack(Items.BIRCH_SAPLING));
            f.v.setNoAi(false);
            h.startSequence().thenWaitUntil(()->{
                if (!f.l.getBlockState(root).is(Blocks.BIRCH_SAPLING)){
                    check(barrel.isEmpty(),"The lumberjack deposited before planting");
                    check(f.l.getBlockState(next).is(Blocks.OAK_LOG),"The second tree was felled before replanting");
                    check(false,"Waiting for the original birch root to be replanted");
                }
                check(f.s.industry.getLongOr("lumberjack_cut_count", 0L)==4,"The second tree was started before replanting");
            }).thenWaitUntil(()->{
                check(f.l.getBlockState(next).is(Blocks.OAK_LOG),"The lumberjack cut the second tree before depositing");
                check(barrel.countItem(Items.BIRCH_LOG)==4,"Waiting for four physically collected logs in the bound barrel");
            }).thenWaitUntil(()->{
                check(f.s.industry.getLongOr("lumberjack_cut_count", 0L)>4,"Waiting for the second cut");
                check(barrel.countItem(Items.BIRCH_LOG)==4&&count(f,Items.BIRCH_LOG)==0,"Logs lost or duplicated");
                f.v.setNoAi(true);
                area.release();
            }).thenSucceed();
        });
    }

    // The outbound detour precedes four 100-tick cuts, pickup, and replanting.
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1100,environment="residenciasaldeoes:batch/lumberjack_plant_buffer")
    public static void lumberjack_walks_out_of_a_home_overlapping_its_work_area(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(15104,0,-8704));
        area.whenReady(h,()->{
            var f=fixture(h,Profession.LUMBERJACK,32,area.offset,post->{});
            var home=ResidenceData.get(f.l).owner(f.v.getUUID());
            for(var floor:BlockPos.betweenClosed(f.p.offset(-13,0,-13),f.p.offset(5,0,5)))
                if(!floor.equals(home.pos)&&!floor.equals(f.p))
                    f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
            var exit=f.p.offset(-11,1,-6);
            for(var wall:BlockPos.betweenClosed(f.p.offset(-11,1,-11),f.p.offset(-3,1,-3))){
                if(wall.equals(exit))continue;
                if(wall.getX()==f.p.getX()-11||wall.getX()==f.p.getX()-3
                        ||wall.getZ()==f.p.getZ()-11||wall.getZ()==f.p.getZ()-3){
                    f.l.setBlockAndUpdate(wall,Blocks.OAK_PLANKS.defaultBlockState());
                    f.l.setBlockAndUpdate(wall.above(),Blocks.OAK_PLANKS.defaultBlockState());
                }
            }
            var root=lumberTree(f,f.p.east(2).above(),Blocks.BIRCH_LOG,Blocks.BIRCH_LEAVES,4);
            f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.NETHERITE_AXE));
            f.s.setItem(EmploymentData.INPUT_A,new ItemStack(Items.BIRCH_SAPLING));
            var start=f.p.offset(-5,1,-5);
            f.v.setPos(Vec3.atBottomCenterOf(start));
            var work=IndustrialWork.area(f.l,f.s);
            check(home.contains(start)&&work.contains(f.v.position())&&!home.contains(f.p.above()),"The home must overlap the work area without containing the post");
            f.v.setNoAi(false);
            h.startSequence().thenWaitUntil(()->{
                check(f.v.getX()<f.p.getX()-9,"The worker did not walk outside the work area to reach the exit: "+f.v.position());
                check(f.s.industry.getLongOr("lumberjack_cut_count", 0L)==0,"The worker cut a tree from the residence");
            }).thenWaitUntil(()->{
                check(f.l.getBlockState(root).is(Blocks.BIRCH_SAPLING)&&count(f,Items.BIRCH_LOG)==4,
                    "The worker did not return, cut, collect and replant: "+f.v.position());
            }).thenExecute(()->{f.v.setNoAi(true);area.release();}).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=400,environment="residenciasaldeoes:batch/butcher_idle_discard")
    public static void idle_butcher_returns_after_a_full_barrel_has_room_and_keeps_food(GameTestHelper h){
        var f=fixture(h,Profession.BUTCHER,32,post->{});
        buildWalkableFloor(f,ResidenceData.get(f.l).owner(f.v.getUUID()).pos);
        var box=f.p.south(4).above();
        f.l.setBlockAndUpdate(box,Blocks.BARREL.defaultBlockState());
        var barrel=(BarrelBlockEntity)f.l.getBlockEntity(box);
        var identity=UUID.randomUUID();
        br.com.kraftcity.persistence.KraftBlockMetadata.get(barrel).store("KraftCityDiscardIdentity", net.minecraft.core.UUIDUtil.CODEC, identity);
        f.s.industry.putLong("discard_binding_pos",box.asLong());
        f.s.industry.store("discard_binding_id", net.minecraft.core.UUIDUtil.CODEC,identity);
        for(int slot=0;slot<barrel.getContainerSize();slot++)barrel.setItem(slot,new ItemStack(Items.COBBLESTONE,64));
        f.s.setItem(0,new ItemStack(Items.BEEF,4));
        f.s.setItem(1,new ItemStack(Items.LEATHER,3));
        f.s.setItem(EmploymentData.INPUT_A,new ItemStack(Items.WHEAT_SEEDS,5));
        f.s.setItem(EmploymentData.INPUT_B,new ItemStack(Items.WHEAT,5));
        f.s.setItem(EmploymentData.EQUIPMENT,new ItemStack(Items.CARROT,5));
        f.v.setPos(Vec3.atBottomCenterOf(f.p.east().above()));
        f.v.setNoAi(false);
        h.startSequence().thenIdle(55).thenExecute(()->{
            check(count(f,Items.BEEF)==4&&count(f,Items.LEATHER)==3,"Full barrel lost slaughter drops");
            barrel.setItem(0,ItemStack.EMPTY);
            barrel.setItem(1,ItemStack.EMPTY);
        }).thenWaitUntil(()->{
            check(barrel.countItem(Items.BEEF)==4&&barrel.countItem(Items.LEATHER)==3,"Waiting for the daytime deposit");
            check(count(f,Items.BEEF)==0&&count(f,Items.LEATHER)==0,"The items were duplicated");
            check(f.s.getItem(EmploymentData.INPUT_A).getCount()==5&&f.s.getItem(EmploymentData.INPUT_B).getCount()==5
                &&f.s.getItem(EmploymentData.EQUIPMENT).getCount()==5,"Breeding inputs were deposited");
            f.v.setNoAi(true);
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=380,environment="residenciasaldeoes:batch/lumberjack_bound_barrel")
    public static void lumberjack_walks_only_to_its_manually_bound_barrel(GameTestHelper h){
        var f=fixture(h,Profession.LUMBERJACK,32,post->{});
        buildWalkableFloor(f,ResidenceData.get(f.l).owner(f.v.getUUID()).pos);
        var start=Vec3.atBottomCenterOf(f.p.north().above());
        var unbound=f.p.west(2).above();
        var endpoint=f.p.east(5).above();
        f.l.setBlockAndUpdate(unbound,Blocks.BARREL.defaultBlockState());
        f.l.setBlockAndUpdate(endpoint,Blocks.BARREL.defaultBlockState());
        var other=(BarrelBlockEntity)f.l.getBlockEntity(unbound);
        var barrel=(BarrelBlockEntity)f.l.getBlockEntity(endpoint);
        f.s.setItem(0,new ItemStack(Items.OAK_LOG,8));
        f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.IRON_AXE));
        f.v.setPos(start);
        f.v.setNoAi(false);
        var deliveryPosition = new Vec3[1];
        var tracking = new boolean[1];
        var listener = br.com.kraftcity.test.ForgeFixtures.observe(WorkActionEvent.class, event -> {
            if (tracking[0] && event.station == f.s && event.worker == f.v && event.position.equals(endpoint)
                    && event.action.equals("deposit")) deliveryPosition[0] = event.worker.position();
        });
        h.runAtTickTime(380, () -> net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(listener));
        h.startSequence().thenIdle(70).thenExecute(()->{
            check(other.isEmpty()&&barrel.isEmpty()&&count(f,Items.OAK_LOG)==8,"unlinked barrel got material");
            var identity=UUID.randomUUID();
            br.com.kraftcity.persistence.KraftBlockMetadata.get(barrel).store("KraftCityDiscardIdentity", net.minecraft.core.UUIDUtil.CODEC, identity);
            f.s.industry.putLong("discard_binding_pos",endpoint.asLong());
            f.s.industry.store("discard_binding_id", net.minecraft.core.UUIDUtil.CODEC,identity);
        }).thenIdle(65).thenExecute(()->{
            check(barrel.isEmpty()&&count(f,Items.OAK_LOG)==8,"partial stock was delivered before the end of the shift");
            tracking[0] = true;
            br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 12000);
        }).thenWaitUntil(()->{
            check(barrel.getItem(0).is(Items.OAK_LOG)&&barrel.getItem(0).getCount()==8,"waiting for the bound barrel delivery");
            var at = deliveryPosition[0];
            check(at != null, "The linked barrel received items outside the worker's deposit action");
            var offset = at.subtract(Vec3.atBottomCenterOf(endpoint));
            check(offset.horizontalDistanceSqr() <= 1.65 * 1.65 && Math.abs(offset.y) <= .85,
                "Remote barrel delivery from " + at + " to " + endpoint);
            check(other.isEmpty()&&count(f,Items.OAK_LOG)==0&&f.s.getItem(27).is(Items.IRON_AXE),"incorrect delivery or tool lost");
            f.v.setNoAi(true);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(listener);
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=180,environment="residenciasaldeoes:batch/shared_pickup_farmer")
    public static void farmer_collects_wheat(GameTestHelper h){
        professionalGroundPickup(h,Profession.FARMER,Items.WHEAT);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=180,environment="residenciasaldeoes:batch/shared_pickup_apiary")
    public static void beekeeper_collects_honeycomb(GameTestHelper h){
        professionalGroundPickup(h,Profession.BEEKEEPER,Items.HONEYCOMB);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=220,environment="residenciasaldeoes:batch/shared_pickup_fisherman")
    public static void fisherman_collects_cod(GameTestHelper h){
        professionalGroundPickup(h,Profession.FISHERMAN,Items.COD);
    }

    private static void professionalGroundPickup(GameTestHelper h,Profession profession,Item type){
        var f=fixture(h,profession,32,post->{});
        buildWalkableFloor(f,ResidenceData.get(f.l).owner(f.v.getUUID()).pos);
        var start=Vec3.atBottomCenterOf(f.p.west().above());
        var target=Vec3.atBottomCenterOf(f.p.east(2).above());
        f.v.setPos(start);
        f.v.setNoAi(false);
        var item=new net.minecraft.world.entity.item.ItemEntity(f.l,target.x,target.y,target.z,new ItemStack(type,3));
        item.setDeltaMovement(Vec3.ZERO);
        f.l.addFreshEntity(item);
        h.runAfterDelay(2,()->check(item.isAlive()&&count(f,type)==0,"remote pickup"));
        h.succeedWhen(()->{
            check(count(f,type)==3,"waiting for relevant item pickup");
            check(!item.isAlive()&&f.v.distanceToSqr(target)<2.25,"worker did not approach the relevant item");
            f.v.setNoAi(true);
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=480,environment="residenciasaldeoes:batch/collector_butcher_overlap")
    public static void nested_butcher_and_collector_use_own_areas_and_respect_the_lower_pen_floor(GameTestHelper h) {
        var isolated=new IsolatedGameTestArea(h,new BlockPos(-4096,0,-8192));
        isolated.whenReady(h,()->exerciseButcherCollectorOverlap(h,isolated));
    }

    private static void exerciseButcherCollectorOverlap(GameTestHelper h,IsolatedGameTestArea isolated) {
        var f=fixture(h,Profession.BUTCHER,34,isolated.offset,post->{});
        var level=f.l;
        var post=f.p.east(6);
        for(var floor:BlockPos.betweenClosed(f.p.offset(-5,0,-5),post.offset(5,0,5)))
            if(!floor.equals(f.p))level.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(post,WorkModule.INDUSTRIAL.get().defaultBlockState());
        var collectorPost=((WorkBlockEntity)level.getBlockEntity(post)).station();
        var collector=net.minecraft.world.entity.EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        collector.setAge(0);
        collector.setNoAi(true);
        collector.setPos(Vec3.atBottomCenterOf(post.west().above()));
        check(level.addFreshEntity(collector),"Collector spawn");
        var home=ResidenceData.get(level).owner(f.v.getUUID());
        check("ok".equals(ResidenceData.get(level).link(level,home.pos,collector)),"Collector home");
        var employer=WorkerActor.get(level,new GameProfile(UUID.randomUUID(),"ButcherOverlap"));
        employer.setPos(collector.position());
        collectorPost.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,EmploymentConfig.cost(Profession.Sector.INDUSTRIAL)));
        check("ok".equals(Employment.hire(employer,collectorPost,collector.getUUID(),Profession.COLLECTOR)),"Collector hire");
        var own=IndustrialWork.area(level,f.s);
        var large=IndustrialWork.area(level,collectorPost);
        check(large.contains(own.getCenter())&&large.minX<own.minX&&large.maxX>own.maxX
            &&large.minZ<own.minZ&&large.maxZ>own.maxZ,"Butcher must be nested in collector area");
        var low=f.p.east(2).south();
        level.setBlockAndUpdate(low.below(),Blocks.STONE.defaultBlockState());
        level.removeBlock(low,false);
        f.s.industry.putInt("butcher_fence_y",low.getY());
        var beef=loose(f,low,Items.BEEF);
        var feathers=loose(f,f.p.east(2).above(),Items.FEATHER);
        var leather=loose(f,f.p.east(2).north().above(),Items.LEATHER);
        var free=loose(f,f.p.east(3).above(),Items.AMETHYST_SHARD);
        var outside=loose(f,post.south().above(),Items.BEEF);
        br.com.kraftcity.persistence.ItemMetadata.update(outside.getItem(), data -> data.putBoolean("overlap_outside", true));
        var owned=animal(f,net.minecraft.world.entity.EntityType.COW,false);
        owned.setNoAi(true);
        owned.setPersistenceRequired();
        var collectorBox=bindOverlapBarrel(level,collectorPost,post.south(2).above());
        bindOverlapBarrel(level,f.s,f.p.west(2).south(2).above());
        collector.setNoAi(false);
        h.startSequence().thenWaitUntil(()->{
            check(!free.isAlive()&&!outside.isAlive(),"Collector did not collect the unreserved item and the outside beef");
            check(beef.isAlive()&&feathers.isAlive()&&leather.isAlive(),"Collector stole a drop in the active pen");
            int outsideBeef=java.util.stream.Stream.of(collectorBox,collectorPost)
                .flatMap(container->java.util.stream.IntStream.range(0,container.getContainerSize()).mapToObj(container::getItem))
                .filter(stack->stack.is(Items.BEEF)&&br.com.kraftcity.persistence.ItemMetadata.hasData(stack)&&br.com.kraftcity.persistence.ItemMetadata.copyOrEmpty(stack).getBooleanOr("overlap_outside", false))
                .mapToInt(ItemStack::getCount).sum();
            check(outsideBeef==1,"Collector outside beef count: "+outsideBeef);
        }).thenExecute(()->{
            f.v.setPos(Vec3.atBottomCenterOf(f.p.east(4).above()));
            f.v.getBrain().setMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET,
                new net.minecraft.world.entity.ai.memory.WalkTarget(post.east(8).above(),.8F,0));
            f.v.setNoAi(false);
        }).thenWaitUntil(()->check(own.contains(f.v.position()),"Butcher did not return to its own area"))
            .thenWaitUntil(()->check(count(f,Items.BEEF)==1&&count(f,Items.FEATHER)==1&&count(f,Items.LEATHER)==1,
                "Butcher did not recover its reserved drops, including meat at the lower floor"))
            .thenExecuteFor(100,()->{
                check(own.inflate(.45,0,.45).expandTowards(0,-1,0).contains(f.v.position())&&!WorkplaceVisits.leaving(f.v),
                    "Foreign perimeter became the butcher's idle target at "+f.v.position()+" toward "+f.v.getNavigation().getTargetPos());
                check(owned.isAlive(),"Overlap changed animal management");
            }).thenExecute(()->{
                f.v.setNoAi(true);
                collector.setNoAi(true);
                isolated.release();
            }).thenSucceed();
    }

    private static BarrelBlockEntity bindOverlapBarrel(ServerLevel level,EmploymentData.Station station,BlockPos pos){
        level.setBlockAndUpdate(pos,Blocks.BARREL.defaultBlockState());
        var barrel=(BarrelBlockEntity)level.getBlockEntity(pos);
        UUID identity=UUID.randomUUID();
        br.com.kraftcity.persistence.KraftBlockMetadata.get(barrel).store("KraftCityDiscardIdentity", net.minecraft.core.UUIDUtil.CODEC, identity);
        station.industry.putLong("discard_binding_pos",pos.asLong());
        station.industry.store("discard_binding_id", net.minecraft.core.UUIDUtil.CODEC,identity);
        return barrel;
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=540,environment="residenciasaldeoes:batch/collector_apiary_overlap")
    public static void collector_yields_hives_to_an_active_apiary(GameTestHelper h) {
        var f = fixture(h, Profession.BEEKEEPER, 36, post -> {});
        var pos = f.p.east(5);
        for (var floor : BlockPos.betweenClosed(f.p.offset(-3, 0, -3), f.p.offset(9, 0, 3)))
            if (!floor.equals(f.p)) f.l.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        f.l.setBlockAndUpdate(pos, WorkModule.INDUSTRIAL.get().defaultBlockState());
        var station = ((WorkBlockEntity) f.l.getBlockEntity(pos)).station();
        var collector = net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        collector.setAge(0);
        collector.setNoAi(true);
        collector.setPos(Vec3.atBottomCenterOf(pos.east().above()));
        f.l.addFreshEntity(collector);
        var home = ResidenceData.get(f.l).owner(f.v.getUUID());
        check(ResidenceData.get(f.l).link(f.l, home.pos, collector).equals("ok"), "collector residence");
        var employer = WorkerActor.get(f.l, new GameProfile(UUID.randomUUID(), "CollectorTest"));
        employer.setPos(collector.position());
        station.setItem(EmploymentData.PAYMENT, new ItemStack(Items.EMERALD, EmploymentConfig.cost(Profession.Sector.INDUSTRIAL)));
        check(Employment.hire(employer, station, collector.getUUID(), Profession.COLLECTOR).equals("ok"), "collector hiring");
        check(IndustrialRules.size(f.l, station) == 25 && !IndustrialRules.selectSize(f.l, station, 55), "level one area");
        var overlap = f.p.east(2).above();
        var reserved = loose(f, overlap, Items.BEEHIVE);
        var free = loose(f, pos.east(3).above(), Items.BEEHIVE);
        collector.setNoAi(false);
        h.startSequence().thenWaitUntil(() -> {
            check(!free.isAlive() && station.countItem(Items.BEEHIVE)==1, "waiting for collector-exclusive hive");
            check(reserved.isAlive(), "collector took the apiary's hive");
        }).thenExecute(() -> {
            f.v.setPos(Vec3.atBottomCenterOf(f.p.west().above()));
            f.v.setNoAi(false);
        }).thenWaitUntil(() -> {
            check(!reserved.isAlive() && count(f,Items.BEEHIVE)==1, "waiting for the beekeeper to collect the hive");
            check(station.countItem(Items.BEEHIVE)==1, "collector duplicated or took the apiary hive");
            var progress=WorkforceData.get(f.l);
            progress.setProgress(collector.getUUID(),Profession.COLLECTOR.id(),3,50);
            check(IndustrialRules.selectSize(f.l,station,75),"Enlarge the collector area around the entire apiary");
            var own=IndustrialWork.area(f.l,f.s);
            var other=IndustrialWork.area(f.l,station);
            check(other.minX<own.minX&&other.maxX>own.maxX&&other.minZ<own.minZ&&other.maxZ>own.maxZ,
                "Apiary must be nested horizontally inside collector limits");
            f.v.getNavigation().stop();
            f.v.getBrain().setMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET,
                new net.minecraft.world.entity.ai.memory.WalkTarget(pos.east(6).above(),.8F,0));
        }).thenExecuteFor(165,()->{
            var bounds=IndustrialWork.area(f.l,f.s).expandTowards(0,-1,0);
            check(bounds.contains(f.v.position().add(0,.125,0))&&!WorkplaceVisits.leaving(f.v),
                "The collector displaced the active beekeeper from its own apiary");
        }).thenExecute(()->{
            collector.setNoAi(true);
            f.v.setNoAi(true);
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=540,environment="residenciasaldeoes:batch/collector_overlap")
    public static void collector_respects_crop_priority_only_inside_the_active_farm(GameTestHelper h) {
        var f = fixture(h, Profession.FARMER, 36, post -> {});
        var pos = f.p.east(5);
        for (var floor : BlockPos.betweenClosed(f.p.offset(-3, 0, -3), f.p.offset(9, 0, 3)))
            if (!floor.equals(f.p)) f.l.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        f.l.setBlockAndUpdate(pos, WorkModule.INDUSTRIAL.get().defaultBlockState());
        var station = ((WorkBlockEntity) f.l.getBlockEntity(pos)).station();
        var collector = net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        collector.setAge(0);
        collector.setNoAi(true);
        collector.setPos(Vec3.atBottomCenterOf(pos.east().above()));
        f.l.addFreshEntity(collector);
        var home = ResidenceData.get(f.l).owner(f.v.getUUID());
        check(ResidenceData.get(f.l).link(f.l, home.pos, collector).equals("ok"), "collector residence");
        var employer = WorkerActor.get(f.l, new GameProfile(UUID.randomUUID(), "CollectorTest"));
        employer.setPos(collector.position());
        station.setItem(EmploymentData.PAYMENT, new ItemStack(Items.EMERALD, EmploymentConfig.cost(Profession.Sector.INDUSTRIAL)));
        check(Employment.hire(employer, station, collector.getUUID(), Profession.COLLECTOR).equals("ok"), "collector hiring");
        check(IndustrialRules.size(f.l, station) == 25 && !IndustrialRules.selectSize(f.l, station, 55), "level one area");
        var overlap = f.p.east(2).above();
        var reserved = loose(f, overlap, Items.CARROT);
        var leather = loose(f, overlap.south(), Items.LEATHER);
        var fish = loose(f, overlap.north(), Items.COD);
        var free = loose(f, pos.east(3).above(), Items.CARROT);
        var destination = pos.west(5).south(2).above();
        f.l.setBlockAndUpdate(destination, Blocks.BARREL.defaultBlockState());
        var barrel = (BarrelBlockEntity) f.l.getBlockEntity(destination);
        for (int slot = 0; slot < barrel.getContainerSize(); slot++) barrel.setItem(slot, new ItemStack(Items.STONE, 64));
        UUID identity = UUID.randomUUID();
        br.com.kraftcity.persistence.KraftBlockMetadata.get(barrel).store("KraftCityDiscardIdentity", net.minecraft.core.UUIDUtil.CODEC, identity);
        station.industry.putLong("discard_binding_pos", destination.asLong());
        station.industry.store("discard_binding_id", net.minecraft.core.UUIDUtil.CODEC, identity);
        collector.setNoAi(false);
        h.startSequence().thenWaitUntil(() -> {
            check(!leather.isAlive() && !fish.isAlive() && !free.isAlive(), "waiting for physical collector: " + collector.position());
            check(reserved.isAlive() && station.countItem(Items.CARROT) == 1, "collector took reserved crop");
            check(station.countItem(Items.LEATHER) == 1 && station.countItem(Items.COD) == 1, "wrong pickup conservation");
        }).thenIdle(45).thenExecute(() -> {
            check(station.countItem(Items.LEATHER) == 1 && station.countItem(Items.COD) == 1
                    && station.countItem(Items.CARROT) == 1 && barrel.countItem(Items.STONE) == 27 * 64,
                    "collector lost stock or touched the full barrel");
            check(reserved.isAlive(), "active farmer lost the crop reservation");
            Employment.release(f.l, f.v.getUUID());
            check(f.s.worker == null && !FarmerLogistics.blocksVanillaPickup(f.v, reserved),
                    "vacant farm left a ghost reservation");
        }).thenWaitUntil(() -> {
            check(!reserved.isAlive() && station.countItem(Items.CARROT) == 2,
                    "waiting for the collector to pick up the crop released by the farm");
        }).thenExecute(() -> {
            check(barrel.countItem(Items.STONE) == 27 * 64, "collector changed the full barrel");
            barrel.clearContent();
        }).thenWaitUntil(() -> {
            check(barrel.countItem(Items.LEATHER) == 1 && barrel.countItem(Items.COD) == 1
                    && barrel.countItem(Items.CARROT) == 2, "waiting for bound delivery");
            check(station.countItem(Items.LEATHER) == 0 && station.countItem(Items.COD) == 0
                    && station.countItem(Items.CARROT) == 0, "collector duplicated stock during delivery");
            collector.setNoAi(true);
        }).thenSucceed();
    }

    private static net.minecraft.world.entity.item.ItemEntity loose(F f, BlockPos pos, Item type) {
        var point = Vec3.atBottomCenterOf(pos);
        var item = new net.minecraft.world.entity.item.ItemEntity(f.l, point.x, point.y, point.z, new ItemStack(type));
        item.setDeltaMovement(Vec3.ZERO);
        f.l.addFreshEntity(item);
        return item;
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=790,environment="residenciasaldeoes:batch/lumberjack_completed_canopy")
    public static void lumberjack_finishes_canopy_before_pickup_and_starts_a_hundred_tick_cooldown(GameTestHelper h) {
        var f = fixture(h, Profession.LUMBERJACK, 18, post -> {});
        buildWalkableFloor(f, ResidenceData.get(f.l).owner(f.v.getUUID()).pos);
        var root = lumberTree(f, f.p.east(2).above(), Blocks.OAK_LOG, Blocks.OAK_LEAVES, 4);
        var neighbor = lumberTree(f, root.east(3), Blocks.BIRCH_LOG, Blocks.BIRCH_LEAVES, 4);
        var crown = root.above(3).west(3);
        f.l.setBlockAndUpdate(crown.east(), Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 2));
        f.l.setBlockAndUpdate(crown, Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 3));
        var protectedLeaf = root.above(3).south(2);
        f.l.setBlockAndUpdate(protectedLeaf, Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
        f.s.setItem(EmploymentData.TOOL, new ItemStack(Items.NETHERITE_AXE));
        f.v.setPos(Vec3.atBottomCenterOf(f.p.east().above()));
        f.v.setNoAi(false);
        // The two crowns touch through the shared canopy corridor.
        f.l.setBlockAndUpdate(root.above(3).east(2), Blocks.BIRCH_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1));
        h.startSequence().thenWaitUntil(() -> check(f.l.isEmptyBlock(root), "waiting for first log"))
            .thenExecute(() -> check(count(f, Items.OAK_LOG) == 0, "wood collected before tree finished"))
            .thenWaitUntil(() -> check(f.l.isEmptyBlock(root.above(3)), "waiting for last log"))
            .thenExecute(() -> {
                check(f.l.isEmptyBlock(crown), "unsupported canopy remained after last trunk");
                check(f.l.getBlockState(neighbor.above(4)).is(Blocks.BIRCH_LEAVES)
                        && f.l.getBlockState(protectedLeaf).is(Blocks.OAK_LEAVES), "neighbor or persistent foliage removed");
                long remaining = f.s.industry.getLongOr("lumberjack_next_tree", 0L) - f.l.getGameTime();
                check(remaining >= 99 && remaining <= 100, "cooldown did not start at tree completion: " + remaining);
            }).thenIdle(98).thenExecute(() ->
                check(!f.s.industry.contains("lumberjack_tree"), "second tree started during cooldown"))
                .thenWaitUntil(() -> check(f.s.industry.contains("lumberjack_tree"), "waiting for second tree after cooldown"))
                .thenExecute(() -> f.v.setNoAi(true)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=520,environment="residenciasaldeoes:batch/collector_return_to_work")
    public static void collector_walks_from_shelter_back_to_work_during_ordinary_rain(GameTestHelper h){
        var f=fixture(h,Profession.COLLECTOR,36,post->{});
        var home=ResidenceData.get(f.l).owner(f.v.getUUID()).pos;
        buildWalkableFloor(f,home);
        var shelter=home.north(3).above();
        var cell=f.p.east(2).above();
        var drop=loose(f,cell,Items.LEATHER);
        f.v.setPos(Vec3.atBottomCenterOf(shelter));
        f.v.setNoAi(false);
        f.l.setWeatherParameters(0,10000,true,true);
        f.l.setRainLevel(1);
        f.l.setThunderLevel(1);
        h.startSequence().thenIdle(30).thenExecute(()->{
            check(drop.isAlive()&&count(f,Items.LEATHER)==0,"collector worked in thunder");
            f.l.setWeatherParameters(0,10000,true,false);
            f.l.setThunderLevel(0);
        }).thenWaitUntil(()->{
            check(count(f,Items.LEATHER)==1&&!drop.isAlive(),"waiting for a physical return and collection");
            check(f.v.distanceToSqr(Vec3.atBottomCenterOf(shelter))>16&&f.l.isRaining(),"did not resume outside shelter in ordinary rain");
            f.v.setNoAi(true);
            f.l.setWeatherParameters(10000,0,false,false);
            f.l.setRainLevel(0);
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=520,environment="residenciasaldeoes:batch/resident_rainy_commute_door")
    public static void worker_crosses_closed_residential_door_and_resumes_work_after_storm(GameTestHelper h){
        var f=fixture(h,Profession.COLLECTOR,36,post->{});
        var home=ResidenceData.get(f.l).owner(f.v.getUUID()).pos;
        buildWalkableFloor(f,home);
        ForgeFixtures.useRainBiome(f.l,home.offset(-5,-4,-5),home.offset(5,8,5));
        ForgeFixtures.useRainBiome(f.l,f.p.offset(-4,-4,-4),f.p.offset(4,8,4));
        var door=home.east(2).above();
        for(var wall:BlockPos.betweenClosed(home.offset(-2,1,-2),home.offset(2,3,2))){
            if(Math.abs(wall.getX()-home.getX())!=2&&Math.abs(wall.getZ()-home.getZ())!=2)continue;
            if(wall.equals(door)||wall.equals(door.above()))continue;
            f.l.setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState());
        }
        var lower=Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING,Direction.EAST);
        f.l.setBlock(door,lower,2);
        f.l.setBlockAndUpdate(door.above(),lower.setValue(DoorBlock.HALF,
                net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        var item=loose(f,f.p.east(2).above(),Items.LEATHER);
        f.v.setPos(Vec3.atBottomCenterOf(home.east().above()));
        f.v.setNoAi(false);
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 23000);
        f.l.setWeatherParameters(0,10000,true,true);
        f.l.setRainLevel(1);
        f.l.setThunderLevel(1);
        h.startSequence().thenIdle(20).thenExecute(()->{
            check(item.isAlive()&&!f.l.getBlockState(door).getValue(DoorBlock.OPEN),
                    "Worker left the shelter through its door during a thunderstorm");
            f.l.setWeatherParameters(0,10000,true,false);
            f.l.setThunderLevel(0);
        }).thenWaitUntil(()->check(!item.isAlive()&&count(f,Items.LEATHER)==1,
                "Worker did not cross the rainy doorway and resume collection: "+f.v.position()))
        .thenWaitUntil(()->check(!f.l.getBlockState(door).getValue(DoorBlock.OPEN),
                "Door stayed open after the commute"))
        .thenExecute(()->{
            check(f.l.isRaining()&&f.v.getBlockX()>door.getX(),"Worker did not cross the door in ordinary rain");
            f.v.setNoAi(true);
            f.l.setWeatherParameters(10000,0,false,false);
            f.l.setRainLevel(0);
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=250,environment="residenciasaldeoes:batch/collector_reconcile_employment")
    public static void collector_recovers_missing_professional_record_from_bound_block(GameTestHelper h){
        var f=fixture(h,Profession.COLLECTOR,36,post->{});
        buildWalkableFloor(f,ResidenceData.get(f.l).owner(f.v.getUUID()).pos);
        var id=f.v.getUUID();
        var workforce=WorkforceData.get(f.l);
        workforce.setProgress(id,Profession.COLLECTOR.id(),3,47);
        workforce.remove(id);
        f.s.setItem(0,new ItemStack(Items.FEATHER,4));
        f.v.setPos(Vec3.atBottomCenterOf(f.p.west(3).above()));
        var drop=loose(f,f.p.east(3).above(),Items.LEATHER);
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(()->{
            check(workforce.worker(id).flatMap(record->record.workstation())
                .filter(post->post.position().equals(f.p)&&post.type().equals(Profession.COLLECTOR.id())).isPresent(),
                "waiting for reconciliation from the loaded station");
            check(workforce.progress(id,Profession.COLLECTOR.id()).level()==3
                &&workforce.progress(id,Profession.COLLECTOR.id()).xp()>=47,"repair lost progression");
            check(f.s.countItem(Items.FEATHER)==4,"repair lost storage");
        }).thenWaitUntil(()->check(!drop.isAlive()&&count(f,Items.LEATHER)==1,"waiting for physical pickup"))
          .thenExecute(()->{
              Employment.release(f.l,id);
              Employment.reconcile(f.l,f.s);
              check(EmploymentData.get(f.l).assigned(id)==null
                  &&workforce.worker(id).flatMap(record->record.workstation()).isEmpty(),"dismissal was undone");
              f.v.setNoAi(true);
          }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=520,environment="residenciasaldeoes:batch/collector_return_at_dawn")
    public static void collector_walks_from_residence_to_work_at_dawn(GameTestHelper h){
        var f=fixture(h,Profession.COLLECTOR,36,post->{});
        var home=ResidenceData.get(f.l).owner(f.v.getUUID()).pos;
        buildWalkableFloor(f,home);
        var start=Vec3.atBottomCenterOf(home.north(3).above());
        var drop=loose(f,f.p.east(2).above(),Items.LEATHER);
        f.v.setPos(start);
        f.v.setNoAi(false);
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 13000);
        h.startSequence().thenIdle(30).thenExecute(()->{
            check(drop.isAlive()&&count(f,Items.LEATHER)==0,"collector worked at night");
            br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 24000);
        }).thenWaitUntil(()->{
            check(count(f,Items.LEATHER)==1&&!drop.isAlive(),"waiting for collection after dawn");
            check(f.v.distanceToSqr(start)>16,"collector did not walk out of the residence");
            f.v.setNoAi(true);
        }).thenSucceed();
    }


    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/exact_professional_skins",maxTicks=100)
    public static void professional_outfits_use_exact_names_and_respect_saved_manual_selection(GameTestHelper h) throws Exception {
        var f=fixture(h,Profession.LUMBERJACK);
        var data=ResidenceData.get(f.l);
        UUID id=f.v.getUUID();
        var gallery=java.nio.file.Files.createTempDirectory("kraftcity-professional-outfits-");
        var method=br.com.kraftcity.industry.ProfessionAppearance.class.getDeclaredMethod("update",
            ServerLevel.class,EmploymentData.Station.class,Villager.class,java.nio.file.Path.class);
        method.setAccessible(true);
        var image=new java.awt.image.BufferedImage(64,64,java.awt.image.BufferedImage.TYPE_INT_ARGB);
        try {
            for(var profession:Profession.values()){
                f.s.profession=profession;
                var names=profession==Profession.SOLDIER
                    ? Arrays.stream(br.com.kraftcity.military.MilitaryRole.values()).map(role->"A-"+role.label).toList()
                    : java.util.List.of("A-"+profession.label);
                for(var name:names){
                    if(profession==Profession.SOLDIER){
                        var role=Arrays.stream(br.com.kraftcity.military.MilitaryRole.values())
                            .filter(candidate->name.equals("A-"+candidate.label)).findFirst().orElseThrow();
                        br.com.kraftcity.military.MilitaryRole.assign(f.s,role);
                    }
                    image.setRGB(3,4,0xff303030|profession.ordinal());
                    var sink=new java.io.ByteArrayOutputStream();
                    javax.imageio.ImageIO.write(image,"png",sink);
                    var filename=java.text.Normalizer.normalize(name,java.text.Normalizer.Form.NFD)+".png";
                    java.nio.file.Files.write(gallery.resolve(filename),sink.toByteArray());
                    method.invoke(null,f.l,f.s,f.v,gallery);
                    check(data.skinOrigin(id)==ResidenceData.SkinOrigin.AUTOMATIC&&data.residentSkin(id).key().equals(name),
                        "Professional outfit was unavailable for "+name);
                    check(Arrays.equals(data.residentSkin(id).png(),sink.toByteArray()),"Wrong PNG for "+name);
                }
            }
            var automatic=ResidenceData.load(data.save(new CompoundTag())).residentSkin(id);
            check(automatic!=null&&automatic.key().equals("A-Aquarista"),"Save lost the automatic outfit");
            data.setResidentSkinMode(id,"A-Aquarista",br.com.residenciasaldeoes.data.SkinApplicationMode.PARTIAL);
            f.s.profession=Profession.SOLDIER;
            method.invoke(null,f.l,f.s,f.v,gallery);
            var restored=ResidenceData.load(data.save(new CompoundTag()));
            check(restored.skinOrigin(id)==ResidenceData.SkinOrigin.MANUAL
                &&restored.residentSkin(id).key().equals("A-Aquarista")
                &&restored.residentSkin(id).mode()==br.com.residenciasaldeoes.data.SkinApplicationMode.PARTIAL,
                "Profession change replaced the manually customized work outfit");
            f.s.profession=Profession.LUMBERJACK;
            h.succeed();
        } finally {
            try(var paths=java.nio.file.Files.walk(gallery)){
                for(var path:paths.sorted(java.util.Comparator.reverseOrder()).toList())java.nio.file.Files.deleteIfExists(path);
            }
        }
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/professional_skin_refresh",maxTicks=80)
    public static void gallery_refresh_replaces_and_removes_only_automatic_outfits(GameTestHelper h) throws Exception {
        var f=fixture(h,Profession.LUMBERJACK);
        var data=ResidenceData.get(f.l);
        var id=f.v.getUUID();
        data.setResidentModel(id,br.com.residenciasaldeoes.data.ResidentModelType.STEVE);
        data.setResidentOpacity(id,37);
        var gallery=java.nio.file.Files.createTempDirectory("kraftcity-auto-skins-");
        var update=br.com.kraftcity.industry.ProfessionAppearance.class.getDeclaredMethod("update",
            ServerLevel.class,EmploymentData.Station.class,Villager.class,java.nio.file.Path.class,long.class);
        update.setAccessible(true);
        var image=new java.awt.image.BufferedImage(64,64,java.awt.image.BufferedImage.TYPE_INT_ARGB);
        var bytes=new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(image,"png",bytes);
        byte[] original=bytes.toByteArray();
        image.setRGB(2,4,0xff086522);
        bytes.reset();
        javax.imageio.ImageIO.write(image,"png",bytes);
        byte[] replacement=bytes.toByteArray();
        var file=gallery.resolve("A-Lenhador.png");
        long refresh=java.util.concurrent.TimeUnit.SECONDS.toNanos(16);
        try{
            data.setAutomaticSkin(id,"professional_lumberjack",original);
            update.invoke(null,f.l,f.s,f.v,gallery,0L);
            check(data.residentSkin(id)==null,"An old bundled automatic outfit survived without a file");
            java.nio.file.Files.write(file,original);
            update.invoke(null,f.l,f.s,f.v,gallery,refresh);
            check(Arrays.equals(data.residentSkin(id).png(),original),"A newly added profession PNG did not load");
            java.nio.file.Files.write(file,replacement);
            update.invoke(null,f.l,f.s,f.v,gallery,refresh+1L);
            check(Arrays.equals(data.residentSkin(id).png(),original),"Gallery reread the PNG before its scheduled refresh");
            update.invoke(null,f.l,f.s,f.v,gallery,2*refresh);
            check(Arrays.equals(data.residentSkin(id).png(),replacement),"A replacement PNG was not picked up");
            java.nio.file.Files.write(file,new byte[]{1,2,3,4});
            update.invoke(null,f.l,f.s,f.v,gallery,3*refresh);
            check(data.residentSkin(id)==null,"An invalid PNG kept the old automatic outfit");
            java.nio.file.Files.write(file,original);
            update.invoke(null,f.l,f.s,f.v,gallery,4*refresh);
            java.nio.file.Files.delete(file);
            update.invoke(null,f.l,f.s,f.v,gallery,5*refresh);
            check(data.residentSkin(id)==null,"A removed PNG left an automatic outfit active");
            java.nio.file.Files.write(file,original);
            data.setResidentSkin(id,"A-Lenhador",replacement,br.com.residenciasaldeoes.data.SkinApplicationMode.PARTIAL);
            update.invoke(null,f.l,f.s,f.v,gallery,6*refresh);
            var restored=ResidenceData.load(data.save(new CompoundTag()));
            check(Arrays.equals(restored.residentSkin(id).png(),replacement)
                &&restored.skinOrigin(id)==ResidenceData.SkinOrigin.MANUAL,
                "The automatic refresh replaced a manual skin with the same name");
            check(restored.residentOpacity(id)==37&&restored.residentModel(id)==br.com.residenciasaldeoes.data.ResidentModelType.STEVE,
                "The refresh changed the resident's model or opacity");
        }finally{
            java.nio.file.Files.deleteIfExists(file);
            java.nio.file.Files.deleteIfExists(gallery);
        }
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=230, environment="residenciasaldeoes:batch/parity_butcher_gate")
    public static void parity_two_butcher_cows_cannot_cross_the_workers_open_gate(GameTestHelper h) {
        var f = fixture(h, Profession.BUTCHER, 32, post -> {});
        check(IndustrialRules.selectSize(f.l, f.s, 7), "Could not set the pen size");
        var gate = f.p.south(3).above();
        for (var floor : BlockPos.betweenClosed(f.p.offset(-4, 0, -4), f.p.offset(4, 0, 6))) {
            if (!floor.equals(f.p)) f.l.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
            int dx = Math.abs(floor.getX()-f.p.getX()), dz = Math.abs(floor.getZ()-f.p.getZ());
            if (Math.max(dx, dz) == 3 && !floor.above().equals(gate))
                f.l.setBlockAndUpdate(floor.above(), Blocks.OAK_FENCE.defaultBlockState());
        }
        f.l.setBlockAndUpdate(gate, Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING, Direction.SOUTH));
        var first = penAnimal(f, net.minecraft.world.entity.EntityType.COW, gate.north().below());
        var second = penAnimal(f, net.minecraft.world.entity.EntityType.COW, gate.north(2).below());
        first.setNoAi(true);
        second.setNoAi(true);
        f.v.setPos(Vec3.atBottomCenterOf(gate.south()));
        f.v.setNoAi(false);
        var sequence = h.startSequence();
        for (var cow : List.of(first, second, first)) {
            sequence.thenExecute(() -> {
                f.v.setPos(Vec3.atBottomCenterOf(gate.south()));
                check(WorkerGates.openFenceGate(f.l, f.v, gate), "Worker could not open the crossing");
                cow.setPos(Vec3.atBottomCenterOf(gate.north()));
            }).thenExecuteFor(6, () -> {
                check(f.l.getBlockState(gate).getValue(FenceGateBlock.OPEN), "Crossing closed before the cow reached it");
                cow.move(net.minecraft.world.entity.MoverType.SELF, new Vec3(0, 0, .23));
                check(cow.getZ() < gate.getZ() + .5, "Cow escaped through the worker's open gate");
            }).thenExecute(() -> {
                cow.setPos(Vec3.atBottomCenterOf(gate.north(2)));
                f.v.setPos(Vec3.atBottomCenterOf(gate.south(2)));
                f.v.setNoAi(true);
            }).thenWaitUntil(() -> check(!f.l.getBlockState(gate).getValue(FenceGateBlock.OPEN),
                    "Worker lease did not close the crossing"))
              .thenExecute(() -> f.v.setNoAi(false));
        }
        sequence.thenExecute(() -> {
            check(first.isAlive() && second.isAlive(), "Crossing displaced or hurt a breeder");
            first.discard();
            second.discard();
            f.v.discard();
        }).thenSucceed();
    }
}
