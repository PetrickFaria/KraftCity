package br.com.residenciasaldeoes.menu;

import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.block.EmeraldChestBlockEntity;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

public final class EmeraldChestMenu extends AbstractContainerMenu {
    private final Container converter;
    private final DataSlot progress = DataSlot.standalone();
    private final DataSlot legacy = DataSlot.standalone();

    public EmeraldChestMenu(int id, Inventory inventory) { this(id, inventory, new SimpleContainer(2)); }

    public EmeraldChestMenu(int id, Inventory inventory, Container converter) {
        super(ResidenciasDosAldeoes.CONVERTER_MENU.get(), id);
        this.converter = converter;
        addDataSlot(progress);
        addDataSlot(legacy);
        addSlot(new Slot(converter, 0, 22, 34) {
            @Override public boolean mayPlace(ItemStack stack) { return stack.is(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get()); }
        });
        addSlot(new Slot(converter, 1, 138, 34) {
            @Override public boolean mayPlace(ItemStack stack) { return false; }
        });
        for (int row = 0; row < 3; row++)
            for (int column = 0; column < 9; column++)
                addSlot(new Slot(inventory, 9 + row * 9 + column, 8 + column * 18, 100 + row * 18));
        for (int column = 0; column < 9; column++)
            addSlot(new Slot(inventory, column, 8 + column * 18, 158));
    }

    public int accumulated() { return progress.get(); }
    public boolean hasLegacyItems() { return legacy.get() != 0; }
    @Override public boolean stillValid(Player player) { return converter.stillValid(player); }

    @Override public void broadcastChanges() {
        if (converter instanceof EmeraldChestBlockEntity block) {
            progress.set(block.accumulated());
            legacy.set(block.hasLegacyItems() ? 1 : 0);
        }
        super.broadcastChanges();
    }

    @Override public boolean clickMenuButton(Player player, int button) {
        if (button != 0 || !stillValid(player) || !(converter instanceof EmeraldChestBlockEntity block)) return false;
        block.recoverLegacy(player);
        return true;
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        var slot = slots.get(index);
        var stack = slot.getItem();
        if (stack.isEmpty()) return ItemStack.EMPTY;
        var original = stack.copy();
        boolean moved = index < 2 ? moveItemStackTo(stack, 2, slots.size(), true) : moveItemStackTo(stack, 0, 1, false);
        if (!moved) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, stack);
        return original;
    }
}
