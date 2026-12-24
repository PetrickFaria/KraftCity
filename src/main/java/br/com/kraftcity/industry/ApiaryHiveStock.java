package br.com.kraftcity.industry;

import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;

final class ApiaryHiveStock {
    static final int COMB_RESERVE=6;
    private static final int PLANK_COST=3;
    private static final Map<Villager,Long> NEXT_SCAN=new WeakHashMap<>();
    private record HiveApproach(UUID station,Path path){}
    private static final Map<Villager,HiveApproach> HIVE_APPROACHES=new WeakHashMap<>();

    private static final java.util.Set<Villager> WOOD_ROUTES =
            java.util.Collections.newSetFromMap(new WeakHashMap<>());

    static boolean fetchingWood(Villager worker){return WOOD_ROUTES.contains(worker);}

    private ApiaryHiveStock(){}

    static boolean isHive(ItemStack item){
        return item.getItem() instanceof BlockItem block && block.getBlock() instanceof BeehiveBlock;
    }

    private static int vacantSlot(EmploymentData.Station station){
        for(int slot=0;slot<EmploymentData.COMMON;slot++){
            if(station.getItem(slot).isEmpty())return slot;
        }
        return -1;
    }

    static boolean hasVacancy(EmploymentData.Station station){return vacantSlot(station)>=0;}

    static boolean craft(EmploymentData.Station station){
        if(IndustrialWork.find(station,ApiaryHiveStock::isHive,0,EmploymentData.COMMON)>=0)return false;
        var plan=new SimpleContainer(EmploymentData.COMMON);
        int combs=COMB_RESERVE,planks=PLANK_COST;
        for(int slot=0;slot<EmploymentData.COMMON;slot++){
            var stack=station.getItem(slot).copy();
            if(stack.is(Items.HONEYCOMB)){
                int used=Math.min(combs,stack.getCount());
                combs-=used;
                stack.shrink(used);
            }else if(stack.is(ItemTags.PLANKS)){
                int used=Math.min(planks,stack.getCount());
                planks-=used;
                stack.shrink(used);
            }
            EmploymentData.restoreStack(plan,slot,stack);
        }
        if(combs>0||planks>0||!plan.addItem(new ItemStack(Items.BEEHIVE)).isEmpty())return false;
        for(int slot=0;slot<EmploymentData.COMMON;slot++){
            if(!ItemStack.matches(station.getItem(slot),plan.getItem(slot)))EmploymentData.restoreStack(station,slot,plan.getItem(slot));
        }
        station.setChanged();
        return true;
    }

    static boolean work(ServerLevel level,EmploymentData.Station station,Villager worker,AABB area,List<BlockPos> active){
        long now=level.getGameTime();
        if(worker.isNoAi())return false;
        var navigation=worker.getNavigation();
        var approach=HIVE_APPROACHES.get(worker);
        boolean ownsApproach=approach!=null&&approach.station().equals(station.id)&&approach.path()==navigation.getPath();
        if(worker.getTags().contains("KraftDiagnosticApiary")&&now%10==0)System.out.println("APIARY_SCAN t="+now+" pos="+worker.position()
            +" next="+NEXT_SCAN.getOrDefault(worker,0L)+" active="+active.size()
            +" own="+ownsApproach+" path="+navigation.getTargetPos()+" done="+navigation.isDone());
        if(!fetchingWood(worker)&&now<NEXT_SCAN.getOrDefault(worker,0L)){
            if(!ownsApproach){
                HIVE_APPROACHES.remove(worker);
                return false;
            }
            // Try the hive on arrival, before idle movement can send the worker elsewhere.
            if(!navigation.isDone())return true;
        }
        HIVE_APPROACHES.remove(worker);
        NEXT_SCAN.put(worker,now+20);
        WOOD_ROUTES.remove(worker);
        var min=BlockPos.containing(area.minX,area.minY,area.minZ);
        var max=BlockPos.containing(area.maxX-1,area.maxY-1,area.maxZ-1);
        int limit=ApiaryWork.hiveCapacity(level,station);
        if(active.size()>=limit){
            int vacant=vacantSlot(station);
            if(vacant<0)return false;
            for(var cell:BlockPos.betweenClosed(min,max)){
                var pos=cell.immutable();
                if(active.contains(pos)||!level.hasChunkAt(pos)||!belongsHere(level,station,pos)
                        ||!(level.getBlockEntity(pos) instanceof BeehiveBlockEntity hive))continue;
                if(ApiaryWork.allHome(level,station,hive)&&collect(level,station,worker,pos,hive,vacant)){
                    rememberApproach(station,worker);
                    return true;
                }
            }
        }else{
            int slot=IndustrialWork.find(station,ApiaryHiveStock::isHive,0,EmploymentData.COMMON);
            if(slot<0){
                long combs=0,planks=0;
                for(int i=0;i<EmploymentData.COMMON;i++){
                    var stack=station.getItem(i);
                    if(stack.is(Items.HONEYCOMB))combs+=stack.getCount();
                    if(stack.is(ItemTags.PLANKS))planks+=stack.getCount();
                }
                if(combs<COMB_RESERVE)return false;
                if(planks>=PLANK_COST)return craft(station);
                int log=IndustrialWork.find(station,stack->!boards(level,stack).isEmpty(),0,EmploymentData.COMMON);
                if(log<0){
                    boolean working=br.com.kraftcity.commerce.SpecialtyWork.supplyFromProfession(
                        level,station,worker,Profession.LUMBERJACK,stack->!boards(level,stack).isEmpty(),1);
                    if(working)WOOD_ROUTES.add(worker);
                    return working;
                }
                if(!area.expandTowards(0,-1,0).contains(worker.position())){
                    FarmerLogistics.stayInField(level,station,worker,area);
                    return true;
                }
                return IndustrialWork.exchange(station,log,1,List.of(boards(level,station.getItem(log))),true);
            }
            var sites=new java.util.ArrayList<BlockPos>();
            for(var cell:BlockPos.betweenClosed(min,max)){
                var pos=cell.immutable();
                if(level.hasChunkAt(pos)&&level.isEmptyBlock(pos)&&isolated(level,pos.below())
                        &&belongsHere(level,station,pos)&&facing(level,station,pos,area)!=null
                        &&level.getEntities(worker,new AABB(pos)).isEmpty())sites.add(pos);
            }
            if(worker.getTags().contains("KraftDiagnosticApiary")){
                var fence=station.pos.south(2).above();
                System.out.println("APIARY_SITES t="+now+" pos="+worker.position()+" sites="+sites
                    +" fenceState="+level.getBlockState(fence)+" targetState="+level.getBlockState(fence.above())
                    +" entities="+level.getEntities(worker,new AABB(fence.above()))
                    +" facing="+facing(level,station,fence.above(),area));
            }
            sites.sort(Comparator.comparingDouble(pos->worker.distanceToSqr(Vec3.atCenterOf(pos))));
            for(var pos:sites)if(place(level,station,worker,pos,slot,area)){
                rememberApproach(station,worker);
                return true;
            }
        }
        NEXT_SCAN.put(worker,now+80);
        return false;
    }

    private static void rememberApproach(EmploymentData.Station station,Villager worker){
        var navigation=worker.getNavigation();
        if(!navigation.isDone())HIVE_APPROACHES.put(worker,new HiveApproach(station.id,navigation.getPath()));
    }

    private static ItemStack boards(ServerLevel level,ItemStack stack){
        if(!stack.is(ItemTags.LOGS))return ItemStack.EMPTY;
        var output=ButcherFence.craft(level,stack);
        return output.is(ItemTags.PLANKS)&&output.getCount()==4?output:ItemStack.EMPTY;
    }

    private static boolean collect(ServerLevel level,EmploymentData.Station station,Villager worker,
                                   BlockPos pos,BeehiveBlockEntity hive,int slot){
        if(!ApiaryWork.visible(level,worker,Vec3.atCenterOf(pos),pos))
            return ApiaryWork.approachHive(level,station,worker,pos);
        if(!IndustrialWork.allowed(level,station,worker,pos,null,"apiary_hive_pickup")
                ||!br.com.kraftcity.compat.BlockInteraction.canBreak(level,pos,level.getBlockState(pos),IndustrialWork.actor(level,station,worker))
                ||level.getBlockEntity(pos)!=hive||!ApiaryWork.allHome(level,station,hive)||!station.getItem(slot).isEmpty())return false;
        var state=hive.getBlockState();
        var item=new ItemStack(state.getBlock());
        item.applyComponents(hive.collectComponents());
        item.set(net.minecraft.core.component.DataComponents.BLOCK_STATE,
                net.minecraft.world.item.component.BlockItemStateProperties.EMPTY.with(BeehiveBlock.HONEY_LEVEL, state));
        if(!level.setBlock(pos,Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL))return false;
        station.setItem(slot,item);
        station.setChanged();
        worker.getNavigation().stop();
        worker.swing(InteractionHand.MAIN_HAND);
        return true;
    }

    private static boolean place(ServerLevel level,EmploymentData.Station station,Villager worker,BlockPos pos,int slot,AABB area){
        var support=pos.below();
        var hit=new BlockHitResult(Vec3.atBottomCenterOf(pos),Direction.UP,support,false);
        if(!ApiaryWork.visible(level,worker,hit.getLocation(),support)){
            boolean routed=ApiaryWork.approachHiveInteraction(level,station,worker,pos,hit.getLocation(),support);
            if(worker.getTags().contains("KraftDiagnosticApiary"))System.out.println("APIARY_APPROACH t="+level.getGameTime()+" eye="+worker.getEyePosition()
                +" destination="+hit.getLocation()+" route="+routed+" path="+worker.getNavigation().getTargetPos());
            return routed;
        }
        var direction=facing(level,station,pos,area);
        var item=station.getItem(slot);
        if(direction==null||!isHive(item)||!IndustrialWork.allowed(level,station,worker,pos,null,"apiary_hive_place")
                ||!isolated(level,support)||!level.isEmptyBlock(pos)||!level.getEntities(worker,AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(pos))).isEmpty()
                ||station.getItem(slot)!=item)return false;
        var actor=IndustrialWork.actor(level,station,worker);
        var placed=item.copy();
        placed.setCount(1);
        placed.update(net.minecraft.core.component.DataComponents.BLOCK_STATE,
                net.minecraft.world.item.component.BlockItemStateProperties.EMPTY,
                properties -> properties.with(HorizontalDirectionalBlock.FACING,direction));
        actor.setItemInHand(InteractionHand.MAIN_HAND,placed);
        var backup=item.copy();
        station.removeItem(slot,1);
        boolean success=false;
        try{
            success=placed.useOn(new UseOnContext(actor,InteractionHand.MAIN_HAND,hit)).consumesAction();
        }finally{
            actor.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
            if(!success)station.setItem(slot,backup);
        }
        if(worker.getTags().contains("KraftDiagnosticApiary"))System.out.println("APIARY_PLACE t="+level.getGameTime()+" actor="+actor.position()
            +" target="+pos+" success="+success);
        if(!success)return false;
        station.setChanged();
        worker.getNavigation().stop();
        worker.swing(InteractionHand.MAIN_HAND);
        return true;
    }

    static boolean belongsHere(ServerLevel level,EmploymentData.Station station,BlockPos pos){
        if(ApiaryWork.claimed(level,station,pos))return false;
        for(var other:EmploymentData.get(level).stations()){
            if(other==station||!other.active||other.worker==null||other.profession!=Profession.BEEKEEPER
                    ||!station.dimension.equals(other.dimension))continue;
            if(IndustrialWork.area(level,other).contains(Vec3.atCenterOf(pos))){
                double ours=station.pos.distSqr(pos),theirs=other.pos.distSqr(pos);
                if(theirs<ours||theirs==ours&&other.id.compareTo(station.id)<0)return false;
            }
        }
        return true;
    }

    private static boolean isolated(ServerLevel level,BlockPos pos){
        var fence=level.getBlockState(pos);
        return fence.getBlock() instanceof FenceBlock&&!fence.getValue(FenceBlock.NORTH)
            &&!fence.getValue(FenceBlock.SOUTH)&&!fence.getValue(FenceBlock.EAST)&&!fence.getValue(FenceBlock.WEST);
    }

    private static Direction facing(ServerLevel level,EmploymentData.Station station,BlockPos pos,AABB area){
        var post=level.getBlockState(station.pos);
        if(!post.hasProperty(br.com.kraftcity.employment.WorkBlock.FACING))return null;
        var direction=post.getValue(br.com.kraftcity.employment.WorkBlock.FACING);
        var exit=pos.relative(direction);
        return area.contains(Vec3.atCenterOf(exit))&&level.hasChunkAt(exit)
                &&level.getBlockState(exit).getCollisionShape(level,exit).isEmpty()
                &&level.getFluidState(exit).isEmpty()?direction:null;
    }
}
