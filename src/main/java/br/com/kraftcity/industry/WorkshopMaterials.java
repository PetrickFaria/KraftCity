package br.com.kraftcity.industry;

import br.com.kraftcity.commerce.SpecialtyWork;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import java.util.EnumSet;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.StairBlock;

public final class WorkshopMaterials {
    private static final int MATERIAL_SLOTS=3;
    static SimpleContainer snapshot(EmploymentData.Station station) {
        var stock=new SimpleContainer(EmploymentData.COMMON+MATERIAL_SLOTS);
        for(int slot=0;slot<stock.getContainerSize();slot++){
            int stored=slot<EmploymentData.COMMON?slot:EmploymentData.INPUT_A+slot-EmploymentData.COMMON;
            EmploymentData.restoreStack(stock,slot,station.getItem(stored).copy());
        }
        return stock;
    }

    static void commit(EmploymentData.Station station,SimpleContainer stock) {
        for(int slot=0;slot<stock.getContainerSize();slot++){
            int stored=slot<EmploymentData.COMMON?slot:EmploymentData.INPUT_A+slot-EmploymentData.COMMON;
            EmploymentData.restoreStack(station,stored,stock.getItem(slot));
        }
    }

    static int consume(SimpleContainer stock,Predicate<ItemStack> filter,int count) {
        int remaining=count;
        for(int slot=0;slot<stock.getContainerSize()&&remaining>0;slot++){
            if(filter.test(stock.getItem(slot)))remaining-=stock.removeItem(slot,remaining).getCount();
        }
        return count-remaining;
    }

    static boolean add(SimpleContainer stock,ItemStack item) {
        var rest=item.copy();
        for(int pass=0;pass<2&&!rest.isEmpty();pass++){
            for(int slot=0;slot<EmploymentData.COMMON&&!rest.isEmpty();slot++){
                var existing=stock.getItem(slot);
                if(pass==0&&!ItemStack.isSameItemSameComponents(existing,rest)||pass==1&&!existing.isEmpty())continue;
                int moved=Math.min(rest.getCount(),Math.min(stock.getMaxStackSize(),rest.getMaxStackSize())-existing.getCount());
                if(moved<=0)continue;
                if(existing.isEmpty())stock.setItem(slot,rest.split(moved));
                else{existing.grow(moved);rest.shrink(moved);}
            }
        }
        return rest.isEmpty();
    }

    public static boolean accepts(Profession job,int slot,ItemStack stack) {
        boolean miner=job==Profession.MINER;
        return switch(slot){
            case EmploymentData.TOOL->tool(job,stack);
            case EmploymentData.INPUT_A->stack.is(ItemTags.LOGS)||stack.is(ItemTags.PLANKS);
            case EmploymentData.INPUT_B->stack.is(Items.STICK)||stack.is(miner?Items.COAL:Items.STRING)
                    ||miner&&stack.is(Items.CHARCOAL);
            case EmploymentData.EQUIPMENT->miner&&(stack.is(Items.TORCH)
                    ||stack.getItem() instanceof BlockItem block&&block.getBlock() instanceof StairBlock)
                    ||tool(job,stack);
            default->false;
        };
    }

    static boolean tool(Profession job,ItemStack stack) {
        return job==Profession.MINER?stack.getItem() instanceof PickaxeItem:stack.getItem() instanceof FishingRodItem;
    }

    static boolean prepareSpare(EmploymentData.Station station) {
        var candidate=station.getItem(EmploymentData.EQUIPMENT);
        if(!WorkerTools.usable(candidate)||!tool(station.profession,candidate))return false;
        var equipped=station.getItem(EmploymentData.TOOL);
        station.setItem(EmploymentData.TOOL,candidate);
        station.setItem(EmploymentData.EQUIPMENT,equipped);
        return true;
    }

    static ItemStack boards(ServerLevel level,ItemStack log) {
        if(!log.is(ItemTags.LOGS))return ItemStack.EMPTY;
        var one=log.copy();
        one.setCount(1);
        var result=ButcherFence.craft(level,one);
        return result.is(ItemTags.PLANKS)&&result.getCount()==4?result:ItemStack.EMPTY;
    }

    static boolean addBoards(ServerLevel level,SimpleContainer stock) {
        return addBoards(level,stock,stack->true);
    }

    static boolean addBoards(ServerLevel level,SimpleContainer stock,Predicate<ItemStack> matches) {
        for(int slot=0;slot<stock.getContainerSize();slot++){
            var planks=boards(level,stock.getItem(slot));
            if(planks.isEmpty()||!matches.test(planks))continue;
            stock.removeItem(slot,1);
            return add(stock,planks);
        }
        return false;
    }

    static boolean sticks(ServerLevel level,SimpleContainer stock,int count) {
        int missing=count-consume(stock,stack->stack.is(Items.STICK),count);
        while(missing>0){
            int boards=consume(stock,stack->stack.is(ItemTags.PLANKS),2);
            if(boards<2&&(!addBoards(level,stock)
                    ||consume(stock,stack->stack.is(ItemTags.PLANKS),2-boards)!=2-boards))return false;
            if(missing<4)return add(stock,new ItemStack(Items.STICK,4-missing));
            missing-=4;
        }
        return true;
    }

    static boolean supplyWood(ServerLevel level,EmploymentData.Station station,Villager worker,String action) {
        return supply(level,station,worker,stack->!boards(level,stack).isEmpty(),1,action);
    }

    static boolean supply(ServerLevel level,EmploymentData.Station station,Villager worker,
            Predicate<ItemStack> needed,int count,String action) {
        return !worker.isNoAi()&&SpecialtyWork.supplyFromProfessions(
                level,station,worker,EnumSet.allOf(Profession.class),needed,count,action);
    }

    private WorkshopMaterials() {}
}
