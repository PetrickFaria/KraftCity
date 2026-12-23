package br.com.kraftcity.test;

import br.com.kraftcity.compat.WorkerActor;
import br.com.kraftcity.employment.*;
import br.com.kraftcity.workforce.*;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.data.ResidenceData;
import com.mojang.authlib.GameProfile;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.villager.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.minecraft.core.Direction;
import br.com.kraftcity.test.GameTest;

public final class EmploymentGameTests {
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/employment")
    public static void discarded_capture_resident_rebinds_history_without_automatic_employment(GameTestHelper h){
        var f=fixture(h,Profession.Sector.INDUSTRIAL);UUID old=f.resident.getUUID();
        check(attempt(f,Profession.FARMER).equals("ok"),"Capture fixture hire failed");
        var workforce=WorkforceData.get(f.level);workforce.setProgress(old,Profession.FARMER.id(),5,456);
        CompoundTag captured=f.resident.getPersistentData().copy();f.resident.discard();
        check(f.station.worker==null,"Discard left a ghost worker");
        var replacement=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(3,2,3));replacement.setNoAi(true);replacement.setAge(0);replacement.getPersistentData().merge(captured);
        check(ResidenceData.get(f.level).reconcileCapturedResident(f.level,replacement),"Capture identity was not restored");
        check(workforce.progress(replacement.getUUID(),Profession.FARMER.id()).level()==5&&workforce.progress(replacement.getUUID(),Profession.FARMER.id()).xp()==456,"Capture lost profession history");
        check(f.station.worker==null&&workforce.worker(replacement.getUUID()).orElseThrow().workstation().isEmpty(),"Capture automatically restored employment");
        check(Employment.hire(f.player,f.station,replacement.getUUID(),Profession.FARMER).equals("ok"),"Captured resident could not be explicitly rehired");h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/employment")
    public static void all_ten_industrial_choices_create_distinct_registered_professional_blocks(GameTestHelper h){
        var f=fixture(h,Profession.Sector.INDUSTRIAL);int index=0;
        for(Profession profession:Profession.values())if(profession.sector==Profession.Sector.INDUSTRIAL){
            int price=EmploymentConfig.cost(Profession.Sector.INDUSTRIAL);BlockPos pos=f.pos.offset(0,0,index++*2);f.level.setBlock(pos,WorkModule.INDUSTRIAL.get().defaultBlockState(),3);
            var station=((WorkBlockEntity)f.level.getBlockEntity(pos)).station();station.setItem(31,new ItemStack(Items.EMERALD,10));
            f.player.setPos(pos.getX()+.5,pos.getY(),pos.getZ()+1.5);
            check(Employment.hire(f.player,station,f.resident.getUUID(),profession).equals("ok"),"Choice failed: "+profession);
            check(f.level.getBlockState(pos).is(WorkModule.PROFESSIONAL.get(profession).get())&&station.getItem(31).getCount()==10-price,"Choice did not transform/charge: "+profession);
            Employment.release(f.level,f.resident.getUUID());
        }
        check(index==11,"Expected eleven industrial choices, including the Miner and the Aquarist");h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/employment")
    public static void candidate_filter_excludes_babies_nitwits_vanilla_workers_and_nonresidents(GameTestHelper h){
        var f=fixture(h,Profession.Sector.INDUSTRIAL);
        var baby=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(4,2,3));baby.setAge(-24000);baby.setNoAi(true);
        var nitwit=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(4,2,4));nitwit.setAge(0);nitwit.setNoAi(true);nitwit.setVillagerData(nitwit.getVillagerData().withProfession(nitwit.registryAccess(), VillagerProfession.NITWIT));
        var farmer=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(4,2,5));farmer.setAge(0);farmer.setNoAi(true);farmer.setVillagerData(farmer.getVillagerData().withProfession(farmer.registryAccess(), VillagerProfession.FARMER));
        var outsider=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(4,2,6));outsider.setAge(0);outsider.setNoAi(true);
        var homes=ResidenceData.get(f.level);for(Villager v:List.of(baby,nitwit,farmer))homes.link(f.level,f.home,v);
        var ids=Employment.candidates(f.level).stream().map(Villager::getUUID).toList();
        check(ids.contains(f.resident.getUUID()),"Eligible resident missing");
        for(Villager v:List.of(baby,nitwit,farmer,outsider))check(!ids.contains(v.getUUID()),"Ineligible candidate listed: "+v.getUUID());h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/employment")
    public static void loaded_orphan_post_reconciles_to_one_recoverable_inventory(GameTestHelper h){
        var f=fixture(h,Profession.Sector.INDUSTRIAL);check(attempt(f,Profession.FARMER).equals("ok"),"Orphan fixture hire failed");
        f.station.setItem(0,new ItemStack(Items.CARROT,11));
        // Simulate a persisted ledger whose chunk no longer contains that block entity.
        f.level.removeBlockEntity(f.pos);
        f.level.getChunkAt(f.pos).getSection(f.level.getSectionIndex(f.pos.getY())).setBlockState(f.pos.getX()&15,f.pos.getY()&15,f.pos.getZ()&15,Blocks.AIR.defaultBlockState(),false);
        Employment.reconcile(f.level,f.station);Employment.reconcile(f.level,f.station);
        check(!f.station.active&&f.station.worker==null,"Orphan assignment was retained");
        var drops=f.level.getEntitiesOfClass(ItemEntity.class,AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(f.pos)).inflate(2));
        var generic=drops.stream().filter(e->e.getItem().is(WorkModule.INDUSTRIAL.get().asItem())).toList();
        int carrots=drops.stream().filter(e->e.getItem().is(Items.CARROT)).mapToInt(e->e.getItem().getCount()).sum();
        check(generic.size()==1&&!br.com.kraftcity.persistence.ItemMetadata.hasData(generic.get(0).getItem())&&carrots==11&&f.station.isEmpty()
            &&EmploymentData.get(f.level).station(f.station.id)==null,"Reconciliation duplicated/lost recovery inventory");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=90,environment="residenciasaldeoes:batch/employment_persisted_identity")
    public static void persisted_workers_repair_block_identity_without_rehire_across_professions(GameTestHelper h){
        var level=h.getLevel();
        var home=h.absolutePos(new BlockPos(2,2,2));
        var secondHome=home.south(14);
        for(var anchor:List.of(home,secondHome)){
            level.setBlockAndUpdate(anchor,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
            ((br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)level.getBlockEntity(anchor)).setDimensions(13, 11);
        }
        var jobs=List.of(Profession.FARMER,Profession.LUMBERJACK,Profession.BUTCHER,Profession.BREEDER,
                Profession.WOLF_TRAINER,Profession.FISHERMAN,Profession.MINER,Profession.BAKER,
                Profession.CONFECTIONER,Profession.GRILL_COOK,Profession.SOLDIER,Profession.BUILDER);
        var stations=new ArrayList<EmploymentData.Station>();
        var player=WorkerActor.get(level,new GameProfile(UUID.randomUUID(),"EmploymentRecovery"));
        var workforce=WorkforceData.get(level);
        for(int i=0;i<jobs.size();i++){
            var profession=jobs.get(i);
            var pos=home.offset(6+i%4*2,0,i/4*2);
            level.setBlockAndUpdate(pos,WorkModule.PROFESSIONAL.get(profession).get().defaultBlockState());
            var worker=net.minecraft.world.entity.EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            worker.setPos(Vec3.atBottomCenterOf(pos.above()));
            worker.setAge(0);worker.setNoAi(true);
            level.addFreshEntity(worker);
            check(ResidenceData.get(level).link(level,i<6?home:secondHome,worker).equals("ok"),"Resident fixture "+profession);
            var station=((WorkBlockEntity)level.getBlockEntity(pos)).station();
            station.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,64));
            player.setPos(Vec3.atBottomCenterOf(pos.south()));
            check(Employment.hire(player,station,worker.getUUID(),profession).equals("ok"),"Hire "+profession);
            station.setItem(0,new ItemStack(Items.STICK,6));
            workforce.setProgress(worker.getUUID(),profession.id(),3,51);
            workforce.remove(worker.getUUID());
            var block=(WorkBlockEntity)level.getBlockEntity(pos);
            var incomplete=new CompoundTag();
            if(i%2==1)incomplete.store("station", net.minecraft.core.UUIDUtil.CODEC,UUID.randomUUID());
            br.com.kraftcity.test.ForgeFixtures.loadBlockEntity(block, incomplete);
            check(!station.id.equals(block.identity())&&Employment.valid(level,worker.getUUID())
                    &&station.id.equals(block.identity())&&block.station()==station,"Lost identity "+profession);
            stations.add(station);
        }
        var sequence=h.startSequence();
        long initialDay=level.getDayTime();
        for(int day=0;day<4;day++){
            long phase=initialDay+(day+1)*24000L;
            sequence.thenExecuteAfter(15,()->{
                br.com.kraftcity.test.ForgeFixtures.setDayTime(level, phase);
                for(var station:stations){
                    Employment.reconcile(level,station);
                    var id=station.worker;
                    check(id!=null&&Employment.valid(level,id)&&station==EmploymentData.get(level).assigned(id),"Lost employment "+station.profession);
                    var history=workforce.progress(id,station.profession.id());
                    check(history.level()==3&&history.xp()==51
                            &&workforce.worker(id).flatMap(WorkerRecord::workstation).filter(w->w.position().equals(station.pos)).isPresent(),
                            "Progress or mirror lost "+station.profession);
                    check(station.getItem(0).is(Items.STICK)&&station.getItem(0).getCount()==6,"Storage changed "+station.profession);
                }
            });
        }
        sequence.thenExecute(()->br.com.kraftcity.test.ForgeFixtures.setDayTime(level, initialDay+60)).thenSucceed();
    }
    private static String attempt(Fixture f,Profession profession){
        String result=Employment.hire(f.player,f.station,f.resident.getUUID(),profession);
        System.out.println("EMPLOYMENT-HIRE result="+result+" entity="+(f.level.getEntity(f.resident.getUUID())!=null)+" eligible="+Employment.eligible(f.level,f.resident)+" at="+f.station.at(f.level,f.pos)+" distance="+f.player.distanceToSqr(f.pos.getX()+.5,f.pos.getY()+.5,f.pos.getZ()+.5)+" profession="+f.resident.getVillagerData().profession()+" age="+f.resident.getAge());
        return result;
    }

    private static void check(boolean value,String message){if(!value)throw new GameTestAssertException(net.minecraft.network.chat.Component.literal(message), 0);}
    private record Fixture(ServerLevel level,ServerPlayer player,Villager resident,BlockPos home,BlockPos pos,EmploymentData.Station station){}
    private static Fixture fixture(GameTestHelper h,Profession.Sector sector){
        return fixture(h,sector,WorkerActor.get(h.getLevel(),new GameProfile(UUID.randomUUID(),"EmployerTest")));
    }
    private static Fixture fixture(GameTestHelper h,Profession.Sector sector,ServerPlayer player){
        BlockPos home=h.absolutePos(new BlockPos(2,2,2)),pos=h.absolutePos(new BlockPos(8,2,2));
        h.setBlock(new BlockPos(2,2,2),ResidenciasDosAldeoes.ANCHOR.get());
        ((br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)h.getLevel().getBlockEntity(home)).setDimensions(11, 11);
        h.setBlock(new BlockPos(8,1,2),Blocks.STONE);
        h.setBlock(new BlockPos(8,2,2),WorkModule.generic(sector));
        var resident=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(3,2,2));resident.setNoAi(true);resident.setAge(0);
        check(ResidenceData.get(h.getLevel()).link(h.getLevel(),home,resident).equals("ok"),"Fixture resident link failed");
        player.setPos(pos.getX()+.5,pos.getY(),pos.getZ()+1.5);
        check(player.distanceToSqr(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)<64,"Fake player was not positioned near the workstation: "+player.position());
        var s=((WorkBlockEntity)h.getLevel().getBlockEntity(pos)).station();s.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,30));
        return new Fixture(h.getLevel(),player,resident,home,pos,s);
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/employment")
    public static void industrial_hiring_is_atomic_transforms_real_block_and_keeps_home_and_bed(GameTestHelper h){
        var f=fixture(h,Profession.Sector.INDUSTRIAL);var homes=ResidenceData.get(f.level);
        BlockPos bed=f.home.offset(1,1,1);homes.reserveBed(f.resident.getUUID(),f.level.dimension(),f.home,bed);
        check(attempt(f,Profession.FARMER).equals("ok"),"Hire failed");
        check(f.level.getBlockState(f.pos).is(WorkModule.PROFESSIONAL.get(Profession.FARMER).get()),"Block did not physically transform");
        check(f.station.getItem(31).getCount()==20&&f.station.worker.equals(f.resident.getUUID()),"Wrong cost or worker");
        check(homes.owner(f.resident.getUUID()).pos.equals(f.home)&&homes.bedClaim(f.resident.getUUID()).bed().equals(bed),"Hiring changed housing/bed");
        check(f.resident.getVillagerData().profession().is(VillagerProfession.NONE),"Assigned vanilla career");
        check(Employment.indicator(f.level,f.resident.getUUID(),false),"Assigned real workbench is not green");
        check(!attempt(f,Profession.FARMER).equals("ok")&&f.station.getItem(31).getCount()==20,"Double click charged twice");h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/employment")
    public static void dismissal_is_guarded_and_rehire_preserves_profession_specific_history(GameTestHelper h){
        var f=fixture(h,Profession.Sector.INDUSTRIAL);
        var id=f.resident.getUUID();
        check(attempt(f,Profession.FARMER).equals("ok"),"initial farmer hire");
        var history=WorkforceData.get(f.level);
        history.setProgress(id,Profession.FARMER.id(),5,123);
        f.station.setItem(0,new ItemStack(Items.WHEAT,14));
        long epoch=Employment.epoch(f.station);
        f.player.getAbilities().mayBuild=false;
        check(!Employment.dismiss(f.player,f.station,epoch),"unpermitted dismissal");
        f.player.getAbilities().mayBuild=true;
        check(Employment.dismiss(f.player,f.station,epoch),"dismissal failed");
        check(!Employment.dismiss(f.player,f.station,epoch)&&f.station.worker==null,"duplicate dismissal");
        check(f.level.getEntity(id)==f.resident&&ResidenceData.get(f.level).owner(id).pos.equals(f.home)
            &&Employment.eligible(f.level,f.resident),"resident identity or housing lost");
        var saved=WorkforceData.load(history.save(new CompoundTag()));
        check(saved.hasEmploymentHistory(id)&&saved.progress(id,Profession.FARMER.id()).xp()==123
            &&saved.worker(id).orElseThrow().workstation().isEmpty(),"dismissed history not persisted");
        check(f.station.getItem(0).getCount()==14,"dismissal moved station inventory");
        var other=f.pos.south(3);
        f.level.setBlock(other,WorkModule.INDUSTRIAL.get().defaultBlockState(),3);
        var second=((WorkBlockEntity)f.level.getBlockEntity(other)).station();
        check(Employment.hire(f.player,second,id,Profession.BUTCHER).equals("payment"),"a new profession was free");
        second.setItem(31,new ItemStack(Items.EMERALD,EmploymentConfig.cost(second.sector)));
        check(Employment.hire(f.player,second,id,Profession.BUTCHER).equals("ok"),"paid first hire in a new profession");
        check(second.getItem(31).isEmpty()&&history.progress(id,Profession.BUTCHER.id()).xp()==0,"re-employment transferred XP");
        history.setProgress(id,Profession.BUTCHER.id(),2,25);
        check(Employment.dismiss(f.player,second,Employment.epoch(second)),"butcher dismissal");
        f.station.setItem(31,new ItemStack(Items.EMERALD,1));
        check(attempt(f,Profession.FARMER).equals("ok")&&f.station.getItem(31).getCount()==1,"rehire consumed an emerald");
        check(!Employment.dismiss(f.player,f.station,epoch)&&f.station.worker.equals(id),"stale dismissal affected new assignment");
        check(history.progress(id,Profession.FARMER.id()).equals(new WorkforceData.Progress(5,123))
            &&history.progress(id,Profession.BUTCHER.id()).equals(new WorkforceData.Progress(2,25)),"profession histories mixed");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/employment")
    public static void invalid_selections_and_missing_funds_do_not_mutate_or_charge(GameTestHelper h){
        var f=fixture(h,Profession.Sector.INDUSTRIAL);f.station.setItem(31,new ItemStack(Items.EMERALD,9));
        check(attempt(f,Profession.FARMER).equals("payment"),"Insufficient payment accepted");
        check(!attempt(f,Profession.BAKER).equals("ok"),"Cross-sector selection accepted");
        check(!Employment.hire(f.player,f.station,UUID.randomUUID(),Profession.FARMER).equals("ok"),"Unknown UUID accepted");
        f.station.setItem(31,new ItemStack(Items.DIAMOND,30));
        check(!attempt(f,Profession.FARMER).equals("ok"),"Non-emerald payment accepted");
        check(f.station.worker==null&&f.station.profession==null&&f.level.getBlockState(f.pos).is(WorkModule.INDUSTRIAL.get()),"Invalid hire mutated block");h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/employment")
    public static void commercial_explicit_pause_cannot_charge(GameTestHelper h){
        var previousEnabled=EmploymentConfig.COMMERCIAL_ENABLED.get();
        var previousCost=EmploymentConfig.COMMERCIAL_COST.get();
        try{
            EmploymentConfig.COMMERCIAL_ENABLED.set(false);EmploymentConfig.COMMERCIAL_COST.set(-1);
            var f=fixture(h,Profession.Sector.COMMERCIAL);
            check(EmploymentConfig.cost(Profession.Sector.COMMERCIAL)==-1,"Explicit pause ignored");
            check(attempt(f,Profession.BAKER).equals("pending"),"Paused commercial hire accepted");
            check(f.station.getItem(31).getCount()==30&&f.station.worker==null,"Paused commercial charge occurred");
        }finally{EmploymentConfig.COMMERCIAL_ENABLED.set(previousEnabled);EmploymentConfig.COMMERCIAL_COST.set(previousCost);}
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/employment")
    public static void losing_housing_releases_job_but_same_profession_rehire_restores_progress(GameTestHelper h){
        var f=fixture(h,Profession.Sector.INDUSTRIAL);UUID id=f.resident.getUUID();
        check(attempt(f,Profession.BEEKEEPER).equals("ok"),"Initial hire failed");
        var workers=WorkforceData.get(f.level);workers.setProgress(id,Profession.BEEKEEPER.id(),4,1234);
        ResidenceData.get(f.level).unlink(f.level,id);
        check(f.station.worker==null&&workers.worker(id).orElseThrow().workstation().isEmpty(),"Housing loss left employment ghost");
        check(!Employment.indicator(f.level,id,true),"Former worker stayed green from unrelated vanilla resources");
        check(ResidenceData.get(f.level).link(f.level,f.home,f.resident).equals("ok"),"Housing recovery failed");
        check(f.station.worker==null,"Housing recovery silently rehired worker");
        check(attempt(f,Profession.BEEKEEPER).equals("ok"),"Rehire failed");
        check(workers.worker(id).orElseThrow().level()==4&&workers.progress(id,Profession.BEEKEEPER.id()).xp()==1234,"Progress lost on rehire");
        check(WorkforceData.load(workers.save(new CompoundTag())).progress(id,Profession.BEEKEEPER.id()).xp()==1234,"Progress history lost in NBT");h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/employment")
    public static void competing_players_and_posts_cannot_assign_a_second_worker(GameTestHelper h){
        var f=fixture(h,Profession.Sector.INDUSTRIAL);var second=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(4,2,2));second.setNoAi(true);second.setAge(0);
        ResidenceData.get(f.level).link(f.level,f.home,second);
        check(attempt(f,Profession.FARMER).equals("ok"),"First hire failed");
        var competitor=WorkerActor.get(f.level,new GameProfile(UUID.randomUUID(),"OtherEmployer"));competitor.setPos(f.pos.getX()+.5,f.pos.getY(),f.pos.getZ()+1.5);
        check(!Employment.hire(competitor,f.station,second.getUUID(),Profession.FARMER).equals("ok"),"Post accepted a second worker from another player");
        BlockPos other=f.pos.offset(0,0,3);f.level.setBlock(other,WorkModule.INDUSTRIAL.get().defaultBlockState(),3);
        var station=((WorkBlockEntity)f.level.getBlockEntity(other)).station();station.setItem(31,new ItemStack(Items.EMERALD,10));
        check(!Employment.hire(f.player,station,f.resident.getUUID(),Profession.FARMER).equals("ok"),"Worker accepted a second post");
        check(station.getItem(31).getCount()==10&&f.station.getItem(31).getCount()==20,"Competition consumed payment");h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/employment")
    public static void block_break_drops_stackable_generic_and_inventory_once(GameTestHelper h){
        var f=fixture(h,Profession.Sector.INDUSTRIAL);
        check(attempt(f,Profession.BUTCHER).equals("ok"),"Hire failed");
        EmploymentData.restoreStack(f.station,0,new ItemStack(Items.APPLE,89));
        f.station.setItem(27,new ItemStack(Items.IRON_AXE));
        var persisted=EmploymentData.load(EmploymentData.get(f.level).save(new net.minecraft.nbt.CompoundTag())).station(f.station.id);
        check(persisted.getItem(0).getCount()==89,"load truncated the stack saved under an earlier stack configuration");
        check(br.com.kraftcity.industry.IndustrialWork.insert(f.station,new ItemStack(Items.POTATO),true)
            &&f.station.getItem(0).getCount()==89,"professional inventory copy truncated a saved stack");
        f.level.destroyBlock(f.pos,true);
        check(!f.station.active&&f.station.worker==null&&f.station.isEmpty(),"Broken post retained inventory");
        var all=f.level.getEntitiesOfClass(ItemEntity.class,AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(f.pos)).inflate(2));
        var generic=new ItemStack(WorkModule.INDUSTRIAL.get());
        check(all.stream().filter(e->ItemStack.matches(e.getItem(),generic)).count()==1,"generic block missing or duplicated");
        check(all.stream().filter(e->e.getItem().is(Items.APPLE)).mapToInt(e->e.getItem().getCount()).sum()==89,"lost apples");
        check(all.stream().filter(e->e.getItem().is(Items.IRON_AXE)).count()==1,"lost axe");
        check(EmploymentData.get(f.level).station(f.station.id)==null,"retained obsolete station");
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/employment")
    public static void generic_industrial_survival_drop_stacks_and_creative_removes_without_drop(GameTestHelper h){
        var f=fixture(h,Profession.Sector.INDUSTRIAL);
        var block=WorkModule.INDUSTRIAL.get();
        f.station.clearContent();
        var bounds=AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(f.pos)).inflate(1);
        f.player.gameMode.changeGameModeForPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        check(f.player.gameMode.destroyBlock(f.pos),"survival break failed");
        var dropped=f.level.getEntitiesOfClass(ItemEntity.class,bounds);
        check(dropped.size()==1,"survival did not drop exactly one generic block");
        var stack=dropped.get(0).getItem();
        var plain=new ItemStack(block,63);
        check(ItemStack.isSameItemSameComponents(stack,plain)&&stack.getMaxStackSize()==64,
            "survival made a tagged or unstackable generic block");
        var chest=new net.minecraft.world.SimpleContainer(1);
        chest.setItem(0,plain);
        check(chest.addItem(stack.copy()).isEmpty()&&chest.getItem(0).getCount()==64,"generic stacks did not merge");
        check(EmploymentData.get(f.level).station(f.station.id)==null,"survival left an unused station identity");
        dropped.get(0).discard();
        f.level.setBlockAndUpdate(f.pos,block.defaultBlockState());
        var creative=((WorkBlockEntity)f.level.getBlockEntity(f.pos)).station();
        f.player.gameMode.changeGameModeForPlayer(net.minecraft.world.level.GameType.CREATIVE);
        check(f.player.gameMode.destroyBlock(f.pos),"creative break failed");
        check(f.level.getEntitiesOfClass(ItemEntity.class,bounds).isEmpty(),"creative dropped a pristine post");
        check(EmploymentData.get(f.level).station(creative.id)==null,"creative left an unused identity");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/employment")
    public static void reopened_block_and_worker_menus_share_exact_inventory_and_currency_filter(GameTestHelper h){
        var f=fixture(h,Profession.Sector.INDUSTRIAL);
        check(attempt(f,Profession.FARMER).equals("ok"),"Menu fixture hire failed");
        var blockMenu=new WorkMenu(41,f.player.getInventory(),f.station,false,null);
        var workerMenu=new WorkMenu(42,f.player.getInventory(),f.station,false,f.resident.getUUID());
        check(blockMenu.inventory==workerMenu.inventory&&blockMenu.inventory==f.station,"Menus created separate inventory copies");
        blockMenu.slots.get(0).set(new ItemStack(Items.BREAD,7));
        check(workerMenu.slots.get(0).getItem().getCount()==7,"Worker menu did not see block mutation");
        check(blockMenu.slots.size()==18+3+36&&blockMenu.slots.stream().noneMatch(slot->slot.container==f.station
            &&slot.getContainerSlot()==EmploymentData.PAYMENT),"Farmer exposed hidden payment");
        int[] inputs={EmploymentData.TOOL,EmploymentData.INPUT_A,EmploymentData.EQUIPMENT};
        for(int i=0;i<inputs.length;i++)check(blockMenu.getSlot(EmploymentData.COMMON+i).getContainerSlot()==inputs[i]
            &&blockMenu.getSlot(EmploymentData.COMMON+i).x==WorkMenu.farmAuxX(i)
            &&blockMenu.getSlot(EmploymentData.COMMON+i).y==WorkMenu.FARM_AUX_Y,"Auxiliary slots moved logically or misaligned");
        var reconnected=new WorkMenu(43,f.player.getInventory(),f.station,false,null);
        check(reconnected.slots.get(0).getItem().getCount()==7,"Reconnect lost block items");h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/fisher_paid_progress")
    public static void fisherman_payment_is_independent_of_catches_and_never_skips_a_level(GameTestHelper h){
        var f=fixture(h,Profession.Sector.INDUSTRIAL);
        check(attempt(f,Profession.FISHERMAN).equals("ok"),"Fishing fixture hire");
        var fish=Profession.FISHERMAN;
        var worker=f.resident.getUUID();
        var data=WorkforceData.get(f.level);
        for(int level=1;level<5;level++){
            int target=25*level;
            var checkout=captureCheckout(f,fish,level);
            data.setProgress(worker,fish.id(),level,target-1);
            f.station.setItem(0,new ItemStack(Items.COD,64));
            check(checkout.stillValid(f.player)&&!checkout.canConfirm(),"Stock counted as payment");
            data.setProgress(worker,fish.id(),level,target);
            check(checkout.stillValid(f.player),"eligible payment refused at "+target);
        }
        var checkout=captureCheckout(f,fish,1);
        data.setProgress(worker,fish.id(),1,125);
        f.player.containerMenu=checkout;
        checkout.getSlot(0).set(new ItemStack(Items.EMERALD,10));
        check(checkout.clickMenuButton(f.player,0)&&checkout.current()==2&&checkout.getSlot(0).getItem().isEmpty(),
                "a payment did not advance exactly one level or did not cost ten emeralds");
        check(!checkout.clickMenuButton(f.player,0)&&data.progress(worker,fish.id()).level()==2
                &&data.progress(worker,fish.id()).xp()==125,"an extra level skipped payment or consumed catches");
        data.setProgress(worker,fish.id(),5,125);
        check(!captureCheckout(f,fish,5).stillValid(f.player)
                &&br.com.kraftcity.industry.FishermanWork.captureGoal(5)==125,"maximum proficiency allowed a sixth level");
        f.player.containerMenu=f.player.inventoryMenu;
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/kc178_miner_payment")
    public static void mined_blocks_unlock_free_levels_at_each_hundred(GameTestHelper h){
        var f=fixture(h,Profession.Sector.INDUSTRIAL);
        var miner=Profession.MINER;
        check(attempt(f,miner).equals("ok"),"Miner fixture hire");
        var worker=f.resident.getUUID();
        var data=WorkforceData.get(f.level);
        for(int rank=1;rank<=5;rank++){
            int goal=100*rank;
            check(br.com.kraftcity.industry.MinerWork.blockGoal(rank)==goal,"Wrong mining milestone");
            var checkout=captureCheckout(f,miner,rank);
            data.setProgress(worker,miner.id(),rank,goal-1);
            check(checkout.stillValid(f.player)==(rank<5),"Invalid payment menu at rank "+rank);
            data.awardExperience(worker,miner,1);
            check(data.progress(worker,miner.id()).level()==Math.min(5,rank+1)
                &&data.progress(worker,miner.id()).xp()==goal,"Mining milestone at "+goal);
            check(!checkout.stillValid(f.player),"Old level was still payable");
        }
        data.setProgress(worker,miner.id(),1,501);
        var checkout=captureCheckout(f,miner,1);
        f.player.containerMenu=checkout;
        checkout.getSlot(0).set(new ItemStack(Items.EMERALD,10));
        check(checkout.clickMenuButton(f.player,0)&&checkout.current()==2&&checkout.getSlot(0).getItem().isEmpty(),
            "Payment did not consume ten emeralds for exactly one level");
        check(!checkout.clickMenuButton(f.player,0)&&data.progress(worker,miner.id()).xp()==501,
            "Level skipped payment or consumed mined blocks");
        f.player.containerMenu=f.player.inventoryMenu;
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=60,environment="residenciasaldeoes:batch/builder_paid_levels")
    public static void builder_retains_fractional_progress_and_requires_fresh_payment_per_level(GameTestHelper h){
        var f=fixture(h,Profession.Sector.BUILDER,checkoutPlayer(h));
        f.station.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,EmploymentConfig.cost(Profession.Sector.BUILDER)));
        check(attempt(f,Profession.BUILDER).equals("ok"),"Builder fixture hire");
        var worker=f.resident.getUUID();
        var data=WorkforceData.get(f.level);
        var profession=Profession.BUILDER;
        int[] goals={250,500,725,1000};
        for(int level=1;level<=4;level++){
            int goal=goals[level-1];
            data.setProgress(worker,profession.id(),level,goal-1);
            var menu=captureCheckout(f,profession,level);
            f.player.containerMenu=menu;
            check(menu.stillValid(f.player)&&!menu.canConfirm(),"Consultation blocked or payment accepted under the goal");
            menu.getSlot(0).set(new ItemStack(Items.EMERALD,10));
            menu.broadcastChanges();
            check(menu.builtBlocks()==goal-1&&menu.canConfirm()&&menu.clickMenuButton(f.player,0)
                &&menu.deposited()==0&&data.progress(worker,profession.id()).level()==level+1
                &&data.progress(worker,profession.id()).xp()==goal-1,"Payment lost progress at "+goal);
            data.setProgress(worker,profession.id(),level,goal-1);
            data.addBuilderExperience(worker,11);
            check(data.progress(worker,profession.id()).level()==level,"Fraction passed the milestone early");
            data.addBuilderExperience(worker,1);
            check(data.progress(worker,profession.id()).level()==level+1
                &&data.progress(worker,profession.id()).xp()==goal,"Fractional units did not finish the milestone");
            check(!menu.clickMenuButton(f.player,0),"Repeated confirmation advanced without another payment");
        }
        var maximum=captureCheckout(f,profession,5);
        f.player.containerMenu=maximum;
        check(!maximum.stillValid(f.player)&&!maximum.getSlot(0).mayPlace(new ItemStack(Items.EMERALD))
            &&!maximum.clickMenuButton(f.player,0),"Maximum level could not be consulted safely");
        f.player.containerMenu=f.player.inventoryMenu;
        h.succeed();
    }

    private static LevelPaymentMenu captureCheckout(Fixture f,Profession profession,int rank){
        var payload=new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        payload.writeUUID(f.station.id);
        payload.writeUUID(f.resident.getUUID());
        payload.writeEnum(profession);
        payload.writeVarInt(rank);
        payload.writeLong(Employment.epoch(f.station));
        payload.writeUtf(profession.label);
        try{return new LevelPaymentMenu(31,f.player.getInventory(),payload);}
        finally{payload.release();}
    }

    private static ServerPlayer checkoutPlayer(GameTestHelper helper){
        var level=helper.getLevel();
        var server=level.getServer();
        var type=net.neoforged.neoforge.network.connection.ConnectionType.NEOFORGE;
        var cookie=new net.minecraft.server.network.CommonListenerCookie(
                new GameProfile(UUID.randomUUID(),"BuilderCheckout"),0,net.minecraft.server.level.ClientInformation.createDefault(),false,type);
        var player=new ServerPlayer(server,level,cookie.gameProfile(),cookie.clientInformation());
        var flow=net.minecraft.network.protocol.PacketFlow.SERVERBOUND;
        var connection=new net.minecraft.network.Connection(flow);
        var channel=new io.netty.channel.embedded.EmbeddedChannel(new io.netty.channel.ChannelInitializer<io.netty.channel.Channel>(){
            @Override protected void initChannel(io.netty.channel.Channel transport){
                net.minecraft.network.Connection.configureInMemoryPipeline(transport.pipeline(),flow);
                connection.configurePacketHandler(transport.pipeline());
            }
        });
        player.connection=new net.minecraft.server.network.ServerGamePacketListenerImpl(server,connection,player,cookie);
        net.neoforged.neoforge.network.registration.NetworkRegistry.configureMockConnection(connection);
        connection.setupOutboundProtocol(net.minecraft.network.protocol.game.GameProtocols.CLIENTBOUND_TEMPLATE.bind(
                net.minecraft.network.RegistryFriendlyByteBuf.decorator(server.registryAccess(),type)));
        br.com.kraftcity.test.ForgeFixtures.onCleanup(helper, passed->channel.finishAndReleaseAll());
        return player;
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/employment")
    public static void initial_checkout_charges_by_sector_and_level_payment_remains_ten(GameTestHelper h){
        var f=fixture(h,Profession.Sector.INDUSTRIAL);
        var professions=new Profession[]{Profession.FARMER,Profession.BAKER,Profession.SOLDIER,Profession.BUILDER};
        var prices=new int[]{10,10,15,5};
        for(int i=0;i<professions.length;i++)for(int level=0;level<=1;level++){
            var payload=new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
            payload.writeUUID(f.station.id);
            payload.writeUUID(f.resident.getUUID());
            payload.writeEnum(professions[i]);
            payload.writeVarInt(level);
            payload.writeLong(Employment.epoch(f.station));
            payload.writeUtf("Morador");
            var checkout=new LevelPaymentMenu(30,f.player.getInventory(),payload);
            payload.release();
            int expected=level==0?prices[i]:10;
            f.player.getInventory().clearContent();
            f.player.getInventory().setItem(9,new ItemStack(Items.EMERALD,40));
            checkout.quickMoveStack(f.player,1);
            check(checkout.price()==expected&&checkout.getSlot(0).getMaxStackSize()==expected
                &&checkout.completeSlots()==1&&checkout.deposited()==expected
                &&f.player.getInventory().countItem(Items.EMERALD)==40-expected,
                "Incorrect price for "+professions[i]+" at "+level);
            checkout.removed(f.player);
            check(f.player.getInventory().countItem(Items.EMERALD)==40,"Cancellation changed the price or refund");
        }
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/employment")
    public static void hiring_checkout_limits_payment_to_one_level_and_refunds_on_close(GameTestHelper h){
        var f=fixture(h,Profession.Sector.INDUSTRIAL);
        f.station.setItem(EmploymentData.PAYMENT,ItemStack.EMPTY);
        var menu=new WorkMenu(30,f.player.getInventory(),f.station,true,null);
        var payment=menu.getSlot(0);
        check(!payment.isActive()&&!payment.mayPlace(new ItemStack(Items.EMERALD)),"Selection exposed payment");
        var payload=new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        payload.writeUUID(f.station.id);
        payload.writeUUID(f.resident.getUUID());
        payload.writeEnum(Profession.FARMER);
        payload.writeVarInt(0);
        payload.writeLong(Employment.epoch(f.station));
        payload.writeUtf("Morador");
        var checkout=new LevelPaymentMenu(31,f.player.getInventory(),payload);
        payload.readerIndex(0);
        var second=new LevelPaymentMenu(32,f.player.getInventory(),payload);
        payload.release();
        f.player.getInventory().setItem(9,new ItemStack(Items.EMERALD,25));
        check(checkout.slots.size()==37&&checkout.getSlot(0).getMaxStackSize()==10,"Initial hiring offers more than one level");
        checkout.quickMoveStack(f.player,1);
        check(checkout.completeSlots()==1&&checkout.deposited()==10
                &&f.player.getInventory().countItem(Items.EMERALD)==15,"Shift-click deposited more than the Lv1 cost");
        checkout.removed(f.player);
        check(f.player.getInventory().countItem(Items.EMERALD)==25&&f.station.getItem(31).isEmpty(),"Cancellation refund altered station");
        f.player.getInventory().clearContent();
        f.player.getInventory().setItem(9,new ItemStack(Items.EMERALD,47));
        second.quickMoveStack(f.player,1);
        second.quickMoveStack(f.player,1);
        check(second.completeSlots()==1&&second.deposited()==10,"Second click bypassed the limit");
        second.removed(f.player);
        check(f.player.getInventory().countItem(Items.EMERALD)==47,"Second cancellation refund");
        f.player.getInventory().clearContent();
        f.player.getInventory().setItem(9,new ItemStack(Items.EMERALD,49));
        payment.set(new ItemStack(Items.EMERALD,35));
        check(Employment.hire(f.player,f.station,f.resident.getUUID(),Profession.FARMER).equals("ok"),"Direct fixture hire");
        menu.quickMoveStack(f.player,0);
        check(f.station.getItem(31).getCount()==25,"Stale hiring menu manipulated hired station");
        var hired=new WorkMenu(31,f.player.getInventory(),f.station,false,null);
        int stockSlots=EmploymentData.COMMON+3;
        check(hired.getSlot(stockSlots).getContainerSlot()==9,"Unexpected player inventory position");
        hired.quickMoveStack(f.player,stockSlots);
        check(f.station.getItem(31).getCount()==25&&f.station.countItem(Items.EMERALD)==74,"Hidden balance used by quick move");
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/profession_menu_distance")
    public static void a_worker_menu_survives_distance_and_rejects_replacement_or_unloaded_worker(GameTestHelper h){
        var chunks=new IsolatedGameTestArea(h,new BlockPos(16384,0,12288));
        var post=h.absolutePos(new BlockPos(8,2,2)).offset(chunks.offset);
        for(int distance:new int[]{5,10,20})chunks.include(post.east(distance));
        chunks.whenReady(h,()->{
            var level=h.getLevel();
            var home=h.absolutePos(new BlockPos(2,2,2)).offset(chunks.offset);
            level.setBlockAndUpdate(home,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
            ((br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)level.getBlockEntity(home)).setDimensions(11,11);
            level.setBlockAndUpdate(post,WorkModule.generic(Profession.Sector.INDUSTRIAL).defaultBlockState());
            var resident=IsolatedGameTestArea.spawnVillager(h,new BlockPos(3,2,2),chunks.offset);
            resident.setNoAi(true);
            check(ResidenceData.get(level).link(level,home,resident).equals("ok"),"Fixture resident link failed");
            var player=WorkerActor.get(level,new GameProfile(UUID.randomUUID(),"EmployerTest"));
            player.setPos(Vec3.atBottomCenterOf(post.south()));
            var station=((WorkBlockEntity)level.getBlockEntity(post)).station();
            station.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,30));
            var f=new Fixture(level,player,resident,home,post,station);
            check(attempt(f,Profession.FARMER).equals("ok"),"Distance fixture hire");
            var worker=f.resident.getUUID();
            var menu=new WorkMenu(40,f.player.getInventory(),f.station,false,worker);
            var blockMenu=new WorkMenu(41,f.player.getInventory(),f.station,false,null);
            check(menu.stillValid(f.player)&&blockMenu.stillValid(f.player),"Menus not initially valid");
            for(int distance:new int[]{5,10,20}){
                f.resident.setPos(Vec3.atBottomCenterOf(f.pos.east(distance)));
                check(f.level.getEntity(worker)==f.resident,"The worker left the loaded test corridor at "+distance+" blocks");
                check(menu.stillValid(f.player),"Menu closed when the worker moved "+distance+" blocks");
            }
            f.player.setPos(Vec3.atBottomCenterOf(f.pos.west(20)));
            check(menu.stillValid(f.player)&&!blockMenu.stillValid(f.player),"Remote session lost worker or granted post access");
            f.player.getInventory().setItem(9,new ItemStack(Items.OAK_LOG,6));
            int input=EmploymentData.COMMON+3;
            check(!menu.quickMoveStack(f.player,input).isEmpty()&&f.station.countItem(Items.OAK_LOG)==6,
                    "Remote quick-move did not use authoritative inventory");
            var outsider=WorkerActor.get(f.level,new GameProfile(UUID.randomUUID(),"OtherViewer"));
            check(!menu.stillValid(outsider),"another player inherited the session");
            Employment.release(f.level,worker);
            check(!menu.stillValid(f.player),"unlinked session was retained");
            f.player.setPos(Vec3.atBottomCenterOf(f.pos.south()));
            check(attempt(f,Profession.FARMER).equals("ok")&&!menu.stillValid(f.player),"stale menu restored on rehire");
            var rehired=new WorkMenu(42,f.player.getInventory(),f.station,false,worker);
            check(rehired.stillValid(f.player),"new session unavailable");
            f.resident.remove(net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK);
            check(!rehired.stillValid(f.player)&&f.station.worker.equals(worker),"menu unload lost persisted assignment");
            chunks.release();
            h.succeed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=60,environment="residenciasaldeoes:batch/profession_stock_order")
    public static void automatic_order_consolidates_common_stock_without_moving_slots_or_converting_nbt(GameTestHelper h){
        var f=fixture(h,Profession.Sector.INDUSTRIAL);
        check(attempt(f,Profession.FARMER).equals("ok"),"Storage fixture hire");
        var stock=f.station;
        var named=new ItemStack(Items.OAK_LOG,4);
        br.com.kraftcity.persistence.ItemMetadata.update(named, data -> data.putString("KraftCityTest", "kept"));
        var worn=new ItemStack(Items.IRON_HOE);
        worn.setDamageValue(19);
        stock.setItem(1,new ItemStack(Items.OAK_LOG,50));
        stock.setItem(4,new ItemStack(Items.OAK_LOG,20));
        stock.setItem(6,named);
        stock.setItem(9,worn);
        stock.setItem(11,new ItemStack(Items.IRON_HOE));
        stock.setItem(EmploymentData.TOOL,new ItemStack(Items.STONE_HOE));
        stock.setItem(EmploymentData.INPUT_A,new ItemStack(Items.BONE_MEAL,16));
        stock.setItem(EmploymentData.EQUIPMENT,new ItemStack(Items.WATER_BUCKET));
        h.succeedWhen(()->{
            check(stock.getItem(0).is(Items.IRON_HOE)&&stock.getItem(0).getDamageValue()==19
                    &&stock.getItem(1).is(Items.IRON_HOE)&&stock.getItem(1).getDamageValue()==0,"Tool durability or priority");
            check(stock.getItem(2).is(Items.OAK_LOG)&&stock.getItem(2).getCount()==64
                    &&stock.getItem(3).is(Items.OAK_LOG)&&stock.getItem(3).getCount()==6
                    &&ItemStack.matches(stock.getItem(4),named)&&stock.getItem(5).isEmpty(),"Wrong stacking, NBT, or gaps");
            check(stock.getItem(EmploymentData.TOOL).is(Items.STONE_HOE)
                    &&stock.getItem(EmploymentData.INPUT_A).getCount()==16
                    &&stock.getItem(EmploymentData.EQUIPMENT).is(Items.WATER_BUCKET),"Specialized slots moved");
            var saved=EmploymentData.load(EmploymentData.get(f.level).save(new CompoundTag())).station(stock.id);
            saved.organizeStorage();
            check(saved.countItem(Items.OAK_LOG)==74&&ItemStack.matches(saved.getItem(4),named),"Reopen lost or duplicated stock");
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/employment")
    public static void death_and_dimension_changes_clear_assignment_without_deleting_history(GameTestHelper h){
        var f=fixture(h,Profession.Sector.INDUSTRIAL);UUID id=f.resident.getUUID();check(attempt(f,Profession.FARMER).equals("ok"),"Death fixture hire failed");
        WorkforceData.get(f.level).setProgress(id,Profession.FARMER.id(),2,99);
        // A resident registered in another dimension cannot keep this workstation.
        f.station.dimension=net.minecraft.world.level.Level.NETHER;
        check(!Employment.valid(f.level,id)&&f.station.worker==null,"Dimension mismatch left employment ghost");
        check(WorkforceData.get(f.level).progress(id,Profession.FARMER.id()).xp()==99,"Dimension change erased history");
        f.station.dimension=f.level.dimension();check(attempt(f,Profession.FARMER).equals("ok"),"Death fixture hire failed");
        f.resident.hurtServer((net.minecraft.server.level.ServerLevel) f.resident.level(), net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().overworld().damageSources().generic(),Float.MAX_VALUE);
        check(f.station.worker==null&&WorkforceData.get(f.level).progress(id,Profession.FARMER.id()).level()==2,"Death left job or erased history");h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/employment")
    public static void generic_work_blocks_stack_to_64_and_recovery_tokens_stay_individual(GameTestHelper h){
        var level=h.getLevel();
        var player=WorkerActor.get(level,new GameProfile(UUID.randomUUID(),"StackingTest"));
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        int index=0;
        for(var sector:Profession.Sector.values()){
            var stack=new ItemStack(WorkModule.generic(sector),64);
            check(stack.getMaxStackSize()==64&&stack.isStackable(),"generic "+sector+" does not stack");
            var part=stack.split(12);
            check(stack.getCount()==52&&part.getCount()==12,"stack split lost blocks");
            var first=h.absolutePos(new BlockPos(3+index++,2,2));
            UUID previous=null;
            player.setItemInHand(InteractionHand.MAIN_HAND,stack);
            for(int i=0;i<2;i++){
                var at=first.south(i);
                level.setBlock(at.below(),Blocks.STONE.defaultBlockState(),3);
                var hit=new BlockHitResult(Vec3.atCenterOf(at.below()),Direction.UP,at.below(),false);
                check(((BlockItem)stack.getItem()).place(new BlockPlaceContext(player,InteractionHand.MAIN_HAND,stack,hit)).consumesAction(),"stacked generic block failed to place");
                var placed=((WorkBlockEntity)level.getBlockEntity(at)).station();
                check(!placed.id.equals(previous)&&placed.sector==sector&&placed.profession==null&&placed.worker==null,
                    "stacked placements shared a ledger identity");
                previous=placed.id;
            }
            check(stack.getCount()==50,"placing two generic blocks consumed the wrong count");
            var portable = EmploymentData.get(level).station(previous);
            portable.setItem(0, new ItemStack(Items.STICK));
            Employment.makePortable(level, portable);
            var tokens = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                net.minecraft.world.phys.AABB.unitCubeFromLowerCorner(Vec3.atLowerCornerOf(portable.pos)), entity ->
                    br.com.kraftcity.persistence.ItemMetadata.copyOrEmpty(entity.getItem())
                        .read("KraftCityStation", net.minecraft.core.UUIDUtil.CODEC).filter(portable.id::equals).isPresent());
            check(tokens.size() == 1, "The workstation did not issue exactly one recovery token");
            var token = tokens.getFirst().getItem();
            check(token.getMaxStackSize() == 1 && !token.isStackable(), "Recovery token became stackable");
        }
        h.succeed();
    }


    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/worker_pickup_command",maxTicks=80)
    public static void worker_pickup_command_uses_the_held_registry_id_and_checks_permissions(GameTestHelper h) throws Exception {
        var f=fixture(h,Profession.Sector.INDUSTRIAL);
        check(attempt(f,Profession.COLLECTOR).equals("ok"),"Collector fixture hire failed");
        f.resident.setPos(f.player.getX()+2,f.player.getY(),f.player.getZ());
        f.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,f.resident.getEyePosition());
        var item=new ItemStack(Items.SHEARS);
        item.setDamageValue(7);
        br.com.kraftcity.persistence.ItemMetadata.update(item, data -> data.putString("fixture", "preserved"));
        f.player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,item);
        var source=f.player.createCommandSourceStack();
        var guest = ForgeFixtures.withPermission(source, net.minecraft.server.permissions.PermissionLevel.ALL);
        var operator = ForgeFixtures.withPermission(source, net.minecraft.server.permissions.PermissionLevel.GAMEMASTERS);
        check(ForgeFixtures.runCommand(guest, "kraftcity coleta adicionar") == 0, "Guest command succeeded");
        check(!WorkerPickup.allows(f.resident,item),"An unauthorized source changed the list");
        check(ForgeFixtures.runCommand(operator, "kraftcity coleta adicionar")==1,"Operator could not add item");
        check(WorkerPickup.allows(f.resident,new ItemStack(Items.SHEARS))&&f.player.getMainHandItem()==item
            &&item.getDamageValue()==7&&"preserved".equals(br.com.kraftcity.persistence.ItemMetadata.copy(item).getStringOr("fixture", "")),"Registry ID or held stack changed");
        var serialized=br.com.kraftcity.test.ForgeFixtures.saveEntity(f.resident);
        var restored=net.minecraft.world.entity.EntityType.VILLAGER.create(f.level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        br.com.kraftcity.test.ForgeFixtures.loadEntity(restored, serialized);
        check(WorkerPickup.allows(restored,item),"Permission was lost when loading the entity");
        check(ForgeFixtures.runCommand(operator, "kraftcity coleta listar")==1,"Cannot list entries");
        check(ForgeFixtures.runCommand(operator, "kraftcity coleta remover")==1
            &&!WorkerPickup.allows(f.resident,item),"Removal did not update the worker");
        ForgeFixtures.runCommand(operator, "kraftcity coleta adicionar");
        check(ForgeFixtures.runCommand(operator, "kraftcity coleta limpar confirmar")==1
            &&!WorkerPickup.allows(f.resident,item),"Confirmed clear did not remove item");
        h.succeed();
    }
}
