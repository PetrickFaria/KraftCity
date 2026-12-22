package br.com.kraftcity.logistics;

import br.com.kraftcity.persistence.KraftBlockMetadata;
import br.com.kraftcity.KraftCity;
import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.ResidentWaterEscape;
import br.com.residenciasaldeoes.ResidentialMeals;
import br.com.residenciasaldeoes.mixin.DiscardBarrelLidMixin;
import br.com.residenciasaldeoes.mixin.DiscardChestLidMixin;
import br.com.residenciasaldeoes.mixin.DiscardEnderLidMixin;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ContainerOpenersCounter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

@Mod.EventBusSubscriber(modid=KraftCity.MOD_ID)
public final class DiscardLids {
    public interface WorkerOpener {
        void kraftcity$setWorkerOpen(Level level, BlockPos pos, BlockState state, boolean open);
    }

    private record Lease(long until, UUID station, int hurtAt) {}
    private record Open(Map<UUID,Lease> workers, Runnable close) {}
    private static final String BARREL_OPEN="KCDiscardWorkerBarrel";
    private static final Map<ServerLevel,Map<BlockEntity,Open>> OPEN=new IdentityHashMap<>();
    private static final Map<ServerLevel,Set<BlockPos>> BARRELS_TO_RESET=new IdentityHashMap<>();

    public static boolean accessible(ServerLevel level,Villager worker,BlockPos pos){
        if(!worker.isAlive()||worker.level()!=level||!level.hasChunkAt(pos)||worker.distanceToSqr(Vec3.atCenterOf(pos))>9)return false;
        var hit=level.clip(new ClipContext(worker.getEyePosition(),Vec3.atCenterOf(pos),
            ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,worker));
        return hit.getType()==HitResult.Type.MISS||hit.getBlockPos().equals(pos);
    }

    public static void afterApproval(ServerLevel level,BlockEntity tile,Villager worker){
        if(tile==null||tile.isRemoved()||tile.getLevel()!=level||!accessible(level,worker,tile.getBlockPos()))return;
        var station=EmploymentData.get(level).assigned(worker.getUUID());
        var lease=new Lease(level.getGameTime()+16,station==null?null:station.id,worker.getLastHurtByMobTimestamp());
        worker.getLookControl().setLookAt(Vec3.atCenterOf(tile.getBlockPos()));
        activate(level,tile,worker.getUUID(),lease);
        var state=tile.getBlockState();
        if(tile instanceof ChestBlockEntity&&state.hasProperty(ChestBlock.TYPE)&&state.getValue(ChestBlock.TYPE)!=ChestType.SINGLE){
            var other=tile.getBlockPos().relative(ChestBlock.getConnectedDirection(state));
            if(level.hasChunkAt(other)&&level.getBlockEntity(other) instanceof ChestBlockEntity half){
                var otherState=half.getBlockState();
                if(otherState.is(state.getBlock())&&otherState.getValue(ChestBlock.TYPE)!=ChestType.SINGLE
                        &&other.relative(ChestBlock.getConnectedDirection(otherState)).equals(tile.getBlockPos()))
                    activate(level,half,worker.getUUID(),lease);
            }
        }
    }

    private static void activate(ServerLevel level,BlockEntity tile,UUID worker,Lease lease){
        var openTiles=OPEN.computeIfAbsent(level,key->new IdentityHashMap<>());
        var existing=openTiles.get(tile);
        if(existing==null){
            var close=open(level,tile);
            if(close==null)return;
            existing=new Open(new HashMap<>(),close);
            openTiles.put(tile,existing);
        }
        existing.workers.put(worker,lease);
    }

    private static Runnable open(ServerLevel level,BlockEntity tile){
        ContainerOpenersCounter counter=null;
        if(tile instanceof DiscardChestLidMixin chest)counter=chest.kraftcity$openers();
        else if(tile instanceof DiscardBarrelLidMixin barrel)counter=barrel.kraftcity$openers();
        else if(tile instanceof DiscardEnderLidMixin ender)counter=ender.kraftcity$openers();
        if((Object)counter instanceof WorkerOpener opener){
            var pos=tile.getBlockPos();
            boolean barrel=tile.getBlockState().getBlock() instanceof BarrelBlock;
            if(barrel){
                KraftBlockMetadata.get(tile).putBoolean(BARREL_OPEN,true);
                tile.setChanged();
            }
            opener.kraftcity$setWorkerOpen(level,pos,tile.getBlockState(),true);
            return ()->{
                if(!level.hasChunkAt(pos)||level.getBlockEntity(pos)!=tile||tile.isRemoved())return;
                opener.kraftcity$setWorkerOpen(level,pos,tile.getBlockState(),false);
                if(barrel){
                    KraftBlockMetadata.get(tile).remove(BARREL_OPEN);
                    tile.setChanged();
                }
            };
        }
        var id=ForgeRegistries.BLOCKS.getKey(tile.getBlockState().getBlock());
        return id!=null&&id.getNamespace().equals("bausarcanos")?ArcaneDiscard.open(tile):null;
    }

    private static boolean expired(ServerLevel level,BlockPos pos,UUID id,Lease lease){
        if(level.getGameTime()>=lease.until||!(level.getEntity(id) instanceof Villager worker)||!worker.isAlive()
            ||worker.isSleeping()||Employment.fleeing(worker)||ResidentWaterEscape.active(worker)
            ||ResidentialMeals.eating(worker)||worker.getLastHurtByMobTimestamp()!=lease.hurtAt
            ||worker.distanceToSqr(Vec3.atCenterOf(pos))>16)return true;
        var current=EmploymentData.get(level).assigned(id);
        return lease.station!=null&&(current==null||!lease.station.equals(current.id));
    }

    @SubscribeEvent
    public static void tick(TickEvent.LevelTickEvent.Post event){
        if(!(event.level() instanceof ServerLevel level))return;
        resetLoadedBarrels(level);
        var openTiles=OPEN.get(level);
        if(openTiles==null)return;
        var closed=new ArrayList<Runnable>();
        openTiles.entrySet().removeIf(entry->{
            var tile=entry.getKey();
            var access=entry.getValue();
            if(!tile.isRemoved()){
                access.workers.entrySet().removeIf(user->expired(level,tile.getBlockPos(),user.getKey(),user.getValue()));
                if(!access.workers.isEmpty())return false;
            }
            closed.add(access.close);
            return true;
        });
        if(openTiles.isEmpty())OPEN.remove(level);
        closed.forEach(Runnable::run);
    }

    @SubscribeEvent
    public static void loadChunk(ChunkEvent.Load event){
        if(!(event.getLevel() instanceof ServerLevel level)||!(event.getChunk() instanceof LevelChunk chunk))return;
        for(var tile:chunk.getBlockEntities().values()){
            if(KraftBlockMetadata.get(tile).getBooleanOr(BARREL_OPEN, false))
                BARRELS_TO_RESET.computeIfAbsent(level,ignored->new HashSet<>()).add(tile.getBlockPos().immutable());
        }
    }

    private static void resetLoadedBarrels(ServerLevel level){
        var positions=BARRELS_TO_RESET.remove(level);
        if(positions==null)return;
        // Chunk-load callbacks run before the chunk can be queried from the server.
        for(var pos:positions){
            var chunk=level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
            if(chunk==null)continue;
            var tile=chunk.getBlockEntity(pos);
            if(!(tile instanceof DiscardBarrelLidMixin barrel)||!KraftBlockMetadata.get(tile).getBooleanOr(BARREL_OPEN, false)
                    ||OPEN.getOrDefault(level,Map.of()).containsKey(tile))continue;
            var state=tile.getBlockState();
            if(state.getBlock() instanceof BarrelBlock&&state.getValue(BarrelBlock.OPEN)&&barrel.kraftcity$openers().getOpenerCount()==0)
                level.setBlock(pos,state.setValue(BarrelBlock.OPEN,false),Block.UPDATE_CLIENTS);
            KraftBlockMetadata.get(tile).remove(BARREL_OPEN);
            tile.setChanged();
        }
    }

    @SubscribeEvent
    public static void unload(net.minecraftforge.event.level.LevelEvent.Unload event){
        OPEN.remove(event.getLevel());
        BARRELS_TO_RESET.remove(event.getLevel());
    }

    private DiscardLids(){}
}
