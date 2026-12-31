package br.com.residenciasaldeoes;

import net.neoforged.neoforge.event.entity.living.EffectParticleModificationEvent;
import net.minecraft.world.effect.MobEffects;
import br.com.kraftcity.employment.ResidentRouteProgress;
import br.com.residenciasaldeoes.block.ResidenceChestBinding;
import br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity;
import br.com.residenciasaldeoes.data.ResidenceData;
import br.com.residenciasaldeoes.menu.AnchorMenu;
import br.com.residenciasaldeoes.network.ModNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.CommandEvent;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.SleepFinishedTimeEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.bus.api.SubscribeEvent;
import java.util.*;

public class VillagerResidenceEvents {
    private record DawnSample(long gameTime,long dayTime){}
    private static final Map<ServerLevel,DawnSample> PRODUCTION_CLOCKS=new WeakHashMap<>();
    private static final long DAY_LENGTH=24_000L;
    private static final long DAWN_COMMAND_WINDOW_TICKS=1_200L;
    private static final String UNLINK="residenciasaldeoes_unlink";
    private static final String REG="residenciasaldeoes_register", POS="residenciasaldeoes_anchor", DIM="residenciasaldeoes_dimension";
    private static final Map<ServerPlayer,ResidentialAnchorBlockEntity> REGISTRATION_ANCHORS=new WeakHashMap<>();
    private static final String RETURN_ACTIVE="residenciasaldeoes_home_return_active";
    private static final String RETURN_FORCED="residenciasaldeoes_home_return_forced";
    private static final String RETURN_STARTED="residenciasaldeoes_home_return_started";
    private static final String RETURN_LAST_ATTEMPT="residenciasaldeoes_home_return_last_attempt";
    private static final String RETURN_LAST_SEARCH="residenciasaldeoes_home_return_last_search";
    private static final String RETURN_HOME="residenciasaldeoes_home_return_home";
    private static final String RETURN_TARGET="residenciasaldeoes_home_return_target";
    private static final String RETURN_TARGET_X="residenciasaldeoes_home_return_target_x";
    private static final String RETURN_TARGET_Y="residenciasaldeoes_home_return_target_y";
    private static final String RETURN_TARGET_Z="residenciasaldeoes_home_return_target_z";
    private static final class ReturnSearchBudget {
        long tick = Long.MIN_VALUE;
        int searches;
        final Map<UUID,Long> waiting = new LinkedHashMap<>();
    }
    private static final Map<ServerLevel, ReturnSearchBudget> RETURN_SEARCH_BUDGET = new WeakHashMap<>();
    private static final Map<Villager, FailedReturn> FAILED_HOME_ROUTES = new WeakHashMap<>();
    private static final Map<Villager, Path> HOME_APPROACHES = new WeakHashMap<>();
    private record FailedReturn(BlockPos origin,BlockPos home,int attempts) {}
    private record HomePathProgress(BlockPos home, ResidentRouteProgress progress) {}
    private static final Map<Villager, HomePathProgress> HOME_PROGRESS = new WeakHashMap<>();
    private record BedEntry(BlockPos bed, long deadline, long reachedAt) {}
    private static final Map<Villager, BedEntry> ENTERING_BEDS = new WeakHashMap<>();
    private static final String STORM_RETURN="residenciasaldeoes_storm_return";
    private static final Map<Villager,Long> STORM_SHELTER_RETRY=new WeakHashMap<>();
    private record StormFooting(long expires,int width,int height,List<BlockPos> cells) {}
    private static final Map<ResidenceData.Home,StormFooting> STORM_FOOTING=new WeakHashMap<>();
    private record SleepProgress(BlockPos bed,int ticks) {}
    private static final Map<Villager,SleepProgress> SLEEP_PROGRESS=new java.util.WeakHashMap<>();
    private record FailedBedRoutes(ResidenceData.Home home,BlockPos origin,int width,int height,Map<BlockPos,Long> retries) {}
    private static final Map<Villager,FailedBedRoutes> FAILED_BED_ROUTES=new WeakHashMap<>();

    private static final long RETURN_RETRY_TICKS=20L;
    private static final String EMERALD_TRANSFER="residenciasaldeoes_emerald_transfer";
    private static final String NIGHT_DOOR_TASK="residenciasaldeoes_night_door_task";
    private static final String NIGHT_DOOR_RESUME="residenciasaldeoes_night_door_resume";
    private static final String NIGHT_DOOR_BED_RETURN="residenciasaldeoes_night_door_bed_return";
    private static final String NIGHT_WANDER="residenciasaldeoes_night_wander";
    private static final String BED_RETRY_AFTER="residenciasaldeoes_bed_retry_after";
    private static final String TRANSFER_OPEN_DOORS="open_doors";
    private record TransferDoorPermission(UUID resident,ResourceKey<Level> dimension,BlockPos door){}
    private static final ThreadLocal<TransferDoorPermission> TRANSFER_DOOR_PERMISSION=new ThreadLocal<>();
    private static final Map<ServerLevel,Map<String,Long>> NIGHT_DOOR_NIGHTS=new WeakHashMap<>();
    private static final Map<ServerLevel,Map<Long,Long>> RESIDENTIAL_DOOR_COOLDOWNS=new WeakHashMap<>();
    private static final Map<ServerLevel,Map<Long,Long>> PENDING_OPEN_DOORS=new WeakHashMap<>();
    private static final Map<ServerLevel,Map<Long,Map<UUID,Long>>> FAILED_DOOR_CLOSERS=new WeakHashMap<>();
    private static final Map<ServerLevel,Map<String,Long>> LAST_PERIODIC_DOOR_SCAN=new WeakHashMap<>();
    private static final Map<ServerLevel,Map<String,Boolean>> RESIDENTIAL_CLOSURE_STATE=new WeakHashMap<>();
    /** Doors found inside loaded residential bounds while closure is required. */
    private static final Map<ServerLevel,Map<String,Set<Long>>> RESIDENTIAL_DOOR_WATCHES=new WeakHashMap<>();
    public static final long NIGHT_START=13_000L, NIGHT_END=23_000L;
    public static final long SUNSET=12_000L;

    public static boolean civilianWorkHours(long dayTime){
        long phase=Math.floorMod(dayTime,DAY_LENGTH);
        return phase<SUNSET||phase>=NIGHT_END;
    }

    public static boolean sunsetHours(long dayTime){
        long phase=Math.floorMod(dayTime,DAY_LENGTH);
        return phase>=SUNSET&&phase<NIGHT_START;
    }

    public static void finishMilitaryRest(Villager villager){
        var state=villager.getPersistentData();
        clearHomeReturn(state);
        clearNightWander(villager,true);
        state.remove(NIGHT_DOOR_TASK);
        state.remove(NIGHT_DOOR_RESUME);
        state.remove(NIGHT_DOOR_BED_RETURN);
        if(villager.level() instanceof ServerLevel level)villager.getBrain().stopAll(level,villager);
        villager.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
        villager.getBrain().eraseMemory(MemoryModuleType.PATH);
        villager.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);
        villager.getBrain().eraseMemory(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE);
        villager.getNavigation().stop();
    }
    private static final double NIGHT_DOOR_WALK_SPEED=br.com.kraftcity.employment.Employment.WALK_SPEED;

    private static double homeRouteSpeed(ServerLevel level,boolean closingDoor){
        return !closingDoor&&level.isThundering()?br.com.kraftcity.employment.Employment.PANIC_SPEED:NIGHT_DOOR_WALK_SPEED;
    }
    private static final double NIGHT_WANDER_SPEED=.32D;
    private static final int BED_ANCHOR_INTERVAL=100;
    private static final long DOOR_RETRY_COOLDOWN=200L,DOOR_OPEN_STABILITY_TICKS=5L,
            DOORWAY_OCCUPANCY_GRACE_TICKS=40L,DOOR_SCAN_INTERVAL=100L;
    private static final long WEATHER_TRANSITION_SCAN_INTERVAL=20L;
    private static final String RESIDENT_DEATH_NOTICE="residenciasaldeoes_death_notice_sent";
    private static final String RESIDENT_WITCH_NOTICE="residenciasaldeoes_witch_notice_sent";
    /**
     * Captures /time changes before a same-tick set/add can be overwritten by the level sampler.
     * The predicted clock sample also prevents the corresponding END tick from counting twice.
     */
    @SubscribeEvent
    public void colorFullnessRegeneration(EffectParticleModificationEvent event) {
        if (event.getEntity() instanceof Villager && event.getEffect().getEffect().is(MobEffects.REGENERATION)
                && ((FullnessRegeneration) event.getEffect()).kraftcity$isFullnessRegeneration()) {
            event.setParticleOptions(ResidenciasDosAldeoes.FULLNESS_HEART.get());
        }
    }

    @SubscribeEvent public void onTimeCommand(CommandEvent event){
        ServerLevel level=event.getParseResults().getContext().getSource().getLevel();
        String input=event.getParseResults().getReader().getString().trim();
        if(input.startsWith("/"))input=input.substring(1);
        String[] parts=input.split("\\s+");
        if(parts.length<3||!parts[0].equals("time"))return;
        String action=parts[1];
        if(!action.equals("set")&&!action.equals("add"))return;
        long before=level.getDayTime(),target;
        try{
            if(action.equals("set")){
                target=switch(parts[2]){case "day"->1_000L;case "noon"->6_000L;case "night"->13_000L;case "midnight"->18_000L;default->Long.parseLong(parts[2]);};
            }else target=before+Long.parseLong(parts[2]);
        }catch(NumberFormatException ignored){return;}
        long oldTime=Math.floorMod(before,DAY_LENGTH),newTime=Math.floorMod(target,DAY_LENGTH);
        boolean setIntoDawn=action.equals("set")&&newTime<=DAWN_COMMAND_WINDOW_TICKS;
        boolean addIntoDawn=action.equals("add")&&oldTime>DAWN_COMMAND_WINDOW_TICKS&&newTime<=DAWN_COMMAND_WINDOW_TICKS;
        boolean setIntoNight=action.equals("set")&&oldTime<NIGHT_START&&newTime>=NIGHT_START&&newTime<NIGHT_END;
        boolean addIntoNight=action.equals("add")&&oldTime<NIGHT_START&&newTime>=NIGHT_START&&newTime<NIGHT_END;
        PRODUCTION_CLOCKS.put(level,new DawnSample(level.getGameTime(),target));
        if(setIntoNight||addIntoNight)beginNightDoorClosure(level,Math.floorDiv(target,DAY_LENGTH));
        if(setIntoDawn||addIntoDawn)
            processProductionDawn(level,level.getServer().overworld().getGameTime());
    }
    @SubscribeEvent public void onProductionLevelTick(net.neoforged.neoforge.event.tick.LevelTickEvent.Post event){
        if(!(event.getLevel() instanceof ServerLevel level))return;
        long productionGameTime=level.getServer().overworld().getGameTime();
        long levelGameTime=level.getGameTime(),dayTime=level.getDayTime();
        DawnSample previous=PRODUCTION_CLOCKS.put(level,new DawnSample(levelGameTime,dayTime));
        if(previous!=null&&crossedNaturalDawn(previous,new DawnSample(levelGameTime,dayTime)))
            processProductionDawn(level,productionGameTime);
        if(previous!=null&&crossedNightfall(previous,new DawnSample(levelGameTime,dayTime)))
            beginNightDoorClosure(level,Math.floorDiv(dayTime,DAY_LENGTH));
        processResidentialWeatherTransitions(level);
        scanLoadedResidentialDoors(level);
        processPendingDoorChanges(level);
        processLoadedProduction(level,productionGameTime);
        beginScheduledCollections(level,productionGameTime);
    }

    /** A real door state change schedules only the affected home's bounded task. */
    @SubscribeEvent public void onResidentialDoorChanged(BlockEvent.NeighborNotifyEvent event){
        if(!(event.getLevel() instanceof ServerLevel level))return;
        BlockPos pos=event.getPos();BlockState state=level.getBlockState(pos);
        if(!(state.getBlock() instanceof net.minecraft.world.level.block.DoorBlock)
                ||!state.is(net.minecraft.tags.BlockTags.WOODEN_DOORS)
                ||state.getValue(net.minecraft.world.level.block.DoorBlock.HALF)!=net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER
                ||!state.getValue(net.minecraft.world.level.block.DoorBlock.OPEN))return;
        ResidenceData data=ResidenceData.get(level);
        if(!isDoorClosureRequiredAt(level,data,pos))return;
        for(ResidenceData.Home home:data.homes())if(home.dimension.equals(level.dimension())
                &&withinDoorBounds(pos,home)&&level.hasChunkAt(home.pos))
            RESIDENTIAL_DOOR_WATCHES.computeIfAbsent(level,ignored->new HashMap<>())
                    .computeIfAbsent(homeKey(home),ignored->new HashSet<>()).add(pos.asLong());
        PENDING_OPEN_DOORS.computeIfAbsent(level,ignored->new HashMap<>()).put(pos.asLong(),level.getGameTime());
    }

    /** Wait until an open door is no longer being used as a passage before assigning a closer. */
    private void processPendingDoorChanges(ServerLevel level){
        Map<Long,Long> pending=PENDING_OPEN_DOORS.get(level);if(pending==null||pending.isEmpty())return;
        long now=level.getGameTime();if(now%10L!=0L)return;ResidenceData data=ResidenceData.get(level);
        for(var entry:new ArrayList<>(pending.entrySet())){
            BlockPos pos=BlockPos.of(entry.getKey());
            if(!level.hasChunkAt(pos)){pending.remove(entry.getKey());continue;}
            BlockState state=level.getBlockState(pos);
            if(!(state.getBlock() instanceof net.minecraft.world.level.block.DoorBlock)
                    ||!state.is(net.minecraft.tags.BlockTags.WOODEN_DOORS)
                    ||state.getValue(net.minecraft.world.level.block.DoorBlock.HALF)!=net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER
                    ||!state.getValue(net.minecraft.world.level.block.DoorBlock.OPEN)){
                pending.remove(entry.getKey());continue;
            }
            if(!isDoorClosureRequiredAt(level,data,pos)){pending.remove(entry.getKey());continue;}
            // Give a resident using the doorway a short passage window, but keep the
            // original open timestamp. Resetting it on every check can postpone the
            // close forever when a nighttime wanderer lingers in or repeatedly crosses
            // the doorway. After the grace period the physical route takes ownership
            // of that resident's navigation and closes the door at arm's reach.
            if(transferRouteUsesDoor(level,data,pos)||residentUsingDoorwayDuringTransfer(level,data,pos))continue;
            if(residentUsingDoorway(level,data,pos)&&now-entry.getValue()<DOORWAY_OCCUPANCY_GRACE_TICKS)continue;
            if(RESIDENTIAL_DOOR_COOLDOWNS.getOrDefault(level,Map.of()).getOrDefault(pos.asLong(),Long.MIN_VALUE/2)>now)continue;
            if(now-entry.getValue()<DOOR_OPEN_STABILITY_TICKS)continue;
            pending.remove(entry.getKey());
            for(ResidenceData.Home home:new ArrayList<>(data.homes())){
                if(!home.dimension.equals(level.dimension())||!level.hasChunkAt(home.pos)||!withinDoorBounds(pos,home)
                        ||!shouldCloseResidentialDoors(level,home))continue;
                queueResidentialDoorTask(level,home,List.of(pos.immutable()),Math.floorDiv(level.getDayTime(),DAY_LENGTH));
            }
        }
        if(pending.isEmpty())PENDING_OPEN_DOORS.remove(level);
    }

    private static boolean residentUsingDoorway(ServerLevel level,ResidenceData data,BlockPos door){
        AABB passage=AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(door)).inflate(0.08D,0.0D,0.08D);
        for(ResidenceData.Home home:data.homes()){
            if(!home.dimension.equals(level.dimension()))continue;
            for(UUID id:home.residents)if(level.getEntity(id) instanceof Villager resident&&resident.isAlive()
                    &&resident.getBoundingBox().intersects(passage))return true;
        }
        return false;
    }
    private static boolean residentUsingDoorwayDuringTransfer(ServerLevel level,ResidenceData data,BlockPos door){
        AABB passage=AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(door)).inflate(0.08D,0.0D,0.08D);
        for(ResidenceData.Home home:data.homes())if(home.dimension.equals(level.dimension()))
            for(UUID id:home.residents)if(level.getEntity(id) instanceof Villager resident
                    &&resident.getPersistentData().contains(EMERALD_TRANSFER)
                    &&transferJobListsDoor(resident.getPersistentData().getCompoundOrEmpty(EMERALD_TRANSFER),door)
                    &&resident.getBoundingBox().intersects(passage))return true;
        return false;
    }
    /** True only while a live courier path is approaching/crossing this exact residential door. */
    private static boolean transferRouteUsesDoor(ServerLevel level,ResidenceData data,BlockPos door){
        for(ResidenceData.Home home:data.homes())if(home.dimension.equals(level.dimension())&&withinDoorBounds(door,home))
            for(UUID id:home.residents)if(level.getEntity(id) instanceof Villager resident
                    &&resident.getPersistentData().contains(EMERALD_TRANSFER)){
                CompoundTag job=resident.getPersistentData().getCompoundOrEmpty(EMERALD_TRANSFER);
                if(pathUsesDoor(resident,door)||(transferJobListsDoor(job,door)
                        &&resident.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(door))<=4.0D))return true;
            }
        return false;
    }
    private static boolean pathUsesDoor(Villager villager,BlockPos door){
        Path path=villager.getNavigation().getPath();if(path==null)return false;
        int start=Math.max(0,path.getNextNodeIndex()-1),end=Math.min(path.getNodeCount(),path.getNextNodeIndex()+4);
        for(int i=start;i<end;i++)if(sameDoorNode(path.getNode(i).asBlockPos(),door))return true;
        return false;
    }
    private static boolean sameDoorNode(BlockPos node,BlockPos door){
        return node.getX()==door.getX()&&node.getZ()==door.getZ()
                &&(node.getY()==door.getY()||node.getY()==door.getY()+1);
    }
    private static boolean transferJobListsDoor(CompoundTag job,BlockPos door){
        ListTag list=job.getListOrEmpty(TRANSFER_OPEN_DOORS);
        for(int i=0;i<list.size();i++)if(((net.minecraft.nbt.LongTag)list.get(i)).longValue()==door.asLong())return true;
        return false;
    }
    private static void recordTransferDoor(CompoundTag job,BlockPos door){
        ListTag list=job.getListOrEmpty(TRANSFER_OPEN_DOORS);
        if(!transferJobListsDoor(job,door))list.add(net.minecraft.nbt.LongTag.valueOf(door.asLong()));
        job.put(TRANSFER_OPEN_DOORS,list);
    }
    private static boolean isAuthorizedTransferDoorOpening(ServerLevel level,Villager villager,BlockPos pos){
        TransferDoorPermission permission=TRANSFER_DOOR_PERMISSION.get();
        return permission!=null&&permission.resident().equals(villager.getUUID())
                &&permission.dimension().equals(level.dimension())&&permission.door().equals(pos)
                &&villager.getPersistentData().contains(EMERALD_TRANSFER);
    }

    /** Recheck only the cached residential door positions every five seconds. */
    private static void scanLoadedResidentialDoors(ServerLevel level){
        long now=level.getGameTime();
        if(now%DOOR_SCAN_INTERVAL!=0L)return;
        var failed=FAILED_DOOR_CLOSERS.get(level);
        if(failed!=null){
            failed.values().removeIf(attempts->{
                attempts.values().removeIf(until->until<=now);
                return attempts.isEmpty();
            });
            if(failed.isEmpty())FAILED_DOOR_CLOSERS.remove(level);
        }
        ResidenceData data=ResidenceData.get(level);
        Map<String,Long> scans=LAST_PERIODIC_DOOR_SCAN.computeIfAbsent(level,ignored->new HashMap<>());
        for(ResidenceData.Home home:new ArrayList<>(data.homes())){
            if(!home.dimension.equals(level.dimension())||home.residents.isEmpty()||!level.hasChunkAt(home.pos)
                    ||!shouldCloseResidentialDoors(level,home)
                    ||!(level.getBlockEntity(home.pos) instanceof ResidentialAnchorBlockEntity))continue;
            String key=home.dimension.identifier()+"|"+home.pos.asLong();
            if(now-scans.getOrDefault(key,Long.MIN_VALUE/2)<DOOR_SCAN_INTERVAL)continue;
            scans.put(key,now);
            rememberResidentialDoors(level,home);
            for(BlockPos door:findOpenResidentialDoors(level,home))
                PENDING_OPEN_DOORS.computeIfAbsent(level,ignored->new HashMap<>()).putIfAbsent(door.asLong(),now);
        }
    }

    private static boolean withinDoorBounds(BlockPos pos,ResidenceData.Home home){
        int r=home.size/2;
        return pos.getX()>=home.pos.getX()-r-1&&pos.getX()<=home.pos.getX()+r+1
                &&pos.getZ()>=home.pos.getZ()-r-1&&pos.getZ()<=home.pos.getZ()+r+1
                &&pos.getY()>=home.pos.getY()&&pos.getY()<=home.pos.getY()+home.height()+1;
    }


    private static boolean crossedNaturalDawn(DawnSample before,DawnSample after){
        long oldTime=Math.floorMod(before.dayTime(),DAY_LENGTH);
        long newTime=Math.floorMod(after.dayTime(),DAY_LENGTH);
        boolean naturalTick=after.gameTime()-before.gameTime()==1L&&after.dayTime()-before.dayTime()==1L
                &&oldTime==DAY_LENGTH-1L&&newTime==0L;
        if(naturalTick)return true;
        // Treat direct command and other valid clock adjustments into dawn as transitions.
        boolean adjustedClock=after.gameTime()>=before.gameTime()
                &&after.gameTime()-before.gameTime()<=1L
                &&after.dayTime()-before.dayTime()!=1L;
        return adjustedClock&&oldTime>DAWN_COMMAND_WINDOW_TICKS&&newTime<=DAWN_COMMAND_WINDOW_TICKS;
    }
    private static boolean crossedNightfall(DawnSample before,DawnSample after){
        long oldTime=Math.floorMod(before.dayTime(),DAY_LENGTH);
        long newTime=Math.floorMod(after.dayTime(),DAY_LENGTH);
        if(oldTime>=NIGHT_START||newTime<NIGHT_START||newTime>=NIGHT_END)return false;
        boolean naturalTick=after.gameTime()-before.gameTime()==1L
                &&after.dayTime()-before.dayTime()==1L;
        boolean adjustedClock=after.gameTime()>=before.gameTime()
                &&after.gameTime()-before.gameTime()<=1L
                &&after.dayTime()-before.dayTime()!=1L;
        return naturalTick||adjustedClock;
    }
    private static boolean shouldCloseResidentialDoors(ServerLevel level,ResidenceData.Home home){
        long phase=Math.floorMod(level.getDayTime(),DAY_LENGTH);
        boolean night=phase>=NIGHT_START&&phase<NIGHT_END;
        return night||isRainingAtResidentialArea(level,home);
    }
    /** Rain at the anchor can be hidden by the house roof; sample only its exposed local perimeter. */
    private static boolean isRainingAtResidentialArea(ServerLevel level,ResidenceData.Home home){
        if(!level.isRaining())return false;
        int radius=home.size/2+1;
        int minX=home.pos.getX()-radius,maxX=home.pos.getX()+radius;
        int minZ=home.pos.getZ()-radius,maxZ=home.pos.getZ()+radius;
        for(int x=minX;x<=maxX;x++){
            if(isRainReachingColumn(level,x,minZ)||isRainReachingColumn(level,x,maxZ))return true;
        }
        for(int z=minZ+1;z<maxZ;z++){
            if(isRainReachingColumn(level,minX,z)||isRainReachingColumn(level,maxX,z))return true;
        }
        return false;
    }
    /** Use the actual precipitation surface, not a fixed Y that may sit under eaves or terrain. */
    private static boolean isRainReachingColumn(ServerLevel level,int x,int z){
        BlockPos column=new BlockPos(x,level.getMinY(),z);
        if(!level.hasChunkAt(column))return false;
        int surfaceY=level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,x,z);
        BlockPos precipitationPos=new BlockPos(x,surfaceY,z);
        return level.hasChunkAt(precipitationPos)&&level.isRainingAt(precipitationPos);
    }
    /** Gate only the vanilla resident's request to open a controlled door while its home must stay closed. */
    public static boolean shouldBlockResidentDoorOpening(ServerLevel level,Villager villager,BlockPos requestedPos){
        if(isAuthorizedTransferDoorOpening(level,villager,requestedPos))return false;
        if(villager.level()!=level||!villager.isAlive()||!level.hasChunkAt(requestedPos))return false;
        ResidenceData data=ResidenceData.get(level);
        ResidenceData.Home home=data.owner(villager.getUUID());
        if(home==null||!home.dimension.equals(level.dimension())||!home.residents.contains(villager.getUUID()))return false;
        BlockState requested=level.getBlockState(requestedPos);
        if(!(requested.getBlock() instanceof net.minecraft.world.level.block.DoorBlock)
                ||!requested.is(net.minecraft.tags.BlockTags.WOODEN_DOORS))return false;
        BlockPos lower=requested.getValue(net.minecraft.world.level.block.DoorBlock.HALF)
                ==net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER?requestedPos.below():requestedPos;
        if(!level.hasChunkAt(lower)||!withinDoorBounds(lower,home))return false;
        BlockState lowerState=level.getBlockState(lower);
        return lowerState.getBlock()==requested.getBlock()
                &&lowerState.getValue(net.minecraft.world.level.block.DoorBlock.HALF)
                ==net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER
                &&isDoorClosureRequiredAt(level,data,lower);
    }
    private static boolean isDoorClosureRequiredAt(ServerLevel level,ResidenceData data,BlockPos pos){
        for(ResidenceData.Home home:data.homes())
            if(home.dimension.equals(level.dimension())&&level.hasChunkAt(home.pos)
                    &&withinDoorBounds(pos,home)&&shouldCloseResidentialDoors(level,home))return true;
        return false;
    }
    /** Detect closure-state transitions and watch only the doors found in each loaded home. */
    private void processResidentialWeatherTransitions(ServerLevel level){
        if(level.getGameTime()%WEATHER_TRANSITION_SCAN_INTERVAL!=0L)return;
        ResidenceData data=ResidenceData.get(level);
        Map<String,Boolean> previous=RESIDENTIAL_CLOSURE_STATE.computeIfAbsent(level,ignored->new HashMap<>());
        for(ResidenceData.Home home:new ArrayList<>(data.homes())){
            if(!home.dimension.equals(level.dimension())||home.residents.isEmpty()||!level.hasChunkAt(home.pos)
                    ||!(level.getBlockEntity(home.pos) instanceof ResidentialAnchorBlockEntity))continue;
            String key=homeKey(home);
            boolean closureRequired=shouldCloseResidentialDoors(level,home);
            Boolean wasRequired=previous.put(key,closureRequired);
            if(closureRequired){
                if(!Boolean.TRUE.equals(wasRequired))beginWeatherDoorClosure(level,home);
            }else if(Boolean.TRUE.equals(wasRequired)){
                beginDaytimeDoorOpening(level,home);
            }else if(wasRequired==null){
                // Re-establish the bounded door set after a world/chunk reload so
                // a dry daytime residence returns to its normal open-door state.
                rememberResidentialDoors(level,home);
                beginDaytimeDoorOpening(level,home);
            }
        }
    }
    /** Start a physical resident route for open doors when this loaded home requires closure. */
    private void beginWeatherDoorClosure(ServerLevel level,ResidenceData.Home home){
        if(!home.dimension.equals(level.dimension())||home.residents.isEmpty()||!level.hasChunkAt(home.pos)
                ||!shouldCloseResidentialDoors(level,home)
                ||!(level.getBlockEntity(home.pos) instanceof ResidentialAnchorBlockEntity))return;
        rememberResidentialDoors(level,home);
        cancelHomeDoorRouteForStateChange(level,home);
        queueResidentialDoorTask(level,home,findOpenResidentialDoors(level,home),
                Math.floorDiv(level.getDayTime(),DAY_LENGTH));
    }
    private static void cancelHomeDoorRouteForStateChange(ServerLevel level,ResidenceData.Home home){
        for(UUID id:home.residents)if(level.getEntity(id) instanceof Villager resident
                &&resident.getPersistentData().contains(NIGHT_DOOR_TASK))finishNightDoorClosure(resident);
    }
    /** One bounded scan per loaded residence at the start of each night. */
    private void beginNightDoorClosure(ServerLevel level,long nightPeriod){
        ResidenceData data=ResidenceData.get(level);
        Map<String,Long> processed=NIGHT_DOOR_NIGHTS.computeIfAbsent(level,ignored->new HashMap<>());
        for(ResidenceData.Home home:new ArrayList<>(data.homes())){
            if(!home.dimension.equals(level.dimension())||home.residents.isEmpty()||!level.hasChunkAt(home.pos))continue;
            String homeKey=home.dimension.identifier()+"|"+home.pos.asLong();
            if(processed.getOrDefault(homeKey,Long.MIN_VALUE)==nightPeriod)continue;
            processed.put(homeKey,nightPeriod);
            if(!(level.getBlockEntity(home.pos) instanceof ResidentialAnchorBlockEntity))continue;

            rememberResidentialDoors(level,home);
            List<BlockPos> openDoors=findOpenResidentialDoors(level,home);
            queueResidentialDoorTask(level,home,openDoors,nightPeriod);
            LAST_PERIODIC_DOOR_SCAN.computeIfAbsent(level,ignored->new HashMap<>()).put(homeKey,level.getGameTime());
        }
    }

    private static boolean doorCloserFailed(ServerLevel level,BlockPos door,UUID resident,long now){
        var doors=FAILED_DOOR_CLOSERS.get(level);
        if(doors==null)return false;
        var attempts=doors.get(door.asLong());
        if(attempts==null)return false;
        return attempts.getOrDefault(resident,Long.MIN_VALUE)>now;
    }

    private static void deferDoorRoute(ServerLevel level,BlockPos door,Villager resident,boolean opening,long now){
        RESIDENTIAL_DOOR_COOLDOWNS.computeIfAbsent(level,ignored->new HashMap<>())
                .put(door.asLong(),now+DOOR_RETRY_COOLDOWN);
        if(opening)return;
        FAILED_DOOR_CLOSERS.computeIfAbsent(level,ignored->new HashMap<>())
                .computeIfAbsent(door.asLong(),ignored->new HashMap<>())
                .put(resident.getUUID(),now+4*DOOR_RETRY_COOLDOWN);
        PENDING_OPEN_DOORS.computeIfAbsent(level,ignored->new HashMap<>()).putIfAbsent(door.asLong(),now);
    }

    private void queueResidentialDoorTask(ServerLevel level,ResidenceData.Home home,List<BlockPos> candidates,long period){
        queueResidentialDoorTask(level,home,candidates,period,false);
    }

    private void queueResidentialDoorTask(ServerLevel level,ResidenceData.Home home,List<BlockPos> candidates,long period,boolean open){
        if(candidates.isEmpty()||home.residents.isEmpty()||!level.hasChunkAt(home.pos)
                ||!(level.getBlockEntity(home.pos) instanceof ResidentialAnchorBlockEntity))return;
        long now=level.getGameTime();ResidenceData data=ResidenceData.get(level);
        Map<Long,Long> cooldowns=RESIDENTIAL_DOOR_COOLDOWNS.computeIfAbsent(level,ignored->new HashMap<>());
        cooldowns.entrySet().removeIf(entry->entry.getValue()<=now);
        candidates=candidates.stream().filter(p->withinDoorBounds(p,home)&&level.hasChunkAt(p)
                &&level.getBlockState(p).getBlock() instanceof net.minecraft.world.level.block.DoorBlock
                &&level.getBlockState(p).getValue(net.minecraft.world.level.block.DoorBlock.OPEN)!=open
                &&!transferRouteUsesDoor(level,data,p)
                &&(open||cooldowns.getOrDefault(p.asLong(),Long.MIN_VALUE/2)<=now)).distinct().toList();
        if(candidates.isEmpty())return;

        // At most one resident owns the home's navigation task. New door events join that task.
        for(UUID id:home.residents)if(level.getEntity(id) instanceof Villager active&&active.getPersistentData().contains(NIGHT_DOOR_TASK)){
            CompoundTag task=active.getPersistentData().getCompoundOrEmpty(NIGHT_DOOR_TASK);
            if(task.getBooleanOr("open", false)!=open){finishNightDoorClosure(active);continue;}
            ListTag doors=task.getListOrEmpty("doors");
            Set<Long> already=new HashSet<>();for(int i=0;i<doors.size();i++)already.add(((net.minecraft.nbt.LongTag)doors.get(i)).longValue());
            for(BlockPos pos:candidates)
                if((open||!doorCloserFailed(level,pos,id,now))&&already.add(pos.asLong()))
                    doors.add(net.minecraft.nbt.LongTag.valueOf(pos.asLong()));
            return;
        }

        // Overlapping residential bounds still share a single physical door. Do not
        // let another home's active route start competing for an already assigned one.
        Set<Long> assignedElsewhere=new HashSet<>();
        for(ResidenceData.Home other:data.homes()){
            if(other==home||!other.dimension.equals(level.dimension()))continue;
            for(UUID id:other.residents)if(level.getEntity(id) instanceof Villager active&&active.getPersistentData().contains(NIGHT_DOOR_TASK)){
                CompoundTag task=active.getPersistentData().getCompoundOrEmpty(NIGHT_DOOR_TASK);
                if(task.getLongOr("home", 0L)!=other.pos.asLong())continue;
                ListTag doors=task.getListOrEmpty("doors");
                for(int i=0;i<doors.size();i++)assignedElsewhere.add(((net.minecraft.nbt.LongTag)doors.get(i)).longValue());
            }
        }
        candidates=new ArrayList<>(candidates.stream().filter(pos->!assignedElsewhere.contains(pos.asLong())).toList());
        if(candidates.isEmpty())return;

        // A resident already returning home may still need to close a nearby
        // residential door. The bounded door route temporarily owns navigation;
        // the existing return state resumes after the route completes.
        long phase=Math.floorMod(level.getDayTime(),DAY_LENGTH);
        boolean duringWork=phase<NIGHT_START||phase>=NIGHT_END;
        List<Villager> active=new ArrayList<>();Villager leader=null;
        List<BlockPos> inspectedDoors=candidates;
        for(UUID id:home.residents){
            if(!(level.getEntity(id) instanceof Villager villager)||!villager.isAlive()||villager.isBaby()||villager.isNoAi()
                    ||br.com.kraftcity.military.Military.isSoldier(villager)||villager.isTrading()||villager.getPersistentData().contains(EMERALD_TRANSFER)
                    ||villager.getPersistentData().contains(NIGHT_DOOR_TASK)
                    ||br.com.kraftcity.employment.Employment.fleeing(villager)
                    ||level.isThundering()&&!home.contains(villager.blockPosition())
                    ||duringWork&&!level.isThundering()&&br.com.kraftcity.employment.Employment.active(villager))continue;
            if(!open&&inspectedDoors.stream().allMatch(door->doorCloserFailed(level,door,id,now)))continue;
            if(leader==null)leader=villager;
            active.add(villager);
        }
        if(active.isEmpty())return;
        // At a nighttime door assignment, reconcile sleeping positions and give each
        // awake resident a distinct reachable bed before deciding who is bedless.
        // This is an event-triggered pass, never part of the per-tick path.
        for(Villager resident:active){
            if(resident.isSleeping()){
                BlockPos sleepingBed=resident.getSleepingPos().orElse(null);
                if(sleepingBed!=null&&bedInsideHome(level,sleepingBed,home)
                        &&(data.bedOwner(level.dimension(),sleepingBed)==null||data.ownsBed(level.dimension(),sleepingBed,resident.getUUID())))
                    data.reserveBed(resident.getUUID(),level.dimension(),home.pos,sleepingBed);
            }else if(!level.isThundering()&&!hasValidResidentialBed(level,data,resident,home)){
                BlockPos available=findAvailableBed(level,data,resident,home);
                if(available!=null)data.reserveBed(resident.getUUID(),level.dimension(),home.pos,available);
            }
        }
        List<Villager> awakeWithoutBed=new ArrayList<>();
        for(Villager resident:active)
            if(!resident.isSleeping()&&!hasValidResidentialBed(level,data,resident,home))awakeWithoutBed.add(resident);

        Villager chosen=null;
        if(!awakeWithoutBed.isEmpty()){
            double nearest=Double.MAX_VALUE;
            for(Villager resident:awakeWithoutBed){
                double distance=leader==null?0.0D:resident.distanceToSqr(leader);
                if(chosen==null||distance<nearest){chosen=resident;nearest=distance;}
            }
        }else if(leader!=null&&!leader.isSleeping()){
            chosen=leader;
        }else if(active.stream().allMatch(Villager::isSleeping)){
            // Only wake the first resident when every active resident is asleep.
            chosen=leader;
        }else{
            // If the leader sleeps while another bed-owning resident is already awake,
            // use the first awake resident and leave the leader's bed undisturbed.
            for(Villager resident:active)if(!resident.isSleeping()){chosen=resident;break;}
        }
        if(chosen!=null&&chosen.isSleeping()){
            BlockPos returnBed=chosen.getSleepingPos().orElse(null);
            ResidenceData.BedClaim claim=data.bedClaim(chosen.getUUID());
            if(returnBed==null&&claim!=null&&claim.dimension().equals(level.dimension())&&claim.home().equals(home.pos))returnBed=claim.bed();
            if(returnBed!=null&&bedInsideHome(level,returnBed,home)
                    &&(data.bedOwner(level.dimension(),returnBed)==null||data.ownsBed(level.dimension(),returnBed,chosen.getUUID())))
                data.reserveBed(chosen.getUUID(),level.dimension(),home.pos,returnBed);
            chosen.stopSleeping();chosen.getNavigation().stop();
            chosen.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);chosen.getBrain().eraseMemory(MemoryModuleType.PATH);
        }
        if(chosen==null){
            for(BlockPos door:candidates)cooldowns.put(door.asLong(),now+DOOR_SCAN_INTERVAL);
            return;
        }
        Villager taskOwner=chosen;
        candidates=new ArrayList<>(candidates);
        if(!open)candidates.removeIf(door->doorCloserFailed(level,door,taskOwner.getUUID(),now));
        // Start with the farthest door so the resident closes doors behind itself
        // after passing through them, instead of reopening a nearer door to reach
        // the next assignment.
        candidates.sort(Comparator.<BlockPos>comparingDouble(taskOwner.blockPosition()::distSqr).reversed()
                .thenComparing(Comparator.naturalOrder()));
        ListTag doors=new ListTag();for(BlockPos door:candidates)doors.add(net.minecraft.nbt.LongTag.valueOf(door.asLong()));
        CompoundTag task=new CompoundTag();task.putLong("home",home.pos.asLong());task.putString("dimension",home.dimension.identifier().toString());
        task.putLong("night",period);task.putLong("started",now);task.putLong("last_progress",now);task.putLong("last_pos",chosen.blockPosition().asLong());
        task.putLong("last_route_attempt",Long.MIN_VALUE/2);task.putInt("index",0);task.putInt("attempts",0);task.putBoolean("open",open);task.put("doors",doors);
        clearNightWander(chosen,true);
        chosen.getPersistentData().put(NIGHT_DOOR_TASK,task);
    }

    private static String homeKey(ResidenceData.Home home){
        return home.dimension.identifier()+"|"+home.pos.asLong();
    }

    /** One bounded scan at a weather/night transition; later checks touch only these door positions. */
    private static void rememberResidentialDoors(ServerLevel level,ResidenceData.Home home){
        Map<String,Set<Long>> watches=RESIDENTIAL_DOOR_WATCHES.computeIfAbsent(level,ignored->new HashMap<>());
        String key=homeKey(home);
        if(watches.containsKey(key))return;
        Set<Long> doors=new HashSet<>();
        int radius=home.size/2;
        int minX=home.pos.getX()-radius-1,maxX=home.pos.getX()+radius+1;
        int minY=home.pos.getY(),maxY=home.pos.getY()+home.height()+1;
        int minZ=home.pos.getZ()-radius-1,maxZ=home.pos.getZ()+radius+1;
        for(int y=minY;y<=maxY;y++)for(int x=minX;x<=maxX;x++)for(int z=minZ;z<=maxZ;z++){
            BlockPos pos=new BlockPos(x,y,z);
            if(!level.hasChunkAt(pos))continue;
            BlockState state=level.getBlockState(pos);
            if(state.getBlock() instanceof net.minecraft.world.level.block.DoorBlock
                    &&state.is(net.minecraft.tags.BlockTags.WOODEN_DOORS)
                    &&state.getValue(net.minecraft.world.level.block.DoorBlock.HALF)==net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER)
                doors.add(pos.asLong());
        }
        watches.put(key,doors);
    }

    /** Return only open doors from the residence's cached wooden-door map. */
    private static List<BlockPos> findOpenResidentialDoors(ServerLevel level,ResidenceData.Home home){
        rememberResidentialDoors(level,home);
        Set<Long> doors=RESIDENTIAL_DOOR_WATCHES.getOrDefault(level,Map.of()).get(homeKey(home));
        if(doors==null||doors.isEmpty())return List.of();
        List<BlockPos> open=new ArrayList<>();
        for(long encoded:doors){
            BlockPos pos=BlockPos.of(encoded);
            if(!withinDoorBounds(pos,home)||!level.hasChunkAt(pos))continue;
            BlockState state=level.getBlockState(pos);
            if(state.getBlock() instanceof net.minecraft.world.level.block.DoorBlock
                    &&state.is(net.minecraft.tags.BlockTags.WOODEN_DOORS)
                    &&state.getValue(net.minecraft.world.level.block.DoorBlock.HALF)==net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER
                    &&state.getValue(net.minecraft.world.level.block.DoorBlock.OPEN))open.add(pos.immutable());
        }
        return open;
    }

    /** Reopen only cached residential wooden doors when daytime is dry. */
    private void beginDaytimeDoorOpening(ServerLevel level,ResidenceData.Home home){
        if(shouldCloseResidentialDoors(level,home)||!home.dimension.equals(level.dimension())
                ||home.residents.isEmpty()||!level.hasChunkAt(home.pos)
                ||!(level.getBlockEntity(home.pos) instanceof ResidentialAnchorBlockEntity))return;
        Set<Long> watched=RESIDENTIAL_DOOR_WATCHES.getOrDefault(level,Map.of()).get(homeKey(home));
        if(watched==null||watched.isEmpty())return;
        for(long encoded:watched){
            BlockPos pos=BlockPos.of(encoded);
            if(!level.hasChunkAt(pos)||isDoorClosureRequiredAt(level,ResidenceData.get(level),pos))continue;
            BlockState state=level.getBlockState(pos);
            if(state.getBlock() instanceof net.minecraft.world.level.block.DoorBlock
                    &&state.is(net.minecraft.tags.BlockTags.WOODEN_DOORS)
                    &&state.getValue(net.minecraft.world.level.block.DoorBlock.HALF)==net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER
                    &&!state.getValue(net.minecraft.world.level.block.DoorBlock.OPEN))
                ((net.minecraft.world.level.block.DoorBlock)state.getBlock()).setOpen(null,level,state,pos,true);
        }
    }

    private static boolean hasValidResidentialBed(ServerLevel level,ResidenceData data,Villager resident,ResidenceData.Home home){
        ResidenceData.BedClaim claim=data.bedClaim(resident.getUUID());
        if(claim==null||!claim.dimension().equals(level.dimension())||!claim.home().equals(home.pos)
                ||!data.ownsBed(level.dimension(),claim.bed(),resident.getUUID())||!bedInsideHome(level,claim.bed(),home))return false;
        BlockState state=level.getBlockState(claim.bed());
        return state.getValue(BedBlock.PART)==net.minecraft.world.level.block.state.properties.BedPart.HEAD
                &&!state.getValue(BedBlock.OCCUPIED);
    }

    /** Returns true while this resident's bounded door-closing task owns navigation. */
    private boolean tickNightDoorClosure(ServerLevel level,Villager villager){
        var entityData=villager.getPersistentData();
        if(!entityData.contains(NIGHT_DOOR_TASK))return false;
        net.minecraft.nbt.CompoundTag task=entityData.getCompoundOrEmpty(NIGHT_DOOR_TASK);
        ResidenceData data=ResidenceData.get(level);
        ResidenceData.Home home=data.owner(villager.getUUID());
        long homePos=task.getLongOr("home", 0L);
        if(home==null||!home.dimension.equals(level.dimension())||home.pos.asLong()!=homePos
                ||!home.residents.contains(villager.getUUID())
                ||!task.getStringOr("dimension", "").equals(level.dimension().identifier().toString())
                ||!level.hasChunkAt(home.pos)
                ||!(level.getBlockEntity(home.pos) instanceof ResidentialAnchorBlockEntity)){
            finishNightDoorClosure(villager);return true;
        }
        long now=level.getGameTime();
        boolean opening=task.getBooleanOr("open", false);
        if(shouldCloseResidentialDoors(level,home)==opening||now-task.getLongOr("started", 0L)>10_000L
                ||villager.isSleeping()||villager.isNoAi()||br.com.kraftcity.military.Military.isSoldier(villager)||villager.isTrading()
                ||entityData.contains(EMERALD_TRANSFER)){
            finishNightDoorClosure(villager);return true;
        }

        net.minecraft.nbt.ListTag doors=task.getListOrEmpty("doors");
        int index=task.getIntOr("index", 0);
        // Stop the route before closing at arm's reach. If the navigation goal remains
        // active, vanilla DoorInteractGoal can reopen the door on the very next step.
        while(index<doors.size()){
            BlockPos doorPos=BlockPos.of(((net.minecraft.nbt.LongTag)doors.get(index)).longValue());
            if(!level.hasChunkAt(doorPos)){
                index++;task.putInt("index",index);task.putInt("attempts",0);task.remove("route_door");continue;
            }
            if(opening&&isDoorClosureRequiredAt(level,data,doorPos)){
                index++;task.putInt("index",index);task.putInt("attempts",0);task.remove("route_door");continue;
            }
            BlockState state=level.getBlockState(doorPos);
            if(!(state.getBlock() instanceof net.minecraft.world.level.block.DoorBlock door)
                    ||!state.is(net.minecraft.tags.BlockTags.WOODEN_DOORS)
                    ||state.getValue(net.minecraft.world.level.block.DoorBlock.HALF)!=net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER
                    ||state.getValue(net.minecraft.world.level.block.DoorBlock.OPEN)==opening){
                index++;task.putInt("index",index);task.putInt("attempts",0);task.remove("route_door");continue;
            }
            if(villager.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(doorPos))<=2.25D){
                if(!opening&&(transferRouteUsesDoor(level,data,doorPos)
                        || br.com.kraftcity.employment.WorkerGates.residentCrossingDoor(level, doorPos, villager))) return true;
                villager.getNavigation().stop();
                villager.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
                villager.getBrain().eraseMemory(MemoryModuleType.PATH);
                door.setOpen(villager,level,state,doorPos,opening);
                index++;task.putInt("index",index);task.putInt("attempts",0);task.remove("route_door");
                task.putLong("last_progress",now);task.putLong("last_pos",villager.blockPosition().asLong());
                continue;
            }

            BlockPos currentPos=villager.blockPosition();
            if(currentPos.asLong()!=task.getLongOr("last_pos", 0L)){
                task.putLong("last_pos",currentPos.asLong());task.putLong("last_progress",now);
            }else if(now-task.getLongOr("last_progress", 0L)>=200L){
                villager.getNavigation().stop();
                int attempts=task.getIntOr("attempts", 0)+1;task.putInt("attempts",attempts);
                task.putLong("last_progress",now);task.remove("route_door");
                if(attempts>=3){deferDoorRoute(level,doorPos,villager,opening,now);
                    index++;task.putInt("index",index);task.putInt("attempts",0);continue;}
            }

            long routeAttempt=task.getLongOr("last_route_attempt", 0L);
            if(task.contains("route_door")&&task.getLongOr("route_door", 0L)==doorPos.asLong()
                    &&!villager.getNavigation().isDone())return true;
            if(now-routeAttempt<20L)return true;
            task.putLong("last_route_attempt",now);
            // Keep door duties on the residential floor when an interior approach exists.
            BlockPos approach=insideResidence(villager.blockPosition(),home)
                    ?findApproach(level,doorPos,villager,pos->insideResidence(pos,home),false,
                        pos->false,path->pathStaysInside(path,home)):null;
            if(approach==null)approach=findApproach(level,doorPos,villager,pos->true,false);
            Path path=approach==null?null:br.com.kraftcity.employment.ResidentWorkplaceRoutes.planResidentialApproach(villager,approach);
            if(path==null||!path.canReach()||path.getNodeCount()<=1){
                int attempts=task.getIntOr("attempts", 0)+1;task.putInt("attempts",attempts);
                if(attempts>=3){deferDoorRoute(level,doorPos,villager,opening,now);
                    index++;task.putInt("index",index);task.putInt("attempts",0);task.remove("route_door");}
                return true;
            }
            task.putLong("route_door",doorPos.asLong());
            task.putLong("last_progress",now);task.putLong("last_pos",currentPos.asLong());
            villager.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            villager.getBrain().eraseMemory(MemoryModuleType.PATH);
            villager.getNavigation().moveTo(path,NIGHT_DOOR_WALK_SPEED);
            return true;
        }
        long phase=Math.floorMod(level.getDayTime(),DAY_LENGTH);
        if(!opening&&phase>=NIGHT_START&&phase<NIGHT_END)
            entityData.putBoolean(NIGHT_DOOR_BED_RETURN,true);
        finishNightDoorClosure(villager);
        return true;
    }

    private static void finishNightDoorClosure(Villager villager){
        clearNightWander(villager,true);
        boolean opening=villager.getPersistentData().getCompoundOrEmpty(NIGHT_DOOR_TASK).getBooleanOr("open", false);
        villager.getPersistentData().remove(NIGHT_DOOR_TASK);
        // Closed-door routes resume a bed anchor or interior stroll. A daylight
        // reopening route ends without scheduling night-only movement.
        if(!opening)villager.getPersistentData().putBoolean(NIGHT_DOOR_RESUME,true);
        villager.getNavigation().stop();
        villager.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
        villager.getBrain().eraseMemory(MemoryModuleType.PATH);
    }
    @SubscribeEvent public void onProductionSleepFinished(SleepFinishedTimeEvent event){
        if(event.getLevel() instanceof ServerLevel level){
            long levelTime=event.getNewTime();
            PRODUCTION_CLOCKS.put(level,new DawnSample(level.getGameTime(),levelTime));
            processProductionDawn(level,level.getServer().overworld().getGameTime());
        }
    }
    private void processProductionDawn(ServerLevel level,long gameTime){
        ResidenceData data=ResidenceData.get(level);
        long eventId=data.nextProductionDawnEventId();
        for(ResidenceData.Home home:new ArrayList<>(data.homes()))
            if(home.dimension.equals(level.dimension())&&!home.residents.isEmpty())
                data.queueProductionDawn(home,gameTime+ResidenceConfig.PAYMENT_DELAY_TICKS.get(),eventId);
    }
    private void processLoadedProduction(ServerLevel level,long currentGameTime){
        ResidenceData data=ResidenceData.get(level);
        for(ResidenceData.Home home:new ArrayList<>(data.homes())){
            if(!home.dimension.equals(level.dimension())||!level.hasChunkAt(home.pos))continue;
            if(!(level.getBlockEntity(home.pos) instanceof ResidentialAnchorBlockEntity anchor))continue;
            anchor.flushPendingFragments();
            for(ResidenceData.PendingProduction task:new ArrayList<>(home.pendingProduction)){
                if(currentGameTime<task.dueGameTime())continue;
                int[] resources=AnchorMenu.countResources(level,home);
                List<UUID> residents=new ArrayList<>(home.residents);
                for(UUID id:residents)if(level.getEntity(id) instanceof Villager resident)data.updateResidentAge(resident);
                List<ProductionAllocation> allocations=allocateDailyProduction(residents,resources,data::residentIsBaby);
                int[] credited=new int[residents.size()];int fragments=0;
                for(int i=0;i<residents.size();i++){
                    credited[i]=data.previewResidentFragmentCredit(residents.get(i),allocations.get(i).fragments());
                    fragments+=credited[i];
                }
                long eventId=task.period()==Long.MIN_VALUE?data.nextProductionDawnEventId():task.period();
                boolean recorded=anchor.recordDailyProduction(eventId,fragments);
                if(recorded&&fragments>0){
                    for(int i=0;i<residents.size();i++)if(credited[i]>0)
                        data.creditResidentFragments(residents.get(i),credited[i]);
                    playProductionBell(level,residents);
                    data.queueCollection(home,eventId,currentGameTime+ResidenceConfig.COLLECTION_DELAY_TICKS.get());
                }
                data.completeProductionDawn(home,task);
            }
        }
    }
    public static final double COURIER_WALK_SPEED=.5D;
    private static final java.util.Map<ServerLevel,java.util.Map<BlockPos,Long>> COLLECTION_SEARCH_AFTER=new java.util.WeakHashMap<>();
    private void beginScheduledCollections(ServerLevel level,long currentGameTime){
        ResidenceData data=ResidenceData.get(level);
        for(ResidenceData.Home home:new ArrayList<>(data.homes())){
            if(!home.dimension.equals(level.dimension())||home.residents.isEmpty())continue;
            if(!civilianWorkHours(level.getDayTime())||level.isThundering())continue;
            // One courier per residence; an unloaded/busy first UUID must not block other residents.
            boolean alreadyDelivering=false;
            for(UUID id:home.residents)if(level.getEntity(id) instanceof Villager resident
                    &&resident.getPersistentData().contains(EMERALD_TRANSFER)){alreadyDelivering=true;break;}
            if(alreadyDelivering)continue;
            if(!level.hasChunkAt(home.pos)||!(level.getBlockEntity(home.pos) instanceof ResidentialAnchorBlockEntity anchor))continue;
            var pending=data.dueCollection(home,currentGameTime);
            if(anchor.isEmpty()){
                if(pending!=null)data.completeCollection(home,pending);
                continue;
            }
            if(pending==null&&!home.pendingCollections.isEmpty())continue;
            if(home.mealCourier!=null&&level.getEntity(home.mealCourier) instanceof Villager foodCourier
                    &&ResidentialMeals.ownsNavigation(foodCourier))continue;
            var attempts=COLLECTION_SEARCH_AFTER.computeIfAbsent(level,l->new java.util.HashMap<>());
            if(currentGameTime<attempts.getOrDefault(home.pos,Long.MIN_VALUE))continue;
            attempts.put(home.pos,currentGameTime+40L);
            var destination=ResidenceChestBinding.target(level,anchor);
            if(destination==null||!level.hasChunkAt(destination.pos()))continue;
            var ordered=new ArrayList<>(home.residents);
            ordered.sort(Comparator.comparingInt(id->br.com.kraftcity.employment.EmploymentData.get(level).assigned(id)==null?0:1));
            for(UUID id:ordered){
                if(!(level.getEntity(id) instanceof Villager villager)||!villager.isAlive()||villager.isBaby()
                        ||villager.isNoAi()||villager.isSleeping()||villager.isTrading()
                        ||ResidentialMeals.ownsNavigation(villager)||!eligibleCourier(level,villager)
                        ||currentGameTime<villager.getPersistentData().getLongOr("residenciasaldeoes_courier_retry_after", 0L))continue;
                if(!ResidenceChestBinding.hasSpace(level,destination,villager))continue;
                BlockPos homeApproach=findApproach(level,home.pos,villager);
                if(homeApproach==null)continue;
                BlockPos chestApproach=findApproach(level,destination.pos(),villager);
                if(chestApproach==null)continue;
                CompoundTag job=new CompoundTag();
                job.putLong("anchor",home.pos.asLong());
                job.putLong("chest",destination.pos().asLong());
                job.store("destination_id", net.minecraft.core.UUIDUtil.CODEC,destination.id());
                job.putLong("period",pending==null?Long.MIN_VALUE:pending.period());
                job.putLong("started",currentGameTime);
                job.put("previous_hand",br.com.kraftcity.persistence.ItemStackNbt.write(villager.getItemBySlot(EquipmentSlot.MAINHAND)));
                job.putLong("home_approach",homeApproach.asLong());
                job.putLong("chest_approach",chestApproach.asLong());
                job.putInt("stage",0);
                job.putLong("last_progress",currentGameTime);
                job.putLong("last_progress_pos",villager.blockPosition().asLong());
                villager.getPersistentData().put(EMERALD_TRANSFER,job);
                break;
            }
        }
    }

    static boolean eligibleCourier(ServerLevel level,Villager resident){
        if(br.com.kraftcity.employment.Employment.fleeing(resident)||resident.isSleeping()||resident.isTrading()
                ||resident.isPassenger()||resident.getTarget()!=null||resident.getPersistentData().contains(NIGHT_DOOR_TASK))return false;
        var station=br.com.kraftcity.employment.EmploymentData.get(level).assigned(resident.getUUID());
        if(station==null)return !br.com.kraftcity.military.Military.isSoldier(resident);
        if(!br.com.kraftcity.employment.Employment.valid(level,resident))return false;
        if(br.com.kraftcity.military.Military.military(station))
            return br.com.kraftcity.military.Military.onDuty(level,station)&&!station.military.read("target", net.minecraft.core.UUIDUtil.CODEC).isPresent()
                &&!station.military.getBooleanOr("guard_order", false)
                &&br.com.kraftcity.military.Military.canCarryResidentialSupplies(station);
        return civilianWorkHours(level.getDayTime())&&!level.isThundering();
    }

    static boolean eligibleMealCourier(ServerLevel level,Villager resident){
        if(!sunsetHours(level.getDayTime()))return eligibleCourier(level,resident);
        if(resident.isSleeping()||resident.isTrading()||resident.isPassenger()||resident.getTarget()!=null
                ||resident.getPersistentData().contains(NIGHT_DOOR_TASK)
                ||br.com.kraftcity.employment.Employment.fleeing(resident))return false;
        var station=br.com.kraftcity.employment.EmploymentData.get(level).assigned(resident.getUUID());
        return station==null?!br.com.kraftcity.military.Military.isSoldier(resident)
                :!br.com.kraftcity.military.Military.military(station)
                    &&br.com.kraftcity.employment.Employment.valid(level,resident);
    }

    static BlockPos findApproach(ServerLevel level,BlockPos target,Villager villager){
        return findApproach(level,target,villager,pos->true);
    }
    static BlockPos findApproach(ServerLevel level,BlockPos target,Villager villager,java.util.function.Predicate<BlockPos> permitted){
        return findApproach(level,target,villager,permitted,true);
    }
    static BlockPos findApproach(ServerLevel level,BlockPos target,Villager villager,
                                java.util.function.Predicate<BlockPos> permitted,boolean allowPartial){
        return findApproach(level,target,villager,permitted,allowPartial,pos->false,path->true);
    }

    static BlockPos findApproach(ServerLevel level,BlockPos target,Villager villager,
                                java.util.function.Predicate<BlockPos> permitted,boolean allowPartial,
                                java.util.function.Predicate<BlockPos> alternateRoute,
                                java.util.function.Predicate<Path> usableRoute){
        return findApproach(level,target,villager,permitted,allowPartial,alternateRoute,usableRoute,false);
    }

    static BlockPos findFoodApproach(ServerLevel level,BlockPos target,Villager villager,
                                    java.util.function.Predicate<BlockPos> permitted,boolean allowPartial,
                                    java.util.function.Predicate<BlockPos> alternateRoute,
                                    java.util.function.Predicate<Path> usableRoute){
        return findApproach(level,target,villager,permitted,allowPartial,alternateRoute,usableRoute,true);
    }

    private static BlockPos findApproach(ServerLevel level,BlockPos target,Villager villager,
                                         java.util.function.Predicate<BlockPos> permitted,boolean allowPartial,
                                         java.util.function.Predicate<BlockPos> alternateRoute,
                                         java.util.function.Predicate<Path> usableRoute, boolean food){
        List<BlockPos> approaches=new ArrayList<>();
        // A floor-embedded anchor is approached one block ABOVE its own Y.
        // Allow passable non-air blocks, while checking the villager's full body clearance.
        for(Direction direction:Direction.Plane.HORIZONTAL)for(int dy=-1;dy<=1;dy++){
            BlockPos candidate=target.relative(direction).offset(0,dy,0);
            if(!permitted.test(candidate)||!level.hasChunkAt(candidate)||!level.hasChunkAt(candidate.below()))continue;
            if(level.getBlockState(candidate.below()).getCollisionShape(level,candidate.below()).isEmpty())continue;
            var offset=net.minecraft.world.phys.Vec3.atBottomCenterOf(candidate).subtract(villager.position());
            if(level.noCollision(villager,villager.getBoundingBox().move(offset)))approaches.add(candidate);
        }
        approaches.sort(Comparator.<BlockPos>comparingDouble(p->villager.blockPosition().distSqr(p)).thenComparing(Comparator.naturalOrder()));
        if (food && approaches.size() > 1) {
            // These targets are adjacent to the same serving block. Share the A* search and
            // its navigation region instead of exploring the same inaccessible floor for each seat.
            var path = br.com.kraftcity.employment.ResidentWorkplaceRoutes.planResidentialApproach(villager,
                    new java.util.LinkedHashSet<>(approaches));
            if (path != null && path.canReach() && usableRoute.test(path)) return path.getTarget();
            if (path == null || !path.canReach()) {
                for (var candidate : approaches) if (alternateRoute.test(candidate)) return candidate;
                if (allowPartial && path != null && path.getNodeCount() > 1 && usableRoute.test(path)) return path.getTarget();
                if (!allowPartial) return null;
            }
            // Another seat can have a safe route even if the combined result uses an unsafe drop.
        }
        var partialPaths=new LinkedHashMap<BlockPos,Path>();
        for(BlockPos candidate:approaches){
            Path path=br.com.kraftcity.employment.ResidentWorkplaceRoutes.planResidentialApproach(villager,candidate);
            if(path==null)continue;
            if(path.canReach()){
                if(usableRoute.test(path))return candidate;
            }else if(allowPartial&&path.getNodeCount()>1){
                partialPaths.put(candidate,path);
            }
        }
        for(BlockPos candidate:approaches)if(alternateRoute.test(candidate))return candidate;
        // Partial routes allow physical approach toward a door or a destination outside the initial search range.
        // Collection/deposit still require arrival; a stalled route is bounded and preserves cargo.
        for(var partial:partialPaths.entrySet()){
            if(usableRoute.test(partial.getValue()))return partial.getKey();
        }
        return null;
    }
    public static boolean deliveringFragments(Villager villager) {
        return villager.getPersistentData().contains(EMERALD_TRANSFER);
    }

    public static void interruptFragmentDelivery(ServerLevel level, Villager villager) {
        if (deliveringFragments(villager)) {
            finishEmeraldTransfer(level, villager, villager.getPersistentData().getCompoundOrEmpty(EMERALD_TRANSFER), true);
        }
    }

    private boolean tickEmeraldTransfer(ServerLevel level,Villager villager){

        if(!villager.getPersistentData().contains(EMERALD_TRANSFER))return false;
        CompoundTag job=villager.getPersistentData().getCompoundOrEmpty(EMERALD_TRANSFER);
        ResidenceData.Home owner=ResidenceData.get(level).owner(villager.getUUID());
        BlockPos anchorPos=BlockPos.of(job.getLongOr("anchor", 0L)),chestPos=BlockPos.of(job.getLongOr("chest", 0L));
        if(owner==null||!owner.dimension.equals(level.dimension())||!anchorPos.equals(owner.pos)){
            finishEmeraldTransfer(level,villager,job,true);
            return true;
        }
        if(!level.hasChunkAt(anchorPos)){
            villager.getNavigation().stop();
            return true;
        }
        var anchor=level.getBlockEntity(anchorPos) instanceof ResidentialAnchorBlockEntity placed?placed:null;
        var destination=anchor==null?null:ResidenceChestBinding.target(level,anchor);
        if(destination==null||!job.read("destination_id", net.minecraft.core.UUIDUtil.CODEC).isPresent()||!destination.id().equals(job.read("destination_id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())
                ||!chestPos.equals(destination.pos())||!eligibleCourier(level,villager)){
            finishEmeraldTransfer(level,villager,job,true);
            return true;
        }
        long now=level.getServer().overworld().getGameTime();
        long position=villager.blockPosition().asLong();
        if(!job.contains("last_progress")||position!=job.getLongOr("last_progress_pos", 0L)){
            job.putLong("last_progress",now);job.putLong("last_progress_pos",position);
        }else if(now-job.getLongOr("last_progress", 0L)>200L){
            finishEmeraldTransfer(level,villager,job,true);
            villager.getPersistentData().putLong("residenciasaldeoes_courier_retry_after",now+200L);
            return true;
        }
        villager.getBrain().stopAll(level,villager);
        villager.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
        villager.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.PATH);
        if(level.getGameTime()-job.getLongOr("started", 0L)>12_000L){finishEmeraldTransfer(level,villager,job,true);return true;}
        int stage=job.getIntOr("stage", 0);
        BlockPos target=BlockPos.of(stage==1?job.getLongOr("chest_approach", 0L):job.getLongOr("home_approach", 0L));
        if(!level.hasChunkAt(target)){finishEmeraldTransfer(level,villager,job,true);return true;}
        if(villager.blockPosition().distSqr(target)<2.25D){
            if(job.getIntOr("stage", 0)==0){
                List<ItemStack> cargo=anchor.takeAvailableFragments(ResidenceConfig.MAX_FRAGMENTS_PER_TRIP.get());
                if(cargo.isEmpty()){
                    completeEmeraldCollection(level,villager,owner,job,now);
                    return true;
                }
                ListTag items=new ListTag();for(ItemStack stack:cargo)items.add(br.com.kraftcity.persistence.ItemStackNbt.write(stack));job.put("cargo",items);
                ResidenceData data=ResidenceData.get(level);
                writeTransferSources(job,data.reserveResidentFragments(level.dimension(),anchorPos,countFragments(cargo)));
                job.putInt("stage",1);villager.getPersistentData().put(EMERALD_TRANSFER,job);
                villager.getNavigation().stop();

            }else if(stage==1){
                var tile=level.getBlockEntity(chestPos);
                var chest=tile instanceof br.com.residenciasaldeoes.block.EmeraldChestBlockEntity emerald?emerald:null;
                var inventory=chest==null?ResidenceChestBinding.inventory(level,chestPos,villager,
                    br.com.kraftcity.logistics.DiscardChests.interactionSide(chestPos,villager)):null;
                if(chest==null&&inventory==null){
                    finishEmeraldTransfer(level,villager,job,true);
                    return true;
                }
                if(!ResidenceChestBinding.canDeposit(level,destination,villager)
                        ||!destination.equals(ResidenceChestBinding.target(level,anchor))){
                    finishEmeraldTransfer(level,villager,job,true);
                    return true;
                }
                List<ItemStack> remainder=new ArrayList<>();
                int delivered=0;
                for(ItemStack stack:readTransferCargo(job)){
                    int before=stack.getCount();
                    if(chest!=null)chest.insertFragments(stack);
                    else stack=net.neoforged.neoforge.items.ItemHandlerHelper.insertItemStacked(inventory,stack,false);
                    delivered+=before-stack.getCount();
                    if(!stack.isEmpty())remainder.add(stack);
                }
                ResidenceData data=ResidenceData.get(level);
                writeTransferSources(job,data.deliverResidentFragments(readTransferSources(job),delivered));
                if(chest==null&&delivered>0)br.com.kraftcity.logistics.DiscardLids.afterApproval(level,tile,villager);
                job.remove("deposit_started");
                if(remainder.isEmpty()){
                    job.remove("cargo");
                    anchor.flushPendingFragments();
                    if(anchor.isEmpty()){
                        completeEmeraldCollection(level,villager,owner,job,now);
                        return true;
                    }
                    job.putInt("stage",0);
                }else{
                    ListTag items=new ListTag();
                    for(ItemStack stack:remainder)items.add(br.com.kraftcity.persistence.ItemStackNbt.write(stack));
                    job.put("cargo",items);
                    job.putInt("stage",2);
                }
                villager.getPersistentData().put(EMERALD_TRANSFER,job);
                villager.getNavigation().stop();
            }else{
                List<ItemStack> remainder=readTransferCargo(job);
                ResidenceData data=ResidenceData.get(level);
                anchor.restoreFragments(remainder);
                data.releaseResidentFragments(readTransferSources(job));
                job.remove("resident_fragment_sources");
                finishEmeraldTransfer(level,villager,job,false);
            }
        }else{
            var navigation=villager.getNavigation();
            if(navigation.isDone()||!target.equals(navigation.getTargetPos())){
                var route=br.com.kraftcity.employment.ResidentWorkplaceRoutes.planResidentialApproach(villager,target);
                if(route!=null&&route.canReach())navigation.moveTo(route,COURIER_WALK_SPEED);
                else navigation.moveTo(target.getX()+.5D,target.getY(),target.getZ()+.5D,COURIER_WALK_SPEED);
            }
        }
        openTransferDoors(level,villager);
        return true;
    }

    private static void completeEmeraldCollection(ServerLevel level,Villager villager,ResidenceData.Home home,
                                                   CompoundTag job,long now){
        var data=ResidenceData.get(level);
        var pending=data.dueCollection(home,now);
        if(pending!=null&&pending.period()==job.getLongOr("period", 0L))data.completeCollection(home,pending);
        finishEmeraldTransfer(level,villager,job,false);
    }

    private static void openTransferDoors(ServerLevel level,Villager villager){
        net.minecraft.world.level.pathfinder.Path path=villager.getNavigation().getPath();
        ResidenceData data=ResidenceData.get(level);
        ResidenceData.Home home=data.owner(villager.getUUID());
        if(home==null||!home.dimension.equals(level.dimension())||!home.residents.contains(villager.getUUID()))return;
        CompoundTag job=villager.getPersistentData().getCompoundOrEmpty(EMERALD_TRANSFER);
        BlockPos target=BlockPos.of(job.getLongOr(job.getIntOr("stage", 0)==1?"chest_approach":"home_approach", 0L));
        Set<Long> routeDoors=new LinkedHashSet<>();
        if(path!=null)for(int index=Math.max(0,path.getNextNodeIndex()-1);index<Math.min(path.getNodeCount(),path.getNextNodeIndex()+2);index++){
            BlockPos node=path.getNode(index).asBlockPos();
            if(villager.blockPosition().distSqr(node)<=4D)routeDoors.add(node.asLong());
        }
        String residenceKey=homeKey(home);
        if(!RESIDENTIAL_DOOR_WATCHES.getOrDefault(level,Map.of()).containsKey(residenceKey))rememberResidentialDoors(level,home);
        for(long encoded:RESIDENTIAL_DOOR_WATCHES.getOrDefault(level,Map.of()).getOrDefault(residenceKey,Set.of())){
            BlockPos door=BlockPos.of(encoded);
            if(villager.blockPosition().distSqr(door)<=4D&&transferHeadingCrossesDoor(villager,target,door))routeDoors.add(encoded);
        }
        for(long encoded:routeDoors){
            BlockPos pos=BlockPos.of(encoded);
            if(villager.blockPosition().distSqr(pos)>4D||!level.hasChunkAt(pos))continue;
            var state=level.getBlockState(pos);
            if(state.getBlock() instanceof net.minecraft.world.level.block.DoorBlock
                    &&state.getValue(net.minecraft.world.level.block.DoorBlock.HALF)==net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER){pos=pos.below();state=level.getBlockState(pos);}
            if(state.getBlock() instanceof net.minecraft.world.level.block.DoorBlock door
                    &&state.is(net.minecraft.tags.BlockTags.WOODEN_DOORS)
                    &&state.getValue(net.minecraft.world.level.block.DoorBlock.HALF)
                    ==net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER
                    &&withinDoorBounds(pos,home)&&level.hasChunkAt(pos)){
                recordTransferDoor(job,pos);
                boolean openedForPassage=false;
                if(!state.getValue(net.minecraft.world.level.block.DoorBlock.OPEN)
                        &&villager.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(pos))<=2.25D){
                    TransferDoorPermission previous=TRANSFER_DOOR_PERMISSION.get();
                    TRANSFER_DOOR_PERMISSION.set(new TransferDoorPermission(villager.getUUID(),level.dimension(),pos.immutable()));
                    try{door.setOpen(villager,level,state,pos,true);openedForPassage=level.getBlockState(pos).getValue(net.minecraft.world.level.block.DoorBlock.OPEN);}
                    finally{if(previous==null)TRANSFER_DOOR_PERMISSION.remove();else TRANSFER_DOOR_PERMISSION.set(previous);}
                }
                if(openedForPassage){
                    // The original path was planned while this door was closed and
                    // can terminate at its threshold. Drop it and re-plan to the
                    // existing route target now that the passage is physically open.
                    villager.getNavigation().stop();
                    villager.getNavigation().moveTo(target.getX()+.5D,target.getY(),target.getZ()+.5D,COURIER_WALK_SPEED);
                }
                java.util.Set<net.minecraft.core.GlobalPos> doors=villager.getBrain()
                        .getMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.DOORS_TO_CLOSE)
                        .orElseGet(java.util.HashSet::new);
                doors.add(net.minecraft.core.GlobalPos.of(level.dimension(),pos));
                villager.getBrain().setMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.DOORS_TO_CLOSE,doors);
            }
        }
        villager.getPersistentData().put(EMERALD_TRANSFER,job);
    }
    /** A nearby residential door may truncate a ground path; let the courier open it before replanning. */
    private static boolean transferHeadingCrossesDoor(Villager villager,BlockPos target,BlockPos door){
        net.minecraft.world.phys.Vec3 start=villager.position().add(0.0D,villager.getBbHeight()*0.5D,0.0D);
        net.minecraft.world.phys.Vec3 end=net.minecraft.world.phys.Vec3.atCenterOf(target);
        net.minecraft.world.phys.Vec3 segment=end.subtract(start);double lengthSquared=segment.lengthSqr();
        if(lengthSquared<1.0E-6D)return false;
        net.minecraft.world.phys.Vec3 doorCenter=net.minecraft.world.phys.Vec3.atCenterOf(door);
        double progress=Math.max(0.0D,Math.min(1.0D,doorCenter.subtract(start).dot(segment)/lengthSquared));
        net.minecraft.world.phys.Vec3 closest=start.add(segment.scale(progress));
        return progress>0.0D&&progress<1.0D&&closest.distanceToSqr(doorCenter)<=0.64D;
    }
    private static int countFragments(List<ItemStack> stacks){return stacks.stream().filter(s->!s.isEmpty()).mapToInt(ItemStack::getCount).sum();}
    private static List<ResidenceData.ResidentFragmentSource> readTransferSources(CompoundTag job){
        List<ResidenceData.ResidentFragmentSource> sources=new ArrayList<>();ListTag list=job.getListOrEmpty("resident_fragment_sources");
        for(int i=0;i<list.size();i++){CompoundTag entry=list.getCompoundOrEmpty(i);if(entry.read("resident", net.minecraft.core.UUIDUtil.CODEC).isPresent()&&entry.getIntOr("amount", 0)>0)
            sources.add(new ResidenceData.ResidentFragmentSource(entry.read("resident", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(),entry.getIntOr("amount", 0)));}
        return sources;
    }
    private static void writeTransferSources(CompoundTag job,List<ResidenceData.ResidentFragmentSource> sources){
        ListTag list=new ListTag();for(ResidenceData.ResidentFragmentSource source:sources){CompoundTag entry=new CompoundTag();entry.store("resident", net.minecraft.core.UUIDUtil.CODEC,source.resident());entry.putInt("amount",source.amount());list.add(entry);}
        job.put("resident_fragment_sources",list);
    }
    private static List<ItemStack> readTransferCargo(CompoundTag job){
        List<ItemStack> items=new ArrayList<>();ListTag list=job.getListOrEmpty("cargo");
        for(int i=0;i<list.size();i++){ItemStack stack=br.com.kraftcity.persistence.ItemStackNbt.read(list.getCompoundOrEmpty(i));if(!stack.isEmpty())items.add(stack);}
        return items;
    }
    /** Stop stale brain/navigation movement after vanilla has processed a sleeping resident. */
    public static void stabilizeSleepingResident(Villager villager){
        villager.getNavigation().stop();
        villager.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
        villager.getBrain().eraseMemory(MemoryModuleType.PATH);
        villager.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
    }
    private static void finishEmeraldTransfer(ServerLevel level,Villager villager,CompoundTag job,boolean returnCargo){
        if(returnCargo){List<ItemStack> cargo=readTransferCargo(job);BlockPos anchorPos=BlockPos.of(job.getLongOr("anchor", 0L));
            ResidenceData data=ResidenceData.get(level);List<ResidenceData.ResidentFragmentSource> sources=readTransferSources(job);
            if(level.hasChunkAt(anchorPos)&&level.getBlockEntity(anchorPos) instanceof ResidentialAnchorBlockEntity anchor){anchor.restoreFragments(cargo);data.releaseResidentFragments(sources);}
            else{for(ItemStack stack:cargo)if(!stack.isEmpty())villager.spawnAtLocation((net.minecraft.server.level.ServerLevel)villager.level(),stack);data.deliverResidentFragments(sources,countFragments(cargo));}
        }
        if(br.com.kraftcity.persistence.NbtTypes.contains(job, "previous_hand", Tag.TAG_COMPOUND))villager.setItemSlot(EquipmentSlot.MAINHAND,br.com.kraftcity.persistence.ItemStackNbt.read(job.getCompoundOrEmpty("previous_hand")));
        villager.getNavigation().stop();villager.getPersistentData().remove(EMERALD_TRANSFER);
        // Doors temporarily opened for the route become a physical closing task
        // after the courier has finished using them, while rain or night still
        // requires them closed. Keep the same resident/navigation system in charge.
        ResidenceData data=ResidenceData.get(level);ResidenceData.Home home=data.owner(villager.getUUID());
        if(home!=null&&home.dimension.equals(level.dimension())&&shouldCloseResidentialDoors(level,home)){
            List<BlockPos> doors=new ArrayList<>();ListTag opened=job.getListOrEmpty(TRANSFER_OPEN_DOORS);
            for(int i=0;i<opened.size();i++){
                BlockPos pos=BlockPos.of(((net.minecraft.nbt.LongTag)opened.get(i)).longValue());
                if(!withinDoorBounds(pos,home)||!level.hasChunkAt(pos))continue;
                BlockState state=level.getBlockState(pos);
                if(state.getBlock() instanceof net.minecraft.world.level.block.DoorBlock
                        &&state.is(net.minecraft.tags.BlockTags.WOODEN_DOORS)
                        &&state.getValue(net.minecraft.world.level.block.DoorBlock.HALF)
                        ==net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER
                        &&state.getValue(net.minecraft.world.level.block.DoorBlock.OPEN))doors.add(pos);
            }
            if(!doors.isEmpty())new VillagerResidenceEvents().queueResidentialDoorTask(level,home,doors,
                    Math.floorDiv(level.getDayTime(),DAY_LENGTH));
        }
    }
    public record ProductionAllocation(int fragments,boolean bed,boolean workstation,boolean chest,boolean food){}
    /** One adult base fragment plus one per available benefit; babies stay at exactly one. */
    public static List<ProductionAllocation> allocateDailyProduction(List<UUID> residents,int[] resources,
                                                                     java.util.function.Predicate<UUID> isBaby){
        List<ProductionAllocation> allocations=new ArrayList<>(residents.size());
        int beds=Math.max(0,resources[0]),workstations=Math.max(0,resources[1]);
        int chests=Math.max(0,resources[2]),food=Math.max(0,resources[3])*2;
        for(UUID resident:residents){
            boolean baby=isBaby.test(resident);
            if(baby){allocations.add(new ProductionAllocation(1,false,false,false,false));continue;}
            int fragments=1;
            boolean hasBed=beds>0;if(hasBed){fragments++;beds--;}
            boolean hasWorkstation=workstations>0;if(hasWorkstation){fragments++;workstations--;}
            boolean hasChest=chests>0;if(hasChest){fragments++;chests--;}
            boolean hasFood=food>0;if(hasFood){fragments++;food--;}
            fragments=Math.min(5,fragments);
            allocations.add(new ProductionAllocation(fragments,hasBed,hasWorkstation,hasChest,hasFood));
        }
        return List.copyOf(allocations);
    }
    public static int calculateDailyFragments(List<UUID> residents,int[] resources,
                                              java.util.function.Predicate<UUID> isBaby){
        return allocateDailyProduction(residents,resources,isBaby).stream().mapToInt(ProductionAllocation::fragments).sum();
    }
    private void playProductionBell(ServerLevel level,List<UUID> residents){
        for(UUID resident:residents)if(level.getEntity(resident) instanceof Villager villager)
            level.playSound(null,villager.blockPosition(),SoundEvents.VILLAGER_NO,SoundSource.NEUTRAL,0.75F,1.0F);
    }
    @SubscribeEvent public void onVillagerJoin(EntityJoinLevelEvent event){if(event.getEntity() instanceof Villager v&&event.getLevel() instanceof ServerLevel sl){ResidenceData data=ResidenceData.get(sl);data.applyPendingNameRestoration(v);if(data.reconcileCapturedResident(sl,v))data.applyResidentName(v);if(data.owner(v.getUUID())!=null)data.updateResidentAge(v);}}
    @SubscribeEvent public void onStartTracking(PlayerEvent.StartTracking event){if(event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player&&event.getTarget() instanceof Villager villager&&player.level() instanceof ServerLevel level&&level.dimension().equals(villager.level().dimension())){ResidenceData data=ResidenceData.get(level);if(data.owner(villager.getUUID())!=null){br.com.residenciasaldeoes.network.ModNetwork.sendOpacity(player,villager.getUUID(),data.residentOpacity(villager.getUUID()));br.com.residenciasaldeoes.network.ModNetwork.sendResidentModel(player,villager.getUUID(),data.residentModel(villager.getUUID()));}ResidenceData.ResidentSkin skin=data.residentSkin(villager.getUUID());if(skin!=null)br.com.residenciasaldeoes.network.ModNetwork.sendSkin(player,villager.getUUID(),skin);}}
    @SubscribeEvent public void syncPlayerPreviews(net.neoforged.neoforge.event.tick.PlayerTickEvent.Post event) {
        if(!(event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) || player.tickCount%20!=0) return;
        syncPreviews(player);
    }
    public static void syncPreviews(net.minecraft.server.level.ServerPlayer player) {
        if(!(player.level() instanceof ServerLevel level))return;
        ResidenceData data=ResidenceData.get(level);List<br.com.residenciasaldeoes.network.ModNetwork.PreviewEntry> entries=new ArrayList<>();
        int radius=player.level().getServer().getPlayerList().getViewDistance()*16;double radiusSq=(double)radius*radius;
        for(ResidenceData.Home h:data.homes()) {
            if(!h.dimension.equals(level.dimension()) || !level.hasChunkAt(h.pos) || player.distanceToSqr(h.pos.getX()+.5,h.pos.getY()+.5,h.pos.getZ()+.5)>radiusSq) continue;
            boolean permanent=br.com.residenciasaldeoes.network.ModNetwork.previewEnabled(player,h.dimension.identifier(),h.pos);
            // Include the anchor in the snapshot even when its outline is off.
            entries.add(new br.com.residenciasaldeoes.network.ModNetwork.PreviewEntry(h.dimension.identifier(),h.pos,h.size,h.height(),permanent));
        }
        br.com.residenciasaldeoes.network.ModNetwork.sendPreviews(player,entries);
        br.com.kraftcity.logistics.LimitViews.sync(player);
    }
    public record Refuge(BlockPos home, BlockPos destination, Path path, boolean ladder, double distance) {}

    /** Routes are temporary and use the existing residential registration only as a map. */
    public static Refuge findRefuge(ServerLevel level, Villager resident, List<? extends LivingEntity> threats,
                                    boolean ownHomeOnly) {
        var data=ResidenceData.get(level);
        var own=data.owner(resident.getUUID());
        var candidates=ownHomeOnly?own==null?List.<ResidenceData.Home>of():List.of(own)
                :data.near(level.dimension(),resident.blockPosition(),64);
        var homes=candidates.stream().filter(home -> home.pos.distToCenterSqr(resident.position())<=64*64
                && home.dimension.equals(level.dimension()) && level.hasChunkAt(home.pos)
                && level.getBlockEntity(home.pos) instanceof ResidentialAnchorBlockEntity)
                .sorted(Comparator.comparingDouble(home -> home.pos.distToCenterSqr(resident.position()))).limit(6).toList();
        Refuge best=null;
        for (var home:homes) {
            if (threats.stream().anyMatch(threat->home.contains(threat.blockPosition()))) continue;
            var positions=new ArrayList<BlockPos>();
            for (var cell:home.cells()) {
                if (level.hasChunkAt(cell) && isSafeDestination(level,resident,cell,home)) positions.add(cell.immutable());
            }
            positions.sort(Comparator.<BlockPos>comparingInt(pos -> level.canSeeSky(pos.above()) ? 1 : 0)
                    .thenComparingDouble(pos -> pos.distToCenterSqr(resident.position())));
            for (var target:positions.stream().limit(6).toList()) {
                var path=residentialPath(resident,target,home.pos,true);
                if (resident.blockPosition().equals(target) && sheltered(level,resident,home,threats))
                    return new Refuge(home.pos,target,null,false,0);
                boolean ladder=false;
                if (!br.com.kraftcity.employment.ResidentThreats.safePath(resident,threats,path)
                        || !safeShelterPath(level,resident,path)) {
                    if (Math.abs(target.getY()-resident.getBlockY())<3
                            || !br.com.kraftcity.employment.ResidentialLadderRoute.canDeliver(level,resident,target,
                                step->threats.stream().allMatch(threat->br.com.kraftcity.employment.ResidentThreats.safeStep(resident,threat,step))))
                        continue;
                    path=null;
                    ladder=true;
                }
                if (path!=null && !br.com.kraftcity.employment.ResidentThreats.safePath(resident,
                        br.com.kraftcity.employment.ResidentThreats.along(level,resident,path),path)) continue;
                var feet=Vec3.atBottomCenterOf(target);
                double score=(ladder?resident.distanceToSqr(feet)*.20+8:path.getNodeCount()) + (level.canSeeSky(target.above()) ? 12 : 0);
                for (var threat:threats) {
                    if (visibleAt(level,resident,feet,threat)) score+=24 / Math.max(1,feet.distanceTo(threat.position()));
                }
                if (best==null || score<best.distance()) best=new Refuge(home.pos,target,path,ladder,score);
            }
        }
        return best;
    }

    public static boolean sheltered(ServerLevel level,Villager resident,ResidenceData.Home home,
                                     List<? extends LivingEntity> threats) {
        return home!=null&&home.contains(resident.blockPosition())
                && threats.stream().noneMatch(threat->home.contains(threat.blockPosition())
                    || visibleAt(level,resident,resident.position(),threat));
    }

    private static boolean visibleAt(ServerLevel level,Villager resident,Vec3 feet,LivingEntity threat) {
        return level.clip(new net.minecraft.world.level.ClipContext(feet.add(0,resident.getEyeHeight(),0),
                threat.getEyePosition(),net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE,resident)).getType()==net.minecraft.world.phys.HitResult.Type.MISS;
    }

    public static void seekUnarmedShelter(ServerLevel level, Villager resident) {
        var own=ResidenceData.get(level).owner(resident.getUUID());
        if (own==null || own.contains(resident.blockPosition()) && resident.getNavigation().isDone()) return;
        if (br.com.kraftcity.employment.ResidentialLadderRoute.tick(level,resident,br.com.kraftcity.employment.Employment.WALK_SPEED)) return;
        if (!resident.getNavigation().isDone() || resident.tickCount%20!=0) return;
        var refuge=findRefuge(level,resident,List.of(),true);
        if (refuge!=null && refuge.path()!=null)
            resident.getNavigation().moveTo(refuge.path(),br.com.kraftcity.employment.Employment.WALK_SPEED);
        else if (own.dimension.equals(level.dimension()) && level.hasChunkAt(own.pos))
            br.com.kraftcity.employment.ResidentialLadderRoute.start(level,resident,own.pos.above(),br.com.kraftcity.employment.Employment.WALK_SPEED);
    }

    public static boolean seekResidentialSafety(ServerLevel level,Villager resident,LivingEntity threat) {
        var refuge=findRefuge(level,resident,List.of(threat),false);
        if(refuge==null)return false;
        double speed=br.com.kraftcity.employment.Employment.PANIC_SPEED;
        if(refuge.ladder())return br.com.kraftcity.employment.ResidentialLadderRoute.startDelivery(level,resident,
                refuge.destination(),speed,step->br.com.kraftcity.employment.ResidentThreats.safeStep(resident,threat,step));
        return refuge.path()==null||resident.getNavigation().moveTo(refuge.path(),speed);
    }

    public static boolean routeToSoldierShelter(ServerLevel level,Villager soldier,LivingEntity threat,
                                                ResidenceData.Home home,double speed){
        if(home==null||!home.dimension.equals(level.dimension())||!level.hasChunkAt(home.pos)
                ||!(level.getBlockEntity(home.pos) instanceof ResidentialAnchorBlockEntity))return false;
        var navigation=soldier.getNavigation();
        for(boolean covered:new boolean[]{true,false}){
            var target=findSafeSpot(level,soldier,home,covered,true,threat);
            if(target==null)continue;
            var path=residentialPath(soldier,target,home.pos,true);
            if(br.com.kraftcity.employment.ResidentThreats.safePath(soldier,threat,path)
                    &&safeShelterPath(level,soldier,path)&&navigation.moveTo(path,speed))return true;
        }
        var landing=findSafeSpot(level,soldier,home,false);
        return landing!=null&&br.com.kraftcity.employment.ResidentialLadderRoute.start(level,soldier,landing,speed);
    }

    public static boolean safeShelterPath(ServerLevel level,Villager soldier,Path path){
        if(!br.com.kraftcity.industry.FarmerLogistics.walkableRoute(level,soldier,path))return false;
        var previous=soldier.blockPosition();
        for(int index=path.getNextNodeIndex();index<path.getNodeCount();index++){
            var next=path.getNode(index).asBlockPos();
            if(!level.hasChunkAt(next)||previous.getY()-next.getY()>1||!level.getFluidState(next).isEmpty()
                    ||!level.getFluidState(next.below()).isEmpty()
                    ||level.getBlockState(next).isBurning(level,next)
                    ||level.getBlockState(next.below()).isBurning(level,next.below()))return false;
            previous=next;
        }
        return true;
    }

    public static boolean needsResidentialRoute(ServerLevel level,Villager resident){
        var state=resident.getPersistentData();
        long phase=Math.floorMod(level.getDayTime(),DAY_LENGTH);
        return state.getBooleanOr(RETURN_ACTIVE, false)||state.getBooleanOr(RETURN_FORCED, false)||state.contains(NIGHT_DOOR_TASK)
            ||state.contains(EMERALD_TRANSFER)||ResidentialMeals.ownsNavigation(resident)||level.isRaining()||phase>=NIGHT_START&&phase<NIGHT_END;
    }

    public static boolean isResidentialTaskDestination(Villager resident,BlockPos target){
        if(ResidentialMeals.destination(resident,target))return true;
        var approach=HOME_APPROACHES.get(resident);
        if(approach!=null&&!approach.isDone()&&approach.getTarget().equals(target))return true;
        var state=resident.getPersistentData();
        if(state.contains(EMERALD_TRANSFER)){
            var job=state.getCompoundOrEmpty(EMERALD_TRANSFER);
            var key=job.getIntOr("stage", 0)==1?"chest_approach":"home_approach";
            if(job.contains(key)&&job.getLongOr(key, 0L)==target.asLong())return true;
        }
        if(!state.contains(NIGHT_DOOR_TASK))return false;
        var task=state.getCompoundOrEmpty(NIGHT_DOOR_TASK);
        var doors=task.getListOrEmpty("doors");
        int index=task.getIntOr("index", 0);
        return index>=0&&index<doors.size()&&target.distSqr(BlockPos.of(((LongTag)doors.get(index)).longValue()))<=2;
    }

    public static boolean ownsWorkerRest(Villager villager){
        if(!(villager.level() instanceof ServerLevel level)||villager.isNoAi()||villager.isTrading()
            ||villager.isPassenger()||br.com.kraftcity.employment.Employment.fleeing(villager))return false;
        long phase=Math.floorMod(level.getDayTime(),DAY_LENGTH);
        var station=br.com.kraftcity.employment.EmploymentData.get(level).assigned(villager.getUUID());
        if(station==null)return false;
        if(br.com.kraftcity.military.Military.military(station)){
            if (br.com.kraftcity.military.Military.onDuty(level,station)
                    && !br.com.kraftcity.military.Military.recovering(station,villager)
                || br.com.kraftcity.military.Military.interruptsResidentialRoutine(level,station,villager)
                || br.com.kraftcity.military.Military.defendingDuringRest(level,station,villager)) return false;
        }else if(civilianWorkHours(phase)&&!level.isThundering())return false;
        var home=ResidenceData.get(level).owner(villager.getUUID());
        return home!=null&&home.dimension.equals(level.dimension())&&level.hasChunkAt(home.pos)
            &&level.getBlockEntity(home.pos) instanceof ResidentialAnchorBlockEntity;
    }

    public static boolean returningThroughHomeDoor(ServerLevel level, Villager resident, BlockPos door) {
        var tag = resident.getPersistentData();
        if (!tag.getBooleanOr(RETURN_ACTIVE, false) || tag.contains(NIGHT_DOOR_TASK)) return false;
        var home = ResidenceData.get(level).owner(resident.getUUID());
        return home != null && home.dimension.equals(level.dimension()) && withinDoorBounds(door, home)
            && homeKey(home).equals(tag.getStringOr(RETURN_HOME, ""));
    }

    public static boolean returningFromWork(Villager resident){
        var state=resident.getPersistentData();
        return state.getBooleanOr(RETURN_ACTIVE, false)&&(state.getBooleanOr(STORM_RETURN, false)||ownsWorkerRest(resident));
    }

    public static boolean approachingResidentialBed(ServerLevel level,Villager resident){
        var path=resident.getNavigation().getPath();
        if(path==null||path.isDone()||!ownsWorkerRest(resident))return false;
        var claim=ResidenceData.get(level).bedClaim(resident.getUUID());
        if(claim==null||!claim.dimension().equals(level.dimension()))return false;
        var destination=path.getTarget();
        return destination.equals(claim.bed())||destination.getY()==claim.bed().getY()
                &&destination.distManhattan(claim.bed())==1;
    }

    static void healDuringSleep(ServerLevel level,Villager villager){
        var bed=villager.getHealth()<villager.getMaxHealth()&&!ResidentHunger.critical(level,villager)?residentialSleepingBed(level,villager):null;
        if(bed==null){
            resetSleepProgress(villager);
            return;
        }
        var previous=SLEEP_PROGRESS.get(villager);
        int ticks=previous!=null&&previous.bed.equals(bed)?previous.ticks+1:1;
        boolean integralRecovery = br.com.kraftcity.military.Military.recovering(br.com.kraftcity.military.Military.station(villager), villager);
        int interval = integralRecovery
            ? Math.clamp(br.com.kraftcity.military.MilitaryModule.HEAL_TICKS.get() / 2, 1, 600) : 600;
        if(ticks>=interval){
            villager.heal(1);
            resetSleepProgress(villager);
        }else SLEEP_PROGRESS.put(villager,new SleepProgress(bed,ticks));
    }

    public static boolean usesResidentialSleepHealing(ServerLevel level,Villager villager){
        return residentialSleepingBed(level,villager)!=null;
    }

    private static BlockPos residentialSleepingBed(ServerLevel level,Villager villager){
        if(!villager.isAlive()||!villager.isSleeping())return null;
        var bed=villager.getSleepingPos().orElse(null);
        if(bed==null)return null;
        var home=ResidenceData.get(level).owner(villager.getUUID());
        if(home==null||!home.dimension.equals(level.dimension())||!level.hasChunkAt(home.pos)
            ||!(level.getBlockEntity(home.pos) instanceof ResidentialAnchorBlockEntity)
            ||!bedInsideHome(level,bed,home))return null;
        var head=level.getBlockState(bed);
        if(!head.getValue(BedBlock.OCCUPIED))return null;
        var foot=bed.relative(head.getValue(BedBlock.FACING).getOpposite());
        if(!level.hasChunkAt(foot))return null;
        var end=level.getBlockState(foot);
        return end.is(head.getBlock())&&end.getValue(BedBlock.PART)==net.minecraft.world.level.block.state.properties.BedPart.FOOT
            &&end.getValue(BedBlock.FACING)==head.getValue(BedBlock.FACING)?bed:null;
    }

    public static void resetSleepProgress(Villager villager){
        SLEEP_PROGRESS.remove(villager);
    }

    @SubscribeEvent
    public void clearSleepProgress(net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent event){
        if(event.getLevel() instanceof ServerLevel level&&event.getEntity() instanceof Villager villager){
            ResidentialMeals.releaseMealPosition(level,villager);
            resetSleepProgress(villager);
        }
    }

    @SubscribeEvent public void onVillagerTick(net.neoforged.neoforge.event.tick.EntityTickEvent.Post event){
        if(!(event.getEntity() instanceof Villager villager)||!(villager.level() instanceof ServerLevel level))return;
        stopExpiredNightWander(level,villager);
        ResidentialMeals.releaseSatiatedMeal(level,villager);
        ResidentHunger.tick(level,villager);
        if(br.com.kraftcity.builder.BuilderSafety.evacuating(villager))return;
        if(br.com.kraftcity.employment.ResidentWaterEscape.active(villager))return;
        if(br.com.kraftcity.employment.Employment.fleeing(villager))return;
        if(br.com.kraftcity.military.Military.defendingDuringTravel(villager))return;
        if(villager.tickCount%20==0)br.com.kraftcity.military.Military.residentHealth(level,villager);
        healDuringSleep(level,villager);
        if(villager.tickCount%20==0&&ResidenceData.get(level).owner(villager.getUUID())!=null)
            br.com.kraftcity.industry.ProfessionAppearance.update(level,
                br.com.kraftcity.employment.EmploymentData.get(level).assigned(villager.getUUID()),villager);
        var station=br.com.kraftcity.employment.EmploymentData.get(level).assigned(villager.getUUID());
        if (br.com.kraftcity.military.Military.interruptsResidentialRoutine(level, station, villager)
                || br.com.kraftcity.military.MilitaryMount.controlsResident(villager)) return;
        boolean storm=level.isThundering()&&!br.com.kraftcity.military.Military.military(station);
        if (ResidentialMeals.leavingPlate(villager)) return;
        if(ResidentialMeals.prioritizeHunger(level,villager,station!=null)){
            if(villager.getPersistentData().contains(NIGHT_DOOR_TASK))finishNightDoorClosure(villager);
            interruptFragmentDelivery(level,villager);
            return;
        }
        if(updateStormReturn(level,villager,station,storm))return;
        boolean workerRest=ownsWorkerRest(villager);
        boolean military=br.com.kraftcity.military.Military.military(station);
        long time=Math.floorMod(level.getDayTime(),DAY_LENGTH);
        if(!storm&&villager.getPersistentData().contains(EMERALD_TRANSFER)){
            if(workerRest)interruptFragmentDelivery(level,villager);
            else{
                tickEmeraldTransfer(level,villager);
                return;
            }
        }
        boolean closing=workerRest&&!ResidentialMeals.ownsNavigation(villager)
                &&!villager.getPersistentData().contains(NIGHT_DOOR_TASK);
        if(closing){
            if(military){
                if(br.com.kraftcity.military.Military.discardBeforeRest(level,villager))return;
            }else{
                if(br.com.kraftcity.industry.FarmerLogistics.beforeHome(level,villager)
                        ||br.com.kraftcity.commerce.CommercialWork.beforeHome(level,villager)
                        ||br.com.kraftcity.builder.BuilderWork.beforeHome(level,station,villager))return;
            }
        }
        if((ResidentialMeals.eating(villager)||!villager.getPersistentData().contains(NIGHT_DOOR_TASK))
                &&ResidentialMeals.tick(level,villager))return;
        if(br.com.kraftcity.industry.ProfessionalReturn.tickResidentialLadder(level,villager))return;
        if(br.com.kraftcity.employment.Employment.fleeing(villager)
            ||br.com.kraftcity.military.Military.seekingArcherShelter(villager)
            ||br.com.kraftcity.military.Military.isSoldier(villager)&&!workerRest)return;
        if(villager.tickCount%20==0&&villager.getPersistentData().read("residenciasaldeoes_resident_identity", net.minecraft.core.UUIDUtil.CODEC).isPresent())
            ResidenceData.get(level).updateResidentAge(villager);
        if(villager.getPersistentData().contains(NIGHT_DOOR_TASK)){tickNightDoorClosure(level,villager);return;}
        if(!workerRest&&civilianWorkHours(time))br.com.kraftcity.industry.FarmerLogistics.beforeHome(level,villager);
        boolean employed=station!=null;
        boolean militaryRest=military&&(!br.com.kraftcity.military.Military.onDuty(level,station)
                ||br.com.kraftcity.military.Military.recovering(station,villager));
        boolean night=military?militaryRest&&!br.com.kraftcity.military.Military.restTransition(level,station)
                :time>=NIGHT_START&&time<NIGHT_END;
        if(employed&&!night&&villager.isSleeping()){
            villager.stopSleeping();
            stabilizeSleepingResident(villager);
        }
        boolean dusk=military?militaryRest&&!night:employed&&sunsetHours(time);
        boolean weather=!military&&(employed?level.isThundering():level.isRaining());var entityData=villager.getPersistentData();
        boolean doorResume=entityData.getBooleanOr(NIGHT_DOOR_RESUME, false);if(doorResume)entityData.remove(NIGHT_DOOR_RESUME);
        boolean forced=entityData.getBooleanOr(RETURN_FORCED, false);
        boolean wandering=entityData.contains(NIGHT_WANDER);
        if(villager.tickCount%10!=0&&!weather&&!forced&&!doorResume&&!wandering
                &&!br.com.kraftcity.employment.ResidentialLadderRoute.active(villager)
                &&!ENTERING_BEDS.containsKey(villager)
                &&!(entityData.getBooleanOr(RETURN_ACTIVE, false)&&waitingForHomeSearch(level,villager.getUUID())))return;
        ResidenceData data=ResidenceData.get(level);ResidenceData.Home home=data.owner(villager.getUUID());if(home==null){entityData.remove(NIGHT_DOOR_BED_RETURN);clearNightWander(villager,true);return;}
        if(!home.dimension.equals(level.dimension())||!level.hasChunkAt(home.pos))return;
        if(!(level.getBlockEntity(home.pos) instanceof ResidentialAnchorBlockEntity)){entityData.remove(NIGHT_DOOR_BED_RETURN);clearNightWander(villager,true);data.unlinkAll(level,home.dimension,home.pos);return;}

        boolean returningFromNightDoor=entityData.getBooleanOr(NIGHT_DOOR_BED_RETURN, false);
        if(!night&&returningFromNightDoor){entityData.remove(NIGHT_DOOR_BED_RETURN);returningFromNightDoor=false;}
        if(weather&&!employed&&!storm)weather=isRainingAtResidentialArea(level,home);
        boolean inside=insideResidence(villager.getX(),villager.getY(),villager.getZ(),home);
        // A door can be just outside the inner residence bounds. Keep the one-shot
        // resume marker while the normal home-return path brings the resident back;
        // its next in-bounds tick can then resume a bed or interior stroll.
        if(doorResume&&!inside)entityData.putBoolean(NIGHT_DOOR_RESUME,true);
        BlockPos sleepingAt=villager.getSleepingPos().orElse(null);
        if(villager.isSleeping()&&sleepingAt!=null){
            if(returningFromNightDoor){entityData.remove(NIGHT_DOOR_BED_RETURN);returningFromNightDoor=false;}
            UUID bedOwner=data.bedOwner(level.dimension(),sleepingAt);
            if(bedOwner!=null&&!bedOwner.equals(villager.getUUID())){
                // A stale or pre-existing collision must not steal the reserved bed.
                villager.stopSleeping();villager.getNavigation().stop();
                villager.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
                villager.getBrain().eraseMemory(MemoryModuleType.PATH);
                ResidenceData.BedClaim ownClaim=data.bedClaim(villager.getUUID());
                if(ownClaim==null||ownClaim.bed().equals(sleepingAt))data.releaseBed(villager.getUUID());
                sleepingAt=null;
            }
        }
        if(villager.isSleeping()&&sleepingAt!=null&&!bedInsideHome(level,sleepingAt,home)){
            // The home bounds may have changed while this villager or its saved bed claim was unloaded.
            villager.stopSleeping();villager.getNavigation().stop();
            villager.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);data.releaseBed(villager.getUUID());
            beginHomeReturn(villager,level,home,true);forced=true;inside=insideResidence(villager.getX(),villager.getY(),villager.getZ(),home);
        }

        // Daytime rain sends residents back into their home, but night rain alone
        // never wakes a bed owner. A night door task is the only temporary exception;
        // neither path discards the resident's persisted bed reservation.
        if(weather&&!night&&villager.isSleeping()){
            villager.stopSleeping();
            villager.getNavigation().stop();
            villager.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            villager.getBrain().eraseMemory(MemoryModuleType.PATH);
        }

        if(!night&&!dusk&&!weather&&forced&&entityData.getBooleanOr("KCIndustrialReturnToPost", false)
                &&!br.com.kraftcity.employment.Employment.fleeing(villager)){
            villager.getNavigation().stop();
            villager.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            villager.getBrain().eraseMemory(MemoryModuleType.PATH);
            forced=false;
        }
        if (!night) {
            ENTERING_BEDS.remove(villager);
            if (!employed && villager.isSleeping() && !villager.isNoAi()) villager.stopSleeping();
        }
        if(!night&&!dusk&&!weather&&!forced){
            var approach=HOME_APPROACHES.remove(villager);
            if(approach!=null&&villager.getNavigation().getPath()==approach)villager.getNavigation().stop();
            clearHomeReturn(entityData);
            clearNightWander(villager,true);
            entityData.remove(NIGHT_DOOR_BED_RETURN);
            if(!employed&&villager.tickCount%10==0)data.releaseBed(villager.getUUID());
            return;
        }
        if(inside){
            var approach=HOME_APPROACHES.get(villager);
            if(workerRest&&approach!=null&&!approach.isDone()&&villager.getNavigation().getPath()==approach)return;
            // Crossing the residence boundary can happen before the resident steps off the ladder.
            if(workerRest&&br.com.kraftcity.employment.ResidentialLadderRoute.active(villager)){
                br.com.kraftcity.employment.ResidentialLadderRoute.handOffToHome(villager,home);
                if(br.com.kraftcity.employment.ResidentialLadderRoute.tick(level,villager,homeRouteSpeed(level,returningFromNightDoor)))return;
            }
            FAILED_HOME_ROUTES.remove(villager);
            HOME_APPROACHES.remove(villager);
            HOME_PROGRESS.remove(villager);
            if(workerRest&&entityData.getBooleanOr(RETURN_ACTIVE, false)&&(!storm||!hasActiveInternalPath(villager,home))){
                villager.getNavigation().stop();
                villager.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
                villager.getBrain().eraseMemory(MemoryModuleType.PATH);
            }
            clearHomeReturn(entityData);
            if(weather&&!night){
                if(storm&&br.com.kraftcity.industry.FarmerLogistics.fieldWorker(station))
                    circulateDuringStorm(level,villager,home);
                else if(storm)shelterDuringStorm(level,villager,home);
                else keepResidentInsideDuringRain(level,data,villager,home,true,true);
                return;
            }
            if(!night){if(villager.isSleeping())villager.stopSleeping();return;}
            if(villager.isSleeping()){
                if(workerRest)stabilizeSleepingResident(villager);
                clearNightWander(villager,true);
                ResidenceData.BedClaim claim=data.bedClaim(villager.getUUID());
                if(sleepingAt!=null&&level.getBlockState(sleepingAt).getBlock() instanceof BedBlock
                        &&(claim==null||!sleepingAt.equals(claim.bed()))
                        &&!data.reserveBed(villager.getUUID(),level.dimension(),home.pos,sleepingAt)){
                    villager.stopSleeping();villager.getNavigation().stop();
                    villager.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
                    villager.getBrain().eraseMemory(MemoryModuleType.PATH);
                }
            }else if((doorResume||villager.tickCount%BED_ANCHOR_INTERVAL==0||workerRest||ENTERING_BEDS.containsKey(villager))&&level.getGameTime()>=entityData.getLongOr(BED_RETRY_AFTER, 0L)){
                if(workerRest)br.com.kraftcity.employment.ResidentialLadderRoute.confirmFooting(villager);
                ResidenceData.BedClaim claim=data.bedClaim(villager.getUUID());BlockPos bed=claim!=null&&claim.dimension().equals(level.dimension())&&claim.home().equals(home.pos)?claim.bed():null;
                if(bed!=null&&!data.ownsBed(level.dimension(),bed,villager.getUUID())){
                    data.releaseBed(villager.getUUID());bed=null;
                }
                if(bed!=null&&!level.hasChunkAt(bed))bed=null;
                if(bed!=null&&(!(level.getBlockState(bed).getBlock() instanceof BedBlock)
                        ||level.getBlockState(bed).getValue(BedBlock.PART)!=net.minecraft.world.level.block.state.properties.BedPart.HEAD
                        ||!bedInsideHome(level,bed,home))){
                    data.releaseBed(villager.getUUID());bed=null;
                }
                BlockPos bedApproach = bed == null ? null : findReachableBedApproach(level, villager, bed, home);
                if(bed!=null&&bedApproach==null){
                    // Keep the valid claim while probing an alternative. A temporary
                    // path failure must not hand this worker's bed to another resident.
                    bed=null;
                }
                if(bed!=null&&!claimResidentialBedPoi(level,data,villager,home,bed)){
                    data.releaseBed(villager.getUUID());bed=null;
                }
                if(bed==null&&(!workerRest||villager.onGround()))bed=findAvailableBed(level,data,villager,home);
                if (bed == null) ENTERING_BEDS.remove(villager);
                if(bed==null&&returningFromNightDoor){entityData.remove(NIGHT_DOOR_BED_RETURN);returningFromNightDoor=false;}
                if(bed!=null&&level.hasChunkAt(bed)){
                    if(level.getBlockState(bed).getValue(BedBlock.OCCUPIED)){
                        // An awake resident cannot keep retrying a bed occupied by another
                        // entity. Release the stale reservation and search the remaining beds.
                        data.releaseBed(villager.getUUID());
                        bed=findAvailableBed(level,data,villager,home);
                        bedApproach=bed==null?null:findReachableBedApproach(level,villager,bed,home);
                        if(bed!=null&&bedApproach==null){data.releaseBed(villager.getUUID());bed=null;}
                    }
                    if(bed!=null&&data.ownsBed(level.dimension(),bed,villager.getUUID())){
                        clearNightWander(villager,true);
                        if(bedApproach==null)bedApproach=findReachableBedApproach(level,villager,bed,home);
                        if(bedApproach==null){releaseResidentialBedPoi(level,villager,bed);data.releaseBed(villager.getUUID());return;}
                        net.minecraft.core.GlobalPos homeMemory=villager.getBrain().getMemory(MemoryModuleType.HOME).orElse(null);
                        if(homeMemory==null||!homeMemory.dimension().equals(level.dimension())||!homeMemory.pos().equals(bed)){
                            villager.getBrain().setMemory(MemoryModuleType.HOME,net.minecraft.core.GlobalPos.of(level.dimension(),bed));
                        }
                        if (atBedSurface(villager, bed) || atLowBedside(level, villager, bed)) {
                            if (!readyToLieDown(level, villager, bed)) return;
                            ENTERING_BEDS.remove(villager);
                            stabilizeSleepingResident(villager);
                            villager.startSleeping(bed);
                            entityData.remove(BED_RETRY_AFTER);
                            entityData.remove(NIGHT_DOOR_BED_RETURN);
                        } else if (villager.blockPosition().equals(bedApproach) || enteringBed(villager, bed)) {
                            if (!walkOntoBed(level, villager, bed)) {
                                ENTERING_BEDS.remove(villager);
                                releaseResidentialBedPoi(level, villager, bed);
                                data.releaseBed(villager.getUUID());
                                entityData.putLong(BED_RETRY_AFTER, level.getGameTime() + 20L);
                            }
                        } else {
                            var walk=villager.getBrain().getMemory(MemoryModuleType.WALK_TARGET).orElse(null);
                            float bedWalkSpeed=(float)homeRouteSpeed(level,returningFromNightDoor);
                            if(walk==null||!walk.getTarget().currentBlockPosition().equals(bedApproach)){
                                villager.getBrain().eraseMemory(MemoryModuleType.PATH);
                                villager.getBrain().setMemory(MemoryModuleType.WALK_TARGET,new WalkTarget(bedApproach,bedWalkSpeed,0));
                            }
                            if(villager.getNavigation().isDone()||walk==null||!walk.getTarget().currentBlockPosition().equals(bedApproach)){
                                // Vanilla navigation can complete just outside the final block at walking speed.
                                if(!finishWalkingTo(villager,bedApproach,bedWalkSpeed)){
                                    Path path=villager.getNavigation().createPath(bedApproach,0);
                                    if(validBedRoute(level,villager,path,home))
                                        villager.getNavigation().moveTo(path,bedWalkSpeed);
                                }
                            }
                        }
                    }
                }
            }
            if(night&&!villager.isSleeping()&&!hasValidResidentialBed(level,data,villager,home))
                tickNightWander(level,villager,home);
            else if(villager.getPersistentData().contains(NIGHT_WANDER))clearNightWander(villager,false);
            return;
        }

        if(night||dusk||forced||weather){
            clearNightWander(villager,true);
            returnResidentToHome(level,data,villager,home,weather,returningFromNightDoor);
            return;
        }
    }

    private boolean updateStormReturn(ServerLevel level,Villager resident,
                                      br.com.kraftcity.employment.EmploymentData.Station station,boolean storm){
        var tags=resident.getPersistentData();
        var home=storm?ResidenceData.get(level).owner(resident.getUUID()):null;
        if(home==null||!home.dimension.equals(level.dimension())||resident.isNoAi()||resident.isPassenger()){
            if(tags.getBooleanOr(STORM_RETURN, false)){
                tags.remove(STORM_RETURN);
                STORM_SHELTER_RETRY.remove(resident);
                if(civilianWorkHours(level.getDayTime())&&!br.com.kraftcity.employment.Employment.fleeing(resident)){
                    br.com.kraftcity.employment.ResidentialLadderRoute.cancelCommute(resident);
                    br.com.kraftcity.industry.FarmerLogistics.stopRoute(resident);
                    clearHomeReturn(tags);
                }
            }
            return false;
        }
        if(br.com.kraftcity.employment.Employment.fleeing(resident))return true;
        if(resident.isTrading())resident.setTradingPlayer(null);
        boolean inside=home.contains(resident.blockPosition());
        if(!tags.getBooleanOr(STORM_RETURN, false)){
            tags.putBoolean(STORM_RETURN,true);
            interruptFragmentDelivery(level,resident);
            if(!inside||!ResidentialMeals.eating(resident))ResidentialMeals.pause(resident);
            if(station!=null){
                br.com.kraftcity.industry.ProfessionalReturn.request(level,station,resident,"storm");
                if(br.com.kraftcity.industry.IndustrialRules.centeredArea(station.profession))
                    tags.putBoolean("KCIndustrialReturnToPost",true);
            }
            if(!resident.isSleeping()){
                br.com.kraftcity.employment.ResidentialLadderRoute.cancelCommute(resident);
                br.com.kraftcity.industry.FarmerLogistics.stopRoute(resident);
                clearHomeReturn(tags);
            }
        }
        if(inside)return false;
        if(tags.contains(NIGHT_DOOR_TASK))finishNightDoorClosure(resident);
        if(level.hasChunkAt(home.pos)&&level.getBlockEntity(home.pos) instanceof ResidentialAnchorBlockEntity)
            returnResidentToHome(level,ResidenceData.get(level),resident,home,true,false);
        return true;
    }

    /** Called immediately after the anchor's configured size and persisted bounds change. */
    public static void onResidenceSizeChanged(ServerLevel level,ResidenceData.Home home,ResidenceData data){
        STORM_FOOTING.remove(home);
        var watchedDoors = RESIDENTIAL_DOOR_WATCHES.get(level);
        if (watchedDoors != null) watchedDoors.remove(homeKey(home));
        for(UUID id:data.residents(home.dimension,home.pos)){
            var claim = data.bedClaim(id);
            if (claim != null && !home.contains(claim.bed())) data.releaseBed(id);
            if(!(level.getEntity(id) instanceof Villager villager)||!villager.isSleeping())continue;
            BlockPos bed=villager.getSleepingPos().orElse(null);
            if(bed==null||bedInsideHome(level,bed,home))continue;
            villager.stopSleeping();villager.getNavigation().stop();villager.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            data.releaseBed(id);beginHomeReturn(villager,level,home,true);
        }
    }

    private static void beginHomeReturn(Villager villager,ServerLevel level,ResidenceData.Home home,boolean forced){
        var tag=villager.getPersistentData();String key=home.dimension.identifier()+"|"+home.pos.asLong();
        if(!tag.getBooleanOr(RETURN_ACTIVE, false)||!key.equals(tag.getStringOr(RETURN_HOME, ""))){
            tag.putBoolean(RETURN_ACTIVE,true);tag.remove(RETURN_STARTED);
            tag.putLong(RETURN_LAST_ATTEMPT,level.getGameTime()-RETURN_RETRY_TICKS);
            tag.putString(RETURN_HOME,key);
            tag.remove(RETURN_TARGET);tag.remove(RETURN_TARGET_X);tag.remove(RETURN_TARGET_Y);tag.remove(RETURN_TARGET_Z);
            tag.remove(RETURN_FORCED);
        }
        if(forced)tag.putBoolean(RETURN_FORCED,true);
    }

    private void returnResidentToHome(ServerLevel level,ResidenceData data,Villager villager,ResidenceData.Home home,
                                      boolean preserveBedReservation,boolean returningFromNightDoor){
        beginHomeReturn(villager,level,home,false);var tag=villager.getPersistentData();
        boolean workerRest=ownsWorkerRest(villager);
        if(workerRest)br.com.kraftcity.employment.ResidentialLadderRoute.handOffToHome(villager,home);
        if(villager.isSleeping())villager.stopSleeping();
        if(!preserveBedReservation&&!workerRest)data.releaseBed(villager.getUUID());
        double speed=homeRouteSpeed(level,returningFromNightDoor);
        if(br.com.kraftcity.employment.ResidentialLadderRoute.tick(level,villager,speed))return;
        if(workerRest)br.com.kraftcity.employment.ResidentialLadderRoute.confirmFooting(villager);
        long now=level.getGameTime();
        BlockPos target=readReturnTarget(tag);
        boolean storm=tag.getBooleanOr(STORM_RETURN, false);

        long last=tag.getLongOr(RETURN_LAST_ATTEMPT, 0L);Path path=villager.getNavigation().getPath();
        BlockPos navTarget=villager.getNavigation().getTargetPos();
        if (ResidentRouteProgress.monitoringTick(villager.getId(), now) && path != null && !path.isDone()
                && (HOME_APPROACHES.get(villager) == path
                || navTarget != null && insideResidence(navTarget, home))
                && stalledHomePath(villager, home.pos, now)) {
            villager.getNavigation().stop();
            villager.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            villager.getBrain().eraseMemory(MemoryModuleType.PATH);
            tag.remove(RETURN_TARGET);
            tag.remove(RETURN_LAST_SEARCH);
            var failed = FAILED_HOME_ROUTES.get(villager);
            int attempts = failed != null && failed.home.equals(home.pos) ? failed.attempts : 0;
            FAILED_HOME_ROUTES.put(villager, new FailedReturn(villager.blockPosition(), home.pos, attempts + 1));
            path = null;
            target = null;
        }
        if(path!=null&&!path.isDone()&&HOME_APPROACHES.get(villager)==path)return;
        HOME_APPROACHES.remove(villager);
        if ((path == null || path.isDone() || !path.canReach())
                && br.com.kraftcity.employment.ResidentialLadderRoute.leaveLadderTop(level, villager, home.pos, speed)) return;
        if((workerRest||storm)&&villager.getNavigation().isDone()&&startHomeStepDown(level,villager,speed))return;
        if(target!=null&&isSafeDestination(level,villager,target,home)&&finishWalkingTo(villager,target,speed))return;
        boolean alreadyHeadingHome=path!=null&&!villager.getNavigation().isDone()&&navTarget!=null&&insideResidence(navTarget,home);
        boolean competingPath=path!=null&&!villager.getNavigation().isDone()&&navTarget!=null&&!insideResidence(navTarget,home);
        boolean competingWalkTarget=villager.getBrain().getMemory(MemoryModuleType.WALK_TARGET)
                .filter(walk->!insideResidence(walk.getTarget().currentBlockPosition(),home)).isPresent();
        if(competingPath||competingWalkTarget&&!alreadyHeadingHome){
            villager.getNavigation().stop();villager.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            alreadyHeadingHome=false;
        }else if(competingWalkTarget){
            villager.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
        }

        var origin=villager.blockPosition();
        var failed=FAILED_HOME_ROUTES.get(villager);
        int misses=failed!=null&&failed.origin.equals(origin)&&failed.home.equals(home.pos)?failed.attempts:0;
        long retry=storm?30+Math.floorMod(villager.getId(),17):RETURN_RETRY_TICKS;
        // Repeating the same exhausted search is expensive, particularly when a shift ends.
        // Movement or reaching the home clears the delay and reopening a passage is probed within four seconds.
        retry=Math.max(retry,RETURN_RETRY_TICKS*Math.clamp(misses,1,4));
        if(alreadyHeadingHome || now-last<retry&&tag.contains(RETURN_LAST_SEARCH)
                || !allowReturnSearch(level,villager.getUUID(),now))return;
        tag.putLong(RETURN_LAST_ATTEMPT,now);
        tag.putLong(RETURN_LAST_SEARCH,now);
        var destinations = new LinkedHashSet<BlockPos>();
        if(target!=null&&isSafeDestination(level,villager,target,home))destinations.add(target);
        if(storm)destinations.addAll(stormDestinations(level,villager,home,false));
        else destinations.addAll(returnDestinations(level, villager, home, misses));
        if(destinations.isEmpty()){
            FAILED_HOME_ROUTES.put(villager,new FailedReturn(origin,home.pos,misses+1));
            return;
        }
        var nextHomeTarget = destinations.iterator().next();
        boolean localVerticalTrip = workerRest && !storm && origin.distSqr(home.pos) <= 32 * 32
                && destinations.stream().allMatch(cell -> cell.getY() >= origin.getY() + 3);
        boolean triedLadder = false;
        boolean triedApproach = false;
        if (localVerticalTrip && misses == 0) {
            triedLadder = true;
            boolean climbing = br.com.kraftcity.employment.ResidentialLadderRoute.start(level,villager,nextHomeTarget,speed);
            // Find a landing only from outside the footprint. Inside, keep the full search
            // between floors so the same entrance cannot repeatedly take ownership.
            int radius = home.size / 2;
            triedApproach = Math.abs(origin.getX()-home.pos.getX()) > radius || Math.abs(origin.getZ()-home.pos.getZ()) > radius;
            if (climbing || triedApproach && startHomeApproach(level,villager,home,nextHomeTarget,speed)) {
                FAILED_HOME_ROUTES.remove(villager);
                return;
            }
        }
        Path destinationPath=planHomeReturn(villager,destinations,home.pos,workerRest||storm);
        if(destinationPath==null||!destinationPath.canReach()){
            tag.remove(RETURN_TARGET);
            var station=br.com.kraftcity.military.Military.station(villager);
            boolean leavingGuardPost=br.com.kraftcity.military.Military.military(station)
                    &&br.com.kraftcity.military.Military.mode(station)==br.com.kraftcity.military.Military.Mode.GUARD
                    &&br.com.kraftcity.employment.ResidentialLadderRoute.startWorkplace(level,villager,
                        station.pos.above(),false,speed);
            if(leavingGuardPost||!triedLadder && br.com.kraftcity.employment.ResidentialLadderRoute.start(level,villager,nextHomeTarget,speed)
                    ||workerRest&&br.com.kraftcity.military.MilitaryMount.knight(station)
                        &&br.com.kraftcity.employment.ResidentialLadderRoute.descendForMilitaryTravel(level,villager,nextHomeTarget,speed)
                    ||workerRest&&!triedApproach&&startHomeApproach(level,villager,home,nextHomeTarget,speed))
                FAILED_HOME_ROUTES.remove(villager);
            else FAILED_HOME_ROUTES.put(villager,new FailedReturn(origin,home.pos,misses+1));
            if(storm)com.mojang.logging.LogUtils.getLogger().debug("No walking route to storm shelter {} from {}",home.pos,villager.blockPosition());
            return;
        }
        target=destinationPath.getTarget();
        if(villager.getNavigation().moveTo(destinationPath,speed)){
            FAILED_HOME_ROUTES.remove(villager);
            writeReturnTarget(tag,target);
            if(!workerRest)villager.getBrain().setMemory(MemoryModuleType.WALK_TARGET,new WalkTarget(target,(float)speed,0));
        }else FAILED_HOME_ROUTES.put(villager,new FailedReturn(origin,home.pos,misses+1));
    }

    private static boolean stalledHomePath(Villager resident, BlockPos home, long now) {
        var route = HOME_PROGRESS.get(resident);
        if (route == null || !route.home().equals(home)) {
            route = new HomePathProgress(home, new ResidentRouteProgress());
            HOME_PROGRESS.put(resident, route);
        }
        return route.progress().stalled(resident.position(), now);
    }

    private static boolean startHomeStepDown(ServerLevel level, Villager worker, double speed) {
        if (worker.isNoAi() || worker.isPassenger() || !worker.onGround()
                || worker.onClimbable() || worker.isInWater()) return false;
        var feet = worker.blockPosition();
        var landing = feet.below();
        var ground = landing.below();
        // The worker can rest on the edge of an adjacent block while the cell below its center is air.
        // Walk to the center of that cell only when the next lower block can support the whole step.
        if (Math.abs(worker.getY() - feet.getY()) > .05 || !level.hasChunkAt(landing)
                || !level.getBlockState(landing).isAir()
                || !level.getBlockState(ground).isFaceSturdy(level, ground, Direction.UP)) return false;
        var step = Vec3.atBottomCenterOf(landing).subtract(worker.position());
        var horizontal = step.multiply(1, 0, 1);
        var body = worker.getBoundingBox().deflate(.001);
        if (!level.noCollision(worker, body.expandTowards(horizontal))
                || !level.noCollision(worker, body.move(horizontal).expandTowards(0, step.y, 0))) return false;
        var node = new Node(landing.getX(), landing.getY(), landing.getZ());
        var path = new Path(List.of(node), landing, true);
        if (!worker.getNavigation().moveTo(path, speed)) return false;
        worker.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
        HOME_APPROACHES.put(worker, path);
        return true;
    }

    private static boolean finishWalkingTo(Villager resident,BlockPos target,double speed){
        var navigation=resident.getNavigation();
        var feet=Vec3.atBottomCenterOf(target);
        var step=feet.subtract(resident.position());
        // Vanilla can finish both axes before a diagonal approach enters its destination cell.
        if(!navigation.isDone()||!target.equals(navigation.getTargetPos())||!resident.onGround()
                ||Math.abs(step.x)>.8||Math.abs(step.z)>.8||Math.abs(step.y)>.15
                ||!resident.level().noCollision(resident,resident.getBoundingBox().expandTowards(step)))return false;
        resident.getMoveControl().setWantedPosition(feet.x,feet.y,feet.z,speed);
        return true;
    }

    private static boolean waitingForHomeSearch(ServerLevel level, UUID resident) {
        var budget = RETURN_SEARCH_BUDGET.get(level);
        if (budget == null) return false;
        var lastSeen = budget.waiting.get(resident);
        if (lastSeen == null) return false;
        if (level.getGameTime() - lastSeen <= 2) return true;
        budget.waiting.remove(resident);
        return false;
    }

    private static boolean allowReturnSearch(ServerLevel level, UUID resident, long now) {
        var budget = RETURN_SEARCH_BUDGET.computeIfAbsent(level, unused -> new ReturnSearchBudget());
        if (budget.tick != now) {
            budget.tick = now;
            budget.searches = 0;
            // Waiting residents retry on the next tick. Cancelled and unloaded requests leave the queue.
            budget.waiting.values().removeIf(lastSeen -> now - lastSeen > 2);
        }
        budget.waiting.put(resident, now);
        if (budget.searches >= 2 || !budget.waiting.keySet().iterator().next().equals(resident)) return false;
        budget.waiting.remove(resident);
        budget.searches++;
        return true;
    }

    private List<BlockPos> returnDestinations(ServerLevel level, Villager resident, ResidenceData.Home home,
                                               int failedAttempts) {
        var beds = new LinkedHashSet<BlockPos>();
        var standing = new ArrayList<BlockPos>();
        for (BlockPos point : home.cells()) {
            if (!level.hasChunkAt(point)) continue;
            if (level.getBlockState(point).getBlock() instanceof BedBlock) {
                for (var direction : Direction.Plane.HORIZONTAL) {
                    var approach = point.relative(direction);
                    if (isSafeDestination(level, resident, approach, home)) beds.add(approach);
                }
            } else if (isSafeDestination(level, resident, point, home)) {
                standing.add(point.immutable());
            }
        }
        var distance = Comparator.<BlockPos>comparingInt(point -> point.distManhattan(resident.blockPosition()))
                .thenComparing(Comparator.naturalOrder());
        var candidates = new ArrayList<BlockPos>(12);
        var nearestBeds = beds.stream().sorted(distance).limit(6).toList();
        standing.removeIf(beds::contains);
        standing.sort(distance);
        candidates.addAll(nearestBeds);
        candidates.addAll(standing.subList(0, Math.min(12 - candidates.size(), standing.size())));
        if (failedAttempts == 0) return candidates;

        // The nearest cells can all be behind a wall or on an inaccessible floor.
        // Retry the other destinations in bounded groups, including the first group
        // again when the passage has been reopened.
        var nearest = new HashSet<>(candidates);
        var remaining = new ArrayList<BlockPos>();
        standing.stream().filter(point -> !nearest.contains(point)).forEach(remaining::add);
        beds.stream().filter(point -> !nearest.contains(point)).sorted(distance).forEach(remaining::add);
        remaining.addAll(candidates);
        if (remaining.isEmpty()) return List.of();
        int start = Math.floorMod((long) (failedAttempts - 1) * 12, remaining.size());
        candidates.clear();
        for (int index = 0; index < Math.min(12, remaining.size()); index++) {
            candidates.add(remaining.get((start + index) % remaining.size()));
        }
        return candidates;
    }

    private static Path planHomeReturn(Villager resident, Set<BlockPos> targets, BlockPos anchor, boolean employed) {
        var origin = resident.blockPosition();
        double distance=resident.distanceToSqr(Vec3.atCenterOf(anchor));
        if(!employed||distance>128*128)return br.com.kraftcity.employment.ResidentWorkplaceRoutes.planResidentialApproach(resident,targets);
        boolean nearby=targets.stream().anyMatch(pos->Math.abs(pos.getY()-origin.getY())<3&&origin.distSqr(pos)<=32*32);
        if(nearby){
            var direct=br.com.kraftcity.employment.ResidentWorkplaceRoutes.planResidentialApproach(resident,targets);
            if(direct!=null&&direct.canReach())return direct;
        }
        // The default search bounds the route length, even on the same floor.
        // A walk around a pen or building can exceed it while the home itself is nearby.
        float range=nearby?(float)Math.max(48,Math.ceil(Math.sqrt(distance))+36):128;
        return br.com.kraftcity.employment.ResidentialLadderRoute.walkingPath(resident,targets,range);
    }

    private static boolean startHomeApproach(ServerLevel level,Villager worker,ResidenceData.Home home,
                                             BlockPos destination,double speed){
        var origin=worker.blockPosition();
        if(origin.distSqr(home.pos)>128*128)return false;
        rememberResidentialDoors(level,home);
        var approaches=new LinkedHashSet<BlockPos>();
        var doors=RESIDENTIAL_DOOR_WATCHES.get(level).get(homeKey(home));
        for(long encoded:doors){
            var door=BlockPos.of(encoded);
            if(!level.hasChunkAt(door)||!withinDoorBounds(door,home))continue;
            var state=level.getBlockState(door);
            if(!(state.getBlock() instanceof net.minecraft.world.level.block.DoorBlock)
                    ||!state.is(net.minecraft.tags.BlockTags.WOODEN_DOORS))continue;
            var front=state.getValue(net.minecraft.world.level.block.DoorBlock.FACING);
            for(var side:List.of(front,front.getOpposite())){
                var feet=door.relative(side);
                if(home.contains(feet)&&!home.contains(feet.relative(side.getOpposite(),2))&&!feet.equals(origin))
                    approaches.add(feet);
            }
        }
        if(followHomeApproach(worker,approaches,speed))return true;
        int rise=Integer.signum(destination.getY()-origin.getY());
        if(rise==0)return false;
        int radius=home.size/2+6;
        int band=Math.min(4,Math.abs(destination.getY()-origin.getY()));
        var stairs=new ArrayList<BlockPos>();
        for(int step=1;step<=band;step++){
            var center=home.pos.atY(origin.getY()+rise*step-1);
            for(var cell:BlockPos.betweenClosed(center.offset(-radius,0,-radius),center.offset(radius,0,radius))){
                if(!level.hasChunkAt(cell)||!(level.getBlockState(cell).getBlock() instanceof net.minecraft.world.level.block.StairBlock))continue;
                var feet=cell.above();
                if(level.getBlockState(feet).getFluidState().isEmpty()&&level.getBlockState(feet.above()).getFluidState().isEmpty())
                    stairs.add(feet);
            }
        }
        var toward=Comparator.<BlockPos>comparingInt(pos->Math.abs(destination.getY()-pos.getY()))
                .thenComparingDouble(origin::distSqr);
        return followHomeApproach(worker,new LinkedHashSet<>(stairs.stream().sorted(toward).limit(8).toList()),speed);
    }

    private static boolean followHomeApproach(Villager worker, Set<BlockPos> approaches,double speed){
        if(approaches.isEmpty())return false;
        float range=(float)Math.min(144,approaches.stream().mapToDouble(worker.blockPosition()::distSqr)
                .map(Math::sqrt).max().orElse(0)+42);
        var path=br.com.kraftcity.employment.ResidentialLadderRoute.walkingPath(worker,approaches,range);
        if(path==null||!path.canReach()||!worker.getNavigation().moveTo(path,speed))return false;
        HOME_APPROACHES.put(worker,path);
        return true;
    }

    private static BlockPos readReturnTarget(net.minecraft.nbt.CompoundTag tag){
        return tag.getBooleanOr(RETURN_TARGET, false)?new BlockPos(tag.getIntOr(RETURN_TARGET_X, 0),tag.getIntOr(RETURN_TARGET_Y, 0),tag.getIntOr(RETURN_TARGET_Z, 0)):null;
    }
    private static void writeReturnTarget(net.minecraft.nbt.CompoundTag tag,BlockPos target){
        tag.putBoolean(RETURN_TARGET,true);tag.putInt(RETURN_TARGET_X,target.getX());tag.putInt(RETURN_TARGET_Y,target.getY());tag.putInt(RETURN_TARGET_Z,target.getZ());
    }
    private static void clearHomeReturn(net.minecraft.nbt.CompoundTag tag){
        tag.remove(RETURN_ACTIVE);tag.remove(RETURN_FORCED);tag.remove(RETURN_STARTED);tag.remove(RETURN_LAST_ATTEMPT);tag.remove(RETURN_LAST_SEARCH);tag.remove(RETURN_HOME);
        tag.remove(RETURN_TARGET);tag.remove(RETURN_TARGET_X);tag.remove(RETURN_TARGET_Y);tag.remove(RETURN_TARGET_Z);
    }
    private void tickNightWander(ServerLevel level,Villager villager,ResidenceData.Home home){
        CompoundTag persistent=villager.getPersistentData();
        long now=level.getGameTime();
        if(villager.isSleeping()||villager.isNoAi()||br.com.kraftcity.military.Military.isSoldier(villager)||villager.isTrading()||villager.isPassenger()
                ||!insideResidence(villager.getX(),villager.getY(),villager.getZ(),home)){
            clearNightWander(villager,true);return;
        }
        net.minecraft.world.entity.LivingEntity attacker=villager.getLastHurtByMob();
        if(attacker!=null&&attacker.isAlive()&&villager.getLastHurtByMobTimestamp()>=villager.tickCount-100
                &&villager.distanceToSqr(attacker)<256.0D){
            // Let vanilla panic/flee and combat behavior own navigation while danger is nearby.
            clearNightWander(villager,false);return;
        }

        CompoundTag state=persistent.getCompoundOrEmpty(NIGHT_WANDER);
        if(!persistent.contains(NIGHT_WANDER)){
            villager.getNavigation().stop();
            villager.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            villager.getBrain().eraseMemory(MemoryModuleType.PATH);
            state.putInt("phase",1); // Begin with a short pause before the first stroll.
            state.putLong("until",now+randomWanderDuration(villager));
            state.putLong("next_look",now+randomLookInterval(villager));
            state.putFloat("look_yaw",villager.getYHeadRot());
            persistent.put(NIGHT_WANDER,state);
        }

        if(now>=state.getLongOr("next_look", 0L)){
            float offset=(villager.getRandom().nextFloat()*110.0F)-55.0F;
            state.putFloat("look_yaw",net.minecraft.util.Mth.wrapDegrees(villager.yBodyRot+offset));
            state.putLong("next_look",now+randomLookInterval(villager));
        }
        float current=villager.getYHeadRot(),target=state.getFloatOr("look_yaw", 0F);
        float delta=net.minecraft.util.Mth.wrapDegrees(target-current);
        villager.setYHeadRot(current+Math.clamp(delta,-2.0F,2.0F));

        var brain=villager.getBrain();
        var walk=brain.getMemory(MemoryModuleType.WALK_TARGET).orElse(null);
        if(walk!=null&&!insideResidence(walk.getTarget().currentBlockPosition(),home)){
            // Vanilla's bed-search target can point outside a bedless home.
            // Keep the resident's pause or stroll instead of restarting it each tick.
            brain.eraseMemory(MemoryModuleType.WALK_TARGET);
            brain.eraseMemory(MemoryModuleType.PATH);
            villager.getNavigation().stop();
            walk=null;
        }

        if(state.getIntOr("phase", 0)==0){
            BlockPos targetPos=BlockPos.of(state.getLongOr("target", 0L));
            if(walk!=null&&!walk.getTarget().currentBlockPosition().equals(targetPos)){
                // A different vanilla goal took navigation; do not fight it.
                clearNightWander(villager,false);return;
            }
            if(now>=state.getLongOr("until", 0L)
                    ||(now-state.getLongOr("started", 0L)>=10L&&villager.getNavigation().isDone())){
                villager.getNavigation().stop();
                villager.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
                villager.getBrain().eraseMemory(MemoryModuleType.PATH);
                state.putInt("phase",1);state.putLong("until",now+randomWanderDuration(villager));
                persistent.put(NIGHT_WANDER,state);
            }
            return;
        }

        if(walk!=null){
            // Preserve higher-priority vanilla behavior if it starts while resting.
            clearNightWander(villager,false);return;
        }
        if(!villager.getNavigation().isDone())villager.getNavigation().stop();
        if(now<state.getLongOr("until", 0L))return;

        BlockPos destination=findRandomReachableInteriorSpot(level,villager,home,true);
        if(destination==null){state.putLong("until",now+20L);persistent.put(NIGHT_WANDER,state);return;}
        Path path=villager.getNavigation().createPath(destination,0);
        if(path==null||!path.canReach()||!pathStaysInside(path,home)||!pathAvoidsWoodenDoors(level,path)){
            state.putLong("until",now+20L);persistent.put(NIGHT_WANDER,state);return;
        }
        villager.getBrain().eraseMemory(MemoryModuleType.PATH);
        int closeEnough=destination.distSqr(villager.blockPosition())<=1.0D?0:1;
        villager.getBrain().setMemory(MemoryModuleType.WALK_TARGET,new WalkTarget(destination,(float)NIGHT_WANDER_SPEED,closeEnough));
        villager.getNavigation().moveTo(path,NIGHT_WANDER_SPEED);
        state.putInt("phase",0);state.putLong("target",destination.asLong());
        state.putLong("started",now);state.putLong("until",now+randomWanderDuration(villager));persistent.put(NIGHT_WANDER,state);
    }

    private static long randomWanderDuration(Villager villager){return 60L+villager.getRandom().nextInt(81);}
    private static long randomLookInterval(Villager villager){return 40L+villager.getRandom().nextInt(61);}

    private static void stopExpiredNightWander(ServerLevel level,Villager villager){
        var tags=villager.getPersistentData();
        if(!tags.contains(NIGHT_WANDER))return;
        long phase=Math.floorMod(level.getDayTime(),DAY_LENGTH);
        if(phase>=NIGHT_START&&phase<NIGHT_END)return;
        var wander=tags.getCompoundOrEmpty(NIGHT_WANDER);
        clearNightWander(villager,false);
        if(!wander.contains("target"))return;
        var destination=BlockPos.of(wander.getLongOr("target", 0L));
        var navigation=villager.getNavigation();
        if(destination.equals(navigation.getTargetPos()))navigation.stop();
        var brain=villager.getBrain();
        if(brain.getMemory(MemoryModuleType.WALK_TARGET)
                .filter(walk->destination.equals(walk.getTarget().currentBlockPosition())).isPresent()){
            brain.eraseMemory(MemoryModuleType.WALK_TARGET);
            brain.eraseMemory(MemoryModuleType.PATH);
        }
    }

    private static void clearNightWander(Villager villager,boolean stopNavigation){
        if(!villager.getPersistentData().contains(NIGHT_WANDER))return;
        villager.getPersistentData().remove(NIGHT_WANDER);
        if(stopNavigation){
            villager.getNavigation().stop();
            villager.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            villager.getBrain().eraseMemory(MemoryModuleType.PATH);
        }
    }

    private static boolean insideResidence(BlockPos pos,ResidenceData.Home home){
        return home.contains(pos);
    }
    private static boolean bedInsideHome(ServerLevel level,BlockPos head,ResidenceData.Home home){
        if(!insideResidence(head,home)||!level.hasChunkAt(head))return false;
        BlockState state=level.getBlockState(head);
        if(!(state.getBlock() instanceof BedBlock)||state.getValue(BedBlock.PART)!=net.minecraft.world.level.block.state.properties.BedPart.HEAD)return false;
        BlockPos foot=head.relative(state.getValue(BedBlock.FACING).getOpposite());
        return insideResidence(foot,home);
    }
    private static boolean insideResidence(double x,double y,double z,ResidenceData.Home home){
        int r=home.size/2;
        return x>=home.pos.getX()-r&&x<home.pos.getX()+r+1&&z>=home.pos.getZ()-r&&z<home.pos.getZ()+r+1
                &&y>=home.pos.getY()+1-0.05&&y<home.pos.getY()+home.height()+1;
    }
    private static boolean isSafeDestination(ServerLevel level,Villager villager,BlockPos feet,ResidenceData.Home home){
        return safeFooting(level,feet,home)&&level.noCollision(villager,new AABB(feet.getX()+.15,feet.getY(),feet.getZ()+.15,feet.getX()+.85,feet.getY()+1.95,feet.getZ()+.85));
    }

    private static boolean safeFooting(ServerLevel level,BlockPos feet,ResidenceData.Home home){
        if(!insideResidence(feet,home)||!level.hasChunkAt(feet)||!level.hasChunkAt(feet.above())||!level.hasChunkAt(feet.below()))return false;
        BlockState floor=level.getBlockState(feet.below()),at=level.getBlockState(feet),above=level.getBlockState(feet.above());
        return floor.isFaceSturdy(level,feet.below(),Direction.UP)&&at.getCollisionShape(level,feet).isEmpty()
                &&above.getCollisionShape(level,feet.above()).isEmpty()&&at.getFluidState().isEmpty()&&above.getFluidState().isEmpty()
                &&!at.isBurning(level,feet)&&!above.isBurning(level,feet.above());
    }
    private boolean keepResidentInsideDuringRain(ServerLevel level,ResidenceData data,Villager villager,ResidenceData.Home home,boolean inside,boolean wander){
        if(!inside){
            villager.stopSleeping();
            if(hasActiveInternalPath(villager,home))return false;
            if(villager.tickCount%10!=0)return false;
            BlockPos target=findSafeSpot(level,villager,home);
            if(target!=null){
                villager.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
                Path path=villager.getNavigation().createPath(target,0);
                if(path!=null&&path.canReach())villager.getBrain().setMemory(MemoryModuleType.WALK_TARGET,new WalkTarget(target,.85F,0));
            }
            return false;
        }

        var brain=villager.getBrain();
        var walkTarget=brain.getMemory(MemoryModuleType.WALK_TARGET);
        if(walkTarget.isPresent()){
            BlockPos target=walkTarget.get().getTarget().currentBlockPosition();
            ResidenceData.BedClaim claim=data.bedClaim(villager.getUUID());
            if(claim!=null&&claim.dimension().equals(level.dimension())&&claim.home().equals(home.pos)
                    &&level.hasChunkAt(target)&&level.getBlockState(target).getBlock() instanceof BedBlock){
                // The bed claim remains reserved, but its sleep-directed navigation
                // must yield while rain has priority over the resident's sleep routine.
                brain.eraseMemory(MemoryModuleType.WALK_TARGET);
                brain.eraseMemory(MemoryModuleType.PATH);
                villager.getNavigation().stop();
                walkTarget=Optional.empty();
            }
        }
        if(walkTarget.isPresent()&&!insideResidence(walkTarget.get().getTarget().currentBlockPosition(),home)){
            brain.eraseMemory(MemoryModuleType.WALK_TARGET);
            villager.getNavigation().stop();
            walkTarget=Optional.empty();
        }
        Path activePath=villager.getNavigation().getPath();
        if(activePath!=null&&!pathStaysInside(activePath,home)){
            brain.eraseMemory(MemoryModuleType.WALK_TARGET);
            villager.getNavigation().stop();
            walkTarget=Optional.empty();
        }
        if(!wander||walkTarget.isPresent()||!villager.getNavigation().isDone()||villager.tickCount%10!=0)return true;
        if(villager.getRandom().nextInt(5)==0)return true;
        BlockPos destination=findRandomReachableInteriorSpot(level,villager,home);
        if(destination!=null)brain.setMemory(MemoryModuleType.WALK_TARGET,new WalkTarget(destination,.48F,1));
        return true;
    }
    private boolean hasActiveInternalPath(Villager villager,ResidenceData.Home home){
        Path path=villager.getNavigation().getPath();
        if(path==null||villager.getNavigation().isDone())return false;
        BlockPos target=villager.getNavigation().getTargetPos();
        return target!=null&&insideResidence(target,home);
    }
    private boolean pathStaysInside(Path path,ResidenceData.Home home){
        for(int i=path.getNextNodeIndex();i<path.getNodeCount();i++)if(!insideResidence(path.getNode(i).asBlockPos(),home))return false;
        return true;
    }
    private BlockPos findRandomReachableInteriorSpot(ServerLevel level,Villager villager,ResidenceData.Home home){
        return findRandomReachableInteriorSpot(level,villager,home,false);
    }
    private BlockPos findRandomReachableInteriorSpot(ServerLevel level,Villager villager,ResidenceData.Home home,boolean avoidDoors){
        var path=findRandomReachableInteriorPath(level,villager,home,avoidDoors,false);
        return path==null?null:path.getTarget();
    }
    private Path findRandomReachableInteriorPath(ServerLevel level,Villager villager,ResidenceData.Home home,
                                                 boolean avoidDoors,boolean covered){
        int r=home.size/2;
        List<BlockPos> candidates=new ArrayList<>();
        for(int y=home.pos.getY()+1;y<home.pos.getY()+home.height()+1;y++)
            for(int x=home.pos.getX()-r;x<=home.pos.getX()+r;x++)
                for(int z=home.pos.getZ()-r;z<=home.pos.getZ()+r;z++){
                    BlockPos feet=new BlockPos(x,y,z);
                    if(!level.hasChunkAt(feet)||!level.hasChunkAt(feet.above())||!level.hasChunkAt(feet.below()))continue;
                    if(covered&&level.canSeeSky(feet.above()))continue;
                    BlockState floor=level.getBlockState(feet.below()),at=level.getBlockState(feet),above=level.getBlockState(feet.above());
                    if(!floor.isFaceSturdy(level,feet.below(),Direction.UP)||!at.getCollisionShape(level,feet).isEmpty()||!above.getCollisionShape(level,feet.above()).isEmpty())continue;
                    if(!at.getFluidState().isEmpty()||!above.getFluidState().isEmpty()||at.isBurning(level,feet)||above.isBurning(level,feet.above()))continue;
                    if(!level.noCollision(villager,new AABB(x+.15,y,z+.15,x+.85,y+1.95,z+.85)))continue;
                    candidates.add(feet);
                }
        Path nearby=null;
        for(int attempt=0;attempt<24&&!candidates.isEmpty();attempt++){
            int index=villager.getRandom().nextInt(candidates.size());
            BlockPos candidate=candidates.remove(index);
            double distance=candidate.distSqr(villager.blockPosition());
            if(distance==0||distance<4.0D&&(!avoidDoors||nearby!=null))continue;
            Path path=villager.getNavigation().createPath(candidate,0);
            if(path==null||!path.canReach()||!pathStaysInside(path,home)||(avoidDoors&&!pathAvoidsWoodenDoors(level,path)))continue;
            if(distance>=4.0D)return path;
            // A small room can have clear footing only within one block of its center.
            nearby=path;
        }
        return nearby;
    }
    private static boolean pathAvoidsWoodenDoors(ServerLevel level,Path path){
        for(int i=path.getNextNodeIndex();i<path.getNodeCount();i++){
            BlockPos node=path.getNode(i).asBlockPos();
            if(!level.hasChunkAt(node))return false;
            BlockState state=level.getBlockState(node);
            if(state.getBlock() instanceof net.minecraft.world.level.block.DoorBlock
                    &&state.is(net.minecraft.tags.BlockTags.WOODEN_DOORS))return false;
        }
        return true;
    }
    private BlockPos findAvailableBed(ServerLevel level,ResidenceData data,Villager villager,ResidenceData.Home home){
        BlockPos anchor=home.pos;int height=home.height(),r=home.size/2;
        for(int y=anchor.getY()+1;y<anchor.getY()+height+1;y++)
            for(int x=anchor.getX()-r;x<=anchor.getX()+r;x++)
                for(int z=anchor.getZ()-r;z<=anchor.getZ()+r;z++){
                    BlockPos p=new BlockPos(x,y,z);
                    if(!level.hasChunkAt(p))continue;
                    BlockState state=level.getBlockState(p);
                    if(!(state.getBlock() instanceof BedBlock) || state.getValue(BedBlock.OCCUPIED) || data.isBedReserved(level.dimension(),p,villager.getUUID()))continue;
                    // Use the head part to avoid selecting the same bed twice.
                    if(state.getValue(BedBlock.PART)!=net.minecraft.world.level.block.state.properties.BedPart.HEAD)continue;
                    BlockPos foot=p.relative(state.getValue(BedBlock.FACING).getOpposite());
                    if(!home.contains(foot))continue;
                    if(!level.hasChunkAt(foot))continue;
                    BlockState footState=level.getBlockState(foot);
                    if(!(footState.getBlock() instanceof BedBlock)
                            ||footState.getValue(BedBlock.PART)!=net.minecraft.world.level.block.state.properties.BedPart.FOOT
                            ||footState.getValue(BedBlock.FACING)!=state.getValue(BedBlock.FACING))continue;
                    if(findReachableBedApproach(level,villager,p,home)==null)continue;
                    if(!claimResidentialBedPoi(level,data,villager,home,p))continue;
                    if(data.reserveBed(villager.getUUID(),level.dimension(),home.pos,p))return p;
                    releaseResidentialBedPoi(level,villager,p);
                }
        return null;
    }
    /** Claim the same HOME POI vanilla sleep behaviors use, instead of relying only on the mod's reservation map. */
    private static boolean claimResidentialBedPoi(ServerLevel level,ResidenceData data,Villager villager,ResidenceData.Home home,BlockPos bed){
        var brain=villager.getBrain();
        net.minecraft.core.GlobalPos current=brain.getMemory(MemoryModuleType.HOME).orElse(null);
        boolean sameHome=current!=null&&current.dimension().equals(level.dimension())&&current.pos().equals(bed);
        if(sameHome){
            if(isRegisteredHomePoi(level,bed))return true;
            // A saved HOME memory may outlive the bed/POI. Forget only this stale
            // memory; PoiManager.release throws when the position has no record.
            brain.eraseMemory(MemoryModuleType.HOME);
            current=null;
        }
        ServerLevel oldLevel=current==null?null:(current.dimension().equals(level.dimension())?level:level.getServer().getLevel(current.dimension()));
        boolean oldPoiLoaded=oldLevel!=null&&oldLevel.hasChunkAt(current.pos());
        if(oldPoiLoaded&&!isRegisteredHomePoi(oldLevel,current.pos())){
            brain.eraseMemory(MemoryModuleType.HOME);
            current=null;
            oldLevel=null;
        }

        // Do not call take() based only on the visible block state. During chunk
        // restoration a bed block and its HOME POI can briefly disagree.
        if(!isRegisteredHomePoi(level,bed))return false;
        var acquired=level.getPoiManager().take(type->type.is(net.minecraft.world.entity.ai.village.poi.PoiTypes.HOME),
                (type,pos)->pos.equals(bed),bed,1);
        if(acquired.isEmpty())return false;
        // Keep a valid old assignment if the new POI could not be claimed. Once
        // the replacement is secured, release the old ticket only if its POI is
        // still present and its chunk is already loaded.
        if(current!=null&&oldPoiLoaded&&oldLevel!=null&&isRegisteredHomePoi(oldLevel,current.pos()))
            oldLevel.getPoiManager().release(current.pos());
        brain.setMemory(MemoryModuleType.HOME,net.minecraft.core.GlobalPos.of(level.dimension(),bed));
        return true;
    }
    private static void releaseResidentialBedPoi(ServerLevel level,Villager villager,BlockPos bed){
        net.minecraft.core.GlobalPos current=villager.getBrain().getMemory(MemoryModuleType.HOME).orElse(null);
        if(current!=null&&current.dimension().equals(level.dimension())&&current.pos().equals(bed)&&level.hasChunkAt(bed)){
            if(isRegisteredHomePoi(level,bed))level.getPoiManager().release(bed);
            villager.getBrain().eraseMemory(MemoryModuleType.HOME);
        }
    }
    private static boolean isRegisteredHomePoi(ServerLevel level,BlockPos pos){
        return level!=null&&level.hasChunkAt(pos)&&level.getPoiManager().getType(pos)
                .filter(type->type.is(net.minecraft.world.entity.ai.village.poi.PoiTypes.HOME)).isPresent();
    }
    public static boolean enteringResidentialBed(Villager resident) {
        return ENTERING_BEDS.containsKey(resident);
    }

    private static boolean enteringBed(Villager resident, BlockPos bed) {
        var entry = ENTERING_BEDS.get(resident);
        return entry != null && entry.bed().equals(bed);
    }

    private static boolean atBedSurface(Villager resident, BlockPos bed) {
        var center = Vec3.atBottomCenterOf(bed);
        return resident.blockPosition().equals(bed)
                && Math.abs(resident.getY() - bed.getY() - 9.0 / 16) < .02
                && resident.position().subtract(center).horizontalDistanceSqr() <= .09
                && supportedAtBed(resident);
    }

    private static boolean atLowBedside(ServerLevel level, Villager resident, BlockPos bed) {
        var mattress = Vec3.atBottomCenterOf(bed).add(0, 9.0 / 16, 0);
        var offset = resident.position().subtract(mattress);
        double along = Math.max(Math.abs(offset.x), Math.abs(offset.z));
        double across = Math.min(Math.abs(offset.x), Math.abs(offset.z));
        if (Math.abs(resident.getY() - bed.getY()) > .5
                || across > .3 || along < .5 || along > .54 + resident.getBbWidth() / 2 || !supportedAtBed(resident)
                || level.noCollision(resident, resident.getBoundingBox().move(offset.scale(-1)))) return false;
        // A low alcove can leave room to lie down but not to stand on the mattress.
        // Approach the unobstructed bedside before switching to the pose on the bed.
        return clearSleepingSpace(level, resident, bed, new Vec3(offset.x, 0, offset.z));
    }

    private static boolean supportedAtBed(Villager resident) {
        return !resident.level().noCollision(resident, resident.getBoundingBox().move(0, -.025, 0));
    }

    private static boolean clearSleepingSpace(ServerLevel level, Villager resident, BlockPos bed, Vec3 bedsideOffset) {
        var center = Vec3.atBottomCenterOf(bed).add(0, .6875, 0);
        var sleeping = resident.getDimensions(net.minecraft.world.entity.Pose.SLEEPING).makeBoundingBox(center);
        return level.noCollision(resident, sleeping.expandTowards(bedsideOffset));
    }

    private static boolean readyToLieDown(ServerLevel level, Villager resident, BlockPos bed) {
        long now = level.getGameTime();
        var entry = ENTERING_BEDS.get(resident);
        if (entry != null && entry.bed().equals(bed) && entry.reachedAt() >= 0) {
            return now > entry.reachedAt();
        }
        // Let physics and synchronization see the resident upright on the mattress
        // before the next tick changes the pose.
        ENTERING_BEDS.put(resident, new BedEntry(bed, now + 40L, now));
        stabilizeSleepingResident(resident);
        resident.getMoveControl().setWantedPosition(resident.getX(), resident.getY(), resident.getZ(), 0);
        return false;
    }

    private static boolean walkOntoBed(ServerLevel level, Villager resident, BlockPos bed) {
        var center = Vec3.atBottomCenterOf(bed).add(0, 9.0 / 16, 0);
        var step = center.subtract(resident.position());
        if (resident.isNoAi() || resident.isPassenger() || resident.isTrading()
                || resident.isInWater() || resident.onClimbable()
                || step.horizontalDistanceSqr() > 3.0 || Math.abs(step.y) > .75) return false;
        boolean canStand = level.noCollision(resident, resident.getBoundingBox().move(step));
        if (!canStand && !clearSleepingSpace(level, resident, bed, new Vec3(-step.x, 0, -step.z))) return false;
        long now = level.getGameTime();
        var entry = ENTERING_BEDS.get(resident);
        if (entry == null || !entry.bed().equals(bed)) {
            ENTERING_BEDS.put(resident, new BedEntry(bed, now + 40L, -1L));
            stabilizeSleepingResident(resident);
        } else if (now >= entry.deadline()) {
            return false;
        } else if (entry.reachedAt() >= 0) {
            ENTERING_BEDS.put(resident, new BedEntry(bed, entry.deadline(), -1L));
        }
        resident.getMoveControl().setWantedPosition(center.x, canStand ? center.y : resident.getY(), center.z, .65);
        return true;
    }

    private BlockPos findReachableBedApproach(ServerLevel level,Villager villager,BlockPos bed,ResidenceData.Home home){
        boolean workerRest=ownsWorkerRest(villager);
        BlockPos origin=villager.blockPosition();
        if ((origin.equals(bed) || enteringBed(villager, bed))
                && bedInsideHome(level, bed, home)) return bed;
        List<BlockPos> approaches=new ArrayList<>();
        for(Direction direction:Direction.Plane.HORIZONTAL){
            BlockPos approach=bed.relative(direction);
            if(!insideResidence(approach,home)||!level.hasChunkAt(approach)||!level.hasChunkAt(approach.below()))continue;
            if(!isSafeDestination(level,villager,approach,home))continue;
            approaches.add(approach);
        }
        var nav=villager.getNavigation();
        if(workerRest&&!nav.isDone()&&approaches.contains(nav.getTargetPos())
            &&validBedRoute(level,villager,nav.getPath(),home))return nav.getTargetPos();

        long now=level.getGameTime();
        var failed=FAILED_BED_ROUTES.get(villager);
        if(failed!=null&&(failed.home!=home||!failed.origin.equals(origin)||failed.width!=home.size||failed.height!=home.height())){
            FAILED_BED_ROUTES.remove(villager);
            failed=null;
        }
        if(failed!=null&&now<failed.retries.getOrDefault(bed,0L))return null;

        approaches.sort(Comparator.comparingDouble(origin::distSqr));
        for(BlockPos approach:approaches){
            Path path=villager.getNavigation().createPath(approach,0);
            if(validBedRoute(level,villager,path,home))return approach;
        }
        if(workerRest&&bedInsideHome(level,bed,home)){
            Path path=nav.createPath(bed,0);
            if(validBedRoute(level,villager,path,home))return bed;
        }
        // A stationary resident can ask for the same failed paths every night tick.
        // Retry within a second and stagger residents so the searches do not all resume together.
        if(failed==null){
            failed=new FailedBedRoutes(home,origin,home.size,home.height(),new HashMap<>());
            FAILED_BED_ROUTES.put(villager,failed);
        }
        failed.retries.put(bed,now+14+Math.floorMod(villager.getId(),7));
        return null;
    }
    private boolean validBedRoute(ServerLevel level,Villager worker,Path path,ResidenceData.Home home){
        // When a pasture overlaps the residential bounds, the safe way to bed can leave those bounds through its gate.
        return path!=null&&path.canReach()&&(pathStaysInside(path,home)
            ||br.com.kraftcity.industry.IndustrialWork.leadsOutOfShepherdPen(level,worker,path));
    }
    private void circulateDuringStorm(ServerLevel level,Villager farmer,ResidenceData.Home home){
        if(farmer.isNoAi()||farmer.isTrading()||farmer.isPassenger())return;
        var brain=farmer.getBrain();
        brain.eraseMemory(MemoryModuleType.WALK_TARGET);
        brain.eraseMemory(MemoryModuleType.PATH);
        var navigation=farmer.getNavigation();
        var path=navigation.getPath();
        if(path!=null&&!navigation.isDone()){
            if(pathStaysInside(path,home))return;
            navigation.stop();
        }
        if(!allowStormShelterSearch(level,farmer))return;
        var targets=stormDestinations(level,farmer,home,true);
        if(targets.isEmpty())return;
        var route=navigation.createPath(targets,0);
        if(route!=null&&route.canReach()&&pathStaysInside(route,home))navigation.moveTo(route,.65D);
    }

    private void shelterDuringStorm(ServerLevel level,Villager villager,ResidenceData.Home home){
        if(!home.dimension.equals(level.dimension())||!level.hasChunkAt(home.pos))return;
        var brain=villager.getBrain();
        brain.eraseMemory(MemoryModuleType.WALK_TARGET);
        brain.eraseMemory(MemoryModuleType.PATH);
        var nav=villager.getNavigation();
        if(!nav.isDone()&&nav.getTargetPos()!=null&&insideResidence(nav.getTargetPos(),home))return;
        if(insideResidence(villager.blockPosition(),home)&&!level.canSeeSky(villager.blockPosition().above())){
            nav.stop();
            return;
        }
        if(!allowStormShelterSearch(level,villager))return;
        var targets=stormDestinations(level,villager,home,true);
        targets.removeIf(pos->level.canSeeSky(pos.above()));
        if(targets.isEmpty())return;
        var route=nav.createPath(targets,0);
        if(route!=null&&route.canReach()&&pathStaysInside(route,home))nav.moveTo(route,homeRouteSpeed(level,false));
    }

    private static boolean allowStormShelterSearch(ServerLevel level,Villager resident){
        long now=level.getGameTime();
        if(now<STORM_SHELTER_RETRY.getOrDefault(resident,0L)||!allowReturnSearch(level,resident.getUUID(),now))return false;
        STORM_SHELTER_RETRY.put(resident,now+35+Math.floorMod(resident.getId(),21));
        return true;
    }

    private Set<BlockPos> stormDestinations(ServerLevel level,Villager resident,ResidenceData.Home home,boolean interior){
        long now=level.getGameTime();
        var layout=STORM_FOOTING.get(home);
        if(layout==null||now>=layout.expires()||layout.width()!=home.size||layout.height()!=home.height()){
            var floor=new ArrayList<BlockPos>();
            for(var cell:home.cells())if(safeFooting(level,cell,home))floor.add(cell.immutable());
            layout=new StormFooting(now+80,home.size,home.height(),floor);
            STORM_FOOTING.put(home,layout);
        }
        var origin=resident.blockPosition();
        var candidates=new ArrayList<BlockPos>(layout.cells());
        var preferred=interior?origin:new BlockPos(home.pos.getX(),Math.max(home.pos.getY()+1,Math.min(home.maxCorner().getY(),origin.getY())),home.pos.getZ());
        candidates.sort(Comparator.<BlockPos>comparingInt(pos->pos.distManhattan(preferred))
                .thenComparingInt(pos->pos.distManhattan(origin)).thenComparing(Comparator.naturalOrder()));
        var selected=new LinkedHashSet<BlockPos>();
        var floors=new HashMap<Integer,Integer>();
        for(var cell:candidates){
            if(interior&&cell.distSqr(origin)<4||floors.getOrDefault(cell.getY(),0)>=6||!isSafeDestination(level,resident,cell,home))continue;
            selected.add(cell);
            floors.merge(cell.getY(),1,Integer::sum);
            if(selected.size()==12)break;
        }
        return selected;
    }

    private static Path residentialPath(Villager worker,BlockPos target,BlockPos anchor,boolean employed){
        var navigation=worker.getNavigation();
        if(!employed||worker.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(anchor))>101*101
            ||worker.blockPosition().distSqr(target)<=32*32)return navigation.createPath(target,0);
        navigation.setMaxVisitedNodesMultiplier(5);
        try{
            return navigation.createPath(target,0,112);
        }finally{
            navigation.resetMaxVisitedNodesMultiplier();
        }
    }

    private static BlockPos findSafeSpot(ServerLevel level,Villager v,ResidenceData.Home home){
        return findSafeSpot(level,v,home,false);
    }

    private static BlockPos findSafeSpot(ServerLevel level,Villager v,ResidenceData.Home home,boolean covered){
        return findSafeSpot(level,v,home,covered,false,null);
    }

    private static BlockPos findSafeSpot(ServerLevel level,Villager v,ResidenceData.Home home,boolean covered,boolean reachable,LivingEntity threat){
        if(reachable&&!v.onGround()&&!v.isInWater())return null;
        int paths=0;
        List<BlockPos> bedApproaches=new ArrayList<>(),candidates=new ArrayList<>();
        for(BlockPos floor:home.cells()){
            if(!level.hasChunkAt(floor))continue;
            if(level.getBlockState(floor).getBlock() instanceof BedBlock)for(Direction d:Direction.Plane.HORIZONTAL)bedApproaches.add(floor.relative(d));
            candidates.add(floor.immutable());
        }
        bedApproaches.sort(Comparator.comparingInt(p->p.distManhattan(v.blockPosition())));
        candidates.sort(Comparator.comparingInt(p->p.distManhattan(v.blockPosition())));
        bedApproaches.addAll(candidates);candidates=bedApproaches;
        Set<BlockPos> seen=new HashSet<>();for(BlockPos feet:candidates){if(!seen.add(feet)||!level.hasChunkAt(feet)||!level.hasChunkAt(feet.above())||!level.hasChunkAt(feet.below()))continue;int fx=feet.getX(),fy=feet.getY(),fz=feet.getZ();
            if(!home.contains(feet))continue;
            if(covered&&level.canSeeSky(feet.above()))continue;
            BlockState floor=level.getBlockState(feet.below());BlockState a=level.getBlockState(feet),b=level.getBlockState(feet.above());
            if(!floor.isFaceSturdy(level,feet.below(),Direction.UP)||!a.getCollisionShape(level,feet).isEmpty()||!b.getCollisionShape(level,feet.above()).isEmpty())continue;
            if(!a.getFluidState().isEmpty()||!b.getFluidState().isEmpty()||a.isBurning(level,feet)||b.isBurning(level,feet.above()))continue;
            if(!level.noCollision(v,new AABB(fx+.15,fy,fz+.15,fx+.85,fy+1.95,fz+.85)))continue;
            if(reachable){
                if(++paths>12)return null;
                var path=residentialPath(v,feet,home.pos,ownsWorkerRest(v));
                if(path==null||!path.canReach()||threat!=null
                        &&!br.com.kraftcity.employment.ResidentThreats.safePath(v,threat,path))continue;
            }
            return feet;
        }
        return null;
    }
    public static void startRegistration(ServerPlayer player, BlockPos pos){
        var level=player.level();
        if(!player.mayBuild()||player.isSpectator()||!level.hasChunkAt(pos)||!level.mayInteract(player,pos)
                ||!(level.getBlockEntity(pos) instanceof ResidentialAnchorBlockEntity anchor))return;
        var tag=player.getPersistentData();
        tag.putLong(POS,pos.asLong());
        tag.putString(DIM,level.dimension().identifier().toString());
        tag.putBoolean(UNLINK,false);
        tag.putBoolean(REG,true);
        REGISTRATION_ANCHORS.put(player,anchor);
        ModNetwork.registrationMode(player,true);
        player.closeContainer();
        player.sendSystemMessage(Component.translatable("message.residenciasaldeoes.register_on"),true);
    }

    public static void cancelRegistration(ServerPlayer player){
        if(!player.getPersistentData().getBooleanOr(REG, false))return;
        player.getPersistentData().remove(REG);
        REGISTRATION_ANCHORS.remove(player);
        ModNetwork.registrationMode(player,false);
        player.sendSystemMessage(Component.translatable("message.residenciasaldeoes.register_off"),true);
    }

    private static boolean validRegistration(ServerPlayer player){
        var tag=player.getPersistentData();
        var level=player.level();
        var pos=BlockPos.of(tag.getLongOr(POS, 0L));
        var anchor=REGISTRATION_ANCHORS.get(player);
        return anchor!=null&&player.isAlive()&&player.mayBuild()&&!player.isSpectator()
            &&tag.getStringOr(DIM, "").equals(level.dimension().identifier().toString())
            &&level.hasChunkAt(pos)&&level.getBlockEntity(pos)==anchor
            &&level.mayInteract(player,pos);
    }

    @SubscribeEvent public void validateRegistration(net.neoforged.neoforge.event.tick.PlayerTickEvent.Post event){
        if(event.getEntity() instanceof ServerPlayer player
                &&player.getPersistentData().getBooleanOr(REG, false)&&!validRegistration(player))cancelRegistration(player);
    }

    @SubscribeEvent public void resetRegistration(PlayerEvent.PlayerLoggedInEvent event){
        event.getEntity().getPersistentData().remove(REG);
        if(event.getEntity() instanceof ServerPlayer player)REGISTRATION_ANCHORS.remove(player);
    }

    @SubscribeEvent public void onNeoCancelRegistrationAtBlock(PlayerInteractEvent.RightClickBlock event) {
        if (cancelRegistrationAtBlock(event)) event.setCanceled(true);
    }

    public boolean cancelRegistrationAtBlock(PlayerInteractEvent.RightClickBlock event){
        if(event.getEntity() instanceof ServerPlayer player&&player.getPersistentData().getBooleanOr(REG, false)){
            event.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
            cancelRegistration(player);
            return true;
        }
        return false;
    }

    @SubscribeEvent public void onNeoOnRegister(PlayerInteractEvent.EntityInteractSpecific event) {
        if (onRegister(event)) event.setCanceled(true);
    }

    public boolean onRegister(PlayerInteractEvent.EntityInteractSpecific event){
        if(!(event.getEntity() instanceof ServerPlayer player))return false;
        var tag=player.getPersistentData();
        boolean registering=tag.getBooleanOr(REG, false);
        if(!(event.getTarget() instanceof Villager villager)){
            if(registering){
                        event.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
                cancelRegistration(player);
                return true;
            }
            return false;
        }
        if(!registering&&!tag.getBooleanOr(UNLINK, false))return false;
        // A linking/unlinking click is a mod action. Always consume it so a failed
        // link (already linked/full/wrong anchor) cannot continue into vanilla
        // villager breeding or another entity interaction.
        event.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
        var level=player.level();
        if(registering&&!validRegistration(player)){cancelRegistration(player);return true;}
        if(!tag.getStringOr(DIM, "").equals(level.dimension().identifier().toString())){player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("message.residenciasaldeoes.wrong_dimension"),true);return true;}
        BlockPos pos=BlockPos.of(tag.getLongOr(POS, 0L));if(!level.hasChunkAt(pos)||!(level.getBlockEntity(pos) instanceof ResidentialAnchorBlockEntity)){tag.putBoolean(REG,false);return true;}
        if(tag.getBooleanOr(UNLINK, false)){
            ResidenceData data=ResidenceData.get(level);ResidenceData.Home home=data.owner(villager.getUUID());
            if(home!=null && home.dimension.equals(level.dimension()) && home.pos.equals(pos)){
                data.unlink(level,villager.getUUID());tag.putBoolean(UNLINK,false);
                player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("message.residenciasaldeoes.unlinked_one"),true);
            }else player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("message.residenciasaldeoes.not_resident"),true);
            return true;
        }
        if(!villager.isAlive()||!level.mayInteract(player,villager.blockPosition())){
            player.sendSystemMessage(Component.translatable("message.residenciasaldeoes.register_denied"),true);
            return true;
        }
        String result=ResidenceData.get(level).link(level,pos,villager);
        String key=switch(result){case "ok"->"message.residenciasaldeoes.linked";case "full"->"message.residenciasaldeoes.full";default->"message.residenciasaldeoes.already";};
        player.sendSystemMessage(net.minecraft.network.chat.Component.translatable(key),true);
        return true;
    }
    private static void broadcastResidentNotice(ServerLevel level,Villager villager,ResidenceData data,String marker,Component message){
        if(data.owner(villager.getUUID())==null||villager.getPersistentData().getBooleanOr(marker, false))return;
        villager.getPersistentData().putBoolean(marker,true);
        for(ServerPlayer player:level.players())player.sendSystemMessage(message);
    }
    private static Component describeResidentDeath(String name,DamageSource source){
        net.minecraft.world.entity.Entity attacker=source.getEntity();
        if(attacker instanceof Zombie)return Component.literal(name+" foi morto por um zumbi.");
        if(attacker instanceof AbstractSkeleton)return Component.literal(name+" foi morto por um esqueleto.");
        if(attacker instanceof net.minecraft.world.entity.monster.Creeper)return Component.literal(name+" foi morto por um creeper.");
        if(attacker!=null)return Component.literal(name+" foi morto por ").append(attacker.getDisplayName()).append(Component.literal("."));
        String suffix=switch(source.getMsgId()){
            case "fall","fallingBlock","flyIntoWall"->" morreu devido a uma queda.";
            case "onFire","inFire","lava","hotFloor"->" morreu queimado.";
            case "drown","dryout"->" morreu afogado.";
            case "lightningBolt"->" morreu atingido por um raio.";
            case "starve"->" morreu de fome.";
            case "freeze"->" morreu congelado.";
            default->" morreu.";
        };
        return Component.literal(name+suffix);
    }
    @SubscribeEvent public void onVillagerConversion(LivingConversionEvent.Post event){
        if(!(event.getEntity() instanceof Villager villager)||!(villager.level() instanceof ServerLevel level))return;
        if(event.getOutcome() instanceof Witch){
            returnConversionCargo(level,villager);
            ResidenceData data=ResidenceData.get(level);
            String name=data.residentName(villager.getUUID());
            broadcastResidentNotice(level,villager,data,RESIDENT_WITCH_NOTICE,Component.literal(name+" foi transformado em bruxa."));
            data.unlinkConverted(level,villager,event.getOutcome());
        }else if(event.getOutcome() instanceof net.minecraft.world.entity.monster.zombie.ZombieVillager zombie
                &&level.getEntity(zombie.getUUID())==zombie){
            // Forge's vanilla infection callback can run before the entity is added.
            finishResidentInfection(level,villager,zombie);
        }
    }
    public static void finishResidentInfection(ServerLevel level,Villager villager,
            net.minecraft.world.entity.monster.zombie.ZombieVillager zombie){
        returnConversionCargo(level,villager);
        if(!br.com.kraftcity.employment.WorkerConversion.infected(level,villager,zombie))
            ResidenceData.get(level).unlinkConverted(level,villager,zombie);
    }
    private static void returnConversionCargo(ServerLevel level,Villager villager){
        if(villager.getPersistentData().contains(EMERALD_TRANSFER))
            finishEmeraldTransfer(level,villager,villager.getPersistentData().getCompoundOrEmpty(EMERALD_TRANSFER),true);
    }
    @SubscribeEvent public void onVillagerDrops(LivingDropsEvent event){
        if(!(event.getEntity() instanceof Villager villager)||villager.isBaby()||!(villager.level() instanceof ServerLevel))return;
        CompoundTag persistent=villager.getPersistentData();
        String marker="residenciasaldeoes_fragment_drop_processed";
        if(persistent.getBooleanOr(marker, false))return;
        persistent.putBoolean(marker,true);
        int count=villager.getRandom().nextInt(10)==0?2:1;
        event.getDrops().add(new ItemEntity(villager.level(),villager.getX(),villager.getY(),villager.getZ(),new ItemStack(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get(),count)));
    }
    @SubscribeEvent public void onDeath(LivingDeathEvent event){
        if(!(event.getEntity() instanceof Villager villager)||!(villager.level() instanceof ServerLevel level))return;
        if(br.com.kraftcity.military.Military.isSoldier(villager))return;
        var source=event.getSource();
        if(br.com.kraftcity.employment.WorkerConversion.mayInfect(villager,source)){
            br.com.kraftcity.employment.WorkerConversion.deferDeath(villager,level,()->finishVillagerDeath(level,villager,source));
        }else finishVillagerDeath(level,villager,source);
    }

    private void finishVillagerDeath(ServerLevel level,Villager villager,DamageSource source){
        var id=villager.getUUID();
        var data=ResidenceData.get(level);
        if(data.owner(id)!=null)broadcastResidentNotice(level,villager,data,RESIDENT_DEATH_NOTICE,
            describeResidentDeath(data.residentName(id),source));
        if(villager.getPersistentData().contains(EMERALD_TRANSFER))
            finishEmeraldTransfer(level,villager,villager.getPersistentData().getCompoundOrEmpty(EMERALD_TRANSFER),true);
        ResidentialMeals.cancel(level,villager);
        data.forgetResidentHunger(id);
        data.unlink(level,id);
    }
}
