package br.com.kraftcity.test;

import br.com.kraftcity.employment.*;
import br.com.kraftcity.industry.*;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.VillagerResidenceEvents;
import br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.io.File;
import java.util.List;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.properties.BedPart;

@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid="residenciasaldeoes",value=net.minecraftforge.api.distmarker.Dist.CLIENT)
public final class FarmerVisualCheck {
    private static int restoredSleepTicks;
    private static volatile boolean restoredSleeping;
    private static boolean restoredEnderVerified;
    private static long restoredSceneArrival;
    private static long restoredFarmersReady = -1;
    // This scenario has its own containers and neighbors, away from the GameTest grid.
    private static final BlockPos POST=new BlockPos(79,-61,-120);
    private static final BlockPos HOME=POST.offset(-7,0,-1);
    private static final BlockPos BED=HOME.east(3).above();
    private static final BlockPos CHEST=POST.offset(-5,1,4);
    private static final BlockPos CANE=POST.offset(2,1,1);
    private static final BlockPos STEM=POST.offset(-1,1,1);
    private static final BlockPos FRUIT=STEM.south();
    private static final BlockPos JUMP=POST.offset(-2,1,1);
    private static final BlockPos CHANNEL=POST.offset(4,0,2);
    private static final BlockPos FORGE_CHEST=POST.offset(4,1,-4);
    private static final BlockPos FORGE_ALIAS=FORGE_CHEST.north(2);
    private static final BlockPos COMPANION_CHEST=POST.offset(-6,1,-5);
    private static final BlockPos ENDER_ALIAS=POST.offset(-6,1,-4);
    private static net.minecraftforge.items.ItemStackHandler forgeStorage;
    private static final BlockPos CARROTS=POST.offset(-2,1,-1);
    private static final BlockPos POTATOES=POST.offset(2,1,0);
    private static final List<BlockPos> ROW=List.of(POST.offset(-2,1,-2),POST.offset(-1,1,-2),POST.offset(0,1,-2),POST.offset(2,1,-2),POST.offset(2,1,-1),POST.offset(1,1,-1));
    private static volatile int stage;
    private static volatile String progressDetail="",serverFailure;
    private static UUID worker,visitor,pursuer,closingDrop;
    private static double escapeStart;
    private static net.minecraft.world.phys.Vec3 barrelDeparture;
    private static long sleepObserved;
    private static final List<UUID> companions=new ArrayList<>();
    private static boolean canePlanted,sawLooseCane,sawJump,seenPhysicalDeposit,visitorLeft;
    private static int ticks;
    private static int capturedStage=-1,visibleStage=-1,stageTicks;
    private static long nightStarted;
    private static int recordedPlots;
    private FarmerVisualCheck(){}

    private static EmploymentData.Station station(ServerLevel l){
        return ((WorkBlockEntity)l.getBlockEntity(POST)).station();
    }

    private static void check(boolean value,String reason){
        if(!value)throw new IllegalStateException("Farmer visual: "+reason);
    }

    private static void setup(ServerPlayer p){
        var l=p.level();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(l, 1000);
        l.getServer().setWeatherParameters(10000,0,false,false);
        for(int x=-11;x<=9;x++)for(int z=-7;z<=7;z++){
            for(int y=-2;y<=0;y++)l.setBlock(POST.offset(x,y,z),Blocks.STONE.defaultBlockState(),3);
            for(int y=1;y<=4;y++)l.setBlock(POST.offset(x,y,z),Blocks.AIR.defaultBlockState(),3);
        }
        // Continuous terrain at the flat world's walking elevation. The farm
        // and home share a fenced compound with all work targets accessible.
        for(int x=-11;x<=9;x++)for(int z=-7;z<=7;z++){
            if(x==-11||x==9||z==-7||z==7)l.setBlock(POST.offset(x,1,z),Blocks.OAK_FENCE.defaultBlockState(),3);
        }
        ResidenceData.get(l).unlinkAll(l,l.dimension(),HOME);
        l.getEntitiesOfClass(Villager.class,AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(HOME)).inflate(7)).forEach(Villager::discard);
        l.setBlock(HOME,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState(),3);
        check(((ResidentialAnchorBlockEntity)l.getBlockEntity(HOME)).setDimensions(11, 11),"home size configuration");
        for(int i=0;i<ROW.size();i++){
            var soil=i%2==0?Blocks.DIRT.defaultBlockState():Blocks.FARMLAND.defaultBlockState().setValue(FarmlandBlock.MOISTURE,7);
            l.setBlock(ROW.get(i).below(),soil,3);
        }
        var v=net.minecraft.world.entity.EntityTypes.VILLAGER.create(l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        v.setAge(0);v.setInvulnerable(true);
        v.setPos(POST.getX()+1.5,POST.getY()+1,POST.getZ()+2.5);
        l.addFreshEntity(v);
        check(ResidenceData.get(l).link(l,HOME,v).equals("ok"),"residential link");
        l.setBlock(POST,WorkModule.INDUSTRIAL.get().defaultBlockState(),3);
        var s=station(l);
        p.teleportTo(l,POST.getX()+.5,POST.getY()+1,POST.getZ()+3.5, java.util.Set.of(),180,18, true);
        s.setItem(31,new ItemStack(Items.EMERALD,10));
        check(Employment.hire(p,s,v.getUUID(),Profession.FARMER).equals("ok"),"hire");
        worker=v.getUUID();
        s.setItem(27,new ItemStack(Items.IRON_HOE));s.setItem(30,new ItemStack(Items.WATER_BUCKET));
        s.setItem(0,new ItemStack(Items.WHEAT_SEEDS,ROW.size()));
        s.setItem(1,new ItemStack(Items.SUGAR_CANE));
        l.setBlock(CANE.below(),Blocks.SAND.defaultBlockState(),3);
        l.setBlock(CANE.below().south(),Blocks.WATER.defaultBlockState(),3);
        var guest=net.minecraft.world.entity.EntityTypes.VILLAGER.create(l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        guest.setPos(POST.getX()+.5,POST.getY()+1,POST.getZ()-1.5);
        l.addFreshEntity(guest);
        visitor=guest.getUUID();
        s.industry.putBoolean("preview",true);
        s.setChanged();
        IndustryNetwork.sendBounds(p);
        stage=1;
    }

    private static void bindDiscard(ServerPlayer player,EmploymentData.Station station,BlockPos chest) {
        var hand=net.minecraft.world.InteractionHand.MAIN_HAND;
        br.com.kraftcity.logistics.DiscardBinding.begin(player,station);
        var event=net.minecraftforge.common.ForgeHooks.onRightClickBlock(player,hand,chest,
            new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(chest),Direction.UP,chest,false));
        check(event.isCanceled()&&br.com.kraftcity.logistics.DiscardBinding.linked(player.level(),station),
            "explicit discard binding did not register at "+chest);
    }

    private static void progress(ServerPlayer p){
        var l=p.level();var s=station(l);
        if(!(l.getEntity(worker) instanceof Villager v))return;
        if(stage==1){
            if(!canePlanted){
                if(!l.getBlockState(CANE).is(Blocks.SUGAR_CANE)){
                    for(var at:ROW)check(l.getBlockState(at).isAir(),"main zigzag started before irrigated cane");
                    return;
                }
                check(s.getItem(1).isEmpty(),"planting did not cost one cane");
                canePlanted=true;
            }
            if(l.getEntity(visitor) instanceof Villager guest){
                if(!IndustrialWork.area(l,s).contains(guest.position().add(0,.125,0))){
                    visitorLeft=true;
                    guest.discard();
                }
            }
            boolean previous=true;
            for(var at:ROW){
                boolean planted=l.getBlockState(at).is(Blocks.WHEAT);
                check(!planted||previous,"new crops skipped a reachable zigzag position");
                previous=planted;
            }
            while(recordedPlots<ROW.size()&&l.getBlockState(ROW.get(recordedPlots)).is(Blocks.WHEAT)){
                System.out.println("FARMER_ZIGZAG_PLOT "+(++recordedPlots)+" "+ROW.get(recordedPlots-1));
            }
            if(!previous||!visitorLeft)return;
            System.out.println("FARMER_MIXED_SOIL_ZIGZAG_PASSED");
            l.setBlock(ROW.get(0),Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE,7),3);
            s.setItem(0,new ItemStack(Items.WHEAT_SEEDS));
            for(int height=1;height<3;height++)l.setBlock(CANE.above(height),Blocks.SUGAR_CANE.defaultBlockState(),3);
            l.setBlock(STEM.below(),Blocks.FARMLAND.defaultBlockState(),3);
            l.setBlock(FRUIT.below(),Blocks.DIRT.defaultBlockState(),3);
            l.setBlock(FRUIT,Blocks.PUMPKIN.defaultBlockState(),3);
            l.setBlock(STEM,Blocks.ATTACHED_PUMPKIN_STEM.defaultBlockState().setValue(AttachedStemBlock.FACING,Direction.SOUTH),3);
            stage=2;
        }else if(stage==2){
            sawLooseCane|=!l.getEntitiesOfClass(ItemEntity.class,AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(CANE)).inflate(2,3,2),e->e.getItem().is(Items.SUGAR_CANE)).isEmpty();
            progressDetail="worker="+v.blockPosition()+" cane="+l.getBlockState(CANE.above()).getBlock()
                +" fruit="+l.getBlockState(FRUIT).getBlock()+" storedCane="+s.countItem(Items.SUGAR_CANE)
                +" loose="+sawLooseCane+" navigation="+v.getNavigation().getTargetPos()
                +" homeReturn="+v.getPersistentData().getBooleanOr("residenciasaldeoes_home_return_forced", false)
                +" delivery="+v.getPersistentData().contains("residenciasaldeoes_emerald_transfer")+" day="+l.getOverworldClockTime();
            if(!l.getBlockState(CANE.above()).isAir()||!l.getBlockState(FRUIT).isAir()||s.countItem(Items.SUGAR_CANE)!=2)return;
            if(l.getBlockState(ROW.get(0)).getValue(CropBlock.AGE)==7)return;
            for(var at:ROW)check(l.getBlockState(at).is(Blocks.WHEAT)&&l.getBlockState(at.below()).is(Blocks.FARMLAND),"crop or soil damaged beside the harvest");
            check(canePlanted&&sawLooseCane&&l.getBlockState(CANE).is(Blocks.SUGAR_CANE),"missing cane planting/world pickup/base");
            check(l.getBlockState(STEM).is(Blocks.PUMPKIN_STEM),"pumpkin stem was removed: "+l.getBlockState(STEM));
            l.setBlock(CARROTS.below(),Blocks.FARMLAND.defaultBlockState(),3);
            l.setBlock(POTATOES.below(),Blocks.FARMLAND.defaultBlockState(),3);
            l.setBlock(CARROTS,((CropBlock)Blocks.CARROTS).getStateForAge(7),3);
            l.setBlock(POTATOES,((CropBlock)Blocks.POTATOES).getStateForAge(7),3);
            s.setItem(2,new ItemStack(Items.CARROT));
            s.setItem(3,new ItemStack(Items.POTATO));
            // Block a standing cell without placing a solid block directly over the crop.
            l.setBlock(CARROTS.above(),Blocks.STONE.defaultBlockState(),3);
            p.teleportTo(l,POST.getX()-3.5,POST.getY()+2,POST.getZ()+.5, java.util.Set.of(),-90,25, true);
            stage=6;
        }else if(stage==6){
            progressDetail="worker="+v.blockPosition()+" carrots="+l.getBlockState(CARROTS)
                +" potatoes="+l.getBlockState(POTATOES)+" visitorLeft="+visitorLeft;
            if(l.getBlockState(POTATOES).getValue(CropBlock.AGE)==7)return;
            check(l.getBlockState(CARROTS).getValue(CropBlock.AGE)==7,"blocked carrot was harvested");
            l.setBlock(CARROTS.above(),Blocks.AIR.defaultBlockState(),3);
            stage=7;
        }else if(stage==7){
            if(l.getBlockState(CARROTS).getValue(CropBlock.AGE)==7)return;
            for(var at:ROW)check(l.getBlockState(at).is(Blocks.WHEAT)&&l.getBlockState(at.below()).is(Blocks.FARMLAND),
                "carrot or potato harvest damaged neighboring wheat");
            System.out.println("FARMER_VISITOR_EXIT_AND_BLOCKED_ROUTE_RECOVERY_PASSED");
            var mature=Blocks.PUMPKIN_STEM.defaultBlockState().setValue(StemBlock.AGE,7);
            l.setBlock(STEM,mature,3);
            l.setBlock(FRUIT.below(),Blocks.STONE.defaultBlockState(),3);
            l.setBlock(JUMP.below(),Blocks.FARMLAND.defaultBlockState(),3);
            l.setBlock(JUMP,Blocks.AIR.defaultBlockState(),3);
            stage=5;
        }else if(stage==5){
            progressDetail="worker="+v.blockPosition()+" fruit space="+l.getBlockState(JUMP)
                +" soil="+l.getBlockState(JUMP.below())+" jump="+sawJump;
            if(v.getY()>JUMP.getY()+.3&&Math.abs(v.getX()-(JUMP.getX()+.5))<.6&&Math.abs(v.getZ()-(JUMP.getZ()+.5))<.6)sawJump=true;
            if(!sawJump||!v.onGround()||!l.getBlockState(JUMP).isAir()||!l.getBlockState(JUMP.below()).is(Blocks.DIRT))return;
            check(l.getBlockState(STEM).is(Blocks.PUMPKIN_STEM)||l.getBlockState(STEM).is(Blocks.ATTACHED_PUMPKIN_STEM),"fruit-space work damaged stem");
            l.setBlock(CHEST,Blocks.BARREL.defaultBlockState(),3);
            l.setBlock(CHEST.east(),Blocks.STONE.defaultBlockState(),3);
            l.setBlock(CHEST.east().above(),Blocks.STONE.defaultBlockState(),3);
            for(int i=0;i<2;i++){
                var post=POST.offset(i==0?-3:3,0,-4);
                var companion=net.minecraft.world.entity.EntityTypes.VILLAGER.create(l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                companion.setPos(post.getX()+.5,post.getY()+1,post.getZ()+.5);
                companion.setAge(0);
                l.addFreshEntity(companion);
                check(ResidenceData.get(l).link(l,HOME,companion).equals("ok"),"companion residence");
                l.setBlock(post,WorkModule.PROFESSIONAL.get(Profession.FARMER).get().defaultBlockState(),3);
                var job=((WorkBlockEntity)l.getBlockEntity(post)).station();
                var employer=br.com.kraftcity.compat.WorkerActor.get(l,
                    new com.mojang.authlib.GameProfile(UUID.randomUUID(),"FarmSleepTest"));
                employer.setPos(companion.getX(),companion.getY(),companion.getZ());
                job.setItem(31,new ItemStack(Items.EMERALD,10));
                check(Employment.hire(employer,job,companion.getUUID(),Profession.FARMER).equals("ok"),"companion hire");
                companions.add(companion.getUUID());
                if(i==1){
                    l.setBlock(FORGE_CHEST,Blocks.BEACON.defaultBlockState(),3);
                    l.setBlock(FORGE_ALIAS,Blocks.BEACON.defaultBlockState(),3);
                    check(forgeStorage!=null,"missing test capability");
                    forgeStorage.setStackInSlot(0,new ItemStack(Items.CARROT,62));
                    job.setItem(0,new ItemStack(Items.CARROT,15));
                    job.setItem(1,new ItemStack(Items.STICK,2));
                    bindDiscard(p,job,FORGE_CHEST);
                }else{
                    l.setBlock(COMPANION_CHEST,Blocks.ENDER_CHEST.defaultBlockState(),3);
                    var offered=new int[27];offered[0]=3;
                    job.setItem(0,new ItemStack(Items.COBBLESTONE,3));
                    check(!br.com.kraftcity.logistics.DiscardChests.accepts(l,job,companion,COMPANION_CHEST,offered),
                        "personal Ender chest accepted items before consent");
                    bindDiscard(p,job,COMPANION_CHEST);
                    l.setBlock(ENDER_ALIAS,Blocks.ENDER_CHEST.defaultBlockState(),3);
                    bindDiscard(p,s,ENDER_ALIAS);
                    var mainOffer=new int[27];
                    int sampleSlot=EmploymentData.COMMON-1;
                    s.setItem(sampleSlot,new ItemStack(Items.COBBLESTONE,3));
                    mainOffer[sampleSlot]=3;
                    var ender=p.getEnderChestInventory();
                    for(int slot=1;slot<ender.getContainerSize();slot++)ender.setItem(slot,new ItemStack(Items.DEEPSLATE,64));
                    ender.setItem(0,new ItemStack(Items.COBBLESTONE,62));
                    check(br.com.kraftcity.logistics.DiscardChests.accepts(l,job,companion,COMPANION_CHEST,offered)
                        &&br.com.kraftcity.logistics.DiscardChests.accepts(l,s,v,ENDER_ALIAS,mainOffer),
                        "authorized Ender chests did not share the owner's inventory");
                    br.com.kraftcity.logistics.DiscardBinding.unlink(p,s);
                    check(!br.com.kraftcity.logistics.DiscardChests.accepts(l,s,v,ENDER_ALIAS,mainOffer),
                        "an unlinked farmer retained access to the personal inventory");
                    s.setItem(sampleSlot,ItemStack.EMPTY);
                }
                var head=BED.south(i==0?-2:2);
                var state=Blocks.BED.pick(net.minecraft.world.item.DyeColor.RED).defaultBlockState().setValue(BedBlock.FACING,Direction.EAST);
                l.setBlock(head.west(),state.setValue(BedBlock.PART,BedPart.FOOT),3);
                l.setBlock(head,state.setValue(BedBlock.PART,BedPart.HEAD),3);
            }
            var far=POST.east(8).above();
            l.setBlock(far,Blocks.BARREL.defaultBlockState(),3);
            br.com.kraftcity.logistics.DiscardBinding.begin(p,s);
            net.minecraftforge.common.ForgeHooks.onRightClickBlock(p,net.minecraft.world.InteractionHand.MAIN_HAND,far,
                new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(far),Direction.UP,far,false));
            check(!br.com.kraftcity.logistics.DiscardBinding.linked(l,s),"accepted a barrel six blocks outside the work area");
            l.removeBlock(far,false);
            bindDiscard(p,s,CHEST);
            var foot=BED.west();
            var bed=Blocks.BED.pick(net.minecraft.world.item.DyeColor.RED).defaultBlockState().setValue(BedBlock.FACING,Direction.EAST);
            l.setBlock(foot,bed.setValue(BedBlock.PART,BedPart.FOOT),3);
            l.setBlock(foot.east(),bed.setValue(BedBlock.PART,BedPart.HEAD),3);
            // Keep the top of the mattress out of the standing navigation graph.
            // The side aisle remains clear and is inside the residence.
            l.setBlock(foot.above(2),Blocks.STONE.defaultBlockState(),3);
            l.setBlock(foot.east().above(2),Blocks.STONE.defaultBlockState(),3);
            // The fenced head leaves the south aisle as the side approach from
            // the return route. The worker must still walk there to use the bed.
            l.setBlock(BED.east(),Blocks.OAK_FENCE.defaultBlockState(),3);
            var homes=ResidenceData.get(l);
            check(homes.reserveBed(worker,l.dimension(),HOME,BED),"main worker bed reservation");
            for(int offset=0;offset<3;offset++)l.setBlock(CHANNEL.south(offset),Blocks.AIR.defaultBlockState(),3);
            l.setBlock(CHANNEL,Blocks.WATER.defaultBlockState(),3);
            p.teleportTo(l,CHANNEL.getX()+.5,CHANNEL.getY()+3,CHANNEL.getZ()+5, java.util.Set.of(),180,25, true);
            stage=8;
        }else if(stage==8){
            if(!l.getFluidState(CHANNEL.south(2)).is(net.minecraft.tags.FluidTags.WATER))return;
            var channel=CHANNEL.south();
            v.setPos(channel.getX()+.5,channel.getY()+.05,channel.getZ()+.5);
            var dropAt=POST.offset(-1,1,2);
            var drop=new ItemEntity(l,dropAt.getX()+.5,dropAt.getY()+.1,dropAt.getZ()+.5,new ItemStack(Items.BEETROOT,6));
            drop.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            drop.setDefaultPickUpDelay();
            l.addFreshEntity(drop);
            closingDrop=drop.getUUID();
            for(int slot=0;slot<EmploymentData.COMMON;slot++){
                if(s.getItem(slot).is(Items.CARROT))s.removeItemNoUpdate(slot);
            }
            check(IndustrialWork.insert(s,new ItemStack(Items.CARROT,15),true),"could not stage 15 carrots");
            br.com.kraftcity.test.ForgeFixtures.setDayTime(l, VillagerResidenceEvents.SUNSET);
            nightStarted=l.getGameTime();
            stage=9;
        }else if(stage==9){
            if(l.getGameTime()-nightStarted<10||v.getY()<CHANNEL.getY()+.95||v.isInWater())return;
            System.out.println("FARMER_FLOWING_CHANNEL_EXIT_PASSED");
            p.teleportTo(l,CHEST.getX()+2.5,CHEST.getY()+.5,CHEST.getZ()+4.5, java.util.Set.of(),150,20, true);
            stage=3;
        }else if(stage==3){
            var barrel=(BarrelBlockEntity)l.getBlockEntity(CHEST);
            int deposited=barrel.countItem(Items.BEETROOT);
            progressDetail="worker="+v.blockPosition()+" chest="+deposited+" stock="+s.countItem(Items.BEETROOT)
                +" groundDrop="+l.getEntity(closingDrop)
                +" phaseUntil="+s.industry.getLongOr("farmer_discard_until", 0L)+" chestTarget="+s.industry.contains("farmer_discard_pos")
                +" pickupUntil="+s.industry.getLongOr("farmer_pickup_until", 0L)+" navigation="+v.getNavigation().getTargetPos()
                +" now="+l.getGameTime()+" day="+l.getOverworldClockTime()+" rain="+l.isRaining()
                +" forced="+v.getPersistentData().getBooleanOr("residenciasaldeoes_home_return_forced", false)
                +" door="+v.getPersistentData().contains("residenciasaldeoes_night_door_task")
                +" delivery="+v.getPersistentData().contains("residenciasaldeoes_emerald_transfer")
                +" attacked="+(v.getLastHurtByMob()!=null)+" noAI="+v.isNoAi()
                +" bed="+l.getBlockState(BED)+" claimed="+(ResidenceData.get(l).bedClaim(worker)!=null)
                +" memory="+v.getBrain().getMemory(MemoryModuleType.HOME)+" tick="+v.tickCount
                +" companions="+companions.stream().map(id -> {
                    if(!(l.getEntity(id) instanceof Villager resident))return id+" unavailable";
                    var job=EmploymentData.get(l).assigned(id);
                    return resident.position()+" sleeping="+resident.getSleepingPos()+" bed="+ResidenceData.get(l).bedClaim(id)
                            +" route="+resident.getNavigation().getTargetPos()+" effort="
                            +(job==null?"unemployed":job.industry)+" tags="+resident.getPersistentData().keySet();
                }).toList();
            check(l.getGameTime()-nightStarted<480,"night sequence did not finish: "+progressDetail);
            if(VillagerResidenceEvents.sunsetHours(l.getOverworldClockTime())){
                long cycle=Math.floorDiv(l.getOverworldClockTime(),24_000)+1;
                if(!closingFinished(l,v,cycle)||companions.stream().anyMatch(id->
                    !(l.getEntity(id) instanceof Villager resident)||!closingFinished(l,resident,cycle)))return;
                l.getServer().getCommands().performPrefixedCommand(l.getServer().createCommandSourceStack(),"time set night");
            }
            if(!v.isSleeping()||companions.stream().anyMatch(id->!(l.getEntity(id) instanceof Villager resident)||!resident.isSleeping()))return;
            var forgeJob=EmploymentData.get(l).assigned(companions.get(1));
            check(forgeStorage.getStackInSlot(0).getCount()==64&&forgeJob.countItem(Items.CARROT)==13
                &&forgeJob.countItem(Items.STICK)==2,"Forge partial insert or filter failed: shared="+forgeStorage.getStackInSlot(0)+" carrots="+forgeJob.countItem(Items.CARROT)+" sticks="+forgeJob.countItem(Items.STICK));
            var enderJob=EmploymentData.get(l).assigned(companions.get(0));
            check(p.getEnderChestInventory().countItem(Items.COBBLESTONE)==64&&enderJob.countItem(Items.COBBLESTONE)==1,
                "partial Ender discard lost items or inserted twice through the alias: chest="
                    +p.getEnderChestInventory().countItem(Items.COBBLESTONE)+" worker="+enderJob.countItem(Items.COBBLESTONE));
            var rest=new int[27];rest[0]=1;
            var enderWorker=(Villager)l.getEntity(companions.get(0));
            check(!br.com.kraftcity.logistics.DiscardChests.accepts(l,enderJob,enderWorker,ENDER_ALIAS,rest),"full alias accepted an item");
            System.out.println("FARMER_AUTHORIZED_ENDER_DISCARD_PASSED");
            System.out.println("FARMER_FORGE_INVENTORY_PARTIAL_PASSED");
            System.out.println("FARMER_THREE_DISCARDS_AND_SHARED_FORGE_PASSED");
            var sleepingBeds=new HashSet<BlockPos>();
            sleepingBeds.add(v.getSleepingPos().orElseThrow());
            for(var id:companions){
                var resident=(Villager)l.getEntity(id);
                check(sleepingBeds.add(resident.getSleepingPos().orElseThrow()),"farmers used the same bed");
            }
            s.industry.store("visual_farmer_companion_0", net.minecraft.core.UUIDUtil.CODEC,companions.get(0));
            s.industry.store("visual_farmer_companion_1", net.minecraft.core.UUIDUtil.CODEC,companions.get(1));
            check(v.getSleepingPos().filter(BED::equals).isPresent(),"farmer slept outside its own bed");
            check(seenPhysicalDeposit&&deposited==6&&s.countItem(Items.BEETROOT)==0,"went to bed before discarding: "+progressDetail+" at designated barrel="+seenPhysicalDeposit);
            check(barrelDeparture!=null&&v.distanceToSqr(barrelDeparture)>9
                &&!s.industry.contains("farmer_discard_pos")&&!s.industry.contains("farmer_discard_until"),
                "farmer did not spontaneously leave the obstructed barrel and release discard navigation");
            System.out.println("FARMER_BLOCKED_BARREL_DEPARTURE_PASSED");
            check(barrel.countItem(Items.CARROT)==5&&s.countItem(Items.CARROT)==10,"main carrot reserve: barrel="+barrel.countItem(Items.CARROT)+" stock="+s.countItem(Items.CARROT));
            s.industry.putBoolean("visual_farmer_night",true);
            s.industry.putInt("visual_saved_harvest_cursor",s.industry.getIntOr("zigzag_harvest", 0));
            s.industry.putInt("visual_saved_plant_cursor",s.industry.getIntOr("zigzag_plant", 0));
            s.setChanged();
            System.out.println("FARMER_THREE_DISTINCT_BEDS_PASSED");
            System.out.println("FARMER_ZIGZAG_HARVEST_JUMP_DISCARD_AND_SLEEP_PASSED");
            var bed=v.getSleepingPos().orElseThrow();
            p.teleportTo(l,bed.getX()+.5,bed.getY()+.5,bed.getZ()+5.5, java.util.Set.of(),180,23, true);
            sleepObserved=l.getGameTime();
            stage=4;
        }else if(stage==4){
            if(l.getGameTime()-sleepObserved<24)return;
            var companion=(Villager)l.getEntity(companions.get(1));
            var start=POST.offset(7,1,-4);
            companion.stopSleeping();
            companion.setPos(start.getX()+.5,start.getY(),start.getZ()+.5);
            escapeStart=companion.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(HOME));
            var zombie=net.minecraft.world.entity.EntityTypes.ZOMBIE.create(l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            zombie.setInvulnerable(true);
            zombie.setPersistenceRequired();
            zombie.setPos(start.getX()+1.5,start.getY(),start.getZ()-1.5);
            zombie.setTarget(companion);
            l.addFreshEntity(zombie);
            pursuer=zombie.getUUID();
            p.teleportTo(l,start.getX()+3.5,start.getY()+2,start.getZ()+3.5, java.util.Set.of(),140,24, true);
            stage=10;
        }else if(stage==10){
            var companion=(Villager)l.getEntity(companions.get(1));
            if(!Employment.fleeing(companion)||companion.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(HOME))>.75*escapeStart)return;
            var zombie=l.getEntity(pursuer);
            if(zombie!=null)zombie.discard();
            stage=11;
        }else if(stage==11){
            var companion=(Villager)l.getEntity(companions.get(1));
            if(!companion.isSleeping())return;
            check(companion.getSleepingPos().filter(at->ResidenceData.get(l).ownsBed(l.dimension(),at,companion.getUUID())).isPresent(),
                "night escape lost the companion's residential bed");
            System.out.println("FARMER_NIGHT_PURSUIT_HOME_RETURN_PASSED");
            stage=12;
        }
    }

    private static boolean closingFinished(ServerLevel level,Villager resident,long cycle){
        var station=EmploymentData.get(level).assigned(resident.getUUID());
        return station!=null&&station.industry.getLongOr("farmer_discard_day", 0L)==cycle&&!FarmerLogistics.ending(resident);
    }

    @net.minecraftforge.eventbus.api.listener.SubscribeEvent
    public static void depositProbe(WorkActionEvent event){
        if((stage!=3&&stage!=9)||!event.action.equals("deposit")||!event.position.equals(CHEST)||!event.worker.getUUID().equals(worker))return;
        seenPhysicalDeposit=event.worker.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(CHEST))<=3.5;
        if(seenPhysicalDeposit)barrelDeparture=event.worker.position();
    }

    static boolean tick(Minecraft mc){
        var server=mc.getSingleplayerServer();
        var player=mc.player.getUUID();
        ticks++;
        if(serverFailure!=null)throw new IllegalStateException(serverFailure);
        if(ticks==1)server.execute(()->recordFailure(()->setup(server.getPlayerList().getPlayer(player))));
        if(ticks%5==0&&stage>0&&stage!=12)server.execute(()->recordFailure(()->progress(server.getPlayerList().getPlayer(player))));
        if(stage!=visibleStage){visibleStage=stage;stageTicks=0;}
        stageTicks++;
        if(stage>=2&&stage!=capturedStage&&stageTicks>=8){
            capturedStage=stage;
            Screenshot.grab(new File("../build"),"visual-farmer-field-"+stage+".png",mc.gameRenderer.mainRenderTarget(), 1, m->{});
        }
        check(ticks<3600&&(stage==3||stage==4||stage>=8||ticks<2400),"field or sleep sequence timed out at stage "+stage+" "+progressDetail);
        return stage==12&&capturedStage==12;
    }

    private static void recordFailure(Runnable step){
        if(serverFailure!=null)return;
        try{step.run();}
        catch(RuntimeException failure){
            serverFailure=failure.toString();
            throw failure;
        }
    }

    @net.minecraftforge.eventbus.api.listener.SubscribeEvent
    public static void testForgeInventory(net.minecraftforge.event.AttachCapabilitiesEvent<net.minecraft.world.level.block.entity.BlockEntity> event){
        if(stage!=5||!(event.getObject() instanceof net.minecraft.world.level.block.entity.BeaconBlockEntity beacon)
            ||!beacon.getBlockPos().equals(FORGE_CHEST)&&!beacon.getBlockPos().equals(FORGE_ALIAS))return;
        if(forgeStorage==null)forgeStorage=new net.minecraftforge.items.ItemStackHandler(1){
            @Override public boolean isItemValid(int slot,ItemStack stack){return stack.is(Items.CARROT);}
        };
        var capability=net.minecraftforge.common.util.LazyOptional.of(()->forgeStorage);
        event.addCapability(net.minecraft.resources.Identifier.fromNamespaceAndPath("residenciasaldeoes","visual_forge_chest"),
            new net.minecraftforge.common.capabilities.ICapabilityProvider(){
                @Override public <T> net.minecraftforge.common.util.LazyOptional<T> getCapability(
                    net.minecraftforge.common.capabilities.Capability<T> type,Direction face){
                    return type==net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER&&face==Direction.WEST
                        ?capability.cast():net.minecraftforge.common.util.LazyOptional.empty();
                }
            });
        event.addListener(capability::invalidate);
    }

    public static boolean verifyWorkersSleepAgain(Minecraft mc){
        var server=mc.getSingleplayerServer();
        int tick=++restoredSleepTicks;
        if(tick==1){
            mc.player.closeContainer();
            var player=mc.player.getUUID();
            server.execute(()->recordFailure(()->{
                var level=server.overworld();
                server.getPlayerList().getPlayer(player).teleportTo(level,BED.getX()+.5,BED.getY()+2,BED.getZ()+5.5, java.util.Set.of(),180,25, true);
                br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 13001);
                restoredSceneArrival=level.getGameTime();
            }));
        }
        if(tick%10==0&&!restoredSleeping){
            var ownerId=mc.player.getUUID();
            server.execute(()->recordFailure(()->{
                var level=server.overworld();
                long now=level.getGameTime();
                if(!level.hasChunkAt(POST)||!level.hasChunkAt(BED)
                        ||!level.hasChunkAt(COMPANION_CHEST)||!level.hasChunkAt(ENDER_ALIAS)){
                    check(now-restoredSceneArrival<500,"reopened farm chunks did not load");
                    return;
                }
                if(!restoredEnderVerified){
                    var owner=server.getPlayerList().getPlayer(ownerId);
                    check(owner.getEnderChestInventory().countItem(Items.COBBLESTONE)==64
                        &&br.com.kraftcity.logistics.DiscardChests.capability(level,COMPANION_CHEST)!=null
                        &&br.com.kraftcity.logistics.DiscardChests.capability(level,ENDER_ALIAS)!=null,
                        "explicit Ender link or deposited items were lost on restart");
                    restoredEnderVerified=true;
                    System.out.println("FARMER_AUTHORIZED_ENDER_RESTART_PASSED");
                }
                var station=station(level);
                var residents=List.of(station.worker,station.industry.read("visual_farmer_companion_0", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(),
                    station.industry.read("visual_farmer_companion_1", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
                var villagers=new ArrayList<Villager>();
                for(var id:residents){
                    if(!(level.getEntity(id) instanceof Villager villager)){
                        check(now-restoredSceneArrival<500,"saved farmer did not load: "+id);
                        return;
                    }
                    villagers.add(villager);
                }
                // Evaluate the existing 500-tick allowance in the world, after the scene loaded.
                if(restoredFarmersReady<0)restoredFarmersReady=now;
                var beds=new HashSet<BlockPos>();
                for(var villager:villagers){
                    if(!villager.isSleeping()){
                        check(now-restoredFarmersReady<500,"farmer did not sleep at "+villager.position()
                            +" · dayTime="+level.getOverworldClockTime()+" · navigation="+villager.getNavigation().getTargetPos());
                        return;
                    }
                    var bed=villager.getSleepingPos().orElseThrow();
                    check(beds.add(bed)&&ResidenceData.get(level).ownsBed(level.dimension(),bed,villager.getUUID()),
                        "reopened farm has a conflicting bed");
                }
                restoredSleeping=true;
            }));
        }
        if(serverFailure!=null)throw new IllegalStateException(serverFailure);
        if(!restoredSleeping)return false;
        Screenshot.grab(new File("../build"),"visual-farmers-restored.png",mc.gameRenderer.mainRenderTarget(), 1, m->{});
        System.out.println("FARMER_THREE_SLEEP_AFTER_RESTART_PASSED");
        return true;
    }

    static void verifyRestore(ServerLevel l){
        var s=station(l);
        check(s.industry.getBooleanOr("visual_farmer_night", false)&&s.industry.getIntOr("zigzag_size", 0)==5,"saved zigzag or night state missing");
        var claim=ResidenceData.get(l).bedClaim(s.worker);
        check(claim!=null&&claim.home().equals(HOME)&&claim.bed().equals(BED),"saved residential bed claim changed");
        var beds=new HashSet<BlockPos>();
        beds.add(claim.bed());
        for(int i=0;i<2;i++){
            var companion=ResidenceData.get(l).bedClaim(s.industry.read("visual_farmer_companion_"+i, net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
            check(companion!=null&&companion.home().equals(HOME)&&beds.add(companion.bed()),"companion bed was lost or shared after restart");
        }
        check(s.industry.getIntOr("zigzag_harvest", 0)==s.industry.getIntOr("visual_saved_harvest_cursor", 0)
            &&s.industry.getIntOr("zigzag_plant", 0)==s.industry.getIntOr("visual_saved_plant_cursor", 0),"saved zigzag cursors changed");
        check(((BarrelBlockEntity)l.getBlockEntity(CHEST)).countItem(Items.BEETROOT)==6,"saved discard changed");
        check(br.com.kraftcity.logistics.DiscardBinding.linked(l,s),"barrel binding was lost after restart");
        for(int i=0;i<2;i++){
            var job=EmploymentData.get(l).assigned(s.industry.read("visual_farmer_companion_"+i, net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
            check(br.com.kraftcity.logistics.DiscardBinding.linked(l,job),"companion discard binding lost after restart");
        }
        for(var at:ROW)check(l.getBlockState(at).is(Blocks.WHEAT)&&l.getBlockState(at.below()).is(Blocks.FARMLAND),
            "saved crop or soil changed at "+at);
        System.out.println("FARMER_SAME_WORLD_RESTART_PASSED");
    }
}
