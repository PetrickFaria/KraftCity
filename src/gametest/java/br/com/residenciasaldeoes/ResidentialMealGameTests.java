package br.com.residenciasaldeoes;

import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.WorkBlockEntity;
import br.com.kraftcity.employment.WorkModule;
import br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity;
import br.com.residenciasaldeoes.block.SharedPlateBlock;
import br.com.residenciasaldeoes.data.ResidenceData;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("residenciasaldeoes")
@PrefixGameTestTemplate(false)
public final class ResidentialMealGameTests {
    @GameTest(template = "empty", batch = "residential_food_rules", timeoutTicks = 40)
    public static void plates_and_vanilla_cake_share_seven_actual_portions(GameTestHelper h) {
        var level = h.getLevel();
        var food = h.absolutePos(new BlockPos(3, 3, 3));
        level.setBlockAndUpdate(food.below(), Blocks.STONE.defaultBlockState());
        for (var block : new Block[]{ResidenciasDosAldeoes.BREAD_PLATE.get(), ResidenciasDosAldeoes.ROAST_PLATE.get(), Blocks.CAKE}) {
            level.setBlockAndUpdate(food, block.defaultBlockState());
            if (block instanceof SharedPlateBlock) {
                var whole = Block.getDrops(level.getBlockState(food), level, food, null);
                check(whole.size() == 1 && whole.get(0).is(block.asItem()), "whole plate loot");
            }
            for (int bite = 0; bite < 7; bite++) {
                var state = level.getBlockState(food);
                check(state.is(block), "food disappeared before seven servings");
                check(ResidentialMeals.takePortion(level, food, state), "a real serving could not be consumed");
                if (block instanceof SharedPlateBlock && bite < 6) {
                    check(level.getBlockState(food).getValue(SharedPlateBlock.BITES) == bite + 1, "incorrect visual bite state");
                    check(Block.getDrops(level.getBlockState(food), level, food, null).isEmpty(),
                            "breaking a partly eaten plate would give a fresh one");
                }
            }
            check(level.isEmptyBlock(food) && !ResidentialMeals.takePortion(level, food, level.getBlockState(food)), "eighth serving available");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "residential_food_rules", timeoutTicks = 40)
    public static void hunger_migrates_persists_depletes_and_starvation_only_floors_its_own_damage(GameTestHelper h) {
        var level = h.getLevel();
        var home = home(h);
        var data = ResidenceData.get(level);
        var resident = resident(h, home, 0);
        resident.setNoAi(true);
        var id = resident.getUUID();
        check(data.residentHunger(id) == 20, "legacy resident did not start fed");
        resident.getPersistentData().putInt("kraftcity_resident_exertion", 5999);
        resident.tickCount = 20;
        ResidentHunger.tick(level, resident);
        check(data.residentHunger(id) == 19, "activity did not debit hunger");
        ResidentHunger.feed(data, resident);
        check(data.residentHunger(id) == 20, "feeding did not clamp at 20");
        data.setResidentHunger(id, 1);
        var restored = ResidenceData.load(data.save(new CompoundTag()));
        check(restored.residentHunger(id) == 1 && ResidentHunger.critical(level, resident), "hunger failed to survive save data");
        data.unlink(level, id);
        check(data.link(level, home, resident).equals("ok") && data.residentHunger(id) == 1, "relinking reset hunger");
        resident.setHealth(1.25F);
        resident.tickCount = 200;
        ResidentHunger.tick(level, resident);
        check(resident.getHealth() == 1 && resident.isAlive(), "starving did not stop at half a heart");
        resident.invulnerableTime = 0;
        resident.hurt(DamageSource.FALL, 3);
        check(!resident.isAlive(), "starvation protection blocked unrelated lethal damage");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "residential_food_delivery", timeoutTicks = 680)
    public static void resident_collects_from_two_bakers_places_on_lowest_safe_slab_and_shares(GameTestHelper h) {
        var level = h.getLevel();
        level.setDayTime(1000);
        level.setWeatherParameters(10000, 0, false, false);
        var home = home(h);
        var data = ResidenceData.get(level);
        var first = resident(h, home, 0);
        var second = resident(h, home, 1);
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
        check(!closer.isEmpty() && !farther.isEmpty(), "fixture supplier has no bread");
        h.startSequence().thenWaitUntil(() -> {
            check(data.owner(first.getUUID()).mealCourier != null, "no dawn courier");
            check(data.owner(first.getUUID()).mealCourier.equals(first.getUUID()), "residence order was ignored");
            check(closer.getItem(0).getCount() == 6 && farther.getItem(0).getCount() == 4, "food transferred before travel");
        }).thenWaitUntil(() -> {
            check(level.getBlockState(valid).is(ResidenciasDosAldeoes.BREAD_PLATE.get()), "plate not delivered to lowest valid slab; table="+valid+" first="+first.position()
                    +" home="+data.owner(first.getUUID()).mealTables+" residents="+first.getPersistentData()+" "+second.getPersistentData()
                    +" stock="+closer.countItem(Items.BREAD)+"/"+farther.countItem(Items.BREAD));
            check(closer.isEmpty() && farther.isEmpty(), "recipe did not use exactly ten bread from compatible suppliers");
            check(level.getBlockState(lowestBlocked).is(Blocks.POTTED_POPPY) && level.isEmptyBlock(higher) && level.isEmptyBlock(lowerInvalid),
                    "the worker selected an occupied, unsupported, or higher table");
            data.setResidentHunger(first.getUUID(), 12);
            data.setResidentHunger(second.getUUID(), 12);
        }).thenWaitUntil(() -> {
            check(data.residentHunger(first.getUUID()) == 16 && data.residentHunger(second.getUUID()) == 16,
                    "one or both residents did not physically eat: " + first.position() + " and "
                            + second.position() + ", hunger " + data.residentHunger(first.getUUID())
                            + " and " + data.residentHunger(second.getUUID()));
            check(level.getBlockState(valid).getValue(SharedPlateBlock.BITES) == 2, "residents did not share one serving count");
        }).thenSucceed();
    }

    @GameTest(template="empty",batch="residential_five_tables",timeoutTicks=145)
    public static void five_tables_keep_their_order_when_one_is_blocked_and_reopened(GameTestHelper h){
        var level=h.getLevel();
        level.setDayTime(1000);
        level.setWeatherParameters(10000,0,false,false);
        var home=home(h);
        var data=ResidenceData.get(level);
        var resident=resident(h,home,0);
        var tables=new BlockPos[]{home.offset(-2,1,-2),home.offset(-2,1,2),home.offset(1,1,-2),
                home.offset(-2,2,-1),home.offset(2,3,1)};
        var slab=Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE,SlabType.TOP);
        for(int index=tables.length-1;index>=0;index--)level.setBlockAndUpdate(tables[index].below(),slab);
        h.startSequence().thenWaitUntil(()->{
            var plan=data.owner(resident.getUUID()).mealTables;
            for(int index=0;index<tables.length;index++)
                check(plan.getInt(Long.toString(tables[index].asLong()))==index%3+1,"meal order at table "+index
                        +" target="+tables[index]+" plan="+plan+" resident="+resident.position());
        }).thenExecute(()->level.setBlockAndUpdate(tables[1],Blocks.POTTED_POPPY.defaultBlockState()))
                .thenIdle(65).thenExecute(()->{
                    var loaded=ResidenceData.load(data.save(new CompoundTag()));
                    var plan=loaded.owner(resident.getUUID()).mealTables;
                    for(int index=0;index<tables.length;index++)
                        check(plan.getInt(Long.toString(tables[index].asLong()))==index%3+1,"lost meal assignment "+index);
                }).thenSucceed();
    }

    @GameTest(template = "empty", batch = "residential_roast_delivery", timeoutTicks = 560)
    public static void roast_uses_five_compatible_mixed_meats_and_leaves_raw_meat(GameTestHelper h) {
        regionalDelivery(h, Profession.GRILL_COOK, ResidenciasDosAldeoes.ROAST_PLATE.get(),
                new ItemStack(Items.COOKED_BEEF, 2), new ItemStack(Items.COOKED_CHICKEN, 2),
                new ItemStack(Items.COOKED_PORKCHOP));
    }

    @GameTest(template = "empty", batch = "residential_cake_delivery", timeoutTicks = 560)
    public static void confectioner_supplies_one_ordinary_cake_and_resident_eats_it(GameTestHelper h) {
        regionalDelivery(h, Profession.CONFECTIONER, Blocks.CAKE, new ItemStack(Items.CAKE));
    }

    private static void regionalDelivery(GameTestHelper h, Profession profession, Block food, ItemStack... ingredients) {
        var level = h.getLevel();
        level.setDayTime(1000);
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
        var chest = supplier(level, home.east(12), profession, ingredients);
        chest.setItem(9, new ItemStack(Items.BEEF, 4));
        h.startSequence().thenWaitUntil(() -> {
            check(level.getBlockState(table).is(food), "correct food was not delivered; home="+data.owner(resident.getUUID()).mealTables+" courier="+resident.position()+" "+resident.getPersistentData());
            check(chest.getItem(9).getCount() == 4 && chest.getItem(9).is(Items.BEEF), "raw meat depleted");
            for (int slot = 0; slot < ingredients.length; slot++) {
                check(chest.getItem(slot).isEmpty(), "valid ingredient remained at the supplier");
            }
            data.setResidentHunger(resident.getUUID(), 12);
        }).thenWaitUntil(() -> check(data.residentHunger(resident.getUUID()) == 16, "resident did not consume a portion"))
                .thenSucceed();
    }

    @GameTest(template="empty",batch="stump_support",timeoutTicks=45)
    public static void all_nine_stumps_have_half_height_and_a_real_composite_support(GameTestHelper h){
        var level=h.getLevel();
        var pos=h.absolutePos(new BlockPos(4,4,4));
        var player=FakePlayerFactory.get(level,new GameProfile(UUID.randomUUID(),"StumpBuilder"));
        player.setPos(pos.getX()+1.5,pos.getY()+.5,pos.getZ()+.5);
        var crafting=new net.minecraft.world.inventory.CraftingContainer(player.inventoryMenu,2,2);
        for(var wood:java.util.List.of("oak","spruce","birch","jungle","acacia","dark_oak","mangrove","crimson","warped")){
            var stump=net.minecraft.core.Registry.BLOCK.get(new net.minecraft.resources.ResourceLocation("residenciasaldeoes",wood+"_stump"));
            var slab=net.minecraft.core.Registry.ITEM.get(new net.minecraft.resources.ResourceLocation("minecraft",wood+"_slab"));
            String logSuffix=wood.equals("crimson")||wood.equals("warped")?"_stem":"_log";
            var log=net.minecraft.core.Registry.ITEM.get(new net.minecraft.resources.ResourceLocation("minecraft",wood+logSuffix));
            var planks=net.minecraft.core.Registry.ITEM.get(new net.minecraft.resources.ResourceLocation("minecraft",wood+"_planks"));
            var recipes=level.getRecipeManager();
            var recipeType=net.minecraft.world.item.crafting.RecipeType.CRAFTING;
            crafting.setItem(0,new ItemStack(log));
            crafting.setItem(1,ItemStack.EMPTY);
            var normal=recipes.getRecipeFor(recipeType,crafting,level).orElseThrow().assemble(crafting);
            check(normal.is(planks)&&normal.getCount()==4,"stump conflicts with plank recipe "+wood);
            crafting.setItem(1,new ItemStack(log));
            var decoration=recipes.getRecipeFor(recipeType,crafting,level).orElseThrow().assemble(crafting);
            check(decoration.is(stump.asItem())&&decoration.getCount()==4,"stump crafting "+wood);
            level.setBlockAndUpdate(pos,stump.defaultBlockState());
            var state=level.getBlockState(pos);
            check(state.getCollisionShape(level,pos).bounds().getYsize()==.5,"invalid stump geometry "+wood);
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(slab));
            var top=new net.minecraft.world.phys.BlockHitResult(Vec3.atBottomCenterOf(pos).add(0,.5,0),net.minecraft.core.Direction.UP,pos,false);
            check(stump.use(state,level,pos,player,net.minecraft.world.InteractionHand.MAIN_HAND,top).consumesAction(),"slab attachment failed: "+wood);
            var table=level.getBlockState(pos);
            check(br.com.residenciasaldeoes.block.StumpBlock.isTable(table)
                    &&table.getCollisionShape(level,pos).bounds().getYsize()==1&&level.isEmptyBlock(pos.above()),"overlapping table "+wood);
            check(player.getMainHandItem().isEmpty(),"slab wasn't consumed");
            check(Blocks.CAKE.defaultBlockState().canSurvive(level,pos.above()),"table doesn't support food");
            var drops=Block.getDrops(table,level,pos,null);
            check(drops.stream().filter(stack->stack.is(slab)).mapToInt(ItemStack::getCount).sum()==1
                    &&drops.stream().filter(stack->stack.is(stump.asItem())).mapToInt(ItemStack::getCount).sum()==1,"stump or slab lost");
        }
        h.succeed();
    }

    @GameTest(template="empty",batch="residential_food_worker",timeoutTicks=420)
    public static void hungry_worker_eats_multiple_portions_and_retains_employment(GameTestHelper h){
        var level=h.getLevel();
        level.setDayTime(6500);
        level.setWeatherParameters(10000,0,false,false);
        var home=home(h);
        var data=ResidenceData.get(level);
        var worker=resident(h,home,0);
        var table=home.west(2).above();
        level.setBlockAndUpdate(table.below(),Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE,SlabType.TOP));
        level.setBlockAndUpdate(table,Blocks.CAKE.defaultBlockState());
        var post=home.east(7);
        level.setBlockAndUpdate(post,WorkModule.PROFESSIONAL.get(Profession.LUMBERJACK).get().defaultBlockState());
        var station=((WorkBlockEntity)level.getBlockEntity(post)).station();
        var boss=FakePlayerFactory.get(level,new GameProfile(UUID.randomUUID(),"HungryWorker"));
        boss.setPos(post.getX()+.5,post.getY()+1,post.getZ()+1.5);
        worker.setPos(boss.position());
        station.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,64));
        check(Employment.hire(boss,station,worker.getUUID(),Profession.LUMBERJACK).equals("ok"),"employment fixture");
        station.setItem(EmploymentData.TOOL,new ItemStack(Items.IRON_AXE));
        data.setResidentHunger(worker.getUUID(),4);
        h.startSequence().thenWaitUntil(()->{
            check(data.residentHunger(worker.getUUID())==16&&level.getBlockState(table).getValue(net.minecraft.world.level.block.CakeBlock.BITES)==3,
                    "worker did not complete three portions in one visit; hunger="+data.residentHunger(worker.getUUID())+" pos="+worker.position());
            check(EmploymentData.get(level).assigned(worker.getUUID())==station
                    &&station.getItem(EmploymentData.TOOL).is(Items.IRON_AXE),"employment changed during meal");
        }).thenWaitUntil(()->check(worker.distanceToSqr(Vec3.atCenterOf(post))<=9,"worker did not return after eating")).thenSucceed();
    }

    private static BlockPos home(GameTestHelper h) {
        var level = h.getLevel();
        var home = h.absolutePos(new BlockPos(5, 2, 5));
        for (var p : BlockPos.betweenClosed(home.offset(-5, 0, -5), home.offset(18, 0, 5))) {
            level.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
            int x = p.getX() - home.getX();
            int z = p.getZ() - home.getZ();
            if (x == -5 || x == 18 || z == -5 || z == 5) {
                level.setBlockAndUpdate(p.above(), Blocks.OAK_FENCE.defaultBlockState());
            }
        }
        level.setBlockAndUpdate(home, ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
        ((ResidentialAnchorBlockEntity) level.getBlockEntity(home)).setSize(7);
        return home;
    }

    private static Villager resident(GameTestHelper h, BlockPos home, int offset) {
        var resident = h.spawn(EntityType.VILLAGER, new BlockPos(5 + offset, 3, 5));
        resident.setAge(0);
        resident.setVillagerData(resident.getVillagerData().setProfession(net.minecraft.world.entity.npc.VillagerProfession.NONE));
        resident.setPos(Vec3.atBottomCenterOf(home.south().east(offset).above()));
        check(ResidenceData.get(h.getLevel()).link(h.getLevel(), home, resident).equals("ok"), "residential fixture link");
        return resident;
    }

    private static BarrelBlockEntity supplier(ServerLevel level, BlockPos post, Profession profession, ItemStack... stock) {
        level.setBlockAndUpdate(post, WorkModule.PROFESSIONAL.get(profession).get().defaultBlockState());
        EmploymentData.Station station = ((WorkBlockEntity) level.getBlockEntity(post)).station();
        var house = post.south(4);
        level.setBlockAndUpdate(house, ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
        var baker = EntityType.VILLAGER.create(level);
        baker.setAge(0);
        baker.setNoAi(true);
        baker.setPos(Vec3.atBottomCenterOf(post.south().above()));
        level.addFreshEntity(baker);
        check(ResidenceData.get(level).link(level, house, baker).equals("ok"), "baker residence");
        var owner = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "ResidentialMealTest"));
        owner.setPos(baker.position());
        station.setItem(EmploymentData.PAYMENT, new ItemStack(Items.EMERALD, 30));
        check(Employment.hire(owner, station, baker.getUUID(), profession).equals("ok"), "supplier employment");
        var chest = post.north().above();
        level.setBlockAndUpdate(chest, Blocks.BARREL.defaultBlockState());
        var barrel = (BarrelBlockEntity) level.getBlockEntity(chest);
        var identity = UUID.randomUUID();
        barrel.getPersistentData().putUUID("KraftCityDiscardIdentity", identity);
        station.industry.putUUID("discard_binding_id", identity);
        station.industry.putLong("discard_binding_pos", chest.asLong());
        station.setChanged();
        for (int i = 0; i < stock.length; i++) barrel.setItem(i, stock[i]);
        return barrel;
    }

    private static void check(boolean condition, String description) {
        if (!condition) throw new GameTestAssertException(description);
    }
}
