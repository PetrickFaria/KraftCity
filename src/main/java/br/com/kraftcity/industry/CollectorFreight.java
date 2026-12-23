package br.com.kraftcity.industry;

import br.com.kraftcity.commerce.SpecialtyWork;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.logistics.DiscardBinding;
import br.com.kraftcity.logistics.DiscardChests;
import java.util.function.Predicate;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.wrapper.InvWrapper;

final class CollectorFreight {
    static boolean tick(ServerLevel level, EmploymentData.Station station, Villager worker) {
        var from=DiscardBinding.sourcePosition(level,station);
        var to=DiscardBinding.boundPosition(level,station);
        if(from==null||to==null||!level.hasChunkAt(from)||!level.hasChunkAt(to)
                ||DiscardChests.sameFreightInventory(level,station,from,to)
                ||DiscardChests.hasOffers(FarmerLogistics.offers(station)))return false;
        var actor=IndustrialWork.actor(level,station,worker);
        if(!DiscardChests.canOpen(level,from,actor)||!DiscardChests.canOpen(level,to,actor))return false;

        var destination=DiscardChests.at(level,to);
        var tile=destination==null?DiscardChests.capability(level,to):null;
        if(destination==null&&tile==null)return false;
        Predicate<ItemStack> transportable=stack->{
            if(stack.isEmpty()||!IndustrialWork.insert(station,stack,false))return false;
            if(destination!=null)return canDeposit(new InvWrapper(destination),stack);
            for(var face:Direction.values())if(canDeposit(DiscardChests.handler(tile,worker,face),stack))return true;
            return false;
        };
        var travel=FarmerLogistics.approachSupply(level,worker,from,
            input->first(input,transportable)>=0,side->DiscardChests.collectionHandler(level,station,worker,from,side));
        if(travel<=0)return travel==0;
        if(!SpecialtyWork.mayOpen(level,station,worker,from,"collector_freight")
                ||!to.equals(DiscardBinding.boundPosition(level,station)))return false;
        var input=DiscardChests.collectionHandler(level,station,worker,from,DiscardChests.interactionSide(from,worker));
        int slot=first(input,transportable);
        if(slot<0)return false;
        var stack=input.extractItem(slot,64,true);
        if(!transportable.test(stack))stack=input.extractItem(slot,1,true);
        FarmerLogistics.stopRoute(worker);
        if(!SpecialtyWork.acceptExtracted(worker,input,slot,station,stack))return false;
        br.com.kraftcity.logistics.DiscardLids.afterApproval(level,level.getBlockEntity(from),worker);
        return true;
    }

    private static int first(IItemHandler inventory,Predicate<ItemStack> canMove) {
        if(inventory!=null)for(int slot=0;slot<inventory.getSlots();slot++)
            if(canMove.test(inventory.extractItem(slot,1,true)))return slot;
        return -1;
    }

    private static boolean canDeposit(IItemHandler inventory,ItemStack stack) {
        return inventory!=null&&ItemHandlerHelper.insertItemStacked(inventory,stack.copy(),true).getCount()<stack.getCount();
    }

    private CollectorFreight() {}
}
