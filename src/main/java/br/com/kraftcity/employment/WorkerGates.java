package br.com.kraftcity.employment;

import br.com.kraftcity.industry.IndustrialWork;
import br.com.residenciasaldeoes.data.ResidenceData;
import br.com.residenciasaldeoes.VillagerResidenceEvents;
import com.mojang.authlib.GameProfile;
import net.minecraftforge.common.util.FakePlayerFactory;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.eventbus.api.Event;

public final class WorkerGates {
    private record OpenGate(Block block,UUID worker,long closeAfter,boolean herdPassage){}
    private static final Map<ServerLevel,Map<BlockPos,OpenGate>> OPENED=new WeakHashMap<>();
    private static final Map<Villager,Long> NEXT_OPEN=new WeakHashMap<>();

    private WorkerGates(){}

    public static boolean manages(ServerLevel level,Villager villager){
        return Employment.active(villager)||ResidenceData.get(level).owner(villager.getUUID())!=null;
    }

    public static boolean passable(ServerLevel level,Villager worker,BlockPos pos){
        var state=level.getBlockState(pos);
        if(state.getBlock() instanceof FenceGateBlock)return manages(level,worker);
        return state.getBlock() instanceof DoorBlock&&state.is(BlockTags.WOODEN_DOORS)
                &&manages(level,worker)&&(!VillagerResidenceEvents.shouldBlockResidentDoorOpening(level,worker,pos)
                    ||br.com.kraftcity.military.Military.guardReturning(level,worker));
    }

    static void openAlongPath(ServerLevel level,Villager worker){
        if(worker.isNoAi()||worker.isSleeping())return;
        var station=EmploymentData.get(level).assigned(worker.getUUID());
        if(!manages(level,worker))return;
        var path=worker.getNavigation().getPath();
        if(path==null||path.isDone())return;
        long now=level.getGameTime();
        if(NEXT_OPEN.getOrDefault(worker,Long.MIN_VALUE)>now)return;
        for(int i=path.getNextNodeIndex();i<Math.min(path.getNodeCount(),path.getNextNodeIndex()+4);i++){
            var pos=path.getNode(i).asBlockPos();
            if(!level.hasChunkAt(pos)||worker.distanceToSqr(Vec3.atCenterOf(pos))>6.25)continue;
            var state=level.getBlockState(pos);
            boolean door=state.is(BlockTags.WOODEN_DOORS)&&state.getBlock() instanceof DoorBlock
                &&!worker.getPersistentData().contains("residenciasaldeoes_night_door_task")
                &&!worker.getPersistentData().contains("residenciasaldeoes_emerald_transfer");
            if(!door&&!(state.getBlock() instanceof FenceGateBlock))continue;
            if(!passable(level,worker,pos))continue;
            if(door&&state.getValue(DoorBlock.HALF)==DoubleBlockHalf.UPPER){
                pos=pos.below();
                state=level.getBlockState(pos);
                if(!(state.getBlock() instanceof DoorBlock))continue;
            }
            if(state.getValue(BlockStateProperties.OPEN))continue;
            open(level,worker,station,pos,state,door);
            return;
        }
    }

    public static boolean openFenceGate(ServerLevel level,Villager worker,BlockPos pos){
        if(!level.hasChunkAt(pos)||worker.distanceToSqr(Vec3.atCenterOf(pos))>6.25
            ||worker.isNoAi()||worker.isSleeping())return false;
        var station=EmploymentData.get(level).assigned(worker.getUUID());
        var state=level.getBlockState(pos);
        if(station==null||!station.active||!(state.getBlock() instanceof FenceGateBlock))return false;
        return state.getValue(BlockStateProperties.OPEN)||open(level,worker,station,pos,state,false);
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

    public static boolean restoreFenceGateLease(ServerLevel level,Villager worker,BlockPos pos,long crossingUntil){
        if(!level.hasChunkAt(pos))return true;
        var state=level.getBlockState(pos);
        if(!(state.getBlock() instanceof FenceGateBlock)||!state.getValue(BlockStateProperties.OPEN)
                ||state.getValue(BlockStateProperties.POWERED))return false;
        OPENED.computeIfAbsent(level,key->new HashMap<>()).compute(pos,(gate,existing)->{
            long deadline=existing==null?level.getGameTime()+15:existing.closeAfter();
            return new OpenGate(state.getBlock(),worker.getUUID(),Math.max(deadline,crossingUntil),true);
        });
        return true;
    }

    private static boolean open(ServerLevel level,Villager worker,EmploymentData.Station station,
                                BlockPos pos,net.minecraft.world.level.block.state.BlockState state,boolean door){
        long now=level.getGameTime();
        NEXT_OPEN.put(worker,now+10);
        var actor=actor(level,station,worker);
        var hit=new BlockHitResult(Vec3.atCenterOf(pos),worker.getDirection().getOpposite(),pos,false);
        if((station!=null&&!IndustrialWork.allowed(level,station,worker,pos,null,door?"open_door":"open_gate"))
            ||!level.getWorldBorder().isWithinBounds(pos)||!level.mayInteract(actor,pos))return false;
        var interaction=ForgeHooks.onRightClickBlock(actor,InteractionHand.MAIN_HAND,pos,hit);
        if(interaction.isCanceled()||interaction.getUseBlock()==Event.Result.DENY||level.getBlockState(pos)!=state)return false;
        state.use(level,actor,InteractionHand.MAIN_HAND,hit);
        var opened=level.getBlockState(pos);
        if(!opened.is(state.getBlock())||!opened.getValue(BlockStateProperties.OPEN))return false;
        OPENED.computeIfAbsent(level,key->new HashMap<>()).put(pos,new OpenGate(opened.getBlock(),worker.getUUID(),now+15,false));
        return true;
    }

    private static net.minecraft.server.level.ServerPlayer actor(ServerLevel level,EmploymentData.Station station,Villager worker){
        if(station!=null)return IndustrialWork.actor(level,station,worker);
        var actor=FakePlayerFactory.get(level,new GameProfile(worker.getUUID(),"KCWorker"));
        actor.setPos(worker.position());
        actor.setItemInHand(InteractionHand.MAIN_HAND,net.minecraft.world.item.ItemStack.EMPTY);
        return actor;
    }

    static void closeVacant(ServerLevel level){
        var gates=OPENED.get(level);
        if(gates==null)return;
        long now=level.getGameTime();
        gates.entrySet().removeIf(entry->{
            var pos=entry.getKey();
            if(!level.hasChunkAt(pos))return false;
            var state=level.getBlockState(pos);
            if(!state.is(entry.getValue().block())||!state.getValue(BlockStateProperties.OPEN)
                ||state.getValue(BlockStateProperties.POWERED))return true;
            if(now<entry.getValue().closeAfter()||!vacant(level,pos,state,entry.getValue().herdPassage()))return false;
            if(!(level.getEntity(entry.getValue().worker()) instanceof Villager worker))return false;
            var station=EmploymentData.get(level).assigned(worker.getUUID());
            boolean door=state.getBlock() instanceof DoorBlock;
            if(!manages(level,worker)||(station!=null&&!IndustrialWork.allowed(level,station,worker,pos,null,door?"close_door":"close_gate"))
                ||level.getBlockState(pos)!=state)return true;
            var actor=actor(level,station,worker);
            if(!level.mayInteract(actor,pos))return true;
            var hit=new BlockHitResult(Vec3.atCenterOf(pos),worker.getDirection().getOpposite(),pos,false);
            var interaction=ForgeHooks.onRightClickBlock(actor,InteractionHand.MAIN_HAND,pos,hit);
            if(interaction.isCanceled()||interaction.getUseBlock()==Event.Result.DENY||level.getBlockState(pos)!=state)return true;
            state.use(level,actor,InteractionHand.MAIN_HAND,hit);
            return true;
        });
    }

    private static boolean vacant(ServerLevel level,BlockPos pos,BlockState state,boolean herdPassage){
        if(!herdPassage)
            return level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,new AABB(pos).inflate(.85,1,.85)).isEmpty();
        // The crossing lease protects approaching animals. Once it ends, keep
        // the gate open only for entities in the space the closed gate occupies.
        var closed=state.setValue(BlockStateProperties.OPEN,false).getCollisionShape(level,pos);
        return closed.toAabbs().stream().noneMatch(box->!level.getEntitiesOfClass(
                net.minecraft.world.entity.LivingEntity.class,box.move(pos).inflate(.08)).isEmpty());
    }

}
