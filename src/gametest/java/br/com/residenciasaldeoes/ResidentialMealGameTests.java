package br.com.residenciasaldeoes;

import net.minecraft.core.registries.BuiltInRegistries;

import br.com.kraftcity.compat.WorkerActor;
import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.WorkBlockEntity;
import br.com.kraftcity.employment.WorkModule;
import br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity;
import br.com.residenciasaldeoes.block.SharedPlateBlock;
import br.com.residenciasaldeoes.block.IronPlateBlock;
import br.com.residenciasaldeoes.block.IronPlateBlock.Food;
import br.com.residenciasaldeoes.data.ResidenceData;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import br.com.kraftcity.test.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.Vec3;

public final class ResidentialMealGameTests {
    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/residential_food_rules", maxTicks=40)
    public static void plates_and_vanilla_cake_share_seven_actual_portions(GameTestHelper h) {
        var level = h.getLevel();
        var food = h.absolutePos(new BlockPos(3, 3, 3));
        level.setBlockAndUpdate(food.below(), Blocks.STONE.defaultBlockState());
        for (var block : new Block[]{ResidenciasDosAldeoes.BREAD_PLATE.get(), ResidenciasDosAldeoes.ROAST_PLATE.get(), Blocks.CAKE}) {
            level.setBlockAndUpdate(food, block.defaultBlockState());
            if (block instanceof SharedPlateBlock) {
                var whole = Block.getDrops(level.getBlockState(food), level, food, null, null, net.minecraft.world.item.ItemStack.EMPTY);
                check(whole.size() == 1 && whole.get(0).is(block.asItem()), "whole plate loot");
            }
            for (int bite = 0; bite < 7; bite++) {
                var state = level.getBlockState(food);
                check(state.is(block), "food disappeared before seven servings");
                check(ResidentialMeals.takePortion(level, food, state), "a real serving could not be consumed");
                if (block instanceof SharedPlateBlock && bite < 6) {
                    check(level.getBlockState(food).getValue(SharedPlateBlock.BITES) == bite + 1, "incorrect visual bite state");
                    check(Block.getDrops(level.getBlockState(food), level, food, null, null, net.minecraft.world.item.ItemStack.EMPTY).isEmpty(),
                            "breaking a partly eaten plate would give a fresh one");
                }
            }
            check(level.isEmptyBlock(food) && !ResidentialMeals.takePortion(level, food, level.getBlockState(food)), "eighth serving available");
        }
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/residential_food_rules", maxTicks=40)
    public static void hunger_migrates_and_starvation_only_floors_its_own_damage(GameTestHelper h) {
        var level = h.getLevel();
        var home = home(h);
        var data = ResidenceData.get(level);
        var resident = resident(h, home, 0);
        resident.setNoAi(true);
        var id = resident.getUUID();
        check(data.residentHunger(id) == 16, "legacy resident did not start fed");
        resident.getPersistentData().putInt("kraftcity_resident_hunger_progress", 17996);
        resident.tickCount = 20;
        ResidentHunger.tick(level, resident);
        check(data.residentHunger(id) == 16, "legacy fraction triggered an early loss");
        ResidentHunger.tick(level, resident);
        check(data.residentHunger(id) == 15, "elapsed simulation did not debit hunger");
        ResidentHunger.feed(data, resident, 3);
        check(data.residentHunger(id) == 16, "feeding did not clamp at 16");
        data.setResidentHunger(id, 1);
        var oldSave = data.save(new CompoundTag());
        oldSave.remove("resident_hunger_scale");
        for (var raw : oldSave.getListOrEmpty("resident_hunger")) {
            var entry = (CompoundTag)raw;
            if (entry.read("resident", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(id)) entry.putInt("value", 10);
        }
        check(ResidenceData.load(oldSave).residentHunger(id) == 8, "legacy half hunger did not migrate proportionally");
        var restored = ResidenceData.load(data.save(new CompoundTag()));
        check(restored.residentHunger(id) == 1 && ResidentHunger.critical(level, resident), "hunger failed to survive save data");
        data.unlink(level, id);
        check(data.link(level, home, resident).equals("ok") && data.residentHunger(id) == 1, "relinking reset hunger");
        resident.setHealth(1.25F);
        resident.tickCount = 200;
        ResidentHunger.tick(level, resident);
        check(resident.getHealth() == 1 && resident.isAlive(), "starving did not stop at half a heart");
        resident.invulnerableTime=0;
        resident.hurtServer((net.minecraft.server.level.ServerLevel) resident.level(), net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().overworld().damageSources().fall(), 3);
        check(!resident.isAlive(), "starvation protection blocked unrelated lethal damage");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/residential_food_delivery", maxTicks=680)
    public static void resident_replenishes_player_plate_from_two_bakers_and_shares(GameTestHelper h) {
        var level = h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
        level.setWeatherParameters(10000, 0, false, false);
        var home = home(h);
        var data = ResidenceData.get(level);
        var first = resident(h, home, 0);
        var second = resident(h, home, 1);
        second.setNoAi(true);
        second.setPos(Vec3.atBottomCenterOf(home.west().north().above()));
        var lowestBlocked = home.west(2).north(2).above();
        var lowerInvalid = home.west(2).north().above();
        var valid = home.west(2).above();
        var higher = home.east(2).above(3);
        for (var serving : new BlockPos[]{lowestBlocked, valid, higher}) {
            level.setBlockAndUpdate(serving.below(), Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP));
        }
        level.setBlockAndUpdate(lowerInvalid.below(), Blocks.STONE_SLAB.defaultBlockState());
        level.setBlockAndUpdate(lowestBlocked, Blocks.POTTED_POPPY.defaultBlockState());
        var closer = supplier(level, home.east(8), Profession.BAKER, new ItemStack(Items.BREAD, 6));
        var farther = supplier(level, home.east(12), Profession.BAKER, new ItemStack(Items.BREAD, 4));
        level.setBlockAndUpdate(valid, ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
        check(IronPlateBlock.add(level, valid, Food.BREAD, 2) == 2, "fixture manual partial plate");
        closer.setItem(0, new ItemStack(Items.BREAD, 3));
        check(!closer.isEmpty() && !farther.isEmpty(), "fixture supplier has no bread");
        h.startSequence().thenWaitUntil(() -> {
            check(data.owner(first.getUUID()).mealCourier != null, "no dawn courier");
            check(data.owner(first.getUUID()).mealCourier.equals(first.getUUID()), "residence order was ignored");
            check(closer.getItem(0).getCount() == 3 && farther.getItem(0).getCount() == 4, "food transferred before travel");
        }).thenWaitUntil(() -> {
            check(level.getBlockState(valid).getValue(IronPlateBlock.PORTIONS) == 7, "plate not delivered to lowest valid slab; table="+valid+" first="+first.position()
                    +" home="+data.owner(first.getUUID()).mealTables+" residents="+first.getPersistentData()+" "+second.getPersistentData()
                    +" stock="+closer.countItem(Items.BREAD)+"/"+farther.countItem(Items.BREAD));
            check(closer.isEmpty() && farther.getItem(0).getCount() == 2, "courier failed to top up by exactly five bread");
            check(level.getBlockState(lowestBlocked).is(Blocks.POTTED_POPPY) && level.isEmptyBlock(higher) && level.isEmptyBlock(lowerInvalid),
                    "the worker selected an occupied, unsupported, or higher table");
            farther.setItem(0, ItemStack.EMPTY);
            second.setNoAi(false);
            data.setResidentHunger(first.getUUID(), 8);
            data.setResidentHunger(second.getUUID(), 8);
        }).thenWaitUntil(() -> {
            check(data.residentHunger(first.getUUID()) + data.residentHunger(second.getUUID()) == 30,
                    "residents did not share seven two-point bites");
            check(level.getBlockState(valid).is(ResidenciasDosAldeoes.IRON_PLATE.get())
                    && IronPlateBlock.food(level.getBlockState(valid)) == Food.EMPTY, "last bite removed the reusable plate");
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_five_tables",maxTicks=145)
    public static void five_tables_keep_their_order_when_one_is_blocked_and_reopened(GameTestHelper h){
        var level=h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
        level.setWeatherParameters(10000,0,false,false);
        var home=home(h);
        var data=ResidenceData.get(level);
        var resident=resident(h,home,0);
        var tables=new BlockPos[]{home.offset(-2,1,-2),home.offset(-2,1,2),home.offset(1,1,-2),
                home.offset(-2,2,-1),home.offset(2,3,1)};
        var slab=Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE,SlabType.TOP);
        for(int index=tables.length-1;index>=0;index--){
            level.setBlockAndUpdate(tables[index].below(),slab);
            level.setBlockAndUpdate(tables[index],ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
        }
        h.startSequence().thenWaitUntil(()->{
            var plan=data.owner(resident.getUUID()).mealTables;
            for(int index=0;index<tables.length;index++)
                check(plan.getIntOr(Long.toString(tables[index].asLong()), 0)==index%3+1,"meal order at table "+index
                        +" target="+tables[index]+" plan="+plan+" resident="+resident.position());
        }).thenExecute(()->level.setBlockAndUpdate(tables[1].above(),Blocks.STONE.defaultBlockState()))
                .thenIdle(65).thenExecute(()->{
                    var loaded=ResidenceData.load(data.save(new CompoundTag()));
                    var plan=loaded.owner(resident.getUUID()).mealTables;
                    for(int index=0;index<tables.length;index++)
                        check(plan.getIntOr(Long.toString(tables[index].asLong()), 0)==index%3+1,"lost meal assignment "+index);
                }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/residential_roast_delivery", maxTicks=560)
    public static void roast_plate_accepts_five_mixed_meats_and_provides_seven_bites(GameTestHelper h) {
        regionalDelivery(h, Profession.GRILL_COOK, Food.ROAST,
                new ItemStack(Items.COOKED_BEEF, 2), new ItemStack(Items.COOKED_CHICKEN, 2),
                new ItemStack(Items.COOKED_PORKCHOP, 1));
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/residential_cake_delivery", maxTicks=560)
    public static void confectioner_supplies_full_cake_to_an_iron_plate(GameTestHelper h) {
        var area = new br.com.kraftcity.test.IsolatedGameTestArea(h, new BlockPos(65536,0,28672));
        var origin = h.absolutePos(new BlockPos(7,2,7)).offset(area.offset);
        area.include(origin.east(14).south(4));
        area.whenReady(h, () -> {
            var level = h.getLevel();
            br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
            level.setWeatherParameters(10000,0,false,false);
            var home = home(h,origin);
            var diner = resident(h,home,0);
            var data = ResidenceData.get(level);
            var plate = home.west(2).above();
            var dishes = List.of(plate,plate.north(),plate.north(2));
            for (var dish : dishes) {
                level.setBlockAndUpdate(dish.below(), Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP));
                level.setBlockAndUpdate(dish, ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
            }
            var chest = supplier(level, home.east(12), Profession.CONFECTIONER, new ItemStack(Items.CAKE));
            chest.setItem(9,new ItemStack(Items.BEEF,4));
            h.startSequence().thenWaitUntil(() -> {
                var state = level.getBlockState(plate);
                check(IronPlateBlock.food(state) == Food.CAKE && IronPlateBlock.bites(state) == 7,
                        "One cake did not fill the intended plate after delivery");
                check(chest.getItem(0).isEmpty() && chest.getItem(9).is(Items.BEEF) && chest.getItem(9).getCount() == 4,
                        "Cake delivery did not conserve stock");
                check(dishes.subList(1,3).stream().allMatch(dish -> IronPlateBlock.bites(level.getBlockState(dish)) == 0),
                        "One cake stocked more than one plate");
            }).thenExecute(() -> data.setResidentHunger(diner.getUUID(),8)).thenWaitUntil(() -> {
                check(data.residentHunger(diner.getUUID()) == 16 && IronPlateBlock.bites(level.getBlockState(plate)) == 5,
                        "Diner did not use exactly two cake bites");
            }).thenExecute(() -> {
                diner.discard();
                area.release();
            }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_batch_bread",maxTicks=900)
    public static void one_bread_trip_fills_five_empty_plates(GameTestHelper h){
        fivePlatesOneTrip(h,Profession.BAKER,Items.BREAD,Food.BREAD);
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_batch_roast",maxTicks=900)
    public static void one_roast_trip_fills_five_empty_plates(GameTestHelper h){
        fivePlatesOneTrip(h,Profession.GRILL_COOK,Items.COOKED_BEEF,Food.ROAST);
    }

    private static void fivePlatesOneTrip(GameTestHelper h,Profession profession,net.minecraft.world.item.Item item,Food food){
        var level=h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
        level.setWeatherParameters(10000,0,false,false);
        var home=home(h);
        var courier=resident(h,home,0);
        var plates=new ArrayList<BlockPos>();
        for(int z=-2;z<=2;z++){
            var table=home.offset(-2,1,z);
            level.setBlockAndUpdate(table,ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
            plates.add(table);
        }
        var chest=supplier(level,home.east(12),profession,new ItemStack(item,40));
        h.startSequence().thenWaitUntil(()->{
            check(courier.getUUID().equals(ResidenceData.get(level).owner(courier.getUUID()).mealCourier),"wrong courier");
        }).thenWaitUntil(()->{
            check(plates.stream().anyMatch(pos->IronPlateBlock.food(level.getBlockState(pos))==food),"no plate stocked");
            check(chest.countItem(item)==40-plates.size()*food.itemsPerPlate(),"first visit did not collect exactly the demand of five plates");
        }).thenWaitUntil(()->{
            check(plates.stream().allMatch(pos->IronPlateBlock.food(level.getBlockState(pos))==food
                &&level.getBlockState(pos).getValue(IronPlateBlock.PORTIONS)==7),"five plates not filled with "+food);
            check(chest.countItem(item)==40-plates.size()*food.itemsPerPlate(),"courier removed surplus food");
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_cake_fallback",maxTicks=1700)
    public static void five_empty_plates_accept_cakes_from_multiple_professional_chests(GameTestHelper h){
        var level=h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
        level.setWeatherParameters(10000,0,false,false);
        var home=home(h);
        var courier=resident(h,home,0);
        var plateType=ResidenciasDosAldeoes.IRON_PLATE.get();
        var plates=new ArrayList<BlockPos>();
        for(int z=-2;z<=2;z++){
            var pos=home.offset(-2,1,z);
            level.setBlockAndUpdate(pos,plateType.defaultBlockState());
            plates.add(pos);
        }
        var partial=home.east(2).north(2).above();
        level.setBlockAndUpdate(partial,plateType.defaultBlockState());
        IronPlateBlock.add(level,partial,Food.ROAST,2);
        var empty=supplier(level,home.east(8),Profession.BAKER);
        var locked=supplier(level,home.east(20),Profession.BAKER,new ItemStack(Items.BREAD,7));
        br.com.kraftcity.test.ForgeFixtures.requireContainerKey(locked, "KraftCity GameTest key");
        var collector=supplier(level,home.east(12),Profession.COLLECTOR,new ItemStack(Items.CAKE),new ItemStack(Items.CAKE));
        var cake=new ItemStack[8];
        java.util.Arrays.setAll(cake,index->new ItemStack(Items.CAKE));
        var confectioner=supplier(level,home.east(16),Profession.CONFECTIONER,cake);
        h.startSequence().thenWaitUntil(()->{
            check(ResidenceData.get(level).owner(courier.getUUID()).mealCourier!=null,"courier did not start");
            check(collector.countItem(Items.CAKE)==2&&confectioner.countItem(Items.CAKE)==8,"cake removed remotely");
        }).thenWaitUntil(()->{
            check(plates.stream().allMatch(pos->IronPlateBlock.food(level.getBlockState(pos))==Food.CAKE
                    &&level.getBlockState(pos).getValue(IronPlateBlock.PORTIONS)==7),"not all empty plates received a cake");
            check(empty.isEmpty()&&collector.isEmpty()&&confectioner.countItem(Items.CAKE)==5,"incorrect cake balance or first eligible supplier skipped");
            check(locked.countItem(Items.BREAD)==7,"courier removed bread from a locked supplier");
            check(IronPlateBlock.food(level.getBlockState(partial))==Food.ROAST
                    &&level.getBlockState(partial).getValue(IronPlateBlock.PORTIONS)==2,"partly filled plate was overwritten");
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_food_priority",maxTicks=1250)
    public static void empty_plates_take_bread_then_roast_then_cake_from_another_profession(GameTestHelper h){
        var level=h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
        level.setWeatherParameters(10000,0,false,false);
        var home=home(h);
        resident(h,home,0);
        var plates=List.of(home.west(2).north().above(),home.west(2).above(),home.west(2).south().above());
        for(var pos:plates)level.setBlockAndUpdate(pos,ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
        var baker=supplier(level,home.east(12),Profession.BAKER,new ItemStack(Items.BREAD,5));
        var grill=supplier(level,home.east(10),Profession.GRILL_COOK,new ItemStack(Items.COOKED_BEEF,3));
        var other=supplier(level,home.east(8),Profession.FARMER,new ItemStack(Items.CAKE));
        h.startSequence().thenWaitUntil(()->{
            check(IronPlateBlock.food(level.getBlockState(plates.get(0)))==Food.BREAD,"bread was not served first");
            check(baker.isEmpty()&&grill.countItem(Items.COOKED_BEEF)==3&&other.countItem(Items.CAKE)==1,"lower priority withdrawn before bread served");
        }).thenWaitUntil(()->{
            check(IronPlateBlock.food(level.getBlockState(plates.get(1)))==Food.ROAST,"roast was not served second");
            check(grill.isEmpty()&&other.countItem(Items.CAKE)==1,"cake withdrawn before roast served");
        }).thenWaitUntil(()->check(IronPlateBlock.food(level.getBlockState(plates.get(2)))==Food.CAKE&&other.isEmpty(),
                "cake at another profession was not served last")).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_varied_abundant",maxTicks=2400)
    public static void plentiful_bread_does_not_crowd_out_roast_and_cake(GameTestHelper h) {
        verifyBalancedPlates(h, 7, 25, 25, 3, 3, 2, 2, false);
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_varied_pair",maxTicks=1900)
    public static void two_categories_share_five_residential_plates(GameTestHelper h) {
        verifyBalancedPlates(h, 5, 25, 25, 0, 3, 2, 0, false);
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_varied_partial",maxTicks=2100)
    public static void residential_distribution_keeps_the_partial_plate_and_uses_available_stock(GameTestHelper h) {
        verifyBalancedPlates(h, 5, 1, 25, 1, 1, 3, 1, true);
    }

    private static void verifyBalancedPlates(GameTestHelper h, int plateCount, int breadStock, int meatStock, int cakeStock,
                                             int breadPlates, int roastPlates, int cakePlates, boolean partial) {
        var level = h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
        level.setWeatherParameters(10000, 0, false, false);
        var home = home(h);
        resident(h, home, 0);
        var spots = List.of(home.west(2).north(2), home.west(2).north(), home.west(2), home.west(2).south(),
                home.west(2).south(2), home.east(2).north(2), home.east(2).south(2));
        var plates = spots.subList(0, plateCount).stream().map(BlockPos::above).toList();
        for (var pos : plates) level.setBlockAndUpdate(pos, ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
        if (partial) IronPlateBlock.add(level, plates.getFirst(), Food.BREAD, 2);
        var bread = supplier(level, home.east(9), Profession.BAKER, new ItemStack(Items.BREAD, breadStock));
        var roast = supplier(level, home.east(12), Profession.GRILL_COOK, new ItemStack(Items.COOKED_BEEF, meatStock));
        var cakes = new ItemStack[cakeStock];
        java.util.Arrays.setAll(cakes, index -> new ItemStack(Items.CAKE));
        var cake = supplier(level, home.east(15), Profession.CONFECTIONER, cakes);
        h.startSequence().thenWaitUntil(() -> {
            var categories = plates.stream().map(pos -> IronPlateBlock.food(level.getBlockState(pos))).toList();
            check(java.util.Collections.frequency(categories, Food.BREAD) == breadPlates
                    && java.util.Collections.frequency(categories, Food.ROAST) == roastPlates
                    && java.util.Collections.frequency(categories, Food.CAKE) == cakePlates, "Unexpected plate distribution " + categories);
            check(bread.countItem(Items.BREAD) == (partial ? 0 : breadStock - breadPlates * Food.BREAD.itemsPerPlate())
                    && roast.countItem(Items.COOKED_BEEF) == meatStock - roastPlates * Food.ROAST.itemsPerPlate()
                    && cake.countItem(Items.CAKE) == cakeStock - cakePlates, "Incorrect commercial stock after delivery");
            if (partial) check(level.getBlockState(plates.getFirst()).getValue(IronPlateBlock.PORTIONS) == 3,
                    "Partial bread was overwritten or more servings were invented");
        }).thenSucceed();
    }

    private static void regionalDelivery(GameTestHelper h, Profession profession, Food food, ItemStack... ingredients) {
        var level = h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
        level.setWeatherParameters(10000, 0, false, false);
        var home = home(h);
        var data = ResidenceData.get(level);
        var resident = resident(h, home, 0);
        var table = home.west(2).above();
        level.setBlockAndUpdate(table.below(), Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP));
        int priorTables=profession==Profession.GRILL_COOK?1:2;
        var supports=new BlockPos[]{table.north(2),table.north()};
        for(int index=0;index<priorTables;index++)
            level.setBlockAndUpdate(supports[index].below(),Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE,SlabType.TOP));
        level.setBlockAndUpdate(table, ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
        for (int index=0;index<priorTables;index++)
            level.setBlockAndUpdate(supports[index], ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
        var chest = supplier(level, home.east(12), profession, ingredients);
        chest.setItem(9, new ItemStack(Items.BEEF, 4));
        h.startSequence().thenWaitUntil(() -> {
            check(IronPlateBlock.food(level.getBlockState(table)) == food
                    && level.getBlockState(table).getValue(IronPlateBlock.PORTIONS) == 7, "correct food was not delivered; home="+data.owner(resident.getUUID()).mealTables+" courier="+resident.position()+" "+resident.getPersistentData());
            check(chest.getItem(9).getCount() == 4 && chest.getItem(9).is(Items.BEEF), "raw meat depleted");
            for (int slot = 0; slot < ingredients.length; slot++) {
                check(chest.getItem(slot).isEmpty(), "valid ingredient remained at the supplier");
            }
            data.setResidentHunger(resident.getUUID(), 8);
        }).thenWaitUntil(() -> {
            int remaining = level.getBlockState(table).getValue(IronPlateBlock.PORTIONS);
            check(data.residentHunger(resident.getUUID()) == 16
                    && remaining == 7 - ((8 + food.residentNutrition() - 1) / food.residentNutrition()), "wrong hunger recovery or portions");
        })
                .thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/stump_support",maxTicks=45)
    public static void all_nine_stumps_have_half_height_and_a_real_composite_support(GameTestHelper h){
        var level=h.getLevel();
        var pos=h.absolutePos(new BlockPos(4,4,4));
        var player=br.com.kraftcity.test.ForgeFixtures.survivalPlayer(level,new GameProfile(UUID.randomUUID(),"StumpBuilder"));
        player.setPos(pos.getX()+1.5,pos.getY()+.5,pos.getZ()+.5);
        var crafting=new net.minecraft.world.inventory.TransientCraftingContainer(player.inventoryMenu,2,2);
        for(var wood:java.util.List.of("oak","spruce","birch","jungle","acacia","dark_oak","mangrove","crimson","warped")){
            var stump=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.fromNamespaceAndPath("residenciasaldeoes",wood+"_stump"));
            var slab=net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.fromNamespaceAndPath("minecraft",wood+"_slab"));
            String logSuffix=wood.equals("crimson")||wood.equals("warped")?"_stem":"_log";
            var log=net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.fromNamespaceAndPath("minecraft",wood+logSuffix));
            var planks=net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.fromNamespaceAndPath("minecraft",wood+"_planks"));
            var recipes=level.getServer().getRecipeManager();
            var recipeType=net.minecraft.world.item.crafting.RecipeType.CRAFTING;
            crafting.setItem(0,new ItemStack(log));
            crafting.setItem(1,ItemStack.EMPTY);
            var normal=recipes.getRecipeFor(recipeType,crafting.asCraftInput(),level).orElseThrow().value().assemble(crafting.asCraftInput(), level.registryAccess());
            check(normal.is(planks)&&normal.getCount()==4,"stump conflicts with plank recipe "+wood);
            crafting.setItem(1,new ItemStack(log));
            var decoration=recipes.getRecipeFor(recipeType,crafting.asCraftInput(),level).orElseThrow().value().assemble(crafting.asCraftInput(), level.registryAccess());
            check(decoration.is(stump.asItem())&&decoration.getCount()==4,"stump crafting "+wood);
            level.setBlockAndUpdate(pos,stump.defaultBlockState());
            var state=level.getBlockState(pos);
            var postShape=state.getCollisionShape(level,pos);
            check(postShape.bounds().getXsize()==.25&&postShape.bounds().getZsize()==.25
                    &&postShape.bounds().getYsize()==.5,"invalid stump post geometry "+wood);
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(slab));
            var top=new net.minecraft.world.phys.BlockHitResult(Vec3.atBottomCenterOf(pos).add(0,.5,0),net.minecraft.core.Direction.UP,pos,false);
            check(br.com.kraftcity.test.ForgeFixtures.useBlock(state, level, pos, player, net.minecraft.world.InteractionHand.MAIN_HAND, top).consumesAction(),"slab attachment failed: "+wood);
            var table=level.getBlockState(pos);
            check(br.com.residenciasaldeoes.block.StumpBlock.isTable(table)
                    &&table.getCollisionShape(level,pos).bounds().getYsize()==1&&level.isEmptyBlock(pos.above()),"overlapping table "+wood);
            check(player.getMainHandItem().isEmpty(),"slab wasn't consumed");
            var plate=br.com.residenciasaldeoes.ResidenciasDosAldeoes.IRON_PLATE.get();
            check(plate.defaultBlockState().canSurvive(level,pos.above()),"table doesn't support the iron plate");
            var corner=new net.minecraft.world.phys.AABB(.02,.02,.02,.20,.48,.20).move(pos);
            check(table.getCollisionShape(level,pos).toAabbs().stream().noneMatch(box->box.move(pos).intersects(corner)),
                    "table fills the empty space beside the post");
            var drops=Block.getDrops(table,level,pos,null, null, net.minecraft.world.item.ItemStack.EMPTY);
            check(drops.stream().filter(stack->stack.is(slab)).mapToInt(ItemStack::getCount).sum()==1
                    &&drops.stream().filter(stack->stack.is(stump.asItem())).mapToInt(ItemStack::getCount).sum()==1,"stump or slab lost");
        }
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/stump_mixed_woods",maxTicks=45)
    public static void oak_stump_supports_and_returns_a_spruce_top(GameTestHelper h){
        var level=h.getLevel();
        var pos=h.absolutePos(new BlockPos(4,4,4));
        var player=br.com.kraftcity.test.ForgeFixtures.survivalPlayer(level,new GameProfile(UUID.randomUUID(),"MixedStump"));
        player.setPos(pos.getX()+1.5,pos.getY()+.5,pos.getZ()+.5);
        var stump=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.fromNamespaceAndPath("residenciasaldeoes","oak_stump"));
        level.setBlockAndUpdate(pos,stump.defaultBlockState());
        var hand=net.minecraft.world.InteractionHand.MAIN_HAND;
        var top=new net.minecraft.world.phys.BlockHitResult(Vec3.atBottomCenterOf(pos).add(0,.5,0),net.minecraft.core.Direction.UP,pos,false);
        player.setItemInHand(hand,new ItemStack(Items.SPRUCE_SLAB));
        check(br.com.kraftcity.test.ForgeFixtures.useBlock(level.getBlockState(pos), level, pos, player, hand, top).consumesAction(),
                "A vanilla spruce slab could not attach to the oak stump");
        var table=level.getBlockState(pos);
        var saved=net.minecraft.nbt.NbtUtils.readBlockState(net.minecraft.core.registries.BuiltInRegistries.BLOCK, net.minecraft.nbt.NbtUtils.writeBlockState(table));
        check(table==saved&&level.isEmptyBlock(pos.above()),"The mixed tabletop did not persist in one block");
        var drops=Block.getDrops(saved,level,pos,null, null, net.minecraft.world.item.ItemStack.EMPTY);
        check(drops.stream().anyMatch(stack->stack.is(Items.SPRUCE_SLAB))
            &&drops.stream().noneMatch(stack->stack.is(Items.OAK_SLAB)),"Breaking the table would give the wrong slab");
        player.setShiftKeyDown(true);
        check(player.getMainHandItem().isEmpty()&&br.com.kraftcity.test.ForgeFixtures.useBlock(table, level, pos, player, hand, top).consumesAction(),
            "The mixed top could not be detached");
        check(level.getBlockState(pos)==stump.defaultBlockState()&&player.getInventory().countItem(Items.SPRUCE_SLAB)==1,
            "Detachment did not restore the stump and return exactly one spruce slab");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_food_worker",maxTicks=420)
    public static void hungry_worker_eats_multiple_portions_and_retains_employment(GameTestHelper h){
        var level=h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 6500);
        level.setWeatherParameters(10000,0,false,false);
        var home=home(h);
        var data=ResidenceData.get(level);
        var worker=resident(h,home,0);
        var table=home.west(2).above();
        level.setBlockAndUpdate(table.below(),Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE,SlabType.TOP));
        level.setBlockAndUpdate(table,ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
        IronPlateBlock.add(level, table, Food.CAKE, 1);
        var post=home.east(7);
        level.setBlockAndUpdate(post,WorkModule.PROFESSIONAL.get(Profession.LUMBERJACK).get().defaultBlockState());
        var station=((WorkBlockEntity)level.getBlockEntity(post)).station();
        var boss=WorkerActor.get(level,new GameProfile(UUID.randomUUID(),"HungryWorker"));
        boss.setPos(post.getX()+.5,post.getY()+1,post.getZ()+1.5);
        worker.setPos(boss.position());
        station.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,64));
        check(Employment.hire(boss,station,worker.getUUID(),Profession.LUMBERJACK).equals("ok"),"employment fixture");
        station.setItem(EmploymentData.TOOL,new ItemStack(Items.IRON_AXE));
        data.setResidentHunger(worker.getUUID(),4);
        h.startSequence().thenWaitUntil(()->{
            check(data.residentHunger(worker.getUUID())==16&&level.getBlockState(table).getValue(IronPlateBlock.PORTIONS)==5,
                    "worker did not complete four portions in one visit; hunger="+data.residentHunger(worker.getUUID())+" pos="+worker.position());
            check(EmploymentData.get(level).assigned(worker.getUUID())==station
                    &&station.getItem(EmploymentData.TOOL).is(Items.IRON_AXE),"employment changed during meal");
        }).thenWaitUntil(()->check(worker.distanceToSqr(Vec3.atCenterOf(post))<=9,"worker did not return after eating")).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/meal_original_gate",maxTicks=580)
    public static void collector_crosses_residential_gate_and_eats_at_the_corner_plate(GameTestHelper h){
        var level=h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 6500);
        level.setWeatherParameters(10000,0,false,false);
        var home=h.absolutePos(new BlockPos(7,2,6));
        for(var cell:BlockPos.betweenClosed(home.offset(-7,0,-7),home.offset(16,0,12))){
            level.setBlock(cell,Blocks.STONE.defaultBlockState(),Block.UPDATE_CLIENTS);
            int dx=cell.getX()-home.getX(),dz=cell.getZ()-home.getZ();
            if(Math.max(Math.abs(dx),Math.abs(dz))==6)
                for(int y=1;y<=3;y++)level.setBlock(cell.above(y),Blocks.OAK_FENCE.defaultBlockState(),Block.UPDATE_CLIENTS);
        }
        level.setBlockAndUpdate(home,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
        ((ResidentialAnchorBlockEntity)level.getBlockEntity(home)).setDimensions(11, 11);
        var gate=home.offset(3,1,6);
        level.setBlockAndUpdate(gate,Blocks.OAK_FENCE_GATE.defaultBlockState());
        level.setBlockAndUpdate(gate.above(),Blocks.AIR.defaultBlockState());
        var table=home.offset(5,2,5);
        level.setBlockAndUpdate(table.below(),Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE,SlabType.TOP));
        level.setBlockAndUpdate(table,ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
        IronPlateBlock.add(level,table,Food.ROAST,5);
        var worker=resident(h,home,2);
        var post=home.offset(13,0,9);
        var station=hireMealWorker(level,worker,post,Profession.COLLECTOR);
        dataAndObserveGate(h,level,home,gate,table,worker,post,station);
    }

    private static EmploymentData.Station hireMealWorker(ServerLevel level,Villager worker,BlockPos post,Profession profession){
        level.setBlockAndUpdate(post,WorkModule.PROFESSIONAL.get(profession).get().defaultBlockState());
        var station=((WorkBlockEntity)level.getBlockEntity(post)).station();
        var boss=WorkerActor.get(level,new GameProfile(UUID.randomUUID(),"MealRoute"));
        worker.setPos(Vec3.atBottomCenterOf(post.south().above()));
        boss.setPos(worker.position());
        station.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,64));
        check(Employment.hire(boss,station,worker.getUUID(),profession).equals("ok"),"employment fixture: "+profession);
        ResidenceData.get(level).setResidentHunger(worker.getUUID(),7);
        return station;
    }

    private static void dataAndObserveGate(GameTestHelper h,ServerLevel level,BlockPos home,BlockPos gate,BlockPos table,
                                           Villager worker,BlockPos post,EmploymentData.Station station){
        var data=ResidenceData.get(level);
        var opened=new boolean[1];
        h.startSequence().thenWaitUntil(()->check(ResidentialMeals.eating(worker),"meal did not start"))
                .thenWaitUntil(()->{
                    opened[0]|=level.getBlockState(gate).getValue(net.minecraft.world.level.block.FenceGateBlock.OPEN);
                    br.com.kraftcity.industry.IndustrialWork.tick(level,station);
                    check(ResidentialMeals.eating(worker)||data.residentHunger(worker.getUUID())==16,"job took over before the meal ended");
                    check(data.residentHunger(worker.getUUID())==16,"worker did not eat at the corner: "+worker.position());
                    check(opened[0]&&data.owner(worker.getUUID()).pos.equals(home)
                            &&level.getBlockState(table).getValue(IronPlateBlock.PORTIONS)==4,"gate passage or three consumed portions missing");
                }).thenWaitUntil(()->check(worker.distanceToSqr(Vec3.atCenterOf(post))<=9
                        &&EmploymentData.get(level).assigned(worker.getUUID())==station,"worker did not return to the collector post"))
                .thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/meal_soldier_outside_area",maxTicks=1800)
    public static void garrison_eats_in_residence_outside_military_area_and_returns(GameTestHelper h){
        // The corridor extends beyond the chunks ticked by the default test structure.
        var area=new br.com.kraftcity.test.IsolatedGameTestArea(h,new BlockPos(29696,0,20480));
        var origin=h.absolutePos(new BlockPos(5,2,5)).offset(area.offset);
        area.include(origin.offset(-6,0,-6),origin.offset(61,0,6));
        area.whenReady(h,()->observeLongGarrisonMeal(h,h.getLevel(),origin,area));
    }

    private static void observeLongGarrisonMeal(GameTestHelper h,ServerLevel level,BlockPos origin,
            br.com.kraftcity.test.IsolatedGameTestArea area){
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
        level.setWeatherParameters(10000,0,false,false);
        var home=home(h,origin);
        var post=home.east(57);
        for(var cell:BlockPos.betweenClosed(home.offset(17,0,-4),post.offset(3,0,4)))
            level.setBlock(cell,Blocks.STONE.defaultBlockState(),Block.UPDATE_CLIENTS);
        for(var cell:BlockPos.betweenClosed(home.offset(-4,1,-4),post.offset(3,2,4)))
            level.setBlock(cell,Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS);
        var plate=home.west(2).above();
        level.setBlockAndUpdate(plate,ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
        IronPlateBlock.add(level,plate,Food.ROAST,5);
        var worker=net.minecraft.world.entity.EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        check(worker!=null,"long-distance soldier fixture could not be created");
        worker.setPos(Vec3.atBottomCenterOf(post.south().above()));
        check(level.addFreshEntity(worker),"long-distance soldier fixture could not spawn");
        var data=ResidenceData.get(level);
        check(data.link(level,home,worker).equals("ok"),"isolated residential fixture link");
        var station=hireMealWorker(level,worker,post,Profession.SOLDIER);
        station.military.putString("mode","GUARD");
        check(!br.com.kraftcity.military.Military.insideArea(station,Vec3.atCenterOf(plate)),"fixture must cross the military boundary");
        h.startSequence().thenWaitUntil(()->check(ResidentialMeals.eating(worker),
                    "soldier did not leave for food outside its territory: "+worker.position()+" at age "+worker.tickCount))
                .thenWaitUntil(()->check(data.residentHunger(worker.getUUID())==16
                        &&level.getBlockState(plate).getValue(IronPlateBlock.PORTIONS)==4,"soldier did not eat three portions"))
                .thenWaitUntil(()->check(worker.distanceToSqr(Vec3.atBottomCenterOf(post.above()))<.35
                        &&br.com.kraftcity.military.Military.mode(station)==br.com.kraftcity.military.Military.Mode.GUARD,
                        "soldier did not resume at the same guard post: "+worker.position()))
                .thenExecute(()->{
                    worker.discard();
                    area.release();
                }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/meal_queue_single",maxTicks=510)
    public static void three_residents_share_one_plate_in_request_order(GameTestHelper h){
        var level=h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 12100);
        level.setWeatherParameters(10000,0,false,false);
        var home=home(h);
        var plate=home.west(2).above();
        level.setBlockAndUpdate(plate,ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
        IronPlateBlock.add(level,plate,Food.ROAST,5);
        var first=resident(h,home,0);
        var second=resident(h,home,1);
        var third=resident(h,home,2);
        var data=ResidenceData.get(level);
        data.setResidentHunger(first.getUUID(),8);
        var queued=new boolean[1];
        var observed=new ArrayList<UUID>();
        h.startSequence().thenWaitUntil(()->{
            check(plate.equals(reservedPlate(level,first)),"first resident did not reserve the plate");
        }).thenExecute(()->data.setResidentHunger(second.getUUID(),8)).thenWaitUntil(()->{
            var ticket=MealReservations.current(level,second);
            check(ticket!=null&&ticket.plate==null&&ticket.position!=null,"second resident did not reserve a waiting position");
        }).thenExecute(()->data.setResidentHunger(third.getUUID(),8)).thenWaitUntil(()->{
            var secondTicket=MealReservations.current(level,second);
            var thirdTicket=MealReservations.current(level,third);
            check(secondTicket!=null&&thirdTicket!=null&&secondTicket.plate==null&&thirdTicket.plate==null
                    &&secondTicket.position!=null&&thirdTicket.position!=null
                    &&!secondTicket.position.equals(thirdTicket.position),"waiting positions overlap or one resident did not queue");
            check(plate.equals(reservedPlate(level,first)),"one of the waiting villagers stole the plate");
            queued[0]=true;
        }).thenWaitUntil(()->{
            for(var candidate:List.of(first,second,third))
                if(data.residentHunger(candidate.getUUID())==16&&!observed.contains(candidate.getUUID()))observed.add(candidate.getUUID());
            check(observed.size()==3,"waiting for all three real meals: "+observed);
            check(observed.equals(List.of(first.getUUID(),second.getUUID(),third.getUUID())), "request order was not maintained");
            check(queued[0]&&level.getBlockState(plate).getValue(IronPlateBlock.PORTIONS)==1,
                    "did not consume exactly two portions per resident");
            check(MealReservations.diner(level,plate)==null,"full residents still own the plate");
        }).thenExecute(()->List.of(first,second,third).forEach(Villager::discard)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/meal_queue_two_plates",maxTicks=580)
    public static void free_plates_feed_in_parallel_and_an_unloaded_resident_releases_its_seat(GameTestHelper h){
        var level=h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1500);
        level.setWeatherParameters(10000,0,false,false);
        var home=home(h);
        var west=home.west(2).above();
        var south=home.south(2).above();
        for(var plate:List.of(west,south)){
            level.setBlockAndUpdate(plate,ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
            IronPlateBlock.add(level,plate,Food.ROAST,5);
        }
        var first=resident(h,home,0);
        var second=resident(h,home,1);
        var third=resident(h,home,2);
        var data=ResidenceData.get(level);
        data.setResidentHunger(first.getUUID(),8);
        h.startSequence().thenWaitUntil(()->check(reservedPlate(level,first)!=null,"first plate unavailable"))
            .thenExecute(()->data.setResidentHunger(second.getUUID(),8))
            .thenWaitUntil(()->check(reservedPlate(level,second)!=null&&reservedPlate(level,first)!=null
                    &&!reservedPlate(level,first).equals(reservedPlate(level,second)),"did not reserve separate plates"))
            .thenExecute(()->data.setResidentHunger(third.getUUID(),8))
            .thenWaitUntil(()->{
                var ticket=MealReservations.current(level,third);
                check(ticket!=null&&ticket.plate==null&&ticket.position!=null,"third resident did not wait");
            }).thenExecute(()->{
                second.remove(net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK);
                check(MealReservations.current(level,second)==null,"unloaded diner kept a reservation");
            }).thenWaitUntil(()->check(reservedPlate(level,third)!=null,"waiting resident did not use released plate"))
            .thenWaitUntil(()->{
                check(data.residentHunger(first.getUUID())==16&&data.residentHunger(third.getUUID())==16,
                        "waiting resident failed to finish the meal");
                check(level.getBlockState(west).getValue(IronPlateBlock.PORTIONS)+level.getBlockState(south).getValue(IronPlateBlock.PORTIONS)<=10,
                        "finished meals did not remove servings");
            }).thenExecute(()->List.of(first,third).forEach(Villager::discard)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/meal_queue_destroyed_plate",maxTicks=330)
    public static void destroying_the_last_plate_releases_the_diner_and_waiting_resident(GameTestHelper h){
        var level=h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1500);
        level.setWeatherParameters(10000,0,false,false);
        var home=home(h);
        var plate=home.west(2).above();
        level.setBlockAndUpdate(plate,ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
        IronPlateBlock.add(level,plate,Food.BREAD,7);
        var diner=resident(h,home,0);
        var waiting=resident(h,home,1);
        var data=ResidenceData.get(level);
        data.setResidentHunger(diner.getUUID(),8);
        h.startSequence().thenWaitUntil(()->check(plate.equals(reservedPlate(level,diner)),"no plate reservation"))
                .thenExecute(()->data.setResidentHunger(waiting.getUUID(),8))
                .thenWaitUntil(()->{
                    var ticket=MealReservations.current(level,waiting);
                    check(ticket!=null&&ticket.plate==null&&ticket.position!=null&&ResidentialMeals.seated(diner),
                            "waiting position or settled diner missing");
                }).thenExecute(()->{
                    var motion=diner.getDeltaMovement();
                    diner.push(waiting);
                    check(diner.getDeltaMovement().equals(motion),"a waiting resident displaced the seated diner");
                    level.removeBlock(plate,false);
                }).thenWaitUntil(()->{
                    check(MealReservations.current(level,diner)==null&&MealReservations.current(level,waiting)==null
                            &&!ResidentialMeals.eating(diner)&&!ResidentialMeals.eating(waiting),"destroyed plate kept a claim");
                    check(data.residentHunger(waiting.getUUID())==8,"the waiting resident ate without a serving");
                }).thenExecute(()->List.of(diner,waiting).forEach(Villager::discard)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_interrupted_dusk_meal",maxTicks=410)
    public static void dusk_meal_is_retried_when_the_first_claim_ends_without_a_bite(GameTestHelper h){
        var area=new br.com.kraftcity.test.IsolatedGameTestArea(h,new BlockPos(143360,0,143360));
        area.whenReady(h,()->{
            var level=h.getLevel();
            br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 12100);
            level.setWeatherParameters(10000,0,false,false);
            var home=home(h,h.absolutePos(new BlockPos(5,2,5)).offset(area.offset));
            // The interrupted diner must stay eligible while the normal retry interval elapses.
            for (var cell : BlockPos.betweenClosed(home.offset(-4,1,-4),home.offset(4,1,4))) {
                if (Math.max(Math.abs(cell.getX()-home.getX()),Math.abs(cell.getZ()-home.getZ()))==4)
                    level.setBlockAndUpdate(cell,Blocks.OAK_FENCE.defaultBlockState());
            }
            var plate=home.west(2).above();
            level.setBlockAndUpdate(plate,ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
            IronPlateBlock.add(level,plate,Food.ROAST,5);
            var diner=br.com.kraftcity.test.IsolatedGameTestArea.spawnVillager(h,new BlockPos(5,3,6),area.offset);
            var data=ResidenceData.get(level);
            check(data.link(level,home,diner).equals("ok")&&data.owner(diner.getUUID()).contains(diner.blockPosition()),
                "Sunset diner was not registered inside the isolated residence");
            data.setResidentHunger(diner.getUUID(),12);
            h.startSequence().thenWaitUntil(()->check(plate.equals(reservedPlate(level,diner)),"dusk claim did not start"))
                .thenExecute(()->level.removeBlock(plate,false))
                .thenWaitUntil(()->{
                    check(!ResidentialMeals.eating(diner)&&MealReservations.diner(level,plate)==null,"removed plate still owned");
                    check(data.residentHunger(diner.getUUID())==12,"the removed plate still fed the diner");
                }).thenExecute(()->{
                    level.setBlockAndUpdate(plate,ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
                    IronPlateBlock.add(level,plate,Food.ROAST,5);
                }).thenWaitUntil(()->{
                    check(data.residentHunger(diner.getUUID())==16,"dusk meal was counted before the diner ate: "
                        +"hunger="+data.residentHunger(diner.getUUID())+" position="+diner.position()
                        +" path="+diner.getNavigation().getTargetPos()+" state="+diner.getPersistentData());
                    check(level.getBlockState(plate).getValue(IronPlateBlock.PORTIONS)==6,"dusk retry did not consume one portion");
                }).thenExecute(()->{diner.discard();area.release();}).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_partial_meal_retry",maxTicks=560)
    public static void a_partial_meal_finishes_when_the_only_remaining_plate_becomes_reachable(GameTestHelper h){
        var level=h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
        level.setWeatherParameters(10000,0,false,false);
        var home=home(h);
        var first=home.offset(-1,1,2);
        var second=home.offset(-2,1,-2);
        level.setBlockAndUpdate(first,ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
        level.setBlockAndUpdate(second,ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
        IronPlateBlock.add(level,first,Food.ROAST,1);
        IronPlateBlock.add(level,second,Food.ROAST,5);
        var walls=new ArrayList<BlockPos>();
        for(var direction:Direction.Plane.HORIZONTAL){
            walls.add(second.relative(direction));
            walls.add(second.relative(direction).above());
        }
        walls.add(second.above());
        walls.forEach(wall->level.setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState()));
        var diner=resident(h,home,0);
        var data=ResidenceData.get(level);
        data.setResidentHunger(diner.getUUID(),8);
        h.startSequence().thenWaitUntil(()->{
            check(data.residentHunger(diner.getUUID())==12&&!ResidentialMeals.eating(diner),"first serving or route cleanup missing");
            check(level.getBlockState(second).getValue(IronPlateBlock.PORTIONS)==7,"diner ate through the stone walls");
        }).thenExecute(()->walls.forEach(wall->level.removeBlock(wall,false)))
          .thenWaitUntil(()->{
              check(data.residentHunger(diner.getUUID())==16,"partial meal did not resume above the hunger threshold");
              check(level.getBlockState(second).getValue(IronPlateBlock.PORTIONS)==6,"resumed meal took the wrong portion count");
          }).thenExecute(diner::discard).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/meal_queue_player_takes_last_portion",maxTicks=850)
    public static void player_empties_a_roast_plate_then_courier_refills_and_worker_returns(GameTestHelper h){
        var level=h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1500);
        level.setWeatherParameters(10000,0,false,false);
        var home=home(h);
        var plate=home.west(2).above();
        level.setBlockAndUpdate(plate,ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
        IronPlateBlock.add(level,plate,Food.ROAST,1);
        var courier=resident(h,home,0);
        var worker=resident(h,home,1);
        var post=home.east(5);
        var station=hireMealWorker(level,worker,post,Profession.LUMBERJACK);
        var supplier=supplier(level,home.east(12),Profession.GRILL_COOK);
        var data=ResidenceData.get(level);
        var player=WorkerActor.get(level,new GameProfile(UUID.randomUUID(),"FinalPortion"));
        player.setPos(Vec3.atBottomCenterOf(plate.south()));
        player.getFoodData().setFoodLevel(0);
        h.startSequence().thenWaitUntil(()->check(plate.equals(reservedPlate(level,worker)),"worker did not reserve roast"))
            .thenExecute(()->{
                var at=level.getBlockState(plate);
                var hit=new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(plate),
                    net.minecraft.core.Direction.UP,plate,false);
                check(br.com.kraftcity.test.ForgeFixtures.useBlock(at, level, plate, player, net.minecraft.world.InteractionHand.MAIN_HAND, hit).consumesAction()
                    &&IronPlateBlock.food(level.getBlockState(plate))==Food.EMPTY,"player did not take the final portion");
            }).thenWaitUntil(()->{
                check(reservedPlate(level,worker)==null&&!ResidentialMeals.eating(worker),"empty plate kept the worker waiting");
                check(data.residentHunger(worker.getUUID())==7,"player's portion also fed the worker");
            }).thenExecute(()->supplier.setItem(0,new ItemStack(Items.COOKED_BEEF,4)))
            .thenWaitUntil(()->check(courier.getUUID().equals(data.owner(courier.getUUID()).mealCourier),"wrong refill courier"))
            .thenWaitUntil(()->check(data.residentHunger(worker.getUUID())==16&&supplier.isEmpty()
                &&level.getBlockState(plate).getValue(IronPlateBlock.PORTIONS)==3,"refill or three worker servings missing"))
            .thenWaitUntil(()->check(reservedPlate(level,worker)==null&&worker.distanceToSqr(Vec3.atCenterOf(post))<=9
                &&EmploymentData.get(level).assigned(worker.getUUID())==station,"worker did not return after the refill"))
            .thenSucceed();
    }

    private static BlockPos reservedPlate(ServerLevel level,Villager resident){
        var ticket=MealReservations.current(level,resident);
        return ticket==null?null:ticket.plate;
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/iron_plate_state", maxTicks=60)
    public static void iron_plate_craft_servings_and_support_drop_keep_actual_contents(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(4,4,4));
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        var player = br.com.kraftcity.test.ForgeFixtures.survivalPlayer(level, new GameProfile(UUID.randomUUID(), "IronPlateTester"));
        var plate = ResidenciasDosAldeoes.IRON_PLATE.get();
        var grid = new net.minecraft.world.inventory.TransientCraftingContainer(player.inventoryMenu,3,3);
        for(int cell=6;cell<9;cell++) grid.setItem(cell,new ItemStack(Items.IRON_INGOT));
        var result = level.getServer().getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING,grid.asCraftInput(),level)
                .orElseThrow().value().assemble(grid.asCraftInput(), level.registryAccess());
        check(result.is(plate.asItem())&&result.getCount()==1,"iron ingot recipe");
        level.setBlockAndUpdate(pos, plate.defaultBlockState());
        var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
        var hit = new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(pos), net.minecraft.core.Direction.UP, pos, false);
        player.setItemInHand(hand,new ItemStack(Items.BREAD,8));
        for(int index=0;index<8;index++) br.com.kraftcity.test.ForgeFixtures.useBlock(level.getBlockState(pos), level, pos, player, hand, hit);
        check(player.getItemInHand(hand).getCount()==1,"the eighth bread was incorrectly consumed");
        player.setItemInHand(hand,new ItemStack(Items.COOKED_CHICKEN));
        br.com.kraftcity.test.ForgeFixtures.useBlock(level.getBlockState(pos), level, pos, player, hand, hit);
        check(player.getItemInHand(hand).is(Items.COOKED_CHICKEN),"mixed food was consumed");
        for(int count=7;count>0;count--){
            check(level.getBlockState(pos).getValue(IronPlateBlock.PORTIONS)==count
                    &&IronPlateBlock.take(level,pos)==Food.BREAD,"bread portion mismatch");
        }
        check(level.getBlockState(pos).is(plate)&&IronPlateBlock.take(level,pos)==Food.EMPTY,"empty plate disappeared");
        check(IronPlateBlock.add(level,pos,Food.CAKE,1)==1&&IronPlateBlock.take(level,pos)==Food.CAKE
                &&IronPlateBlock.add(level,pos,Food.CAKE,1)==0,"cake pieces can be restored for free");
        var drops=Block.getDrops(level.getBlockState(pos),level,pos,null, null, net.minecraft.world.item.ItemStack.EMPTY);
        check(drops.size()==1&&drops.get(0).is(plate.asItem())
                &&drops.get(0).get(net.minecraft.core.component.DataComponents.BLOCK_STATE).properties().get("portions").equals("6"),"plate drop lost servings");
        level.destroyBlock(pos.below(),true);
        check(level.isEmptyBlock(pos),"plate survived without its support");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/roast_plate_credits", maxTicks=60)
    public static void five_mixed_meats_offer_seven_bites_and_fractional_refills_survive_save(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(4,4,4));
        var plate = ResidenciasDosAldeoes.IRON_PLATE.get();
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(pos, plate.defaultBlockState());
        var player = br.com.kraftcity.test.ForgeFixtures.survivalPlayer(level, new GameProfile(UUID.randomUUID(), "RoastCreditTester"));
        var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
        var hit = new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        var meats = List.of(Items.COOKED_BEEF, Items.COOKED_MUTTON, Items.COOKED_CHICKEN,
                Items.COOKED_PORKCHOP, Items.COOKED_RABBIT);
        int[] expectedBites = {1, 2, 4, 5, 7};
        player.setItemInHand(hand, new ItemStack(Items.BEEF));
        br.com.kraftcity.test.ForgeFixtures.useBlock(level.getBlockState(pos), level, pos, player, hand, hit);
        check(player.getItemInHand(hand).is(Items.BEEF) && IronPlateBlock.bites(level.getBlockState(pos)) == 0,
                "Raw meat supplied the plate");
        for (int index = 0; index < meats.size(); index++) {
            player.setItemInHand(hand, new ItemStack(meats.get(index)));
            br.com.kraftcity.test.ForgeFixtures.useBlock(level.getBlockState(pos), level, pos, player, hand, hit);
            check(player.getItemInHand(hand).isEmpty()
                    && IronPlateBlock.bites(level.getBlockState(pos)) == expectedBites[index], "Wrong partial servings");
        }
        check(IronPlateBlock.add(level, pos, Food.ROAST, 1) == 0, "A sixth meat fit");
        check(drainRoast(h, pos) == 7, "Five meats did not give exactly seven bites");

        check(IronPlateBlock.add(level, pos, Food.ROAST, 1) == 1 && drainRoast(h, pos) == 1,
                "Partial roast did not yield one usable bite");
        var saved = net.minecraft.nbt.NbtUtils.writeBlockState(level.getBlockState(pos));
        var drops = Block.getDrops(level.getBlockState(pos), level, pos, null, null, net.minecraft.world.item.ItemStack.EMPTY);
        check(drops.size() == 1 && drops.get(0).get(net.minecraft.core.component.DataComponents.BLOCK_STATE).properties().get("roast_credit")
                .equals(saved.getCompoundOrEmpty("Properties").getStringOr("roast_credit", "")), "Breaking the plate discarded its credit");
        level.setBlockAndUpdate(pos, plate.defaultBlockState());
        level.setBlockAndUpdate(pos, net.minecraft.nbt.NbtUtils.readBlockState(net.minecraft.core.registries.BuiltInRegistries.BLOCK, saved));
        check(IronPlateBlock.add(level, pos, Food.ROAST, 5) == 4 && drainRoast(h, pos) == 6,
                "Saved credit did not yield the remaining six bites");
        check(IronPlateBlock.add(level, pos, Food.BREAD, 1) == 1, "Empty plate did not clear its roast credit");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/roast_plate_legacy", maxTicks=60)
    public static void legacy_overfilled_roast_saves_keep_every_paid_credit(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(4,4,4));
        var plate = ResidenciasDosAldeoes.IRON_PLATE.get();
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        for (int oldMeats : new int[]{6,7}) {
            var legacy = net.minecraft.nbt.NbtUtils.writeBlockState(plate.defaultBlockState()
                    .setValue(IronPlateBlock.FOOD, Food.ROAST).setValue(IronPlateBlock.PORTIONS, oldMeats));
            legacy.getCompoundOrEmpty("Properties").remove("roast_credit");
            level.setBlockAndUpdate(pos, net.minecraft.nbt.NbtUtils.readBlockState(net.minecraft.core.registries.BuiltInRegistries.BLOCK, legacy));
            check(IronPlateBlock.bites(level.getBlockState(pos)) == 7
                    && IronPlateBlock.add(level, pos, Food.ROAST, 1) == 0, "Legacy plate accepted an overfill");
            check(drainRoast(h, pos) == oldMeats * 7 / 5, "Legacy meats lost value or produced extra bites");
            int additional = 10 - oldMeats;
            check(IronPlateBlock.add(level, pos, Food.ROAST, additional) == additional
                    && drainRoast(h, pos) == 14 - oldMeats * 7 / 5, "Legacy fractional stock did not survive consumption");
        }
        h.succeed();
    }

    private static int drainRoast(GameTestHelper helper, BlockPos pos) {
        int eaten = 0;
        while (IronPlateBlock.take(helper.getLevel(), pos) == Food.ROAST) {
            eaten++;
            check(eaten <= 9, "Roast supplied more bites than its saved quantity");
        }
        return eaten;
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/resident_bread_nutrition", maxTicks=310)
    public static void resident_recovers_one_bar_from_a_bite_of_bread(GameTestHelper h) {
        verifyBiteNutrition(h, Food.BREAD, 9);
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/resident_roast_nutrition", maxTicks=310)
    public static void resident_recovers_two_bars_from_a_bite_of_roast(GameTestHelper h) {
        verifyBiteNutrition(h, Food.ROAST, 11);
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/resident_cake_nutrition", maxTicks=310)
    public static void resident_recovers_three_bars_from_a_bite_of_cake(GameTestHelper h) {
        verifyBiteNutrition(h, Food.CAKE, 13);
    }

    private static void verifyBiteNutrition(GameTestHelper h, Food food, int afterFirstBite) {
        var level = h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
        level.setWeatherParameters(10000,0,false,false);
        var home = home(h);
        var plate = home.west(2).above();
        var diner = resident(h,home,0);
        var data = ResidenceData.get(level);
        data.setResidentHunger(diner.getUUID(), 7);
        level.setBlockAndUpdate(plate, ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
        check(IronPlateBlock.add(level, plate, food, food.itemsPerPlate()) > 0, "Could not serve " + food);
        h.startSequence().thenWaitUntil(() -> {
            check(IronPlateBlock.bites(level.getBlockState(plate)) == 6, "Waiting for the first bite of " + food);
            check(data.residentHunger(diner.getUUID()) == afterFirstBite && plate.equals(reservedPlate(level,diner)),
                    "Wrong points per bite or missing meal reservation");
        }).thenWaitUntil(() -> check(data.residentHunger(diner.getUUID()) == 16
                && reservedPlate(level,diner) == null, "Meal did not stop at eight bars"))
                .thenExecute(diner::discard).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/resident_hunger_clock", maxTicks=40)
    public static void active_ticks_empty_eight_bars_at_the_two_approved_rates(GameTestHelper h) {
        var level=h.getLevel();
        var home=home(h);
        var data=ResidenceData.get(level);
        var idle=resident(h,home,0);
        var worker=resident(h,home,1);
        var post=home.east(7);
        level.setBlockAndUpdate(post,WorkModule.PROFESSIONAL.get(Profession.LUMBERJACK).get().defaultBlockState());
        var station=((WorkBlockEntity)level.getBlockEntity(post)).station();
        var boss=WorkerActor.get(level,new GameProfile(UUID.randomUUID(),"NutritionClock"));
        boss.setPos(Vec3.atBottomCenterOf(post.south().above()));
        worker.setPos(boss.position());
        station.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,64));
        check(Employment.hire(boss,station,worker.getUUID(),Profession.LUMBERJACK).equals("ok"),"worker fixture");
        idle.setSprinting(true);
        for(int active=1;active<=144000;active++){
            idle.tickCount=active;
            worker.tickCount=active;
            ResidentHunger.tick(level,idle);
            ResidentHunger.tick(level,worker);
            int idleHunger=data.residentHunger(idle.getUUID());
            check(idleHunger==16-active/9000,"idle tick "+active);
            check(ResidentHunger.showsFed(idleHunger)==(idleHunger>=8),"status does not reflect four current bars");
            check(data.residentHunger(worker.getUUID())==Math.max(0,16-active/7200),"employed tick "+active);
        }
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/resident_hunger_migration",maxTicks=40)
    public static void hunger_progress_survives_migration_hiring_dismissal_and_entity_reload(GameTestHelper h) {
        var level=h.getLevel();
        var home=home(h);
        var worker=resident(h,home,0);
        var data=ResidenceData.get(level);
        var id=worker.getUUID();
        data.setResidentHunger(id,11);
        worker.getPersistentData().putInt("kraftcity_resident_hunger_progress_24000",12_000);
        var post=home.east(7);
        level.setBlockAndUpdate(post,WorkModule.PROFESSIONAL.get(Profession.LUMBERJACK).get().defaultBlockState());
        var station=((WorkBlockEntity)level.getBlockEntity(post)).station();
        var boss=WorkerActor.get(level,new GameProfile(UUID.randomUUID(),"HungerMigration"));
        boss.setPos(Vec3.atBottomCenterOf(post.south().above()));
        worker.setPos(boss.position());
        station.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,64));
        check(Employment.hire(boss,station,id,Profession.LUMBERJACK).equals("ok"),"employment fixture");
        for(int i=0;i<2400;i++)ResidentHunger.tick(level,worker);
        check(data.residentHunger(id)==11,"hiring or migrating lost a point early");
        check(Employment.dismiss(boss,station,Employment.epoch(station)),"could not dismiss hunger fixture");
        var restored=net.minecraft.world.entity.EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        br.com.kraftcity.test.ForgeFixtures.loadEntity(restored, br.com.kraftcity.test.ForgeFixtures.saveEntity(worker));
        check(restored.getUUID().equals(id)&&data.residentHunger(id)==11,"dismissal or reload changed saved hunger");
        for(int i=0;i<1499;i++)ResidentHunger.tick(level,restored);
        check(data.residentHunger(id)==11,"post-dismissal rate is too fast or legacy progress was applied twice");
        ResidentHunger.tick(level,restored);
        check(data.residentHunger(id)==10,"post-dismissal rate or migrated progress was lost");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/resident_fullness_regeneration",maxTicks=340)
    public static void meal_applies_regeneration_only_on_crossing_fullness(GameTestHelper h) {
        var level=h.getLevel();
        var anchor=home(h);
        var data=ResidenceData.get(level);
        var resident=resident(h,anchor,0);
        resident.setNoAi(true);
        resident.setHealth(12);
        var id=resident.getUUID();
        var regeneration=net.minecraft.world.effect.MobEffects.REGENERATION;
        var vanillaRegeneration=new net.minecraft.world.effect.MobEffectInstance(regeneration,400);
        ResidentHunger.feed(data,resident,2);
        check(!resident.hasEffect(regeneration),"Already full triggered an effect");
        data.setResidentHunger(id,14);
        ResidentHunger.feed(data,resident,2);
        var effect=resident.getEffect(regeneration);
        check(effect!=null&&effect.getDuration()==300&&effect.getAmplifier()==0,"Expected exactly 300 ticks of Regeneration I");
        var saved=net.minecraft.world.entity.EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        br.com.kraftcity.test.ForgeFixtures.loadEntity(saved, br.com.kraftcity.test.ForgeFixtures.saveEntity(resident));
        check(saved.getEffect(regeneration)!=null&&saved.getEffect(regeneration).getDuration()==300,"Effect lost in entity save");
        saved.baseTick();
        saved.updateDataBeforeSync();
        check(((FullnessRegeneration.ParticleColor)saved).kraftcity$hasFullnessHeart(),"Fullness tint changed after saving");
        saved.addEffect(vanillaRegeneration);
        saved.baseTick();
        saved.updateDataBeforeSync();
        check(((FullnessRegeneration.ParticleColor)saved).kraftcity$particleColor()==regeneration.value().getColor(),"Ordinary regeneration retained the fullness tint");
        var player=WorkerActor.get(level,new GameProfile(UUID.randomUUID(),"RegenerationTest"));
        player.setPos(resident.position());
        player.addEffect(new net.minecraft.world.effect.MobEffectInstance(regeneration,300));
        player.baseTick();
        player.updateDataBeforeSync();
        check(((FullnessRegeneration.ParticleColor)(net.minecraft.world.entity.LivingEntity)player).kraftcity$particleColor()==regeneration.value().getColor(),"Player regeneration changed color");
        h.startSequence().thenExecuteAfter(2,()->{
            check(((FullnessRegeneration.ParticleColor)resident).kraftcity$hasFullnessHeart(),"Fullness regeneration did not synchronize green");
        }).thenExecuteAfter(288,()->{
            var remaining=resident.getEffect(regeneration);
            check(remaining!=null&&remaining.getDuration()<15,"Effect did not tick down");
            check(resident.getHealth()>12,"A wounded resident did not heal");
            ResidentHunger.feed(data,resident,2);
            check(resident.getEffect(regeneration).getDuration()<15,"A full resident renewed the effect");
        }).thenExecuteAfter(12,()->{
            check(!resident.hasEffect(regeneration)&&data.residentHunger(id)==16,"Effect did not expire at full hunger");
            data.setResidentHunger(id,15);
            ResidentHunger.feed(data,resident,1);
            check(resident.getEffect(regeneration).getDuration()==300,"New transition failed");
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/resident_multiple_plates", maxTicks=460)
    public static void resident_continues_across_plates_then_eats_again_at_dusk(GameTestHelper h) {
        var level=h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
        var home=home(h);
        // The dusk visit is for residents already inside their home. The shared
        // meal fixture has a long outdoor walkway for supplier delivery tests.
        for(var edge:BlockPos.betweenClosed(home.offset(-3,1,-3),home.offset(3,1,3))){
            if(Math.abs(edge.getX()-home.getX())!=3&&Math.abs(edge.getZ()-home.getZ())!=3)continue;
            level.setBlockAndUpdate(edge,Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(edge.above(),Blocks.STONE.defaultBlockState());
        }
        var data=ResidenceData.get(level);
        var resident=resident(h,home,0);
        var plate=ResidenciasDosAldeoes.IRON_PLATE.get();
        var bread=home.west(2).above();
        var meat=home.south(2).above();
        level.setBlockAndUpdate(bread,plate.defaultBlockState());
        level.setBlockAndUpdate(meat,plate.defaultBlockState());
        IronPlateBlock.add(level,bread,Food.BREAD,2);
        IronPlateBlock.add(level,meat,Food.ROAST,1);
        data.setResidentHunger(resident.getUUID(),5);
        h.startSequence().thenWaitUntil(()->{
            check(data.residentHunger(resident.getUUID())==13
                    &&IronPlateBlock.food(level.getBlockState(bread))==Food.EMPTY
                    &&IronPlateBlock.food(level.getBlockState(meat))==Food.EMPTY,"resident did not finish the food across both plates");
        }).thenExecute(()->IronPlateBlock.add(level,bread,Food.CAKE,1))
                .thenIdle(100).thenExecute(()->{
                    check(data.residentHunger(resident.getUUID())==13,"resident made an unnecessary repeat trip");
                    br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 12010);
                }).thenWaitUntil(()->check(data.residentHunger(resident.getUUID())==16
                        &&level.getBlockState(bread).getValue(IronPlateBlock.PORTIONS)==6,"resident did not eat again at dusk"))
                .thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/garrison_meal", maxTicks=500)
    public static void garrison_soldier_eats_at_half_hunger_and_runs_to_the_same_post(GameTestHelper h) {
        var area=new br.com.kraftcity.test.IsolatedGameTestArea(h,new BlockPos(49152,0,49152));
        var origin=h.absolutePos(new BlockPos(5,2,5)).offset(area.offset);
        area.include(origin.east(18));
        area.whenReady(h,()->exerciseGarrisonMeal(h,area,origin));
    }

    private static void exerciseGarrisonMeal(GameTestHelper h,br.com.kraftcity.test.IsolatedGameTestArea area,BlockPos origin){
        var level=h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
        level.setWeatherParameters(10000,0,false,false);
        level.setRainLevel(0);
        level.setThunderLevel(0);
        var home=home(h,origin);
        var data=ResidenceData.get(level);
        var soldier=br.com.kraftcity.test.IsolatedGameTestArea.spawnVillager(h,new BlockPos(5,3,6),area.offset);
        soldier.setAge(0);
        check(data.link(level,home,soldier).equals("ok"),"Garrison residence link");
        var plate=home.west(2).above();
        level.setBlockAndUpdate(plate,ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
        IronPlateBlock.add(level,plate,Food.CAKE,1);
        var post=home.east(9);
        level.setBlockAndUpdate(post,WorkModule.PROFESSIONAL.get(Profession.SOLDIER).get().defaultBlockState());
        var station=((WorkBlockEntity)level.getBlockEntity(post)).station();
        var boss=WorkerActor.get(level,new GameProfile(UUID.randomUUID(),"MealGuard"));
        boss.setPos(Vec3.atBottomCenterOf(post.south().above()));
        soldier.setPos(Vec3.atBottomCenterOf(post.above()));
        station.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,64));
        check(Employment.hire(boss,station,soldier.getUUID(),Profession.SOLDIER).equals("ok"),"soldier fixture");
        station.military.putString("mode","GUARD");
        station.military.store("player", net.minecraft.core.UUIDUtil.CODEC,boss.getUUID());
        data.setResidentHunger(soldier.getUUID(),7);
        h.startSequence().thenWaitUntil(()->check(ResidentialMeals.eating(soldier),"garrison did not suspend its job at "
                +soldier.position()+", hunger="+data.residentHunger(soldier.getUUID())+" station="+station.military
                +" safety="+br.com.kraftcity.military.Military.mealIsSafe(level,station,soldier)
                +" path="+VillagerResidenceEvents.findApproach(level,plate,soldier,data.owner(soldier.getUUID())::contains)
                +" ai="+!soldier.isNoAi()+" onGround="+soldier.onGround()+" tags="+soldier.getPersistentData()))
                .thenWaitUntil(()->check(data.residentHunger(soldier.getUUID())==16
                        &&level.getBlockState(plate).getValue(IronPlateBlock.PORTIONS)==5,"garrison did not eat two cake slices at "+soldier.position()
                        +" hunger="+data.residentHunger(soldier.getUUID())+" state="+level.getBlockState(plate)+" time="+level.getDayTime()))
                .thenWaitUntil(()->{
                    check(soldier.distanceToSqr(Vec3.atBottomCenterOf(post.above()))<.35,"soldier did not return to its post");
                    check(br.com.kraftcity.military.Military.mode(station)==br.com.kraftcity.military.Military.Mode.GUARD
                            &&boss.getUUID().equals(station.military.read("player", net.minecraft.core.UUIDUtil.CODEC).orElseThrow()),"garrison settings changed");
                }).thenExecute(()->{soldier.discard();area.release();}).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/residential_nine_unemployed", maxTicks=1450)
    public static void nine_residents_use_the_only_unemployed_courier_for_fragments_and_all_three_foods(GameTestHelper h) {
        completeResidentialRound(h, false);
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/residential_nine_employed", maxTicks=1450)
    public static void nine_employed_residents_use_the_first_registered_courier_for_fragments_and_all_three_foods(GameTestHelper h) {
        completeResidentialRound(h, true);
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/kc177_resident_courier_return",maxTicks=450)
    public static void breeder_keeps_a_deferred_cake_and_walks_back_to_work(GameTestHelper h) {
        var level=h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
        level.setWeatherParameters(10000,0,false,false);
        level.setRainLevel(0);
        level.setThunderLevel(0);
        var home=home(h);
        var worker=resident(h,home,0);
        var post=home.east(12).south(2);
        level.setBlockAndUpdate(post,WorkModule.PROFESSIONAL.get(Profession.BREEDER).get().defaultBlockState());
        var station=((WorkBlockEntity)level.getBlockEntity(post)).station();
        var player=WorkerActor.get(level,new GameProfile(UUID.randomUUID(),"CourierReturnTest"));
        worker.setPos(Vec3.atBottomCenterOf(post.above()));
        player.setPos(worker.position());
        station.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,64));
        check(Employment.hire(player,station,worker.getUUID(),Profession.BREEDER).equals("ok"),"hire breeder");
        worker.setPos(Vec3.atBottomCenterOf(home.west(2).above()));
        var delivery=new CompoundTag();
        delivery.putLong("anchor",home.asLong());
        delivery.putLong("table",home.west(3).above().asLong());
        delivery.putLong("started",level.getGameTime());
        delivery.putString("meal","CAKE");
        delivery.putBoolean("returning",true);
        var cargo=new net.minecraft.nbt.ListTag();
        cargo.add(br.com.kraftcity.persistence.ItemStackNbt.write(new ItemStack(Items.CAKE)));
        delivery.put("cargo",cargo);
        worker.getPersistentData().put("kraftcity_residential_meal_delivery",delivery);
        var residence=ResidenceData.get(level).owner(worker.getUUID());
        residence.mealCourier=worker.getUUID();
        check(!ResidentialMeals.tick(level,worker)&&!ResidentialMeals.ownsNavigation(worker)
                &&residence.mealCourier==null,"removed table retained authority over the worker");
        check(br.com.kraftcity.industry.ProfessionalReturn.pending(station,worker),
                "cancelled delivery did not register the worker's return");
        h.startSequence().thenWaitUntil(()->{
            check(br.com.kraftcity.industry.IndustrialWork.area(level,station).contains(worker.position())
                    &&!br.com.kraftcity.industry.ProfessionalReturn.pending(station,worker),
                    "breeder did not walk back to the same post: "+worker.position());
            var remainder=worker.getPersistentData().getCompoundOrEmpty("kraftcity_residential_meal_stock")
                    .getListOrEmpty("CAKE");
            check(remainder.size()==1&&br.com.kraftcity.persistence.ItemStackNbt.read(remainder.getCompoundOrEmpty(0)).is(Items.CAKE)
                    &&br.com.kraftcity.persistence.ItemStackNbt.read(remainder.getCompoundOrEmpty(0)).getCount()==1&&station.worker.equals(worker.getUUID()),
                    "deferred delivery lost the cake or employment");
        }).thenExecute(()->worker.setNoAi(true)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/kc177_meal_plate_recovery",maxTicks=450)
    public static void refused_plate_does_not_restart_the_same_courier_trip(GameTestHelper h) {
        var level=h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1200);
        level.setWeatherParameters(10000,0,false,false);
        level.setRainLevel(0);
        level.setThunderLevel(0);
        var home=home(h);
        var worker=resident(h,home,0);
        var oldPlate=home.south(2).above();
        var newPlate=home.south(2).west(2).above();
        var plate=ResidenciasDosAldeoes.IRON_PLATE.get();
        level.setBlockAndUpdate(oldPlate,plate.defaultBlockState());
        var delivery=new CompoundTag();
        delivery.putLong("anchor",home.asLong());
        delivery.putLong("table",oldPlate.asLong());
        delivery.putLong("started",level.getGameTime());
        delivery.putString("meal","CAKE");
        delivery.putBoolean("returning",true);
        var cargo=new net.minecraft.nbt.ListTag();
        cargo.add(br.com.kraftcity.persistence.ItemStackNbt.write(new ItemStack(Items.CAKE)));
        delivery.put("cargo",cargo);
        worker.getPersistentData().put("kraftcity_residential_meal_delivery",delivery);
        var residence=ResidenceData.get(level).owner(worker.getUUID());
        residence.mealCourier=worker.getUUID();
        var blocked=new RefuseCourierPlate(level,oldPlate,worker.getUUID());
        var plateListener = br.com.kraftcity.test.ForgeFixtures.veto(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock.class, blocked::deny);
        try {
            check(!ResidentialMeals.tick(level,worker)&&blocked.refused&&!ResidentialMeals.ownsNavigation(worker),
                    "the protection did not defer a physically reachable plate");
        } finally {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(plateListener);
        }
        h.startSequence().thenIdle(130).thenExecute(()->{
            check(residence.mealCourier==null&&IronPlateBlock.food(level.getBlockState(oldPlate))==Food.EMPTY,
                    "courier was immediately assigned the same refused plate");
            level.setBlockAndUpdate(newPlate,plate.defaultBlockState());
        }).thenWaitUntil(()->{
            check(IronPlateBlock.food(level.getBlockState(newPlate))==Food.CAKE
                    &&level.getBlockState(newPlate).getValue(IronPlateBlock.PORTIONS)==7
                    &&level.getBlockState(oldPlate).getValue(IronPlateBlock.PORTIONS)==0,
                    "courier did not deliver exactly one deferred cake to the alternate plate");
            var stock=worker.getPersistentData().getCompoundOrEmpty("kraftcity_residential_meal_stock");
            check(stock.getListOrEmpty("CAKE").isEmpty(),"deferred cake was duplicated");
        }).thenExecute(()->worker.setNoAi(true)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/lower_slab_meal", maxTicks=220)
    public static void resident_eats_from_a_real_iron_plate_placed_on_a_bottom_slab(GameTestHelper h) {
        var level = h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 6500);
        level.setWeatherParameters(10000, 0, false, false);
        var home = home(h);
        var plate = home.offset(2, 2, -1);
        var support = plate.below();
        var slab = Blocks.OAK_SLAB.defaultBlockState();
        level.setBlockAndUpdate(support, slab);
        var block = ResidenciasDosAldeoes.IRON_PLATE.get();
        var actor = WorkerActor.get(level, new GameProfile(UUID.randomUUID(), "SlabPlate"));
        var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
        actor.setPos(Vec3.atBottomCenterOf(support.south()));
        var item = new ItemStack(block);
        actor.setItemInHand(hand, item);
        var hit = new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(support),
                Direction.UP, support, false);
        var use = new net.minecraft.world.item.context.UseOnContext(actor, hand, hit);
        check(item.useOn(use).consumesAction(), "Player could not place the plate on the bottom slab");
        var placed = level.getBlockState(plate);
        check(placed.is(block) && placed.getValue(IronPlateBlock.LOWER_SLAB)
            && placed.getShape(level, plate).min(Direction.Axis.Y) == -.5, "Plate does not sit on the lower surface");
        check(IronPlateBlock.add(level, plate, Food.ROAST, 5) == 5, "Could not supply the plate");
        var diner = resident(h, home, -1);
        var data = ResidenceData.get(level);
        data.setResidentHunger(diner.getUUID(), 7);
        h.startSequence().thenWaitUntil(() ->
            check(data.residentHunger(diner.getUUID()) == 16, "Resident did not eat from the bottom slab"))
            .thenExecute(() -> {
                check(IronPlateBlock.bites(level.getBlockState(plate)) == 4
                    && MealReservations.current(level, diner) == null, "Meal used the wrong portions or retained a reservation");
                level.setBlockAndUpdate(support, slab.setValue(SlabBlock.TYPE, SlabType.TOP));
                var raised = level.getBlockState(plate);
                check(raised.is(block) && !raised.getValue(IronPlateBlock.LOWER_SLAB)
                    && IronPlateBlock.bites(raised) == 4, "Raising the support discarded food or retained a low plate");
            }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/kc177_meal_plate_recovery",maxTicks=120)
    public static void courier_steps_into_reach_of_a_plate_on_a_slab(GameTestHelper h) {
        var level=h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1200);
        level.setWeatherParameters(10000,0,false,false);
        var home=home(h);
        var worker=resident(h,home,0);
        var pos=home.south(2).above(2);
        var feet=pos.east().below();
        level.setBlockAndUpdate(pos.below(), Blocks.OAK_SLAB.defaultBlockState());
        level.setBlockAndUpdate(pos,ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
        worker.setPos(Vec3.atBottomCenterOf(feet).add(.53,0,0));
        var initial=worker.position();
        var delivery=new CompoundTag();
        delivery.putLong("anchor",home.asLong());
        delivery.putLong("table",pos.asLong());
        delivery.putLong("feet",feet.asLong());
        delivery.putLong("placement_feet",feet.asLong());
        delivery.putLong("started", level.getGameTime());
        delivery.putString("meal","CAKE");
        delivery.putBoolean("returning",true);
        var cake=new net.minecraft.nbt.ListTag();
        cake.add(br.com.kraftcity.persistence.ItemStackNbt.write(new ItemStack(Items.CAKE)));
        delivery.put("cargo",cake);
        worker.getPersistentData().put("kraftcity_residential_meal_delivery",delivery);
        var residence=ResidenceData.get(level).owner(worker.getUUID());
        residence.mealCourier=worker.getUUID();
        h.startSequence().thenWaitUntil(()->{
            var state=level.getBlockState(pos);
            check(IronPlateBlock.food(state)==Food.CAKE&&state.getValue(IronPlateBlock.PORTIONS)==7,
                    "courier reached the approach radius but never placed the cake: "+worker.position());
            check(worker.getX()<initial.x,"courier did not physically approach the plate");
            check(residence.mealCourier==null&&!worker.getPersistentData().contains("kraftcity_residential_meal_delivery"),
                    "plate delivery did not finish");
        }).thenExecute(()->worker.setNoAi(true)).thenSucceed();
    }

    public static final class RefuseCourierPlate {
        private final ServerLevel level;
        private final BlockPos plate;
        private final UUID worker;
        private boolean refused;

        RefuseCourierPlate(ServerLevel level, BlockPos plate, UUID worker) {
            this.level=level;
            this.plate=plate;
            this.worker=worker;
        }

        public boolean deny(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock event) {
            if (event.getLevel() != level || !event.getPos().equals(plate) || !event.getEntity().getUUID().equals(worker)) {
                return false;
            }
            refused = true;
            return true;
        }
    }

    private static void completeResidentialRound(GameTestHelper h, boolean allEmployed) {
        var level=h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
        level.setWeatherParameters(10000,0,false,false);
        var home=home(h);
        var anchor=(ResidentialAnchorBlockEntity)level.getBlockEntity(home);
        anchor.setDimensions(11, 11);
        var data=ResidenceData.get(level);
        var workers=new java.util.ArrayList<Villager>();
        var overflow=data.home(level,home.north(200));
        data.setSize(overflow,11);
        for(int index=0;index<9;index++)
            workers.add(resident(h,home,index,index<5?home:overflow.pos));
        // Reproduce a pre-capacity save with nine links at 11×11 instead of
        // creating new links above the current capacity.
        var saved=data.save(new CompoundTag());
        int tagType=net.minecraft.nbt.Tag.TAG_COMPOUND;
        var homes=saved.getListOrEmpty("homes");
        var legacy=homes.stream().map(CompoundTag.class::cast)
                .filter(tag->tag.getLongOr("pos", 0L)==home.asLong()).findFirst().orElseThrow();
        var extra=homes.stream().map(CompoundTag.class::cast)
                .filter(tag->tag.getLongOr("pos", 0L)==overflow.pos.asLong()).findFirst().orElseThrow();
        legacy.getListOrEmpty("residents").addAll(extra.getListOrEmpty("residents"));
        legacy.remove("height");
        homes.remove(extra);
        level.getServer().overworld().getDataStorage().set(ResidenceData.TYPE,ResidenceData.load(saved));
        data=ResidenceData.get(level);

        for(int index=0;index<9;index++){
            var worker=workers.get(index);
            if(index<8 || allEmployed){
                var post=home.offset(5+index,0,-3);
                level.setBlockAndUpdate(post,WorkModule.PROFESSIONAL.get(Profession.LUMBERJACK).get().defaultBlockState());
                var station=((WorkBlockEntity)level.getBlockEntity(post)).station();
                var boss=WorkerActor.get(level,new GameProfile(UUID.randomUUID(),"MealRound"));
                boss.setPos(Vec3.atBottomCenterOf(post.above()));
                worker.setPos(boss.position());
                station.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,64));
                check(Employment.hire(boss,station,worker.getUUID(),Profession.LUMBERJACK).equals("ok"),"resident hire "+index);
            }
            worker.setNoAi(index>0&&index<8);
        }
        var expected=workers.get(allEmployed?0:8);
        expected.setPos(Vec3.atBottomCenterOf(home.south().above()));
        var house=data.owner(expected.getUUID());
        check(house.residents.size()==9,"nine resident fixture");
        var plate=ResidenciasDosAldeoes.IRON_PLATE.get();
        var plates=new BlockPos[]{home.offset(-3,1,0),home.offset(-2,1,1),home.offset(-1,1,2)};
        for (var pos:plates) level.setBlockAndUpdate(pos,plate.defaultBlockState());

        var fragmentPos=home.north(3).above();
        level.setBlockAndUpdate(fragmentPos,Blocks.BARREL.defaultBlockState());
        var fragments=(BarrelBlockEntity)level.getBlockEntity(fragmentPos);
        br.com.residenciasaldeoes.block.ResidenceChestBinding.bind(anchor,fragments);
        var fragmentItem=ResidenciasDosAldeoes.EMERALD_FRAGMENT.get();
        anchor.setOutputItem(0,new ItemStack(fragmentItem,17));
        data.creditResidentFragments(expected.getUUID(),17);
        var bread=supplier(level,home.east(8),Profession.BAKER,new ItemStack(Items.BREAD,7));
        var roast=supplier(level,home.east(11),Profession.GRILL_COOK,new ItemStack(Items.COOKED_BEEF,5));
        var cake=supplier(level,home.east(14),Profession.CONFECTIONER,new ItemStack(Items.CAKE));
        check(workers.stream().filter(worker->EmploymentData.get(level).assigned(worker.getUUID())!=null).count()
            ==(allEmployed?9:8),"supplier residences replaced a fixture workstation");

        h.startSequence().thenWaitUntil(()->{
            check(VillagerResidenceEvents.deliveringFragments(expected),"expected resident did not take the fragment route");
            check(fragments.isEmpty(),"fragments transferred remotely");
        }).thenWaitUntil(()->check(fragments.countItem(fragmentItem)==17,"fragment transfer did not complete"))
          .thenWaitUntil(()->{
              check(house.mealCourier!=null&&house.mealCourier.equals(expected.getUUID()),"food and fragments used different residents");
          }).thenWaitUntil(()->{
              Food[] sequence={Food.BREAD,Food.ROAST,Food.CAKE};
              for(int index=0;index<plates.length;index++){
                  var state=level.getBlockState(plates[index]);
                  check(IronPlateBlock.food(state)==sequence[index]
                          &&state.getValue(IronPlateBlock.PORTIONS)==7,"waiting for plate "+index+" courier "+expected.position());
              }
              check(bread.isEmpty()&&roast.isEmpty()&&cake.isEmpty(),"supplier counts did not match the delivered portions");
          }).thenExecute(()->{
              IronPlateBlock.take(level,plates[0]);
              IronPlateBlock.take(level,plates[0]);
              bread.setItem(0,new ItemStack(Items.BREAD,5));
          }).thenWaitUntil(()->check(level.getBlockState(plates[0]).getValue(IronPlateBlock.PORTIONS)==7
                  &&bread.countItem(Items.BREAD)==3,"same-day top-up did not conserve existing bread"))
          .thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/off_meal_plate",maxTicks=160)
    public static void two_residents_step_off_the_same_plate_and_keep_their_food(GameTestHelper h) {
        var level=h.getLevel();
        var anchor=home(h);
        var plate=anchor.above().north(2);
        var first=resident(h,anchor,-1);
        var second=resident(h,anchor,1);
        level.setBlockAndUpdate(plate,ResidenciasDosAldeoes.BREAD_PLATE.get().defaultBlockState());
        for(var worker:java.util.List.of(first,second)){
            worker.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(plate).add(0,.22,0));
            worker.setOnGround(true);
        }
        h.startSequence().thenWaitUntil(()->check(
                    !first.blockPosition().atY(plate.getY()).equals(plate)
                    &&!second.blockPosition().atY(plate.getY()).equals(plate)
                    &&!first.blockPosition().equals(second.blockPosition()), "Two residents remained trapped on one plate"))
                .thenExecute(()->{
                    check(level.getBlockState(plate).is(ResidenciasDosAldeoes.BREAD_PLATE.get()),"Fleeing the plate consumed food");
                    first.discard();second.discard();
                }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/off_raised_meal_plate",maxTicks=160)
    public static void resident_steps_down_from_a_full_plate_on_a_block(GameTestHelper h) {
        var level=h.getLevel();
        var anchor=home(h);
        var plate=anchor.above(2).north(2);
        level.setBlockAndUpdate(plate.below(),Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(plate,ResidenciasDosAldeoes.BREAD_PLATE.get().defaultBlockState());
        var worker=resident(h,anchor,0);
        worker.setPos(Vec3.atBottomCenterOf(plate).add(0,.375,0));
        worker.setOnGround(true);
        h.startSequence().thenWaitUntil(()->check(worker.onGround() && worker.getY() < plate.getY()
                    && !worker.blockPosition().atY(plate.getY()).equals(plate),
                    "Resident remained trapped on the raised plate: "+worker.position()))
                .thenExecute(()-> {
                    check(level.getBlockState(plate).is(ResidenciasDosAldeoes.BREAD_PLATE.get()),"Plate lost its food");
                    worker.discard();
                }).thenSucceed();
    }

    private static BlockPos home(GameTestHelper h) {
        return home(h,h.absolutePos(new BlockPos(5,2,5)));
    }

    private static BlockPos home(GameTestHelper h,BlockPos home){
        var level=h.getLevel();
        for (var p : BlockPos.betweenClosed(home.offset(-5, 0, -5), home.offset(18, 0, 5))) {
            level.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
            int x = p.getX() - home.getX();
            int z = p.getZ() - home.getZ();
            if (x == -5 || x == 18 || z == -5 || z == 5) {
                level.setBlockAndUpdate(p.above(), Blocks.OAK_FENCE.defaultBlockState());
            }
        }
        level.setBlockAndUpdate(home, ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
        ((ResidentialAnchorBlockEntity) level.getBlockEntity(home)).setDimensions(7, 7);
        return home;
    }

    private static Villager resident(GameTestHelper h, BlockPos home, int offset) {
        return resident(h,home,offset,home);
    }

    private static Villager resident(GameTestHelper h, BlockPos home, int offset, BlockPos registration) {
        var resident = h.spawn(net.minecraft.world.entity.EntityType.VILLAGER, new BlockPos(5 + offset, 3, 5));
        resident.setAge(0);
        resident.setVillagerData(resident.getVillagerData().withProfession(resident.registryAccess(), net.minecraft.world.entity.npc.villager.VillagerProfession.NONE));
        resident.setPos(Vec3.atBottomCenterOf(home.south().east(offset).above()));
        check(ResidenceData.get(h.getLevel()).link(h.getLevel(), registration, resident).equals("ok"), "residential fixture link");
        return resident;
    }

    private static BarrelBlockEntity supplier(ServerLevel level, BlockPos post, Profession profession, ItemStack... stock) {
        level.setBlockAndUpdate(post, WorkModule.PROFESSIONAL.get(profession).get().defaultBlockState());
        EmploymentData.Station station = ((WorkBlockEntity) level.getBlockEntity(post)).station();
        var house = post.south(4);
        level.setBlockAndUpdate(house, ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
        var baker = net.minecraft.world.entity.EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        baker.setAge(0);
        baker.setNoAi(true);
        baker.setPos(Vec3.atBottomCenterOf(post.south().above()));
        level.addFreshEntity(baker);
        check(ResidenceData.get(level).link(level, house, baker).equals("ok"), "baker residence");
        var owner = WorkerActor.get(level, new GameProfile(UUID.randomUUID(), "ResidentialMealTest"));
        owner.setPos(baker.position());
        station.setItem(EmploymentData.PAYMENT, new ItemStack(Items.EMERALD, 30));
        check(Employment.hire(owner, station, baker.getUUID(), profession).equals("ok"), "supplier employment");
        var chest = post.north().above();
        level.setBlockAndUpdate(chest, Blocks.BARREL.defaultBlockState());
        var barrel = (BarrelBlockEntity) level.getBlockEntity(chest);
        var identity = UUID.randomUUID();
        br.com.kraftcity.persistence.KraftBlockMetadata.get(barrel).store("KraftCityDiscardIdentity", net.minecraft.core.UUIDUtil.CODEC, identity);
        station.industry.store("discard_binding_id", net.minecraft.core.UUIDUtil.CODEC, identity);
        station.industry.putLong("discard_binding_pos", chest.asLong());
        station.setChanged();
        for (int i = 0; i < stock.length; i++) barrel.setItem(i, stock[i]);
        return barrel;
    }

    private record ApartmentMeal(BlockPos home,BlockPos lowerFloor,Villager courier,List<BlockPos> plates,
                                 BarrelBlockEntity supplier,boolean[] ladderTrips){}

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_load_05",maxTicks=850)
    public static void five_residents_finish_a_concurrent_meal(GameTestHelper h){
        concurrentMeals(h,5);
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_load_10",maxTicks=850)
    public static void ten_residents_finish_concurrent_meals(GameTestHelper h){
        concurrentMeals(h,10);
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_load_15",maxTicks=850)
    public static void fifteen_residents_finish_concurrent_meals(GameTestHelper h){
        concurrentMeals(h,15);
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_load_30",maxTicks=850)
    public static void thirty_residents_finish_concurrent_meals(GameTestHelper h){
        concurrentMeals(h,30);
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_load_50",maxTicks=850)
    public static void fifty_residents_finish_concurrent_meals(GameTestHelper h){
        concurrentMeals(h,50);
    }

    private static void concurrentMeals(GameTestHelper h,int count){
        var level=h.getLevel();
        // Keep each load scenario outside the supply and residence range of every other fixture.
        var offset=new BlockPos(131072,0,131072+count*128);
        var area=new br.com.kraftcity.test.IsolatedGameTestArea(h,offset);
        var origin=h.absolutePos(new BlockPos(8,2,8)).offset(offset);
        var anchors=new ArrayList<BlockPos>();
        for(int i=0;i<count/5;i++){
            var anchor=origin.offset(i%4*16,0,i/4*16);
            anchors.add(anchor);
            for(int x:new int[]{-6,6})for(int z:new int[]{-6,6})area.include(anchor.offset(x,0,z));
        }
        area.whenReady(h,()->{
            br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
            level.setWeatherParameters(10000,0,false,false);
            var data=ResidenceData.get(level);
            var residents=new ArrayList<Villager>();
            var plates=new ArrayList<BlockPos>();
            for(var anchor:anchors){
                for(var tile:BlockPos.betweenClosed(anchor.offset(-5,0,-5),anchor.offset(5,0,5))){
                    level.setBlockAndUpdate(tile,Blocks.STONE.defaultBlockState());
                    if(Math.abs(tile.getX()-anchor.getX())==5||Math.abs(tile.getZ()-anchor.getZ())==5)
                        level.setBlockAndUpdate(tile.above(),Blocks.OAK_FENCE.defaultBlockState());
                }
                level.setBlockAndUpdate(anchor,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
                check(((ResidentialAnchorBlockEntity)level.getBlockEntity(anchor)).setDimensions(11,5),"meal load residence");
                for(var plate:List.of(anchor.offset(-3,1,-2),anchor.offset(0,1,-2),anchor.offset(3,1,-2))){
                    level.setBlockAndUpdate(plate,ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
                    IronPlateBlock.add(level,plate,Food.ROAST,5);
                    plates.add(plate);
                }
                for(int x=-2;x<=2;x++){
                    var villager=net.minecraft.world.entity.EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                    check(villager!=null,"meal load villager");
                    villager.setPos(Vec3.atBottomCenterOf(anchor.offset(x,1,2)));
                    villager.setPersistenceRequired();
                    check(level.addFreshEntity(villager)&&data.link(level,anchor,villager).equals("ok"),"meal load link");
                    data.setResidentHunger(villager.getUUID(),8);
                    residents.add(villager);
                }
            }
            // Five diners need two roast servings each, leaving eleven portions per home.
            var paths=new java.util.IdentityHashMap<Villager,net.minecraft.world.level.pathfinder.Path>();
            var observedPaths=new int[1];
            var peakReservations=new int[1];
            var tickNanos=new ArrayList<Long>();
            long start=level.getGameTime();
            var cpu=java.lang.management.ManagementFactory.getThreadMXBean();
            long firstCpu=cpu.getCurrentThreadCpuTime();
            var totals=new int[1];
            h.onEachTick(()->{
                int reservations=0;
                for(var villager:residents){
                    var path=villager.getNavigation().getPath();
                    if(path!=null&&!path.isDone()&&paths.put(villager,path)!=path)observedPaths[0]++;
                    if(MealReservations.current(level,villager)!=null)reservations++;
                }
                peakReservations[0]=Math.max(peakReservations[0],reservations);
                if(level.getGameTime()>start+20){
                    var server=level.getServer();
                    tickNanos.add(server.getTickTimesNanos()[(server.getTickCount()-1)%server.getTickTimesNanos().length]);
                }
                totals[0]=(int)residents.stream().filter(villager->data.residentHunger(villager.getUUID())==16).count();
            });
            h.succeedWhen(()->{
                if(totals[0]!=count){
                    var outstanding=residents.stream().filter(villager->data.residentHunger(villager.getUUID())<16)
                            .map(villager->villager.blockPosition()+" hunger="+data.residentHunger(villager.getUUID())
                                    +" age="+villager.tickCount+" eating="+ResidentialMeals.eating(villager))
                            .toList();
                    throw new GameTestAssertException(net.minecraft.network.chat.Component.literal("only "+totals[0]+"/"+count+" residents finished eating: "+outstanding), 0);
                }
                check(residents.stream().allMatch(villager->MealReservations.current(level,villager)==null),"meal load leaked a reservation");
                int remaining=plates.stream().mapToInt(plate->level.getBlockState(plate).getValue(IronPlateBlock.PORTIONS)).sum();
                check(remaining==11*anchors.size(),"meal load did not debit exactly two portions per resident, "
                    +"remaining="+remaining+", expected="+11*anchors.size()+", plates="+plates.stream()
                    .map(plate->IronPlateBlock.food(level.getBlockState(plate)).name()+"/"
                        + IronPlateBlock.bites(level.getBlockState(plate))).toList());
                tickNanos.sort(Long::compare);
                double mspt=tickNanos.stream().mapToLong(Long::longValue).average().orElse(0)/1_000_000;
                double p95=tickNanos.isEmpty()?0:tickNanos.get((tickNanos.size()-1)*95/100)/1_000_000.0;
                var report="KC_MEAL_LOAD residents=%d ticks=%d mspt=%.3f p95_mspt=%.3f server_thread_cpu_ms=%.1f paths_observed=%d peak_reservations=%d meals_completed=%d";
                com.mojang.logging.LogUtils.getLogger().info(String.format(java.util.Locale.ROOT,report,count,
                        level.getGameTime()-start,mspt,p95,(cpu.getCurrentThreadCpuTime()-firstCpu)/1_000_000.0,
                        observedPaths[0],peakReservations[0],totals[0]));
                residents.forEach(Villager::discard);
                area.release();
            });
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_elevated_bread",maxTicks=850)
    public static void courier_fills_apartment_plate_after_collecting_bread_downstairs(GameTestHelper h){
        var meal=apartmentMeal(h,5,0,1,Profession.BAKER,Items.BREAD,7,false);
        h.succeedWhen(()->checkApartmentMeal(h.getLevel(),meal,Food.BREAD));
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_upper_landing",maxTicks=1050)
    public static void courier_reaches_plate_above_the_anchor_landing(GameTestHelper h) {
        var level = h.getLevel();
        var meal = apartmentMeal(h, 10, 0, 1, Profession.BAKER, Items.BREAD, 7, false);
        var anchor = meal.home;
        var upperFloor = anchor.above(5);
        var plate = upperFloor.offset(-2, 1, -2);
        check(((ResidentialAnchorBlockEntity) level.getBlockEntity(anchor)).setHeight(10), "Tall area could not be configured");
        level.removeBlock(meal.plates.get(0), false);
        for (var tile : BlockPos.betweenClosed(upperFloor.offset(-4, 0, -3), upperFloor.offset(3, 0, 3)))
            level.setBlockAndUpdate(tile, Blocks.STONE.defaultBlockState());
        for (int y = 3; y <= 7; y++) {
            var ladder = anchor.east(4).above(y);
            level.setBlockAndUpdate(ladder.east(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(ladder, Blocks.LADDER.defaultBlockState().setValue(
                    net.minecraft.world.level.block.LadderBlock.FACING, Direction.WEST));
        }
        level.setBlockAndUpdate(plate, ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
        var served = new ApartmentMeal(anchor, meal.lowerFloor, meal.courier, List.of(plate), meal.supplier, meal.ladderTrips);
        h.succeedWhen(() -> checkApartmentMeal(level, served, Food.BREAD));
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_elevated_roast",maxTicks=1250)
    public static void unemployed_courier_fills_five_high_plates_with_only_roast(GameTestHelper h){
        var level=h.getLevel();
        var meal=apartmentMeal(h,20,4,5,Profession.GRILL_COOK,Items.COOKED_BEEF,25,false);
        // Same horizontal detection area, one block outside the vertical limit.
        var excluded=supplier(level,meal.home.east(13).below(27),Profession.BAKER,new ItemStack(Items.BREAD,7));
        check(excluded.getBlockPos().getY() == meal.home.getY() - 26, "fixture missed the Y-26 exclusion");
        var data=ResidenceData.get(level);
        h.startSequence().thenWaitUntil(()->{
            checkApartmentMeal(level,meal,Food.ROAST);
            check(excluded.countItem(Items.BREAD)==7,"bread at Y-26 was taken");
        }).thenExecute(()->data.setResidentHunger(meal.courier.getUUID(),8))
          .thenWaitUntil(()->check(data.residentHunger(meal.courier.getUUID())>8,"the resident could not eat the delivered roast"))
          .thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_food_at_new_boundary",maxTicks=1400)
    public static void courier_actually_retrieves_bread_at_minus_twenty_five_and_serves_the_plate(GameTestHelper h){
        var level=h.getLevel();
        var meal=apartmentMeal(h,31,5,1,Profession.BAKER,Items.BREAD,7,false);
        check(meal.supplier.getBlockPos().getY()==meal.home.getY()-25,"fixture missed the Y-25 boundary");
        var data=ResidenceData.get(level);
        h.startSequence().thenWaitUntil(()->checkApartmentMeal(level,meal,Food.BREAD))
                .thenExecute(()->data.setResidentHunger(meal.courier.getUUID(),8))
                .thenWaitUntil(()->check(data.residentHunger(meal.courier.getUUID())>8,
                        "the courier never ate the newly reachable bread"))
                .thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_food_upwards_at_boundary",maxTicks=1350)
    public static void a_three_block_high_home_gets_food_from_twenty_five_blocks_above(GameTestHelper h){
        var level=h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
        level.setWeatherParameters(10000,0,false,false);
        var anchor=home(h);
        check(((ResidentialAnchorBlockEntity)level.getBlockEntity(anchor)).setHeight(3),"independent home height");
        var plate=anchor.west(2).above();
        level.setBlockAndUpdate(plate,ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
        var platform=anchor.above(24);
        for(var tile:BlockPos.betweenClosed(platform.offset(1,0,-3),platform.offset(14,0,4)))
            if(!tile.equals(platform.east(4)))level.setBlockAndUpdate(tile,Blocks.STONE.defaultBlockState());
        for(int y=1;y<=26;y++){
            var rung=anchor.east(4).above(y);
            level.setBlockAndUpdate(rung.east(),Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(rung,Blocks.LADDER.defaultBlockState().setValue(
                    net.minecraft.world.level.block.LadderBlock.FACING,Direction.WEST));
        }
        var stock=supplier(level,platform.east(10),Profession.GRILL_COOK,new ItemStack(Items.COOKED_BEEF,5));
        var courier=resident(h,anchor,0);
        var data=ResidenceData.get(level);
        data.setResidentHunger(courier.getUUID(),16);
        check(stock.getBlockPos().getY()==anchor.getY()+25,"upper supplier boundary");
        h.succeedWhen(()->{
            check(stock.isEmpty()&&IronPlateBlock.food(level.getBlockState(plate))==Food.ROAST
                    &&level.getBlockState(plate).getValue(IronPlateBlock.PORTIONS)==7,
                    "courier failed to complete the upper trip: "+courier.position());
            check(!ResidentialMeals.ownsNavigation(courier)&&data.owner(courier.getUUID()).mealCourier==null,
                    "completed trip retained navigation or a reservation");
            courier.discard();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_loaded_courier_cargo",maxTicks=1050)
    public static void an_unloaded_courier_resumes_with_exactly_the_saved_cargo(GameTestHelper h){
        var level=h.getLevel();
        var meal=apartmentMeal(h,10,0,1,Profession.BAKER,Items.BREAD,7,false);
        var saved=new CompoundTag();
        var loaded=new Villager[1];
        var id=meal.courier.getUUID();
        var delivery="kraftcity_residential_meal_delivery";
        h.startSequence().thenWaitUntil(()->{
            var job=meal.courier.getPersistentData().getCompoundOrEmpty(delivery);
            check(meal.supplier.isEmpty()&&job.getBooleanOr("returning", false)&&meal.courier.getY()>meal.lowerFloor.getY()+4
                    &&meal.courier.getY()<meal.home.getY(),"waiting to save while the courier is ascending with bread");
        }).thenExecute(()->{
            saved.merge(br.com.kraftcity.test.ForgeFixtures.saveEntity(meal.courier));
            // Older saves can contain a trip started long before the route became usable.
            saved.getCompoundOrEmpty(br.com.kraftcity.persistence.KraftEntityMetadata.NATIVE_KEY).getCompoundOrEmpty(delivery).putLong("started",level.getGameTime()-2395);
            meal.courier.remove(net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK);
            br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 13600);
        }).thenIdle(12).thenExecute(()->{
            check(level.getEntity(id)==null,"original courier was not unloaded");
            loaded[0]=net.minecraft.world.entity.EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            check(loaded[0]!=null,"could not restore courier");
            br.com.kraftcity.test.ForgeFixtures.loadEntity(loaded[0], saved);
            check(level.addFreshEntity(loaded[0])&&loaded[0].getUUID().equals(id),"courier did not restore its identity");
            check(ResidenceData.get(level).owner(id).mealCourier.equals(id),"saved house lost the courier assignment");
            check(loaded[0].getPersistentData().getCompoundOrEmpty(delivery).getListOrEmpty("cargo").size()==1,"cargo did not persist");
            br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 24000);
        }).thenWaitUntil(()->{
            var plate=level.getBlockState(meal.plates.get(0));
            check(IronPlateBlock.food(plate)==Food.BREAD&&plate.getValue(IronPlateBlock.PORTIONS)==7,
                    "loaded courier has not delivered the exact stock: "+loaded[0].position());
            check(ResidenceData.get(level).owner(id).mealCourier==null
                    &&!loaded[0].getPersistentData().contains(delivery),"restored job did not finish");
            check(meal.supplier.isEmpty()&&loaded[0].getPersistentData().getCompoundOrEmpty("kraftcity_residential_meal_stock").isEmpty(),
                    "bread was duplicated during restore");
        }).thenExecute(()->loaded[0].discard()).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_elevated_diner",maxTicks=1200)
    public static void a_hungry_collector_eats_upstairs_then_walks_back_and_collects_an_item(GameTestHelper h){
        var level=h.getLevel();
        var meal=apartmentMeal(h,12,0,1,Profession.BAKER,Items.BREAD,0,true,true);
        var worker=meal.courier;
        var data=ResidenceData.get(level);
        var station=EmploymentData.get(level).assigned(worker.getUUID());
        var plate=meal.plates.get(0);
        IronPlateBlock.add(level,plate,Food.ROAST,5);
        data.setResidentHunger(worker.getUUID(),7);
        var previous=new Vec3[]{worker.position()};
        var witnessed=new boolean[2];
        var drop=new net.minecraft.world.entity.item.ItemEntity[1];
        h.onEachTick(()->{
            var position=worker.position();
            check(position.distanceToSqr(previous[0])<1,"diner teleported in a vertical commute");
            if(level.getBlockState(worker.blockPosition()).is(Blocks.LADDER))
                witnessed[drop[0]==null?0:1]=true;
            previous[0]=position;
        });
        h.runAfterDelay(160,()->check(witnessed[0],"worker never started the ladder route to its plated meal"));
        h.startSequence().thenWaitUntil(()->{
            check(data.residentHunger(worker.getUUID())==16&&level.getBlockState(plate).getValue(IronPlateBlock.PORTIONS)==4,
                    "worker did not finish the upstairs meal: "+worker.position());
        }).thenExecute(()->{
            var cell=Vec3.atBottomCenterOf(station.pos.east().above());
            drop[0]=new net.minecraft.world.entity.item.ItemEntity(level,cell.x,cell.y,cell.z,new ItemStack(Items.BRICK));
            drop[0].setDeltaMovement(Vec3.ZERO);
            level.addFreshEntity(drop[0]);
        }).thenWaitUntil(()->{
            check(!drop[0].isAlive()&&station.countItem(Items.BRICK)==1,"worker failed to restart collection");
            check(witnessed[1]&&MealReservations.current(level,worker)==null,"return skipped the ladder or kept a plate claim");
        }).thenExecute(worker::discard).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_elevated_guard_return",maxTicks=950)
    public static void garrison_finishes_an_upstairs_meal_and_descends_to_guard(GameTestHelper h){
        var level=h.getLevel();
        var meal=apartmentMeal(h,12,0,1,Profession.BAKER,Items.BREAD,0,false);
        var soldier=meal.courier;
        var data=ResidenceData.get(level);
        var post=meal.lowerFloor.west(2).south(3);
        var apartment=soldier.position();
        var station=hireMealWorker(level,soldier,post,Profession.SOLDIER);
        soldier.setPos(apartment);
        station.military.putString("mode","GUARD");
        var plate=meal.plates.get(0);
        IronPlateBlock.add(level,plate,Food.CAKE,1);
        data.setResidentHunger(soldier.getUUID(),7);
        h.startSequence().thenWaitUntil(()->{
            check(data.residentHunger(soldier.getUUID())==16&&level.getBlockState(plate).getValue(IronPlateBlock.PORTIONS)==5,
                    "waiting for the guard to finish its upstairs meal "+soldier.position());
        }).thenWaitUntil(()->{
            var military=br.com.kraftcity.military.Military.mode(station);
            check(soldier.distanceToSqr(Vec3.atBottomCenterOf(post.above()))<.35&&military==br.com.kraftcity.military.Military.Mode.GUARD,
                    "waiting for the same garrison post after the meal: "+soldier.position()+" "+station.military);
            check(meal.ladderTrips[1]&&MealReservations.current(level,soldier)==null,
                    "The guard skipped the ladder or retained the meal claim");
        }).thenExecute(soldier::discard).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_off_duty_hunger",maxTicks=550)
    public static void off_duty_guard_eats_with_a_stale_target_and_keeps_the_same_bed(GameTestHelper h){
        var level=h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, VillagerResidenceEvents.NIGHT_START+100);
        level.setWeatherParameters(10000,0,false,false);
        var home=home(h);
        var soldier=resident(h,home,0);
        var station=hireMealWorker(level,soldier,home.east(11),Profession.SOLDIER);
        station.military.putString("mode","GUARD");
        station.military.putBoolean("resting",true);
        station.military.store("target", net.minecraft.core.UUIDUtil.CODEC,UUID.randomUUID());
        var foot=home.north(2).above();
        var bed=foot.east();
        var bedState=br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.FACING,Direction.EAST);
        level.setBlockAndUpdate(foot,bedState);
        level.setBlockAndUpdate(bed,bedState.setValue(net.minecraft.world.level.block.BedBlock.PART,
                net.minecraft.world.level.block.state.properties.BedPart.HEAD));
        var plate=home.west(2).above();
        level.setBlockAndUpdate(plate,ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
        IronPlateBlock.add(level,plate,Food.BREAD,7);
        var data=ResidenceData.get(level);
        data.setResidentHunger(soldier.getUUID(),7);
        h.startSequence().thenWaitUntil(()->check(ResidentialMeals.eating(soldier),"the stale guard target prevented a night meal"))
            .thenWaitUntil(()->{
                check(data.residentHunger(soldier.getUUID())==16,"the guard did not finish eating");
                check(level.getBlockState(plate).getValue(IronPlateBlock.PORTIONS)==2,"the guard did not consume exactly five bites");
                check(MealReservations.diner(level,plate)==null,"the full guard still reserves the plate");
            })
            .thenWaitUntil(()->check(soldier.getSleepingPos().filter(bed::equals).isPresent(),"the guard did not continue to the bed"))
            .thenExecute(()->data.setResidentHunger(soldier.getUUID(),7))
            .thenWaitUntil(()->check(!soldier.isSleeping()&&data.residentHunger(soldier.getUUID())==11,
                    "the hungry guard did not wake and eat the remaining two portions"))
            .thenWaitUntil(()->check(soldier.getSleepingPos().filter(bed::equals).isPresent()
                    &&data.bedClaim(soldier.getUUID()).bed().equals(bed),"the guard lost its bed after the second meal"))
            .thenExecute(soldier::discard).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_upper_door_at_night",maxTicks=700)
    public static void breeder_crosses_upper_door_after_climbing_to_the_edge_of_its_home(GameTestHelper h){
        var level=h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, VillagerResidenceEvents.NIGHT_START+100);
        level.setWeatherParameters(10000,0,false,false);
        var ground=h.absolutePos(new BlockPos(5,2,5));
        var anchor=ground.above(5);
        for(var tile:BlockPos.betweenClosed(anchor.offset(-3,0,-3),anchor.offset(4,0,3)))
            level.setBlockAndUpdate(tile,Blocks.STONE.defaultBlockState());
        for(var tile:BlockPos.betweenClosed(ground.offset(4,0,-3),ground.offset(15,0,3)))
            level.setBlockAndUpdate(tile,Blocks.STONE.defaultBlockState());
        for(int step=1;step<=5;step++)
            level.setBlockAndUpdate(ground.east(10-step).above(step-1),Blocks.OAK_STAIRS.defaultBlockState().setValue(
                    net.minecraft.world.level.block.StairBlock.FACING,Direction.WEST));
        for(int z=-3;z<=3;z++)for(int y=1;y<=2;y++)
            level.setBlockAndUpdate(anchor.offset(3,y,z),Blocks.OAK_PLANKS.defaultBlockState());
        var door=anchor.east(3).above();
        var lower=Blocks.OAK_DOOR.defaultBlockState().setValue(net.minecraft.world.level.block.DoorBlock.FACING,Direction.EAST);
        level.setBlockAndUpdate(door,lower);
        level.setBlockAndUpdate(door.above(),lower.setValue(net.minecraft.world.level.block.DoorBlock.HALF,
                net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        level.setBlockAndUpdate(anchor,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
        check(((ResidentialAnchorBlockEntity)level.getBlockEntity(anchor)).setDimensions(9,3),"upper residence fixture");
        var foot=anchor.north(2).above();
        var bed=foot.east();
        var bedState=br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.FACING,Direction.EAST);
        level.setBlockAndUpdate(foot,bedState);
        level.setBlockAndUpdate(bed,bedState.setValue(net.minecraft.world.level.block.BedBlock.PART,
                net.minecraft.world.level.block.state.properties.BedPart.HEAD));
        var worker=resident(h,anchor,0);
        var post=ground.east(12);
        hireMealWorker(level,worker,post,Profession.BREEDER);
        var data=ResidenceData.get(level);
        data.setResidentHunger(worker.getUUID(),16);
        check(data.reserveBed(worker.getUUID(),level.dimension(),anchor,bed),"fixture bed claim");
        var observed=new boolean[2];
        h.onEachTick(()->{
            observed[0]|=worker.getY()>ground.getY()+2&&worker.getY()<anchor.getY()+1;
            observed[1]|=level.getBlockState(door).getValue(net.minecraft.world.level.block.DoorBlock.OPEN);
        });
        h.startSequence().thenWaitUntil(()->{
            check(worker.isSleeping()&&worker.getSleepingPos().filter(bed::equals).isPresent(),
                    "the breeder did not reach its assigned bed after climbing: "+worker.position()+" "+worker.getPersistentData());
            check(observed[0]&&observed[1],"the breeder bypassed the stairs or the upper door");
        }).thenExecute(worker::discard).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_meal_progress",maxTicks=40)
    public static void stationary_meal_claim_expires_and_progress_renews_only_its_own_claim(GameTestHelper h){
        var level=h.getLevel();
        var home=home(h);
        var diner=resident(h,home,0);
        var other=resident(h,home,1);
        var task=new CompoundTag();
        var first=MealReservations.request(level,diner,home,task);
        var second=MealReservations.request(level,other,home,new CompoundTag());
        first.use(home.west().above(),home.above());
        second.use(home.east().above(),home.east(2).above());
        long now=level.getGameTime();
        check(first.makingProgress(diner,now)&&second.makingProgress(other,now),"a fresh claim expired");
        diner.setPos(diner.position().add(1,0,0));
        check(first.makingProgress(diner,now+140),"walking failed to renew the claim");
        check(!second.makingProgress(other,now+160),"stationary claim did not expire");
        check(first.makingProgress(diner,now+160),"expiration affected another claim");
        first.recordProgress(diner,now+290);
        check(first.makingProgress(diner,now+301),"a bite did not renew the claim");
        diner.discard();
        other.discard();
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_guard_meal_open_exit",maxTicks=600)
    public static void garrison_leaves_meal_through_open_exit_when_a_gate_is_unreachable(GameTestHelper h) {
        var level = h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
        level.setWeatherParameters(10000, 0, false, false);
        var home = home(h);
        var gate = home.offset(-4, 4, 0);
        level.setBlockAndUpdate(gate, Blocks.OAK_FENCE_GATE.defaultBlockState()
                .setValue(net.minecraft.world.level.block.FenceGateBlock.FACING, Direction.WEST));
        level.setBlockAndUpdate(gate.west(2).below(), Blocks.STONE.defaultBlockState());
        var plate = home.west(2).above();
        level.setBlockAndUpdate(plate, ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
        IronPlateBlock.add(level, plate, Food.CAKE, 1);
        var soldier = resident(h, home, 0);
        var post = home.east(12);
        var station = hireMealWorker(level, soldier, post, Profession.SOLDIER);
        station.military.putString("mode", "GUARD");
        h.startSequence().thenWaitUntil(() -> {
            check(ResidenceData.get(level).residentHunger(soldier.getUUID()) == ResidentHunger.MAX
                    && level.getBlockState(plate).getValue(IronPlateBlock.PORTIONS) == 5,
                    "guard never reached fullness at the plate");
            check(MealReservations.current(level, soldier) == null, "finished guard kept a meal reservation");
        }).thenWaitUntil(() -> {
            check(soldier.distanceToSqr(Vec3.atBottomCenterOf(post.above())) < .35,
                    "guard did not take the open route after eating: " + soldier.position() + " " + station.military);
            check(!level.getBlockState(gate).getValue(net.minecraft.world.level.block.FenceGateBlock.OPEN),
                    "inaccessible gate should be left closed");
        }).thenExecute(soldier::discard).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_reloaded_meal_owner",maxTicks=300)
    public static void full_resident_releases_legacy_meal_focus_and_returns_to_work(GameTestHelper h) {
        var level = h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
        level.setWeatherParameters(10000, 0, false, false);
        var home = home(h);
        var worker = resident(h, home, 0);
        var post = home.east(12);
        var station = hireMealWorker(level, worker, post, Profession.COLLECTOR);
        var feet = home.west().above();
        var plate = feet.west();
        level.setBlockAndUpdate(plate, ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
        IronPlateBlock.add(level, plate, Food.BREAD, 7);
        worker.setPos(Vec3.atBottomCenterOf(feet));
        var data = ResidenceData.get(level);
        data.setResidentHunger(worker.getUUID(), ResidentHunger.MAX);
        var task = new CompoundTag();
        task.putLong("anchor", home.asLong());
        task.putLong("block", plate.asLong());
        task.putLong("feet", feet.asLong());
        worker.getPersistentData().put("kraftcity_residential_meal_eating", task);
        var gaze = net.minecraft.world.entity.ai.memory.MemoryModuleType.LOOK_TARGET;
        worker.getBrain().setMemory(gaze, new net.minecraft.world.entity.ai.behavior.BlockPosTracker(plate));
        worker.getLookControl().setLookAt(Vec3.atCenterOf(plate));

        ResidentialMeals.tick(level, worker);
        check(!ResidentialMeals.ownsNavigation(worker) && MealReservations.current(level, worker) == null,
                "a full resident still owns a meal");
        check(!worker.getBrain().hasMemoryValue(gaze) && !worker.getLookControl().isLookingAtTarget(),
                "legacy meal focus still points at the plate");
        check(br.com.kraftcity.industry.ProfessionalReturn.pending(station, worker),
                "a stale committed destination must yield a return to the existing post");
        check(level.getBlockState(plate).getValue(IronPlateBlock.PORTIONS) == 7, "full resident consumed additional food");
        h.startSequence().thenWaitUntil(() -> check(worker.distanceToSqr(Vec3.atCenterOf(post)) < 9,
                "resident did not resume work after yielding the legacy meal")).thenExecute(worker::discard).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/residential_meal_emergency_handoff", maxTicks=40)
    public static void a_stale_full_meal_does_not_erase_panic_movement_or_focus(GameTestHelper h) {
        var level = h.getLevel();
        var home = home(h);
        var resident = resident(h, home, 0);
        var plate = home.west(2).above();
        var escape = home.east(6).above();
        var tags = resident.getPersistentData();
        var task = new CompoundTag();
        task.putBoolean("committed", true);
        task.putLong("block", plate.asLong());
        task.putLong("feet", plate.east().asLong());
        tags.put("kraftcity_residential_meal_eating", task);
        MealReservations.request(level, resident, home, task).use(plate, plate.east());
        var brain = resident.getBrain();
        var hostile = net.minecraft.world.entity.ai.memory.MemoryModuleType.NEAREST_HOSTILE;
        var looking = net.minecraft.world.entity.ai.memory.MemoryModuleType.LOOK_TARGET;
        var walking = net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET;
        var escapeLook = new net.minecraft.world.entity.ai.behavior.BlockPosTracker(escape);
        var zombie = h.spawn(net.minecraft.world.entity.EntityType.ZOMBIE,new BlockPos(4,3,5));
        zombie.setNoAi(true);
        brain.setMemory(hostile, zombie);
        check(brain.hasMemoryValue(hostile), "hostile fixture was not registered in the resident's brain");
        brain.setMemory(looking, escapeLook);
        brain.setMemory(walking, new net.minecraft.world.entity.ai.memory.WalkTarget(escape, .7F, 0));
        resident.getLookControl().setLookAt(Vec3.atCenterOf(escape));
        resident.getMoveControl().setWantedPosition(escape.getX(), escape.getY(), escape.getZ(), .7);
        ResidenceData.get(level).setResidentHunger(resident.getUUID(), ResidentHunger.MAX);

        ResidentialMeals.releaseSatiatedMeal(level, resident);
        check(!ResidentialMeals.eating(resident) && MealReservations.diner(level, plate) == null,
                "panic could not release the old plate reservation");
        check(brain.getMemory(looking).orElseThrow() == escapeLook && resident.getLookControl().isLookingAtTarget(),
                "an unrelated emergency gaze was cleared by the meal");
        check(brain.hasMemoryValue(walking) && resident.getMoveControl().getSpeedModifier() == .7,
                "an unrelated emergency movement was cleared by the meal");
        zombie.discard();
        resident.discard();
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_meal_near_ladder_landing",maxTicks=470)
    public static void hungry_resident_replans_from_the_last_two_rungs_and_eats(GameTestHelper h){
        var level=h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
        level.setWeatherParameters(10000,0,false,false);
        var anchor=home(h,h.absolutePos(new BlockPos(7,14,7)));
        var shaft=anchor.east(4);
        level.removeBlock(shaft,false);
        for(int y=-4;y<=2;y++){
            var rung=shaft.above(y);
            level.setBlockAndUpdate(rung.east(),Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(rung,Blocks.LADDER.defaultBlockState().setValue(
                    net.minecraft.world.level.block.LadderBlock.FACING,Direction.WEST));
        }
        var plate=anchor.offset(1,1,2);
        level.setBlockAndUpdate(plate,ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
        IronPlateBlock.add(level,plate,Food.ROAST,5);
        var villager=resident(h,anchor,0);
        villager.setPos(Vec3.atBottomCenterOf(shaft.below()));
        villager.setDeltaMovement(Vec3.ZERO);
        var data=ResidenceData.get(level);
        data.setResidentHunger(villager.getUUID(),8);
        var previous=new Vec3[]{villager.position()};
        h.onEachTick(()->{
            check(villager.position().distanceToSqr(previous[0])<1,"resident bypassed the upper landing");
            previous[0]=villager.position();
        });
        h.succeedWhen(()->{
            check(data.residentHunger(villager.getUUID())==16,"resident never completed the last rungs to dinner: "+villager.position());
            check(level.getBlockState(plate).getValue(IronPlateBlock.PORTIONS)==5&&MealReservations.current(level,villager)==null,
                    "meal from the upper landing left a reservation or failed to debit the plate");
            villager.discard();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_meal_seat_index",maxTicks=40)
    public static void meal_seats_move_and_release_their_column_in_the_same_tick(GameTestHelper h) {
        var level=h.getLevel();
        var home=home(h);
        var diner=resident(h,home,0);
        var observer=resident(h,home,1);
        var state=new CompoundTag();
        diner.getPersistentData().put("kraftcity_residential_meal_eating",state);
        var position=home.west().above();
        var plate=position.west();
        var ticket=MealReservations.request(level,diner,home,state);
        ticket.use(plate,position);
        check(MealReservations.positionTaken(level,observer,position)
                &&MealReservations.positionTaken(level,observer,position.above())
                &&MealReservations.positionTaken(level,observer,position.below()),"Seat needs its one-block vertical clearance");
        check(!MealReservations.positionTaken(level,observer,position.above(2))
                &&!MealReservations.positionTaken(level,diner,position),"Seat blocked another floor or its own resident");
        var waiting=position.east(2);
        ticket.use(null,waiting);
        check(!MealReservations.positionTaken(level,observer,position)&&MealReservations.positionTaken(level,observer,waiting),
                "Moving to the wait position did not move the reservation immediately");
        MealReservations.release(level,diner);
        check(!MealReservations.positionTaken(level,observer,waiting),"Released seat still blocks navigation in the same tick");
        MealReservations.request(level,diner,home,state).use(plate,position);
        MealReservations.request(level,diner,home,state).use(null,waiting);
        check(!MealReservations.positionTaken(level,observer,position),"Replacing a ticket kept the stale seat");
        diner.discard();
        h.runAfterDelay(1,()->{
            check(!MealReservations.positionTaken(level,observer,waiting),"Removed resident left a seat indexed");
            observer.discard();
            h.succeed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_courier_handoff",maxTicks=1300)
    public static void a_resident_trapped_in_a_room_does_not_prevent_seven_plates_being_served(GameTestHelper h){
        var level=h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
        level.setWeatherParameters(10000,0,false,false);
        var anchor=home(h);
        check(((ResidentialAnchorBlockEntity)level.getBlockEntity(anchor)).setDimensions(15,7),"seven-plate house");
        var stuck=resident(h,anchor,0);
        var substitute=resident(h,anchor,1);
        var booth=anchor.offset(-3,1,-2);
        for(var direction:Direction.Plane.HORIZONTAL){
            level.setBlockAndUpdate(booth.relative(direction),Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(booth.relative(direction).above(),Blocks.STONE.defaultBlockState());
        }
        level.setBlockAndUpdate(booth.above(2),Blocks.STONE.defaultBlockState());
        stuck.setPos(Vec3.atBottomCenterOf(booth));
        var data=ResidenceData.get(level);
        data.setResidentHunger(stuck.getUUID(),16);
        data.setResidentHunger(substitute.getUUID(),16);
        var plates=List.of(anchor.offset(-2,1,3),anchor.offset(0,1,3),anchor.offset(2,1,3),
                anchor.offset(4,1,3),anchor.offset(4,1,1),anchor.offset(4,1,-1),anchor.offset(2,1,-3));
        for(var plate:plates)level.setBlockAndUpdate(plate,ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
        var barrel=supplier(level,anchor.east(12),Profession.BAKER,new ItemStack(Items.BREAD,49));
        var tookTrip=new boolean[1];
        h.onEachTick(()->tookTrip[0]|=substitute.getUUID().equals(data.owner(substitute.getUUID()).mealCourier));
        h.runAfterDelay(165,()->check(tookTrip[0],"an unreachable first resident prevented an available courier taking the job"));
        h.startSequence().thenWaitUntil(()->check(tookTrip[0],"waiting for the available courier"))
                .thenWaitUntil(()->{
                    check(barrel.isEmpty(),"courier never collected the bread");
                    for(var plate:plates){
                        var state=level.getBlockState(plate);
                        check(IronPlateBlock.food(state)==Food.BREAD&&state.getValue(IronPlateBlock.PORTIONS)==7,
                                "courier left a plate unserved at "+plate);
                    }
                    check(data.owner(substitute.getUUID()).mealCourier==null,"completed courier kept its reservation");
                    check(stuck.blockPosition().equals(booth),"inaccessible courier escaped unexpectedly");
                }).thenExecute(()->List.of(stuck,substitute).forEach(Villager::discard)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_elevated_employed",maxTicks=1500)
    public static void first_employed_courier_delivers_cake_and_resumes_work_from_tall_apartment(GameTestHelper h){
        var level=h.getLevel();
        var meal=apartmentMeal(h,45,29,2,Profession.CONFECTIONER,Items.CAKE,2,true);
        var station=EmploymentData.get(level).assigned(meal.courier.getUUID());
        var drop=new net.minecraft.world.entity.item.ItemEntity[1];
        h.startSequence().thenWaitUntil(()->checkApartmentMeal(level,meal,Food.CAKE)).thenExecute(()->{
            var cell=Vec3.atBottomCenterOf(station.pos.east().above());
            drop[0]=new net.minecraft.world.entity.item.ItemEntity(level,cell.x,cell.y,cell.z,new ItemStack(Items.BRICK));
            drop[0].setDeltaMovement(Vec3.ZERO);
            level.addFreshEntity(drop[0]);
        }).thenWaitUntil(()->{
            check(!drop[0].isAlive()&&station.countItem(Items.BRICK)==1,
                    "employed courier did not resume collection: "+meal.courier.position());
            check(br.com.kraftcity.industry.IndustrialWork.area(level,station).contains(meal.courier.position())
                    && !br.com.kraftcity.industry.ProfessionalReturn.pending(station,meal.courier),
                    "courier did not complete the return to its workplace");
            meal.courier.setNoAi(true);
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_elevated_pause",maxTicks=1450)
    public static void upstairs_courier_keeps_cargo_when_dusk_interrupts_the_ladder_trip(GameTestHelper h){
        var level=h.getLevel();
        var meal=apartmentMeal(h,61,47,1,Profession.BAKER,Items.BREAD,7,false);
        h.startSequence().thenWaitUntil(()->check(meal.supplier.isEmpty(),"no bread collected before dusk"))
          .thenExecute(()->br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 13500)).thenIdle(75).thenExecute(()->{
              var delivery=meal.courier.getPersistentData().getCompoundOrEmpty("kraftcity_residential_meal_delivery");
              var cargo=delivery.getListOrEmpty("cargo");
              check(delivery.getBooleanOr("paused", false)&&cargo.stream().mapToInt(entry->br.com.kraftcity.persistence.ItemStackNbt.read((CompoundTag)entry).getCount()).sum()==7,
                      "night discarded the interrupted meal cargo");
              br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 25000);
          }).thenWaitUntil(()->checkApartmentMeal(level,meal,Food.BREAD)).thenExecute(()->{
              var plate=meal.plates.get(0);
              for(int portion=0;portion<7;portion++)check(IronPlateBlock.take(level,plate)==Food.BREAD,"plate lost a portion");
              meal.supplier.setItem(0,new ItemStack(Items.BREAD,7));
              meal.ladderTrips[0]=meal.ladderTrips[1]=false;
              br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 49000);
          }).thenWaitUntil(()->checkApartmentMeal(level,meal,Food.BREAD)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_sunset_tables_and_sleep",maxTicks=990)
    public static void sunset_courier_fills_five_plates_then_eats_and_sleeps(GameTestHelper h){
        var level=h.getLevel();
        var meal=apartmentMeal(h,12,4,5,Profession.GRILL_COOK,Items.COOKED_BEEF,25,false);
        var foot=meal.home.north(2).above();
        var bed=foot.east();
        var state=br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.FACING,Direction.EAST);
        level.setBlockAndUpdate(foot,state);
        level.setBlockAndUpdate(bed,state.setValue(net.minecraft.world.level.block.BedBlock.PART,
                net.minecraft.world.level.block.state.properties.BedPart.HEAD));
        var data=ResidenceData.get(level);
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, VillagerResidenceEvents.SUNSET);
        h.startSequence().thenWaitUntil(()->checkApartmentMeal(level,meal,Food.ROAST))
            .thenExecute(()->{
                check(VillagerResidenceEvents.sunsetHours(level.getDayTime()),"The courier filled the plates outside Sunset");
                data.setResidentHunger(meal.courier.getUUID(),12);
            }).thenWaitUntil(()->{
                check(data.residentHunger(meal.courier.getUUID())==16&&!ResidentialMeals.eating(meal.courier),
                    "The courier did not finish the Sunset meal");
            }).thenExecute(()->{
                check(!meal.courier.isSleeping()&&VillagerResidenceEvents.sunsetHours(level.getDayTime()),
                    "Sleeping began before Night or hunger was handled too late");
                for(var table:meal.plates)check(MealReservations.diner(level,table)==null,"A dinner claim remained after fullness");
                br.com.kraftcity.test.ForgeFixtures.setDayTime(level, VillagerResidenceEvents.NIGHT_START);
            }).thenWaitUntil(()->check(meal.courier.isSleeping()&&meal.courier.getSleepingPos().orElseThrow().equals(bed),
                "The courier did not sleep in the assigned residential bed"))
            .thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_elevated_blocked_ladder",maxTicks=1050)
    public static void blocked_ladder_keeps_supplier_stock_until_the_route_reopens(GameTestHelper h){
        var level=h.getLevel();
        var meal=apartmentMeal(h,12,0,1,Profession.BAKER,Items.BREAD,7,false);
        var gap=meal.home.east(4).below(4);
        var ladder=level.getBlockState(gap);
        level.removeBlock(gap,false);
        h.startSequence().thenIdle(180).thenExecute(()->{
            check(meal.supplier.countItem(Items.BREAD)==7,"bread left the supplier across a blocked ladder");
            check(IronPlateBlock.food(level.getBlockState(meal.plates.get(0)))==Food.EMPTY,"plate filled across a blocked ladder");
            level.setBlockAndUpdate(gap,ladder);
        }).thenWaitUntil(()->checkApartmentMeal(level,meal,Food.BREAD)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_meal_staircase",maxTicks=850)
    public static void food_courier_crosses_an_apartment_door_and_a_narrow_staircase(GameTestHelper h){
        var level=h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
        level.setWeatherParameters(10000,0,false,false);
        var ground=h.absolutePos(new BlockPos(5,2,5));
        var anchor=ground.above(5);
        for(var p:BlockPos.betweenClosed(ground.offset(9,0,-3),ground.offset(17,0,5)))
            level.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
        for(var p:BlockPos.betweenClosed(anchor.offset(-3,0,-2),anchor.offset(3,0,2)))
            level.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
        for(int step=0;step<5;step++){
            var stair=ground.offset(4+step,4-step,0);
            level.setBlockAndUpdate(stair,Blocks.OAK_STAIRS.defaultBlockState().setValue(
                    net.minecraft.world.level.block.StairBlock.FACING,Direction.WEST));
            for(var side:List.of(stair.north(),stair.south())){
                level.setBlockAndUpdate(side,Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(side.above(),Blocks.OAK_FENCE.defaultBlockState());
            }
        }
        var doorway=anchor.east(3).above();
        var door=Blocks.OAK_DOOR.defaultBlockState().setValue(net.minecraft.world.level.block.DoorBlock.FACING,Direction.EAST);
        level.setBlockAndUpdate(doorway,door);
        level.setBlockAndUpdate(doorway.above(),door.setValue(net.minecraft.world.level.block.DoorBlock.HALF,
                net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        level.setBlockAndUpdate(anchor,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
        check(((ResidentialAnchorBlockEntity)level.getBlockEntity(anchor)).setDimensions(7, 7),"stair apartment size");
        var courier=resident(h,anchor,0);
        var plate=anchor.west(2).above();
        level.setBlockAndUpdate(plate,ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
        var stock=supplier(level,ground.east(13),Profession.BAKER,new ItemStack(Items.BREAD,3));
        var usedDoor=new boolean[2];
        h.onEachTick(()->{
            if(courier.blockPosition().equals(doorway)
                    &&level.getBlockState(doorway).getValue(net.minecraft.world.level.block.DoorBlock.OPEN))
                usedDoor[stock.isEmpty()?1:0]=true;
        });
        h.succeedWhen(()->{
            var served=level.getBlockState(plate);
            check(IronPlateBlock.food(served)==Food.BREAD&&served.getValue(IronPlateBlock.PORTIONS)==3,
                    "partial supplier stock did not reach the plate via the staircase, courier="+courier.position());
            check(stock.isEmpty()&&usedDoor[0]&&usedDoor[1],"courier did not cross through the open door on both legs");
        });
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=650,
        environment="residenciasaldeoes:batch/residential_basement_return")
    public static void breeder_climbs_out_of_a_basement_and_resumes_milking(GameTestHelper h) {
        var level = h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 3500);
        level.setWeatherParameters(10000, 0, false, false);
        var street = h.absolutePos(new BlockPos(5, 16, 5));
        var shaft = street.offset(2, 0, 2);
        for (var tile : BlockPos.betweenClosed(street.offset(-4, 0, -4), street.offset(17, 0, 5))) {
            if (!tile.equals(shaft)) level.setBlockAndUpdate(tile, Blocks.STONE.defaultBlockState());
        }
        for (var tile : BlockPos.betweenClosed(street.offset(-4, -4, -4), street.offset(4, -4, 5))) {
            level.setBlockAndUpdate(tile, Blocks.STONE.defaultBlockState());
        }
        for (int depth = 0; depth < 4; depth++) {
            var rung = shaft.below(depth);
            level.setBlockAndUpdate(rung.east(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(rung, Blocks.LADDER.defaultBlockState()
                .setValue(net.minecraft.world.level.block.LadderBlock.FACING, Direction.WEST));
        }
        var anchor = street;
        level.setBlockAndUpdate(anchor, ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
        check(((ResidentialAnchorBlockEntity) level.getBlockEntity(anchor)).setDimensions(9, 7),
            "basement residence bounds");
        var worker = resident(h, anchor, 0);
        var post = street.east(12);
        var station = hireMealWorker(level, worker, post, Profession.BREEDER);
        check(br.com.kraftcity.industry.HerdQuotas.adjust(level, station,
            br.com.kraftcity.industry.HerdQuotas.Species.COW, 1), "one cow in the breeder quota");
        station.setItem(0, new ItemStack(Items.BUCKET));
        var cow = EntityType.COW.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        cow.setPos(Vec3.atBottomCenterOf(post.east(2).above()));
        cow.setNoAi(true);
        check(level.addFreshEntity(cow), "could not spawn fixture cow");
        worker.setPos(Vec3.atBottomCenterOf(shaft.west(2).below(3)));
        worker.setOnGround(true);
        ResidenceData.get(level).setResidentHunger(worker.getUUID(), 16);
        br.com.kraftcity.industry.ProfessionalReturn.completedResidentialTrip(level, worker);
        check(br.com.kraftcity.industry.ProfessionalReturn.pending(station, worker), "saved return task");
        Vec3[] previous = { worker.position() };
        boolean[] climbed = { false };
        h.onEachTick(() -> {
            check(previous[0].distanceToSqr(worker.position()) < 1, "breeder teleported out of the basement");
            previous[0] = worker.position();
            var feet = worker.blockPosition();
            climbed[0] |= feet.getY() == street.getY() - 2 && level.getBlockState(feet).is(Blocks.LADDER);
        });
        h.startSequence().thenWaitUntil(() -> {
            check(station.countItem(Items.MILK_BUCKET) == 1 && cow.isAlive(),
                "breeder did not resume milking after exiting the basement: " + worker.position());
            check(climbed[0] && !br.com.kraftcity.industry.ProfessionalReturn.pending(station, worker),
                "basement ladder or work return did not finish");
        }).thenExecute(() -> { worker.discard(); cow.discard(); }).thenSucceed();
    }

    private static ApartmentMeal apartmentMeal(GameTestHelper h,int height,int landing,int plateCount,Profession source,
                                                net.minecraft.world.item.Item item,int amount,boolean employed){
        return apartmentMeal(h,height,landing,plateCount,source,item,amount,employed,false);
    }

    private static ApartmentMeal apartmentMeal(GameTestHelper h,int height,int landing,int plateCount,Profession source,
                                                net.minecraft.world.item.Item item,int amount,boolean employed,boolean atWork){
        var level=h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
        level.setWeatherParameters(10000,0,false,false);
        var base=h.absolutePos(new BlockPos(5,2,5));
        var anchor=base.above(height);
        var floor=base.above(landing);
        for(var tile:BlockPos.betweenClosed(floor.offset(-4,0,-4),floor.offset(16,0,5)))
            level.setBlockAndUpdate(tile,Blocks.STONE.defaultBlockState());
        for(var tile:BlockPos.betweenClosed(anchor.offset(-4,0,-3),anchor.offset(3,0,3)))
            level.setBlockAndUpdate(tile,Blocks.STONE.defaultBlockState());
        for(int y=1;y<=height+2;y++){
            var ladder=base.east(4).above(y);
            level.setBlockAndUpdate(ladder.east(),Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(ladder,Blocks.LADDER.defaultBlockState().setValue(
                    net.minecraft.world.level.block.LadderBlock.FACING,Direction.WEST));
        }
        level.setBlockAndUpdate(anchor,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
        check(((ResidentialAnchorBlockEntity)level.getBlockEntity(anchor)).setDimensions(7, 7),"apartment size");
        var courier=resident(h,anchor,0);
        if(employed){
            var post=floor.west(2).south(3);
            hireMealWorker(level,courier,post,Profession.COLLECTOR);
            ResidenceData.get(level).setResidentHunger(courier.getUUID(),8);
            courier.setPos(Vec3.atBottomCenterOf(atWork?post.east().above():anchor.south().above()));
            var coworker=resident(h,anchor,1);
            hireMealWorker(level,coworker,floor.west(3).south(3),Profession.LUMBERJACK);
            coworker.setPos(Vec3.atBottomCenterOf(anchor.east().south().above()));
            ResidenceData.get(level).setResidentHunger(coworker.getUUID(),16);
        }
        ResidenceData.get(level).setResidentHunger(courier.getUUID(),16);
        var plates=List.of(anchor.offset(-2,1,-2),anchor.offset(-2,1,0),anchor.offset(-2,1,2),
                anchor.offset(0,1,2),anchor.offset(2,1,2)).subList(0,plateCount);
        for(var plate:plates)level.setBlockAndUpdate(plate,ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
        var stacks=new ArrayList<ItemStack>();
        for(int remaining=amount;remaining>0;){
            int size=Math.min(remaining,item.getDefaultInstance().getMaxStackSize());
            stacks.add(new ItemStack(item,size));
            remaining-=size;
        }
        var stock=supplier(level,floor.east(9),source,stacks.toArray(ItemStack[]::new));
        var position=new Vec3[]{courier.position()};
        var ladderTrips=new boolean[2];
        h.onEachTick(()->{
            var at=courier.position();
            // Vanilla positions the body in the bed when the walk has already reached its approach.
            if(!courier.isSleeping())check(at.distanceToSqr(position[0])<1,"courier jumped from "+position[0]+" to "+at);
            var selected=ResidenceData.get(level).owner(courier.getUUID()).mealCourier;
            check(selected==null||selected.equals(courier.getUUID()),"the wrong resident took the food job");
            if(level.getBlockState(courier.blockPosition()).is(Blocks.LADDER)
                    &&at.y>floor.getY()+2&&at.y<anchor.getY()-1)
                ladderTrips[stock.isEmpty()?1:0]=true;
            position[0]=at;
        });
        return new ApartmentMeal(anchor,floor,courier,plates,stock,ladderTrips);
    }

    private static void checkApartmentMeal(ServerLevel level,ApartmentMeal meal,Food food){
        for(var plate:meal.plates){
            var state=level.getBlockState(plate);
            check(state.is(ResidenciasDosAldeoes.IRON_PLATE.get())&&IronPlateBlock.food(state)==food
                    &&state.getValue(IronPlateBlock.PORTIONS)==7,"upstairs plate "+plate+" remained incomplete, courier="
                    +meal.courier.position()+", cargo state="+meal.courier.getPersistentData());
        }
        check(meal.ladderTrips[0]&&meal.ladderTrips[1],"courier did not traverse the ladder in both directions");
        check(meal.supplier.isEmpty(),"delivered items were not debited from the supplier");
        check(ResidenceData.get(level).owner(meal.courier.getUUID()).mealCourier==null,"finished trip retained the courier");
    }

    private static void check(boolean condition, String description) {
        if (!condition) throw new GameTestAssertException(net.minecraft.network.chat.Component.literal(description), 0);
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/residential_ladder_at_home_boundary",maxTicks=450)
    public static void breeder_finishes_a_ladder_route_that_enters_the_residential_bounds_before_the_exit(GameTestHelper h) {
        var level=h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, VillagerResidenceEvents.NIGHT_START+100);
        level.setWeatherParameters(10000,0,false,false);
        var ground=h.absolutePos(new BlockPos(5,2,5));
        var anchor=ground.above(5);
        var shaft=ground.east(3);
        for(var tile:BlockPos.betweenClosed(ground.offset(-3,0,-4),ground.offset(11,0,4)))
            level.setBlockAndUpdate(tile,Blocks.STONE.defaultBlockState());
        for(var tile:BlockPos.betweenClosed(anchor.offset(-4,0,-4),anchor.offset(4,0,4)))
            if(!tile.equals(shaft.above(5)))level.setBlockAndUpdate(tile,Blocks.STONE.defaultBlockState());
        for(int height=1;height<=6;height++){
            var rung=shaft.above(height);
            level.setBlockAndUpdate(rung.east(),Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(rung,Blocks.LADDER.defaultBlockState().setValue(
                    net.minecraft.world.level.block.LadderBlock.FACING,Direction.WEST));
        }
        level.setBlockAndUpdate(anchor,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
        check(((ResidentialAnchorBlockEntity)level.getBlockEntity(anchor)).setDimensions(9,3),"ladder residence fixture");
        var foot=anchor.north(2).above();
        var bed=foot.east();
        var bedState=br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.FACING,Direction.EAST);
        level.setBlockAndUpdate(foot,bedState);
        level.setBlockAndUpdate(bed,bedState.setValue(net.minecraft.world.level.block.BedBlock.PART,
                net.minecraft.world.level.block.state.properties.BedPart.HEAD));
        var worker=resident(h,anchor,0);
        hireMealWorker(level,worker,ground.east(10),Profession.BREEDER);
        worker.setPos(Vec3.atBottomCenterOf(shaft.west().above()));
        var data=ResidenceData.get(level);
        data.setResidentHunger(worker.getUUID(),16);
        check(data.reserveBed(worker.getUUID(),level.dimension(),anchor,bed),"fixture bed claim");
        var approach=anchor.east(2).above();
        check(br.com.kraftcity.employment.ResidentialLadderRoute.start(level,worker,approach,.85),"reachable interior ladder exit");
        var climbed=new boolean[1];
        h.onEachTick(()->climbed[0]|=worker.getY()>ground.getY()+2
                &&br.com.kraftcity.employment.ResidentialLadderRoute.active(worker));
        h.startSequence().thenWaitUntil(()->{
            check(worker.isSleeping()&&worker.getSleepingPos().filter(bed::equals).isPresent(),
                    "the breeder stopped before the ladder exit: "+worker.position()
                            +" active ladder: "+br.com.kraftcity.employment.ResidentialLadderRoute.active(worker));
            check(climbed[0],"the breeder did not climb the ladder");
            check(!br.com.kraftcity.employment.ResidentialLadderRoute.active(worker),
                    "the resident retained control of its ladder after reaching the bed");
        }).thenExecute(worker::discard).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=520, environment="residenciasaldeoes:batch/parity_meal_resume")
    public static void parity_displaced_diner_uses_another_seat_and_resumes_collection(GameTestHelper h) {
        var level = h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 3500);
        level.setWeatherParameters(10000, 0, false, false);
        var anchor = home(h);
        var worker = resident(h, anchor, 0);
        var post = anchor.east(8);
        var station = hireMealWorker(level, worker, post, Profession.COLLECTOR);
        worker.setPos(Vec3.atBottomCenterOf(post.east().above()));
        var table = anchor.west(2).above();
        level.setBlockAndUpdate(table, ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
        IronPlateBlock.add(level, table, Food.BREAD, 7);
        var data = ResidenceData.get(level);
        data.setResidentHunger(worker.getUUID(), 6);
        var blocked = new BlockPos[1];
        var drop = new net.minecraft.world.entity.item.ItemEntity(level, post.getX()+1.5, post.getY()+1,
                post.getZ()+.5, new ItemStack(Items.STICK, 3));
        h.startSequence().thenWaitUntil(() -> {
            var ticket = MealReservations.current(level, worker);
            check(ticket != null && table.equals(ticket.plate) && ticket.position != null, "The diner has not claimed the plate");
            var seat=ticket.position;
            check(worker.distanceToSqr(Vec3.atBottomCenterOf(seat)) > 1,
                    "The diner already occupies the seat before its route is obstructed");
            blocked[0]=seat;
        }).thenExecute(() -> level.setBlockAndUpdate(blocked[0], Blocks.STONE.defaultBlockState()))
                .thenWaitUntil(() -> check(data.residentHunger(worker.getUUID()) == 16
                        && level.getBlockState(table).getValue(IronPlateBlock.PORTIONS) == 2,
                        "The diner did not take five portions after the assigned seat was blocked"))
                .thenExecute(() -> level.addFreshEntity(drop))
                .thenWaitUntil(() -> check(!ResidentialMeals.eating(worker) && MealReservations.current(level, worker) == null
                        && !drop.isAlive() && station.countItem(Items.STICK) == 3,
                        "The resident did not release the meal claim and collect the physical item"))
                .thenSucceed();
    }
}
