package br.com.kraftcity.builder;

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
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.wrapper.InvWrapper;

final class BuilderSupply {
    private static final Map<Villager,Long> DISCARD_RETRY=new WeakHashMap<>();

    private static IItemHandler inventory(ServerLevel level,Villager worker,ProfessionalSupply.Source source,Direction side){
        var vanilla=DiscardChests.at(level,source.pos());
        if(vanilla!=null)return new InvWrapper(vanilla);
        var tile=DiscardChests.capability(level,source.pos());
        return tile==null?null:DiscardChests.supplyHandler(level,tile,worker,source.station(),side);
    }

    private static int itemSlot(IItemHandler handler,Item wanted){
        if(handler==null)return -1;
        for(int slot=0;slot<handler.getSlots();slot++){
            if(handler.extractItem(slot,1,true).is(wanted))return slot;
        }
        return -1;
    }

    static boolean get(ServerLevel level,BuilderData data,EmploymentData.Station station,Villager worker,Item wanted,int amount){
        if(amount<=0||!BuilderWork.insert(data.stock,new ItemStack(wanted),false))return false;
        for(var source:ProfessionalSupply.sources(level,station.pos,station,post->true)){
            if(!DiscardChests.canOpen(level,source.pos(),IndustrialWork.actor(level,station,worker)))continue;
            Predicate<IItemHandler> accepts=handler->itemSlot(handler,wanted)>=0;
            if(java.util.Arrays.stream(Direction.values()).noneMatch(side->accepts.test(inventory(level,worker,source,side))))continue;
            WorkplaceVisits.allowSupplyVisit(worker);
            int travel=BakerWork.withLongPathSearch(worker,()->BakerWork.approachTarget(level,worker,source.pos(),
                    ()->FarmerLogistics.approachSupply(level,worker,source.pos(),accepts,side->inventory(level,worker,source,side))));
            if(travel==0)return true;
            if(travel<0||!authorize(level,station,worker,source))continue;
            var handler=inventory(level,worker,source,DiscardChests.interactionSide(source.pos(),worker));
            int slot=itemSlot(handler,wanted);
            if(slot<0)continue;
            var stack=handler.extractItem(slot,amount,true).copy();
            while(!stack.isEmpty()&&!BuilderWork.insert(data.stock,stack,false))stack.shrink(1);
            if(stack.isEmpty())continue;
            DiscardLids.afterApproval(level,level.getBlockEntity(source.pos()),worker);
            var extracted=handler.extractItem(slot,stack.getCount(),false);
            if(ItemStack.matches(stack,extracted)&&BuilderWork.insert(data.stock,extracted,true)){
                FarmerLogistics.stopRoute(worker);
                return true;
            }
            if(!extracted.isEmpty()){
                var rest=handler.insertItem(slot,extracted,false);
                if(!rest.isEmpty())worker.spawnAtLocation(rest);
            }
        }
        return false;
    }

    private static boolean authorize(ServerLevel level,EmploymentData.Station station,Villager worker,ProfessionalSupply.Source source){
        var pos=source.pos();
        var actor=IndustrialWork.actor(level,station,worker);
        if(!DiscardLids.accessible(level,worker,pos)||!level.mayInteract(actor,pos)
                ||!IndustrialWork.allowed(level,station,worker,pos,null,"builder_supply"))return false;
        var event=ForgeHooks.onRightClickBlock(actor,InteractionHand.MAIN_HAND,pos,
                new BlockHitResult(Vec3.atCenterOf(pos),DiscardChests.interactionSide(pos,worker),pos,false));
        return !event.isCanceled()&&event.getUseBlock()!=Event.Result.DENY&&Employment.valid(level,worker.getUUID())
                &&DiscardLids.accessible(level,worker,pos)&&ProfessionalSupply.valid(level,source)
                &&ProfessionalSupply.withinRange(station.pos,pos);
    }

    static boolean clearStock(ServerLevel level,BuilderData data,EmploymentData.Station station,Villager worker){
        var destination=DiscardBinding.boundPosition(level,station);
        if(destination==null)return false;
        var stock=data.stock;
        boolean overflow=EmploymentData.recoverOldStock(stock);
        if(!overflow){
            for(int index=0;index<BuilderData.STORAGE;index++){
                var stack=stock.getItem(index);
                if(stack.isEmpty()||stack.getCount()<Math.min(stock.getMaxStackSize(),stack.getMaxStackSize()))return false;
            }
        }
        long now=level.getGameTime();
        if(now<DISCARD_RETRY.getOrDefault(worker,0L))return false;
        var required=new HashMap<Item,Integer>();
        for(var job:data.jobs.values()){
            if(job.cancelled)continue;
            var paper=data.papers.get(job.paper);
            if(paper==null)continue;
            var blueprint=data.library.get(paper.schema);
            if(blueprint==null)continue;
            var dimension=level.getServer().getLevel(job.dimension);
            BuilderWork.requirements(dimension,job,blueprint).forEach((item,count)->required.merge(item,count,Integer::sum));
        }
        var offers=surplus(data,required);
        if(!DiscardChests.accepts(level,station,worker,destination,stock,offers)){
            DISCARD_RETRY.put(worker,now+40);
            return false;
        }
        WorkplaceVisits.allowSupplyVisit(worker);
        int travel=BakerWork.withLongPathSearch(worker,()->BakerWork.approachTarget(level,worker,destination,
                ()->FarmerLogistics.approachBakeryDiscard(level,worker,station,destination,stock,offers)));
        if(travel==0)return true;
        DISCARD_RETRY.put(worker,now+40);
        if(travel<0)return false;
        FarmerLogistics.stopRoute(worker);
        DiscardChests.deposit(level,station,worker,destination,stock,offers,"builder_discard");
        return true;
    }

    private static int[] surplus(BuilderData data,Map<Item,Integer> required){
        var offers=new int[BuilderData.INK];
        for(int index=0;index<offers.length;index++){
            var stack=data.stock.getItem(index);
            int kept=Math.min(stack.getCount(),required.getOrDefault(stack.getItem(),0));
            if(kept>0)required.put(stack.getItem(),required.get(stack.getItem())-kept);
            offers[index]=stack.getCount()-kept;
        }
        return offers;
    }

    private BuilderSupply(){}
}
