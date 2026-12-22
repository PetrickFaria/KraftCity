package br.com.kraftcity.industry;

import br.com.kraftcity.employment.EmploymentData;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.phys.Vec3;

/** The station's lighting plan survives individual excavation tasks and retains its dimension and station identity. */
final class MinerLighting {
    static final String PENDING="mining_light_pending";
    private static final String INVALID="mining_light_invalid";
    private static final Map<Villager,Long> RETRY=new WeakHashMap<>();
    private static final Map<Villager,Long> SUPPLY_UNTIL=new WeakHashMap<>();

    private MinerLighting() {}

    static void plan(ServerLevel level,EmploymentData.Station station,BlockPos origin,Direction direction,int size,int depth) {
        boolean vertical=direction.getAxis().isVertical();
        var left=vertical?Direction.WEST:direction.getCounterClockWise();
        var pending=station.industry.getListOrEmpty(PENDING);
        var invalid=station.industry.getListOrEmpty(INVALID);
        for(var side:new Direction[]{left,left.getOpposite()}){
            var pos=origin.relative(direction,depth).relative(side,size/2);
            var state=Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING,side.getOpposite());
            if(vertical){
                // A stair or landing can occupy the corresponding spot in a vertical shaft.
                for(int back=0;back<=2;back++){
                    var alternative=pos.relative(direction.getOpposite(),back);
                    if(MinerWork.withinRange(station,alternative)&&level.hasChunkAt(alternative)
                            &&(illuminated(level,alternative)||level.isEmptyBlock(alternative)&&state.canSurvive(level,alternative))){
                        pos=alternative;
                        break;
                    }
                }
            }
            long key=pos.asLong();
            if(illuminated(level,pos)||pending.stream().anyMatch(tag->((CompoundTag)tag).getLongOr("position", 0L)==key)
                    ||invalid.stream().anyMatch(tag->((net.minecraft.nbt.LongTag)tag).longValue()==key))continue;
            var entry=new CompoundTag();
            entry.putLong("position",key);
            entry.putString("facing",side.getOpposite().getName());
            pending.add(entry);
        }
        if(!pending.isEmpty()){
            station.industry.put(PENDING,pending);
            station.setChanged();
        }
    }

    static boolean service(ServerLevel level,EmploymentData.Station station,Villager worker,int size,boolean mayResupply) {
        var pending=station.industry.getListOrEmpty(PENDING);
        long now=level.getGameTime();
        if(pending.isEmpty()||now<RETRY.getOrDefault(worker,0L))return false;
        var stock=oneTorch(level,station);
        if(stock!=null)SUPPLY_UNTIL.remove(worker);
        for(int index=0;index<pending.size();){
            var entry=pending.getCompoundOrEmpty(index);
            var pos=BlockPos.of(entry.getLongOr("position", 0L));
            var facing=Direction.byName(entry.getStringOr("facing", ""));
            if(facing==null||!facing.getAxis().isHorizontal()||!level.getWorldBorder().isWithinBounds(pos)){
                remove(station,pending,index,pos,false);
                continue;
            }
            if(!level.hasChunkAt(pos)||!level.hasChunkAt(pos.relative(facing.getOpposite()))){index++;continue;}
            var state=Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING,facing);
            if(illuminated(level,pos)){
                remove(station,pending,index,pos,true);
                continue;
            }
            if(!level.isEmptyBlock(pos)||!state.canSurvive(level,pos)){
                remove(station,pending,index,pos,false);
                continue;
            }
            if(stock==null)break;
            int travel=MinerWork.approach(level,worker,pos,size);
            if(travel==0)return true;
            if(travel<0){index++;continue;}
            boolean placed=IndustrialWork.placeAllowed(level,station,worker,pos,state,"miner_torch")
                    &&level.isEmptyBlock(pos)&&state.canSurvive(level,pos)&&level.setBlock(pos,state,Block.UPDATE_ALL);
            remove(station,pending,index,pos,placed);
            if(placed){
                WorkshopMaterials.commit(station,stock);
                worker.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT);
                return true;
            }
        }
        if(stock==null&&!pending.isEmpty()&&mayResupply){
            long until=SUPPLY_UNTIL.getOrDefault(worker,0L);
            boolean starting=worker.distanceToSqr(Vec3.atCenterOf(station.pos))<=64;
            if((until>now||until==0&&starting)&&resupply(level,station,worker)){
                SUPPLY_UNTIL.putIfAbsent(worker,now+400);
                return true;
            }
        }
        SUPPLY_UNTIL.remove(worker);
        RETRY.put(worker,now+40);
        return false;
    }

    private static boolean illuminated(ServerLevel level,BlockPos pos) {
        return level.hasChunkAt(pos)&&level.getBlockState(pos).getLightEmission(level,pos)>=7;
    }

    private static SimpleContainer oneTorch(ServerLevel level,EmploymentData.Station station) {
        var stock=WorkshopMaterials.snapshot(station);
        if(WorkshopMaterials.consume(stock,stack->stack.is(Items.TORCH),1)==1)return stock;
        if(WorkshopMaterials.consume(stock,MinerLighting::coal,1)==0||!WorkshopMaterials.sticks(level,stock,1)
                ||!WorkshopMaterials.add(stock,new ItemStack(Items.TORCH,3)))return null;
        return stock;
    }

    private static boolean coal(ItemStack stack) {
        return stack.is(Items.COAL)||stack.is(Items.CHARCOAL);
    }

    private static boolean resupply(ServerLevel level,EmploymentData.Station station,Villager worker) {
        if(WorkshopMaterials.supply(level,station,worker,stack->stack.is(Items.TORCH),2,"miner_torch_ready"))return true;
        var stock=WorkshopMaterials.snapshot(station);
        if(WorkshopMaterials.consume(stock,MinerLighting::coal,1)==0)
            return WorkshopMaterials.supply(level,station,worker,MinerLighting::coal,1,"miner_torch_coal");
        if(WorkshopMaterials.sticks(level,stock,1))return false;
        return WorkshopMaterials.supply(level,station,worker,stack->stack.is(Items.STICK),1,"miner_torch_stick")
                ||WorkshopMaterials.supplyWood(level,station,worker,"miner_torch_wood");
    }

    private static void remove(EmploymentData.Station station,net.minecraft.nbt.ListTag pending,int index,BlockPos pos,boolean lit) {
        pending.remove(index);
        if(pending.isEmpty())station.industry.remove(PENDING);
        if(!lit){
            var invalid=station.industry.getListOrEmpty(INVALID);
            invalid.add(net.minecraft.nbt.LongTag.valueOf(pos.asLong()));
            station.industry.put(INVALID,invalid);
        }
        station.setChanged();
    }
}
