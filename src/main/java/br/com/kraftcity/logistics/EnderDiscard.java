package br.com.kraftcity.logistics;

import br.com.kraftcity.persistence.KraftBlockMetadata;
import br.com.kraftcity.compat.WorkerActor;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;

public final class EnderDiscard {
    private static final String OWNER = "KraftCityDiscardOwner";

    private EnderDiscard() {}

    static boolean authorize(EnderChestBlockEntity chest, ServerPlayer player) {
        var data=KraftBlockMetadata.get(chest);
        var owner=data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC);
        if (owner.isPresent()) return owner.get().equals(player.getUUID());
        data.store(OWNER, net.minecraft.core.UUIDUtil.CODEC,player.getUUID());
        chest.setChanged();
        return true;
    }

    static IItemHandler inventory(EnderChestBlockEntity chest) {
        return inventory(chest,false);
    }

    static boolean sameOwner(EnderChestBlockEntity a,EnderChestBlockEntity b){
        var first=KraftBlockMetadata.get(a).read(OWNER, net.minecraft.core.UUIDUtil.CODEC);
        var second=KraftBlockMetadata.get(b).read(OWNER, net.minecraft.core.UUIDUtil.CODEC);
        return first.isPresent()&&first.equals(second);
    }

    static IItemHandler inventory(EnderChestBlockEntity chest,boolean extract) {
        if (!(chest.getLevel() instanceof net.minecraft.server.level.ServerLevel level) || chest.isRemoved()) return null;
        var data=KraftBlockMetadata.get(chest);
        if (!data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).isPresent()) return null;
        var player=level.getServer().getPlayerList().getPlayer(data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        if (player==null || player instanceof WorkerActor || !level.mayInteract(player,chest.getBlockPos())) return null;
        return new InvWrapper(player.getEnderChestInventory()) {
            @Override public net.minecraft.world.item.ItemStack extractItem(int slot,int amount,boolean simulate) {
                return extract?super.extractItem(slot,amount,simulate):net.minecraft.world.item.ItemStack.EMPTY;
            }
        };
    }
}
