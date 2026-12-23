package br.com.kraftcity.logistics;

import br.com.kraftcity.compat.BlockInteraction;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.WorkBlock;
import br.com.kraftcity.industry.IndustrialWork;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.phys.AABB;

/** Only loaded block entities; deterministic closest-first ordering. No chunk requests. */
public final class DiscardChests {
    public record Access(BlockPos pos,Container inventory){}
    private record Cached(long at,BlockPos post,AABB area,List<BlockPos> positions){}
    private static final Map<ServerLevel,Map<UUID,Cached>> CACHE=new WeakHashMap<>();
    private static final Map<ServerLevel,Map<UUID,Cached>> MILITARY_CACHE=new WeakHashMap<>();
    public static boolean inRange(AABB area,BlockPos p){
        double x=p.getX()+.5,y=p.getY()+.5,z=p.getZ()+.5;
        double dx=Math.max(0,Math.max(area.minX+.5-x,x-(area.maxX-.5)));
        double dy=Math.max(0,Math.max(area.minY+.5-y,y-(area.maxY-.5)));
        double dz=Math.max(0,Math.max(area.minZ+.5-z,z-(area.maxZ-.5)));
        return dx*dx+dy*dy+dz*dz<=25.000001;
    }
    public static Container at(ServerLevel l,BlockPos p){
        if(!l.hasChunkAt(p))return null;var be=l.getBlockEntity(p);
        // Currency chests retain their specialized residential semantics.
        if(be instanceof br.com.residenciasaldeoes.block.EmeraldChestBlockEntity)return null;
        var block=l.getBlockState(p).getBlock();
        if(be instanceof ChestBlockEntity&&(block==Blocks.CHEST||block==Blocks.TRAPPED_CHEST)&&block instanceof ChestBlock b){
            var state=l.getBlockState(p);
            if(!state.hasProperty(ChestBlock.TYPE)||!state.hasProperty(ChestBlock.FACING))return null;
            if(state.getValue(ChestBlock.TYPE)!=net.minecraft.world.level.block.state.properties.ChestType.SINGLE&&!l.hasChunkAt(p.relative(ChestBlock.getConnectedDirection(state))))return null;
            var chest=ChestBlock.getContainer(b,state,l,p,false);
            return chest;
        }
        return block==Blocks.BARREL&&be instanceof BarrelBlockEntity barrel?barrel:null;
    }
    public static List<Access> around(ServerLevel l,EmploymentData.Station s,AABB area){
        var map=CACHE.computeIfAbsent(l,k->new HashMap<>());var cache=map.get(s.id);long now=l.getGameTime();
        if(cache==null||!cache.post.equals(s.pos)||!cache.area.equals(area)||now<cache.at||now-cache.at>=20){
            var positions=loadedPositions(l,s,area,p->at(l,p)!=null);
            cache=new Cached(now,s.pos,area,List.copyOf(positions));map.put(s.id,cache);
        }
        var result=new ArrayList<Access>();Set<Long> seen=new HashSet<>();
        for(var p:cache.positions){Container c=at(l,p);if(c!=null&&inRange(area,p)&&seen.add(identity(l,p)))result.add(new Access(p,c));}
        return List.copyOf(result);
    }
    private static List<BlockPos> loadedPositions(ServerLevel level,EmploymentData.Station station,AABB area,
                                                   java.util.function.Predicate<BlockPos> accepts){
        var positions=discover(level,area,accepts);
        positions.sort(Comparator.<BlockPos>comparingDouble(p->p.distSqr(station.pos))
            .thenComparingInt(BlockPos::getX).thenComparingInt(BlockPos::getY).thenComparingInt(BlockPos::getZ));
        return positions;
    }

    private static List<BlockPos> discover(ServerLevel level,AABB area,java.util.function.Predicate<BlockPos> accepts){
        var positions=new ArrayList<BlockPos>();
        var search=area.inflate(5);
        for(int x=((int)Math.floor(search.minX))>>4;x<=((int)Math.floor(search.maxX))>>4;x++){
            for(int z=((int)Math.floor(search.minZ))>>4;z<=((int)Math.floor(search.maxZ))>>4;z++){
                var chunk=level.getChunkSource().getChunkNow(x,z);
                if(chunk==null)continue;
                for(var pos:chunk.getBlockEntitiesPos()){
                    if(inRange(area,pos)&&accepts.test(pos))positions.add(pos.immutable());
                }
            }
        }
        return positions;
    }

    /** The existing discovery cache above is also used by jobs withdrawing supplies. */
    public static List<BlockPos> destinations(ServerLevel level,EmploymentData.Station station,AABB area){
        var facing=Direction.NORTH;
        if(level.hasChunkAt(station.pos)){
            var state=level.getBlockState(station.pos);
            if(state.hasProperty(WorkBlock.FACING))facing=state.getValue(WorkBlock.FACING);
        }
        var left=facing.getCounterClockWise();
        var positions=discover(level,area,pos->exposed(level,pos)&&!ArcaneDiscard.isEnder(level.getBlockEntity(pos))&&(at(level,pos)!=null||capability(level,pos)!=null));
        positions.sort(Comparator.<BlockPos>comparingDouble(p->borderDistance(area,p))
            .thenComparingInt(p->-(p.getX()-station.pos.getX())*left.getStepX()-(p.getZ()-station.pos.getZ())*left.getStepZ())
            .thenComparingInt(BlockPos::getX).thenComparingInt(BlockPos::getY).thenComparingInt(BlockPos::getZ));
        var seen=new HashSet<Long>();
        return positions.stream().filter(pos->seen.add(identity(level,pos))).toList();
    }

    public static List<BlockPos> automaticMilitaryDestinations(ServerLevel level,EmploymentData.Station station){
        var area=AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(station.pos)).inflate(5);
        var cache=MILITARY_CACHE.computeIfAbsent(level,key->new HashMap<>());
        long now=level.getGameTime();
        var saved=cache.get(station.id);
        if(saved!=null&&saved.post.equals(station.pos)&&now>=saved.at&&now-saved.at<20)return saved.positions;
        var positions=loadedPositions(level,station,area,pos->{
            if(!DiscardBinding.inRange(level,station,pos))return false;
            return isAutomaticMilitaryContainer(level,pos);
        });
        var seen=new HashSet<Long>();
        var distinct=positions.stream().filter(pos->seen.add(identity(level,pos))).toList();
        cache.put(station.id,new Cached(now,station.pos,area,distinct));
        return distinct;
    }

    public static boolean isAutomaticMilitaryContainer(ServerLevel level,BlockPos pos){
        if(!level.hasChunkAt(pos))return false;
        var tile=level.getBlockEntity(pos);
        return tile!=null&&!(tile instanceof EnderChestBlockEntity)&&!(tile instanceof WorkerDiscardAccess)
            &&!ArcaneDiscard.isEnder(tile)&&exposed(level,pos)&&(at(level,pos)!=null||capability(level,pos)!=null);
    }

    private static boolean exposed(ServerLevel level,BlockPos pos){
        for(var direction:Direction.values()){
            var neighbor=pos.relative(direction);
            if(level.hasChunkAt(neighbor)&&!level.getBlockState(neighbor).isFaceSturdy(level,neighbor,direction.getOpposite()))return true;
        }
        return false;
    }

    private static double borderDistance(AABB area,BlockPos pos){
        double x=pos.getX()+.5,z=pos.getZ()+.5;
        double dx=Math.max(area.minX-x,x-area.maxX),dz=Math.max(area.minZ-z,z-area.maxZ);
        if(dx<=0&&dz<=0)return -Math.max(dx,dz);
        return Math.hypot(Math.max(0,dx),Math.max(0,dz));
    }

    public static boolean privateInventory(BlockEntity tile){
        return tile instanceof EnderChestBlockEntity||ArcaneDiscard.isEnder(tile);
    }

    public static BlockEntity capability(ServerLevel level,BlockPos pos){
        if(!level.hasChunkAt(pos))return null;
        var be=level.getBlockEntity(pos);
        var state=level.getBlockState(pos);
        if(be==null||state.is(Blocks.CHEST)||state.is(Blocks.TRAPPED_CHEST)||state.is(Blocks.BARREL)
            ||be instanceof br.com.residenciasaldeoes.block.EmeraldChestBlockEntity)return null;
        if(state.is(Blocks.ENDER_CHEST)){
            return be instanceof EnderChestBlockEntity chest&&EnderDiscard.inventory(chest)!=null?be:null;
        }
        if(ArcaneDiscard.isEnder(be)||be instanceof WorkerDiscardAccess)return be;
        for(var side:Direction.values())if(itemCapability(be,side)!=null)return be;
        return itemCapability(be,null)!=null?be:null;
    }

    public static IItemHandler accessibleHandler(BlockEntity be,Villager worker){
        return handler(be,worker,interactionSide(be.getBlockPos(),worker));
    }

    public static IItemHandler handler(BlockEntity be,Villager worker,Direction side){
        if(be instanceof EnderChestBlockEntity chest&&be.getBlockState().is(Blocks.ENDER_CHEST)){
            var station=worker.level() instanceof ServerLevel level?EmploymentData.get(level).assigned(worker.getUUID()):null;
            return station!=null&&(station.profession==br.com.kraftcity.employment.Profession.FARMER
                ||station.profession==br.com.kraftcity.employment.Profession.BEEKEEPER
                ||station.profession==br.com.kraftcity.employment.Profession.COLLECTOR
                ||station.profession==br.com.kraftcity.employment.Profession.LUMBERJACK
                ||station.profession==br.com.kraftcity.employment.Profession.SOLDIER)
                &&DiscardBinding.permitsEnder((ServerLevel)worker.level(),station,chest)?EnderDiscard.inventory(chest):null;
        }
        if(ArcaneDiscard.isEnder(be)){
            if(!(worker.level() instanceof ServerLevel level))return null;
            var station=EmploymentData.get(level).assigned(worker.getUUID());
            return station==null?null:ArcaneDiscard.inventory(level,be,station);
        }
        if(be instanceof WorkerDiscardAccess linked)return linked.discardInventory(worker,side);
        return sidedInventory(be, side);
    }

    /** Preserve sided access rules when looking up a native NeoForge inventory. */
    public static IItemHandler sidedInventory(BlockEntity tile, Direction side) {
        var exposed = itemCapability(tile, side);
        if (exposed != null) return IItemHandler.of(exposed);
        for (var other : Direction.values()) {
            if (itemCapability(tile, other) != null) return null;
        }
        var unsided = itemCapability(tile, null);
        return unsided == null ? null : IItemHandler.of(unsided);
    }

    private static net.neoforged.neoforge.transfer.ResourceHandler<net.neoforged.neoforge.transfer.item.ItemResource>
    itemCapability(BlockEntity tile, Direction side) {
        return tile.getLevel() == null ? null
                : Capabilities.Item.BLOCK.getCapability(tile.getLevel(), tile.getBlockPos(), tile.getBlockState(), tile, side);
    }

    public static net.minecraft.world.SimpleContainer builderArcaneInventory(ServerLevel level, BlockEntity tile,
            EmploymentData.Station source, java.util.UUID projectOwner) {
        return ArcaneDiscard.builderInventory(level, tile, source, projectOwner);
    }

    public static IItemHandler supplyHandler(ServerLevel level, BlockEntity be, Villager worker,
                                            EmploymentData.Station source, Direction side) {
        if (!DiscardBinding.targets(level, source, be.getBlockPos())) return null;
        if (ArcaneDiscard.isEnder(be) || be instanceof EnderChestBlockEntity)
            return source.profession == br.com.kraftcity.employment.Profession.FARMER
                ? privateSupplyInventory(level, be, source) : null;
        return handler(be, worker, side);
    }

    public static IItemHandler collectionHandler(ServerLevel level,EmploymentData.Station station,Villager worker,
                                                 BlockPos pos,Direction side){
        if(!level.hasChunkAt(pos)||!pos.equals(DiscardBinding.sourcePosition(level,station)))return null;
        var container=at(level,pos);
        if(container!=null)return new net.neoforged.neoforge.items.wrapper.InvWrapper(container);
        var tile=capability(level,pos);
        if(ArcaneDiscard.isEnder(tile))return ArcaneDiscard.collectInventory(level,tile,station);
        if(tile instanceof EnderChestBlockEntity chest)return EnderDiscard.inventory(chest,true);
        return tile==null?null:handler(tile,worker,side);
    }

    public static boolean sameFreightInventory(ServerLevel level,EmploymentData.Station station,BlockPos from,BlockPos to){
        if(identity(level,from)==identity(level,to))return true;
        var source=level.getBlockEntity(from);
        var destination=level.getBlockEntity(to);
        if(source instanceof EnderChestBlockEntity a&&destination instanceof EnderChestBlockEntity b)
            return EnderDiscard.sameOwner(a,b);
        return ArcaneDiscard.isEnder(source)&&ArcaneDiscard.isEnder(destination)&&ArcaneDiscard.sameChannel(station);
    }

    private static IItemHandler privateSupplyInventory(ServerLevel level, BlockEntity tile, EmploymentData.Station source) {
        if (ArcaneDiscard.isEnder(tile)) return ArcaneDiscard.supplyInventory(level, tile, source);
        if (tile instanceof EnderChestBlockEntity chest && tile.getBlockState().is(Blocks.ENDER_CHEST)
                && DiscardBinding.permitsEnder(level, source, chest)) return EnderDiscard.inventory(chest);
        return null;
    }

    public static Direction interactionSide(BlockPos pos,Villager worker){
        var delta=worker.position().add(0,.75,0).subtract(Vec3.atCenterOf(pos));
        return Direction.getApproximateNearest(delta.x,delta.y,delta.z);
    }

    public static boolean accepts(IItemHandler handler,Container stock,int[] offers){
        for(int i=0;i<offers.length;i++){
            if(offers[i]<=0)continue;
            var stack=stock.getItem(i).copy();
            stack.setCount(offers[i]);
            if(ItemHandlerHelper.insertItemStacked(handler,stack,true).getCount()<offers[i])return true;
        }
        return false;
    }

    public static boolean hasOffers(int[] offers){
        for(var amount:offers)if(amount>0)return true;
        return false;
    }

    public static int[] offers(EmploymentData.Station station,java.util.function.Predicate<ItemStack> filter){
        int[] amounts=new int[EmploymentData.COMMON];
        for(int i=0;i<amounts.length;i++){
            var stack=station.getItem(i);
            if(!stack.isEmpty()&&filter.test(stack))amounts[i]=stack.getCount();
        }
        return amounts;
    }

    public static boolean accepts(ServerLevel level,EmploymentData.Station station,Villager worker,BlockPos pos,int[] offers){
        return accepts(level,station,worker,pos,station,offers);
    }

    public static boolean accepts(ServerLevel level,EmploymentData.Station station,Villager worker,BlockPos pos,
            Container stock,int[] offers){
        if(!canOpen(level,pos,IndustrialWork.actor(level,station,worker)))return false;
        var container=at(level,pos);
        var be=container==null?capability(level,pos):null;
        if(container==null&&be==null)return false;
        if(be!=null){
            for(var side:Direction.values()){
                var handler=handler(be,worker,side);
                if(handler!=null&&accepts(handler,stock,offers))return true;
            }
            return false;
        }
        for(int i=0;i<offers.length;i++){
            if(offers[i]==0)continue;
            var stack=stock.getItem(i).copy();
            stack.setCount(offers[i]);
            for(int slot=0;slot<container.getContainerSize();slot++){
                var stored=container.getItem(slot);
                int limit=Math.min(container.getMaxStackSize(),stack.getMaxStackSize());
                if(container.canPlaceItem(slot,stack)&&(stored.isEmpty()
                    ||ItemStack.isSameItemSameComponents(stored,stack)&&stored.getCount()<limit))return true;
            }
        }
        return false;
    }

    private static final Set<UUID> TRANSFERRING=new HashSet<>();

    public static void deposit(ServerLevel level,EmploymentData.Station station,Villager worker,BlockPos pos,int[] offers,String action){
        deposit(level,station,worker,pos,station,offers,action);
    }

    public static void deposit(ServerLevel level,EmploymentData.Station station,Villager worker,BlockPos pos,
            Container stock,int[] offers,String action){
        if(!TRANSFERRING.add(station.id))return;
        try{
            transfer(level,station,worker,pos,stock,offers,action);
        }finally{
            TRANSFERRING.remove(station.id);
        }
    }

    private static void transfer(ServerLevel level,EmploymentData.Station station,Villager worker,BlockPos pos,Container stock,int[] offers,String action){
        if(!DiscardLids.accessible(level,worker,pos)||!exposed(level,pos)||!IndustrialWork.allowed(level,station,worker,pos,null,action))return;
        var actor=IndustrialWork.actor(level,station,worker);
        if(!level.mayInteract(actor,pos))return;
        var hit=new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(pos),interactionSide(pos,worker),pos,false);
        boolean canInteract = BlockInteraction.canUseBlock(actor,net.minecraft.world.InteractionHand.MAIN_HAND,pos,hit);
        if(!canInteract
            ||!DiscardLids.accessible(level,worker,pos)||!station.hasWorker(worker.getUUID())||!Employment.valid(level,worker.getUUID())
            || !DiscardBinding.permitsDestination(level,station,pos))return;
        var container=at(level,pos);
        var be=container==null?capability(level,pos):null;
        var handler=be==null?null:accessibleHandler(be,worker);
        if(container==null&&handler==null)return;
        boolean activated=false;
        for(int i=0;i<offers.length;i++){
            if(station.profession==br.com.kraftcity.employment.Profession.BAKER&&!stock.getItem(i).is(net.minecraft.world.item.Items.BREAD))continue;
            int count=Math.min(offers[i],stock.getItem(i).getCount());
            if(count==0)continue;
            var stack=stock.getItem(i).copy();
            stack.setCount(count);
            if(handler!=null){
                int accepted=count-ItemHandlerHelper.insertItemStacked(handler,stack.copy(),true).getCount();
                if(accepted<=0)continue;
                count=Math.min(count,accepted);
                stack.setCount(count);
            }
            var rest=container==null?ItemHandlerHelper.insertItemStacked(handler,stack,false):IndustrialWork.transfer(container,stack);
            int moved=count-Math.min(count,rest.getCount());
            if(moved>0){
                if(!activated){
                    DiscardLids.afterApproval(level,level.getBlockEntity(pos),worker);
                    activated=true;
                }
                stock.removeItem(i,moved);
                offers[i]-=moved;
            }
        }
    }

    private static long identity(ServerLevel l,BlockPos p){
        var state=l.getBlockState(p);if(state.getBlock() instanceof ChestBlock&&state.hasProperty(ChestBlock.TYPE)&&state.getValue(ChestBlock.TYPE)!=net.minecraft.world.level.block.state.properties.ChestType.SINGLE){
            var other=p.relative(ChestBlock.getConnectedDirection(state));return Math.min(p.asLong(),other.asLong());
        }return p.asLong();
    }
    public static boolean canOpen(ServerLevel l,BlockPos p,net.minecraft.world.entity.player.Player actor){
        if(!l.hasChunkAt(p))return false;var be=l.getBlockEntity(p);
        if(be instanceof BaseContainerBlockEntity container&&!container.canOpen(actor))return false;
        var state=l.getBlockState(p);if(state.getBlock() instanceof ChestBlock&&state.hasProperty(ChestBlock.TYPE)&&state.getValue(ChestBlock.TYPE)!=net.minecraft.world.level.block.state.properties.ChestType.SINGLE){
            var other=p.relative(ChestBlock.getConnectedDirection(state));if(!l.hasChunkAt(other))return false;
            if(l.getBlockEntity(other) instanceof BaseContainerBlockEntity container&&!container.canOpen(actor))return false;
        }return true;
    }
    public static void invalidate(ServerLevel l){CACHE.remove(l);MILITARY_CACHE.remove(l);}
    private DiscardChests(){}
}
