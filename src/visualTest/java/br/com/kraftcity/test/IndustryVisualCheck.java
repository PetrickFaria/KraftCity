package br.com.kraftcity.test;

import net.minecraft.core.registries.BuiltInRegistries;

import br.com.kraftcity.employment.*;
import br.com.kraftcity.industry.*;
import br.com.kraftcity.employment.client.WorkScreen;
import br.com.kraftcity.workforce.WorkforceData;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.io.File;
import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.components.Button;
import net.minecraft.world.inventory.Slot;
import org.lwjgl.glfw.GLFW;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.*;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;

/** Six production scenes use the same public server jobs and synchronized menus as real play. */
@net.neoforged.fml.common.EventBusSubscriber(modid="residenciasaldeoes",value=net.neoforged.api.distmarker.Dist.CLIENT)
public final class IndustryVisualCheck {
    private static String pendingCapture,completedCapture;

    @net.neoforged.bus.api.SubscribeEvent
    public static void captureFrame(net.neoforged.neoforge.client.event.RenderFrameEvent.Post event){
        if(pendingCapture==null)return;
        var mc=Minecraft.getInstance();
        Screenshot.grab(new File("../build"),pendingCapture,mc.getMainRenderTarget(), 1, message->{});
        completedCapture=pendingCapture;
        pendingCapture=null;
    }

    static boolean captureReady(String filename){
        if(filename.equals(completedCapture))return true;
        pendingCapture=filename;
        return false;
    }
    private static boolean farmerSceneDone,blueBoundsCleared,wolfRestVerified;
    private static int bindingDelay,boundsWait;
    private static volatile boolean chestSelected;
    private static List<ItemStack> stockBeforeCapture;
    private static final net.minecraft.resources.Identifier ARCANE = net.minecraft.resources.Identifier.fromNamespaceAndPath("bausarcanos","bau_ender");
    private static final Map<Profession,UUID> ids=new EnumMap<>(Profession.class);
    private static void check(boolean value,String message){if(!value)throw new IllegalStateException(message);}
    // Keep the demo workstations away from the generated GameTest grid.
    // Use an isolated strip so its leftover containers cannot receive demo output.
    private static int requestedFixture = -1;
    private static volatile int readyFixture = -1;
    private static int fixtureWait;

    private static BlockPos post(int i){return new BlockPos(100+i*18,-57,-120);}

    private static boolean prepareFixture(Minecraft mc, int index) {
        if (readyFixture == index) return true;
        var server = mc.getSingleplayerServer();
        var playerId = mc.player.getUUID();
        var pos = post(index);
        if (requestedFixture != index) {
            requestedFixture = index;
            fixtureWait = 0;
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(playerId);
                player.teleportTo(player.level(), pos.getX()+.5, pos.getY(), pos.getZ()+2.5,
                    java.util.Set.of(), 180F, 20F, true);
            });
        }
        if (++fixtureWait % 3 == 0) {
            server.execute(() -> {
                if (readyFixture == index) return;
                var level = server.overworld();
                var chunk = new net.minecraft.world.level.ChunkPos(pos.south());
                if (!level.isPositionEntityTicking(pos.south()) || !level.areEntitiesLoaded(chunk.toLong())) return;
                setup(server.getPlayerList().getPlayer(playerId), index);
                readyFixture = index;
            });
        }
        check(fixtureWait < 160, "Industry fixture entities or menu were unavailable for " + Profession.values()[index]);
        return false;
    }
    private static EmploymentData.Station station(ServerLevel l,int i){return ((WorkBlockEntity)l.getBlockEntity(post(i))).station();}
    private static <T extends Animal>T animal(ServerLevel l,EmploymentData.Station s,EntityType<T> type){var a=type.create(l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);a.setPos(s.pos.getX()+1.5,s.pos.getY()+(IndustrialRules.husbandry(s.profession)?1:0),s.pos.getZ()+.5);a.setNoAi(true);a.setAge(0);a.getPersistentData().store("KCIndustryStation",net.minecraft.core.UUIDUtil.CODEC, s.id);l.addFreshEntity(a);return a;}
    private static int count(EmploymentData.Station s,Item item){int n=0;for(int i=0;i<27;i++)if(s.getItem(i).is(item))n+=s.getItem(i).getCount();return n;}
    private static void setup(ServerPlayer p,int i){
        var l=p.level();
        if(i==0){
            var original=new BlockPos(1,-58,8);
            l.getChunkAt(original);
            var anchor=(br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)l.getBlockEntity(original);
            for(int slot=0;slot<10;slot++)check(anchor.getItem(slot).getCount()==slot+1,"Original persistence fixture changed before industrial scenes");
            // Alpha/courier scenes are complete. Retire only their actors before another workday.
            // Keep every stored stack untouched for the final fresh-JVM conservation assertion.
            ResidenceData.get(l).unlinkResidents(l,l.dimension(),original);
        }
        br.com.kraftcity.test.ForgeFixtures.setDayTime(l, 1000);l.setWeatherParameters(10000,0,false,false);var pos=post(i);
        for(int x=-5;x<=5;x++)for(int z=-5;z<=5;z++){l.setBlock(pos.offset(x,-1,z),Blocks.STONE.defaultBlockState(),3);for(int y=0;y<5;y++)l.setBlock(pos.offset(x,y,z),Blocks.AIR.defaultBlockState(),3);}
        l.getEntitiesOfClass(net.minecraft.world.entity.Mob.class,net.minecraft.world.phys.AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(pos)).inflate(7)).forEach(Entity::discard);
        var profession=Profession.values()[i];var home=pos.offset(-3,-1,0);l.setBlock(home,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState(),3);((br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)l.getBlockEntity(home)).setDimensions(11, 11);
        var v=net.minecraft.world.entity.EntityType.VILLAGER.create(l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);v.setNoAi(true);v.setInvulnerable(true);v.setAge(0);v.setPos(pos.getX()+.5,pos.getY(),pos.getZ()+1.5);l.addFreshEntity(v);
        check(ResidenceData.get(l).link(l,home,v).equals("ok"),"Industry visual home");ResidenceData.get(l).renameResident(v.getUUID(),profession.label+" Industrial");
        l.setBlock(pos,WorkModule.INDUSTRIAL.get().defaultBlockState(),3);var s=station(l,i);s.setItem(31,new ItemStack(Items.EMERALD,10));check(Employment.hire(p,s,v.getUUID(),profession).equals("ok"),"Industry visual hire");ids.put(profession,s.id);
        var target=pos.east();
        switch(profession){
            case FARMER->{
                var arcane=arcaneBlock();
                l.setBlock(pos.south().east(),(arcane==null?Blocks.CHEST:arcane).defaultBlockState(),3);
                if(arcane!=null)l.setBlock(pos.south().east(2),arcane.defaultBlockState(),3);s.setItem(0,new ItemStack(Items.WHEAT_SEEDS,10));s.setItem(27,new ItemStack(IndustrialTools.HOE.get()));s.setItem(30,new ItemStack(Items.WATER_BUCKET));l.setBlock(target,Blocks.FARMLAND.defaultBlockState(),3);l.setBlock(target.above(),Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE,7),3);s.industry.putInt("cursor",67);}
            case BUTCHER->{
                check(HerdQuotas.adjust(l,s,HerdQuotas.Species.COW,1),"Could not reserve a cow space");
                s.setItem(0,new ItemStack(Items.BUCKET));
                var cow=animal(l,s,net.minecraft.world.entity.EntityType.COW);
                v.setPos(v.position().add(0,1,0));
                cow.setPos(v.position().add(.8,0,0));
                s.industry.store("visual_herd_cow", net.minecraft.core.UUIDUtil.CODEC,cow.getUUID());
                v.setNoAi(false);
            }
            case SHEPHERD->{s.setItem(27,new ItemStack(Items.SHEARS));animal(l,s,net.minecraft.world.entity.EntityType.SHEEP);}
            case FISHERMAN->{
                s.setItem(EmploymentData.TOOL,new ItemStack(IndustrialTools.RODS.get(IndustrialTools.STONE).get()));
                var water=pos.below(2);
                for(BlockPos at:BlockPos.betweenClosed(water.offset(-2,-1,-2),water.offset(2,1,2)))
                    l.setBlock(at,Blocks.WATER.defaultBlockState(),3);
                v.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(pos.above()));
                // This inventory scene resumes a cast already saved at the capture boundary.
                int duration=br.com.kraftcity.industry.FishermanWork.duration(1);
                s.industry.putInt("fish_duration",duration);
                s.industry.putInt("fish_elapsed",duration);
            }
            case BREEDER->{
                check(IndustrialRules.size(l,s)==7&&IndustrialRules.husbandryCapacity(l,s)==2,
                        "Incorrect breeder pen capacity");
                check(HerdQuotas.adjust(l,s,HerdQuotas.Species.COW,1),"Could not reserve a cow space");
                s.setItem(0,new ItemStack(Items.BUCKET));
                var cow=animal(l,s,net.minecraft.world.entity.EntityType.COW);
                v.setPos(v.position().add(0,1,0));
                cow.setPos(v.position().add(.8,0,0));
                v.setNoAi(false);
            }
            case BEEKEEPER->{
                s.setItem(0,new ItemStack(Items.GLASS_BOTTLE,2));
                s.setItem(1,new ItemStack(Items.SHEARS));
                s.setItem(29,new ItemStack(Items.DANDELION));
                v.setPos(pos.getX()+.5,pos.getY()+1,pos.getZ()+1.5);
                var bee=net.minecraft.world.entity.EntityType.BEE.create(l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                bee.setNoAi(true);
                bee.setPos(target.getX()+.5,target.getY()+1,target.getZ()+.5);
                var attempt=new net.minecraft.nbt.CompoundTag();
                attempt.store("station", net.minecraft.core.UUIDUtil.CODEC,s.id);attempt.putInt("remaining",1);
                bee.getPersistentData().put("KCApiaryAttempt",attempt);
                l.addFreshEntity(bee);
                IndustrialWork.tick(l,s);
                check(bee.getPersistentData().read("KCApiary", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(s.id),"Bee failed to bond");
                var hivePos=target.above();
                l.setBlock(hivePos,Blocks.BEEHIVE.defaultBlockState().setValue(BeehiveBlock.HONEY_LEVEL,5),3);
                ((net.minecraft.world.level.block.entity.BeehiveBlockEntity)l.getBlockEntity(hivePos)).addOccupant(bee);
            }
            default->throw new IllegalStateException();
        }
        // Cursor at (x=+1,z=0,y=0) for the initial 5x5 area.
        if(profession==Profession.FARMER)v.setPos(target.getX()+.5,target.getY()+1,target.getZ()+.5);
        IndustrialWork.tick(l,s);
        if(profession==Profession.BREEDER)IndustrialWork.tick(l,s);
        if(profession==Profession.FARMER){
            for(int action=0;action<3;action++)IndustrialWork.tick(l,s);
            WorkforceData.get(l).setProgress(v.getUUID(),profession.id(),2,25);
        }
        boolean worked=switch(profession){
            case FARMER->count(s,Items.WHEAT)>0;
            case BUTCHER->count(s,Items.BUCKET)==1&&count(s,Items.MILK_BUCKET)==0
                &&s.industry.getListOrEmpty("butcher_herd").size()==1;
            case SHEPHERD->count(s,br.com.kraftcity.test.ForgeFixtures.wool(net.minecraft.world.item.DyeColor.WHITE).asItem())>0;
            case FISHERMAN->count(s,Items.COD)+count(s,Items.SALMON)+count(s,Items.TROPICAL_FISH)+count(s,Items.PUFFERFISH)==1
                &&WorkforceData.get(l).progress(v.getUUID(),profession.id()).xp()==1;
            case BREEDER->count(s,Items.MILK_BUCKET)==1;
            case BEEKEEPER->count(s,Items.HONEY_BOTTLE)==1;
            default->false;
        };
        check(worked,"Industry profession produced no real result: "+profession);
        if(profession==Profession.BEEKEEPER){
            var hivePos=target.above();
            var ready=l.getBlockState(hivePos).setValue(BeehiveBlock.HONEY_LEVEL,5);
            // Keep the second bee stored during the remaining independent scenes using
            // the vanilla obstructed-exit rule.
            l.setBlock(hivePos.relative(ready.getValue(BeehiveBlock.FACING)),Blocks.STONE.defaultBlockState(),3);
            l.setBlock(hivePos,ready,3);
            var hive=(net.minecraft.world.level.block.entity.BeehiveBlockEntity)l.getBlockEntity(hivePos);
            br.com.kraftcity.test.ForgeFixtures.storeBee(hive, net.minecraft.world.entity.EntityType.BEE.create(l, net.minecraft.world.entity.EntitySpawnReason.COMMAND), false, 0);
            IndustrialWork.tick(l,s);
            check(count(s,Items.HONEY_BOTTLE)==1&&hive.getOccupantCount()==2
                    &&hive.getBlockState().getValue(BeehiveBlock.HONEY_LEVEL)==5,"Premature harvest before restart");
            System.out.println("APIARY_STORED_WILD_HARVEST_BLOCKED");
        }
        if(profession==Profession.BUTCHER||profession==Profession.BREEDER)v.setNoAi(true);
        s.industry.putBoolean("preview",true);s.setChanged();IndustryNetwork.sendBounds(p);WorkBlock.open(p,s);
        System.out.println("INDUSTRY_"+profession.name()+"_FUNCTIONAL_PASSED");
    }
    static java.util.List<IndustryNetwork.Bound> bounds(){
        try{var f=br.com.kraftcity.industry.client.WorkPreview.class.getDeclaredField("entries");f.setAccessible(true);
            @SuppressWarnings("unchecked") var result=(java.util.List<IndustryNetwork.Bound>)f.get(null);return result;
        }catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
    }
    private static void toggle(Minecraft mc){
        var menu=(WorkMenu)mc.player.containerMenu;
        if(menu.fieldLayout&&!menu.herdLayout&&!menu.settingsPage)press(mc,"›");
        PaletteVisualCheck.limits(mc.screen).onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
    }
    private static Block arcaneBlock(){
        var registry=net.minecraft.core.registries.BuiltInRegistries.BLOCK;
        return registry.containsKey(ARCANE)?registry.getValue(ARCANE):null;
    }

    private static void testArcaneTransfer(ServerLevel level,ServerPlayer player,EmploymentData.Station station,BlockPos target){
        var worker=(Villager)level.getEntity(station.worker);
        final int slot=EmploymentData.COMMON-1;
        station.setItem(slot,new ItemStack(Items.COBBLESTONE,4));
        int[] offer=new int[EmploymentData.COMMON];offer[slot]=4;
        var tile=level.getBlockEntity(target);
        var other=level.getBlockEntity(target.east());
        try{
            var type=tile.getClass();
            var channel=type.getField("channel");
            check(channel.getInt(tile)==channel.getInt(other),"Arcane fixtures do not share a channel");
            var storageType=Class.forName("br.com.petrick.bausarcanos.EnderStorage",false,type.getClassLoader());
            var storage=storageType.getMethod("get",net.minecraft.server.MinecraftServer.class).invoke(null,level.getServer());
            var inventory=storageType.getMethod("inventory",UUID.class,int.class);
            var owner=(net.minecraft.world.Container)inventory.invoke(storage,player.getUUID(),channel.getInt(tile));
            var stranger=(net.minecraft.world.Container)inventory.invoke(storage,UUID.randomUUID(),channel.getInt(tile));
            check(owner.isEmpty()&&stranger.isEmpty(),"Unexpected stock in Arcane test channels");
            check(java.util.Objects.requireNonNull(net.neoforged.neoforge.capabilities.Capabilities.Item.BLOCK
                .getCapability(level, target, tile.getBlockState(), tile, null)).size()==0,"Arcane version no longer exposes its zero-slot automation capability");
            br.com.kraftcity.logistics.DiscardChests.deposit(level,station,worker,target,offer,"deposit");
            check(station.getItem(slot).isEmpty()&&owner.countItem(Items.COBBLESTONE)==4&&stranger.isEmpty(),
                "Arcane discard did not reach the authorized personal channel exactly once");
            var lid=type.getField("openers");
            check(lid.getInt(tile)==1,"Arcane lid did not open for the transfer");
            var aliasMenu=((net.minecraft.world.MenuProvider)other).createMenu(0,player.getInventory(),player);
            check(aliasMenu.slots.stream().anyMatch(entry->entry.getItem().is(Items.COBBLESTONE)&&entry.getItem().getCount()==4),
                "Second Arcane chest does not show the deposited items");
            aliasMenu.removed(player);
            System.out.println("FARMER_ARCANE_OWNER_CHANNEL_TRANSFER_PASSED");
        }catch(ReflectiveOperationException ex){throw new IllegalStateException(ex);}
    }

    private static void press(Minecraft mc,String label){
        var button=mc.screen.children().stream().filter(net.minecraft.client.gui.components.Button.class::isInstance)
            .map(net.minecraft.client.gui.components.Button.class::cast)
            .filter(b->b.getMessage().getString().equals(label)).findFirst().orElseThrow();
        button.onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
    }

    private static boolean bindingFlow(Minecraft mc,int phase){
        var level=mc.getSingleplayerServer().overworld();
        var playerId=mc.player.getUUID();
        var target=post(0).south().east();
        if(phase==6){
            if(!(mc.screen instanceof WorkScreen)
                ||!(mc.player.containerMenu instanceof WorkMenu menu)||menu.snapshot==null)return false;
            if(!menu.settingsPage)press(mc,"›");
            if(!captureReady("visual-farmer-discard-unbound.png"))return false;
            press(mc,"Vincular Baú");
        }
        if(phase==11){
            if(mc.screen!=null)return false;
            mc.gameMode.useItemOn(mc.player,net.minecraft.world.InteractionHand.MAIN_HAND,
                new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(target),
                    net.minecraft.core.Direction.UP,target,false));
        }
        if(phase==22){
            if(!chestSelected){
                level.getServer().execute(()->{
                    var s=station(level,0);
                    if(!chestSelected&&br.com.kraftcity.logistics.DiscardBinding.linked(level,s)){
                        var player=level.getServer().getPlayerList().getPlayer(playerId);
                        if(arcaneBlock()!=null)testArcaneTransfer(level,player,s,target);
                        chestSelected=true;
                        WorkBlock.open(player,s);
                    }
                });
                return false;
            }
            if(!(mc.screen instanceof WorkScreen)
                ||!(mc.player.containerMenu instanceof WorkMenu menu)||menu.snapshot==null)return false;
            check(menu.snapshot.discardLinked(),"Bound chest was missing from the menu");
            if(!menu.settingsPage)press(mc,"›");
            if(!captureReady("visual-farmer-discard-linked.png"))return false;
            press(mc,"Desvincular Baú");
            check(mc.screen instanceof br.com.kraftcity.client.gui.KraftConfirmScreen,"No unlink confirmation");
        }
        if(phase==24){
            if(!captureReady("visual-farmer-discard-confirm.png"))return false;
            press(mc,"Cancelar");
            check(((WorkMenu)mc.player.containerMenu).snapshot.discardLinked(),"Cancel changed the link");
        }
        if(phase==26){
            press(mc,"Desvincular Baú");
            press(mc,"Desvincular");
        }
        if(phase==32){
            if(((WorkMenu)mc.player.containerMenu).snapshot.discardLinked())return false;
            if(((WorkMenu)mc.player.containerMenu).settingsPage)press(mc,"‹");
            System.out.println("FARMER_DISCARD_BINDING_GUI_PASSED");
        }
        if(phase==33)level.getServer().execute(()->{
            var station=station(level,0);
            var original=new ArrayList<ItemStack>();
            for(int i=0;i<EmploymentData.COMMON;i++){
                original.add(station.getItem(i).copy());
                station.setItem(i,new ItemStack(Items.COBBLESTONE,64));
            }
            stockBeforeCapture=List.copyOf(original);
        });
        if(phase==34){
            var menu=(WorkMenu)mc.player.containerMenu;
            if(menu.slots.subList(0,EmploymentData.COMMON).stream().anyMatch(slot->slot.getItem().getCount()!=64))return false;
            if(!captureReady("visual-farmer-discard-full.png"))return false;
            level.getServer().execute(()->{
                var station=station(level,0);
                for(int i=0;i<stockBeforeCapture.size();i++)station.setItem(i,stockBeforeCapture.get(i));
            });
        }
        return true;
    }

    private static final BlockPos COLLECTOR_POST = new BlockPos(148, -57, -150);
    private static final BlockPos COLLECTOR_BARREL = COLLECTOR_POST.west(4);
    private static UUID collectorStation;
    private static volatile boolean collectorDelivered;
    private static final VisualFrameProbe COLLECTOR_FRAME = new VisualFrameProbe();
    private static int collectorFrames, collectorSelection;

    private static boolean collectorScene(Minecraft mc) {
        var server = mc.getSingleplayerServer();
        if (collectorFrames++ == 0) server.execute(() -> {
            var player = server.getPlayerList().getPlayer(mc.player.getUUID());
            var level = player.level();
            for (var floor : BlockPos.betweenClosed(COLLECTOR_POST.offset(-6, -1, -3),
                    COLLECTOR_POST.offset(7, -1, 6))) level.setBlock(floor, Blocks.STONE.defaultBlockState(), 3);
            var home = COLLECTOR_POST.north(3).below();
            level.setBlock(home, ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState(), 3);
            ((br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity) level.getBlockEntity(home)).setDimensions(9, 9);
            var worker = net.minecraft.world.entity.EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            worker.setAge(0);
            worker.setInvulnerable(true);
            worker.setNoAi(true);
            worker.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(COLLECTOR_POST.south()));
            level.addFreshEntity(worker);
            check(ResidenceData.get(level).link(level, home, worker).equals("ok"), "Collector visual residence");
            level.setBlock(COLLECTOR_POST, WorkModule.INDUSTRIAL.get().defaultBlockState(), 3);
            player.teleportTo(level, COLLECTOR_POST.getX() + .5, COLLECTOR_POST.getY() + 2,
                    COLLECTOR_POST.getZ() + 5.5, java.util.Set.of(), 180, 20, true);
            var station = ((WorkBlockEntity) level.getBlockEntity(COLLECTOR_POST)).station();
            station.setItem(EmploymentData.PAYMENT, new ItemStack(Items.EMERALD, 10));
            check(Employment.hire(player, station, worker.getUUID(), Profession.COLLECTOR).equals("ok"), "Collector visual hiring");
            collectorStation = station.id;
            level.setBlock(COLLECTOR_BARREL, Blocks.BARREL.defaultBlockState(), 3);
            br.com.kraftcity.logistics.DiscardBinding.begin(player, station);
            br.com.kraftcity.test.ForgeFixtures.rightClickBlock(player, net.minecraft.world.InteractionHand.MAIN_HAND, COLLECTOR_BARREL, new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(COLLECTOR_BARREL),
                            net.minecraft.core.Direction.UP, COLLECTOR_BARREL, false));
            check(br.com.kraftcity.logistics.DiscardBinding.linked(level, station), "Collector visual barrel binding");
            var drop = net.minecraft.world.phys.Vec3.atBottomCenterOf(COLLECTOR_POST.east(5).south());
            var item = new net.minecraft.world.entity.item.ItemEntity(level, drop.x, drop.y, drop.z, new ItemStack(Items.LEATHER, 3));
            item.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            level.addFreshEntity(item);
            worker.setNoAi(false);
        });
        if (collectorFrames % 10 == 0 && !collectorDelivered) server.execute(() -> {
            var player = server.getPlayerList().getPlayer(mc.player.getUUID());
            var level = player.level();
            var barrel = (net.minecraft.world.level.block.entity.BarrelBlockEntity) level.getBlockEntity(COLLECTOR_BARREL);
            if (barrel.countItem(Items.LEATHER) != 3) return;
            var station = EmploymentData.get(level).station(collectorStation);
            check(count(station, Items.LEATHER) == 0 && WorkforceData.get(level).progress(station.worker, Profession.COLLECTOR.id()).xp() == 1,
                    "Collector duplicated delivery or XP");
            WorkBlock.open(player, station);
            collectorDelivered = true;
        });
        check(collectorFrames < 550, "Collector delivery or area selection timed out at " + collectorSelection);
        if (!collectorDelivered || !(mc.screen instanceof WorkScreen screen) || !(mc.player.containerMenu instanceof WorkMenu menu)
                || menu.snapshot == null) return false;
        check(menu.profession == Profession.COLLECTOR && menu.slots.size() == EmploymentData.COMMON + 36,
                "Collector menu slots");
        var choices=mc.screen.children().stream().filter(net.minecraft.client.gui.components.Button.class::isInstance)
            .map(net.minecraft.client.gui.components.Button.class::cast)
            .filter(button->button.getMessage().getString().contains("×")).toList();
        check(choices.stream().map(button->button.getMessage().getString()).toList()
            .equals(List.of("25×25","55×55","75×75","100×100","125×125")),
            "Collector area buttons are incorrect");
        if (collectorSelection == 0) {
            check(menu.snapshot.size() == 25 && choices.get(0).active && choices.stream().skip(1).noneMatch(button -> button.active),
                "Collector started with unlocked higher widths");
            if (!captureReady("visual-collector.png")) return false;
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(mc.player.getUUID());
                var level = player.level();
                var station = EmploymentData.get(level).station(collectorStation);
                WorkforceData.get(level).setProgress(station.worker, Profession.COLLECTOR.id(), 5, 100);
                ((WorkMenu) player.containerMenu).sync(player);
            });
            collectorSelection++;
            return false;
        }
        if (menu.snapshot.level() < 5 || choices.stream().anyMatch(button -> !button.active)) return false;
        int width = IndustrialRules.collectorWidth(collectorSelection - 1);
        if (menu.snapshot.size() != width) return false;
        if (!captureReady("visual-collector-area-" + width + ".png")) return false;
        if (!COLLECTOR_FRAME.check(mc, pixels -> {
            for (int index = 0; index < choices.size(); index++) {
                var button = choices.get(index);
                double scale = mc.getWindow().getGuiScale();
                int x = (int) (screen.screenX(button.getX() + button.getWidth() / 2.0) * scale);
                int y = (int) (screen.screenY(button.getY() - .5) * scale);
                int argb = br.com.kraftcity.client.GeneratedTextures.pixelAbgr(pixels, x, y);
                int rgb = (argb & 255) << 16 | argb & 0x00ff00 | (argb >> 16 & 255);
                boolean selected = rgb == (br.com.kraftcity.client.gui.KraftGui.ACCENT & 0xffffff);
                check(selected == (index == collectorSelection - 1), "Incorrect selected border for collector width " + width);
            }
            return true;
        })) return false;
        if (collectorSelection < choices.size()) {
            var next = choices.get(collectorSelection++);
            double x = screen.screenX(next.getX() + next.getWidth() / 2.0);
            double y = screen.screenY(next.getY() + next.getHeight() / 2.0);
            check(screen.mouseClicked(br.com.kraftcity.test.VisualTestInput.mouse(x, y, 0), false), "Collector area button rejected a real click");
            screen.mouseReleased(br.com.kraftcity.test.VisualTestInput.mouse(x, y, 0));
            return false;
        }
        mc.player.closeContainer();
        System.out.println("COLLECTOR_GRAPHICAL_AREA_SELECTION_PASSED");
        System.out.println("COLLECTOR_GRAPHICAL_DELIVERY_PASSED");
        return true;
    }

    private static boolean collectorSceneDone, discardSceneDone, workshopDone;

    private static boolean waitingForBounds(boolean received,String message){
        if(received){
            boundsWait=0;
            return false;
        }
        check(++boundsWait<80,message);
        bindingDelay++;
        return true;
    }

    private static void herdClick(WorkScreen screen, String label, int button) {
        var widget = herdButtons(screen).stream()
            .filter(candidate -> candidate.getMessage().getString().startsWith(label)).findFirst().orElseThrow();
        double x=screen.screenX(widget.getX()+widget.getWidth()/2.0);
        double y=screen.screenY(widget.getY()+widget.getHeight()/2.0);
        check(screen.mouseClicked(br.com.kraftcity.test.VisualTestInput.mouse(x, y, button), false),"Herd control did not accept mouse button "+button);
        screen.mouseReleased(br.com.kraftcity.test.VisualTestInput.mouse(x, y, button));
    }

    private static List<Button> herdButtons(WorkScreen screen) {
        return screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList();
    }

    private static HerdQuotas.Species testSpecies(int fixture) {
        return fixture == 1 ? HerdQuotas.Species.PARROT : HerdQuotas.Species.GOAT;
    }

    private static void herdArrow(Minecraft mc, WorkScreen screen, boolean next, WorkMenu.HerdPage expected) {
        var clientWindow = mc.getWindow();
        long window = clientWindow.handle();
        GLFW.glfwSetCursorPos(window, clientWindow.getScreenWidth() * .23, clientWindow.getScreenHeight() * .31);
        double[] x = new double[1], y = new double[1];
        GLFW.glfwGetCursorPos(window, x, y);
        double oldX = x[0], oldY = y[0];
        check(Math.abs(oldX - clientWindow.getScreenWidth() / 2.0) > 1, "Cursor fixture remained centered");
        herdClick(screen, next ? "›" : "‹", 0);
        GLFW.glfwGetCursorPos(window, x, y);
        check(mc.screen == screen && screen.getMenu().herdPage() == expected, "Herd page order or screen changed");
        check(x[0] == oldX && y[0] == oldY, "Herd navigation moved the cursor");
    }

    private static boolean overlaps(int x, int y, int width, int height, Button button) {
        return x < button.getX() + button.getWidth() && x + width > button.getX()
            && y < button.getY() + button.getHeight() && y + height > button.getY();
    }

    private static void checkHerdLayout(WorkScreen screen, int activeSlots) {
        var buttons = herdButtons(screen);
        var slots = screen.getMenu().slots.stream().filter(Slot::isActive).toList();
        check(slots.size() == activeSlots, "Unexpected active slots on " + screen.getMenu().herdPage());
        int left = (screen.width - WorkMenu.FARM_WIDTH) / 2, top = (screen.height - WorkMenu.FARM_HEIGHT) / 2;
        for (int i = 0; i < buttons.size(); i++) {
            var button = buttons.get(i);
            check(screen.screenX(button.getX()) >= 0 && screen.screenY(button.getY()) >= 0
                && screen.screenX(button.getX() + button.getWidth()) <= screen.width
                && screen.screenY(button.getY() + button.getHeight()) <= screen.height, "Herd button is off-screen");
            for (int other = i + 1; other < buttons.size(); other++) {
                check(!overlaps(button.getX(), button.getY(), button.getWidth(), button.getHeight(), buttons.get(other)),
                    "Herd buttons overlap: " + button.getMessage().getString());
            }
            for (var slot : slots) {
                check(!overlaps(left + slot.x, top + slot.y, 16, 16, button),
                    "Herd button overlaps a slot: " + button.getMessage().getString());
            }
        }
    }

    private static final Set<String> seenSpecies = new HashSet<>();
    private static int herdWait;
    private static boolean herdPages(Minecraft mc, int fixture, int phase) {
        if (phase < 21 || phase > 58) return true;
        check(mc.screen instanceof WorkScreen, "Herd work screen missing");
        var screen = (WorkScreen) mc.screen;
        var menu = screen.getMenu();
        if (menu.snapshot == null) {
            check(++herdWait < 80, "Herd menu did not synchronize");
            return false;
        }
        String capture = "visual-herd-" + menu.profession.path + "-";
        switch (phase) {
            case 21 -> {
                check(menu.herdPage() == WorkMenu.HerdPage.WORKPLACE, "Establishment must open first");
                checkHerdLayout(screen, EmploymentData.COMMON + 36);
                check(herdButtons(screen).stream().noneMatch(b -> b.getMessage().getString().startsWith("Vaca ")),
                    "Species are still on the establishment page");
                return captureReady(capture + "workplace.png");
            }
            case 24 -> herdArrow(mc, screen, true, WorkMenu.HerdPage.ANIMALS);
            case 26 -> {
                checkHerdLayout(screen, 0);
                return captureReady(capture + "animals.png");
            }
            case 27 -> {
                seenSpecies.clear();
                var allowed = HerdQuotas.species(menu.profession).stream().map(species -> species.label).toList();
                collectHerdLabels(screen, seenSpecies);
                double x = screen.screenX(screen.width / 2.0), y = screen.screenY(screen.height / 2.0);
                while (!seenSpecies.containsAll(allowed) && screen.mouseScrolled(x, y, 0, -1)) {
                    int count = seenSpecies.size();
                    collectHerdLabels(screen, seenSpecies);
                    check(seenSpecies.size() > count, "Herd scrollbar stopped before the last species");
                    checkHerdLayout(screen, 0);
                }
                check(seenSpecies.equals(new HashSet<>(allowed)), "Species shown do not match " + menu.profession);
                for (int i = 0; i < allowed.size(); i++) screen.mouseScrolled(x, y, 0, 1);
            }
            case 29 -> herdClick(screen, "Galinha", 0);
            case 38 -> {
                if (!awaitQuota(menu, HerdQuotas.Species.CHICKEN, 1)) return false;
                herdClick(screen, "Galinha", 1);
            }
            case 49 -> {
                if (!awaitQuota(menu, HerdQuotas.Species.CHICKEN, 0)) return false;
                if (fixture == 1) screen.mouseScrolled(screen.screenX(screen.width / 2.0), screen.screenY(screen.height / 2.0), 0, -1);
                herdClick(screen, testSpecies(fixture).label, 0);
                System.out.println("HERD_" + menu.profession.name() + "_MOUSE_BUTTONS_PASSED");
            }
            case 52 -> {
                if (!awaitQuota(menu, testSpecies(fixture), 1)) return false;
                herdArrow(mc, screen, true, WorkMenu.HerdPage.WORKER);
            }
            case 54 -> {
                checkHerdLayout(screen, 36 + (fixture == 1 ? 4 : 2));
                check(herdButtons(screen).stream().anyMatch(b -> b.getMessage().getString().equals("Aparência")),
                    "Contracted worker controls are missing");
                if (!captureReady(capture + "worker.png")) return false;
            }
            case 57 -> herdArrow(mc, screen, false, WorkMenu.HerdPage.ANIMALS);
            case 58 -> {
                herdArrow(mc, screen, false, WorkMenu.HerdPage.WORKPLACE);
                System.out.println("HERD_" + menu.profession.name() + "_PAGES_PASSED");
            }
        }
        return true;
    }

    private static void collectHerdLabels(WorkScreen screen, Set<String> seen) {
        for (var button : herdButtons(screen)) {
            String label = button.getMessage().getString();
            int lastSpace = label.lastIndexOf(' ');
            if (lastSpace >= 0) seen.add(label.substring(0, lastSpace));
        }
    }

    private static boolean awaitQuota(WorkMenu menu, HerdQuotas.Species species, int count) {
        if (HerdQuotas.configured(menu.snapshot.herdQuotas(), species) == count) {
            herdWait = 0;
            return true;
        }
        check(++herdWait < 80, "Server did not synchronize the quota for " + species.label);
        return false;
    }

    private static void verifyHerdSettings(ServerLevel level, int fixture) {
        var saved = station(level, fixture);
        check(saved.active && saved.profession == Profession.values()[fixture] && saved.worker != null
            && ResidenceData.get(level).owner(saved.worker) != null, "Herd worker or residence was lost");
        check(IndustrialRules.size(level, saved) == 7 && WorkforceData.get(level).progress(saved.worker, saved.profession.id()).level() == 1,
            "Herd area or level was lost");
        check(HerdQuotas.configured(saved, HerdQuotas.Species.COW) == 1
            && HerdQuotas.configured(saved, HerdQuotas.Species.CHICKEN) == 0
            && HerdQuotas.configured(saved, testSpecies(fixture)) == 1, "Saved herd controls were not restored");
        System.out.println("HERD_" + saved.profession.name() + "_PAGES_WORLD_RESTART_PASSED");
    }

    private static int herdFixture = 1, herdPhase;
    private static volatile boolean herdRestored;

    public static void herdPagesOnly(Minecraft mc, boolean restore) {
        if (restore) {
            if (herdPhase++ == 0) {
                var server = mc.getSingleplayerServer();
                server.execute(() -> {
                    var level = server.overworld();
                    for (int fixture : new int[]{1, 4}) {
                        level.getChunkAt(post(fixture));
                        verifyHerdSettings(level, fixture);
                    }
                    herdRestored = true;
                });
            }
            if (herdRestored) mc.stop();
            check(herdPhase < 200, "Herd checks did not finish after reopening");
            return;
        }
        if (mc.screen != null && !(mc.screen instanceof WorkScreen)) return;
        if (!prepareFixture(mc, herdFixture) || !herdPages(mc, herdFixture, herdPhase)) return;
        if (++herdPhase > 60) {
            mc.player.closeContainer();
            if (herdFixture == 4) mc.stop();
            else {
                herdFixture = 4;
                herdPhase = 0;
            }
        }
    }

    public static void tick(Minecraft mc,int ticks){
        int elapsed=ticks-1120-bindingDelay;if(elapsed<0)return;int i=elapsed/70,phase=elapsed%70;
        if(i<6){
            if(i==0&&!bindingFlow(mc,phase)){
                check(++bindingDelay<160,"Discard binding UI timed out during phase "+phase);
                return;
            }
            if (phase == 0 && !prepareFixture(mc, i)) {
                bindingDelay++;
                return;
            }
            if(phase==45){
                check(mc.screen instanceof WorkScreen&&mc.player.containerMenu instanceof WorkMenu,"Industry menu missing");
                var menu=(WorkMenu)mc.player.containerMenu;
                int slots=switch(menu.profession){
                    case FARMER,BEEKEEPER->66;
                    case BUTCHER->67;
                    case SHEPHERD,BREEDER->65;
                    case WOLF_TRAINER->64;
                    default->68;
                };
                check(menu.slots.size()==slots-9&&menu.snapshot!=null,"Industry menu not synchronized for "+menu.profession);
            }
            if ((i == 1 || i == 4) && !herdPages(mc, i, phase)) {
                bindingDelay++;
                return;
            }
            if(i==0&&phase==35){
                var menu=(WorkMenu)mc.player.containerMenu;
                check(menu.snapshot.level()==2&&menu.snapshot.size()==5,"Lv2 changed the active area");
                var buttons=mc.screen.children().stream().filter(w->w instanceof net.minecraft.client.gui.components.Button)
                    .map(w->(net.minecraft.client.gui.components.Button)w).toList();
                check(buttons.stream().anyMatch(button->button.getMessage().getString().equals("9×9")&&!button.active),"Lv2 unlocked 9×9");
                var seven=buttons.stream().filter(button->button.getMessage().getString().equals("7×7")).findFirst().orElseThrow();
                check(seven.active,"Lv2 did not unlock 7×7");
                seven.onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
            }
            if(phase==((i==1||i==4)?61:50))Screenshot.grab(new File("../build"),"visual-industry-"+Profession.values()[i].path+".png",mc.getMainRenderTarget(), 1, message->{});
            if(i==5&&phase==52){
                var menu=(WorkMenu)mc.player.containerMenu;
                check(menu.snapshot.size()==11&&menu.snapshot.level()==1,"Apiary client did not receive its new initial area");
                var sizes=mc.screen.children().stream().filter(net.minecraft.client.gui.components.Button.class::isInstance)
                    .map(net.minecraft.client.gui.components.Button.class::cast)
                    .filter(button->button.getMessage().getString().contains("×")).toList();
                check(sizes.stream().map(button->button.getMessage().getString()).toList()
                    .equals(List.of("11×11×7","13×13×7","15×15×7","17×17×7","19×19×7"))
                    &&sizes.get(0).active&&sizes.stream().skip(1).noneMatch(button->button.active),"Apiary width options desynchronized");
                press(mc,"›");
                check(menu.slots.stream().noneMatch(net.minecraft.world.inventory.Slot::isActive),"Apiary settings exposed stock slots");
            }
            if(i==5&&phase==54)Screenshot.grab(new File("../build"),"visual-apiary-settings.png",mc.getMainRenderTarget(), 1, message->{});
            if(i==5&&phase==55){
                var menu=(WorkMenu)mc.player.containerMenu;
                press(mc,"‹");
                check(menu.slots.stream().allMatch(net.minecraft.world.inventory.Slot::isActive)
                    &&menu.getSlot(EmploymentData.COMMON).getItem().getItem() instanceof net.minecraft.world.item.ShearsItem,"Apiary tools lost after page switch");
                System.out.println("APIARY_TWO_PAGES_PASSED");
            }
            if(i==0&&phase==51){
                if(waitingForBounds(((WorkMenu)mc.player.containerMenu).snapshot.size()==7
                    &&bounds().stream().anyMatch(b->b.pos().equals(post(0))&&b.size()==7&&b.farmer()),
                    "Selected 7×7 area did not synchronize"))return;
                System.out.println("FARMER_MANUAL_AREA_SELECTION_PASSED");toggle(mc);
            }
            if(i==0&&phase==56){
                if (br.com.kraftcity.employment.client.LimitRenderer.mode(post(0))
                        != br.com.kraftcity.logistics.LimitViews.Mode.DETECTION
                        || !PaletteVisualCheck.captureReady(mc,"industrial-detection",0xC8CCD2)) {
                    bindingDelay++;
                    return;
                }
                toggle(mc);
            }
            if(i==0&&phase==59){
                if (br.com.kraftcity.employment.client.LimitRenderer.mode(post(0))
                        != br.com.kraftcity.logistics.LimitViews.Mode.OFF
                        || !PaletteVisualCheck.captureReady(mc,"industrial-off",0x174C2E)) {
                    bindingDelay++;
                    return;
                }
                blueBoundsCleared=true;
                toggle(mc);
            }
            if(i==0&&phase==62){
                if(waitingForBounds(blueBoundsCleared&&((WorkMenu)mc.player.containerMenu).snapshot.preview()
                    &&bounds().stream().anyMatch(b->b.pos().equals(post(0))),"Blue toggle did not synchronize"))return;
                if(!PaletteVisualCheck.captureReady(mc,"industrial-on",0x3679AD)){
                    bindingDelay++;
                    return;
                }
            }
            if(phase==63)mc.player.closeContainer();
            if(i==0&&phase==64)Screenshot.grab(new File("../build"),"visual-farmer-hoe.png",mc.getMainRenderTarget(), 1, message->{});
            if(i==0&&phase==65)mc.getSingleplayerServer().execute(()->{
                var player=mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());var pos=post(0);
                player.teleportTo(player.level(),pos.getX()+7.5,pos.getY()+4,pos.getZ()+7.5, java.util.Set.of(),135F,35F, true);
            });
            if(i==0&&phase==69){
                if(waitingForBounds(bounds().stream().anyMatch(b->b.pos().equals(post(0))),"Blue toggle on missing"))return;
                Screenshot.grab(new File("../build"),"visual-industry-blue-limits.png",mc.getMainRenderTarget(), 1, message->{});
                System.out.println("INDUSTRY_BLUE_LIMITS_PASSED");
            }
        }
        if(elapsed==420&&!collectorSceneDone){
            collectorSceneDone=collectorScene(mc);
            if(!collectorSceneDone){bindingDelay++;return;}
        }
        if(elapsed==425)mc.getSingleplayerServer().execute(()->{
            var l=mc.getSingleplayerServer().overworld();
            var original=(br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)l.getBlockEntity(new BlockPos(1,-58,8));
            for(int slot=0;slot<10;slot++)check(original.getItem(slot).getCount()==slot+1,"Original stacks changed during industrial scenes");
            if(arcaneBlock()!=null){
                var s=station(l,0);
                var player=l.getServer().getPlayerList().getPlayer(mc.player.getUUID());
                var target=post(0).south().east();
                var tile=l.getBlockEntity(target);
                try{
                    check(tile.getClass().getField("openers").getInt(tile)==0,"Arcane lid was left open");
                }catch(ReflectiveOperationException ex){throw new IllegalStateException(ex);}
                br.com.kraftcity.logistics.DiscardBinding.begin(player,s);
                br.com.kraftcity.test.ForgeFixtures.rightClickBlock(player, net.minecraft.world.InteractionHand.MAIN_HAND, target, new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(target),
                        net.minecraft.core.Direction.UP,target,false));
                check(br.com.kraftcity.logistics.DiscardBinding.linked(l,s),"Arcane rebind after unlink failed");
                s.industry.store("visual_arcane_owner", net.minecraft.core.UUIDUtil.CODEC,player.getUUID());
                s.setChanged();
            }
            br.com.kraftcity.test.ForgeFixtures.setDayTime(l, 13001);EmploymentVisualCheck.restoreNightFixture(l);
            for(var id:ids.values()){var s=EmploymentData.get(l).station(id);s.industry.putString("visual_test","six_jobs_passed");s.setChanged();}
        });
        if(elapsed==427&&!wolfRestVerified){
            wolfRestVerified=WolfRestVisualCheck.tick(mc);
            if(!wolfRestVerified){bindingDelay++;return;}
        }
        if(elapsed>=450){
            if(!workshopDone){workshopDone=WorkshopVisualCheck.tick(mc);return;}
            if(!farmerSceneDone){farmerSceneDone=FarmerVisualCheck.tick(mc);return;}
            if(!discardSceneDone){discardSceneDone=DiscardBindingVisualCheck.tick(mc);return;}
            CommerceVisualCheck.tick(mc,ticks);
        }
    }
    public static void verifyRestore(ServerLevel l){
        WorkshopVisualCheck.verifyRestore(l);
        DiscardBindingVisualCheck.verifyRestore(l);
        WolfRestVisualCheck.verifyRestore(l);
        for(int i=0;i<6;i++){
            var s=station(l,i);check(s!=null&&s.active&&s.worker!=null&&s.profession==Profession.values()[i]&&s.industry.getStringOr("visual_test", "").equals("six_jobs_passed"),"Industry post state lost #"+i);
            var progress=WorkforceData.get(l).progress(s.worker,s.profession.id());
            check(i==1?progress.xp()==0:progress.xp()>=1,"Industry progression lost #"+i);
            if(i==0)check(count(s,Items.WHEAT)>0&&s.getItem(30).is(Items.WATER_BUCKET)
                &&IndustrialRules.size(l,s)==7,"Farmer production, water or selected area lost");
            if(i==1){
                check(count(s,Items.BUCKET)==1&&count(s,Items.MILK_BUCKET)==0&&IndustrialRules.size(l,s)==7
                    &&IndustrialWork.area(l,s).getYsize()==5,"Butcher legacy bucket or area lost");
                var herd=s.industry.getListOrEmpty("butcher_herd");
                check(herd.size()==1&&herd.getCompoundOrEmpty(0).read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(s.industry.read("visual_herd_cow", net.minecraft.core.UUIDUtil.CODEC).orElseThrow()),
                    "Butcher herd registration lost");
                System.out.println("BUTCHER_HERD_WORLD_RESTART_PASSED");
            }
            if(i==2)check(count(s,br.com.kraftcity.test.ForgeFixtures.wool(net.minecraft.world.item.DyeColor.WHITE).asItem())>0&&s.getItem(27).is(Items.SHEARS)
                &&s.getItem(27).getDamageValue()>0,"Shepherd output or worn vanilla shears lost");
            if(i==3)check(count(s,Items.COD)+count(s,Items.SALMON)+count(s,Items.TROPICAL_FISH)+count(s,Items.PUFFERFISH)>0
                &&s.getItem(27).is(IndustrialTools.RODS.get(IndustrialTools.STONE).get())&&s.getItem(27).getDamageValue()>0,"Fish output or worn stone rod lost");
            if(i==4)check(count(s,Items.MILK_BUCKET)==1,"Breeder milk was lost");
            if(i==1||i==4) verifyHerdSettings(l, i);
            if(i==5){
                check(count(s,Items.HONEY_BOTTLE)>0,"Honey output lost");
                check(IndustrialRules.size(l,s)==11&&IndustrialWork.area(l,s).getYsize()==7,"Selected apiary volume lost");
                check(s.industry.getCompoundOrEmpty("apiary_bees").size()==1
                    &&s.industry.getListOrEmpty("apiary_hives").size()==1,"Apiary bonds lost");
                var pending=(net.minecraft.world.level.block.entity.BeehiveBlockEntity)l.getBlockEntity(s.pos.east().above());
                check(pending!=null&&pending.getOccupantCount()==2
                        &&pending.getBlockState().getValue(BeehiveBlock.HONEY_LEVEL)==5
                        &&count(s,Items.HONEY_BOTTLE)==1,"Pending wild occupant or honey changed across restart");
                System.out.println("APIARY_STORED_WILD_RESTART_PASSED");
                System.out.println("APIARY_WORLD_RESTART_PASSED");
            }
        }
        if(arcaneBlock()!=null){
            var s=station(l,0);
            check(br.com.kraftcity.logistics.DiscardBinding.linked(l,s),"Arcane link lost after reopening");
            var player=l.getServer().getPlayerList().getPlayer(s.industry.read("visual_arcane_owner", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
            var tile=l.getBlockEntity(post(0).south().east(2));
            var menu=((net.minecraft.world.MenuProvider)tile).createMenu(0,player.getInventory(),player);
            check(menu.slots.stream().anyMatch(slot->slot.getItem().is(Items.COBBLESTONE)&&slot.getItem().getCount()==4),
                "Reopened Arcane alias lost its original stock");
            menu.removed(player);
            System.out.println("FARMER_ARCANE_RESTART_PASSED");
        }
        var collector = ((WorkBlockEntity) l.getBlockEntity(COLLECTOR_POST)).station();
        var barrel = (net.minecraft.world.level.block.entity.BarrelBlockEntity) l.getBlockEntity(COLLECTOR_BARREL);
        check(collector.profession == Profession.COLLECTOR && collector.worker != null
                && IndustrialRules.size(l, collector) == 125
                && br.com.kraftcity.logistics.DiscardBinding.linked(l, collector)
                && barrel.countItem(Items.LEATHER) == 3, "Collector link, worker or delivery lost after restart");
        System.out.println("COLLECTOR_WORLD_RESTART_PASSED");
        FarmerVisualCheck.verifyRestore(l);
        System.out.println("INDUSTRY_SIX_JOBS_WORLD_RESTART_PASSED");
    }
    private IndustryVisualCheck(){}
}
