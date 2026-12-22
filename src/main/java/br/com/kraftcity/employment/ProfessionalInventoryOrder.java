package br.com.kraftcity.employment;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.ShearsItem;

/** Organizes the unfiltered storage row or rows. All work stays on the server thread. */
public final class ProfessionalInventoryOrder {
    private boolean dirty=true;
    private List<ItemStack> committed=List.of();

    public void changed(){dirty=true;}

    public static boolean isBeingViewed(net.minecraft.server.MinecraftServer server,SimpleContainer container){
        for(var player:server.getPlayerList().getPlayers()){
            var menu=player.containerMenu;
            if(menu instanceof WorkMenu work&&work.inventory==container
                    ||menu instanceof br.com.kraftcity.military.SoldierMenu soldier&&soldier.inventory==container
                    ||menu instanceof br.com.kraftcity.builder.BuilderMenu builder&&builder.inventory==container)return true;
        }
        return false;
    }

    public void organize(SimpleContainer container,int size){
        if(!dirty)return;
        dirty=false;
        if(unchanged(container,size))return;

        var available=new ArrayList<Integer>(size);
        var stacks=new ArrayList<ItemStack>(size);
        for(int slot=0;slot<size;slot++){
            var stack=container.getItem(slot);
            // Old saves can contain stacks that the current profile cannot create.
            // Keep them in their exact slots until normal gameplay reduces the count.
            if(!stack.isEmpty()&&stack.getCount()>capacity(container,stack))continue;
            available.add(slot);
            if(stack.isEmpty())continue;
            var remainder=stack.copy();
            if(remainder.isStackable()){
                for(var stackInOrder:stacks){
                    if(!ItemStack.isSameItemSameComponents(remainder,stackInOrder))continue;
                    int amount=Math.min(remainder.getCount(),capacity(container,stackInOrder)-stackInOrder.getCount());
                    if(amount<=0)continue;
                    stackInOrder.grow(amount);
                    remainder.shrink(amount);
                    if(remainder.isEmpty())break;
                }
            }
            if(!remainder.isEmpty())stacks.add(remainder);
        }
        // Keep the order of first appearance within each category.
        stacks.sort(Comparator.comparingInt(ProfessionalInventoryOrder::category));
        for(int index=0;index<available.size();index++){
            int slot=available.get(index);
            var desired=index<stacks.size()?stacks.get(index):ItemStack.EMPTY;
            if(!ItemStack.matches(container.getItem(slot),desired))container.setItem(slot,desired);
        }

        var snapshot=new ArrayList<ItemStack>(size);
        for(int slot=0;slot<size;slot++)snapshot.add(container.getItem(slot).copy());
        committed=snapshot;
        dirty=false;
    }

    private boolean unchanged(SimpleContainer container,int size){
        if(committed.size()!=size)return false;
        for(int slot=0;slot<size;slot++)
            if(!ItemStack.matches(container.getItem(slot),committed.get(slot)))return false;
        return true;
    }

    private static int capacity(SimpleContainer inventory,ItemStack stack){
        return Math.min(inventory.getMaxStackSize(),stack.getMaxStackSize());
    }

    private static int category(ItemStack stack){
        var item=stack.getItem();
        if(br.com.kraftcity.industry.IndustrialTools.tieredTool(stack)||item instanceof FishingRodItem||item instanceof ShearsItem
                ||item instanceof ProjectileWeaponItem)return 0;
        if(item instanceof BlockItem)return 1;
        if(stack.has(net.minecraft.core.component.DataComponents.FOOD))return 2;
        return 3;
    }
}
