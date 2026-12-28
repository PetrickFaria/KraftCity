package br.com.kraftcity.test;

import br.com.kraftcity.compat.WorkerActor;
import br.com.kraftcity.commerce.*;
import br.com.kraftcity.employment.*;
import br.com.kraftcity.industry.*;
import br.com.kraftcity.logistics.ProfessionalSupply;
import br.com.kraftcity.logistics.DiscardBinding;
import br.com.kraftcity.logistics.DiscardChests;
import br.com.kraftcity.workforce.WorkforceData;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.data.ResidenceData;
import com.mojang.authlib.GameProfile;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.common.NeoForge;
import br.com.kraftcity.test.GameTest;

public final class CommerceGameTests {
    private record F(ServerLevel l,EmploymentData.Station s,Villager v,ServerPlayer player,BlockPos home,BlockPos p){}
    private static void check(boolean value,String message){if(!value)throw new GameTestAssertException(net.minecraft.network.chat.Component.literal(message), 0);}
    private static F fixture(GameTestHelper h,Profession prof){
        return fixture(h,prof,0);
    }
    private static F fixture(GameTestHelper h,Profession prof,int elevation){
        return fixture(h,prof,elevation,BlockPos.ZERO);
    }
    private static F fixture(GameTestHelper h,Profession prof,int elevation,BlockPos offset){
        var l=h.getLevel();br.com.kraftcity.test.ForgeFixtures.setDayTime(l, 1000);l.setWeatherParameters(10000,0,false,false);
        l.setRainLevel(0F);
        l.setThunderLevel(0F);
        var home=h.absolutePos(new BlockPos(2,2+elevation,2)).offset(offset);
        var p=h.absolutePos(new BlockPos(8,2+elevation,8)).offset(offset);
        l.setBlock(home,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState(),3);((br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)l.getBlockEntity(home)).setDimensions(11, 11);
        var v=IsolatedGameTestArea.spawnVillager(h,new BlockPos(8,2+elevation,9),offset);v.setAge(0);v.setNoAi(true);check(ResidenceData.get(l).link(l,home,v).equals("ok"),"home fixture");v.setPos(p.getX()+.5,p.getY(),p.getZ()+1.5);
        l.setBlock(p.below(),Blocks.STONE.defaultBlockState(),3);l.setBlock(p,WorkModule.COMMERCIAL.get().defaultBlockState(),3);var s=((WorkBlockEntity)l.getBlockEntity(p)).station();
        var player=WorkerActor.get(l,new GameProfile(UUID.randomUUID(),"CommerceTest"));player.setPos(p.getX()+.5,p.getY(),p.getZ()+1.5);s.setItem(31,new ItemStack(Items.EMERALD,30));
        String result=Employment.hire(player,s,v.getUUID(),prof);
        if(prof==Profession.GRILL_COOK) {
            var feet=p.relative(l.getBlockState(p).getValue(WorkBlock.FACING));
            l.setBlock(feet.below(),Blocks.STONE.defaultBlockState(),3);
            v.setPos(Vec3.atBottomCenterOf(feet));
        } else v.setPos(Vec3.atBottomCenterOf(p.above()));
        check(result.equals("ok"),"commercial hire "+prof+" result="+result+" cost="+EmploymentConfig.cost(Profession.Sector.COMMERCIAL)+" eligible="+Employment.eligible(l,v));return new F(l,s,v,player,home,p);
    }
    private static int count(F f,Item item){return CommercialWork.count(f.s,item);}
    private static void work(F f,int ticks){while(ticks>0){int n=Math.min(ticks,20);CommercialWork.step(f.l,f.s,n);ticks-=n;}}
    private static void level(F f,int n,long xp){WorkforceData.get(f.l).setProgress(f.v.getUUID(),f.s.profession.id(),n,xp);}
    private static BarrelBlockEntity barrel(F f,BlockPos p){f.l.setBlock(p,Blocks.BARREL.defaultBlockState(),3);DiscardChests.invalidate(f.l);return (BarrelBlockEntity)f.l.getBlockEntity(p);}
    private static void bind(EmploymentData.Station station, BarrelBlockEntity chest) {
        var identity = UUID.randomUUID();
        br.com.kraftcity.persistence.KraftBlockMetadata.get(chest).store("KraftCityDiscardIdentity", net.minecraft.core.UUIDUtil.CODEC, identity);
        station.industry.store("discard_binding_id", net.minecraft.core.UUIDUtil.CODEC, identity);
        station.industry.putLong("discard_binding_pos", chest.getBlockPos().asLong());
        station.setChanged();
    }
    private static EmploymentData.Station source(F f,Profession prof,BlockPos p){f.l.setBlock(p,WorkModule.PROFESSIONAL.get(prof).get().defaultBlockState(),3);return ((WorkBlockEntity)f.l.getBlockEntity(p)).station();}

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/confectioner_platform_supply",maxTicks=470)
    public static void confectioner_waits_for_a_bridge_between_supplier_platforms(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(148480,0,153600));
        var origin=h.absolutePos(new BlockPos(8,34,8)).offset(area.offset);
        area.include(origin.east(16));
        area.whenReady(h,()->{
            var f=fixture(h,Profession.CONFECTIONER,32,area.offset);
            for(var tile:BlockPos.betweenClosed(f.p.offset(-8,0,-8),f.p.offset(5,0,5)))
                if(!tile.equals(f.p)&&!tile.equals(f.home))f.l.setBlockAndUpdate(tile,Blocks.STONE.defaultBlockState());
            for(var tile:BlockPos.betweenClosed(f.p.offset(9,0,-3),f.p.offset(16,0,5)))
                f.l.setBlockAndUpdate(tile,Blocks.STONE.defaultBlockState());
            var chest=barrel(f,f.p.east(14).above());
            var farm=source(f,Profession.FARMER,f.p.east(15));
            bind(farm,chest);
            chest.setItem(0,new ItemStack(Items.WHEAT,5));
            f.v.setPos(Vec3.atBottomCenterOf(f.p.east(3).above()));
            f.v.setNoAi(false);
            h.startSequence().thenExecuteFor(120,()->{
                check(f.v.isAlive()&&f.v.getBlockY()>=f.p.getY(),"Confectioner fell while the supplier was unreachable");
                check(chest.countItem(Items.WHEAT)==5,"Confectioner took stock across a gap");
            }).thenExecute(()->{
                for(var tile:BlockPos.betweenClosed(f.p.offset(6,0,-1),f.p.offset(8,0,1)))
                    f.l.setBlockAndUpdate(tile,Blocks.STONE.defaultBlockState());
            }).thenWaitUntil(()->{
                check(count(f,Items.WHEAT)>0&&chest.countItem(Items.WHEAT)<5,
                    "Confectioner did not reach the supplier after the bridge opened at "+f.v.position());
                check(f.v.distanceToSqr(Vec3.atCenterOf(chest.getBlockPos()))<9,"Stock was taken remotely");
            }).thenExecute(()->{
                f.v.discard();
                area.release();
            }).thenSucceed();
        });
    }
    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/default")
    public static void professional_supply_matches_the_201_square_including_all_four_corners(GameTestHelper h) {
        var post=h.absolutePos(new BlockPos(1,1,1));
        for(int distance : new int[]{20,50,80,99,100})
            check(ProfessionalSupply.withinRange(post,post.east(distance)),"Rejected supplier at "+distance);
        for(int distance : new int[]{101,150,250})
            check(!ProfessionalSupply.withinRange(post,post.east(distance)),"Admitted a supplier at "+distance);
        check(ProfessionalSupply.withinRange(post,post.offset(60,0,80)),"Rejected a diagonal at 100");
        var bounds=ProfessionalSupply.detectionBounds(post);
        check(bounds.getXsize()==201&&bounds.getYsize()==51&&bounds.getZsize()==201
                &&bounds.minY==post.getY()-25&&bounds.maxY==post.getY()+26,"Detection outline dimensions");
        for (int x : new int[]{-101,-100,0,100,101}) for (int z : new int[]{-101,-100,0,100,101})
            for (int y : new int[]{-26,-25,-24,0,24,25,26}) {
                var chest=post.offset(x,y,z);
                boolean expected=Math.abs(x)<=100&&Math.abs(z)<=100&&Math.abs(y)<=25;
                check(expected==ProfessionalSupply.withinRange(post,chest)&&expected==bounds.contains(Vec3.atCenterOf(chest)),
                        "Outline and supplier search disagree at "+chest);
            }
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/professional_supply_height")
    public static void actual_supplier_selection_respects_both_vertical_edges_and_binding(GameTestHelper h) {
        var f=fixture(h,Profession.BAKER);
        var request=source(f,Profession.BAKER,f.p.above(24));
        var expected=new java.util.HashSet<BlockPos>();
        for(int y:new int[]{-26,-25,-24,0,24,25,26}){
            var chest=request.pos.offset(3,y,3);
            var supplier=source(f,Profession.FARMER,chest.east());
            var stock=barrel(f,chest);
            stock.setItem(0,new ItemStack(Items.WHEAT,6));
            bind(supplier,stock);
            if(Math.abs(y)<=25)expected.add(chest);
        }
        var unlinked=request.pos.offset(3,0,5);
        source(f,Profession.FARMER,unlinked.east());
        barrel(f,unlinked).setItem(0,new ItemStack(Items.WHEAT,6));
        var found=ProfessionalSupply.sources(f.l,request.pos,request,
                s->s.profession==Profession.FARMER).stream().map(ProfessionalSupply.Source::pos)
                .collect(java.util.stream.Collectors.toSet());
        check(found.equals(expected),"Supplier lookup disagrees with box and bindings: "+found);
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/professional_supply_invalidation")
    public static void replaced_chest_requires_a_new_binding_for_every_requester(GameTestHelper h) {
        var f=fixture(h,Profession.BAKER);
        var chest=f.p.offset(4,25,4);
        var supplier=source(f,Profession.FARMER,chest.east());
        var industrial=source(f,Profession.BEEKEEPER,f.p.south(2));
        var builder=source(f,Profession.BUILDER,f.p.south(4));
        bind(supplier,barrel(f,chest));
        var original=ProfessionalSupply.sources(f.l,f.p,f.s,post->post==supplier).get(0);
        var originalId=DiscardBinding.bindingIdentity(supplier);
        check(ProfessionalSupply.sources(f.l,industrial.pos,industrial,post->post==supplier).contains(original),
                "Industrial worker failed to see an eligible supplier at Y+25");
        check(ProfessionalSupply.builderSources(f.l,builder,true,entry->entry.station()==supplier).contains(original),
                "Builder preview disagrees with the normal lookup");

        f.l.removeBlock(chest,false);
        var replacement=barrel(f,chest);
        replacement.setItem(0,new ItemStack(Items.WHEAT,4));
        check(ProfessionalSupply.builderSources(f.l,builder,true,entry->entry.station()==supplier).isEmpty(),
                "Preview exposed the replacement container without a link");
        check(originalId.equals(DiscardBinding.bindingIdentity(supplier)),"Preview changed persistent binding state");
        check(!ProfessionalSupply.valid(f.l,original),"A previous search could use the replacement container");
        check(DiscardBinding.bindingIdentity(supplier)==null,"Authoritative check did not clear the stale binding");

        bind(supplier,replacement);
        check(ProfessionalSupply.sources(f.l,f.p,f.s,post->post==supplier).contains(original),
                "Commercial worker failed to see the newly linked container");
        check(replacement.getItem(0).getCount()==4,"Detection modified supplier stock");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/commerce")
    public static void approved_commercial_hiring_all_three_cost_ten_and_have_real_blocks(GameTestHelper h){
        check(EmploymentConfig.COMMERCIAL_ENABLED.get()&&EmploymentConfig.cost(Profession.Sector.COMMERCIAL)==10,"approved defaults absent");
        for(var p:List.of(Profession.BAKER,Profession.CONFECTIONER,Profession.GRILL_COOK)){
            var f=fixture(h,p);check(f.s.getItem(31).getCount()==20&&f.l.getBlockState(f.p).is(WorkModule.PROFESSIONAL.get(p).get()),"price/physical block "+p);
            check(!Employment.hire(f.player,f.s,f.v.getUUID(),p).equals("ok")&&f.s.getItem(31).getCount()==20,"double commercial hire");
            check(ResidenceData.get(f.l).owner(f.v.getUUID()).pos.equals(f.home),"housing lost");
        }h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/commerce")
    public static void old_disabled_config_is_migrated_once_and_later_admin_pause_is_retained(GameTestHelper h){
        var old=new CommerceConfigMigration.Settings(false,-1,0);var migrated=CommerceConfigMigration.migrate(old);
        check(migrated.enabled()&&migrated.cost()==10&&migrated.rules()==1,"old defaults not migrated");
        var paused=new CommerceConfigMigration.Settings(false,10,1);check(CommerceConfigMigration.migrate(paused)==paused,"repeated migration overwrote admin");h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/commerce")
    public static void baker_requires_full_duration_and_three_wheat_per_recipe(GameTestHelper h){
        var f=fixture(h,Profession.BAKER);f.s.setItem(0,new ItemStack(Items.WHEAT,4));work(f,1180);
        check(count(f,Items.BREAD)==0&&count(f,Items.WHEAT)==4,"instant output or early debit");work(f,20);
        check(count(f,Items.BREAD)==1&&count(f,Items.WHEAT)==1&&WorkforceData.get(f.l).progress(f.v.getUUID(),Profession.BAKER.id()).xp()==1,"bread transaction");
        work(f,1200);check(count(f,Items.BREAD)==1&&count(f,Items.WHEAT)==1,"insufficient stock produced bread");h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/commerce")
    public static void confectioner_requires_the_four_professional_ingredients_before_one_cake(GameTestHelper h){
        var f=fixture(h,Profession.CONFECTIONER);
        f.s.setItem(0,new ItemStack(Items.SUGAR_CANE,2));
        f.s.setItem(1,new ItemStack(Items.WHEAT,2));
        f.s.setItem(2,new ItemStack(Items.EGG));
        work(f,1200);
        check(count(f,Items.CAKE)==0&&count(f,Items.WHEAT)==2,"partial recipe debited materials");
        f.s.setItem(3,new ItemStack(Items.MILK_BUCKET));
        work(f,1199);
        check(count(f,Items.CAKE)==0&&count(f,Items.EGG)==1&&count(f,Items.MILK_BUCKET)==1,"cake completed early");
        work(f,1);
        check(f.s.getItem(EmploymentData.BAKER_OUTPUT).is(Items.CAKE)&&count(f,Items.WHEAT)==1
                &&count(f,Items.SUGAR_CANE)==1&&count(f,Items.BUCKET)==1,"one cake/one empty bucket");
        for(int level=1;level<=5;level++)check(br.com.kraftcity.commerce.SpecialtyWork.dailyLimit(level)==level+2,
                "wrong per-ingredient limit at Lv"+level);
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/commerce")
    public static void grill_preserves_species_quantities_without_consuming_fuel(GameTestHelper h){
        var f=fixture(h,Profession.GRILL_COOK);level(f,5,100);
        f.s.setItem(30,new ItemStack(Items.COAL));f.s.setItem(0,new ItemStack(Items.BEEF,8));
        for(int expected : new int[]{5,1,1,1}) {
            work(f,1200);
            var output=f.s.removeItem(EmploymentData.BAKER_OUTPUT,expected);
            check(output.is(Items.COOKED_BEEF)&&output.getCount()==expected,"wrong quantity in the completed batch");
        }
        check(count(f,Items.BEEF)==0&&f.s.getItem(30).is(Items.COAL)&&f.s.commerce.getLongOr("heat", 0L)==0,"fuel was debited");
        for(var pair:List.of(new Item[]{Items.PORKCHOP,Items.COOKED_PORKCHOP},new Item[]{Items.CHICKEN,Items.COOKED_CHICKEN},new Item[]{Items.MUTTON,Items.COOKED_MUTTON},new Item[]{Items.RABBIT,Items.COOKED_RABBIT})){
            f.s.setItem(0,new ItemStack(pair[0]));f.s.setItem(30,new ItemStack(Items.COAL));work(f,1200);check(f.s.removeItem(EmploymentData.BAKER_OUTPUT,1).is(pair[1]),"wrong meat species "+pair[0]);
        }h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/grill_preloaded_quota")
    public static void grill_limits_preloaded_meat_and_applies_a_level_increase_immediately(GameTestHelper h){
        var f=fixture(h,Profession.GRILL_COOK);
        f.s.setItem(0,new ItemStack(Items.BEEF,21));
        for(int batch=1;batch<=3;batch++){
            work(f,1200);
            var cooked=f.s.removeItem(EmploymentData.BAKER_OUTPUT,5);
            check(cooked.is(Items.COOKED_BEEF)&&cooked.getCount()==5,"Missing batch "+batch);
        }
        work(f,1200);
        check(count(f,Items.BEEF)==6&&count(f,Items.COOKED_BEEF)==0,"Preloaded meat bypassed the Lv1 rate");
        level(f,2,25);
        work(f,1200);
        var cooked=f.s.removeItem(EmploymentData.BAKER_OUTPUT,5);
        check(cooked.is(Items.COOKED_BEEF)&&cooked.getCount()==5,"New level did not apply immediately");
        work(f,1200);
        check(count(f,Items.BEEF)==1&&count(f,Items.COOKED_BEEF)==0,"Lv2 allowed more than twenty cooked units");
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/commerce")
    public static void grill_without_fuel_keeps_inputs_until_the_full_timer(GameTestHelper h){
        var f=fixture(h,Profession.GRILL_COOK);
        f.s.setItem(0,new ItemStack(Items.BEEF));
        work(f,1199);
        check(count(f,Items.BEEF)==1&&count(f,Items.COOKED_BEEF)==0&&f.s.commerce.getIntOr("elapsed", 0)==1199,"early cooking");
        work(f,1);
        check(count(f,Items.BEEF)==0&&count(f,Items.COOKED_BEEF)==1,"missing completed meat");
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/commerce")
    public static void confectioner_stages_one_available_ingredient_without_starting(GameTestHelper h){
        var f=fixture(h,Profession.CONFECTIONER);
        f.s.setItem(0,new ItemStack(Items.EGG,2));
        work(f,20);
        check(f.s.getItem(EmploymentData.SPECIALTY_INPUT+3).is(Items.EGG)
            &&f.s.getItem(EmploymentData.SPECIALTY_INPUT+3).getCount()==1
            &&f.s.getItem(0).getCount()==1&&f.s.commerce.getIntOr("elapsed", 0)==0,"partial ingredient staging");
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty", maxTicks=80, environment="residenciasaldeoes:batch/baker_production_levels")
    public static void baker_daily_production_and_automatic_cumulative_levels(GameTestHelper h) {
        verifyCommercialProduction(h, Profession.BAKER, Items.BREAD);
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=80, environment="residenciasaldeoes:batch/grill_production_levels")
    public static void grill_daily_production_and_automatic_cumulative_levels(GameTestHelper h) {
        verifyCommercialProduction(h, Profession.GRILL_COOK, Items.COOKED_BEEF);
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=80, environment="residenciasaldeoes:batch/confectioner_production_levels")
    public static void confectioner_daily_production_and_automatic_cumulative_levels(GameTestHelper h) {
        verifyCommercialProduction(h, Profession.CONFECTIONER, Items.CAKE);
    }

    private static void supplyRecipe(F f, Profession profession) {
        switch (profession) {
            case BAKER -> f.s.setItem(0, new ItemStack(Items.WHEAT, 3));
            case GRILL_COOK -> f.s.setItem(0, new ItemStack(Items.BEEF));
            case CONFECTIONER -> {
                f.s.setItem(0, new ItemStack(Items.WHEAT));
                f.s.setItem(1, new ItemStack(Items.SUGAR_CANE));
                f.s.setItem(2, new ItemStack(Items.MILK_BUCKET));
                f.s.setItem(3, new ItemStack(Items.EGG));
            }
            default -> throw new IllegalArgumentException(profession.toString());
        }
    }

    private static LevelPaymentMenu commercialCheckout(F f, int level) {
        var payload = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        payload.writeUUID(f.s.id);
        payload.writeUUID(f.v.getUUID());
        payload.writeEnum(f.s.profession);
        payload.writeVarInt(level);
        payload.writeLong(Employment.epoch(f.s));
        payload.writeUtf(f.s.profession.label);
        try {
            return new LevelPaymentMenu(31, f.player.getInventory(), payload);
        } finally {
            payload.release();
        }
    }

    private static void nextCommercialDay(F f) {
        long today = Math.floorDiv(f.l.getDayTime(), 24000) * 24000;
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, today + 22999);
        BakerShift.observe(f.l);
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, today + 23000);
        BakerShift.observe(f.l);
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, today + 25000);
    }

    private static void verifyCommercialProduction(GameTestHelper h, Profession profession, Item output) {
        var f = fixture(h, profession);
        var id = f.v.getUUID();
        var data = WorkforceData.get(f.l);
        int experience = 0;
        for (int level = 1; level <= 5; level++) {
            int daily = switch (profession) {
                case BAKER -> 7 * (level + 2);
                case GRILL_COOK -> 5 * (level + 2);
                case CONFECTIONER -> level + 2;
                default -> throw new IllegalArgumentException(profession.toString());
            };
            int goal = 25 * level;
            int produced = 0;
            var checkout = commercialCheckout(f, level);
            check(CommercialWork.productionExperienceGoal(level) == goal, "Wrong production milestone at Lv" + level);
            do {
                if (produced == daily) {
                    supplyRecipe(f, profession);
                    work(f, 1200);
                    check(count(f, output) == 0 && f.s.commerce.getIntOr("elapsed", 0) == 0
                            && data.progress(id, profession.id()).xp() == experience, "Daily cap at Lv" + level);
                    Item ingredient = profession == Profession.GRILL_COOK ? Items.BEEF : Items.WHEAT;
                    check(count(f, ingredient) == (profession == Profession.BAKER ? 3 : 1), "Daily cap consumed inputs");
                    var saved = new CompoundTag();
                    saved.merge(br.com.kraftcity.test.ForgeFixtures.saveEntity(f.v));
                    br.com.kraftcity.test.ForgeFixtures.loadEntity(f.v, saved);
                    work(f, 1200);
                    check(count(f, output) == 0, "Reload renewed the production allowance");
                    nextCommercialDay(f);
                    produced = 0;
                    if (experience >= goal) break;
                }
                supplyRecipe(f, profession);
                work(f, 1199);
                check(count(f, output) == 0 && data.progress(id, profession.id()).xp() == experience, "Early completion or XP");
                if (experience + 1 == goal) check(data.progress(id, profession.id()).level()==level, "Milestone accepted early: " + goal);
                work(f, 1);
                check(f.s.removeItem(EmploymentData.BAKER_OUTPUT, 1).is(output), "Missing unit " + (experience + 1));
                experience++;
                produced++;
                var progress = data.progress(id, profession.id());
                int expectedLevel=experience==goal?Math.min(5,level+1):level;
                check(progress.xp()==experience&&progress.level()==expectedLevel,"Invalid XP or automatic level at "+experience);
            } while (experience < goal || level==5&&produced==daily);

            check(experience == goal, "Production did not reach milestone " + goal);
            check(!checkout.stillValid(f.player),"Checkout for an obsolete or maximum level remained valid");
            if (produced > 0) nextCommercialDay(f);
        }
        var restored = WorkforceData.load(data.save(new CompoundTag()));
        check(restored.progress(id, profession.id()).equals(data.progress(id, profession.id())), "Career XP or level lost on save");
        var other = fixture(h, profession, 20);
        supplyRecipe(other, profession);
        work(other, 1200);
        check(count(other, output) == 1 && data.progress(other.v.getUUID(), profession.id()).xp() == 1
                && data.progress(id, profession.id()).xp() == 125, "Commercial records were shared by two workers");
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty", maxTicks=80, environment="residenciasaldeoes:batch/commercial_plate_batches")
    public static void plate_sized_batches_preserve_timers_ingredients_and_individual_daily_caps(GameTestHelper h) {
        var area = new IsolatedGameTestArea(h, new BlockPos(65536,0,24576));
        area.whenReady(h, () -> {
            verifyPlateBatches(h, area, Profession.BAKER, Items.BREAD, new int[]{21, 28, 35, 42, 49}, 7);
            verifyPlateBatches(h, area, Profession.GRILL_COOK, Items.COOKED_BEEF, new int[]{15, 20, 25, 30, 35}, 5);
            verifyPlateBatches(h, area, Profession.CONFECTIONER, Items.CAKE, new int[]{3, 4, 5, 6, 7}, 1);
            area.release();
            h.succeed();
        });
    }

    private static void verifyPlateBatches(GameTestHelper h, IsolatedGameTestArea area, Profession profession,
                                           Item output, int[] caps, int batch) {
        var f = fixture(h, profession, profession == Profession.BAKER ? 0 : profession == Profession.GRILL_COOK ? 22 : 44, area.offset);
        var data = WorkforceData.get(f.l);
        for (int rank = 1; rank <= caps.length; rank++) {
            level(f, rank, 0);
            int cap = caps[rank - 1];
            for (int produced = 0; produced < cap; produced += batch) {
                boolean grill = profession == Profession.GRILL_COOK;
                boolean mutton = grill && produced % 2 != 0;
                Item ingredient = grill ? (mutton ? Items.MUTTON : Items.BEEF) : Items.WHEAT;
                Item product = mutton ? Items.COOKED_MUTTON : output;
                int inputs = profession == Profession.BAKER ? 3 * batch : batch;
                if (profession == Profession.CONFECTIONER) supplyRecipe(f, profession);
                else f.s.setItem(0, new ItemStack(ingredient, inputs));
                work(f, 1199);
                check(count(f, product) == 0 && count(f, ingredient) == inputs
                        && f.s.commerce.getIntOr("elapsed", 0) == 1199, "Incorrect batch progress for " + profession
                        + " Lv" + rank + " after " + produced + " products: " + f.s.commerce
                        + " ingredients=" + count(f, ingredient) + " products=" + count(f, product));
                work(f, 1);
                var result = f.s.removeItem(EmploymentData.BAKER_OUTPUT, batch);
                check(result.is(product) && result.getCount() == batch && count(f, ingredient) == 0,
                        "Batch did not conserve ingredients or preserve its recipe");
                if (profession == Profession.CONFECTIONER) {
                    check(count(f, Items.MILK_BUCKET) == 0 && count(f, Items.EGG) == 0
                            && count(f, Items.SUGAR_CANE) == 0, "Cake left unspent ingredients");
                }
                check(data.progress(f.v.getUUID(), profession.id()).xp() == produced + batch,
                        "XP did not count the actual products");
            }
            supplyRecipe(f, profession);
            work(f, 1200);
            check(count(f, output) == 0 && f.s.commerce.getIntOr("elapsed", 0) == 0, "Daily cap was bypassed");
            nextCommercialDay(f);
            work(f, 1200);
            check(f.s.removeItem(EmploymentData.BAKER_OUTPUT, 1).is(output), "Dawn did not restore production");
            nextCommercialDay(f);
        }
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/commerce")
    public static void occupied_output_preserves_inputs_fuel_and_xp_until_space_exists(GameTestHelper h){
        var f=fixture(h,Profession.GRILL_COOK);
        f.s.setItem(28,new ItemStack(Items.BEEF));
        f.s.setItem(30,new ItemStack(Items.COAL));
        f.s.setItem(EmploymentData.BAKER_OUTPUT,new ItemStack(Items.COOKED_CHICKEN));
        work(f,1200);
        check(f.s.getItem(28).is(Items.BEEF)&&count(f,Items.COOKED_BEEF)==0&&f.s.getItem(30).getCount()==1
                &&WorkforceData.get(f.l).progress(f.v.getUUID(),Profession.GRILL_COOK.id()).xp()==0,"blocked output debited inputs");
        f.s.removeItem(EmploymentData.BAKER_OUTPUT,1);
        work(f,1200);
        check(count(f,Items.COOKED_BEEF)==1&&f.s.getItem(28).isEmpty()&&f.s.getItem(30).is(Items.COAL),"ready transaction did not resume");
        work(f,1200);
        check(count(f,Items.COOKED_BEEF)==1,"double completion");
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/commerce_weather_pause")
    public static void night_thunder_and_missing_material_pause_without_free_elapsed_or_loss(GameTestHelper h){
        var f=fixture(h,Profession.BAKER);f.s.setItem(0,new ItemStack(Items.WHEAT,3));work(f,400);
        try {
            br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 13000);work(f,1200);check(f.s.commerce.getIntOr("elapsed", 0)==400&&count(f,Items.WHEAT)==3,"night work");
            br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 1000);f.l.setWeatherParameters(0,1000,true,false);f.l.setRainLevel(1F);
            work(f,100);check(f.s.commerce.getIntOr("elapsed", 0)==500,"ordinary rain paused commercial work");
            f.l.setThunderLevel(1F);work(f,200);check(f.s.commerce.getIntOr("elapsed", 0)==500,"storm work");
        } finally {
            br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 1000);
            f.l.setWeatherParameters(10000,0,false,false);
            f.l.setRainLevel(0F);
            f.l.setThunderLevel(0F);
        }
        f.s.setItem(EmploymentData.BAKER_INPUT,ItemStack.EMPTY);work(f,200);check(f.s.commerce.getIntOr("elapsed", 0)==500,"missing input reset progress");f.s.setItem(0,new ItemStack(Items.WHEAT,3));work(f,700);check(count(f,Items.BREAD)==1,"pause resume output");h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/commerce")
    public static void housing_loss_blocks_work_and_same_profession_rehire_retains_level_and_partial_recipe(GameTestHelper h){
        var f=fixture(h,Profession.BAKER);level(f,4,75);f.s.setItem(0,new ItemStack(Items.WHEAT,3));work(f,300);ResidenceData.get(f.l).unlink(f.l,f.v.getUUID());work(f,600);
        check(f.s.worker==null&&count(f,Items.BREAD)==0&&f.s.commerce.getIntOr("elapsed", 0)==300,"homeless production/partial loss");
        check(ResidenceData.get(f.l).link(f.l,f.home,f.v).equals("ok"),"recovered home");check(f.s.worker==null,"automatic rehire");check(Employment.hire(f.player,f.s,f.v.getUUID(),Profession.BAKER).equals("ok"),"rehire");work(f,900);
        var id=f.v.getUUID();
        var history=WorkforceData.get(f.l);
        var p=history.progress(id,Profession.BAKER.id());
        check(count(f,Items.BREAD)==1&&p.level()==4&&p.xp()==76&&f.s.getItem(31).getCount()==20,"rehire history/payment");
        // Loaded legacy workstations may record effective Lv1 as level zero.
        history.setProgress(id,Profession.BAKER.id(),0,7);
        check(Employment.dismiss(f.player,f.s,Employment.epoch(f.s)),"legacy dismissal");
        check(Employment.hire(f.player,f.s,id,Profession.BAKER).equals("ok")
                &&history.progress(id,Profession.BAKER.id()).equals(new WorkforceData.Progress(1,7))
                &&f.s.getItem(31).getCount()==20&&count(f,Items.BREAD)==1,"legacy rehire charged or lost stock/XP");
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/commerce")
    public static void schema_one_roundtrip_keeps_partial_recipe_heat_and_all_existing_inventory_slots(GameTestHelper h){
        var f=fixture(h,Profession.GRILL_COOK);
        f.s.commerce.putLong("heat",1400);
        f.s.setItem(28,new ItemStack(Items.BEEF,2));
        f.s.setItem(30,new ItemStack(Items.COAL));
        work(f,1200);
        f.s.removeItem(EmploymentData.BAKER_OUTPUT,1);
        work(f,400);
        var restored=EmploymentData.load(EmploymentData.get(f.l).save(new CompoundTag())).station(f.s.id);
        check(restored.commerce.getIntOr("elapsed", 0)==400&&restored.commerce.getLongOr("heat", 0L)==1400
                &&restored.getItem(30).is(Items.COAL)&&restored.getItem(EmploymentData.SPECIALTY_INPUT).getCount()==1
                &&restored.worker.equals(f.v.getUUID()),"commercial state persistence");
        var legacy=EmploymentData.get(f.l).save(new CompoundTag());for(Tag raw:legacy.getListOrEmpty("stations"))((CompoundTag)raw).remove("commerce");
        check(EmploymentData.load(legacy).station(f.s.id).getItem(EmploymentData.SPECIALTY_INPUT).getCount()==1,"legacy schema inventory");h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/commerce")
    public static void smoker_migrates_the_unfinished_legacy_meat_cycle(GameTestHelper h) {
        var f=fixture(h,Profession.GRILL_COOK);
        f.s.commerce.putString("recipe","minecraft:cooked_beef");
        f.s.commerce.putInt("elapsed",500);
        f.s.setItem(EmploymentData.INPUT_A,new ItemStack(Items.BEEF));
        f.s.setItem(0,new ItemStack(Items.CHICKEN));
        f.s.setItem(EmploymentData.EQUIPMENT,new ItemStack(Items.COAL));
        work(f,699);
        check(f.s.commerce.getIntOr("elapsed", 0)==1199&&f.s.getItem(EmploymentData.SPECIALTY_INPUT).is(Items.BEEF)
                &&count(f,Items.COOKED_BEEF)==0,"legacy cooking progress or input not carried forward");
        work(f,1);
        check(count(f,Items.COOKED_BEEF)==1&&count(f,Items.CHICKEN)==1,"legacy recipe produced a different item");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/commerce")
    public static void cancelled_operation_changes_no_inventory_or_xp(GameTestHelper h){
        var f=fixture(h,Profession.BAKER);f.s.setItem(0,new ItemStack(Items.WHEAT,3));work(f,600);CommercialWork.cancel(f.s);check(f.s.commerce.getIntOr("elapsed", 0)==0&&count(f,Items.WHEAT)==3&&count(f,Items.BREAD)==0,"cancel debit");h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/commerce")
    public static void discard_range_is_five_from_area_edge_with_stable_nearest_tie_break(GameTestHelper h){
        var f=fixture(h,Profession.BAKER);var near=f.p.west();barrel(f,near);barrel(f,f.p.east());barrel(f,f.p.east(12).above());barrel(f,f.p.east(13).above());
        var area=IndustrialWork.area(f.l,f.s);
        check(area.equals(new net.minecraft.world.phys.AABB(net.minecraft.world.phys.Vec3.atLowerCornerOf(f.p.offset(-7,1,-7)),net.minecraft.world.phys.Vec3.atLowerCornerOf(f.p.offset(8,16,8))))
                &&IndustrialRules.size(f.l,f.s)==15,"fixed baker area must start above the workplace");
        check(DiscardChests.inRange(area,f.p.east(12).above())&&!DiscardChests.inRange(area,f.p.east(13).above()),"five-block border range");
        var list=DiscardChests.around(f.l,f.s,area);check(list.get(0).pos().equals(near)&&list.stream().anyMatch(a->a.pos().equals(f.p.east(12).above()))&&list.stream().noneMatch(a->a.pos().equals(f.p.east(13).above())),"nearest deterministic/range");h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=120,environment="residenciasaldeoes:batch/baker_withdrawal")
    public static void no_remote_extraction_before_worker_reaches_industrial_chest(GameTestHelper h){
        var f=fixture(h,Profession.BAKER);var farmer=source(f,Profession.FARMER,f.p.east(6));var pos=f.p.east(5);var chest=barrel(f,pos);bind(farmer,chest);chest.setItem(0,new ItemStack(Items.WHEAT,10));
        work(f,20);check(count(f,Items.WHEAT)==0&&chest.getItem(0).getCount()==10,"teleported industrial input");
        h.startSequence().thenWaitUntil(() -> {
            f.v.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(pos.south()));
            work(f,20);
            check(count(f,Items.WHEAT)==10&&chest.getItem(0).isEmpty(),"failed to withdraw available wheat within quota");
        }).thenExecute(() -> {
            f.v.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(f.p.above()));
            work(f,1200);check(count(f,Items.BREAD)==1,"upstream chain");
        }).thenSucceed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/commerce")
    public static void two_workers_share_scarce_chest_without_double_withdrawal(GameTestHelper h){
        var f=fixture(h,Profession.BAKER);var sourcePos=f.p.east(6);var farmer=source(f,Profession.FARMER,sourcePos);var pos=f.p.east(5);var chest=barrel(f,pos);bind(farmer,chest);chest.setItem(0,new ItemStack(Items.WHEAT,3));
        var second=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);second.setAge(0);second.setNoAi(true);second.setPos(f.p.getX()+.5,f.p.getY(),f.p.getZ()+.5);f.l.addFreshEntity(second);check(ResidenceData.get(f.l).link(f.l,f.home,second).equals("ok"),"second resident");
        var p2=f.p.south(2);f.l.setBlock(p2,WorkModule.COMMERCIAL.get().defaultBlockState(),3);var station=((WorkBlockEntity)f.l.getBlockEntity(p2)).station();station.setItem(31,new ItemStack(Items.EMERALD,10));
        var employer=WorkerActor.get(f.l,new GameProfile(UUID.randomUUID(),"SecondEmployer"));employer.setPos(p2.getX()+.5,p2.getY(),p2.getZ()+1.5);check(Employment.hire(employer,station,second.getUUID(),Profession.BAKER).equals("ok"),"second hire");
        f.v.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(pos.south()));second.setPos(f.v.position());CommercialWork.step(f.l,f.s,20);CommercialWork.step(f.l,station,20);
        check(CommercialWork.count(f.s,Items.WHEAT)+CommercialWork.count(station,Items.WHEAT)==3&&chest.getItem(0).isEmpty(),"double withdrawal");h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/commerce")
    public static void evening_deposits_finished_products_only_and_full_chest_never_loses_items(GameTestHelper h){
        var f=fixture(h,Profession.BAKER);var pos=f.p.west();var chest=barrel(f,pos);bind(f.s,chest);f.v.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(pos.south()));f.s.setItem(0,new ItemStack(Items.BREAD,3));f.s.setItem(1,new ItemStack(Items.WHEAT,2));br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 12000);
        work(f,20);check(count(f,Items.BREAD)==2&&count(f,Items.WHEAT)==2&&chest.getItem(0).getCount()==1,"evening product/input handling");
        for(int i=0;i<27;i++)chest.setItem(i,new ItemStack(Items.STONE,64));f.s.setItem(0,new ItemStack(Items.BREAD,3));f.s.commerce.remove("deposited_day");work(f,20);check(count(f,Items.BREAD)==3,"full discard lost items");br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 1000);h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/commerce")
    public static void breaking_commercial_post_drops_raw_inputs_and_one_generic_block(GameTestHelper h){
        var f=fixture(h,Profession.BAKER);
        f.s.setItem(0,new ItemStack(Items.WHEAT,3));
        work(f,500);
        f.l.destroyBlock(f.p,true);
        check(!f.s.active&&f.s.worker==null&&f.s.isEmpty(),"broken workstation still owns ingredients");
        var items=f.l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(f.p)).inflate(2));
        check(items.stream().filter(e->e.getItem().is(Items.WHEAT)).mapToInt(e->e.getItem().getCount()).sum()==3,"unbaked wheat lost");
        check(items.stream().noneMatch(e->e.getItem().is(Items.BREAD)),"unfinished bread dropped");
        check(items.stream().filter(e->ItemStack.matches(e.getItem(),new ItemStack(WorkModule.COMMERCIAL.get()))).count()==1,"commercial block missing or duplicated");
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/commerce")
    public static void protection_veto_prevents_withdrawal_and_recipe_debit(GameTestHelper h){
        var f=fixture(h,Profession.BAKER);f.s.setItem(0,new ItemStack(Items.WHEAT,3));var listener=new CommercialProtectionListener(f.s.id);
        var workListener = br.com.kraftcity.test.ForgeFixtures.veto(WorkActionEvent.class, listener::onCommercialAction);try{work(f,1200);check(count(f,Items.WHEAT)==3&&count(f,Items.BREAD)==0&&f.s.commerce.getIntOr("elapsed", 0)==0,"protection debit");}finally{net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(workListener);}h.succeed();
    }
    public static final class CommercialProtectionListener {
        private final UUID station;public CommercialProtectionListener(UUID id){station=id;}
        public boolean onCommercialAction(WorkActionEvent e){return e.station.id.equals(station);}
    }
    private static F industrialSource(GameTestHelper h,F merchant,Profession profession){
        var l=merchant.l;var pos=merchant.p.east(6);l.setBlock(pos,WorkModule.INDUSTRIAL.get().defaultBlockState(),3);
        var v=net.minecraft.world.entity.EntityType.VILLAGER.create(l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);v.setAge(0);v.setNoAi(true);v.setPos(merchant.home.getX()+1.5,merchant.home.getY(),merchant.home.getZ()+.5);l.addFreshEntity(v);
        check(ResidenceData.get(l).link(l,merchant.home,v).equals("ok"),"industrial chain housing");v.setPos(pos.getX()+.5,pos.getY(),pos.getZ()+1.5);
        var s=((WorkBlockEntity)l.getBlockEntity(pos)).station();s.setItem(31,new ItemStack(Items.EMERALD,10));merchant.player.setPos(pos.getX()+.5,pos.getY(),pos.getZ()+1.5);
        check(Employment.hire(merchant.player,s,v.getUUID(),profession).equals("ok"),"industrial source hiring");merchant.player.setPos(merchant.p.getX()+.5,merchant.p.getY(),merchant.p.getZ()+1.5);
        return new F(l,s,v,merchant.player,merchant.home,pos);
    }
    private static void takeAndProduce(F merchant,BlockPos chest){
        merchant.v.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(chest.south()));work(merchant,20);
        merchant.v.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(merchant.s.profession==Profession.GRILL_COOK?merchant.p.relative(merchant.l.getBlockState(merchant.p).getValue(WorkBlock.FACING)):merchant.p.above()));work(merchant,1200);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=300,environment="residenciasaldeoes:batch/grill_mixed_daily_quota")
    public static void level_one_grill_walks_to_withdraw_mixed_meats_against_one_quota(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(4096,0,-4096));
        area.whenReady(h,()->{
            var grill=fixture(h,Profession.GRILL_COOK,34,area.offset);
            var butcher=industrialSource(h,grill,Profession.BUTCHER);
            for(var floor:BlockPos.betweenClosed(grill.p.offset(-3,-1,-3),butcher.p.offset(3,-1,3)))
                grill.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
            var chest=barrel(grill,butcher.p.south());
            bind(butcher.s,chest);
            chest.setItem(0,new ItemStack(Items.BEEF,3));
            chest.setItem(1,new ItemStack(Items.MUTTON,2));
            chest.setItem(2,new ItemStack(Items.CHICKEN,16));
            check(SpecialtyWork.grillMeatToday(grill.l,grill.v)==0,"Initial count");
            grill.v.setNoAi(false);
            h.startSequence().thenWaitUntil(()->{
                check(count(grill,Items.BEEF)==3&&count(grill,Items.MUTTON)==2&&count(grill,Items.CHICKEN)==10&&SpecialtyWork.grillMeatToday(grill.l,grill.v)==15,
                    "Wrong mixed supply: beef=" + count(grill,Items.BEEF) + " mutton=" + count(grill,Items.MUTTON)
                        + " chicken=" + count(grill,Items.CHICKEN) + " quota=" + SpecialtyWork.grillMeatToday(grill.l,grill.v)
                        + " position=" + grill.v.position() + " chest=" + chest.getBlockPos() + " state=" + grill.s.commerce);
                check(grill.v.distanceToSqr(Vec3.atCenterOf(chest.getBlockPos()))<=9&&chest.countItem(Items.CHICKEN)==6,
                    "The worker withdrew remotely or exceeded its quota");
            }).thenExecute(()->{
                grill.v.setNoAi(true);
                var front=grill.p.relative(grill.l.getBlockState(grill.p).getValue(WorkBlock.FACING));
                grill.v.setPos(Vec3.atBottomCenterOf(front));
                work(grill,1199);
                check(count(grill,Items.COOKED_BEEF)==0,"The timer ran faster than 1200 ticks");
                work(grill,1);
                check(count(grill,Items.COOKED_BEEF)==1&&SpecialtyWork.grillMeatToday(grill.l,grill.v)==15,
                    "The first collected meat did not cook or changed the withdrawal quota");
                area.release();
            }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=360,environment="residenciasaldeoes:batch/grill_quota_progression")
    public static void grill_caps_each_level_and_leaves_units_in_the_supplier_stack(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(4096,0,-8192));
        area.whenReady(h,()->exerciseGrillQuotaProgression(h,area));
    }

    private static void exerciseGrillQuotaProgression(GameTestHelper h,IsolatedGameTestArea area){
        var f=fixture(h,Profession.GRILL_COOK,36,area.offset);
        var supplier=industrialSource(h,f,Profession.BUTCHER);
        var chest=barrel(f,supplier.p.south());
        bind(supplier.s,chest);
        for(var at:BlockPos.betweenClosed(f.p.offset(-2,-1,-2),supplier.p.offset(2,-1,3)))
            f.l.setBlockAndUpdate(at,Blocks.STONE.defaultBlockState());
        f.v.setPos(Vec3.atBottomCenterOf(chest.getBlockPos().south()));
        f.v.setOnGround(true);
        var commands=f.l.getServer().getCommands();
        var sender=f.l.getServer().createCommandSourceStack().withSuppressedOutput();
        var days=List.of(Items.BEEF,Items.CHICKEN,Items.MUTTON,Items.PORKCHOP,Items.RABBIT,Items.BEEF);
        var sequence=h.startSequence();
        for(int day=0;day<days.size();day++){
            int rank=Math.max(1,day),limit=5*(rank+2);
            var item=days.get(day);
            sequence.thenExecute(()->{
                level(f,rank,(rank-1)*25);
                f.s.clearContent();
                commands.performPrefixedCommand(sender,"time set night");
                commands.performPrefixedCommand(sender,"time set day");
                check(SpecialtyWork.grillMeatToday(f.l,f.v)==0,"Dawn did not clear the common count");
                chest.setItem(0,new ItemStack(item,limit+7));
            }).thenWaitUntil(()->{
                work(f,1);
                check(chest.countItem(item)==7&&count(f,item)==limit&&SpecialtyWork.grillMeatToday(f.l,f.v)==limit,
                    "Wrong withdrawal at rank "+rank+" source="+chest.countItem(item)+" worker="+count(f,item)
                        +" quota="+SpecialtyWork.grillMeatToday(f.l,f.v)+" state="+f.s.commerce);
            }).thenExecute(()->{
                f.s.clearContent();
                commands.performPrefixedCommand(sender,"time set day");
                work(f,1);
                check(chest.countItem(item)==7&&SpecialtyWork.grillMeatToday(f.l,f.v)==limit,"The same day allowed a second withdrawal");
            });
        }
        sequence.thenExecute(()->{
            var copy=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            br.com.kraftcity.test.ForgeFixtures.loadEntity(copy, br.com.kraftcity.test.ForgeFixtures.saveEntity(f.v));
            check(SpecialtyWork.grillMeatToday(f.l,copy)==35,"The saved count changed on load");
            br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 22999);
            BakerShift.observe(f.l);
        }).thenWaitUntil(()->check(SpecialtyWork.grillMeatToday(f.l,f.v)==0,"Natural dawn did not renew the common quota"))
            .thenExecute(area::release).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/grill_legacy_quota")
    public static void grill_migrates_same_day_counters_into_one_total(GameTestHelper h){
        var f=fixture(h,Profession.GRILL_COOK);
        var root=new CompoundTag();
        var old=new CompoundTag();
        old.putLong("shift",BakerShift.observe(f.l));
        old.putInt("minecraft:beef",1);
        old.putInt("minecraft:mutton",1);
        root.put(Profession.GRILL_COOK.path,old);
        f.v.getPersistentData().put("KraftCityCommercialQuota",root);
        check(SpecialtyWork.grillMeatToday(f.l,f.v)==2&&old.keySet().equals(Set.of("shift","meat")),
            "Legacy daily removals were lost or left as per-species counters");
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/commerce")
    public static void complete_farmer_to_baker_chain_uses_real_mature_crop_and_discard(GameTestHelper h){
        var f=fixture(h,Profession.BAKER);var farm=industrialSource(h,f,Profession.FARMER);var chestPos=farm.p.west();var chest=barrel(f,chestPos);chest.clearContent();bind(farm.s,chest);
        farm.s.setItem(27,new ItemStack(Items.NETHERITE_HOE));farm.s.setItem(0,new ItemStack(Items.WHEAT_SEEDS,25));var crop=farm.p.east().above();farm.l.setBlock(crop.below(),Blocks.FARMLAND.defaultBlockState(),3);
        for(int i=0;i<3&&count(farm,Items.WHEAT)<3;i++){farm.l.setBlock(crop,Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE,7),3);farm.v.setPos(crop.getX()+.5,crop.getY(),crop.getZ()+.5);for(int action=0;action<3;action++)IndustrialWork.tick(farm.l,farm.s);}
        int produced=count(farm,Items.WHEAT);check(produced>=3,"real farmer wheat production");IndustrialWork.deposit(farm.l,farm.s,farm.v);
        takeAndProduce(f,chestPos);check(count(f,Items.BREAD)==1,"real farmer-baker chain output");int left=0;for(int slot=0;slot<27;slot++)if(chest.getItem(slot).is(Items.WHEAT))left+=chest.getItem(slot).getCount();check(left+count(f,Items.WHEAT)+3==produced,"wheat conservation");h.succeed();
    }
    // Allow the normal 40-tick source backoff after the drops become collectible.
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=110,environment="residenciasaldeoes:batch/commerce")
    public static void complete_farmer_to_confectioner_chain_harvests_mature_cane_leaving_root(GameTestHelper h){
        var f=fixture(h,Profession.CONFECTIONER);var farm=industrialSource(h,f,Profession.FARMER);var chestPos=farm.p.west();var chest=barrel(f,chestPos);chest.clearContent();bind(farm.s,chest);
        f.s.setItem(0,new ItemStack(Items.WHEAT));f.s.setItem(1,new ItemStack(Items.MILK_BUCKET));f.s.setItem(2,new ItemStack(Items.EGG));
        farm.s.setItem(27,new ItemStack(Items.IRON_HOE));farm.s.setItem(0,new ItemStack(Items.SUGAR_CANE,25));
        var root=farm.p.east().above();farm.v.setPos(root.getX()+.5,root.getY(),root.getZ()+.5);farm.l.setBlock(root.below(2),Blocks.STONE.defaultBlockState(),3);farm.l.setBlock(root.below(),Blocks.SAND.defaultBlockState(),3);farm.l.setBlock(root.below().south(),Blocks.WATER.defaultBlockState(),3);
        for(int n=0;n<3;n++)farm.l.setBlock(root.above(n),Blocks.SUGAR_CANE.defaultBlockState(),3);IndustrialWork.tick(farm.l,farm.s);
        check(farm.l.getBlockState(root).is(Blocks.SUGAR_CANE)&&farm.l.getBlockState(root.above()).isAir()&&count(farm,Items.SUGAR_CANE)==25,"cane must drop into world");
        h.startSequence().thenWaitUntil(()->{
            IndustrialWork.tick(farm.l,farm.s);
            check(count(farm,Items.SUGAR_CANE)+chest.countItem(Items.SUGAR_CANE)==27,"worker has not recovered both cane drops yet");
        }).thenExecute(()->{
            IndustrialWork.deposit(farm.l,farm.s,farm.v);
            f.v.setPos(Vec3.atBottomCenterOf(chestPos.south()));
        }).thenWaitUntil(()->{
            work(f,0);
            check(count(f,Items.SUGAR_CANE)==1,"confectioner is waiting for the bound source rescan");
        }).thenExecute(()->{
            f.v.setPos(Vec3.atBottomCenterOf(f.p.above()));
            work(f,1200);
            check(count(f,Items.CAKE)==1&&farm.s.getItem(0).getCount()==10
                    &&count(farm,Items.SUGAR_CANE)+chest.countItem(Items.SUGAR_CANE)==26,"real farmer-confectioner chain/reserve");
        }).thenSucceed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=950,environment="residenciasaldeoes:batch/butcher_grill")
    public static void complete_butcher_to_grill_chain_uses_real_adult_loot_and_evening_discard(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(28672,0,16384));
        area.whenReady(h,()->exerciseButcherToGrillChain(h,area));
    }
    private static void exerciseButcherToGrillChain(GameTestHelper h,IsolatedGameTestArea area){
        var grill=fixture(h,Profession.GRILL_COOK,24,area.offset);
        var butcher=industrialSource(h,grill,Profession.BUTCHER);
        var chestPos=butcher.p.west().above();
        var chest=barrel(grill,chestPos);
        chest.clearContent();
        bind(butcher.s,chest);
        for (int i=0;i<2;i++) check(br.com.kraftcity.industry.HerdQuotas.adjust(grill.l,butcher.s,
            br.com.kraftcity.industry.HerdQuotas.Species.COW,1),"Butcher cow space");
        butcher.s.setItem(27,new ItemStack(Items.WOODEN_AXE));
        butcher.s.setItem(28,new ItemStack(Items.WHEAT,2));
        // The evening route must remain walkable if the butcher leaves the pen before unloading.
        var grillFeet=grill.p.relative(grill.l.getBlockState(grill.p).getValue(WorkBlock.FACING));
        for(var floor:BlockPos.betweenClosed(grill.home.offset(-3,0,-3),butcher.p.offset(3,0,3)))
            if(!floor.equals(grill.home)&&!floor.equals(grill.p)&&!floor.equals(grillFeet)&&!floor.equals(butcher.p))
                grill.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        for(var cell:BlockPos.betweenClosed(butcher.p.offset(-3,1,-3),butcher.p.offset(3,1,3))){
            if(!cell.below().equals(butcher.p))butcher.l.setBlockAndUpdate(cell.below(),Blocks.STONE.defaultBlockState());
            if(Math.abs(cell.getX()-butcher.p.getX())==3||Math.abs(cell.getZ()-butcher.p.getZ())==3)
                butcher.l.setBlockAndUpdate(cell,Blocks.OAK_FENCE.defaultBlockState());
        }
        butcher.l.setBlockAndUpdate(butcher.p.west(3).above(),Blocks.OAK_FENCE_GATE.defaultBlockState()
                .setValue(net.minecraft.world.level.block.FenceGateBlock.FACING,net.minecraft.core.Direction.WEST));
        for(int n=0;n<2;n++){
            var cow=net.minecraft.world.entity.EntityType.COW.create(grill.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            cow.setAge(0);
            cow.setPos(Vec3.atBottomCenterOf(butcher.p.south(2).east(n).above()));
            grill.l.addFreshEntity(cow);
        }
        butcher.v.setPos(Vec3.atBottomCenterOf(butcher.p.south().above()));
        butcher.v.setNoAi(false);
        h.onEachTick(()->{
            if (h.getTick()%10!=0 || grill.l.getDayTime()<12000) return;
            var gate=butcher.p.west(3).above();
            com.mojang.logging.LogUtils.getLogger().info(
                "CHAIN_DIAG tick={} time={} worker={} nav={} chest={} gate={} stock={} chestBeef={} state={}",
                h.getTick(),grill.l.getDayTime(),butcher.v.position(),butcher.v.getNavigation().getTargetPos(),
                chestPos,grill.l.getBlockState(gate),count(butcher,Items.BEEF),chest.countItem(Items.BEEF),butcher.s.industry);
        });
        h.startSequence().thenWaitUntil(()->{
            var calf=grill.l.getEntitiesOfClass(net.minecraft.world.entity.animal.cow.Cow.class,
                    IndustrialWork.area(grill.l,butcher.s),net.minecraft.world.entity.animal.cow.Cow::isBaby).stream().findFirst().orElse(null);
            check(calf!=null,"vanilla calf not born");
            calf.setAge(-1);
        }).thenWaitUntil(()->{
            check(count(butcher,Items.BEEF)>0,"adult loot did not reach the butcher's stock");
            check(chest.countItem(Items.BEEF)==0,"adult loot was discarded during the shift");
        }).thenExecute(()->{
            com.mojang.logging.LogUtils.getLogger().info(
                "CHAIN_START tick={} gameTime={} worker={} post={} chest={} ground={} stock={}",
                h.getTick(),grill.l.getGameTime(),butcher.v.position(),butcher.p,chestPos,
                grill.l.getBlockState(butcher.v.blockPosition().below()),count(butcher,Items.BEEF));
            br.com.kraftcity.test.ForgeFixtures.setDayTime(grill.l, 12000);
        })
            .thenWaitUntil(()->{
                FarmerLogistics.beforeHome(grill.l,butcher.v);
                check(chest.countItem(Items.BEEF)>0,"adult loot did not reach the evening discard: worker="+butcher.v.position()
                    +" path="+butcher.v.getNavigation().getTargetPos()+" station="+butcher.s.industry+" stock="+count(butcher,Items.BEEF));
            }).thenExecute(()->{
                br.com.kraftcity.test.ForgeFixtures.setDayTime(grill.l, 1000);
                grill.v.setPos(Vec3.atBottomCenterOf(chestPos.south()));
            })
            .thenWaitUntil(()->{
                work(grill,20);
                check(count(grill,Items.BEEF)>0,"grill could not withdraw professional beef");
            }).thenExecute(()->{
                grill.s.setItem(30,new ItemStack(Items.COAL));
                var state=grill.l.getBlockState(grill.p);
                grill.v.setPos(Vec3.atBottomCenterOf(grill.p.relative(state.getValue(WorkBlock.FACING))));
                work(grill,1200);
                check(count(grill,Items.COOKED_BEEF)==1&&grill.s.getItem(30).is(Items.COAL),
                        "real butcher-grill chain: "+grill.s.commerce);
            }).thenExecute(area::release).thenSucceed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1700,environment="residenciasaldeoes:batch/kc155_bucket_cycle")
    public static void one_bucket_supplies_two_cakes_and_returns_before_output_delivery(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(-4096,0,4096));
        area.whenReady(h,()->twoCakeBucketCycle(h,area));
    }

    private static void twoCakeBucketCycle(GameTestHelper h,IsolatedGameTestArea area){
        var merchant=fixture(h,Profession.CONFECTIONER,52,area.offset);
        var breeder=industrialSource(h,merchant,Profession.BREEDER);
        for(var floor:BlockPos.betweenClosed(merchant.p.offset(-3,0,-3),breeder.p.offset(4,0,4))){
            for(int above=1;above<=4;above++)merchant.l.setBlock(floor.above(above),Blocks.AIR.defaultBlockState(),3);
            if(!floor.equals(merchant.p)&&!floor.equals(breeder.p))merchant.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        }
        var milkPos=breeder.p.south(2).above();
        var stock=barrel(merchant,milkPos);
        bind(breeder.s,stock);
        var cakePos=merchant.p.west(2).above();
        var cakes=barrel(merchant,cakePos);
        bind(merchant.s,cakes);
        for(var item:List.of(Items.WHEAT,Items.SUGAR_CANE,Items.EGG))
            IndustrialWork.insert(merchant.s,new ItemStack(item,2),true);
        breeder.s.setItem(0,new ItemStack(Items.BUCKET));
        var cow=net.minecraft.world.entity.EntityType.COW.create(merchant.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        cow.setPos(Vec3.atBottomCenterOf(breeder.p.east().south().above()));
        cow.setNoAi(true);
        cow.getPersistentData().store("KCIndustryStation",net.minecraft.core.UUIDUtil.CODEC, breeder.s.id);
        check(merchant.l.addFreshEntity(cow),"cow missing");
        breeder.v.setPos(Vec3.atBottomCenterOf(breeder.p.south().above()));
        breeder.v.setNoAi(false);
        var sequence=h.startSequence();
        for(int cycle=1;cycle<=2;cycle++){
            final int completed=cycle;
            if(cycle==2)sequence.thenExecute(()->{
                br.com.kraftcity.test.ForgeFixtures.setDayTime(merchant.l, 13000);
                work(merchant,1);
                br.com.kraftcity.test.ForgeFixtures.setDayTime(merchant.l, 1000);
                work(merchant,1);
            });
            sequence.thenWaitUntil(()->{
                IndustrialWork.tick(breeder.l,breeder.s);
                check(count(breeder,Items.MILK_BUCKET)+stock.countItem(Items.MILK_BUCKET)==1,
                    "waiting for real milk "+completed+", worker "+breeder.v.position()+", cows "+breeder.l.getEntitiesOfClass(net.minecraft.world.entity.animal.cow.Cow.class,IndustrialWork.area(breeder.l,breeder.s)).size()+", time "+breeder.l.getDayTime());
            })
                .thenWaitUntil(()->check(stock.countItem(Items.MILK_BUCKET)==1,"waiting for milk deposit "+completed))
                .thenExecute(()->{
                    merchant.v.setPos(Vec3.atBottomCenterOf(milkPos.west()));
                }).thenWaitUntil(()->{
                    work(merchant,1);
                    check(count(merchant,Items.MILK_BUCKET)==1,"pastry did not withdraw milk "+completed
                            +", stock "+stock.countItem(Items.MILK_BUCKET)+", status "+merchant.s.commerce
                            +", worker "+merchant.v.position()+", source "
                            +br.com.kraftcity.logistics.DiscardBinding.boundPosition(breeder.l,breeder.s)
                            +", quotas "+SpecialtyWork.visibleQuotas(merchant.l,merchant.s,merchant.v));
                }).thenExecute(()->{
                    merchant.v.setPos(Vec3.atBottomCenterOf(merchant.p.above()));
                    work(merchant,1200);
                    check(count(merchant,Items.CAKE)==1&&stock.countItem(Items.BUCKET)==0,"cake or bucket staged incorrectly");
                    merchant.v.setPos(Vec3.atBottomCenterOf(milkPos.west()));
                }).thenWaitUntil(()->{
                    work(merchant,1);
                    check(stock.countItem(Items.BUCKET)==1&&merchant.s.getItem(EmploymentData.BAKER_OUTPUT).is(Items.CAKE),
                        "bucket did not return before the cake delivery");
                }).thenExecute(()->{
                    merchant.v.setPos(Vec3.atBottomCenterOf(cakePos.south()));
                }).thenWaitUntil(()->{
                    work(merchant,1);
                    check(cakes.countItem(Items.CAKE)==completed,"cake delivery");
                }).thenExecute(()->{
                    merchant.v.setPos(Vec3.atBottomCenterOf(merchant.p.above()));
                    work(merchant,1);
                }).thenWaitUntil(()->{
                    IndustrialWork.tick(breeder.l,breeder.s);
                    int workerBuckets=count(breeder,Items.BUCKET)+count(breeder,Items.MILK_BUCKET);
                    check(stock.countItem(Items.BUCKET)==0&&workerBuckets==1,
                            "breeder did not recover the bucket in cycle "+completed+" at "+breeder.v.position()
                                +", chest="+stock.countItem(Items.BUCKET)+", worker="+workerBuckets);
                });
        }
        sequence.thenExecute(()->{breeder.v.setNoAi(true);area.release();}).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=130,environment="residenciasaldeoes:batch/kc155_bucket_origins")
    public static void full_supplier_keeps_its_receipts_until_a_grouped_return(GameTestHelper h){
        var f=fixture(h,Profession.CONFECTIONER);
        var first=source(f,Profession.BUTCHER,f.p.east(4));
        var second=source(f,Profession.BUTCHER,f.p.south(4));
        for(var cell:BlockPos.betweenClosed(f.p.offset(-2,0,-2),f.p.offset(7,0,6)))
            if(!cell.equals(f.p)&&!cell.equals(first.pos)&&!cell.equals(second.pos))f.l.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
        var full=barrel(f,first.pos.east());
        var open=barrel(f,second.pos.south());
        bind(first,full);
        bind(second,open);
        for(int slot=0;slot<full.getContainerSize();slot++)full.setItem(slot,new ItemStack(Items.COBBLESTONE,64));
        var product=barrel(f,f.p.east(2).above());
        bind(f.s,product);
        f.s.setItem(EmploymentData.BAKER_OUTPUT,new ItemStack(Items.CAKE));
        var pending=new ListTag();
        for(var supplier:List.of(first,first,second)){
            var receipt=new CompoundTag();
            receipt.store("station", net.minecraft.core.UUIDUtil.CODEC,supplier.id);
            receipt.store("container", net.minecraft.core.UUIDUtil.CODEC,supplier.industry.read("discard_binding_id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
            receipt.putLong("pos",supplier.industry.getLongOr("discard_binding_pos", 0L));
            receipt.putString("dimension",f.l.dimension().identifier().toString());
            pending.add(receipt);
        }
        var otherReceipt=pending.remove(2);
        f.s.commerce.put("empty_bucket_returns",pending);
        f.v.setPos(Vec3.atBottomCenterOf(product.getBlockPos().west()));
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(()->{
            check(f.v.onGround(),"confectioner not on the test floor");
            work(f,1);
            check(product.countItem(Items.CAKE)==1&&pending.size()==2,"full supplier blocked cake delivery");
        }).thenExecute(()->{
            f.v.setNoAi(true);
            pending.add(otherReceipt);
            f.v.setPos(Vec3.atBottomCenterOf(open.getBlockPos().west()));
        }).thenWaitUntil(()->{
            work(f,1);
            check(open.countItem(Items.BUCKET)==1&&full.countItem(Items.BUCKET)==0&&pending.size()==2,
                    "blocked supplier's buckets were lost or returned to a different chest: open="+open.countItem(Items.BUCKET)+", full="+full.countItem(Items.BUCKET)+", pending="+pending.size()+", worker="+f.v.position());
        }).thenExecute(()->{
            full.setItem(0,ItemStack.EMPTY);
            f.v.setPos(Vec3.atBottomCenterOf(full.getBlockPos().south()));
        }).thenWaitUntil(()->{
            work(f,1);
            check(full.countItem(Items.BUCKET)==2&&open.countItem(Items.BUCKET)==1&&pending.isEmpty(),
                    "two receipts of the same supplier did not return together");
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=45,environment="residenciasaldeoes:batch/kc155_quota_snapshot")
    public static void displayed_pastry_quotas_follow_persisted_counters_and_shift(GameTestHelper h){
        var f=fixture(h,Profession.CONFECTIONER);
        var before=br.com.kraftcity.commerce.SpecialtyWork.visibleQuotas(f.l,f.s,f.v);
        check(before.size()==4&&before.stream().allMatch(entry->entry.used()==0&&entry.limit()==3),"initial quota");
        var totals=f.v.getPersistentData().getCompoundOrEmpty("KraftCityCommercialQuota").getCompoundOrEmpty("confectioner");
        totals.putInt("minecraft:wheat",1);
        totals.putInt("minecraft:milk_bucket",1);
        level(f,3,50);
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 4000);
        var same=br.com.kraftcity.commerce.SpecialtyWork.visibleQuotas(f.l,f.s,f.v);
        check(same.stream().allMatch(entry->entry.limit()==5)
            &&same.stream().filter(entry->entry.used()==1).count()==2,"day command or level reset actual totals");
        var restored=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        br.com.kraftcity.test.ForgeFixtures.loadEntity(restored, br.com.kraftcity.test.ForgeFixtures.saveEntity(f.v));
        check(SpecialtyWork.visibleQuotas(f.l,f.s,restored).equals(same),"saved pastry counters changed on load");
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 13000);
        br.com.kraftcity.commerce.SpecialtyWork.visibleQuotas(f.l,f.s,f.v);
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 1000);
        check(br.com.kraftcity.commerce.SpecialtyWork.visibleQuotas(f.l,f.s,f.v).stream().allMatch(entry->entry.used()==0),
            "dawn did not reset the snapshot");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=180,environment="residenciasaldeoes:batch/commercial_empty_bucket_reclaim")
    public static void breeder_reclaims_empty_bucket_and_leaves_other_discard_items(GameTestHelper h) {
        var f=fixture(h,Profession.BAKER);
        var breeder=industrialSource(h,f,Profession.BREEDER);
        var target=breeder.p.south(2);
        for(var floor:BlockPos.betweenClosed(breeder.p.offset(-3,-1,-3),breeder.p.offset(3,-1,4)))
            f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        var box=barrel(f,target);
        bind(breeder.s,box);
        box.setItem(0,new ItemStack(Items.BUCKET));
        box.setItem(1,new ItemStack(Items.COOKED_BEEF,3));
        breeder.v.setPos(Vec3.atBottomCenterOf(target.west()));
        breeder.v.setNoAi(false);
        h.startSequence().thenWaitUntil(()->check(count(breeder,Items.BUCKET)==1,"empty bucket not retrieved"))
                .thenIdle(50).thenExecute(()->{
                    check(count(breeder,Items.BUCKET)==1&&box.countItem(Items.BUCKET)==0
                            &&box.countItem(Items.COOKED_BEEF)==3,"bucket loop or unrelated inventory change");
                    breeder.v.setNoAi(true);
                }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=460,environment="residenciasaldeoes:batch/commercial_legacy_bucket_return")
    public static void loaded_confectioner_walks_to_return_two_existing_buckets_for_milking(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(4096,0,4096));
        area.whenReady(h,()->legacyBucketReturn(h,area));
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=460,environment="residenciasaldeoes:batch/legacy_bucket_supplier_detour")
    public static void confectioner_keeps_the_accessible_legacy_bucket_supplier(GameTestHelper h) {
        var area = new IsolatedGameTestArea(h, new BlockPos(152576, 0, 157696));
        var origin = h.absolutePos(new BlockPos(8, 54, 8)).offset(area.offset);
        area.include(origin.west(23));
        area.include(origin.east(21));
        area.whenReady(h, () -> {
            var merchant = fixture(h, Profession.CONFECTIONER, 52, area.offset);
            var level = merchant.l;
            var post = merchant.p;
            for (var ground : BlockPos.betweenClosed(post.offset(-23, 0, -6), post.offset(21, 0, 6))) {
                if (!ground.equals(post) && !ground.equals(merchant.home)) {
                    level.setBlockAndUpdate(ground, Blocks.STONE.defaultBlockState());
                }
            }
            for (var wall : BlockPos.betweenClosed(post.offset(12, 1, -3), post.offset(18, 1, 3))) {
                if (wall.getX() == post.getX() + 12 || wall.getX() == post.getX() + 18
                        || Math.abs(wall.getZ() - post.getZ()) == 3) {
                    level.setBlockAndUpdate(wall, Blocks.OAK_FENCE.defaultBlockState());
                }
            }
            var inaccessible = barrel(merchant, post.east(13).above());
            var accessible = barrel(merchant, post.west(19).above());
            bind(source(merchant, Profession.BREEDER, post.east(15)), inaccessible);
            bind(source(merchant, Profession.BREEDER, post.west(21)), accessible);
            merchant.s.setItem(0, new ItemStack(Items.BUCKET));
            merchant.v.setPos(Vec3.atBottomCenterOf(post.east(10).above()));
            merchant.v.setNoAi(false);
            h.startSequence().thenIdle(15).thenExecute(() -> {
                check(accessible.countItem(Items.BUCKET) == 0, "The bucket reached the supplier remotely");
            }).thenWaitUntil(() -> {
                check(accessible.countItem(Items.BUCKET) == 1, "The confectioner did not keep the route to the accessible supplier at " + merchant.v.position());
                check(inaccessible.countItem(Items.BUCKET) == 0 && count(merchant, Items.BUCKET) == 0,
                    "The legacy bucket was duplicated or went to the blocked supplier");
                check(merchant.v.distanceToSqr(Vec3.atCenterOf(accessible.getBlockPos())) <= 9,
                    "Return did not finish in physical reach of the supplier");
            }).thenExecute(() -> {
                merchant.v.discard();
                area.release();
            }).thenSucceed();
        });
    }

    private static void legacyBucketReturn(GameTestHelper h,IsolatedGameTestArea area){
        var merchant=fixture(h,Profession.CONFECTIONER,52,area.offset);
        var breeder=industrialSource(h,merchant,Profession.BREEDER);
        var l=merchant.l;
        for(var floor:BlockPos.betweenClosed(merchant.p.offset(-3,0,-5),breeder.p.offset(4,0,5))){
            for(int above=1;above<=4;above++)l.setBlock(floor.above(above),Blocks.AIR.defaultBlockState(),3);
            if(!floor.equals(merchant.p)&&!floor.equals(breeder.p))l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        }
        var door=merchant.p.east(3).above();
        for(var pos:BlockPos.betweenClosed(door.south(5),door.north(5).above(3)))
            l.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
        var closed=Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING,Direction.EAST);
        l.setBlockAndUpdate(door,closed);
        l.setBlockAndUpdate(door.above(),closed.setValue(DoorBlock.HALF,DoubleBlockHalf.UPPER));
        var chest=barrel(merchant,breeder.p.east(2).above());
        bind(breeder.s,chest);
        merchant.s.setItem(0,new ItemStack(Items.BUCKET,2));
        merchant.s.commerce.putBoolean("specialty_slots",true);
        for(int slot=0;slot<SpecialtyWork.CAKE_INPUTS.size();slot++)
            merchant.s.setItem(EmploymentData.SPECIALTY_INPUT+slot,new ItemStack(SpecialtyWork.CAKE_INPUTS.get(slot)));
        merchant.s.commerce.putInt("elapsed",50);
        merchant.v.setPos(Vec3.atBottomCenterOf(merchant.p.above()));
        merchant.v.setNoAi(false);
        var crossedDoor=new boolean[1];
        h.onEachTick(()->crossedDoor[0]|=l.getBlockState(door).getValue(DoorBlock.OPEN));
        h.startSequence().thenWaitUntil(()->check(chest.countItem(Items.BUCKET)==2,"Two existing buckets did not reach the breeder: "+chest.countItem(Items.BUCKET)+", worker "+merchant.v.position()+", status "+merchant.s.commerce+", bound "+br.com.kraftcity.logistics.DiscardBinding.boundPosition(l,breeder.s)))
            .thenExecute(()->{
                check(crossedDoor[0]&&merchant.v.getX()>door.getX()&&merchant.v.distanceToSqr(Vec3.atCenterOf(chest.getBlockPos()))<=9,
                    "Legacy return bypassed the closed door or did not arrive physically");
                check(count(merchant,Items.BUCKET)==0&&count(merchant,Items.CAKE)==0&&merchant.s.commerce.getIntOr("elapsed", 0)==50,
                    "Returned buckets were duplicated or production took priority");
                merchant.v.setNoAi(true);
                var cow=net.minecraft.world.entity.EntityType.COW.create(l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                cow.setPos(Vec3.atBottomCenterOf(breeder.p.south().above()));
                cow.setNoAi(true);
                cow.setPersistenceRequired();
                cow.getPersistentData().store("KCIndustryStation",net.minecraft.core.UUIDUtil.CODEC, breeder.s.id);
                check(l.addFreshEntity(cow),"Cow missing");
                breeder.v.setPos(Vec3.atBottomCenterOf(breeder.p.east().above()));
                breeder.v.setNoAi(false);
            }).thenWaitUntil(()->check(chest.countItem(Items.BUCKET)==0&&count(breeder,Items.BUCKET)==1
                &&count(breeder,Items.MILK_BUCKET)+chest.countItem(Items.MILK_BUCKET)==1,"Breeder did not reclaim both buckets and reuse one for milking"))
            .thenExecute(()->{
                breeder.v.setNoAi(true);
                area.release();
            }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/commerce")
    public static void smoker_requires_the_exact_safe_front_and_processes_leftmost_raw_meat(GameTestHelper h) {
        var f=fixture(h,Profession.GRILL_COOK);
        var post=f.l.getBlockState(f.p);
        var front=f.p.relative(post.getValue(WorkBlock.FACING));
        var area=IndustrialWork.area(f.l,f.s);
        check(area.getXsize()==15&&area.getYsize()==15&&area.getZsize()==15&&area.minY==f.p.getY(),"smoker bounds");
        f.s.setItem(1,new ItemStack(Items.PORKCHOP));
        f.s.setItem(2,new ItemStack(Items.BEEF));
        f.s.setItem(30,new ItemStack(Items.COAL));
        f.l.setBlockAndUpdate(front,Blocks.STONE.defaultBlockState());
        work(f,1200);
        check(f.s.commerce.getIntOr("elapsed", 0)==0&&count(f,Items.PORKCHOP)==1,"smoker produced through obstruction");
        f.l.removeBlock(front,false);
        work(f,600);
        f.s.setItem(2,new ItemStack(Items.CHICKEN));
        work(f,600);
        check(f.s.removeItem(EmploymentData.BAKER_OUTPUT,1).is(Items.COOKED_PORKCHOP),"active input changed");
        work(f,1200);
        check(f.s.getItem(EmploymentData.BAKER_OUTPUT).is(Items.COOKED_CHICKEN),"left-to-right scan did not refresh");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/commerce")
    public static void commercial_two_menus_and_reconnection_point_to_exact_same_persistent_inventory(GameTestHelper h){
        var f=fixture(h,Profession.BAKER);f.s.setItem(0,new ItemStack(Items.WHEAT,3));work(f,600);
        var a=new WorkMenu(1,f.player.getInventory(),f.s,false,null);var b=new WorkMenu(2,f.player.getInventory(),f.s,false,f.v.getUUID());
        check(a.inventory==b.inventory&&a.slots.stream().filter(net.minecraft.world.inventory.Slot::isActive).count()==47,"commercial shared menu");var reconnected=new WorkMenu(3,f.player.getInventory(),f.s,false,null);check(reconnected.inventory==a.inventory&&f.s.commerce.getIntOr("elapsed", 0)==600,"reconnect lost partial/inventory");h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100,environment="residenciasaldeoes:batch/baker_quota")
    public static void baker_retries_empty_bound_chest_then_deposits_nine_plus_six(GameTestHelper h) {
        var f = fixture(h, Profession.BAKER);
        var farmer = source(f, Profession.FARMER, f.p.east(6));
        var target = f.p.east(5);
        var supply = barrel(f, target);
        bind(farmer, supply);
        var personal = barrel(f, f.p.east());
        personal.setItem(0, new ItemStack(Items.WHEAT, 64));
        var output = barrel(f, f.p.west());
        bind(f.s, output);
        supply.setItem(1, new ItemStack(Items.WHEAT_SEEDS, 4));
        work(f, 20);
        check(br.com.kraftcity.commerce.BakerWork.collected(f.l, f.v)==0, "empty source spent quota");
        h.startSequence().thenExecuteAfter(2,()->supply.setItem(0,new ItemStack(Items.WHEAT,9)))
                .thenWaitUntil(() -> {
                    f.v.setPos(Vec3.atBottomCenterOf(target.south()));
                    work(f,20);
                    check(count(f,Items.WHEAT)==9,"waiting for first restock");
                }).thenExecute(() -> {
                    deliverBakeryTestWave(f,output,9,0);
                    supply.setItem(0,new ItemStack(Items.WHEAT,6));
                }).thenWaitUntil(() -> {
                    f.v.setPos(Vec3.atBottomCenterOf(target.south()));
                    work(f,20);
                    check(count(f,Items.WHEAT)==6,"waiting for second restock");
                }).thenExecute(() -> {
                    deliverBakeryTestWave(f,output,6,3);
                    f.v.setPos(Vec3.atBottomCenterOf(target.south()));
                    work(f,20);
                    check(supply.getItem(0).isEmpty() && supply.getItem(1).getCount()==4
                            && personal.getItem(0).getCount()==64,"quota or source isolation failed");
                    check(BakerWork.collected(f.l,f.v)==15,"quota is not cumulative");
                }).thenSucceed();
    }

    private static void deliverBakeryTestWave(F f, BarrelBlockEntity output, int wheat, int previous) {
        work(f,1200);
        check(count(f,Items.BREAD)==0,"baked remotely");
        for(int loaf=1;loaf<=wheat/3;loaf++){
            f.v.setPos(Vec3.atBottomCenterOf(f.p.above()));
            work(f,1200);
            check(count(f,Items.WHEAT)==wheat-loaf*3&&count(f,Items.BREAD)==1,"wrong recipe ratio");
            f.v.setPos(Vec3.atBottomCenterOf(output.getBlockPos().south()));
            work(f,20);
            check(count(f,Items.BREAD)==0&&output.countItem(Items.BREAD)==previous+loaf,"individual delivery failed");
        }
        f.v.setPos(Vec3.atBottomCenterOf(f.p.above()));
        CommercialWork.step(f.l,f.s,0);
    }

    // Loading the isolated chunks precedes the normal 40-tick supplier retry.
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=105,environment="residenciasaldeoes:batch/baker_remainders")
    public static void baker_combines_small_supplies_from_two_bound_farmers(GameTestHelper h) {
        // Universal supply can legitimately use nearby chests left by other batches.
        var area=new IsolatedGameTestArea(h,new BlockPos(36864,0,24576));
        area.whenReady(h,()->exerciseBakerRemainders(h,area));
    }

    private static void exerciseBakerRemainders(GameTestHelper h,IsolatedGameTestArea area) {
        var f=fixture(h,Profession.BAKER,0,area.offset);
        var first=barrel(f,f.p.east(5));
        var second=barrel(f,f.p.west(5));
        bind(source(f,Profession.FARMER,f.p.east(6)),first);
        bind(source(f,Profession.FARMER,f.p.west(6)),second);
        first.setItem(0,new ItemStack(Items.WHEAT,1));
        f.v.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(first.getBlockPos().south()));
        work(f,20);
        f.v.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(f.p.above()));
        work(f,20);
        check(count(f,Items.WHEAT)==1&&count(f,Items.BREAD)==0,"one wheat was lost or baked");
        second.setItem(0,new ItemStack(Items.WHEAT,2));
        h.startSequence().thenWaitUntil(() -> {
            f.v.setPos(Vec3.atBottomCenterOf(second.getBlockPos().south()));
            work(f,20);
            check(count(f,Items.WHEAT)==3,"waiting for second farmer's wheat: "+f.s.commerce);
        }).thenExecute(() -> {
            f.v.setPos(Vec3.atBottomCenterOf(f.p.above()));
            work(f,1200);
            check(count(f,Items.BREAD)==1&&count(f,Items.WHEAT)==0&&BakerWork.collected(f.l,f.v)==3,
                    "remainders were not conserved: "+f.s.commerce);
        }).thenExecute(area::release).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/baker_levels")
    public static void baker_uses_current_level_and_preserves_quota_on_same_day_reload(GameTestHelper h) {
        var f = fixture(h, Profession.BAKER);
        var farmer = source(f, Profession.FARMER, f.p.east(6));
        var target = f.p.east(5);
        var supply = barrel(f, target);
        bind(farmer, supply);
        supply.setItem(0, new ItemStack(Items.WHEAT,64));
        supply.setItem(1, new ItemStack(Items.WHEAT,64));
        supply.setItem(2, new ItemStack(Items.WHEAT,64));
        for (int level = 1; level <= 5; level++) {
            level(f, level, (level-1)*25L);
            f.v.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(f.p.above()));
            f.v.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(target.south()));
            work(f, 1);
            check(count(f,Items.WHEAT)==(level==1?63:21),"level "+level+" increase reused already-spent quota: stock="+count(f,Items.WHEAT)+" collected="+BakerWork.collected(f.l,f.v)+" "+f.s.commerce);
            check(br.com.kraftcity.commerce.BakerWork.collected(f.l,f.v)==21*(level+2), "wrong cumulative level quota");
            f.v.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(f.p.above()));
            work(f, 1);
            for(int slot=0;slot<27;slot++)if(f.s.getItem(slot).is(Items.WHEAT))f.s.setItem(slot,ItemStack.EMPTY);
            f.s.setItem(EmploymentData.BAKER_INPUT,ItemStack.EMPTY);
            CommercialWork.cancel(f.s);
        }
        var copy = net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        br.com.kraftcity.test.ForgeFixtures.loadEntity(copy, br.com.kraftcity.test.ForgeFixtures.saveEntity(f.v));
        check(br.com.kraftcity.commerce.BakerWork.collected(f.l,copy)==147,"same day deserialization lost quota");
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 22999);
        check(br.com.kraftcity.commerce.BakerWork.collected(f.l,copy)==147,"reset before professional day");
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 23000);
        check(BakerWork.collected(f.l,copy)==0,"did not reset at professional day");
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 1000);
        check(BakerWork.collected(f.l,f.v)==0,"same transition was missed for another loaded worker");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/commerce")
    public static void loaded_double_chest_is_one_deterministic_container(GameTestHelper h){
        var f=fixture(h,Profession.BAKER);var left=f.p.west();var right=left.south();
        var state=Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING,Direction.EAST);
        f.l.setBlock(left,state.setValue(ChestBlock.TYPE,ChestType.LEFT),3);f.l.setBlock(right,state.setValue(ChestBlock.TYPE,ChestType.RIGHT),3);DiscardChests.invalidate(f.l);
        var found=DiscardChests.around(f.l,f.s,IndustrialWork.area(f.l,f.s));check(found.stream().filter(a->a.pos().equals(left)||a.pos().equals(right)).count()==1,"double chest duplicated candidate");
        check(found.stream().filter(a->a.pos().equals(left)||a.pos().equals(right)).findFirst().orElseThrow().inventory().getContainerSize()==54,"double chest inventory missing");h.succeed();
    }

    public static final class RemoveHousingOnAction {
        private final F fixture;public RemoveHousingOnAction(F f){fixture=f;}
        public void onCommercialHousingRace(WorkActionEvent e){if(e.station.id.equals(fixture.s.id)&&e.action.equals("commercial_produce"))ResidenceData.get(fixture.l).unlink(fixture.l,fixture.v.getUUID());}
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/commerce")
    public static void housing_removed_by_event_during_transaction_cannot_produce_or_credit_null_worker(GameTestHelper h){
        var f=fixture(h,Profession.BAKER);f.s.setItem(0,new ItemStack(Items.WHEAT,3));var listener=new RemoveHousingOnAction(f);var workListener = br.com.kraftcity.test.ForgeFixtures.observe(WorkActionEvent.class, listener::onCommercialHousingRace);
        try{work(f,1200);check(f.s.worker==null&&count(f,Items.WHEAT)==3&&count(f,Items.BREAD)==0,"housing event race produced items");WorkforceData.get(f.l).save(new CompoundTag());}
        finally{net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(workListener);}h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/commerce")
    public static void farmer_cane_waits_for_natural_three_high_and_does_not_build_or_break_oversized_columns(GameTestHelper h){
        var f=fixture(h,Profession.CONFECTIONER);var farm=industrialSource(h,f,Profession.FARMER);farm.s.setItem(27,new ItemStack(Items.IRON_HOE));farm.s.setItem(0,new ItemStack(Items.SUGAR_CANE,25));var root=farm.p.east().above();farm.v.setPos(root.getX()+.5,root.getY(),root.getZ()+.5);
        farm.l.setBlock(root.below(2),Blocks.STONE.defaultBlockState(),3);farm.l.setBlock(root.below(),Blocks.SAND.defaultBlockState(),3);farm.l.setBlock(root.below().south(),Blocks.WATER.defaultBlockState(),3);
        farm.l.setBlock(root,Blocks.SUGAR_CANE.defaultBlockState(),3);farm.l.setBlock(root.above(),Blocks.SUGAR_CANE.defaultBlockState(),3);IndustrialWork.tick(farm.l,farm.s);
        check(farm.l.getBlockState(root.above()).is(Blocks.SUGAR_CANE)&&farm.l.getBlockState(root.above(2)).isAir()&&count(farm,Items.SUGAR_CANE)==25,"immature cane harvested or instant maturity planted");
        farm.l.setBlock(root.above(2),Blocks.SUGAR_CANE.defaultBlockState(),3);farm.l.setBlock(root.above(3),Blocks.SUGAR_CANE.defaultBlockState(),3);IndustrialWork.tick(farm.l,farm.s);
        check(farm.l.getBlockState(root.above(3)).is(Blocks.SUGAR_CANE)&&count(farm,Items.SUGAR_CANE)==25,"oversized column partially destroyed");
        farm.l.setBlock(root.above(3),Blocks.AIR.defaultBlockState(),3);IndustrialWork.tick(farm.l,farm.s);var drops=farm.l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(root)).inflate(1,3,1),e->e.getItem().is(Items.SUGAR_CANE));
        check(count(farm,Items.SUGAR_CANE)==25&&drops.stream().mapToInt(e->e.getItem().getCount()).sum()==2
            &&farm.l.getBlockState(root).is(Blocks.SUGAR_CANE)&&farm.l.getBlockState(root.above()).isAir(),"mature cane harvest");h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=360,environment="residenciasaldeoes:batch/baker_distance_selection")
    public static void baker_withdraws_only_at_eligible_supply_distances(GameTestHelper h) {
        checkSupplyDistances(h,Profession.BAKER);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=360,environment="residenciasaldeoes:batch/pastry_distance_selection")
    public static void confectioner_withdraws_only_at_eligible_supply_distances(GameTestHelper h) {
        checkSupplyDistances(h,Profession.CONFECTIONER);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=360,environment="residenciasaldeoes:batch/grill_distance_selection")
    public static void grill_withdraws_only_at_eligible_supply_distances(GameTestHelper h) {
        checkSupplyDistances(h,Profession.GRILL_COOK);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=360,environment="residenciasaldeoes:batch/shepherd_distance_selection")
    public static void industry_withdraws_only_at_eligible_supply_distances(GameTestHelper h) {
        checkSupplyDistances(h,Profession.SHEPHERD);
    }

    private static void checkSupplyDistances(GameTestHelper h,Profession job) {
        int[] distances={20,50,80,99,100,101,150,250};
        var area=new IsolatedGameTestArea(h,new BlockPos(131072,0,20480+1024*job.ordinal()));
        var requester=h.absolutePos(new BlockPos(8,82,8)).offset(area.offset);
        if(job==Profession.SHEPHERD)requester=requester.east(6);
        for(int distance:distances)area.include(requester.east(distance),requester.east(distance).south(3));
        area.whenReady(h,()->exerciseSupplyDistances(h,job,distances,area));
    }

    private static void exerciseSupplyDistances(GameTestHelper h,Profession job,int[] distances,IsolatedGameTestArea area) {
        boolean industrial=job==Profession.SHEPHERD;
        var merchant=fixture(h,industrial?Profession.BAKER:job,80,area.offset);
        var f=industrial?industrialSource(h,merchant,job):merchant;
        level(f,5,100);
        var stocks=new ArrayList<BarrelBlockEntity>();
        var items=new ArrayList<Item>();
        for(int index=0;index<distances.length;index++){
            var pos=f.p.east(distances[index]);
            var supplierPos=pos.south(3);
            f.l.setBlock(pos.south().below(),Blocks.STONE.defaultBlockState(),3);
            f.l.setBlock(pos.south(),Blocks.AIR.defaultBlockState(),3);
            f.l.setBlock(pos.south().above(),Blocks.AIR.defaultBlockState(),3);
            var item=switch(job){
                case GRILL_COOK->Items.BEEF;
                case CONFECTIONER->switch(index%4){
                    case 1->Items.SUGAR_CANE;
                    case 2->Items.EGG;
                    case 3->Items.MILK_BUCKET;
                    default->Items.WHEAT;
                };
                default->Items.WHEAT;
            };
            var supplier=Profession.COLLECTOR;
            var stock=barrel(f,pos);
            stock.setItem(1,new ItemStack(Items.CARROT));
            bind(source(f,supplier,supplierPos),stock);
            stocks.add(stock);
            items.add(item);
        }
        var sequence=h.startSequence().thenIdle(12);
        for(int index=0;index<distances.length;index++){
            int distance=distances[index];
            var stock=stocks.get(index);
            var item=items.get(index);
            Runnable attempt=()->{
                if(industrial)SpecialtyWork.supplyFromProfession(f.l,f.s,f.v,Profession.FARMER,stack->stack.is(item),1);
                else work(f,1);
            };
            sequence.thenExecute(()->{
                stock.setItem(0,new ItemStack(item));
                f.s.commerce.remove("baker_return");
                // Start next to the chest to exercise eligibility measured from the requester post.
                f.v.setPos(Vec3.atBottomCenterOf(stock.getBlockPos().south()));
            });
            if(distance<=100){
                sequence.thenWaitUntil(()->{
                    attempt.run();
                    check(stock.countItem(item)==0&&count(f,item)==1,"Waiting for "+job+" at "+distance);
                });
            }else{
                sequence.thenExecuteFor(45,attempt).thenExecute(()->
                    check(stock.countItem(item)==1&&count(f,item)==0,job+" accepted a source at "+distance));
            }
            sequence.thenExecute(()->{
                check(stock.countItem(Items.CARROT)==1,"An unrelated item was taken at "+distance);
                stock.setItem(0,ItemStack.EMPTY);
                for(int slot=0;slot<EmploymentData.PAYMENT;slot++)f.s.setItem(slot,ItemStack.EMPTY);
            });
        }
        sequence.thenExecute(()->{
            if(job==Profession.BAKER)check(BakerWork.collected(f.l,f.v)==5,"Incorrect cumulative wheat tally");
            area.release();
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1300,environment="residenciasaldeoes:batch/baker_real_two_trips")
    public static void baker_walks_two_real_supply_and_delivery_trips_at_level_one(GameTestHelper h) {
        // Fixtures at other elevations can now supply this baker if they share its horizontal range.
        var area=new IsolatedGameTestArea(h,new BlockPos(4096,0,3072));
        area.whenReady(h,()->exerciseBakerRoundTrips(h,area));
    }

    private static void exerciseBakerRoundTrips(GameTestHelper h,IsolatedGameTestArea area) {
        var f=fixture(h,Profession.BAKER,40,area.offset);
        var sourceChunk=new ChunkPos(f.p.east(20));
        boolean extraChunk=f.l.setChunkForced(sourceChunk.x,sourceChunk.z,true);
        for(var floor:BlockPos.betweenClosed(f.p.offset(-4,-1,-4),f.p.offset(30,-1,4)))
            f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        var farmer=source(f,Profession.FARMER,f.p.east(20));
        var resident=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        resident.setPos(Vec3.atBottomCenterOf(farmer.pos.south()));
        resident.setNoAi(true);
        f.l.addFreshEntity(resident);
        check(ResidenceData.get(f.l).link(f.l,f.home,resident).equals("ok"),"link farmer");
        var employer=WorkerActor.get(f.l,new GameProfile(UUID.randomUUID(),"BakerSupplyEmployer"));
        employer.setPos(resident.position());
        farmer.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,10));
        check(Employment.hire(employer,farmer,resident.getUUID(),Profession.FARMER).equals("ok"),"hire farmer");
        var supply=barrel(f,f.p.east(19));
        bind(farmer,supply);
        var output=barrel(f,f.p.west(3));
        bind(f.s,output);
        supply.setItem(0,new ItemStack(Items.WHEAT,9));
        supply.setItem(1,new ItemStack(Items.WHEAT_SEEDS,4));
        f.v.setNoAi(false);
        boolean[] walked={false,false};
        h.onEachTick(()->{
            if(f.v.getNavigation().isDone()||Employment.fleeing(f.v))return;
            String status=f.s.commerce.getStringOr("status", "");
            int route=status.startsWith("Buscando trigo")?0:status.startsWith("Levando um pão")?1:-1;
            if(route<0)return;
            double speed=f.v.getMoveControl().getSpeedModifier();
            if(speed==Employment.WALK_SPEED)walked[route]=true;
            check(speed<=Employment.WALK_SPEED,"Baker ran along a professional route: "+speed);
        });
        h.startSequence().thenExecuteAfter(15,()->check(supply.countItem(Items.WHEAT)==9,"distant wheat extracted"))
            .thenWaitUntil(()->check(BakerWork.collected(f.l,f.v)==9,"waiting for first physical collection "+f.v.position()))
            .thenExecute(()->check(f.v.distanceToSqr(Vec3.atCenterOf(supply.getBlockPos()))<=4,"took wheat out of reach"))
            .thenWaitUntil(()->check(f.v.blockPosition().equals(f.p.above()),"waiting first physical return "+f.v.position()+" post="+f.p+" status="+f.s.commerce+" path="+f.v.getNavigation().getTargetPos()))
            .thenWaitUntil(()->{
                if(f.v.position().distanceToSqr(Vec3.atBottomCenterOf(f.p.above()))<.0009)work(f,1200);
                check(output.countItem(Items.BREAD)==3,"waiting first physical delivery "+f.v.position());
            })
            .thenExecute(()->supply.setItem(0,new ItemStack(Items.WHEAT,6)))
            .thenWaitUntil(()->check(BakerWork.collected(f.l,f.v)==15,"waiting second physical collection "+f.v.position()))
            .thenExecute(()->check(supply.countItem(Items.WHEAT)==0&&supply.countItem(Items.WHEAT_SEEDS)==4,"wrong supplier withdrawal"))
            .thenWaitUntil(()->check(f.v.blockPosition().equals(f.p.above()),"waiting second physical return "+f.v.position()))
            .thenWaitUntil(()->{
                if(f.v.position().distanceToSqr(Vec3.atBottomCenterOf(f.p.above()))<.0009)work(f,1200);
                check(output.countItem(Items.BREAD)==5,"waiting second physical delivery "+f.v.position());
            })
            .thenExecute(()->{
                check(count(f,Items.WHEAT)==0&&count(f,Items.BREAD)==0,"stock was duplicated");
                check(walked[0]&&walked[1],"Both professional paths must use the vanilla walking multiplier");
                f.v.setNoAi(true);
                if(extraChunk)f.l.setChunkForced(sourceChunk.x,sourceChunk.z,false);
                area.release();
            })
            .thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=60, environment="residenciasaldeoes:batch/baker_wheat_stock")
    public static void baker_collects_only_the_daily_deficit_including_reserved_wheat(GameTestHelper h) {
        var f=fixture(h,Profession.BAKER);
        var pos=f.p.east(2);
        var chest=barrel(f,pos);
        bind(source(f,Profession.FARMER,pos.east()),chest);
        var output=barrel(f,f.p.west(2));
        bind(f.s,output);
        for (var cell : List.of(pos.south(),output.getBlockPos().south())) f.l.setBlockAndUpdate(cell.below(),Blocks.STONE.defaultBlockState());
        f.s.setItem(0,new ItemStack(Items.WHEAT,5));
        chest.setItem(0,new ItemStack(Items.WHEAT,64));
        f.v.setPos(Vec3.atBottomCenterOf(pos.south()));
        work(f,1);
        check(chest.countItem(Items.WHEAT)==6&&BakerWork.collected(f.l,f.v)==58,"five stored wheat should leave a deficit of 58");
        for(int round=0;round<2;round++){
            f.v.setPos(Vec3.atBottomCenterOf(f.p.above()));
            work(f,1200);
            check(f.s.getItem(EmploymentData.BAKER_OUTPUT).is(Items.BREAD)&&f.s.getItem(EmploymentData.BAKER_OUTPUT).getCount()==7,"could not finish test batch");
            f.s.setItem(EmploymentData.BAKER_OUTPUT,ItemStack.EMPTY);
        }
        f.s.setItem(0,new ItemStack(Items.WHEAT,3));
        f.s.setItem(EmploymentData.BAKER_INPUT,new ItemStack(Items.WHEAT,2));
        for(int slot=1;slot<BakerWork.STORAGE;slot++)f.s.setItem(slot,ItemStack.EMPTY);
        f.v.setPos(Vec3.atBottomCenterOf(pos.south()));
        work(f,1);
        check(chest.countItem(Items.WHEAT)==1&&BakerWork.collected(f.l,f.v)==63,"the remaining daily collection allowance was five wheat");
        var restored=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        br.com.kraftcity.test.ForgeFixtures.loadEntity(restored, br.com.kraftcity.test.ForgeFixtures.saveEntity(f.v));
        check(BakerWork.collected(f.l,restored)==63,"same-day reload reset the withdrawal counter");
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 22999);
        BakerWork.collected(f.l,f.v);
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 23000);
        chest.setItem(0,new ItemStack(Items.WHEAT,64));
        work(f,1);
        check(chest.countItem(Items.WHEAT)==11&&count(f,Items.WHEAT)==63,"the new shift ignored its ten carried wheat");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=2000,environment="residenciasaldeoes:batch/baker_square_corner")
    public static void baker_walks_to_a_valid_chest_at_the_far_square_corner(GameTestHelper h) {
        var f=fixture(h,Profession.BAKER,100);
        var corner=f.p.offset(100,0,100);
        var tickets=new HashSet<ChunkPos>();
        for (int step=0;step<=102;step++) {
            var center=f.p.offset(step,-1,step);
            for (var cell:BlockPos.betweenClosed(center.offset(-2,0,-2),center.offset(2,0,2))) {
                var chunk=new ChunkPos(cell);
                if(tickets.add(chunk)) f.l.setChunkForced(chunk.x,chunk.z,true);
                f.l.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
            }
        }
        var supplier=source(f,Profession.FARMER,corner.east(2));
        var container=barrel(f,corner);
        bind(supplier,container);
        container.setItem(0,new ItemStack(Items.WHEAT,15));
        check(ProfessionalSupply.sources(f.l,f.p,f.s,post->post==supplier).stream()
                .anyMatch(entry->entry.pos().equals(corner)),"valid bound corner was not discovered");
        f.v.setNoAi(false);
        f.v.setPos(Vec3.atBottomCenterOf(f.p.east()));
        h.startSequence().thenIdle(25).thenExecute(()->check(container.countItem(Items.WHEAT)==15,"remote removal in the square"))
                .thenWaitUntil(()->check(container.countItem(Items.WHEAT)==0&&BakerWork.collected(f.l,f.v)==15
                        &&f.v.distanceToSqr(Vec3.atCenterOf(corner))<=9,"waiting for physical corner collection "+f.v.position()))
                .thenExecute(()->{
                    f.v.setNoAi(true);
                    for(var chunk:tickets)f.l.setChunkForced(chunk.x,chunk.z,false);
                }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1900,environment="residenciasaldeoes:batch/baker_distance_100")
    public static void baker_walks_to_the_linked_barrel_at_100_blocks(GameTestHelper h) {
        var f = fixture(h, Profession.BAKER, 140);
        var block = f.p.east(100);
        var beyond = f.p.east(101);
        var source = source(f, Profession.LUMBERJACK, beyond.south(2));
        for (var floor : BlockPos.betweenClosed(f.p.offset(1, -1, -2), beyond.offset(1, -1, 2))) {
            f.l.setBlock(floor, Blocks.STONE.defaultBlockState(), 3);
        }
        var tickets = new HashSet<ChunkPos>();
        for (int x = 0; x <= 112; x += 16) {
            var chunk = new ChunkPos(f.p.east(x));
            if (f.l.setChunkForced(chunk.x, chunk.z, true)) tickets.add(chunk);
        }
        var rejected = barrel(f, beyond);
        rejected.setItem(0, new ItemStack(Items.WHEAT, 15));
        bind(source, rejected);
        f.v.setPos(Vec3.atBottomCenterOf(beyond.south()));
        work(f, 20);
        check(rejected.countItem(Items.WHEAT) == 15 && count(f, Items.WHEAT) == 0,
                "barrel at 101 blocks was accessed");
        var approved = barrel(f, block);
        approved.setItem(0, new ItemStack(Items.WHEAT, 15));
        bind(source, approved);
        var start = Vec3.atBottomCenterOf(f.p.east());
        f.v.setPos(start);
        f.v.setNoAi(false);
        h.startSequence().thenIdle(20).thenExecute(() ->
            check(approved.countItem(Items.WHEAT) == 15, "wheat was taken remotely"))
            .thenWaitUntil(() -> {
                check(count(f, Items.WHEAT) == 15, "waiting for walk to bound barrel: " + f.v.position());
                check(f.v.distanceToSqr(Vec3.atCenterOf(block)) < 16
                        && rejected.countItem(Items.WHEAT) == 15 && approved.isEmpty(),
                        "wrong source or remote withdrawal, worker=" + f.v.position()
                        + " at 100=" + approved.countItem(Items.WHEAT) + " at 101=" + rejected.countItem(Items.WHEAT));
            }).thenWaitUntil(() -> check(f.v.blockPosition().equals(f.p.above()), "waiting for return to bakery"))
            .thenExecute(() -> {
                f.v.setNoAi(true);
                for (var chunk : tickets) f.l.setChunkForced(chunk.x, chunk.z, false);
            }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1600,environment="residenciasaldeoes:batch/baker_closed_gates")
    public static void baker_crosses_two_closed_gates_visits_three_sources_and_delivers_individual_loaves(GameTestHelper h) {
        var area = new IsolatedGameTestArea(h, new BlockPos(65536,0,16384));
        area.include(h.absolutePos(new BlockPos(35,2,8)).offset(area.offset));
        area.whenReady(h, () -> exerciseThreeGatedSuppliers(h, area));
    }

    private static void exerciseThreeGatedSuppliers(GameTestHelper h, IsolatedGameTestArea area) {
        var f=fixture(h,Profession.BAKER,82,area.offset);
        for(var pos:BlockPos.betweenClosed(f.p.offset(-6,-1,-3),f.p.offset(27,-1,3)))
            f.l.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
        for(int x=-6;x<=27;x++)for(int z:new int[]{-2,2})
            f.l.setBlockAndUpdate(f.p.offset(x,0,z),Blocks.OAK_FENCE.defaultBlockState());
        var gate1=f.p.east(4);
        var gate2=f.p.east(9);
        var gateState=Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(net.minecraft.world.level.block.FenceGateBlock.FACING,net.minecraft.core.Direction.EAST);
        for(var gate:List.of(gate1,gate2)){
            f.l.setBlockAndUpdate(gate,gateState);
            for(int z:new int[]{-1,1})f.l.setBlockAndUpdate(gate.south(z),Blocks.OAK_FENCE.defaultBlockState());
        }
        int[] amount={5,7,3};
        var sources=new java.util.ArrayList<BarrelBlockEntity>();
        for(int i=0;i<amount.length;i++){
            var chest=barrel(f,f.p.offset(13+5*i,0,1));
            bind(source(f,Profession.FARMER,chest.getBlockPos().south(2)),chest);
            chest.setItem(0,new ItemStack(Items.WHEAT,amount[i]));
            sources.add(chest);
        }
        var output=barrel(f,f.p.offset(-4,0,1));
        bind(f.s,output);
        f.v.setNoAi(false);
        var center=Vec3.atBottomCenterOf(f.p.above());
        int[] loaf={0};
        boolean[] opened=new boolean[2];
        h.onEachTick(()->{
            opened[0]|=f.l.getBlockState(gate1).getValue(net.minecraft.world.level.block.FenceGateBlock.OPEN);
            opened[1]|=f.l.getBlockState(gate2).getValue(net.minecraft.world.level.block.FenceGateBlock.OPEN);
        });
        h.startSequence()
            .thenWaitUntil(()->check(sources.get(0).isEmpty(),"First closed gate blocked supply: "+f.v.position()))
            .thenExecute(()->check(sources.get(1).countItem(Items.WHEAT)==7,"Second source visited before first"))
            .thenWaitUntil(()->check(BakerWork.collected(f.l,f.v)==15,"Waiting for multi-source supply: "+f.v.position()))
            .thenExecute(()->check(sources.get(1).isEmpty()&&sources.get(2).isEmpty(),"Incomplete multi-source withdrawal"))
            .thenWaitUntil(()->{
                if (f.v.position().distanceToSqr(center)<.0009) work(f,1200);
                int delivered=output.countItem(Items.BREAD);
                if(delivered>loaf[0]){
                    check(delivered==loaf[0]+1,"Bulk delivery");
                    loaf[0]=delivered;
                }
                check(delivered==5&&f.v.position().distanceToSqr(center)<.0009,
                        "Waiting for individual deliveries and final return: "+delivered+" at "+f.v.position());
            }).thenExecute(()->{
                check(opened[0]&&opened[1],"Baker did not open both gates");
                check(!f.l.getBlockState(gate1).getValue(net.minecraft.world.level.block.FenceGateBlock.OPEN)
                        &&!f.l.getBlockState(gate2).getValue(net.minecraft.world.level.block.FenceGateBlock.OPEN),"Used gates did not close");
                check(count(f,Items.WHEAT)==0&&count(f,Items.BREAD)==0,"Bread stock conservation");
                check(f.v.getYHeadRot()==f.l.getBlockState(f.p).getValue(WorkBlock.FACING).toYRot(),"Baker not facing front");
                area.release();
            }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/baker_legacy_inventory")
    public static void baker_menu_recovers_legacy_inputs_without_losing_overflow(GameTestHelper h) {
        var f=fixture(h,Profession.BAKER);
        for(int slot=0;slot<BakerWork.STORAGE;slot++)f.s.setItem(slot,new ItemStack(Items.STONE,64));
        f.s.setItem(EmploymentData.TOOL,new ItemStack(Items.IRON_PICKAXE));
        f.s.setItem(EmploymentData.INPUT_A,new ItemStack(Items.WHEAT,15));
        new WorkMenu(1,f.player.getInventory(),f.s,false,null);
        check(f.s.getItem(EmploymentData.TOOL).is(Items.IRON_PICKAXE)
                &&f.s.getItem(EmploymentData.INPUT_A).getCount()==15,"Full inventory lost legacy items");
        f.s.setItem(0,ItemStack.EMPTY);
        f.s.setItem(1,ItemStack.EMPTY);
        var menu=new WorkMenu(2,f.player.getInventory(),f.s,false,null);
        check(menu.slots.stream().filter(net.minecraft.world.inventory.Slot::isActive).count()==47&&count(f,Items.WHEAT)==15&&count(f,Items.IRON_PICKAXE)==1
                &&f.s.getItem(EmploymentData.TOOL).isEmpty()&&f.s.getItem(EmploymentData.INPUT_A).isEmpty(),"Legacy recovery or slot layout");
        check(WorkMenu.BAKER_WIDTH<=320&&WorkMenu.BAKER_HEIGHT<=240&&menu.slots.stream().allMatch(
                slot->slot.x>=0&&slot.x+16<=WorkMenu.BAKER_WIDTH&&slot.y>=0&&slot.y+16<=WorkMenu.BAKER_HEIGHT),
                "The baker's inventory must fit the minimum logical GUI dimensions");
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/baker_menu_production")
    public static void baker_limits_manual_input_and_recovers_full_legacy_storage(GameTestHelper h) {
        // Let the newly loaded structure chunks enter the entity tracking state
        // before creating the worker that the hiring path must look up.
        h.startSequence().thenIdle(4).thenExecute(()->{
            var f=fixture(h,Profession.BAKER);
            var inv=f.player.getInventory();
            var menu=new WorkMenu(1,inv,f.s,false,null);
            int input=menu.slots.stream().filter(slot->slot.container==f.s&&slot.getContainerSlot()==EmploymentData.BAKER_INPUT)
                    .findFirst().orElseThrow().index;
            int output=input+1;
            int firstPlayer=menu.slots.size()-36;
            inv.setItem(9,new ItemStack(Items.WHEAT,8));
            menu.quickMoveStack(f.player,firstPlayer);
            check(f.s.getItem(EmploymentData.BAKER_INPUT).getCount()==3&&count(f,Items.WHEAT)==8,"shift click duplicated or overfilled wheat");
            check(!menu.slots.get(input).mayPlace(new ItemStack(Items.WHEAT_SEEDS))
                    &&!menu.slots.get(output).mayPlace(new ItemStack(Items.BREAD)),"invalid production slot insertion");
            work(f,300);
            check(!menu.slots.get(input).mayPickup(f.player)&&BakerWork.displayedProgress(f.s)==300,"input not reserved at 25 percent");
            level(f,5,100);
            work(f,899);
            check(f.s.getItem(EmploymentData.BAKER_OUTPUT).isEmpty(),"level-up accelerated recipe");
            work(f,1);
            check(f.s.getItem(EmploymentData.BAKER_OUTPUT).getCount()==1&&count(f,Items.WHEAT)==5
                    &&BakerWork.displayedProgress(f.s)==1200,"incorrect production slot result");
            menu.quickMoveStack(f.player,output);
            check(f.s.getItem(EmploymentData.BAKER_OUTPUT).isEmpty()&&inv.countItem(Items.BREAD)==1,"output shift click lost or duplicated bread");
            for (int slot=0;slot<BakerWork.STORAGE;slot++) f.s.setItem(slot,new ItemStack(Items.STONE,64));
            f.s.setItem(10,new ItemStack(Items.DIAMOND,12));
            check(menu.clickMenuButton(f.player,42),"could not open recovery page");
            var legacy=menu.slots.stream().filter(slot->slot.container==f.s&&slot.getContainerSlot()==10).findFirst().orElseThrow();
            check(legacy.isActive()&&!legacy.mayPlace(new ItemStack(Items.DIAMOND)),"overflow is not read-only");
            menu.quickMoveStack(f.player,legacy.index);
            check(inv.countItem(Items.DIAMOND)==12&&f.s.getItem(10).isEmpty(),"legacy overflow could not be recovered");
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/baker_command_shift")
    public static void baker_shift_resets_only_on_observed_night_to_day(GameTestHelper h) {
        var f=fixture(h,Profession.BAKER);
        var farmer=source(f,Profession.FARMER,f.p.east(6));
        var chest=barrel(f,f.p.east(5));
        bind(farmer,chest);
        chest.setItem(0,new ItemStack(Items.WHEAT,64));
        chest.setItem(1,new ItemStack(Items.WHEAT,14));
        f.v.setPos(Vec3.atBottomCenterOf(chest.getBlockPos().south()));
        work(f,1);
        check(BakerWork.collected(f.l,f.v)==63&&chest.countItem(Items.WHEAT)==15,"first physical withdrawal");
        var server=f.l.getServer();
        var command=server.createCommandSourceStack().withSuppressedOutput();
        br.com.kraftcity.test.ForgeFixtures.runCommand(command,"time set day");
        br.com.kraftcity.test.ForgeFixtures.runCommand(command,"time set 25000");
        check(BakerWork.collected(f.l,f.v)==63,"day-to-day changes reset the quota");
        br.com.kraftcity.test.ForgeFixtures.runCommand(command,"time set night");
        work(f,1);
        check(BakerWork.collected(f.l,f.v)==63&&count(f,Items.WHEAT)==63,"night did not preserve stock and quota");
        br.com.kraftcity.test.ForgeFixtures.runCommand(command,"time set 1000");
        check(BakerWork.collected(f.l,f.v)==0&&count(f,Items.WHEAT)==63,"numeric dawn did not reset cleanly");
        work(f,1);
        check(BakerWork.collected(f.l,f.v)==0&&count(f,Items.WHEAT)==63&&chest.countItem(Items.WHEAT)==15,
                "dawn allowed collection despite sufficient carryover stock");
        var wheat=f.s.removeItem(0,3);
        check(wheat.is(Items.WHEAT)&&wheat.getCount()==3,"could not create a three-wheat deficit");
        f.player.getInventory().add(wheat);
        work(f,1);
        check(BakerWork.collected(f.l,f.v)==3&&count(f,Items.WHEAT)==63&&chest.countItem(Items.WHEAT)==12,
                "second shift did not collect exactly the deficit");
        br.com.kraftcity.test.ForgeFixtures.runCommand(command,"time set day");
        check(BakerWork.collected(f.l,f.v)==3,"repeated daytime command reset quota");
        var daylight=net.minecraft.world.level.gamerules.GameRules.ADVANCE_TIME;
        boolean original=f.l.getGameRules().get(daylight);
        try {
            f.l.getGameRules().set(daylight,false,server);
            br.com.kraftcity.test.ForgeFixtures.runCommand(command,"time set night");
            br.com.kraftcity.test.ForgeFixtures.runCommand(command,"time set day");
            check(BakerWork.collected(f.l,f.v)==0&&count(f,Items.WHEAT)==63,"commands did not reset while daylight was frozen");
        } finally {
            f.l.getGameRules().set(daylight,original,server);
        }
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1240,environment="residenciasaldeoes:batch/baker_full_minute")
    public static void baker_level_five_uses_full_simulation_minute_at_the_post(GameTestHelper h) {
        var f=fixture(h,Profession.BAKER);
        level(f,5,100);
        f.s.setItem(EmploymentData.BAKER_INPUT,new ItemStack(Items.WHEAT,3));
        long[] started={0};
        h.startSequence().thenWaitUntil(()->check(f.s.commerce.getIntOr("elapsed", 0)>0,"waiting for first processing tick"))
                .thenExecute(()->started[0]=f.l.getGameTime()-f.s.commerce.getIntOr("elapsed", 0))
                .thenWaitUntil(()->check(f.s.getItem(EmploymentData.BAKER_OUTPUT).is(Items.BREAD),"waiting for real-time bread output"))
                .thenExecute(()->check(f.l.getGameTime()-started[0]>=1200&&f.l.getGameTime()-started[0]<=1201
                        &&f.s.getItem(EmploymentData.BAKER_INPUT).isEmpty(),"production duration or wheat mismatch"))
                .thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=2200,environment="residenciasaldeoes:batch/bakery_fenced_stair_roundtrip")
    public static void bakery_walks_fenced_stairs_down_for_wheat_up_to_bake_and_down_with_bread(GameTestHelper h) {
        var area=new IsolatedGameTestArea(h,new BlockPos(4096,0,2048));
        area.whenReady(h,()->exerciseBakeryStairs(h,area));
    }

    private static void exerciseBakeryStairs(GameTestHelper h,IsolatedGameTestArea area){
        var f=fixture(h,Profession.BAKER,55,area.offset);
        // Layout from the world archive: a single oak stair lane, reversed upside-down stairs
        // supporting it, and staggered full-height fence segments on both sides.
        for(var pos:BlockPos.betweenClosed(f.p.offset(-3,-1,0),f.p.offset(10,-1,4)))
            if(!pos.equals(f.p.below()))f.l.setBlock(pos,Blocks.STONE.defaultBlockState(),3);
        for(var pos:BlockPos.betweenClosed(f.p.offset(5,-6,-14),f.p.offset(11,-6,-5)))
            f.l.setBlock(pos,Blocks.STONE.defaultBlockState(),3);
        for(int step=1;step<=5;step++){
            var tread=f.p.offset(8,-step,-step);
            f.l.setBlock(tread,Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING,Direction.SOUTH),3);
            f.l.setBlock(tread.south(),Blocks.OAK_STAIRS.defaultBlockState()
                    .setValue(StairBlock.FACING,Direction.NORTH).setValue(StairBlock.HALF,Half.TOP),3);
            for(var side:List.of(Direction.EAST,Direction.WEST)){
                f.l.setBlock(tread.relative(side).above(),Blocks.OAK_FENCE.defaultBlockState(),3);
                if(step<5)f.l.setBlock(tread.relative(side).above(2),Blocks.OAK_FENCE.defaultBlockState(),3);
            }
        }
        var gate=f.p.offset(8,0,1);
        f.l.setBlock(gate,Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING,Direction.NORTH),3);
        for(var side:List.of(Direction.EAST,Direction.WEST))
            f.l.setBlock(gate.relative(side),Blocks.OAK_FENCE.defaultBlockState(),3);
        var trunk=source(f,Profession.FARMER,f.p.offset(5,-5,-11));
        var supply=barrel(f,f.p.offset(6,-5,-11));
        f.l.setBlock(f.p.offset(7,-5,-7),Blocks.STONE.defaultBlockState(),3);
        var output=barrel(f,f.p.offset(7,-4,-7));
        bind(trunk,supply);bind(f.s,output);
        supply.setItem(0,new ItemStack(Items.WHEAT,3));
        f.v.setNoAi(false);
        boolean[] stairs={false,false,false};
        h.onEachTick(()->{
            if(Math.abs(f.v.getX()-(f.p.getX()+8.5))>.30||f.v.getY()>f.p.getY()-1||f.v.getY()<f.p.getY()-4)return;
            if(supply.countItem(Items.WHEAT)>0)stairs[0]=true;
            else if(!f.s.getItem(EmploymentData.BAKER_CARGO).isEmpty())stairs[2]=true;
            else if(output.isEmpty())stairs[1]=true;
        });
        h.startSequence().thenWaitUntil(()->check(supply.isEmpty(),"waiting for downstairs wheat at "+f.v.position()+" "+f.s.commerce))
            .thenWaitUntil(()->check(f.s.commerce.getIntOr("elapsed", 0)>0,"waiting for upstairs production at "+f.v.position()+" "+f.s.commerce))
            .thenWaitUntil(()->check(output.countItem(Items.BREAD)==1,"waiting for downstairs delivery at "+f.v.position()+" "+f.s.commerce))
            .thenExecute(()->check(stairs[0]&&stairs[1]&&stairs[2]&&BakerWork.collected(f.l,f.v)==3,
                    "worker bypassed the stairs or lost stock: "+java.util.Arrays.toString(stairs)))
            .thenExecute(()->{f.v.setNoAi(true);area.release();})
            .thenSucceed();
    }

}
