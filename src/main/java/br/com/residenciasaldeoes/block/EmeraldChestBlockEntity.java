package br.com.residenciasaldeoes.block;

import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.menu.EmeraldChestMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

public final class EmeraldChestBlockEntity extends BaseContainerBlockEntity implements WorldlyContainer {
    public static final int COST = 250;
    private static final int LEGACY_COST = 1_000;
    private static final int[] INPUT = {0};
    private static final int[] OUTPUT = {1};
    private static final int[] SIDES = {0, 1};
    private NonNullList<ItemStack> slots = NonNullList.withSize(2, ItemStack.EMPTY);
    private NonNullList<ItemStack> legacy = NonNullList.withSize(27, ItemStack.EMPTY);
    private int fragments;
    private boolean migrationPending;
    private boolean legacyItems;
    private int legacyFragmentSlot = -1;

    public EmeraldChestBlockEntity(BlockPos pos, BlockState state) {
        super(ResidenciasDosAldeoes.EMERALD_CHEST_BE.get(), pos, state);
    }

    @Override protected Component getDefaultName() { return Component.translatable("block.residenciasaldeoes.emerald_chest"); }
    @Override public int getContainerSize() { return slots.size(); }
    @Override protected NonNullList<ItemStack> getItems() { return slots; }
    @Override protected void setItems(NonNullList<ItemStack> items) { slots = items; }
    @Override public boolean canPlaceItem(int slot, ItemStack stack) { return slot == 0 && isFragment(stack); }
    @Override public int[] getSlotsForFace(Direction side) { return side == Direction.UP ? INPUT : side == Direction.DOWN ? OUTPUT : SIDES; }
    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) {
        return side != Direction.DOWN && canPlaceItem(slot, stack);
    }
    @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) { return slot == 1 && side != Direction.UP; }
    @Override protected AbstractContainerMenu createMenu(int id, Inventory inventory) { return new EmeraldChestMenu(id, inventory, this); }

    public int accumulated() { return fragments; }
    public boolean hasLegacyItems() { return legacyItems; }
    public void recoverLegacy(Player player) {
        for (int slot = 0; slot < legacy.size(); slot++) {
            var stack = legacy.set(slot, ItemStack.EMPTY);
            if (!stack.isEmpty()) player.getInventory().placeItemBackInInventory(stack);
        }
        refreshLegacy();
        setChanged();
    }

    private void refreshLegacy() {
        legacyItems = false;
        legacyFragmentSlot = -1;
        for (int slot = 0; slot < legacy.size(); slot++) {
            var stack = legacy.get(slot);
            if (stack.isEmpty()) continue;
            legacyItems = true;
            if (legacyFragmentSlot < 0 && isFragment(stack)) legacyFragmentSlot = slot;
        }
    }

    private static boolean isFragment(ItemStack stack) { return stack.is(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get()); }
    private boolean canOutput() {
        var output = getItem(1);
        return output.isEmpty() || output.is(Items.EMERALD) && output.getCount() < getMaxStackSize(output);
    }

    public boolean hasFragmentSpace() {
        var input = getItem(0);
        return input.isEmpty() || isFragment(input) && input.getCount() < getMaxStackSize(input);
    }

    /** Couriers use the same input as players and funnels, leaving any excess in their hands. */
    public int insertFragments(ItemStack stack) {
        if (!isFragment(stack)) return 0;
        var input = getItem(0);
        if (!input.isEmpty() && !ItemStack.isSameItemSameComponents(input, stack)) return 0;
        int moved = Math.min(stack.getCount(), getMaxStackSize(stack) - input.getCount());
        if (moved <= 0) return 0;
        if (input.isEmpty()) setItem(0, stack.copyWithCount(moved));
        else input.grow(moved);
        stack.shrink(moved);
        setChanged();
        return moved;
    }

    public void process() {
        if (migrationPending) {
            migrationPending = false;
            setChanged();
        }
        if (!canOutput()) return;
        if (fragments < COST) {
            ItemStack input = getItem(0);
            boolean fromLegacy = !isFragment(input);
            if (fromLegacy) {
                if (legacyFragmentSlot < 0) return;
                input = legacy.get(legacyFragmentSlot);
            }
            int consumed = Math.min(input.getCount(), COST - fragments);
            fragments += consumed;
            input.shrink(consumed);
            if (fromLegacy && input.isEmpty()) refreshLegacy();
        }
        if (fragments >= COST) {
            var output = getItem(1);
            if (output.isEmpty()) setItem(1, new ItemStack(Items.EMERALD));
            else output.grow(1);
            fragments -= COST;
        }
        setChanged();
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putInt("converter_version", 1);
        output.putInt("accumulated", fragments);
        ContainerHelper.saveAllItems(output, slots);
        var legacyOutput = output.child("legacy");
        ContainerHelper.saveAllItems(legacyOutput, legacy);
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        slots = NonNullList.withSize(2, ItemStack.EMPTY);
        legacy = NonNullList.withSize(27, ItemStack.EMPTY);
        fragments = Math.clamp(input.getIntOr("accumulated", 0), 0, LEGACY_COST - 1);
        migrationPending = input.getIntOr("converter_version", 0) == 0;
        if (migrationPending) ContainerHelper.loadAllItems(input, legacy);
        else {
            ContainerHelper.loadAllItems(input, slots);
            input.child("legacy").ifPresent(contents -> ContainerHelper.loadAllItems(contents, legacy));
        }
        refreshLegacy();
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) br.com.residenciasaldeoes.data.EmeraldChestIndex.register(server, worldPosition);
    }

    @Override public void setRemoved() {
        if (level instanceof ServerLevel server) br.com.residenciasaldeoes.data.EmeraldChestIndex.unregister(server, worldPosition);
        super.setRemoved();
    }

    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel server) {
            for (var stack : legacy) if (!stack.isEmpty()) Containers.dropItemStack(server, pos.getX(), pos.getY(), pos.getZ(), stack);
            legacy.clear();
            refreshLegacy();
            var item = ResidenciasDosAldeoes.EMERALD_FRAGMENT.get();
            int max = new ItemStack(item).getMaxStackSize();
            while (fragments > 0) {
                int count = Math.min(max, fragments);
                Containers.dropItemStack(server, pos.getX(), pos.getY(), pos.getZ(), new ItemStack(item, count));
                fragments -= count;
            }
        }
        super.preRemoveSideEffects(pos, state);
    }
}
