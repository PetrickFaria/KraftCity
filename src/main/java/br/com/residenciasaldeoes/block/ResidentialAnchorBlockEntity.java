package br.com.residenciasaldeoes.block;

import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.VillagerResidenceEvents;
import br.com.residenciasaldeoes.data.ResidenceData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.NonNullList;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

public class ResidentialAnchorBlockEntity extends BlockEntity implements Container {
    public static final int OUTPUT_SLOTS=10;
    private int size = ResidenceData.MIN_SIZE;
    private int height = ResidenceData.MIN_HEIGHT;
    private final NonNullList<ItemStack> outputItems=NonNullList.withSize(OUTPUT_SLOTS,ItemStack.EMPTY);
    private long pendingFragments;
    private long lastProductionGameTime=Long.MIN_VALUE;
    private long lastProductionEventId=Long.MIN_VALUE;
    public ResidentialAnchorBlockEntity(BlockPos pos, BlockState state) { super(ResidenciasDosAldeoes.ANCHOR_BE.get(), pos, state); }
    private ResidenceData.Home savedHome() {
        return level instanceof ServerLevel server ? ResidenceData.get(server).existingHome(server.dimension(), worldPosition) : null;
    }
    public int getSize() {
        var home = savedHome();
        return home == null ? size : home.size;
    }
    public int getHeight() {
        var home = savedHome();
        return home == null ? height : home.height();
    }
    public int getCapacity(){return ResidenceData.capacityFor(getSize());}
    public int getResidentCount(){return level instanceof ServerLevel sl?ResidenceData.get(sl).count(sl.dimension(),worldPosition):0;}
    public boolean setSize(int value) { return setDimensions(value, getHeight()); }
    public boolean setHeight(int value) { return setDimensions(getSize(), value); }
    public boolean setDimensions(int width, int newHeight) {
        if (!(level instanceof ServerLevel server)) return false;
        var data = ResidenceData.get(server);
        var home = data.home(server, worldPosition);
        boolean changed = width != home.size || newHeight != home.height();
        if (!data.setDimensions(home, width, newHeight)) return false;
        if (changed) {
            setChanged();
            server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
            VillagerResidenceEvents.onResidenceSizeChanged(server, home, data);
            for (var player : server.players()) VillagerResidenceEvents.syncPreviews(player);
        }
        return true;
    }
    /** Server-only insertion point for future output systems; menu interactions cannot place items. */
    public boolean setOutputItem(int slot,ItemStack stack){
        if(slot<0||slot>=OUTPUT_SLOTS||stack==null||(!stack.isEmpty()&&!stack.is(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get()))||level==null||level.isClientSide())return false;
        ItemStack copy=stack.copy();if(!copy.isEmpty()&&copy.getCount()>copy.getMaxStackSize())copy.setCount(copy.getMaxStackSize());
        outputItems.set(slot,copy);flushPendingFragments();setChanged();level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),3);return true;
    }
    /** Records one production period exactly once and retains overflow across saves. */
    public boolean recordDailyProduction(long eventId,int amount){
        if(eventId<=lastProductionEventId)return false;
        lastProductionEventId=eventId;
        lastProductionGameTime=level instanceof ServerLevel sl?sl.getGameTime():lastProductionGameTime;
        if(amount>0)pendingFragments=Math.min(Long.MAX_VALUE-amount,pendingFragments)+amount;
        flushPendingFragments();setChanged();
        if(level!=null&&!level.isClientSide())level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),3);
        return true;
    }
    /** Moves pending output into the first available slots, preserving the existing output-only rule. */
    public void flushPendingFragments(){
        if(pendingFragments<=0||level==null||level.isClientSide())return;
        boolean changed=false;
        // Complete existing piles before allocating empty slots, even if an earlier slot is empty.
        for(int slot=0;slot<OUTPUT_SLOTS&&pendingFragments>0;slot++){
            ItemStack current=outputItems.get(slot);
            if(!current.isEmpty()&&current.is(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get())){
                int moved=(int)Math.min((long)Math.max(0,current.getMaxStackSize()-current.getCount()),pendingFragments);
                if(moved>0){current.grow(moved);pendingFragments-=moved;changed=true;}
            }
        }
        for(int slot=0;slot<OUTPUT_SLOTS&&pendingFragments>0;slot++){
            if(outputItems.get(slot).isEmpty()){
                ItemStack produced=new ItemStack(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get());
                int moved=(int)Math.min((long)produced.getMaxStackSize(),pendingFragments);
                produced.setCount(moved);outputItems.set(slot,produced);
                pendingFragments-=moved;changed=true;
            }
        }
        if(changed){setChanged();level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),3);}
    }
    public java.util.List<ItemStack> takeAvailableFragments(int maxFragments){
        java.util.List<ItemStack> cargo=new java.util.ArrayList<>();
        if(level==null||level.isClientSide()||maxFragments<=0)return cargo;
        int remaining=maxFragments;
        for(int slot=0;slot<OUTPUT_SLOTS&&remaining>0;slot++){
            ItemStack current=outputItems.get(slot);
            if(!current.isEmpty()&&current.is(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get())){
                int moved=Math.min(remaining,current.getCount());
                ItemStack carried=current.copy();carried.setCount(moved);cargo.add(carried);current.shrink(moved);
                if(current.isEmpty())outputItems.set(slot,ItemStack.EMPTY);
                remaining-=moved;
            }
        }
        if(!cargo.isEmpty()){setChanged();level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),3);}
        return cargo;
    }
    private void consumeResidentFragmentStock(int amount){
        if(amount>0&&level instanceof ServerLevel serverLevel)
            ResidenceData.get(serverLevel).consumeAvailableResidentFragments(serverLevel.dimension(),worldPosition,amount);
    }
    public void restoreFragments(java.util.List<ItemStack> cargo){
        if(level==null||level.isClientSide())return;
        for(ItemStack stack:cargo)if(!stack.isEmpty()&&stack.is(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get()))pendingFragments=Math.min(Long.MAX_VALUE-stack.getCount(),pendingFragments)+stack.getCount();
        flushPendingFragments();setChanged();level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),3);
    }
    public long getPendingFragments(){return pendingFragments;}
    @Override public int getContainerSize(){return OUTPUT_SLOTS;}
    @Override public boolean isEmpty(){return outputItems.stream().allMatch(ItemStack::isEmpty);}
    @Override public ItemStack getItem(int slot){return slot>=0&&slot<OUTPUT_SLOTS?outputItems.get(slot):ItemStack.EMPTY;}
    @Override public ItemStack removeItem(int slot,int amount){if(slot<0||slot>=OUTPUT_SLOTS)return ItemStack.EMPTY;ItemStack result=ContainerHelper.removeItem(outputItems,slot,amount);if(!result.isEmpty()){consumeResidentFragmentStock(result.getCount());setChanged();flushPendingFragments();}return result;}
    @Override public ItemStack removeItemNoUpdate(int slot){if(slot<0||slot>=OUTPUT_SLOTS)return ItemStack.EMPTY;ItemStack result=outputItems.get(slot);outputItems.set(slot,ItemStack.EMPTY);if(!result.isEmpty()){consumeResidentFragmentStock(result.getCount());flushPendingFragments();}return result;}
    @Override public void setItem(int slot,ItemStack stack){
        if(slot<0||slot>=OUTPUT_SLOTS)return;
        if(stack==null||stack.isEmpty()){outputItems.set(slot,ItemStack.EMPTY);setChanged();flushPendingFragments();}
        else if(level==null||level.isClientSide())outputItems.set(slot,stack.copy());
    }
    @Override public boolean canPlaceItem(int slot,ItemStack stack){return false;}
    @Override public void clearContent(){int removed=outputItems.stream().filter(stack->!stack.isEmpty()&&stack.is(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get())).mapToInt(ItemStack::getCount).sum();for(int slot=0;slot<OUTPUT_SLOTS;slot++)outputItems.set(slot,ItemStack.EMPTY);consumeResidentFragmentStock(removed);setChanged();flushPendingFragments();}
    @Override public boolean stillValid(Player player){return !isRemoved()&&player.distanceToSqr(worldPosition.getX()+.5D,worldPosition.getY()+.5D,worldPosition.getZ()+.5D)<64.0D;}
    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putInt("size", getSize());
        output.putInt("height", getHeight());
        output.putLong("pending_fragments", pendingFragments);
        output.putLong("last_production_game_time", lastProductionGameTime);
        output.putLong("last_production_event_id", lastProductionEventId);
        ContainerHelper.saveAllItems(output, outputItems);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        int storedSize = input.getIntOr("size", 0);
        size = ResidenceData.validSize(storedSize) ? storedSize : ResidenceData.MIN_SIZE;
        int storedHeight = input.getIntOr("height", 0);
        height = ResidenceData.validHeight(storedHeight) ? storedHeight : size;
        pendingFragments = input.getLongOr("pending_fragments", 0L);
        lastProductionGameTime = input.getLongOr("last_production_game_time", Long.MIN_VALUE);
        lastProductionEventId = input.getLongOr("last_production_event_id", Long.MIN_VALUE);
        outputItems.clear();
        ContainerHelper.loadAllItems(input, outputItems);
    }

    @Override public CompoundTag getUpdateTag(net.minecraft.core.HolderGetter.Provider registries){return saveWithoutMetadata(registries);}
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel server) {
            ResidenceData.get(server).unlinkAll(server, server.dimension(), pos);
        }
        super.preRemoveSideEffects(pos, state);
    }
}
