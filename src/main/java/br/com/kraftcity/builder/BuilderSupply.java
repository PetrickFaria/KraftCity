package br.com.kraftcity.builder;

import br.com.kraftcity.compat.BlockInteraction;
import br.com.kraftcity.commerce.BakerWork;
import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.WorkplaceVisits;
import br.com.kraftcity.industry.FarmerLogistics;
import br.com.kraftcity.industry.IndustrialWork;
import br.com.kraftcity.logistics.DiscardBinding;
import br.com.kraftcity.logistics.DiscardChests;
import br.com.kraftcity.logistics.DiscardLids;
import br.com.kraftcity.logistics.ProfessionalSupply;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.LockCode;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;

final class BuilderSupply {
    private static final Map<Villager,Map<Item,Long>> RETRY=new WeakHashMap<>();
    private static final Map<Villager,Pickup> PICKUPS=new WeakHashMap<>();
    private record Pickup(ProfessionalSupply.Source source,boolean local,boolean fuel){}
    private static final Map<Villager,Long> DISCARD_RETRY=new WeakHashMap<>();
    private static final Map<Villager,DiscardPlan> DISCARD_PLANS=new WeakHashMap<>();
    private record DiscardPlan(BlockPos destination,long expires,int[] offers){}

    private static IItemHandler inventory(ServerLevel level,Villager worker,ProfessionalSupply.Source source,Direction side,java.util.UUID owner){
        var vanilla=DiscardChests.at(level,source.pos());
        if(vanilla!=null)return new InvWrapper(vanilla);
        var tile=DiscardChests.capability(level,source.pos());
        if(tile==null)return null;
        var arcane=DiscardChests.builderArcaneInventory(level,tile,source.station(),owner);
        return arcane!=null?new InvWrapper(arcane):DiscardChests.privateInventory(tile)?null:
            DiscardChests.supplyHandler(level,tile,worker,source.station(),side);
    }

    static Map<Item,Integer> available(ServerLevel level,EmploymentData.Station station,ServerPlayer player,Map<Item,Integer> wanted){
        if(wanted.isEmpty())return Map.of();
        var counts=new HashMap<Item,Integer>();
        var seen=new HashSet<BlockPos>();
        var inventories=Collections.newSetFromMap(new IdentityHashMap<Object,Boolean>());
        var worker=station.worker==null?null:level.getEntity(station.worker) instanceof Villager v?v:null;
        for(var source:ProfessionalSupply.builderSources(level,station,true,source->permitted(level,source,player.getUUID()))){
            var pos=source.pos();
            var tile=level.getBlockEntity(pos);
            if(!visible(level,player,pos,tile))continue;
            if(DiscardChests.privateInventory(tile)){
                var arcane=DiscardChests.builderArcaneInventory(level,tile,source.station(),player.getUUID());
                if(arcane!=null&&inventories.add(arcane))
                    for(int i=0;i<arcane.getContainerSize();i++)count(wanted,counts,arcane.getItem(i));
                continue;
            }
            var state=tile.getBlockState();
            BlockPos key=pos;
            if(state.getBlock() instanceof ChestBlock&&state.getValue(ChestBlock.TYPE)!=ChestType.SINGLE){
                var peer=pos.relative(ChestBlock.getConnectedDirection(state));
                if(!level.hasChunkAt(peer)||!visible(level,player,peer,level.getBlockEntity(peer)))continue;
                if(peer.compareTo(pos)<0)key=peer;
            }
            if(!seen.add(key))continue;
            var container=DiscardChests.at(level,pos);
            if(container!=null){
                for(int i=0;i<container.getContainerSize();i++)count(wanted,counts,container.getItem(i));
            }else if(worker!=null&&DiscardChests.capability(level,pos)!=null){
                var handler=DiscardChests.supplyHandler(level,tile,worker,source.station(),DiscardChests.interactionSide(pos,worker));
                if(handler!=null&&inventories.add(handler)){
                    for(int i=0;i<handler.getSlots();i++){
                        var stack=handler.getStackInSlot(i);
                        if(!stack.isEmpty()&&wanted.containsKey(stack.getItem()))
                            count(wanted,counts,handler.extractItem(i,stack.getCount(),true));
                    }
                }
            }
        }
        return counts;
    }

    private static boolean permitted(ServerLevel level,ProfessionalSupply.Source source,java.util.UUID owner){
        var tile=level.getBlockEntity(source.pos());
        return !DiscardChests.privateInventory(tile)||DiscardChests.builderArcaneInventory(level,tile,source.station(),owner)!=null;
    }

    private static boolean visible(ServerLevel level,ServerPlayer player,BlockPos pos,BlockEntity tile){
        if(tile==null||!level.mayInteract(player,pos))return false;
        if(tile instanceof RandomizableContainerBlockEntity){
            var metadata=tile.saveWithoutMetadata(level.registryAccess());
            var input=net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,
                    level.registryAccess(),metadata);
            if(metadata.contains("LootTable")||metadata.contains("loot_table")||!LockCode.fromTag(input).unlocksWith(ItemStack.EMPTY))return false;
        }
        return BuilderPlanning.mayInspect(level,player,pos,BuilderPlanning.Access.STOCK);
    }

    private static void count(Map<Item,Integer> wanted,Map<Item,Integer> counts,ItemStack stack){
        if(!stack.isEmpty()&&wanted.containsKey(stack.getItem()))counts.merge(stack.getItem(),stack.getCount(),Integer::sum);
    }

    static boolean fetching(Villager worker){
        return PICKUPS.containsKey(worker);
    }

    static void stopFetching(Villager worker){
        if(PICKUPS.remove(worker)!=null)FarmerLogistics.stopRoute(worker);
    }

    static boolean coolingDown(ServerLevel level,Villager worker,Item item){
        return RETRY.getOrDefault(worker,Map.of()).getOrDefault(item,0L)>level.getGameTime();
    }

    static void defer(ServerLevel level,Villager worker,Item item){
        RETRY.computeIfAbsent(worker,ignored->new HashMap<>()).put(item,level.getGameTime()+60);
    }

    static boolean refuel(ServerLevel level,BuilderData data,EmploymentData.Station station,Villager worker,java.util.UUID owner){
        data.refill();
        int wanted=(BuilderData.MAX_CHARGE-data.charge)/BuilderData.CHARGE_PER_EMERALD;
        if(wanted<=0||coolingDown(level,worker,Items.EMERALD))return false;
        if(get(level,data,station,worker,Map.of(Items.EMERALD,wanted),true,owner))return true;
        defer(level,worker,Items.EMERALD);
        return false;
    }

    static boolean get(ServerLevel level,BuilderData data,EmploymentData.Station station,Villager worker,
                       Map<Item,Integer> wanted,java.util.UUID owner){
        return get(level,data,station,worker,wanted,false,owner);
    }

    private static boolean get(ServerLevel level,BuilderData data,EmploymentData.Station station,Villager worker,
                               Map<Item,Integer> wanted,boolean fuel,java.util.UUID owner){
        var remaining=new java.util.LinkedHashMap<Item,Integer>();
        wanted.forEach((item,count)->{
            if(count>0&&accepts(data,new ItemStack(item),fuel))remaining.put(item,count);
        });
        if(remaining.isEmpty())return false;
        var pending=PICKUPS.get(worker);
        if(pending!=null&&pending.fuel!=fuel)return false;
        PICKUPS.remove(worker);
        if(pending!=null&&visit(level,data,station,worker,pending,remaining,owner))return true;
        var seen=new HashSet<BlockPos>();
        if(pending!=null)seen.add(pending.source.pos());
        for(var pickup:sources(level,station,owner,fuel)){
            if(seen.add(pickup.source.pos())&&visit(level,data,station,worker,pickup,remaining,owner))return true;
        }
        if(pending!=null)FarmerLogistics.stopRoute(worker);
        return false;
    }

    private static java.util.List<Pickup> sources(ServerLevel level,EmploymentData.Station station,java.util.UUID owner,boolean fuel){
        var result=new java.util.ArrayList<Pickup>();
        for(var source:ProfessionalSupply.builderSources(level,station,false,source->permitted(level,source,owner)))
            result.add(new Pickup(source,false,fuel));
        for(var nearby:DiscardChests.around(level,station,AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(station.pos)))){
            if(nearby.pos().distSqr(station.pos)<=25)
                result.add(new Pickup(new ProfessionalSupply.Source(station,nearby.pos()),true,fuel));
        }
        return result;
    }

    record SupplierStock(int extractable,boolean blocked){}

    static SupplierStock stockAtSources(ServerLevel level,BuilderData.Job job,Item item,int required){
        var counts=new HashMap<BlockPos,Integer>();
        var arcaneCounts=new IdentityHashMap<Container,Integer>();
        boolean blocked=false;
        int available=0;
        for(var id:job.workers.keySet()){
            if(!(level.getEntity(id) instanceof Villager worker)||!Employment.valid(level,id))continue;
            var station=EmploymentData.get(level).assigned(id);
            var actor=IndustrialWork.actor(level,station,worker);
            for(var pickup:sources(level,station,job.owner,false)){
                var pos=pickup.source.pos();
                if(!valid(level,station,pickup)||!level.mayInteract(actor,pos))continue;
                var tile=level.getBlockEntity(pos);
                if(tile==null)continue;
                if(tile instanceof RandomizableContainerBlockEntity&&tile.saveWithoutMetadata(level.registryAccess()).contains("LootTable"))continue;
                var state=tile.getBlockState();
                var key=pos;
                if(state.getBlock() instanceof ChestBlock&&state.getValue(ChestBlock.TYPE)!=ChestType.SINGLE){
                    var peer=pos.relative(ChestBlock.getConnectedDirection(state));
                    if(peer.compareTo(key)<0)key=peer;
                }
                var arcane=DiscardChests.builderArcaneInventory(level,tile,pickup.source.station(),job.owner);
                int best=0;
                boolean advertised=false;
                for(var side:Direction.values()){
                    var handler=inventory(level,worker,pickup.source,side,job.owner);
                    if(handler==null)continue;
                    int total=0;
                    for(int slot=0;slot<handler.getSlots()&&total<required;slot++){
                        if(!handler.getStackInSlot(slot).is(item))continue;
                        advertised=true;
                        var stack=handler.extractItem(slot,required-total,true);
                        if(stack.is(item))total+=stack.getCount();
                    }
                    best=Math.max(best,total);
                    if(best>=required)break;
                }
                if(advertised&&(!DiscardChests.canOpen(level,pos,actor)||best==0)){
                    blocked=true;
                    continue;
                }
                if(arcane!=null){
                    int previous=arcaneCounts.getOrDefault(arcane,0);
                    arcaneCounts.put(arcane,Math.max(previous,best));
                    available+=Math.max(0,best-previous);
                }else{
                    int previous=counts.getOrDefault(key,0);
                    counts.put(key,Math.max(previous,best));
                    available+=Math.max(0,best-previous);
                }
                if(available>=required)return new SupplierStock(available,blocked);
            }
        }
        return new SupplierStock(available,blocked);
    }

    private static boolean canCollect(IItemHandler handler,BuilderData data,Map<Item,Integer> wanted,boolean fuel){
        if(handler==null)return false;
        for(int slot=0;slot<handler.getSlots();slot++){
            var shown=handler.getStackInSlot(slot);
            if(shown.isEmpty()||!wanted.containsKey(shown.getItem()))continue;
            var sample=handler.extractItem(slot,1,true);
            if(sample.is(shown.getItem())&&accepts(data,sample,fuel))return true;
        }
        return false;
    }

    private static boolean visit(ServerLevel level,BuilderData data,EmploymentData.Station station,Villager worker,
                                 Pickup pickup,Map<Item,Integer> wanted,java.util.UUID owner){
        var source=pickup.source;
        var pos=source.pos();
        if(!valid(level,station,pickup)||!DiscardChests.canOpen(level,pos,IndustrialWork.actor(level,station,worker)))return false;
        Predicate<IItemHandler> accepts=handler->canCollect(handler,data,wanted,pickup.fuel);
        if(java.util.Arrays.stream(Direction.values()).noneMatch(side->accepts.test(inventory(level,worker,source,side,owner))))return false;
        WorkplaceVisits.allowSupplyVisit(worker);
        int travel=FarmerLogistics.withProfessionalPace(worker,()->BakerWork.withLongPathSearch(worker,
            ()->BakerWork.approachTarget(level,worker,pos,
                ()->FarmerLogistics.approachSupply(level,worker,pos,accepts,side->inventory(level,worker,source,side,owner)))));
        if(travel==0){
            PICKUPS.put(worker,pickup);
            return true;
        }
        if(travel<0||!authorize(level,station,worker,pickup))return false;
        var handler=inventory(level,worker,source,DiscardChests.interactionSide(pos,worker),owner);
        if(!accepts.test(handler))return false;
        boolean collected=false;
        for(var request:wanted.entrySet()){
            int remaining=request.getValue();
            for(int slot=0;slot<handler.getSlots()&&remaining>0;slot++){
                if(!handler.getStackInSlot(slot).is(request.getKey()))continue;
                var expected=handler.extractItem(slot,remaining,true).copy();
                if(!expected.is(request.getKey()))continue;
                while(!expected.isEmpty()&&!accepts(data,expected,pickup.fuel))expected.shrink(1);
                if(expected.isEmpty())continue;
                var extracted=handler.extractItem(slot,expected.getCount(),false);
                if(!ItemStack.matches(expected,extracted)||!accepts(data,expected,pickup.fuel)){
                    if(!extracted.isEmpty()){
                        var rest=handler.insertItem(slot,extracted,false);
                        if(!rest.isEmpty())worker.spawnAtLocation((net.minecraft.server.level.ServerLevel)worker.level(),rest);
                    }
                    continue;
                }
                if(pickup.fuel){
                    var reserve=data.stock.getItem(BuilderData.EMERALDS);
                    if(reserve.isEmpty())data.stock.setItem(BuilderData.EMERALDS,extracted);
                    else{reserve.grow(extracted.getCount());data.stock.setChanged();}
                    data.refill();
                }else BuilderWork.insert(data.stock,extracted,true);
                remaining-=expected.getCount();
                collected=true;
            }
        }
        if(collected){
            DiscardLids.afterApproval(level,level.getBlockEntity(pos),worker);
            FarmerLogistics.stopRoute(worker);
        }
        return collected;
    }

    private static boolean accepts(BuilderData data,ItemStack item,boolean fuel){
        if(!fuel)return BuilderWork.insert(data.stock,item,false);
        var reserve=data.stock.getItem(BuilderData.EMERALDS);
        return item.is(Items.EMERALD)&&(reserve.isEmpty()||ItemStack.isSameItemSameComponents(reserve,item))
                &&reserve.getCount()+item.getCount()<=item.getMaxStackSize();
    }

    private static boolean valid(ServerLevel level,EmploymentData.Station station,Pickup pickup){
        var pos=pickup.source.pos();
        return level.hasChunkAt(pos)&&ProfessionalSupply.withinRange(station.pos,pos)
                &&(pickup.local?pos.distSqr(station.pos)<=25&&DiscardChests.at(level,pos)!=null
                    :ProfessionalSupply.valid(level,pickup.source));
    }

    private static boolean authorize(ServerLevel level,EmploymentData.Station station,Villager worker,Pickup pickup){
        var pos=pickup.source.pos();
        var actor=IndustrialWork.actor(level,station,worker);
        if(!DiscardLids.accessible(level,worker,pos)||!level.mayInteract(actor,pos)
                ||!IndustrialWork.allowed(level,station,worker,pos,null,"builder_supply"))return false;
        boolean canInteract = BlockInteraction.canUseBlock(actor,InteractionHand.MAIN_HAND,pos,
                new BlockHitResult(Vec3.atCenterOf(pos),DiscardChests.interactionSide(pos,worker),pos,false));
        return canInteract&&Employment.valid(level,worker.getUUID())
                &&DiscardLids.accessible(level,worker,pos)&&valid(level,station,pickup);
    }

    static boolean clearStock(ServerLevel level,BuilderData data,EmploymentData.Station station,Villager worker,
                              boolean needsSpace){
        var destination=DiscardBinding.boundPosition(level,station);
        if(destination==null)return false;
        var stock=data.stock;
        if(!needsSpace){
            for(int index=0;index<BuilderData.STORAGE;index++){
                var stack=stock.getItem(index);
                if(stack.isEmpty()||stack.getCount()<Math.min(stock.getMaxStackSize(),stack.getMaxStackSize()))return false;
            }
        }
        long now=level.getGameTime();
        if(now<DISCARD_RETRY.getOrDefault(worker,0L))return false;
        var plan=DISCARD_PLANS.get(worker);
        if(plan==null||plan.expires()<=now||!destination.equals(plan.destination())){
            plan=new DiscardPlan(destination,now+20,offers(level,data));
            DISCARD_PLANS.put(worker,plan);
        }
        var offers=plan.offers();
        if(!DiscardChests.accepts(level,station,worker,destination,stock,offers)){
            DISCARD_RETRY.put(worker,now+40);
            return false;
        }
        WorkplaceVisits.allowSupplyVisit(worker);
        int travel=BakerWork.withLongPathSearch(worker,()->BakerWork.approachTarget(level,worker,destination,
                ()->FarmerLogistics.approachBakeryDiscard(level,worker,station,destination,stock,offers)));
        if(travel==0)return true;
        DISCARD_RETRY.put(worker,now+40);
        DISCARD_PLANS.remove(worker);
        if(travel<0)return false;
        FarmerLogistics.stopRoute(worker);
        // Recheck quantities on arrival so another worker or a player can
        // change the shared stock while this builder is walking.
        DiscardChests.deposit(level,station,worker,destination,stock,offers(level,data),"builder_discard");
        return true;
    }

    private static int[] offers(ServerLevel level,BuilderData data){
        var required=new HashMap<Item,Integer>();
        for(var job:data.jobs.values()){
            if(job.cancelled||job.verified)continue;
            var paper=data.papers.get(job.paper);
            if(paper==null)continue;
            var blueprint=data.blueprint(paper);
            if(blueprint==null)continue;
            var dimension=level.getServer().getLevel(job.dimension);
            BuilderWork.requirements(dimension,job,blueprint).forEach((item,count)->required.merge(item,count,Integer::sum));
        }
        return surplus(data,required);
    }

    private static int[] surplus(BuilderData data,Map<Item,Integer> required){
        var offers=new int[BuilderData.INK];
        for(int index=0;index<offers.length;index++){
            var stack=data.stock.getItem(index);
            if(stack.is(Items.EMERALD)||stack.is(Items.INK_SAC)||stack.is(BuilderModule.BLANK.get())
                    ||stack.is(BuilderModule.PAPER.get())||stack.is(BuilderModule.ENGINEER.get()))continue;
            int kept=Math.min(stack.getCount(),required.getOrDefault(stack.getItem(),0));
            if(kept>0)required.put(stack.getItem(),required.get(stack.getItem())-kept);
            offers[index]=stack.getCount()-kept;
        }
        return offers;
    }

    private BuilderSupply(){}
}
