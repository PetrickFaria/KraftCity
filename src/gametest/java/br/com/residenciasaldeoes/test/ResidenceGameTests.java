package br.com.residenciasaldeoes.test;

import br.com.residenciasaldeoes.block.ResidenceChestBinding;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.VillagerResidenceEvents;
import br.com.residenciasaldeoes.block.*;
import br.com.residenciasaldeoes.data.ResidenceData;
import br.com.residenciasaldeoes.data.ResidentSpawnRules;
import br.com.residenciasaldeoes.data.ResidentModelType;
import br.com.residenciasaldeoes.data.WardrobePackage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import br.com.kraftcity.test.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.capabilities.Capabilities;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public final class ResidenceGameTests {
    private static final String JOB="residenciasaldeoes_emerald_transfer";
    private static void check(boolean condition,String message){if(!condition)throw new net.minecraft.gametest.framework.GameTestAssertException(net.minecraft.network.chat.Component.literal(message), 0);}

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/kc178_registration")
    public static void continuous_registration_survives_five_clicks_duplicate_and_capacity(GameTestHelper h){
        var level=h.getLevel();
        var relative=new BlockPos(5,2,5);
        var absolute=h.absolutePos(relative);
        h.setBlock(relative,ResidenciasDosAldeoes.ANCHOR.get());
        var anchor=h.getBlockEntity(relative, ResidentialAnchorBlockEntity.class);
        check(anchor.setDimensions(11, 7),"Five-resident capacity");
        var player=br.com.kraftcity.compat.WorkerActor.get(level,
            new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"RegistrationTest"));
        player.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(absolute.south()));
        var state=player.getPersistentData();
        var data=ResidenceData.get(level);
        var villagers=new java.util.ArrayList<Villager>();
        for(int i=0;i<6;i++)villagers.add(h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(4+i%3,2,6+i/3)));
        VillagerResidenceEvents.startRegistration(player,absolute);
        for(int index=0;index<6;index++){
            var resident=villagers.get(index);
            for(int attempts=0;attempts<(index==0?2:1);attempts++){
                var click=new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteractSpecific(player,
                    net.minecraft.world.InteractionHand.MAIN_HAND,resident, net.minecraft.world.phys.Vec3.ZERO);
                check(net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(click).isCanceled(),"Registration reached normal villager interaction");
                check(state.getBooleanOr("residenciasaldeoes_register", false),"Registration ended after a villager click");
            }
            check((data.owner(resident.getUUID())!=null)==(index<5),"Duplicate or capacity rule broken");
        }
        var restored=ResidenceData.load(data.save(new net.minecraft.nbt.CompoundTag()));
        check(restored.owner(villagers.get(0).getUUID()).residents.size()==5,"Five residents did not persist");
        var block=new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(absolute),
            Direction.UP,absolute,false);
        check(net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent
            .RightClickBlock(player,net.minecraft.world.InteractionHand.MAIN_HAND,absolute,block)).isCanceled()
            &&!state.getBooleanOr("residenciasaldeoes_register", false),"Block click did not cancel");
        VillagerResidenceEvents.startRegistration(player,absolute);
        var pig=h.spawn(net.minecraft.world.entity.EntityType.PIG,new BlockPos(6,2,5));
        check(net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent
            .EntityInteractSpecific(player,net.minecraft.world.InteractionHand.MAIN_HAND,pig, net.minecraft.world.phys.Vec3.ZERO)).isCanceled()
            &&!state.getBooleanOr("residenciasaldeoes_register", false),"Non-villager click did not cancel");
        VillagerResidenceEvents.startRegistration(player,absolute);
        level.removeBlock(absolute,false);
        var tick=new net.neoforged.neoforge.event.tick.PlayerTickEvent.Post(player);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(tick);
        check(!state.getBooleanOr("residenciasaldeoes_register", false),"Breaking the residence did not invalidate registration");
        h.succeed();
    }
    private static Object invoke(String name,Class<?>[] types,Object... args){
        try{Method m=VillagerResidenceEvents.class.getDeclaredMethod(name,types);m.setAccessible(true);return m.invoke(new VillagerResidenceEvents(),args);}
        catch(Exception e){throw new RuntimeException(e);}
    }
    private static void floor(GameTestHelper h){
        for(int x=0;x<16;x++)for(int z=0;z<16;z++){
            h.setBlock(new BlockPos(x,1,z),Blocks.STONE);
            // Keep ordinary idle wandering inside the disposable test platform.
            if(x==0||x==15||z==0||z==15)for(int y=2;y<=4;y++)h.setBlock(new BlockPos(x,y,z),Blocks.STONE);
        }
    }

    private static BlockPos placeTestBed(GameTestHelper h, BlockPos localHead) {
        var head = br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.WHITE).defaultBlockState()
                .setValue(BedBlock.FACING, Direction.NORTH)
                .setValue(BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD);
        h.setBlock(localHead.south(), head.setValue(BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.FOOT));
        h.setBlock(localHead, head);
        return h.absolutePos(localHead);
    }















    private static double navigationSpeed(Villager v){
        try{var field=net.minecraft.world.entity.ai.navigation.PathNavigation.class.getDeclaredField("speedModifier");field.setAccessible(true);return field.getDouble(v.getNavigation());}
        catch(Exception e){throw new RuntimeException(e);}
    }
    private static String weatherState(net.minecraft.server.level.ServerLevel level, BlockPos pos) {
        return "rain=" + level.isRaining() + ", sky=" + level.canSeeSky(pos)
                + ", surface=" + level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,pos)
                + ", biome=" + level.getBiome(pos).unwrapKey() + ", sample=" + pos;
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100,environment="residenciasaldeoes:batch/index")
    public static void indexed_chest_range_and_invalidation(GameTestHelper h){
        var level=h.getLevel();BlockPos center=h.absolutePos(new BlockPos(6,2,6));
        var index=br.com.residenciasaldeoes.data.EmeraldChestIndex.class;
        java.util.List<BlockPos> fixtures=new java.util.ArrayList<>();
        for(int distance:new int[]{5,20,100,500,1000,1001}){
            BlockPos pos=center.offset(distance,0,0);level.getChunkAt(pos); // Fixture setup ONLY: load test chunks explicitly.
            level.setBlock(pos,ResidenciasDosAldeoes.EMERALD_CHEST.get().defaultBlockState(),3);
            br.com.residenciasaldeoes.data.EmeraldChestIndex.register(level,pos);fixtures.add(pos);
        }
        var found=br.com.residenciasaldeoes.data.EmeraldChestIndex.nearby(level,center);
        for(int i=0;i<5;i++)check(found.contains(fixtures.get(i)),"Indexed location missing at "+new int[]{5,20,100,500,1000}[i]+" blocks");
        check(!found.contains(fixtures.get(5)),"Chest beyond 1000 blocks accepted");
        BlockPos unloaded=center.offset(700,0,400);check(!level.hasChunkAt(unloaded),"Unloaded fixture chunk must start unloaded");
        br.com.residenciasaldeoes.data.EmeraldChestIndex.register(level,unloaded);
        check(!br.com.residenciasaldeoes.data.EmeraldChestIndex.nearby(level,center).contains(unloaded),"Unloaded entry accepted");
        check(!level.hasChunkAt(unloaded),"Lookup forced a distant chunk load");
        BlockPos ordinary=center.offset(4,0,0);level.setBlock(ordinary,Blocks.CHEST.defaultBlockState(),3);
        br.com.residenciasaldeoes.data.EmeraldChestIndex.register(level,ordinary);
        check(!br.com.residenciasaldeoes.data.EmeraldChestIndex.nearby(level,center).contains(ordinary),"Ordinary chest accepted");
        level.removeBlock(fixtures.get(0),false);
        check(!br.com.residenciasaldeoes.data.EmeraldChestIndex.nearby(level,center).contains(fixtures.get(0)),"Removed chest retained");
        EmeraldChestBlockEntity full=(EmeraldChestBlockEntity)level.getBlockEntity(fixtures.get(1));
        full.setItem(0,new ItemStack(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get(),64));
        check(!full.hasFragmentSpace(),"Full chest reports available space");full.removeItem(0,1);check(full.hasFragmentSpace(),"Partially free stack ignored");
        System.out.println("CHEST_LOCATION_RANGE_PASSED distances=5,20,100,500,1000; navigation not asserted for distant fixtures");
        for(BlockPos pos:fixtures){if(level.getBlockEntity(pos) instanceof EmeraldChestBlockEntity chest)chest.clearContent();level.removeBlock(pos,false);}
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100,environment="residenciasaldeoes:batch/index")
    public static void captured_resident_identity_rebinds_without_duplicates(GameTestHelper h){
        var level=h.getLevel();var data=ResidenceData.get(level);BlockPos home=h.absolutePos(new BlockPos(6,2,6));check(data.setSize(data.home(level,home),5),"Could not configure capture ordering fixture");
        Villager original=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(4,2,4));
        check(data.link(level,home,original).equals("ok"),"Could not register capture fixture");
        Villager following=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(9,2,4));check(data.link(level,home,following).equals("ok"),"Could not register resident following capture fixture");
        check(data.reconcileCapturedResident(level,original),"Registered resident identity was not initialized");
        net.minecraft.nbt.CompoundTag captured=original.getPersistentData().copy();
        Villager duplicateWhileOriginalExists=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(5,2,4));duplicateWhileOriginalExists.getPersistentData().merge(captured);
        check(!data.reconcileCapturedResident(level,duplicateWhileOriginalExists),"Duplicate capture copy took a live resident registration");
        original.discard();
        Villager released=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(7,2,4));released.getPersistentData().merge(captured);
        ResidenceData reloaded=ResidenceData.load(data.save(new net.minecraft.nbt.CompoundTag()));
        check(reloaded.reconcileCapturedResident(level,released),"Release with a new entity UUID did not restore the resident link");
        check(reloaded.owner(released.getUUID())!=null&&reloaded.count(level.dimension(),home)==2,"Resident record was lost or duplicated after release");
        check(new java.util.ArrayList<>(reloaded.residents(level.dimension(),home)).equals(java.util.List.of(released.getUUID(),following.getUUID())),"Captured resident replacement did not preserve its list position");
        check(reloaded.owner(captured.read("residenciasaldeoes_resident_identity", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())==null,"Stable identity leaked into the entity UUID owner index");
        Villager ordinary=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(8,2,4));
        check(!reloaded.reconcileCapturedResident(level,ordinary),"Ordinary villager was treated as a resident");
        System.out.println("CAPTURE_IDENTITY_REBIND_PASSED persisted_token=true duplicate_live_entity_rejected=true");h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100,environment="residenciasaldeoes:batch/index")
    public static void resident_order_is_per_home_and_persistent(GameTestHelper h){
        var level=h.getLevel();var data=ResidenceData.get(level);
        BlockPos firstHome=h.absolutePos(new BlockPos(4,2,4)),secondHome=h.absolutePos(new BlockPos(10,2,10));
        var firstConfig=data.home(level,firstHome);check(data.setSize(firstConfig,13),"Could not configure first ordering fixture");
        java.util.List<java.util.UUID> original=new java.util.ArrayList<>();
        for(int i=0;i<5;i++){
            Villager villager=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(3+i,2,3));villager.setCustomName(net.minecraft.network.chat.Component.literal("Duplicado"));
            check("ok".equals(data.link(level,firstHome,villager)),"Could not link first-home ordering resident "+i);original.add(villager.getUUID());
        }
        var secondConfig=data.home(level,secondHome);check(data.setSize(secondConfig,7),"Could not configure second ordering fixture");
        java.util.List<java.util.UUID> second=new java.util.ArrayList<>();
        for(int i=0;i<3;i++){
            Villager villager=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(8+i,2,8));
            check("ok".equals(data.link(level,secondHome,villager)),"Could not link second-home ordering resident "+i);second.add(villager.getUUID());
        }
        check(data.reorderResident(level.dimension(),firstHome,original.get(4),1),"Last resident could not be moved to second position");
        check(data.reorderResident(level.dimension(),firstHome,original.get(0),4),"First resident could not be moved to the end");
        check(data.reorderResident(level.dimension(),firstHome,original.get(3),0),"Resident could not be moved several positions");
        check(data.reorderResident(level.dimension(),secondHome,second.get(0),2),"Second home's independent order could not be changed");
        java.util.List<java.util.UUID> expected=java.util.List.of(original.get(3),original.get(4),original.get(1),original.get(2),original.get(0));
        java.util.List<java.util.UUID> expectedSecond=java.util.List.of(second.get(1),second.get(2),second.get(0));
        check(new java.util.ArrayList<>(data.residents(level.dimension(),firstHome)).equals(expected),"UUID-based reordering produced the wrong first-home sequence");
        check(new java.util.ArrayList<>(data.residents(level.dimension(),secondHome)).equals(expectedSecond),"Reordering one home changed another home's sequence");
        ResidenceData restored=ResidenceData.load(data.save(new net.minecraft.nbt.CompoundTag()));
        check(new java.util.ArrayList<>(restored.residents(level.dimension(),firstHome)).equals(expected),"Resident order was not persisted through SavedData serialization");
        Villager appended=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(9,2,3));appended.setCustomName(net.minecraft.network.chat.Component.literal("Duplicado"));
        check("ok".equals(restored.link(level,firstHome,appended)),"New resident could not be appended");
        java.util.List<java.util.UUID> withAppended=new java.util.ArrayList<>(expected);withAppended.add(appended.getUUID());
        check(new java.util.ArrayList<>(restored.residents(level.dimension(),firstHome)).equals(withAppended),"New resident did not appear at the end of the customized order");
        restored.unlink(level,original.get(1));withAppended.remove(original.get(1));
        check(new java.util.ArrayList<>(restored.residents(level.dimension(),firstHome)).equals(withAppended),"Unlink changed the relative order of remaining residents");
        System.out.println("RESIDENT_ORDER_PERSISTENCE_PASSED uuid_based=true independent_homes=true append_and_unlink=true");h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100,environment="residenciasaldeoes:batch/lid")
    public static void converter_preserves_progress_and_recovers_legacy_chest_items(GameTestHelper h) {
        var position = new BlockPos(2,2,2);
        h.setBlock(position, ResidenciasDosAldeoes.EMERALD_CHEST.get());
        var converter = h.getBlockEntity(position, EmeraldChestBlockEntity.class);
        var legacy = converter.saveWithFullMetadata(h.getLevel().registryAccess());
        legacy.remove("converter_version");
        legacy.remove("accumulated");
        legacy.remove("legacy");
        var stack = new ItemStack(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get(), 64);
        var items = new net.minecraft.nbt.ListTag();
        for (int slot = 0; slot < 16; slot++) {
            var entry = br.com.kraftcity.persistence.ItemStackNbt.write(stack);
            entry.putByte("Slot", (byte)slot);
            items.add(entry);
        }
        var spare = br.com.kraftcity.persistence.ItemStackNbt.write(new ItemStack(Items.DIRT, 3));
        spare.putByte("Slot", (byte)26);
        items.add(spare);
        legacy.put("Items", items);
        br.com.kraftcity.test.ForgeFixtures.loadBlockEntity(converter, legacy);
        h.startSequence().thenWaitUntil(() -> check(converter.accumulated() == 24 && converter.getItem(1).getCount() == 4,
                    "The original chest's 1024 fragments were not converted exactly once"))
                .thenExecute(() -> {
                    var saved = converter.saveWithFullMetadata(h.getLevel().registryAccess());
                    br.com.kraftcity.test.ForgeFixtures.loadBlockEntity(converter, saved);
                    check(converter.accumulated() == 24 && converter.getItem(1).is(Items.EMERALD), "Reload changed the remainder");
                    check(converter.hasLegacyItems(), "Legacy non-fragment item was lost");
                    var player = br.com.kraftcity.test.ForgeFixtures.actor(h.getLevel());
                    converter.recoverLegacy(player);
                    check(player.getInventory().countItem(Items.DIRT) == 3 && !converter.hasLegacyItems(),
                            "Legacy item could not be recovered exactly once");
                }).thenSucceed();
    }

    private static int deliveredFragments(EmeraldChestBlockEntity converter) {
        return converter.accumulated() + converter.getItem(0).getCount()
                + EmeraldChestBlockEntity.COST * converter.getItem(1).getCount();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=2400,environment="residenciasaldeoes:batch/floor")
    public static void floor_anchor_real_dawn_and_nearby_chest(GameTestHelper h){
        floor(h);BlockPos hp=new BlockPos(6,1,6),cp=new BlockPos(12,2,6);
        h.setBlock(hp,ResidenciasDosAldeoes.ANCHOR.get());h.setBlock(cp,ResidenciasDosAldeoes.EMERALD_CHEST.get());
        ResidentialAnchorBlockEntity anchor=h.getBlockEntity(hp, ResidentialAnchorBlockEntity.class);
        EmeraldChestBlockEntity chest=h.getBlockEntity(cp, EmeraldChestBlockEntity.class);
        ResidenceChestBinding.bind(anchor,h.getBlockEntity(cp, net.minecraft.world.level.block.entity.BlockEntity.class));
        Villager v=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(4,2,6));v.setAge(0);
        ResidenceData data=ResidenceData.get(h.getLevel());check(data.link(h.getLevel(),h.absolutePos(hp),v).equals("ok"),"Floor home link failed");
        check(anchor.getSize()==3,"Use the default small residence");
        check(h.absolutePos(cp).distSqr(h.absolutePos(hp))>1,"Chest must lie outside the old one-block radius");
        check(!h.getLevel().isEmptyBlock(h.absolutePos(hp).relative(Direction.NORTH)),"Reproduce solid neighbors at anchor Y");
        h.runAtTickTime(30,()->check(invoke("findApproach",new Class[]{net.minecraft.server.level.ServerLevel.class,BlockPos.class,Villager.class},h.getLevel(),h.absolutePos(hp),v)!=null,"Floor anchor has no walkable approach"));
        br.com.kraftcity.test.ForgeFixtures.setDayTime(h.getLevel(), 18000);int[] paid={0};double[] pickup={0};
        h.runAtTickTime(5,()->br.com.kraftcity.test.ForgeFixtures.setDayTime(h.getLevel(), 0));
        h.runAtTickTime(190,()->check(anchor.isEmpty(),"Payment happened before the original 200 ticks"));
        h.runAtTickTime(220,()->{paid[0]=anchor.getItem(0).getCount();check(paid[0]>0,"Payment absent after 10 seconds");});
        h.runAtTickTime(495,()->check(!v.getPersistentData().contains(JOB)&&deliveredFragments(chest)==0,"Transport started before 15 seconds after payment"));
        h.runAtTickTime(2300,()->{
            int anchorCount=0,chestCount=0,cargoCount=0;
            for(int slot=0;slot<anchor.getContainerSize();slot++)anchorCount+=anchor.getItem(slot).getCount();
            chestCount=deliveredFragments(chest);
            if(v.getPersistentData().contains(JOB)){var cargo=v.getPersistentData().getCompoundOrEmpty(JOB).getListOrEmpty("cargo");for(int i=0;i<cargo.size();i++)cargoCount+=br.com.kraftcity.persistence.ItemStackNbt.read(cargo.getCompoundOrEmpty(i)).getCount();}
            System.out.println("PHYSICAL_TRANSPORT_DIAGNOSTIC paid="+paid[0]+" anchor="+anchorCount+" pending="+anchor.getPendingFragments()+" chest="+chestCount+" cargo="+cargoCount+" stage="+(v.getPersistentData().contains(JOB)?v.getPersistentData().getCompoundOrEmpty(JOB).getIntOr("stage", 0):-1)+" position="+v.blockPosition());
        });
        h.succeedWhen(()->{
            if(v.getPersistentData().contains(JOB)&&v.getPersistentData().getCompoundOrEmpty(JOB).contains("cargo"))pickup[0]=1;
            check(deliveredFragments(chest)>0,"Waiting for floor-anchor physical delivery");
            check(paid[0]>0&&deliveredFragments(chest)==paid[0]&&anchor.isEmpty(),"Payment/transport lost or duplicated items");
            check(v.getX()>h.absolutePos(hp).getX()+2,"Courier did not physically approach the chest");
        });
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=450,environment="residenciasaldeoes:batch/manual_residence_deposit")
    public static void residences_restore_legacy_cargo_and_only_deliver_to_the_manual_chest(GameTestHelper h){
        floor(h);
        var level=h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 6000);
        var hp=new BlockPos(6,1,6);
        var cp=new BlockPos(12,2,6);
        h.setBlock(hp,ResidenciasDosAldeoes.ANCHOR.get());
        h.setBlock(cp,ResidenciasDosAldeoes.EMERALD_CHEST.get());
        var start=h.getBlockEntity(hp, ResidentialAnchorBlockEntity.class);
        var old=h.getBlockEntity(cp, EmeraldChestBlockEntity.class);
        var courier=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(4,2,6));
        courier.setAge(0);
        var data=ResidenceData.get(level);
        check(data.link(level,h.absolutePos(hp),courier).equals("ok"),"Could not link courier");
        var home=data.home(level,h.absolutePos(hp));
        var id=data.nextProductionDawnEventId();
        start.recordDailyProduction(id,11);
        data.queueCollection(home,id,level.getGameTime());
        var job=new net.minecraft.nbt.CompoundTag();
        job.putLong("anchor",h.absolutePos(hp).asLong());
        job.putLong("chest",h.absolutePos(cp).asLong());
        job.putInt("stage",1);
        var cargo=new net.minecraft.nbt.ListTag();
        for(var stack:start.takeAvailableFragments(7))cargo.add(br.com.kraftcity.persistence.ItemStackNbt.write(stack));
        job.put("cargo",cargo);
        courier.getPersistentData().put(JOB,job);
        var selected=new BlockPos(10,2,6);
        h.setBlock(selected,Blocks.CHEST);
        var destination=h.getBlockEntity(selected, net.minecraft.world.level.block.entity.ChestBlockEntity.class);
        h.startSequence().thenIdle(55).thenExecute(()->{
            check(start.countItem(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get())==11
                &&old.isEmpty()&&destination.isEmpty()&&!courier.getPersistentData().contains(JOB)
                &&!home.pendingCollections.isEmpty(),"Legacy cargo was lost or an unbound chest was selected");
            ResidenceChestBinding.bind(start,destination);
            var restored=new ResidentialAnchorBlockEntity(h.absolutePos(hp),start.getBlockState());
            br.com.kraftcity.test.ForgeFixtures.loadBlockEntity(restored, start.saveWithFullMetadata(start.getLevel().registryAccess()));
            check(ResidenceChestBinding.target(level,restored).pos().equals(h.absolutePos(selected)),"Link failed NBT reload");
        }).thenWaitUntil(()->{
            check(destination.countItem(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get())==11&&old.isEmpty()
                &&start.isEmpty(),"Approved vanilla destination did not receive the exact restored quantity");
            check(courier.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(h.absolutePos(selected)))<=9,
                "The courier deposited remotely");
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=900,environment="residenciasaldeoes:batch/missing")
    public static void missing_chest_and_temporary_obstruction(GameTestHelper h){
        // The fixture has 19 fragments, requiring at least two physical trips.
        br.com.kraftcity.test.ForgeFixtures.setDayTime(h.getLevel(), 6_000L);
        h.getLevel().setWeatherParameters(2_000,0,false,false);
        floor(h);BlockPos hp=new BlockPos(6,1,6),cp=new BlockPos(10,2,6);
        // Keep both trips on the same level route, independent of idle wandering
        // while the chest is missing and of routes over the blocking stones.
        for(int x=1;x<15;x++)for(int y=2;y<=4;y++){
            h.setBlock(new BlockPos(x,y,5),Blocks.STONE);
            h.setBlock(new BlockPos(x,y,7),Blocks.STONE);
        }
        h.setBlock(hp,ResidenciasDosAldeoes.ANCHOR.get());
        ResidentialAnchorBlockEntity anchor=h.getBlockEntity(hp, ResidentialAnchorBlockEntity.class);
        Villager v=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(4,2,6));v.setAge(0);
        ResidenceData data=ResidenceData.get(h.getLevel());data.link(h.getLevel(),h.absolutePos(hp),v);
        var home=data.home(h.getLevel(),h.absolutePos(hp));long id=data.nextProductionDawnEventId();
        anchor.recordDailyProduction(id,19);data.queueCollection(home,id,h.getLevel().getGameTime());
        h.runAtTickTime(40,()->{
            check(anchor.getItem(0).getCount()==19&&!v.getPersistentData().contains(JOB),"No chest consumed fragments");
            h.setBlock(cp,ResidenciasDosAldeoes.EMERALD_CHEST.get());
            for(Direction direction:Direction.Plane.HORIZONTAL)for(int y=0;y<3;y++)h.setBlock(cp.relative(direction).above(y),Blocks.STONE);
        });
        h.runAtTickTime(150,()->{
            check(anchor.getItem(0).getCount()==19&&!v.getPersistentData().contains(JOB),"Blocked path consumed fragments or assigned an unreachable courier");
            check(!home.pendingCollections.isEmpty(),"Unavailable route deleted queued work");
            ResidenceChestBinding.bind(anchor,h.getBlockEntity(cp, net.minecraft.world.level.block.entity.BlockEntity.class));
            for(int y=0;y<3;y++)h.setBlock(cp.west().above(y),Blocks.AIR);
        });
        h.succeedWhen(()->{
            var chest=h.getBlockEntity(cp, EmeraldChestBlockEntity.class);
            check(chest!=null&&deliveredFragments(chest)>0,"Waiting for retry after obstruction removed");
            check(deliveredFragments(chest)==19&&anchor.isEmpty(),"Retry lost/duplicated fragments: chest="+chest.getItem(0).getCount()+" anchor="+anchor.getItem(0).getCount());
        });
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=700,environment="residenciasaldeoes:batch/available")
    public static void first_available_registered_courier(GameTestHelper h){
        floor(h);BlockPos hp=new BlockPos(6,2,6),cp=new BlockPos(10,2,6);
        h.setBlock(hp,ResidenciasDosAldeoes.ANCHOR.get());h.setBlock(cp,ResidenciasDosAldeoes.EMERALD_CHEST.get());
        ResidentialAnchorBlockEntity anchor=h.getBlockEntity(hp, ResidentialAnchorBlockEntity.class);
        ResidenceChestBinding.bind(anchor,h.getBlockEntity(cp, net.minecraft.world.level.block.entity.BlockEntity.class));
        anchor.setDimensions(11, 11);
        // Keep the unavailable resident away from the courier's one-block path.
        Villager unavailable=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(2,2,3));unavailable.setAge(0);unavailable.setNoAi(true);
        Villager courier=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(4,2,6));courier.setAge(0);
        ResidenceData data=ResidenceData.get(h.getLevel());check(data.link(h.getLevel(),h.absolutePos(hp),unavailable).equals("ok"),"First link failed");check(data.link(h.getLevel(),h.absolutePos(hp),courier).equals("ok"),"Second link failed");
        var home=data.home(h.getLevel(),h.absolutePos(hp));long id=data.nextProductionDawnEventId();
        anchor.recordDailyProduction(id,23);data.queueCollection(home,id,h.getLevel().getGameTime());
        h.succeedWhen(()->{
            check(!unavailable.getPersistentData().contains(JOB),"Unavailable resident assigned");
            if(courier.getPersistentData().contains(JOB)){
                check(courier.getPersistentData().getCompoundOrEmpty(JOB).getLongOr("anchor", 0L)==h.absolutePos(hp).asLong(),"Second resident assigned to the wrong residence");
                h.succeed();
            }
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=700,environment="residenciasaldeoes:batch/professional_courier")
    public static void first_employed_resident_carries_fragments_and_keeps_both_contracts(GameTestHelper h) {
        var level=h.getLevel();
        ResidentialTestEnvironment.clearFixtureWorld(level);
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
        // Restore the clear corridor expected by floor(h) before creating this residence.
        for(int x=1;x<15;x++)for(int z=1;z<15;z++)for(int y=2;y<=4;y++)
            h.setBlock(new BlockPos(x,y,z),Blocks.AIR);
        // Let the world process any clock jump before creating the residence.
        h.runAfterDelay(6,()->exerciseEmployedCourier(h));
    }

    private static void exerciseEmployedCourier(GameTestHelper h){
        var level=h.getLevel();
        floor(h);
        var homePos=new BlockPos(7,2,6);
        var chestPos=new BlockPos(13,2,6);
        h.setBlock(homePos,ResidenciasDosAldeoes.ANCHOR.get());
        h.setBlock(chestPos,ResidenciasDosAldeoes.EMERALD_CHEST.get());
        var anchor=h.getBlockEntity(homePos, ResidentialAnchorBlockEntity.class);
        var chest=h.getBlockEntity(chestPos, EmeraldChestBlockEntity.class);
        anchor.setDimensions(11, 11);
        ResidenceChestBinding.bind(anchor,chest);
        var data=ResidenceData.get(level);
        var residents=new java.util.ArrayList<Villager>();
        for(int i=0;i<2;i++){
            var profession=i==0?br.com.kraftcity.employment.Profession.LUMBERJACK:br.com.kraftcity.employment.Profession.FARMER;
            var post=new BlockPos(4+2*i,2,11);
            var worker=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,post.south());
            worker.setAge(0);
            check(data.link(level,h.absolutePos(homePos),worker).equals("ok"),"Resident registration");
            h.setBlock(post,br.com.kraftcity.employment.WorkModule.INDUSTRIAL.get());
            var station=(h.getBlockEntity(post, br.com.kraftcity.employment.WorkBlockEntity.class)).station();
            var player=br.com.kraftcity.compat.WorkerActor.get(level,new com.mojang.authlib.GameProfile(
                java.util.UUID.randomUUID(),"CourierTest"));
            player.setPos(worker.position());
            station.setItem(31,new ItemStack(Items.EMERALD,30));
            check(br.com.kraftcity.employment.Employment.hire(player,station,worker.getUUID(),profession).equals("ok"),
                "Professional contract");
            residents.add(worker);
        }
        var first=residents.get(0);
        var second=residents.get(1);
        var home=data.owner(first.getUUID());
        long batch=data.nextProductionDawnEventId();
        anchor.recordDailyProduction(batch,19);
        data.queueCollection(home,batch,level.getGameTime());
        var fragment=ResidenciasDosAldeoes.EMERALD_FRAGMENT.get();
        var start=first.position();
        h.startSequence().thenWaitUntil(()->check(first.getPersistentData().contains(JOB)
            &&!second.getPersistentData().contains(JOB),"The first employed resident did not get the route"))
            .thenWaitUntil(()->check(first.getPersistentData().getCompoundOrEmpty(JOB).getIntOr("stage", 0)==1
                &&first.distanceToSqr(start)>9,"The courier did not travel to pick up the fragments"))
            .thenWaitUntil(()->check(deliveredFragments(chest)==19&&anchor.isEmpty(),
                "Fragments not delivered exactly once")).thenExecute(()->{
                    check(first.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(h.absolutePos(chestPos)))<9,
                        "Worker deposited remotely");
                    check(br.com.kraftcity.employment.Employment.valid(level,first.getUUID())
                        &&br.com.kraftcity.employment.Employment.valid(level,second.getUUID()),"A contract was lost");
                    check(!first.getPersistentData().contains(JOB),"Empty anchor kept the courier on an unnecessary return trip");
                })
            .thenIdle(45).thenExecute(()->check(deliveredFragments(chest)==19&&anchor.isEmpty(),
                    "The next collection pass changed the stock: chest="+deliveredFragments(chest)+" anchor="+anchor.getItem(0)+" pending="+home.pendingCollections)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100, environment="residenciasaldeoes:batch/default")
    public static void resident_opacity_is_individual_and_persistent(GameTestHelper h){
        var level=h.getLevel();var data=ResidenceData.get(level);
        Villager translucent=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(3,2,3));
        Villager opaque=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(9,2,9));
        BlockPos firstHome=h.absolutePos(new BlockPos(2,1,2)),secondHome=h.absolutePos(new BlockPos(10,1,10));
        check("ok".equals(data.link(level,firstHome,translucent)),"first resident should link for opacity persistence test");
        check("ok".equals(data.link(level,secondHome,opaque)),"second resident should link for opacity independence test");
        check(data.residentOpacity(translucent.getUUID())==100,"legacy/default opacity should be 100 percent");
        check(data.residentOpacity(opaque.getUUID())==100,"each resident should default independently to 100 percent");
        data.setResidentOpacity(translucent.getUUID(),37);
        data.setResidentOpacity(opaque.getUUID(),0);
        var restored=ResidenceData.load(data.save(new net.minecraft.nbt.CompoundTag()));
        check(restored.residentOpacity(translucent.getUUID())==37,"first resident opacity should survive SavedData serialization");
        check(restored.residentOpacity(opaque.getUUID())==0,"zero opacity should persist independently");
        data.setResidentOpacity(translucent.getUUID(),150);
        check(data.residentOpacity(translucent.getUUID())==100,"opacity should clamp to 100");
        data.setResidentOpacity(translucent.getUUID(),-4);
        check(data.residentOpacity(translucent.getUUID())==0,"opacity should clamp to zero");
        data.unlink(level,translucent.getUUID());data.unlink(level,opaque.getUUID());
        translucent.discard();opaque.discard();
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100, environment="residenciasaldeoes:batch/default")
    public static void wardrobe_package_accepts_1024_skin_atlas(GameTestHelper h){
        try{
            var image=new java.awt.image.BufferedImage(1024,1024,java.awt.image.BufferedImage.TYPE_INT_ARGB);
            ByteArrayOutputStream png=new ByteArrayOutputStream();javax.imageio.ImageIO.write(image,"png",png);
            ByteArrayOutputStream archive=new ByteArrayOutputStream();
            try(ZipOutputStream zip=new ZipOutputStream(archive)){
                zip.putNextEntry(new ZipEntry("manifest.json"));zip.write("{\"schema\":1,\"base_texture\":\"textures/base.png\"}".getBytes(StandardCharsets.UTF_8));zip.closeEntry();
                zip.putNextEntry(new ZipEntry("textures/base.png"));zip.write(png.toByteArray());zip.closeEntry();
            }
            check(WardrobePackage.parse(archive.toByteArray()).baseTexture().equals("textures/base.png"),"1024x1024 skin atlas should pass wardrobe validation");
        }catch(Exception invalid){throw new net.minecraft.gametest.framework.GameTestAssertException(net.minecraft.network.chat.Component.literal("1024x1024 skin atlas was rejected: "+invalid.getMessage()), 0);}
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100, environment="residenciasaldeoes:batch/default")
    public static void ten_output_slots_and_legacy_nbt(GameTestHelper h){
        BlockPos pos=new BlockPos(2,2,2);
        h.setBlock(pos,ResidenciasDosAldeoes.ANCHOR.get());
        ResidentialAnchorBlockEntity anchor=h.getBlockEntity(pos, ResidentialAnchorBlockEntity.class);
        check(anchor.getContainerSize()==10,"Anchor must expose ten slots");
        var legacy=net.minecraft.core.NonNullList.withSize(5,ItemStack.EMPTY);
        for(int i=0;i<5;i++)legacy.set(i,new ItemStack(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get(),i+10));
        var output = net.minecraft.world.level.storage.TagValueOutput.createWithContext(
            net.minecraft.util.ProblemReporter.DISCARDING, h.getLevel().registryAccess());
        net.minecraft.world.ContainerHelper.saveAllItems(output, legacy);
        var old = output.buildResult();
        anchor.setOutputItem(9,new ItemStack(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get(),33));
        br.com.kraftcity.test.ForgeFixtures.loadBlockEntity(anchor, old);
        for(int i=0;i<5;i++)check(anchor.getItem(i).getCount()==i+10,"Legacy slot moved/lost/duplicated: "+i);
        for(int i=5;i<10;i++)check(anchor.getItem(i).isEmpty(),"New legacy slot not empty: "+i);
        check(!anchor.setOutputItem(9,new ItemStack(Items.DIRT,5)),"Output accepted invalid item");
        anchor.clearContent();
        anchor.setOutputItem(9,new ItemStack(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get(),60));
        long event=ResidenceData.get(h.getLevel()).nextProductionDawnEventId();
        anchor.recordDailyProduction(event,10);
        check(anchor.getItem(9).getCount()==64&&anchor.getItem(0).getCount()==6,"Existing pile not filled before empty slot");
        anchor.clearContent();
        anchor.recordDailyProduction(ResidenceData.get(h.getLevel()).nextProductionDawnEventId(),700);
        for(int i=0;i<10;i++)check(anchor.getItem(i).getCount()==64,"Capacity did not include slot "+i);
        check(anchor.getPendingFragments()==60,"Overflow lost");
        check(anchor.getUpdateTag(anchor.getLevel().registryAccess()).getListOrEmpty("Items").size()==10,"Client update omitted output items");
        var saved=anchor.saveWithFullMetadata(anchor.getLevel().registryAccess());
        ResidentialAnchorBlockEntity reloaded=new ResidentialAnchorBlockEntity(h.absolutePos(pos),anchor.getBlockState());
        br.com.kraftcity.test.ForgeFixtures.loadBlockEntity(reloaded, saved);
        h.getLevel().removeBlockEntity(h.absolutePos(pos));h.getLevel().setBlockEntity(reloaded);
        for(int i=0;i<10;i++)check(reloaded.getItem(i).getCount()==64,"Reload lost slot "+i);
        check(reloaded.getPendingFragments()==60,"Reload lost overflow");
        var player=br.com.kraftcity.test.ForgeFixtures.actor(h.getLevel());
        player.getInventory().clearContent();
        var menu=new br.com.residenciasaldeoes.menu.AnchorMenu(1,player.getInventory(),h.absolutePos(pos));
        check(menu.slots.size()==10,"Menu does not expose ten slots");
        for(int i=0;i<10;i++){
            var slot=menu.slots.get(i);
            check(!slot.mayPlace(new ItemStack(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get())),"Manual fragment insertion allowed");
            check(!slot.mayPlace(new ItemStack(Items.DIRT)),"Manual dirt insertion allowed");
            check(slot.y==210&&slot.x==menu.slots.get(0).x+i*21,"Slots not aligned in a single bottom row");
        }
        check(Math.abs(menu.slots.get(0).x+menu.slots.get(9).x+18-br.com.residenciasaldeoes.menu.AnchorMenu.WIDTH)<=1,
            "Output row is not centered in the residential interface");
        check(menu.quickMoveStack(player,9).getCount()==64,"Cannot withdraw tenth slot with shift-click");
        check(player.getInventory().countItem(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get())==64,"Withdrawal lost items");
        check(reloaded.getItem(9).getCount()==60&&reloaded.getPendingFragments()==0,"Overflow not replenished");
        menu.clicked(9,0,net.minecraft.world.inventory.ClickType.PICKUP,player);
        check(menu.getCarried().getCount()==60&&reloaded.getItem(9).isEmpty(),"Normal withdrawal failed");
        menu.clicked(9,0,net.minecraft.world.inventory.ClickType.PICKUP,player);
        check(menu.getCarried().getCount()==60&&reloaded.getItem(9).isEmpty(),"Manual insertion consumed items");
        int cargo=0;
        while(!reloaded.isEmpty()){
            var trip=reloaded.takeAvailableFragments(15);check(!trip.isEmpty(),"Transport cannot read remaining slots");
            for(ItemStack stack:trip)cargo+=stack.getCount();
        }
        check(cargo+64+menu.getCarried().getCount()==700,"Collection lost or duplicated fragments");
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100, environment="residenciasaldeoes:batch/default")
    public static void chest_filter_and_capacity(GameTestHelper h){
        h.setBlock(new BlockPos(2,2,2),ResidenciasDosAldeoes.EMERALD_CHEST.get());
        EmeraldChestBlockEntity chest=h.getBlockEntity(new BlockPos(2,2,2), EmeraldChestBlockEntity.class);
        IItemHandler handler=IItemHandler.of(java.util.Objects.requireNonNull(Capabilities.Item.BLOCK.getCapability(h.getLevel(),chest.getBlockPos(),chest.getBlockState(),chest,Direction.UP)));
        ItemStack dirt=new ItemStack(Items.DIRT,17);
        check(handler.insertItem(0,dirt,false).getCount()==17,"Invalid items consumed");
        check(dirt.getCount()==17&&deliveredFragments(chest)==0,"Invalid insertion mutated storage/source");
        chest.setItem(0,new ItemStack(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get(),64));
        ItemStack remainder=new ItemStack(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get(),12);
        check(chest.insertFragments(remainder)==0&&remainder.getCount()==12,"Full chest lost fragments");
        chest.removeItem(0,64); // An empty destination exposes invalid-item deletion regressions.
        var player=br.com.kraftcity.test.ForgeFixtures.actor(h.getLevel());
        player.getInventory().setItem(9,new ItemStack(Items.DIRT,17));
        var menu=new br.com.residenciasaldeoes.menu.EmeraldChestMenu(1,player.getInventory(),chest);
        check(menu.quickMoveStack(player,2).isEmpty(),"Invalid shift-click accepted");
        check(player.getInventory().getItem(9).getCount()==17,"Invalid shift-click deleted player's items");
        check(chest.getItem(0).isEmpty(),"Invalid item entered an empty chest slot");
        chest.setItem(0,new ItemStack(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get(),64));
        net.minecraft.nbt.CompoundTag saved=chest.saveWithFullMetadata(chest.getLevel().registryAccess());
        br.com.kraftcity.test.ForgeFixtures.loadBlockEntity(chest, saved);check(chest.getItem(0).getCount()==64,"NBT persistence failed");
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=400,environment="residenciasaldeoes:batch/converter_automation")
    public static void converter_accumulates_across_stacks_and_hoppers_without_overflow(GameTestHelper h) {
        var position = new BlockPos(3,3,3);
        h.setBlock(position, ResidenciasDosAldeoes.EMERALD_CHEST.get());
        var converter = h.getBlockEntity(position, EmeraldChestBlockEntity.class);
        var fragment = ResidenciasDosAldeoes.EMERALD_FRAGMENT.get();
        for (int remaining = 249; remaining > 0; remaining -= 64) {
            converter.setItem(0, new ItemStack(fragment, Math.min(64, remaining)));
            converter.process();
        }
        check(converter.accumulated() == 249 && converter.getItem(1).isEmpty(), "249 fragments produced an emerald");
        converter.setItem(1, new ItemStack(Items.EMERALD, 64));
        converter.setItem(0, new ItemStack(fragment));
        converter.process();
        check(converter.accumulated() == 249 && converter.getItem(0).getCount() == 1, "A full output consumed the input");
        converter.removeItem(0,1);
        converter.removeItem(1,64);
        h.setBlock(position.above(), Blocks.HOPPER.defaultBlockState());
        h.setBlock(position.below(), Blocks.HOPPER.defaultBlockState());
        var upper = h.getBlockEntity(position.above(), net.minecraft.world.level.block.entity.HopperBlockEntity.class);
        var lower = h.getBlockEntity(position.below(), net.minecraft.world.level.block.entity.HopperBlockEntity.class);
        upper.setItem(0, new ItemStack(fragment));
        h.startSequence().thenWaitUntil(() -> check(lower.countItem(Items.EMERALD) == 1 && converter.accumulated() == 0,
                "The upper and lower hoppers did not convert exactly 250 fragments"))
            .thenExecute(() -> {
                int total = 10_125;
                while (total > 0) {
                    int count = Math.min(64, total);
                    converter.setItem(0, new ItemStack(fragment, count));
                    while (!converter.getItem(0).isEmpty()) converter.process();
                    total -= count;
                }
                check(converter.getItem(1).getCount() == 40 && converter.accumulated() == 125, "Batch processing lost a remainder");
            }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=20,environment="residenciasaldeoes:batch/lid")
    public static void converter_keeps_preupdate_credit_while_output_is_full(GameTestHelper h) {
        var position = new BlockPos(2,2,2);
        h.setBlock(position, ResidenciasDosAldeoes.EMERALD_CHEST.get());
        var converter = h.getBlockEntity(position, EmeraldChestBlockEntity.class);
        converter.setItem(1, new ItemStack(Items.EMERALD, 64));
        var saved = converter.saveWithFullMetadata(h.getLevel().registryAccess());
        saved.putInt("accumulated", 750);
        br.com.kraftcity.test.ForgeFixtures.loadBlockEntity(converter, saved);
        converter.process();
        check(converter.accumulated() == 750, "Migration consumed credit with a full output");
        converter.removeItem(1, 64);
        for (int i = 0; i < 4; i++) converter.process();
        check(converter.accumulated() == 0 && converter.getItem(1).getCount() == 3,
                "Stored 750 fragments must yield exactly three emeralds without new input");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100, environment="residenciasaldeoes:batch/default")
    public static void door_states(GameTestHelper h){
        floor(h);
        int x=2;
        for(Direction facing:Direction.Plane.HORIZONTAL){
            BlockPos p=new BlockPos(x++,2,2);
            for(DoorHingeSide hinge:DoorHingeSide.values())for(boolean open:new boolean[]{false,true}){
                var state=ResidenciasDosAldeoes.REINFORCED_DOOR.get().defaultBlockState().setValue(DoorBlock.FACING,facing).setValue(DoorBlock.HINGE,hinge).setValue(DoorBlock.OPEN,open);
                h.setBlock(p,state);h.setBlock(p.above(),state.setValue(DoorBlock.HALF,DoubleBlockHalf.UPPER));
                var reference=Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING,facing).setValue(DoorBlock.HINGE,hinge).setValue(DoorBlock.OPEN,open);
                check(state.getCollisionShape(h.getLevel(),h.absolutePos(p)).bounds().equals(reference.getCollisionShape(h.getLevel(),h.absolutePos(p)).bounds()),"Door collision changed");
                BlockPos absolute=h.absolutePos(p);
                var player=br.com.kraftcity.test.ForgeFixtures.actor(h.getLevel());
                br.com.kraftcity.test.ForgeFixtures.useBlock(state, h.getLevel(), absolute, player, net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(absolute),Direction.UP,absolute,false));
                check(h.getLevel().getBlockState(absolute).getValue(DoorBlock.OPEN)==!open,"Manual door toggle failed");
                check(h.getLevel().getBlockState(absolute.above()).getValue(DoorBlock.OPEN)==!open,"Upper half did not toggle");
            }
        }
        h.succeed();
    }
    private static void placeOpenDoor(GameTestHelper h,BlockPos pos,net.minecraft.world.level.block.Block block){
        placeDoor(h,pos,block,true);
    }
    private static void placeDoor(GameTestHelper h,BlockPos pos,net.minecraft.world.level.block.Block block,boolean open){
        var lower=block.defaultBlockState().setValue(DoorBlock.HALF,DoubleBlockHalf.LOWER).setValue(DoorBlock.OPEN,open);
        var upper=block.defaultBlockState().setValue(DoorBlock.HALF,DoubleBlockHalf.UPPER).setValue(DoorBlock.OPEN,open);
        h.setBlock(pos,lower);h.setBlock(pos.above(),upper);
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=240,environment="residenciasaldeoes:batch/kc154_resident_passage")
    public static void unemployed_resident_crosses_and_recloses_door_and_gate(GameTestHelper h){
        var level=h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
        level.setWeatherParameters(10000,0,false,false);
        var start=new BlockPos(3,132,6);
        var doorPos=start.east(2);
        var gatePos=start.east(5);
        var target=h.absolutePos(start.east(8));
        var destination=net.minecraft.world.phys.Vec3.atBottomCenterOf(target);
        for(int x=2;x<=12;x++){
            h.setBlock(new BlockPos(x,131,6),Blocks.STONE);
            for(int z:new int[]{5,7})
                for(int y=132;y<=133;y++)h.setBlock(new BlockPos(x,y,z),Blocks.STONE);
        }
        h.setBlock(start.west(),ResidenciasDosAldeoes.ANCHOR.get());
        var resident=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,start);
        check("ok".equals(ResidenceData.get(level).link(level,h.absolutePos(start.west()),resident)),"unemployed resident not linked");
        var door=Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING,Direction.EAST);
        h.setBlock(doorPos,door);
        h.setBlock(doorPos.above(),door.setValue(DoorBlock.HALF,DoubleBlockHalf.UPPER));
        h.setBlock(gatePos,Blocks.OAK_FENCE_GATE.defaultBlockState()
            .setValue(net.minecraft.world.level.block.FenceGateBlock.FACING,Direction.EAST));
        // Give the brain the route so an idle stroll cannot replace a path
        // issued independently through the navigator during this fixture.
        var directedWalk=new net.minecraft.world.entity.ai.memory.WalkTarget(target,.6F,0);
        var walkMemory=net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET;
        boolean[] opened=new boolean[2];
        h.onEachTick(()->{
            opened[0]|=h.getBlockState(doorPos).getValue(DoorBlock.OPEN);
            opened[1]|=h.getBlockState(gatePos).getValue(net.minecraft.world.level.block.FenceGateBlock.OPEN);
            if(resident.getBrain().getMemory(walkMemory).orElse(null)!=directedWalk)
                resident.getBrain().setMemory(walkMemory,directedWalk);
        });
        h.succeedWhen(()->{
            check(opened[0]&&opened[1]&&resident.distanceToSqr(destination)<=1
                    &&resident.getX()>h.absolutePos(gatePos).getX()+1.5,
                "resident did not walk past both passages: "+resident.position()+", door="+opened[0]+", gate="+opened[1]);
            check(!h.getBlockState(doorPos).getValue(DoorBlock.OPEN)
                &&!h.getBlockState(gatePos).getValue(net.minecraft.world.level.block.FenceGateBlock.OPEN),
                "a passage remained open after the resident left it");
            resident.setNoAi(true);
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1000,environment="residenciasaldeoes:batch/courier-door")
    public static void courier_opens_only_a_residential_door_on_its_active_path(GameTestHelper h){
        floor(h);var level=h.getLevel();br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 13_001L);level.setWeatherParameters(0,12_000,true,false);level.setRainLevel(1.0F);
        BlockPos homeLocal=new BlockPos(6,2,8);h.setBlock(homeLocal,ResidenciasDosAldeoes.ANCHOR.get());
        check((h.getBlockEntity(homeLocal, ResidentialAnchorBlockEntity.class)).setDimensions(5, 5),"Could not expand courier-door residence");
        Villager courier=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(6,2,6));
        ResidenceData data=ResidenceData.get(level);BlockPos home=h.absolutePos(homeLocal);
        check("ok".equals(data.link(level,home,courier)),"Could not link courier-door resident");
        BlockPos doorLocal=new BlockPos(7,2,6),unrelatedLocal=new BlockPos(7,2,9);
        var courierLower=Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING,Direction.EAST)
                .setValue(DoorBlock.HALF,DoubleBlockHalf.LOWER).setValue(DoorBlock.OPEN,false);
        var courierUpper=courierLower.setValue(DoorBlock.HALF,DoubleBlockHalf.UPPER);
        h.setBlock(doorLocal,courierLower);h.setBlock(doorLocal.above(),courierUpper);
        placeDoor(h,unrelatedLocal,Blocks.SPRUCE_DOOR,false);
        for(int x=6;x<=8;x++)for(int z:new int[]{5,7})for(int y=2;y<=3;y++)h.setBlock(new BlockPos(x,y,z),Blocks.STONE);
        BlockPos door=h.absolutePos(doorLocal),destination=h.absolutePos(new BlockPos(9,2,6));
        BlockPos chest=h.absolutePos(new BlockPos(10,2,6));h.setBlock(new BlockPos(10,2,6),ResidenciasDosAldeoes.EMERALD_CHEST.get());
        var job=new net.minecraft.nbt.CompoundTag();job.putLong("anchor",home.asLong());job.putLong("chest",chest.asLong());
        var anchor=h.getBlockEntity(homeLocal, ResidentialAnchorBlockEntity.class);
        ResidenceChestBinding.bind(anchor,level.getBlockEntity(chest));
        job.store("destination_id", net.minecraft.core.UUIDUtil.CODEC,ResidenceChestBinding.target(level,anchor).id());
        job.putInt("stage",1);job.putLong("chest_approach",destination.asLong());job.putLong("home_approach",h.absolutePos(new BlockPos(6,2,6)).asLong());job.putLong("started",level.getGameTime());
        courier.getPersistentData().put(JOB,job);
        check(VillagerResidenceEvents.shouldBlockResidentDoorOpening(level,courier,door),"Night-rain closure protection was not active before the scoped courier exception");
        // Start the real bounded transfer tick. A pathfinder cannot return a complete
        // path through a closed door, so this test exercises the courier's nearby
        // residential-door exception and then lets vanilla navigation replan.
        invoke("tickEmeraldTransfer",new Class[]{net.minecraft.server.level.ServerLevel.class,Villager.class},level,courier);
        check(level.getBlockState(door).getValue(DoorBlock.OPEN),"Courier's active route could not open the protected residential door");
        check(!level.getBlockState(h.absolutePos(unrelatedLocal)).getValue(DoorBlock.OPEN),"Courier exception opened a door outside the active route");
        check((Boolean)invoke("transferJobListsDoor",new Class[]{net.minecraft.nbt.CompoundTag.class,BlockPos.class},
                courier.getPersistentData().getCompoundOrEmpty(JOB),door),"Opened residential door was not tracked for post-passage closure");
        check(VillagerResidenceEvents.shouldBlockResidentDoorOpening(level,courier,door),"Scoped passage exception leaked beyond the setOpen call");
        var crossed=new boolean[1];
        h.succeedWhen(()->{
            var position=courier.blockPosition();
            crossed[0]|=position.getX()>=door.getX()+1&&position.getZ()==door.getZ();
            check(crossed[0],"Courier did not physically cross the residential doorway: "+courier.position());
            check(!courier.getPersistentData().contains(JOB),"Courier did not finish the bounded test route");
            check(!level.getBlockState(door).getValue(DoorBlock.OPEN),"Residential door did not close after the courier passed through");
            check(!level.getBlockState(h.absolutePos(unrelatedLocal)).getValue(DoorBlock.OPEN),"Door outside the route changed during passage");
        });
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=900,environment="residenciasaldeoes:batch/physical")
    public static void first_resident_physically_closes_loaded_wooden_doors_in_bounded_area(GameTestHelper h){
        floor(h);var level=h.getLevel();BlockPos homePos=new BlockPos(6,2,9);
        h.setBlock(homePos,ResidenciasDosAldeoes.ANCHOR.get());
        check((h.getBlockEntity(homePos, ResidentialAnchorBlockEntity.class)).setDimensions(5, 5),"Could not expand residence for two residents");
        Villager first=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(4,2,7));first.setAge(0);
        Villager second=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(5,2,10));second.setAge(0);second.setNoAi(true);
        ResidenceData data=ResidenceData.get(level);BlockPos absoluteHome=h.absolutePos(homePos);
        check("ok".equals(data.link(level,absoluteHome,first)),"First resident registration failed");
        check("ok".equals(data.link(level,absoluteHome,second)),"Second resident registration failed");

        BlockPos inside=new BlockPos(7,2,7),oneBeyond=new BlockPos(9,2,8),twoBeyond=new BlockPos(10,2,7),iron=new BlockPos(6,2,8);
        placeOpenDoor(h,inside,Blocks.OAK_DOOR);placeOpenDoor(h,oneBeyond,Blocks.SPRUCE_DOOR);
        placeOpenDoor(h,twoBeyond,Blocks.OAK_DOOR);placeOpenDoor(h,iron,Blocks.IRON_DOOR);
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 13_001L);
        long uniqueNight=100_000L+level.getGameTime();
        invoke("beginNightDoorClosure",new Class[]{net.minecraft.server.level.ServerLevel.class,long.class},level,uniqueNight);
        check(first.getPersistentData().contains("residenciasaldeoes_night_door_task"),"The first resident did not receive the task");
        check(!second.getPersistentData().contains("residenciasaldeoes_night_door_task"),"A later resident received the task");
        BlockPos doorApproach=(BlockPos)invoke("findApproach",new Class[]{net.minecraft.server.level.ServerLevel.class,BlockPos.class,Villager.class},level,h.absolutePos(inside),first);
        net.minecraft.world.level.pathfinder.Path doorPath=doorApproach==null?null:first.getNavigation().createPath(doorApproach,0);
        System.out.println("NIGHTDOOR-DIAG initial path="+(doorPath==null?"null":"nodes="+doorPath.getNodeCount()+" reach="+doorPath.canReach()+" target="+doorPath.getTarget())+" floor="+level.getBlockState(h.absolutePos(new BlockPos(4,1,6)))+" villager="+first.position());
        h.runAtTickTime(100,()->System.out.println("NIGHTDOOR-DIAG tick100 alive="+first.isAlive()+" sleep="+first.isSleeping()+" owner="+(data.owner(first.getUUID())!=null)+" pos="+first.position()+" below="+level.getBlockState(first.blockPosition().below())+" task="+first.getPersistentData().getCompoundOrEmpty("residenciasaldeoes_night_door_task")+" navDone="+first.getNavigation().isDone()));
        h.runAtTickTime(500,()->{
            check(!level.getBlockState(h.absolutePos(inside)).getValue(DoorBlock.OPEN),"In-bounds wooden door stayed open; villager="+first.position()+" navDone="+first.getNavigation().isDone()+" task="+first.getPersistentData().getCompoundOrEmpty("residenciasaldeoes_night_door_task"));
            check(!level.getBlockState(h.absolutePos(oneBeyond)).getValue(DoorBlock.OPEN),"One-block-out wooden door stayed open");
            check(level.getBlockState(h.absolutePos(twoBeyond)).getValue(DoorBlock.OPEN),"Door two blocks outside the boundary was changed");
            check(level.getBlockState(h.absolutePos(iron)).getValue(DoorBlock.OPEN),"Iron door was manipulated");
            check(!first.getPersistentData().contains("residenciasaldeoes_night_door_task"),"Completed door task remained stuck");
            h.succeed();
        });
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100,environment="residenciasaldeoes:batch/doors")
    public static void open_door_task_uses_awake_resident_before_waking_sleeping_leader(GameTestHelper h){
        floor(h);var level=h.getLevel();BlockPos homePos=new BlockPos(6,2,6);h.setBlock(homePos,ResidenciasDosAldeoes.ANCHOR.get());
        check((h.getBlockEntity(homePos, ResidentialAnchorBlockEntity.class)).setDimensions(7, 5),"Could not configure home for three residents");
        Villager leader=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(4,2,6));Villager awake=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(5,2,6));
        Villager nearestDoor=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(8,2,6));
        ResidenceData data=ResidenceData.get(level);BlockPos absoluteHome=h.absolutePos(homePos);
        check(data.link(level,absoluteHome,leader).equals("ok")&&data.link(level,absoluteHome,awake).equals("ok")
                &&data.link(level,absoluteHome,nearestDoor).equals("ok"),"Could not link residents");
        BlockPos bed=placeTestBed(h,new BlockPos(4,2,8));
        leader.startSleeping(bed);check(leader.isSleeping(),"Leader did not enter the fixture sleeping state");
        placeOpenDoor(h,new BlockPos(7,2,6),Blocks.OAK_DOOR);br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 13_001L);
        invoke("beginNightDoorClosure",new Class[]{net.minecraft.server.level.ServerLevel.class,long.class},level,200_000L+level.getGameTime());
        check(leader.isSleeping(),"Sleeping registration leader was woken despite another awake resident");
        check(!leader.getPersistentData().contains("residenciasaldeoes_night_door_task"),"Sleeping leader received the door route");
        check(awake.getPersistentData().contains("residenciasaldeoes_night_door_task"),"Awake resident closest to the first resident did not receive the door route");
        check(!nearestDoor.getPersistentData().contains("residenciasaldeoes_night_door_task"),"Door proximity incorrectly overrode the required resident priority");
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100,environment="residenciasaldeoes:batch/doors")
    public static void unlink_sleeping_resident_restores_standing_pose_and_cancels_route(GameTestHelper h){
        floor(h);var level=h.getLevel();BlockPos homePos=new BlockPos(6,2,6);h.setBlock(homePos,ResidenciasDosAldeoes.ANCHOR.get());
        Villager villager=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(5,2,6));ResidenceData data=ResidenceData.get(level);BlockPos absoluteHome=h.absolutePos(homePos);
        check(data.link(level,absoluteHome,villager).equals("ok"),"Could not link fixture resident");
        BlockPos bed=placeTestBed(h,new BlockPos(5,2,7));
        check(data.reserveBed(villager.getUUID(),level.dimension(),absoluteHome,bed),"Could not reserve fixture bed");
        villager.startSleeping(bed);check(villager.isSleeping(),"Resident did not enter the fixture sleeping state");
        villager.getPersistentData().putBoolean("residenciasaldeoes_home_return_active",true);
        villager.getPersistentData().put("residenciasaldeoes_night_door_task",new net.minecraft.nbt.CompoundTag());
        data.unlink(level,villager.getUUID());
        check(!villager.isSleeping(),"Unlinked resident remained in the sleeping pose");
        check(!villager.getPersistentData().contains("residenciasaldeoes_home_return_active")
                &&!villager.getPersistentData().contains("residenciasaldeoes_night_door_task"),"Residential navigation state survived unlink");
        check(data.owner(villager.getUUID())==null&&data.bedClaim(villager.getUUID())==null,"Unlink retained residential registration or bed claim");
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1000,environment="residenciasaldeoes:batch/doors")
    public static void night_door_task_wakes_leader_then_returns_to_same_bed(GameTestHelper h){
        var area=new br.com.kraftcity.test.IsolatedGameTestArea(h,new BlockPos(18432,0,17408));
        area.whenReady(h,()->{
            var level=h.getLevel();
            var home=h.absolutePos(new BlockPos(6,2,6)).offset(area.offset);
            var anchor=ResidenciasDosAldeoes.ANCHOR.get();
            // As in the other residence fixtures, keep unrelated vanilla goals
            // inside the room while testing the door and bed transitions.
            for(var pos:BlockPos.betweenClosed(home.offset(-2,0,-2),home.offset(2,0,2))){
                if(!pos.equals(home))level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
                if(Math.abs(pos.getX()-home.getX())!=2&&Math.abs(pos.getZ()-home.getZ())!=2)continue;
                level.setBlockAndUpdate(pos.above(),Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(pos.above(2),Blocks.STONE.defaultBlockState());
            }
            var bed=home.offset(-1,1,-1);
            var bedHead=br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.WHITE).defaultBlockState()
                    .setValue(net.minecraft.world.level.block.BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.HEAD)
                    .setValue(net.minecraft.world.level.block.BedBlock.FACING,Direction.NORTH);
            level.setBlockAndUpdate(bed.south(),bedHead.setValue(net.minecraft.world.level.block.BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.FOOT));
            level.setBlockAndUpdate(bed,bedHead);
            var door=home.offset(1,1,0);
            var open=Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.OPEN,true);
            level.setBlock(door,open,net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
            level.setBlock(door.above(),open.setValue(DoorBlock.HALF,DoubleBlockHalf.UPPER),net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
            check(level.getBlockState(door).is(Blocks.OAK_DOOR)&&level.getBlockState(door).getValue(DoorBlock.OPEN),
                    "The isolated fixture must begin with an open wooden door");

            level.setBlockAndUpdate(home,anchor.defaultBlockState());
            check(((ResidentialAnchorBlockEntity)level.getBlockEntity(home)).setDimensions(5,5),"Could not expand sleeping residence");
            var leader=br.com.kraftcity.test.IsolatedGameTestArea.spawnVillager(h,new BlockPos(5,3,7),area.offset);
            var data=ResidenceData.get(level);
            check(data.link(level,home,leader).equals("ok")&&level.getEntity(leader.getUUID())==leader,"Could not link sleeping leader");
            var residentHome=data.owner(leader.getUUID());
            check((Boolean)invoke("bedInsideHome",new Class[]{net.minecraft.server.level.ServerLevel.class,BlockPos.class,ResidenceData.Home.class},level,bed,residentHome),
                    "Fixture bed is outside the registered residential volume: "+bed);
            check(data.reserveBed(leader.getUUID(),level.dimension(),home,bed),"Could not reserve leader's current bed");
            leader.startSleeping(bed);
            br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 13_001L);
            invoke("beginNightDoorClosure",new Class[]{net.minecraft.server.level.ServerLevel.class,long.class},level,300_000L+level.getGameTime());
            check(!leader.isSleeping(),"Sleeping leader was not woken when no other resident was available");
            check(leader.getPersistentData().contains("residenciasaldeoes_night_door_task"),"Woken leader did not receive the bounded door task");
            check(data.bedClaim(leader.getUUID())!=null&&data.bedClaim(leader.getUUID()).bed().equals(bed),
                    "The original bed claim was not preserved while waking the leader");
            h.onEachTick(()->check(leader.getY()>=bed.getY()-.05,
                    "The door round trip left the residential floor at "+leader.position()
                    +" while targeting "+leader.getNavigation().getTargetPos()+" with "+leader.getPersistentData()));
            h.startSequence().thenWaitUntil(()->{
                check(!level.getBlockState(door).getValue(DoorBlock.OPEN),"Resident did not physically close the nighttime door");
                check(leader.isSleeping()&&leader.getSleepingPos().filter(bed::equals).isPresent(),
                        "Resident did not return to its original bed after closing the door: "+leader.position()
                        +" bed="+bed+" anchor="+home+" claim="+data.bedClaim(leader.getUUID())
                        +" target="+leader.getNavigation().getTargetPos()+" ground="+leader.onGround()
                        +" state="+leader.getPersistentData()+" day="+level.getDayTime());
            }).thenExecute(area::release).thenSucceed();
        });
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=900,environment="residenciasaldeoes:batch/doors-bedless")
    public static void night_door_task_resumes_inside_wandering_without_bed(GameTestHelper h){
        exerciseBedlessDoorResume(h,false);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=900,environment="residenciasaldeoes:batch/doors-exterior-bed-search")
    public static void bedless_resident_ignores_exterior_bed_search_after_closing_door(GameTestHelper h){
        exerciseBedlessDoorResume(h,true);
    }

    private static void exerciseBedlessDoorResume(GameTestHelper h,boolean exteriorSearch){
        var area=new br.com.kraftcity.test.IsolatedGameTestArea(h,new BlockPos(18944,0,17408));
        area.whenReady(h,()->{
            var level=h.getLevel();
            var home=h.absolutePos(new BlockPos(6,2,6)).offset(area.offset);
            for(var pos:BlockPos.betweenClosed(home.offset(-2,0,-2),home.offset(2,0,2))){
                if(!pos.equals(home))level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
                boolean wall=Math.abs(pos.getX()-home.getX())==2||Math.abs(pos.getZ()-home.getZ())==2;
                var block=wall?Blocks.STONE:Blocks.AIR;
                level.setBlockAndUpdate(pos.above(),block.defaultBlockState());
                level.setBlockAndUpdate(pos.above(2),block.defaultBlockState());
            }
            level.setBlockAndUpdate(home,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
            check(((ResidentialAnchorBlockEntity)level.getBlockEntity(home)).setDimensions(5,5),"Could not configure bedless residence");
            var door=home.offset(1,1,0);
            var open=Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.OPEN,true);
            level.setBlock(door,open,net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
            level.setBlock(door.above(),open.setValue(DoorBlock.HALF,DoubleBlockHalf.UPPER),net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
            var resident=br.com.kraftcity.test.IsolatedGameTestArea.spawnVillager(h,new BlockPos(5,3,7),area.offset);
            var data=ResidenceData.get(level);
            check(!resident.isSleeping()&&data.link(level,home,resident).equals("ok"),"Could not link bedless door resident");
            br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 13_001L);
            invoke("beginNightDoorClosure",new Class[]{net.minecraft.server.level.ServerLevel.class,long.class},level,350_000L+level.getGameTime());
            var closedAt=new net.minecraft.world.phys.Vec3[1];
            if(exteriorSearch){
                var exterior=home.north(12).below(4);
                h.onEachTick(()->{
                    if(closedAt[0]==null)return;
                    var stroll=resident.getPersistentData().getCompoundOrEmpty("residenciasaldeoes_night_wander");
                    if(stroll.getIntOr("phase",1)==0)return;
                    // Model vanilla's repeated search for a bed beyond the residence.
                    resident.getBrain().setMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET,
                            new net.minecraft.world.entity.ai.memory.WalkTarget(exterior,.5F,1));
                });
            }
            h.startSequence().thenWaitUntil(()->{
                check(!level.getBlockState(door).getValue(DoorBlock.OPEN),"Resident did not close the door");
                check(!resident.getPersistentData().contains("residenciasaldeoes_night_door_task"),"Door route remained active after closing");
                closedAt[0]=resident.position();
            }).thenWaitUntil(()->{
                // Vanilla can consume WALK_TARGET before the test observes it.
                // The resident's active stroll records the destination it walked toward.
                var stroll=resident.getPersistentData().getCompoundOrEmpty("residenciasaldeoes_night_wander");
                check(stroll.contains("target")&&stroll.getIntOr("phase", 0)==0,
                        "Bedless resident did not receive an interior stroll after the route ended: "
                            +resident.position()+" closedAt="+closedAt[0]+" wander="+stroll
                            +" clock="+level.getDayTime()+" target="+resident.getNavigation().getTargetPos());
                check((Boolean)invoke("insideResidence",new Class[]{BlockPos.class,ResidenceData.Home.class},
                        BlockPos.of(stroll.getLongOr("target", 0L)),data.owner(resident.getUUID())),"Post-door stroll target escaped the residential bounds");
            }).thenWaitUntil(()->{
                check(data.owner(resident.getUUID()).contains(resident.blockPosition())
                        &&resident.position().distanceToSqr(closedAt[0])>.16,"Bedless resident did not physically stroll inside");
                check(!level.getBlockState(door).getValue(DoorBlock.OPEN),"Post-door stroll reopened the door");
            }).thenExecute(()->{
                resident.discard();
                area.release();
            }).thenSucceed();
        });
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=950,environment="residenciasaldeoes:batch/doors")
    public static void bedless_night_stroll_does_not_reopen_completed_door(GameTestHelper h){
        floor(h);var level=h.getLevel();BlockPos home=new BlockPos(6,2,6);h.setBlock(home,ResidenciasDosAldeoes.ANCHOR.get());
        check((h.getBlockEntity(home, ResidentialAnchorBlockEntity.class)).setDimensions(5, 5),"Could not configure bedless residence");
        for(int x=4;x<=8;x++)for(int z=4;z<=8;z++)if(x!=6||z!=6)h.setBlock(new BlockPos(x,2,z),Blocks.STONE);
        Villager resident=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(5,3,6));ResidenceData data=ResidenceData.get(level);
        check(data.link(level,h.absolutePos(home),resident).equals("ok"),"Could not link bedless resident");
        BlockPos doorLocal=new BlockPos(7,3,6);placeOpenDoor(h,doorLocal,Blocks.OAK_DOOR);br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 13_001L);
        invoke("beginNightDoorClosure",new Class[]{net.minecraft.server.level.ServerLevel.class,long.class},level,450_000L+level.getGameTime());
        // NIGHT_WANDER deliberately yields to vanilla goals and is not a stable
        // invariant at an arbitrary tick. Observe the resumed bounded state, and
        // enforce the actual door/no-restart contract on every following tick.
        boolean[] completed={false},resumed={false};
        h.onEachTick(()->{
            boolean open=level.getBlockState(h.absolutePos(doorLocal)).getValue(DoorBlock.OPEN);
            boolean active=resident.getPersistentData().contains("residenciasaldeoes_night_door_task");
            if(!open&&!active)completed[0]=true;
            if(completed[0]){
                check(!open,"Bedless nighttime strolling reopened the completed door at tick "+h.getTick());
                check(!active,"Completed door task restarted at tick "+h.getTick());
                if(resident.getPersistentData().contains("residenciasaldeoes_night_wander")
                        &&(Boolean)invoke("insideResidence",new Class[]{BlockPos.class,ResidenceData.Home.class},
                            resident.blockPosition(),data.owner(resident.getUUID()))){
                    resumed[0]=true;
                }
            }
        });
        h.runAtTickTime(850,()->{
            check(!level.getBlockState(h.absolutePos(doorLocal)).getValue(DoorBlock.OPEN),
                    "Bedless nighttime strolling reopened the door after the close task completed");
            check(!resident.getPersistentData().contains("residenciasaldeoes_night_door_task"),
                    "Completed door task was started again without a new open-door event");
            check(completed[0]&&resumed[0],"Bedless resident never resumed bounded wandering after closing the door");
            System.out.println("BEDLESS_DOOR_STAYS_CLOSED_PASSED observed_through_tick=850 bounded_wander_resumed=true");
            h.succeed();
        });
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100,environment="residenciasaldeoes:batch/rain-night-door")
    public static void night_door_closure_runs_during_storms(GameTestHelper h){
        floor(h);var level=h.getLevel();BlockPos homePos=new BlockPos(6,2,6);h.setBlock(homePos,ResidenciasDosAldeoes.ANCHOR.get());
        Villager resident=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(4,2,6));ResidenceData data=ResidenceData.get(level);
        check(data.link(level,h.absolutePos(homePos),resident).equals("ok"),"Could not link rain resident");
        placeOpenDoor(h,new BlockPos(7,2,6),Blocks.OAK_DOOR);br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 13_001L);level.setWeatherParameters(0,12_000, true, true);
        invoke("beginNightDoorClosure",new Class[]{net.minecraft.server.level.ServerLevel.class,long.class},level,400_000L+level.getGameTime());
        check(resident.getPersistentData().contains("residenciasaldeoes_night_door_task"),"Storm-time nighttime door was not assigned to an awake resident");
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=150,environment="residenciasaldeoes:batch/rain-sleep")
    public static void night_rain_without_open_doors_keeps_bed_residents_asleep(GameTestHelper h){
        floor(h);var level=h.getLevel();BlockPos homePos=new BlockPos(6,2,6);h.setBlock(homePos,ResidenciasDosAldeoes.ANCHOR.get());
        check((h.getBlockEntity(homePos, ResidentialAnchorBlockEntity.class)).setDimensions(5, 5),"Could not expand rainy sleep residence");
        for(int x=4;x<=8;x++)for(int z=4;z<=8;z++)if(x!=6||z!=6)h.setBlock(new BlockPos(x,2,z),Blocks.STONE);
        Villager resident=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(5,3,7));ResidenceData data=ResidenceData.get(level);
        BlockPos home=h.absolutePos(homePos),bedLocal=new BlockPos(5,3,5),bed=h.absolutePos(bedLocal);
        check(data.link(level,home,resident).equals("ok"),"Could not link resident with bed");
        var bedHead=br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.WHITE).defaultBlockState()
                .setValue(BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.HEAD)
                .setValue(BedBlock.FACING,Direction.NORTH);
        h.setBlock(bedLocal.relative(Direction.SOUTH),bedHead.setValue(BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.FOOT));
        h.setBlock(bedLocal,bedHead);
        check(data.reserveBed(resident.getUUID(),level.dimension(),home,bed),"Could not reserve the resident's bed");
        check(level.getPoiManager().take(type->type.is(net.minecraft.world.entity.ai.village.poi.PoiTypes.HOME),
            (type,pos)->pos.equals(bed),bed,1).isPresent(),"Missing HOME POI for the reserved bed "+bed);
        resident.getBrain().setMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.HOME,
            net.minecraft.core.GlobalPos.of(level.dimension(),bed));
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 13_001L);
        // The fixture starts with an existing sleeper. Match the vanilla brain's
        // REST state before applying the rain transition.
        resident.getBrain().setActiveActivityIfPossible(net.minecraft.world.entity.schedule.Activity.REST);
        resident.startSleeping(bed);
        check(resident.isSleeping(),"Resident did not enter sleep before the rain transition");
        level.setWeatherParameters(0,12_000,true,false);level.setRainLevel(1.0F);
        check(level.isRaining(),"Rain fixture did not activate");
        h.runAtTickTime(100,()->{
            check(resident.isSleeping(),"Rain alone woke a resident who had a bed and no door task");
            check(data.ownsBed(level.dimension(),bed,resident.getUUID()),"Night rain discarded the bed reservation");
            check(!resident.getPersistentData().contains("residenciasaldeoes_night_door_task"),"Resident received a door task although no door was open");
            h.succeed();
        });
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1000,environment="residenciasaldeoes:batch/rain-sleep")
    public static void night_rain_wakes_only_one_resident_to_close_a_door_and_return_to_bed(GameTestHelper h){
        floor(h);var level=h.getLevel();BlockPos homePos=new BlockPos(6,2,6);h.setBlock(homePos,ResidenciasDosAldeoes.ANCHOR.get());
        check((h.getBlockEntity(homePos, ResidentialAnchorBlockEntity.class)).setDimensions(5, 5),"Could not expand rainy sleep residence");
        for(int x=4;x<=8;x++)for(int z=4;z<=8;z++)if(x!=6||z!=6)h.setBlock(new BlockPos(x,2,z),Blocks.STONE);
        Villager leader=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(5,3,7));Villager second=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(8,3,7));
        ResidenceData data=ResidenceData.get(level);BlockPos home=h.absolutePos(homePos);
        check(data.link(level,home,leader).equals("ok")&&data.link(level,home,second).equals("ok"),"Could not link sleeping residents");
        // Keep the second bed's foot clear of the doorway; the previous fixture
        // placed the open door on that half and made its sleeping state ambiguous.
        BlockPos firstBedLocal=new BlockPos(5,3,5),secondBedLocal=new BlockPos(7,3,7);
        for(BlockPos bedLocal:List.of(firstBedLocal,secondBedLocal)){
            var head=br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.WHITE).defaultBlockState().setValue(BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.HEAD).setValue(BedBlock.FACING,Direction.NORTH);
            h.setBlock(bedLocal.relative(Direction.SOUTH),head.setValue(BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.FOOT));h.setBlock(bedLocal,head);
        }
        BlockPos firstBed=h.absolutePos(firstBedLocal),secondBed=h.absolutePos(secondBedLocal);
        check(data.reserveBed(leader.getUUID(),level.dimension(),home,firstBed)&&data.reserveBed(second.getUUID(),level.dimension(),home,secondBed),"Could not reserve both beds");
        // Model existing sleepers with both the residential and the vanilla HOME reservation.
        for(var entry:Map.of(leader,firstBed,second,secondBed).entrySet()){
            var bed=entry.getValue();
            check(level.getPoiManager().take(type->type.is(net.minecraft.world.entity.ai.village.poi.PoiTypes.HOME),
                (type,pos)->pos.equals(bed),bed,1).isPresent(),"Missing HOME POI for the reserved bed "+bed);
            entry.getKey().getBrain().setMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.HOME,
                net.minecraft.core.GlobalPos.of(level.dimension(),bed));
        }
        leader.startSleeping(firstBed);second.startSleeping(secondBed);check(leader.isSleeping()&&second.isSleeping(),"Residents did not begin asleep");
        BlockPos doorLocal=new BlockPos(7,3,6);placeOpenDoor(h,doorLocal,Blocks.OAK_DOOR);br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 13_001L);level.setWeatherParameters(0,12_000,true,false);level.setRainLevel(1.0F);
        invoke("beginNightDoorClosure",new Class[]{net.minecraft.server.level.ServerLevel.class,long.class},level,500_000L+level.getGameTime());
        check(leader.getPersistentData().contains("residenciasaldeoes_night_door_task"),"A resident was not assigned to close the open door");
        check(!leader.isSleeping(),"The selected resident did not wake to perform the door task");
        check(second.isSleeping(),"A second resident was woken unnecessarily");
        check(data.ownsBed(level.dimension(),firstBed,leader.getUUID())&&data.ownsBed(level.dimension(),secondBed,second.getUUID()),"Waking discarded a bed reservation");
        h.succeedWhen(()->{
            check(!level.getBlockState(h.absolutePos(doorLocal)).getValue(DoorBlock.OPEN),"Resident did not physically close the rainy-night door");
            ResidenceData.BedClaim leaderClaim=data.bedClaim(leader.getUUID()),secondClaim=data.bedClaim(second.getUUID());
            check(leader.isSleeping()&&leaderClaim!=null&&leaderClaim.bed().equals(firstBed)
                    &&level.getBlockState(firstBed).getValue(BedBlock.OCCUPIED),"Selected resident did not return to its original reserved bed");
            check(second.isSleeping()&&secondClaim!=null&&secondClaim.bed().equals(secondBed)
                    &&level.getBlockState(secondBed).getValue(BedBlock.OCCUPIED),"Other resident stopped sleeping during the task");
        });
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=700,environment="residenciasaldeoes:batch/rain-doors")
    public static void daytime_rain_physically_closes_only_exposed_residential_doors(GameTestHelper h){
        h.setBiome(net.minecraft.world.level.biome.Biomes.PLAINS);
        floor(h);var level=h.getLevel();br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1_000L);level.setWeatherParameters(0,12_000,true,true);level.setRainLevel(1.0F);
        BlockPos wetHome=new BlockPos(4,2,6),shelteredHome=new BlockPos(12,2,6);
        h.setBlock(wetHome,ResidenciasDosAldeoes.ANCHOR.get());h.setBlock(shelteredHome,ResidenciasDosAldeoes.ANCHOR.get());
        check((h.getBlockEntity(wetHome, ResidentialAnchorBlockEntity.class)).setDimensions(5, 5),"Could not expand exposed rain residence");
        // A roof over the second anchor means dimension-wide rain is not local there.
        for(int x=10;x<=14;x++)for(int z=4;z<=8;z++)h.setBlock(new BlockPos(x,5,z),Blocks.STONE);
        Villager wetResident=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(3,2,6));
        Villager secondWetResident=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(3,2,7));
        Villager shelteredResident=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(11,2,6));
        var data=ResidenceData.get(level);
        check("ok".equals(data.link(level,h.absolutePos(wetHome),wetResident)),"Could not link exposed rain resident");
        check("ok".equals(data.link(level,h.absolutePos(wetHome),secondWetResident)),"Could not link second exposed rain resident");
        check("ok".equals(data.link(level,h.absolutePos(shelteredHome),shelteredResident)),"Could not link sheltered resident");
        // Keep vanilla villager navigation from independently crossing and closing this door;
        // this assertion isolates whether the residence weather route touched the sheltered home.
        shelteredResident.setNoAi(true);
        BlockPos wetDoor=new BlockPos(5,2,6),shelteredDoor=new BlockPos(13,2,6);
        net.minecraft.world.phys.Vec3 initialPosition=wetResident.position();
        placeOpenDoor(h,wetDoor,Blocks.OAK_DOOR);placeOpenDoor(h,shelteredDoor,Blocks.OAK_DOOR);
        BlockPos absoluteWetHome=h.absolutePos(wetHome),absoluteShelteredHome=h.absolutePos(shelteredHome);
        check(level.isRainingAt(absoluteWetHome.above()),"Rain fixture is not wet at the exposed residence: " + weatherState(level,absoluteWetHome.above()));
        check(!level.isRainingAt(absoluteShelteredHome.above()),"Roof did not shelter the second residence from local rain");
        invoke("beginWeatherDoorClosure",new Class[]{net.minecraft.server.level.ServerLevel.class,ResidenceData.Home.class},
                level,data.home(level,absoluteWetHome));
        check(level.getBlockState(h.absolutePos(wetDoor)).getValue(DoorBlock.OPEN),
                "The controller closed the door remotely instead of assigning a physical route");
        check(wetResident.getPersistentData().contains("residenciasaldeoes_night_door_task"),
                "Daytime rain did not assign a resident to walk to the open door");
        check(!secondWetResident.getPersistentData().contains("residenciasaldeoes_night_door_task"),
                "Two residents were assigned the same residential door");
        check(wetResident.position().equals(initialPosition),"The resident was moved instantly when the door task was assigned");
        check(!shelteredResident.getPersistentData().contains("residenciasaldeoes_night_door_task"),
                "Dimension-wide rain incorrectly assigned a route to the sheltered residence");
        h.succeedWhen(()->{
            check(!level.getBlockState(h.absolutePos(wetDoor)).getValue(DoorBlock.OPEN),
                    "Resident failed to physically close its door during daytime rain");
            check(!wetResident.position().equals(initialPosition),"Resident closed the door without walking to it");
            check(wetResident.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(h.absolutePos(wetDoor)))<=2.25D,
                    "Door was closed before the assigned resident reached it");
            check(level.getBlockState(h.absolutePos(shelteredDoor)).getValue(DoorBlock.OPEN),
                    "Sheltered residence door was modified");
        });
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100,environment="residenciasaldeoes:batch/rain-transition-a")
    public static void daytime_door_task_stops_after_local_rain_ends(GameTestHelper h){
        h.setBiome(net.minecraft.world.level.biome.Biomes.PLAINS);
        floor(h);var level=h.getLevel();br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1_000L);level.setWeatherParameters(0,12_000,true,true);level.setRainLevel(1.0F);
        BlockPos homePos=new BlockPos(6,2,6);h.setBlock(homePos,ResidenciasDosAldeoes.ANCHOR.get());
        Villager resident=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(4,2,6));
        var data=ResidenceData.get(level);BlockPos home=h.absolutePos(homePos);
        check("ok".equals(data.link(level,home,resident)),"Could not link rain-transition resident");
        placeOpenDoor(h,new BlockPos(7,2,6),Blocks.OAK_DOOR);
        invoke("beginWeatherDoorClosure",new Class[]{net.minecraft.server.level.ServerLevel.class,ResidenceData.Home.class},
                level,data.home(level,home));
        BlockPos door=h.absolutePos(new BlockPos(7,2,6));
        check(level.getBlockState(door).getValue(DoorBlock.OPEN),"Rain closed the door remotely before the resident arrived");
        check(resident.getPersistentData().contains("residenciasaldeoes_night_door_task"),"Rain did not assign a physical close task");
        h.runAtTickTime(1,()->{
            level.setWeatherParameters(0,0,false,false);level.setRainLevel(0.0F);
            invoke("beginDaytimeDoorOpening",new Class[]{net.minecraft.server.level.ServerLevel.class,ResidenceData.Home.class},
                    level,data.owner(resident.getUUID()));
        });
        h.succeedWhen(()->{
            check(!resident.getPersistentData().contains("residenciasaldeoes_night_door_task"),
                    "A physical close task continued after daytime rain ended");
            check(level.getBlockState(door).getValue(DoorBlock.OPEN),"The door was closed after the rain task was cancelled");
        });
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100,environment="residenciasaldeoes:batch/rain-doors")
    public static void residential_rain_is_detected_at_exposed_perimeter_under_roofed_anchor(GameTestHelper h){
        h.setBiome(net.minecraft.world.level.biome.Biomes.PLAINS);
        floor(h);var level=h.getLevel();br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1_000L);level.setWeatherParameters(0,12_000,true,true);level.setRainLevel(1.0F);
        BlockPos homeLocal=new BlockPos(6,2,6);h.setBlock(homeLocal,ResidenciasDosAldeoes.ANCHOR.get());
        h.setBlock(homeLocal.above(),Blocks.STONE);
        BlockPos home=h.absolutePos(homeLocal);BlockPos exposedPerimeter=home.east(2).above();
        check(!level.isRainingAt(home.above()),"Roof did not shield the anchor sample");
        check(level.isRainingAt(exposedPerimeter),"Rain fixture is not effective at the exposed residential perimeter: " + weatherState(level,exposedPerimeter));
        check((Boolean)invoke("isRainingAtResidentialArea",new Class[]{net.minecraft.server.level.ServerLevel.class,ResidenceData.Home.class},
                level,ResidenceData.get(level).home(level,home)),"Residential weather detection ignored rain around a roofed anchor");
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=900,environment="residenciasaldeoes:batch/rain-doors")
    public static void residential_door_reopened_during_rain_is_closed_again(GameTestHelper h){
        h.setBiome(net.minecraft.world.level.biome.Biomes.PLAINS);
        floor(h);var level=h.getLevel();br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1_000L);level.setWeatherParameters(0,12_000,true,true);level.setRainLevel(1.0F);
        BlockPos homePos=new BlockPos(6,2,6);h.setBlock(homePos,ResidenciasDosAldeoes.ANCHOR.get());
        Villager resident=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(4,2,6));var data=ResidenceData.get(level);
        check("ok".equals(data.link(level,h.absolutePos(homePos),resident)),"Could not link rain-door resident");
        BlockPos localDoor=new BlockPos(7,2,6);placeOpenDoor(h,localDoor,Blocks.OAK_DOOR);
        invoke("beginWeatherDoorClosure",new Class[]{net.minecraft.server.level.ServerLevel.class,ResidenceData.Home.class},level,data.owner(resident.getUUID()));
        h.runAtTickTime(250,()->{
            BlockPos door=h.absolutePos(localDoor);var state=level.getBlockState(door);
            check(!state.getValue(DoorBlock.OPEN),"Initial rain route did not physically close the test door before reopening it");
            // Exercise the real transition edge: a resident can already be walking
            // home after the first route, but that must not exclude it from closing
            // a door that reopens while local rain still requires closure.
            resident.getPersistentData().putBoolean("residenciasaldeoes_home_return_active",true);
            DoorBlock doorBlock=(DoorBlock)state.getBlock();
            for(int attempt=0;attempt<4;attempt++)doorBlock.setOpen(resident,level,state,door,true);
            check(!level.getBlockState(door).getValue(DoorBlock.OPEN),
                    "Resident AI reopened a controlled residential door during rain");
            Villager ordinary=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(10,2,6));
            ordinary.setNoAi(true);
            doorBlock.setOpen(ordinary,level,level.getBlockState(door),door,true);
            check(level.getBlockState(door).getValue(DoorBlock.OPEN),
                    "Rain protection incorrectly blocked an unregistered villager");
        });
        h.runAtTickTime(800,()->{
            check(!level.getBlockState(h.absolutePos(localDoor)).getValue(DoorBlock.OPEN),
                    "An open door found during rain was not physically closed by a resident");
            h.succeed();
        });
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=700,environment="residenciasaldeoes:batch/rain-transition-b")
    public static void daytime_residential_doors_reopen_after_rain_ends(GameTestHelper h){
        h.setBiome(net.minecraft.world.level.biome.Biomes.PLAINS);
        floor(h);var level=h.getLevel();br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1_000L);level.setWeatherParameters(0,12_000,true,true);level.setRainLevel(1.0F);
        BlockPos homePos=new BlockPos(6,2,6);h.setBlock(homePos,ResidenciasDosAldeoes.ANCHOR.get());
        Villager resident=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(4,2,6));var data=ResidenceData.get(level);
        check("ok".equals(data.link(level,h.absolutePos(homePos),resident)),"Could not link dry-transition resident");
        BlockPos localDoor=new BlockPos(7,2,6);placeOpenDoor(h,localDoor,Blocks.OAK_DOOR);
        ResidenceData.Home home=data.owner(resident.getUUID());
        check((Boolean)invoke("isRainingAtResidentialArea",new Class[]{net.minecraft.server.level.ServerLevel.class,ResidenceData.Home.class},
                level,home),"Rain did not reach the residence before the closure transition");
        invoke("beginWeatherDoorClosure",new Class[]{net.minecraft.server.level.ServerLevel.class,ResidenceData.Home.class},level,home);
        check(level.getBlockState(h.absolutePos(localDoor)).getValue(DoorBlock.OPEN),
                "Rain closed the door remotely instead of assigning a resident route");
        check(resident.getPersistentData().contains("residenciasaldeoes_night_door_task"),
                "Resident was not assigned the rain door route");
        h.runAtTickTime(20,()->{
            check(!level.getBlockState(h.absolutePos(localDoor)).getValue(DoorBlock.OPEN),
                    "Resident did not physically close the door before the dry transition");
            level.setWeatherParameters(0,0,false,false);level.setRainLevel(0.0F);
            check(!level.isRaining(),"Weather fixture still reports global rain after clearing the storm");
            check(!(Boolean)invoke("isRainingAtResidentialArea",new Class[]{net.minecraft.server.level.ServerLevel.class,ResidenceData.Home.class},
                    level,home),"Residence still reports effective rain after the storm was cleared");
            check(!(Boolean)invoke("shouldCloseResidentialDoors",new Class[]{net.minecraft.server.level.ServerLevel.class,ResidenceData.Home.class},
                    level,home),"Dry daytime was still considered a closed-door period");
            invoke("beginDaytimeDoorOpening",new Class[]{net.minecraft.server.level.ServerLevel.class,ResidenceData.Home.class},level,home);
            check(level.getBlockState(h.absolutePos(localDoor)).getValue(DoorBlock.OPEN),
                    "Dry-day opening transition did not update the door immediately");
        });
        h.succeedWhen(()->check(level.getBlockState(h.absolutePos(localDoor)).getValue(DoorBlock.OPEN),
                "A door controlled during daytime rain did not reopen in dry daytime"));
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100,environment="residenciasaldeoes:batch/spawns")
    public static void linked_residents_do_not_count_for_natural_golem_or_cat_population(GameTestHelper h){
        floor(h);BlockPos homePos=new BlockPos(6,2,6);h.setBlock(homePos,ResidenciasDosAldeoes.ANCHOR.get());
        Villager resident=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(5,2,6));
        Villager vanilla=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(7,2,6));
        var level=h.getLevel();var data=ResidenceData.get(level);
        check("ok".equals(data.link(level,h.absolutePos(homePos),resident)),"Could not link spawn-exclusion resident");
        var eligible=ResidentSpawnRules.withoutResidents(level,Villager.class,java.util.List.of(resident,vanilla));
        check(eligible.size()==1&&eligible.get(0)==vanilla,"Resident remained in the vanilla golem population");
        check(!ResidentSpawnRules.hasEnoughNonResidentHomesForVillageCats(4),"Four common occupied beds passed the vanilla cat threshold");
        check(!ResidentSpawnRules.hasEnoughNonResidentHomesForVillageCats(0),"Resident-only occupied beds passed the vanilla cat threshold");
        check(ResidentSpawnRules.hasEnoughNonResidentHomesForVillageCats(5),"Five common occupied beds no longer meet the vanilla cat threshold");
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=2600,environment="residenciasaldeoes:batch/residential_physical_transfer")
    public static void physical_transport_after_payment(GameTestHelper h){
        br.com.kraftcity.test.ForgeFixtures.setDayTime(h.getLevel(), 1000);
        h.getLevel().setWeatherParameters(10000,0,false,false);
        // Let the level handle the clock transition before this residence exists.
        h.runAfterDelay(6,()->exercisePhysicalTransportAfterPayment(h));
    }

    private static void exercisePhysicalTransportAfterPayment(GameTestHelper h){
        floor(h);
        // Keep the two interaction radii disjoint: with the old four-block
        // spacing a courier could already reach both approaches between ticks,
        // completing a valid trip without leaving a navigation path to sample.
        BlockPos homePos=new BlockPos(6,2,6),chestPos=new BlockPos(13,2,6);
        h.setBlock(homePos,ResidenciasDosAldeoes.ANCHOR.get());h.setBlock(chestPos,ResidenciasDosAldeoes.EMERALD_CHEST.get());
        ResidentialAnchorBlockEntity anchor=h.getBlockEntity(homePos, ResidentialAnchorBlockEntity.class);anchor.setDimensions(11, 11);
        EmeraldChestBlockEntity chest=h.getBlockEntity(chestPos, EmeraldChestBlockEntity.class);
        ResidenceChestBinding.bind(anchor,chest);
        Villager first=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(3,2,6));first.setAge(0);
        ResidenceData data=ResidenceData.get(h.getLevel());
        check(data.link(h.getLevel(),h.absolutePos(homePos),first).equals("ok"),"Link failed");
        Villager second=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(2,2,6));second.setAge(0);second.setNoAi(true);
        check(data.link(h.getLevel(),h.absolutePos(homePos),second).equals("ok"),"Second link failed");
        var home=data.home(h.getLevel(),h.absolutePos(homePos));
        long id=data.nextProductionDawnEventId();
        // Use the real production processor and its existing amount calculation/scheduling.
        data.queueProductionDawn(home,h.getLevel().getServer().overworld().getGameTime(),id);
        invoke("processLoadedProduction",new Class[]{net.minecraft.server.level.ServerLevel.class,long.class},h.getLevel(),h.getLevel().getServer().overworld().getGameTime());
        int producedPayment=anchor.getItem(0).getCount();check(producedPayment>0,"No payment");
        anchor.setOutputItem(9,new ItemStack(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get(),17));
        int produced=producedPayment+17;
        double startX=first.getX();
        double originalSpeed=first.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).getBaseValue();
        boolean[] walked={false,false};int[] lastStage={-1},trips={0};
        h.runAfterDelay(290,()->check(deliveredFragments(chest)==0&&!first.getPersistentData().contains(JOB),"Collection started before 300 ticks"));
        h.succeedWhen(()->{
            if(first.getPersistentData().contains(JOB)){
                int stage=first.getPersistentData().getCompoundOrEmpty(JOB).getIntOr("stage", 0);
                if(first.getNavigation().getPath()!=null&&(stage==0||stage==1)){check(Math.abs(navigationSpeed(first)-.5D)<.0001D,"Courier is running");walked[stage]=true;}
                if(stage==1&&lastStage[0]!=1){trips[0]++;int carried=0;var cargo=first.getPersistentData().getCompoundOrEmpty(JOB).getListOrEmpty("cargo");for(int i=0;i<cargo.size();i++)carried+=br.com.kraftcity.persistence.ItemStackNbt.read(cargo.getCompoundOrEmpty(i)).getCount();check(carried>0&&carried<=15,"Courier exceeded trip capacity");}
                lastStage[0]=stage;
            }
            check(deliveredFragments(chest)>0,"Waiting for physical deposit; resident="+first.blockPosition()+" job="+first.getPersistentData().getCompoundOrEmpty(JOB));
            check(deliveredFragments(chest)==produced,"Lost or duplicated fragments: stored="+chest.getItem(0).getCount()+" expected="+produced+" anchor="+anchor.getItem(0).getCount()+" pending="+anchor.getPendingFragments()+" resident="+first.blockPosition()+" job="+first.getPersistentData().getCompoundOrEmpty(JOB));
            check(Math.abs(first.getX()-startX)>2,"Villager did not walk");
            check(!second.getPersistentData().contains(JOB),"Second resident was assigned conflicting transport");
            check(anchor.isEmpty(),"Anchor not collected");
            check(walked[0]&&walked[1]&&trips[0]>=2,"Walking speed or multiple capped trips were not observed: walked="+java.util.Arrays.toString(walked)+" trips="+trips[0]);
            check(first.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).getBaseValue()==originalSpeed,"Normal movement attribute changed");
            System.out.println("PHYSICAL_TRANSPORT_OBSERVED_PASSED walked="+java.util.Arrays.toString(walked)+" trips="+trips[0]+" fragments="+produced);
        });
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=300,environment="residenciasaldeoes:batch/full")
    public static void full_chest_multiple_trips_and_recovery(GameTestHelper h){
        BlockPos hp=new BlockPos(6,2,6),cp=new BlockPos(10,2,6);
        h.setBlock(hp,ResidenciasDosAldeoes.ANCHOR.get());h.setBlock(cp,ResidenciasDosAldeoes.EMERALD_CHEST.get());
        ResidentialAnchorBlockEntity anchor=h.getBlockEntity(hp, ResidentialAnchorBlockEntity.class);
        EmeraldChestBlockEntity chest=h.getBlockEntity(cp, EmeraldChestBlockEntity.class);
        Villager resident=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(5,2,6));resident.setAge(0);
        ResidenceData data=ResidenceData.get(h.getLevel());check(data.link(h.getLevel(),h.absolutePos(hp),resident).equals("ok"),"Link failed");
        long period=data.nextProductionDawnEventId();anchor.recordDailyProduction(period,50);
        var cargo=anchor.takeAvailableFragments(15);check(cargo.size()==1&&cargo.get(0).getCount()==15,"First trip was not capped at 15");
        net.minecraft.nbt.ListTag carried=new net.minecraft.nbt.ListTag();for(ItemStack stack:cargo)carried.add(br.com.kraftcity.persistence.ItemStackNbt.write(stack));
        net.minecraft.nbt.CompoundTag job=new net.minecraft.nbt.CompoundTag();job.putLong("anchor",h.absolutePos(hp).asLong());job.putLong("chest",h.absolutePos(cp).asLong());job.put("cargo",carried);job.putInt("stage",1);job.putLong("started",h.getLevel().getGameTime());resident.getPersistentData().put(JOB,job);
        resident.getPersistentData().putBoolean("residenciasaldeoes_fragment_drop_processed",true);
        chest.setItem(0,new ItemStack(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get(),64));
        ItemStack refused=new ItemStack(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get(),15);check(chest.insertFragments(refused)==0&&refused.getCount()==15,"Full chest consumed in-transit cargo");
        long total=anchor.getPendingFragments();for(int slot=0;slot<anchor.getContainerSize();slot++)total+=anchor.getItem(slot).getCount();total+=refused.getCount();
        check(total==50,"Full chest lost or duplicated fragments");
        resident.hurtServer((net.minecraft.server.level.ServerLevel) resident.level(), net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().overworld().damageSources().generic(),1000F);
        long recovered=anchor.getPendingFragments();for(int slot=0;slot<anchor.getContainerSize();slot++)recovered+=anchor.getItem(slot).getCount();
        check(recovered==50,"Resident death failed to recover cargo");
        chest.removeItem(0,64);
        int delivered=0,trips=0;
        while(!anchor.isEmpty()){
            var next=anchor.takeAvailableFragments(15);int trip=0;
            for(ItemStack stack:next){check(stack.getCount()<=15,"Trip exceeded 15 fragments");trip+=stack.getCount();ItemStack remaining=stack.copy();chest.insertFragments(remaining);check(remaining.isEmpty(),"Chest rejected fragments after space was freed");}
            check(trip>0&&trip<=15,"Invalid recovery trip");delivered+=trip;trips++;
        }
        int stored=deliveredFragments(chest);
        check(delivered==50&&stored==50&&trips==4,"Sequential trips lost or duplicated fragments");
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100,environment="residenciasaldeoes:batch/outputs")
    public static void courier_trip_limit_across_all_output_slots(GameTestHelper h){
        BlockPos pos=new BlockPos(2,2,2);h.setBlock(pos,ResidenciasDosAldeoes.ANCHOR.get());
        ResidentialAnchorBlockEntity anchor=h.getBlockEntity(pos, ResidentialAnchorBlockEntity.class);
        for(int total:new int[]{5,15,16,20,30,31,45}){
            anchor.clearContent();int left=total;
            for(int slot=0;slot<anchor.getContainerSize()&&left>0;slot++){int amount=Math.min(5,left);anchor.setOutputItem(slot,new ItemStack(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get(),amount));left-=amount;}
            check(left==0,"Test setup did not span the output inventory");int delivered=0,trips=0;
            while(!anchor.isEmpty()){
                var cargo=anchor.takeAvailableFragments(15);int trip=0;
                for(ItemStack stack:cargo){check(stack.getCount()<=15,"Cargo stack exceeded trip limit");trip+=stack.getCount();}
                check(trip>0&&trip<=15,"Empty or oversized trip");delivered+=trip;trips++;
            }
            check(delivered==total,"Trip limit lost fragments for total "+total);
            check(trips==(total+14)/15,"Wrong number of trips for total "+total);
        }
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100,environment="residenciasaldeoes:batch/sleep")
    public static void resident_sleep_stops_stale_motion(GameTestHelper h){
        Villager v=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(5,2,5));v.setAge(0);
        BlockPos home=new BlockPos(6,2,6);h.setBlock(home,ResidenciasDosAldeoes.ANCHOR.get());
        check(ResidenceData.get(h.getLevel()).link(h.getLevel(),h.absolutePos(home),v).equals("ok"),"Link failed");
        v.startSleeping(placeTestBed(h,new BlockPos(5,2,5)));v.setDeltaMovement(.25D,0.0D,0.0D);
        v.getBrain().setMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET,
                new net.minecraft.world.entity.ai.memory.WalkTarget(h.absolutePos(new BlockPos(10,2,5)),.8F,0));
        VillagerResidenceEvents.stabilizeSleepingResident(v);
        check(v.isSleeping(),"Sleep stabilization woke the resident");
        check(v.getNavigation().isDone(),"Sleep stabilization left navigation active");
        check(v.getDeltaMovement().lengthSqr()<1.0E-8D,"Sleep stabilization left residual velocity");
        check(v.getBrain().getMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET).isEmpty(),"Stale walk target remained during sleep");
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100,environment="residenciasaldeoes:batch/sleep")
    public static void resident_bed_claims_are_exclusive(GameTestHelper h){
        var level=h.getLevel();var data=ResidenceData.get(level);
        BlockPos home=h.absolutePos(new BlockPos(6,2,6));
        BlockPos bed=h.absolutePos(new BlockPos(5,2,5));
        var owner=java.util.UUID.randomUUID();var intruder=java.util.UUID.randomUUID();
        check(data.reserveBed(owner,level.dimension(),home,bed),"First resident could not reserve bed");
        check(!data.reserveBed(intruder,level.dimension(),home,bed),"Second resident replaced an existing bed claim");
        check(owner.equals(data.bedOwner(level.dimension(),bed)),"Bed ownership changed after a rejected claim");
        check(data.bedClaim(intruder)==null,"Rejected resident received a claim");
        check(data.reserveBed(intruder,level.dimension(),home,bed.east()),"Second resident could not reserve another bed");
        check(owner.equals(data.bedOwner(level.dimension(),bed)),"Separate claim disturbed the original bed");
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100,environment="residenciasaldeoes:batch/sleep")
    public static void stale_unregistered_home_poi_is_not_released_or_claimed(GameTestHelper h){
        floor(h);var level=h.getLevel();BlockPos homeLocal=new BlockPos(6,2,6);h.setBlock(homeLocal,ResidenciasDosAldeoes.ANCHOR.get());
        var resident=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(5,2,6));var data=ResidenceData.get(level);
        BlockPos home=h.absolutePos(homeLocal);check(data.link(level,home,resident).equals("ok"),"Could not link resident with stale HOME memory");
        BlockPos stale=h.absolutePos(new BlockPos(4,3,4)),candidate=h.absolutePos(new BlockPos(8,3,8));
        check(level.getPoiManager().getType(stale).isEmpty(),"Stale fixture unexpectedly has a POI");
        check(level.getPoiManager().getType(candidate).isEmpty(),"Invalid candidate fixture unexpectedly has a POI");
        resident.getBrain().setMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.HOME,
                net.minecraft.core.GlobalPos.of(level.dimension(),stale));
        boolean claimed=(Boolean)invoke("claimResidentialBedPoi",new Class[]{net.minecraft.server.level.ServerLevel.class,ResidenceData.class,Villager.class,ResidenceData.Home.class,BlockPos.class},
                level,data,resident,data.owner(resident.getUUID()),candidate);
        check(!claimed,"Unregistered POI was treated as a valid residential bed");
        check(resident.getBrain().getMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.HOME).isEmpty(),
                "Stale HOME memory was retained after its loaded position proved to have no POI");
        check(data.bedClaim(resident.getUUID())==null,"Resident was assigned a nonexistent bed");
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=800,environment="residenciasaldeoes:batch/negative-y-sleep")
    public static void stale_home_poi_during_negative_y_world_load_recovers_to_valid_bed(GameTestHelper h){
        var level=h.getLevel();BlockPos origin=h.absolutePos(BlockPos.ZERO);
        BlockPos home=new BlockPos(origin.getX()+6,-62,origin.getZ()+6);
        for(int x=-3;x<=3;x++)for(int z=-3;z<=3;z++){
            level.setBlock(new BlockPos(home.getX()+x,-61,home.getZ()+z),Blocks.STONE.defaultBlockState(),3);
            for(int y=-60;y<=-57;y++)level.setBlock(new BlockPos(home.getX()+x,y,home.getZ()+z),Blocks.AIR.defaultBlockState(),3);
        }
        level.setBlock(home.below(),Blocks.STONE.defaultBlockState(),3);
        level.setBlock(home,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState(),3);
        check(((ResidentialAnchorBlockEntity)level.getBlockEntity(home)).setDimensions(5, 5),"Could not size negative-Y residence");
        BlockPos bed=new BlockPos(home.getX()+1,-60,home.getZ()-1),foot=bed.relative(Direction.SOUTH);
        var bedHead=br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.WHITE).defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.HEAD)
                .setValue(net.minecraft.world.level.block.BedBlock.FACING,Direction.NORTH).setValue(net.minecraft.world.level.block.BedBlock.OCCUPIED,false);
        level.setBlock(foot,bedHead.setValue(net.minecraft.world.level.block.BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.FOOT),3);
        level.setBlock(bed,bedHead,3);
        check(level.getPoiManager().getType(bed).filter(type->type.is(net.minecraft.world.entity.ai.village.poi.PoiTypes.HOME)).isPresent(),
                "Negative-Y test bed did not register its vanilla HOME POI");
        Villager resident=net.minecraft.world.entity.EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);check(resident!=null,"Could not create negative-Y resident");
        resident.snapTo(home.getX()+2.5,-60,home.getZ()-.5,0F,0F);resident.setAge(0);level.addFreshEntity(resident);
        var data=ResidenceData.get(level);check(data.link(level,home,resident).equals("ok"),"Could not register negative-Y resident");
        BlockPos staleHome=new BlockPos(bed.getX(),-63,bed.getZ());
        check(level.hasChunkAt(staleHome)&&level.getPoiManager().getType(staleHome).isEmpty(),"Negative-Y stale HOME fixture is not a loaded non-POI position");
        resident.getBrain().setMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.HOME,
                net.minecraft.core.GlobalPos.of(level.dimension(),staleHome));
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 13_001L);
        h.succeedWhen(()->{
            check(resident.isAlive(),"Resident died while stale HOME POI was being recovered");
            check(resident.isSleeping()&&resident.getSleepingPos().orElse(null)!=null&&resident.getSleepingPos().orElseThrow().equals(bed),
                    "Resident did not claim/use the valid negative-Y bed after stale HOME cleanup; homeMemory="
                            +resident.getBrain().getMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.HOME).orElse(null));
            check(data.bedClaim(resident.getUUID())!=null&&data.bedClaim(resident.getUUID()).bed().equals(bed),
                    "Valid bed reservation was not saved after stale POI recovery");
        });
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=600,environment="residenciasaldeoes:batch/sleep")
    public static void three_residents_reach_and_use_three_distinct_residential_beds(GameTestHelper h){
        floor(h);var level=h.getLevel();BlockPos home=new BlockPos(6,2,6);
        h.setBlock(home,ResidenciasDosAldeoes.ANCHOR.get());
        ResidentialAnchorBlockEntity anchor=h.getBlockEntity(home, ResidentialAnchorBlockEntity.class);
        check(anchor.setDimensions(7, 5),"Could not expand residence for three sleepers");
        for(int x=4;x<=8;x++)for(int z=4;z<=8;z++)if(x!=6||z!=6)h.setBlock(new BlockPos(x,2,z),Blocks.STONE);
        var headState=br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).defaultBlockState()
                .setValue(net.minecraft.world.level.block.BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.HEAD)
                .setValue(net.minecraft.world.level.block.BedBlock.FACING,Direction.NORTH)
                .setValue(net.minecraft.world.level.block.BedBlock.OCCUPIED,false);
        BlockPos firstBed=h.absolutePos(new BlockPos(4,3,5)),secondBed=h.absolutePos(new BlockPos(5,3,5)),thirdBed=h.absolutePos(new BlockPos(7,3,5));
        for(BlockPos bed:new BlockPos[]{firstBed,secondBed,thirdBed}){
            BlockPos foot=bed.relative(Direction.SOUTH);
            level.setBlock(foot,headState.setValue(net.minecraft.world.level.block.BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.FOOT),2);
            level.setBlock(bed,headState,2);
        }
        Villager first=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(5,3,7));first.setAge(0);
        Villager second=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(7,3,7));second.setAge(0);
        Villager third=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(8,3,7));third.setAge(0);
        var data=ResidenceData.get(level);
        check(data.link(level,h.absolutePos(home),first).equals("ok"),"First resident link failed");
        check(data.link(level,h.absolutePos(home),second).equals("ok"),"Second resident link failed");
        check(data.link(level,h.absolutePos(home),third).equals("ok"),"Third resident link failed");
        var firstHome=data.owner(first.getUUID());
        check(firstHome!=null&&data.owner(second.getUUID())!=null,"Resident registration vanished before sleep checks");
        br.com.kraftcity.test.ForgeFixtures.runCommand(level.getServer().createCommandSourceStack(),"time set night");
        h.succeedWhen(()->{
            check(first.isSleeping()&&second.isSleeping()&&third.isSleeping(),"Three residents did not reach and use residential beds; time="+level.getDayTime()+" first="+first.blockPosition()+" claim="+data.bedClaim(first.getUUID())+" second="+second.blockPosition()+" claim="+data.bedClaim(second.getUUID())+" third="+third.blockPosition()+" claim="+data.bedClaim(third.getUUID()));
            check(data.bedClaim(first.getUUID())!=null&&data.bedClaim(second.getUUID())!=null&&data.bedClaim(third.getUUID())!=null,"Sleeping residents have no persisted bed claims");
            BlockPos firstClaim=data.bedClaim(first.getUUID()).bed(),secondClaim=data.bedClaim(second.getUUID()).bed(),thirdClaim=data.bedClaim(third.getUUID()).bed();
            check(!firstClaim.equals(secondClaim)&&!firstClaim.equals(thirdClaim)&&!secondClaim.equals(thirdClaim),"Residents did not claim three distinct beds");
            check(first.getSleepingPos().orElse(null)!=null&&second.getSleepingPos().orElse(null)!=null&&third.getSleepingPos().orElse(null)!=null,
                    "Resident sleep positions were not recorded");
        });
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100,environment="residenciasaldeoes:batch/sleep")
    public static void steve_model_preference_round_trips_in_residence_saved_data(GameTestHelper h){
        var level=h.getLevel();BlockPos home=new BlockPos(6,2,6);h.setBlock(home,ResidenciasDosAldeoes.ANCHOR.get());
        Villager resident=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(5,2,6));var data=ResidenceData.get(level);
        check(data.link(level,h.absolutePos(home),resident).equals("ok"),"Could not link model persistence resident");
        check(data.residentModel(resident.getUUID())==ResidentModelType.VILLAGER,"Legacy/default model was not traditional");
        data.setResidentModel(resident.getUUID(),ResidentModelType.STEVE);
        ResidenceData restored=ResidenceData.load(data.save(new net.minecraft.nbt.CompoundTag()));
        check(restored.residentModel(resident.getUUID())==ResidentModelType.STEVE,"Steve model selection did not survive SavedData serialization");
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100,environment="residenciasaldeoes:batch/sleep")
    public static void resident_death_notice_uses_alias_and_unregisters_once(GameTestHelper h){
        var level=h.getLevel();BlockPos home=new BlockPos(6,2,6);h.setBlock(home,ResidenciasDosAldeoes.ANCHOR.get());
        Villager resident=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(5,2,6));resident.setAge(0);
        var data=ResidenceData.get(level);check(data.link(level,h.absolutePos(home),resident).equals("ok"),"Resident link failed");
        data.renameResident(resident.getUUID(),"Marta");
        String message=((net.minecraft.network.chat.Component)invoke("describeResidentDeath",
                new Class<?>[]{String.class,net.minecraft.world.damagesource.DamageSource.class},"Marta",net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().overworld().damageSources().fall())).getString();
        check(message.equals("Marta morreu devido a uma queda."),"Unexpected fall notice: "+message);
        var zombie=net.minecraft.world.entity.EntityType.ZOMBIE.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);var skeleton=net.minecraft.world.entity.EntityType.SKELETON.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        check(zombie!=null&&skeleton!=null,"Could not create death cause fixtures");
        String zombieMessage=((net.minecraft.network.chat.Component)invoke("describeResidentDeath",
                new Class<?>[]{String.class,net.minecraft.world.damagesource.DamageSource.class},"Marta",zombie.damageSources().mobAttack(zombie))).getString();
        String skeletonMessage=((net.minecraft.network.chat.Component)invoke("describeResidentDeath",
                new Class<?>[]{String.class,net.minecraft.world.damagesource.DamageSource.class},"Marta",skeleton.damageSources().mobAttack(skeleton))).getString();
        check(zombieMessage.equals("Marta foi morto por um zumbi."),"Unexpected zombie notice: "+zombieMessage);
        check(skeletonMessage.equals("Marta foi morto por um esqueleto."),"Unexpected skeleton notice: "+skeletonMessage);
        String fireMessage=((net.minecraft.network.chat.Component)invoke("describeResidentDeath",
                new Class<?>[]{String.class,net.minecraft.world.damagesource.DamageSource.class},"Marta",net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().overworld().damageSources().onFire())).getString();
        String drownMessage=((net.minecraft.network.chat.Component)invoke("describeResidentDeath",
                new Class<?>[]{String.class,net.minecraft.world.damagesource.DamageSource.class},"Marta",net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().overworld().damageSources().drown())).getString();
        check(fireMessage.equals("Marta morreu queimado.")&&drownMessage.equals("Marta morreu afogado."),"Fire/drowning cause classification failed");
        VillagerResidenceEvents events=new VillagerResidenceEvents();
        var death=new net.neoforged.neoforge.event.entity.living.LivingDeathEvent(resident,net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().overworld().damageSources().fall());
        events.onDeath(death);events.onDeath(death);
        check(data.owner(resident.getUUID())==null,"Dead resident remained registered");
        check(resident.getPersistentData().getBooleanOr("residenciasaldeoes_death_notice_sent", false),"Death notice was not guarded against duplicates");
        Villager ordinary=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(8,2,8));ordinary.setAge(0);
        events.onDeath(new net.neoforged.neoforge.event.entity.living.LivingDeathEvent(ordinary,net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().overworld().damageSources().generic()));
        check(!ordinary.getPersistentData().contains("residenciasaldeoes_death_notice_sent"),"Ordinary villager received resident notification state");
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100,environment="residenciasaldeoes:batch/sleep")
    public static void resident_witch_conversion_notifies_and_unregisters(GameTestHelper h){
        var level=h.getLevel();BlockPos home=new BlockPos(6,2,6);h.setBlock(home,ResidenciasDosAldeoes.ANCHOR.get());
        Villager resident=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(5,2,6));resident.setAge(0);
        var data=ResidenceData.get(level);check(data.link(level,h.absolutePos(home),resident).equals("ok"),"Resident link failed");
        data.renameResident(resident.getUUID(),"Marta");
        var witch=net.minecraft.world.entity.EntityType.WITCH.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);check(witch!=null,"Could not create witch conversion outcome");
        new VillagerResidenceEvents().onVillagerConversion(new net.neoforged.neoforge.event.entity.living.LivingConversionEvent.Post(resident,witch));
        check(data.owner(resident.getUUID())==null,"Transformed villager remained registered");
        check(data.bedClaim(resident.getUUID())==null,"Transformed resident retained a bed reservation");
        check(resident.getPersistentData().getBooleanOr("residenciasaldeoes_witch_notice_sent", false),"Witch conversion notice was not emitted");
        check(!resident.getPersistentData().getBooleanOr("residenciasaldeoes_death_notice_sent", false),"Witch conversion was marked as a death");
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/dawn")
    public static void baby_production_is_one_and_adult_production_is_capped_at_five(GameTestHelper h){
        var baby=java.util.UUID.randomUUID();var adult=java.util.UUID.randomUUID();
        java.util.function.Predicate<java.util.UUID> onlyBaby=java.util.Set.of(baby)::contains;
        java.util.List<java.util.UUID> oneBaby=java.util.List.of(baby);
        check(VillagerResidenceEvents.calculateDailyFragments(oneBaby,new int[]{0,0,0,0},onlyBaby)==1,
                "Baby resident base production must be exactly one fragment");
        check(VillagerResidenceEvents.calculateDailyFragments(oneBaby,new int[]{1,0,0,1},onlyBaby)==1,
                "Beds and food must not increase baby production");
        check(VillagerResidenceEvents.calculateDailyFragments(oneBaby,new int[]{1,4,4,4},onlyBaby)==1,
                "Baby maximum must be exactly one fragment");
        check(VillagerResidenceEvents.calculateDailyFragments(java.util.List.of(adult),new int[]{0,0,0,0},onlyBaby)==1,
                "Adult base production must be one fragment");
        check(VillagerResidenceEvents.calculateDailyFragments(java.util.List.of(adult),new int[]{1,1,1,1},onlyBaby)==5,
                "Adult bed, workstation, chest, food benefits must cap at five");
        check(VillagerResidenceEvents.calculateDailyFragments(java.util.List.of(baby,adult),new int[]{2,1,1,1},onlyBaby)==6,
                "Baby-only restrictions consumed benefits reserved for an adult");
        var allocations=VillagerResidenceEvents.allocateDailyProduction(java.util.List.of(baby,adult),new int[]{2,1,1,1},onlyBaby);
        check(!allocations.get(0).workstation()&&!allocations.get(0).chest(),
                "Baby resident UI allocation must not include workstation or chest benefits");
        check(allocations.get(1).workstation()&&allocations.get(1).chest(),
                "Baby residents consumed benefits reserved for an adult in roster order");
        check(VillagerResidenceEvents.calculateDailyFragments(java.util.List.of(baby,baby),new int[]{2,0,0,1},onlyBaby)==2,
                "Each baby must receive exactly one fragment regardless of resources");
        check(VillagerResidenceEvents.calculateDailyFragments(java.util.List.of(adult,adult),new int[]{2,2,2,2},onlyBaby)==10,
                "Adult resource benefits exceeded the five-fragment daily maximum");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/dawn")
    public static void resident_fragment_balances_cap_at_twenty_and_persist(GameTestHelper h){
        BlockPos localHome=new BlockPos(5,2,5);h.setBlock(localHome,ResidenciasDosAldeoes.ANCHOR.get());
        check((h.getBlockEntity(localHome, ResidentialAnchorBlockEntity.class)).setDimensions(5, 5),"Could not expand storage test residence for two residents");
        Villager adult=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(6,2,6));adult.setAge(0);
        Villager baby=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(7,2,6));baby.setAge(-24000);
        ResidenceData data=ResidenceData.get(h.getLevel());BlockPos home=h.absolutePos(localHome);
        check("ok".equals(data.link(h.getLevel(),home,adult))&&"ok".equals(data.link(h.getLevel(),home,baby)),"Could not link storage test residents");
        check(data.creditResidentFragments(adult.getUUID(),18)==18,"Adult initial balance was not credited");
        check(data.previewResidentFragmentCredit(adult.getUUID(),5)==2&&data.creditResidentFragments(adult.getUUID(),5)==2,"Adult daily credit did not stop at twenty");
        check(data.creditResidentFragments(baby.getUUID(),25)==20,"Baby balance exceeded or failed to reach twenty");
        var sources=data.reserveResidentFragments(h.getLevel().dimension(),home,8);
        check(sources.stream().mapToInt(ResidenceData.ResidentFragmentSource::amount).sum()==8,"Courier could not reserve eight stored fragments");
        check(data.residentFragmentBalance(adult.getUUID())==20&&data.residentFragmentsInTransit(adult.getUUID())==8,"In-transit fragments were freed from the twenty-item cap");
        var restored=ResidenceData.load(data.save(new net.minecraft.nbt.CompoundTag()));
        check(restored.residentFragmentBalance(adult.getUUID())==20&&restored.residentFragmentsInTransit(adult.getUUID())==8,"Resident balance or courier reservation did not persist");
        check(restored.residentFragmentBalance(baby.getUUID())==20,"Baby balance did not persist");
        var remainder=restored.deliverResidentFragments(sources,5);
        check(restored.residentFragmentBalance(adult.getUUID())==15&&restored.residentFragmentsInTransit(adult.getUUID())==3,"Delivered stock was not removed from the resident balance");
        restored.releaseResidentFragments(remainder);
        check(restored.residentFragmentsInTransit(adult.getUUID())==0,"Undelivered cargo reservation was not released");
        check(restored.consumeAvailableResidentFragments(h.getLevel().dimension(),home,7)==7,"Withdrawals did not free resident capacity");
        check(restored.previewResidentFragmentCredit(adult.getUUID(),20)==12,"Freed storage capacity was unavailable to later production");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/dawn")
    public static void resident_baby_status_persists_and_switches_to_adult_rules_on_growth(GameTestHelper h){
        var level=h.getLevel();BlockPos localHome=new BlockPos(5,2,5);BlockPos home=h.absolutePos(localHome);
        h.setBlock(localHome,ResidenciasDosAldeoes.ANCHOR.get());
        Villager resident=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(7,2,7));resident.setAge(-1);
        var data=ResidenceData.get(level);
        check("ok".equals(data.link(level,home,resident)),"Could not register baby resident");
        check(data.residentIsBaby(resident.getUUID()),"Baby age category was not recorded at registration");
        var saved=data.save(new net.minecraft.nbt.CompoundTag());
        var reloaded=ResidenceData.load(saved);
        check(reloaded.residentIsBaby(resident.getUUID()),"Baby age category was not persisted in residence data");
        resident.setAge(0);data.updateResidentAge(resident);
        check(!data.residentIsBaby(resident.getUUID()),"Resident did not switch to adult classification after growing");
        check(VillagerResidenceEvents.calculateDailyFragments(java.util.List.of(resident.getUUID()),new int[]{0,0,0,0},data::residentIsBaby)==1,
                "Grown resident did not return to the existing adult production rule");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=400,environment="residenciasaldeoes:batch/dawn")
    public static void command_dawn_payment(GameTestHelper h){
        floor(h);BlockPos hp=new BlockPos(6,2,6);h.setBlock(hp,ResidenciasDosAldeoes.ANCHOR.get());
        ResidentialAnchorBlockEntity anchor=h.getBlockEntity(hp, ResidentialAnchorBlockEntity.class);
        Villager v=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(5,2,6));v.setAge(0);
        ResidenceData data=ResidenceData.get(h.getLevel());data.link(h.getLevel(),h.absolutePos(hp),v);
        br.com.kraftcity.test.ForgeFixtures.setDayTime(h.getLevel(), 18000);
        h.runAtTickTime(5,()->br.com.kraftcity.test.ForgeFixtures.setDayTime(h.getLevel(), 0));
        h.succeedWhen(()->check(!anchor.isEmpty(),"Waiting for command dawn payment"));
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100, environment="residenciasaldeoes:batch/default")
    public static void adult_drops_and_baby_exclusion(GameTestHelper h){
        Villager adult=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(2,2,2));adult.setAge(0);
        Villager baby=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(14,2,14));baby.setAge(-24000);
        VillagerResidenceEvents events=new VillagerResidenceEvents();int twos=0;
        for(int i=0;i<10000;i++){
            adult.getPersistentData().remove("residenciasaldeoes_fragment_drop_processed");
            java.util.Collection<net.minecraft.world.entity.item.ItemEntity> drops=new java.util.ArrayList<>();
            var event=new net.neoforged.neoforge.event.entity.living.LivingDropsEvent(adult, net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().overworld().damageSources().generic(), drops, false);
            events.onVillagerDrops(event);events.onVillagerDrops(event);
            check(drops.size()==1,"Duplicate drop");int count=drops.iterator().next().getItem().getCount();
            check(count==1||count==2,"Invalid count");if(count==2)twos++;
        }
        System.out.println("DROP_SAMPLE size=10000 two_fragments="+twos+" one_fragments="+(10000-twos));
        check(twos>850&&twos<1150,"Distribution outside tolerance: "+twos);
        java.util.Collection<net.minecraft.world.entity.item.ItemEntity> drops=new java.util.ArrayList<>();
        events.onVillagerDrops(new net.neoforged.neoforge.event.entity.living.LivingDropsEvent(baby, net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().overworld().damageSources().generic(), drops, false));
        check(drops.isEmpty(),"Baby received fragments");
        adult.getPersistentData().remove("residenciasaldeoes_fragment_drop_processed");
        adult.hurtServer((net.minecraft.server.level.ServerLevel) adult.level(), net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().overworld().damageSources().generic(),1000F);
        var actualDrops=h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                net.minecraft.world.phys.AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(adult.blockPosition())).inflate(2),item->item.getItem().is(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get()));
        check(actualDrops.size()==1,"Actual environmental death did not produce one exclusive fragment stack");
        check(actualDrops.get(0).getItem().getCount()<=2,"Actual death exceeded two fragments");
        h.setBlock(new BlockPos(12,2,8),ResidenciasDosAldeoes.ANCHOR.get());
        (h.getBlockEntity(new BlockPos(12,2,8), ResidentialAnchorBlockEntity.class)).setDimensions(11, 11);
        var fake=br.com.kraftcity.test.ForgeFixtures.actor(h.getLevel());
        var creature=h.spawn(net.minecraft.world.entity.EntityType.SKELETON,new BlockPos(13,2,5));
        for(boolean resident:new boolean[]{false,true})for(int cause=0;cause<3;cause++){
            if(!resident&&cause==0)continue; // Common environmental death was checked above.
            BlockPos pos=new BlockPos(resident?8:2,2,2+cause*4);
            Villager target=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,pos);target.setAge(0);
            if(resident)check(ResidenceData.get(h.getLevel()).link(h.getLevel(),h.absolutePos(new BlockPos(12,2,8)),target).equals("ok"),"Resident death fixture failed to link");
            var source=cause==0?net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().overworld().damageSources().generic():
                    cause==1?fake.damageSources().playerAttack(fake):creature.damageSources().mobAttack(creature);
            var area=net.minecraft.world.phys.AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(h.absolutePos(pos))).inflate(2);
            var previous=new java.util.HashSet<java.util.UUID>();
            h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,area)
                .forEach(item->previous.add(item.getUUID()));
            check(target.hurtServer((net.minecraft.server.level.ServerLevel) target.level(), source,1000F),"Configured death source did not damage the villager");
            var spawned=h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,area,
                item->!previous.contains(item.getUUID())&&item.getItem().is(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get()));
            check(spawned.size()==1&&spawned.get(0).getItem().getCount()>=1&&spawned.get(0).getItem().getCount()<=2,
                    "Invalid actual death drops: resident="+resident+" cause="+cause);
        }
        baby.hurtServer((net.minecraft.server.level.ServerLevel) baby.level(), net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().overworld().damageSources().generic(),1000F);
        var babyDrops=h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                net.minecraft.world.phys.AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(baby.blockPosition())).inflate(2),item->item.getItem().is(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get()));
        check(babyDrops.isEmpty(),"Actual baby death dropped fragments");
        h.succeed();
    }
}
