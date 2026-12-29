package br.com.kraftcity.employment;

import br.com.kraftcity.compat.BlockInteraction;
import br.com.kraftcity.compat.WorkerActor;
import br.com.kraftcity.persistence.KraftSavedData;

import br.com.kraftcity.industry.IndustrialWork;
import br.com.residenciasaldeoes.data.ResidenceData;
import br.com.residenciasaldeoes.VillagerResidenceEvents;
import com.mojang.authlib.GameProfile;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.registries.BuiltInRegistries;

public final class WorkerGates {
    private record OpenDoor(Block block,UUID worker,long closeAfter,boolean emergency){}
    private record GateLease(Identifier block,Direction facing,UUID worker,long closeAfter){}
    private static final Map<ServerLevel,Map<BlockPos,OpenDoor>> OPENED_DOORS=new WeakHashMap<>();
    private static final Map<Villager,Long> NEXT_OPEN=new WeakHashMap<>();
    private static final int CROSSING_GRACE=20;
    private static final int CLOSE_RETRY=40;

    private static final class FenceLeases extends SavedData {
        private static final SavedDataType<FenceLeases> TYPE = KraftSavedData.type(
                "kraftcity_fence_passages", FenceLeases::new, FenceLeases::load, FenceLeases::save);
        private final Map<BlockPos,GateLease> gates=new HashMap<>();

        static FenceLeases get(ServerLevel level){
            return KraftSavedData.get(level, TYPE);
        }

        private static FenceLeases load(CompoundTag tag){
            var result=new FenceLeases();
            for(var entry:tag.getListOrEmpty("gates")){
                var data=(CompoundTag)entry;
                var block=Identifier.tryParse(data.getStringOr("block", ""));
                var facing=Direction.byName(data.getStringOr("facing", ""));
                if(block!=null&&facing!=null&&data.read("worker", net.minecraft.core.UUIDUtil.CODEC).isPresent()){
                    result.gates.put(BlockPos.of(data.getLongOr("pos", 0L)),
                        new GateLease(block,facing,data.read("worker", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(),data.getLongOr("after", 0L)));
                }
            }
            return result;
        }

        private CompoundTag save(CompoundTag tag){
            var list=new ListTag();
            gates.forEach((pos,lease)->{
                var data=new CompoundTag();
                data.putLong("pos",pos.asLong());
                data.putString("block",lease.block().toString());
                data.putString("facing",lease.facing().getName());
                data.store("worker", net.minecraft.core.UUIDUtil.CODEC,lease.worker());
                data.putLong("after",lease.closeAfter());
                list.add(data);
            });
            tag.put("gates",list);
            return tag;
        }

        void remember(BlockPos pos,BlockState state,UUID worker,long until){
            var old=gates.get(pos);
            var block=BuiltInRegistries.BLOCK.getKey(state.getBlock());
            var facing=state.getValue(FenceGateBlock.FACING);
            if(block==null||old!=null&&old.closeAfter()>=until&&old.block().equals(block)&&old.facing()==facing)return;
            gates.put(pos.immutable(),new GateLease(block,facing,worker,until));
            setDirty();
        }
    }

    private WorkerGates(){}

    public static boolean leased(ServerLevel level, BlockPos pos) {
        var lease = FenceLeases.get(level).gates.get(pos);
        if (lease == null) return false;
        var state = level.getBlockState(pos);
        return state.getBlock() instanceof FenceGateBlock && state.getValue(FenceGateBlock.OPEN)
                && lease.block().equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()))
                && lease.facing() == state.getValue(FenceGateBlock.FACING);
    }

    public static boolean manages(ServerLevel level,Villager villager){
        return Employment.active(villager)||ResidenceData.get(level).owner(villager.getUUID())!=null;
    }

    public static boolean passable(ServerLevel level,Villager worker,BlockPos pos){
        var state=level.getBlockState(pos);
        if(state.getBlock() instanceof FenceGateBlock)return state.getValue(FenceGateBlock.OPEN)||manages(level,worker);
        return state.getBlock() instanceof DoorBlock&&state.is(BlockTags.WOODEN_DOORS)
                &&manages(level,worker)&&(!VillagerResidenceEvents.shouldBlockResidentDoorOpening(level,worker,pos)
                    ||Employment.fleeing(worker)
                    ||br.com.kraftcity.military.Military.guardReturning(level,worker)
                    ||VillagerResidenceEvents.returningFromWork(worker)
                    ||VillagerResidenceEvents.returningThroughHomeDoor(level,worker,pos)
                    ||VillagerResidenceEvents.approachingResidentialBed(level,worker)
                    ||br.com.residenciasaldeoes.ResidentialMeals.eating(worker)
                    ||workingInOrdinaryRain(level,worker));
    }

    // Weather keeps an unused door closed. A worker following a legitimate route
    // may open it temporarily, using the same permission and closure checks.
    private static boolean workingInOrdinaryRain(ServerLevel level,Villager worker){
        return level.isRaining()&&!level.isThundering()&&IndustrialWork.day(level)
                &&(IndustrialWork.ownsNavigation(worker)
                    ||br.com.kraftcity.commerce.CommercialWork.ownsNavigation(worker)
                    ||br.com.kraftcity.builder.BuilderWork.ownsNavigation(worker));
    }

    static void openAlongPath(ServerLevel level,Villager worker){
        if(worker.isNoAi()||worker.isSleeping())return;
        var station=EmploymentData.get(level).assigned(worker.getUUID());
        if(!manages(level,worker))return;
        var path=worker.getNavigation().getPath();
        if(path==null||path.isDone())return;
        long now=level.getGameTime();
        if(NEXT_OPEN.getOrDefault(worker,Long.MIN_VALUE)>now)return;
        // The pathfinder may start inside the threshold, then advance past its
        // first node while the closed leaf is still in front of the villager.
        if (openWalkingPassage(level, worker, station, worker.blockPosition())) return;
        for (int i = path.getNextNodeIndex(); i < Math.min(path.getNodeCount(), path.getNextNodeIndex() + 4); i++) {
            if (openWalkingPassage(level, worker, station, path.getNode(i).asBlockPos())) return;
        }
    }

    private static boolean openWalkingPassage(ServerLevel level, Villager worker, EmploymentData.Station station,
                                              BlockPos pos) {
        if (!level.hasChunkAt(pos) || worker.distanceToSqr(Vec3.atCenterOf(pos)) > 6.25) return false;
        var state = level.getBlockState(pos);
        boolean emergency=Employment.fleeing(worker);
        boolean door = state.is(BlockTags.WOODEN_DOORS) && state.getBlock() instanceof DoorBlock
            && (emergency || !worker.getPersistentData().contains("residenciasaldeoes_night_door_task")
                && !worker.getPersistentData().contains("residenciasaldeoes_emerald_transfer"));
        if (!door && !(state.getBlock() instanceof FenceGateBlock)) return false;
        if (door && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER) {
            pos = pos.below();
            state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof DoorBlock)) return false;
        }
        if (state.getValue(BlockStateProperties.OPEN)) {
            if (door && emergency && !state.getValue(BlockStateProperties.POWERED))
                rememberDoor(level,pos,state.getBlock(),worker.getUUID(),true);
            return false;
        }
        if (!passable(level, worker, pos)) return false;
        open(level, worker, station, pos, state, door);
        return true;
    }

    public static boolean openFenceGate(ServerLevel level,Villager worker,BlockPos pos){
        if(!level.hasChunkAt(pos)||worker.distanceToSqr(Vec3.atCenterOf(pos))>6.25
            ||worker.isNoAi()||worker.isSleeping())return false;
        var station=EmploymentData.get(level).assigned(worker.getUUID());
        var state=level.getBlockState(pos);
        if(station==null||!station.active||!(state.getBlock() instanceof FenceGateBlock))return false;
        return state.getValue(BlockStateProperties.OPEN)||open(level,worker,station,pos,state,false);
    }

    public static boolean openForProfessionalWolf(ServerLevel level,EmploymentData.Station station,
                                             Wolf wolf,BlockPos pos){
        if(!br.com.kraftcity.industry.WolfTrainerWork.canCrossGate(level,wolf,pos)
                ||!level.hasChunkAt(pos)||wolf.distanceToSqr(Vec3.atCenterOf(pos))>4)return false;
        var state=level.getBlockState(pos);
        if(!(state.getBlock() instanceof FenceGateBlock))return false;
        if(state.getValue(FenceGateBlock.OPEN))return true;
        if(station.worker!=null&&level.getEntity(station.worker) instanceof Villager trainer)
            return open(level,trainer,station,pos,state,false,wolf);
        if(!br.com.kraftcity.industry.WolfTrainerWork.orphanAt(level,station,wolf))return false;
        var traveler=WorkerActor.get(level,new GameProfile(wolf.getUUID(),"KCWorker"));
        traveler.setPos(wolf.position());
        traveler.setItemInHand(InteractionHand.MAIN_HAND,net.minecraft.world.item.ItemStack.EMPTY);
        return br.com.kraftcity.logistics.DiscardChests.canOpen(level,pos,traveler)
                &&openPassage(level,traveler,wolf,wolf.getUUID(),pos,state,false);
    }

    public static boolean openGuardPassage(ServerLevel level,Villager soldier,BlockPos pos){
        if(!level.hasChunkAt(pos)||soldier.distanceToSqr(Vec3.atCenterOf(pos))>6.25
                ||!br.com.kraftcity.military.Military.guardReturning(level,soldier))return false;
        var state=level.getBlockState(pos);
        if(state.getBlock() instanceof FenceGateBlock)return openFenceGate(level,soldier,pos);
        if(!(state.getBlock() instanceof DoorBlock)||!state.is(BlockTags.WOODEN_DOORS)
                ||state.getValue(DoorBlock.HALF)!=DoubleBlockHalf.LOWER)return false;
        var station=EmploymentData.get(level).assigned(soldier.getUUID());
        return state.getValue(BlockStateProperties.OPEN)||open(level,soldier,station,pos,state,true);
    }

    static boolean useRoutePassage(ServerLevel level,Villager worker,BlockPos pos){
        var state=level.getBlockState(pos);
        if(!(state.getBlock() instanceof FenceGateBlock)&&!(state.getBlock() instanceof DoorBlock))return true;
        if(state.getValue(BlockStateProperties.OPEN))return true;
        long now=level.getGameTime();
        if(!passable(level,worker,pos)||NEXT_OPEN.getOrDefault(worker,Long.MIN_VALUE)>now
                ||worker.distanceToSqr(Vec3.atCenterOf(pos))>6.25)return false;
        if(state.getBlock() instanceof FenceGateBlock)return openFenceGate(level,worker,pos);
        if(state.getValue(DoorBlock.HALF)==DoubleBlockHalf.UPPER)pos=pos.below();
        return open(level,worker,EmploymentData.get(level).assigned(worker.getUUID()),pos,level.getBlockState(pos),true);
    }

    public static boolean restoreFenceGateLease(ServerLevel level,Villager worker,BlockPos pos,long crossingUntil){
        if(!level.hasChunkAt(pos))return true;
        var state=level.getBlockState(pos);
        if(!(state.getBlock() instanceof FenceGateBlock)||!state.getValue(BlockStateProperties.OPEN)
                ||state.getValue(BlockStateProperties.POWERED))return false;
        var data=FenceLeases.get(level);
        var previous=data.gates.get(pos);
        long earliest=previous==null?level.getGameTime()+CROSSING_GRACE:previous.closeAfter();
        data.remember(pos,state,worker.getUUID(),Math.max(earliest,crossingUntil));
        return true;
    }

    public static boolean leasedBy(ServerLevel level,BlockPos pos,UUID worker){
        var lease=FenceLeases.get(level).gates.get(pos);
        return lease!=null&&lease.worker().equals(worker);
    }

    private static boolean open(ServerLevel level,Villager worker,EmploymentData.Station station,
                                BlockPos pos,net.minecraft.world.level.block.state.BlockState state,boolean door){
        return open(level,worker,station,pos,state,door,worker);
    }

    private static boolean open(ServerLevel level,Villager worker,EmploymentData.Station station,
                                BlockPos pos,BlockState state,boolean door,Mob traveler){
        if(traveler==worker)NEXT_OPEN.put(worker,level.getGameTime()+10);
        var actor=actor(level,station,worker);
        if((station!=null&&!IndustrialWork.allowed(level,station,worker,pos,null,door?"open_door":"open_gate")))return false;
        if(traveler!=worker)actor.setPos(traveler.position());
        boolean opened=openPassage(level,actor,traveler,worker.getUUID(),pos,state,door);
        if(opened&&!door&&station!=null&&station.profession==Profession.BREEDER)
            br.com.kraftcity.industry.ButcherWork.trackBreederGate(level,station,pos);
        return opened;
    }

    private static boolean openPassage(ServerLevel level,net.minecraft.server.level.ServerPlayer actor,Mob traveler,
                                       UUID opener,BlockPos pos,BlockState state,boolean door){
        var hit=new BlockHitResult(Vec3.atCenterOf(pos),traveler.getDirection().getOpposite(),pos,false);
        if(!level.getWorldBorder().isWithinBounds(pos)||!level.mayInteract(actor,pos))return false;
        boolean canInteract = BlockInteraction.canUseBlock(actor,InteractionHand.MAIN_HAND,pos,hit);
        if(!canInteract||level.getBlockState(pos)!=state)return false;
        state.useWithoutItem(level, actor, hit);
        var opened=level.getBlockState(pos);
        if(!opened.is(state.getBlock())||!opened.getValue(BlockStateProperties.OPEN))return false;
        long now=level.getGameTime();
        if(door)rememberDoor(level,pos,opened.getBlock(),opener,traveler instanceof Villager worker&&Employment.fleeing(worker));
        else FenceLeases.get(level).remember(pos,opened,opener,now+CROSSING_GRACE);
        return true;
    }

    private static void rememberDoor(ServerLevel level,BlockPos pos,Block block,UUID worker,boolean emergency) {
        var doors=OPENED_DOORS.computeIfAbsent(level,key->new HashMap<>());
        var previous=doors.get(pos);
        if (previous!=null&&previous.block()==block&&previous.emergency()) return;
        doors.put(pos.immutable(),new OpenDoor(block,worker,level.getGameTime()+15,emergency));
    }

    private static net.minecraft.server.level.ServerPlayer actor(ServerLevel level,EmploymentData.Station station,Villager worker){
        if(station!=null)return IndustrialWork.actor(level,station,worker);
        var actor=WorkerActor.get(level,new GameProfile(worker.getUUID(),"KCWorker"));
        actor.setPos(worker.position());
        actor.setItemInHand(InteractionHand.MAIN_HAND,net.minecraft.world.item.ItemStack.EMPTY);
        return actor;
    }

    static void closeVacant(ServerLevel level){
        closeFencePassages(level);
        var gates=OPENED_DOORS.get(level);
        if(gates==null)return;
        long now=level.getGameTime();
        gates.entrySet().removeIf(entry->{
            var pos=entry.getKey();
            if(!level.hasChunkAt(pos))return false;
            var state=level.getBlockState(pos);
            if(!state.is(entry.getValue().block())||!state.getValue(BlockStateProperties.OPEN)
                ||state.getValue(BlockStateProperties.POWERED))return true;
            double clearance=entry.getValue().emergency()?.12:.85;
            if(now<entry.getValue().closeAfter()||!level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
                    new AABB(pos).inflate(clearance,1,clearance)).isEmpty())return false;
            if (level.getEntitiesOfClass(Villager.class,AABB.unitCubeFromLowerCorner(Vec3.atLowerCornerOf(pos)).inflate(3,1,3),
                    villager -> Employment.fleeing(villager) && isCrossing(villager,pos)).size()>0) return false;
            if(!(level.getEntity(entry.getValue().worker()) instanceof Villager worker))return false;
            var station=EmploymentData.get(level).assigned(worker.getUUID());
            boolean door=state.getBlock() instanceof DoorBlock;
            if(!manages(level,worker)||(station!=null&&!IndustrialWork.allowed(level,station,worker,pos,null,door?"close_door":"close_gate"))
                ||level.getBlockState(pos)!=state)return true;
            var actor=actor(level,station,worker);
            if(!level.mayInteract(actor,pos))return true;
            var hit=new BlockHitResult(Vec3.atCenterOf(pos),worker.getDirection().getOpposite(),pos,false);
            boolean canInteract = BlockInteraction.canUseBlock(actor,InteractionHand.MAIN_HAND,pos,hit);
            if(!canInteract||level.getBlockState(pos)!=state)return true;
            state.useWithoutItem(level, actor, hit);
            return true;
        });
    }

    private static boolean isCrossing(Villager worker, BlockPos door) {
        var path=worker.getNavigation().getPath();
        if (path==null || path.isDone()) return false;
        for (int i=path.getNextNodeIndex();i<Math.min(path.getNodeCount(),path.getNextNodeIndex()+4);i++) {
            var step=path.getNode(i).asBlockPos();
            if (step.equals(door) || step.equals(door.above())) return true;
        }
        return false;
    }

    private static void closeFencePassages(ServerLevel level){
        var data=FenceLeases.get(level);
        long now=level.getGameTime();
        if(data.gates.entrySet().removeIf(entry->{
            var pos=entry.getKey();
            if(!level.isPositionEntityTicking(pos)||!level.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(pos)))return false;
            var lease=entry.getValue();
            var state=level.getBlockState(pos);
            if(!(state.getBlock() instanceof FenceGateBlock)||!state.is(BuiltInRegistries.BLOCK.getValue(lease.block()))
                    ||state.getValue(FenceGateBlock.FACING)!=lease.facing()
                    ||!state.getValue(FenceGateBlock.OPEN)||state.getValue(FenceGateBlock.POWERED))return true;
            if(now<lease.closeAfter()||!vacantGate(level,pos,state)||crossing(level,pos,state))return false;
            if(!level.getWorldBorder().isWithinBounds(pos))return true;
            var worker=level.getEntity(lease.worker()) instanceof Villager villager?villager:null;
            var station=EmploymentData.get(level).assigned(lease.worker());
            if(worker!=null&&station!=null&&!IndustrialWork.allowed(level,station,worker,pos,null,"close_gate"))
                return retryFenceClose(level,data,entry,station);
            var actor=worker==null?WorkerActor.get(level,new GameProfile(lease.worker(),"KCWorker"))
                :actor(level,station,worker);
            // A lease may outlive the opener's loaded chunk or employment.
            var center=Vec3.atCenterOf(pos);
            if(worker==null){
                actor.setPos(center.x,center.y,center.z);
                actor.setItemInHand(InteractionHand.MAIN_HAND,net.minecraft.world.item.ItemStack.EMPTY);
            }
            if(!level.mayInteract(actor,pos)||!br.com.kraftcity.logistics.DiscardChests.canOpen(level,pos,actor)
                    ||level.getBlockState(pos)!=state)return retryFenceClose(level,data,entry,station);
            var hit=new BlockHitResult(center,lease.facing(),pos,false);
            boolean canInteract = BlockInteraction.canUseBlock(actor,InteractionHand.MAIN_HAND,pos,hit);
            if(!canInteract||level.getBlockState(pos)!=state)
                return retryFenceClose(level,data,entry,station);
            state.useWithoutItem(level, actor, hit);
            var after=level.getBlockState(pos);
            return !(after.getBlock() instanceof FenceGateBlock)||!after.getValue(BlockStateProperties.OPEN)
                    ||retryFenceClose(level,data,entry,station);
        }))data.setDirty();
    }

    private static boolean retryFenceClose(ServerLevel level,FenceLeases data,Map.Entry<BlockPos,GateLease> entry,
                                           EmploymentData.Station station){
        var lease=entry.getValue();
        entry.setValue(new GateLease(lease.block(),lease.facing(),lease.worker(),level.getGameTime()+CLOSE_RETRY));
        data.setDirty();
        if(station!=null&&station.worker!=null&&station.profession==Profession.BREEDER)
            IndustrialWork.alert(level,station,"gate_close","O fechamento do portão foi impedido. Nova tentativa em instantes.");
        return false;
    }

    public static boolean residentCrossingDoor(ServerLevel level, BlockPos door, Villager closer) {
        var opening = new AABB(door).expandTowards(0, 1, 0).inflate(.55, 0, .55);
        for (var resident : level.getEntitiesOfClass(Villager.class, opening,
                candidate -> candidate != closer && !candidate.isSleeping() && !candidate.isNoAi())) {
            var path = resident.getNavigation().getPath();
            if (path == null || path.isDone()) continue;
            if (resident.blockPosition().equals(door)) return true;
            for (int i = path.getNextNodeIndex(); i < Math.min(path.getNodeCount(), path.getNextNodeIndex() + 2); i++) {
                if (path.getNode(i).asBlockPos().equals(door) && passable(level, resident, door)) return true;
            }
        }
        return false;
    }

    private static boolean crossing(ServerLevel level,BlockPos pos,BlockState gate){
        var axis=Vec3.atLowerCornerOf(gate.getValue(FenceGateBlock.FACING).getUnitVec3i());
        var center=Vec3.atBottomCenterOf(pos);
        for(var worker:level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class,AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(pos)).inflate(1,0,1),
                mob->!mob.isNoAi()&&!mob.isSleeping()&&(mob instanceof Villager
                    ||mob instanceof net.minecraft.world.entity.animal.wolf.Wolf wolf
                        &&br.com.kraftcity.industry.WolfTrainerWork.canCrossGate(level,wolf,pos)))){
            var path=worker.getNavigation().getPath();
            if(path==null||path.isDone()||worker.horizontalCollision)continue;
            var motion=worker.getDeltaMovement();
            if(Math.abs(motion.dot(axis))<.005)continue;
            var offset=worker.position().subtract(center);
            if(offset.dot(axis)*motion.dot(axis)>=0)continue;
            for(int i=path.getNextNodeIndex();i<Math.min(path.getNodeCount(),path.getNextNodeIndex()+3);i++){
                if(path.getNode(i).asBlockPos().equals(pos))return true;
            }
        }
        return false;
    }

    private static boolean vacantGate(ServerLevel level,BlockPos pos,BlockState state){
        // The closed collision shape, rather than nearby animals in the pen, determines whether the gate can close.
        var closed=state.setValue(BlockStateProperties.OPEN,false).getCollisionShape(level,pos);
        return closed.toAabbs().stream().noneMatch(box->!level.getEntitiesOfClass(
                net.minecraft.world.entity.LivingEntity.class,box.move(pos).inflate(.08)).isEmpty());
    }

}
