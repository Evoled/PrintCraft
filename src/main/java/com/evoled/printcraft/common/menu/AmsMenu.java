package com.evoled.printcraft.common.menu;

import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.block.AmsBlockEntity;
import com.evoled.printcraft.common.item.FilamentSpoolItem;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

public class AmsMenu extends AbstractContainerMenu {
    public static final int GUI_WIDTH = 176;
    public static final int GUI_HEIGHT = 166;
    public static final int SPOOL_X = 35, SPOOL_Y = 30, SLOT_STEP = 28;

    private final Container container;

    public AmsMenu(int containerId, Inventory playerInventory) {
        this(containerId, playerInventory, new SimpleContainer(AmsBlockEntity.SIZE));
    }

    public AmsMenu(int containerId, Inventory playerInventory, Container container) {
        super(ModContent.AMS_MENU, containerId);
        checkContainerSize(container, AmsBlockEntity.SIZE);
        this.container = container;
        container.startOpen(playerInventory.player);
        for (int i = 0; i < AmsBlockEntity.SIZE; i++) {
            addSlot(new Slot(container, i, SPOOL_X + i * SLOT_STEP, SPOOL_Y) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return stack.getItem() instanceof FilamentSpoolItem;
                }

                @Override
                public int getMaxStackSize() {
                    return 1;
                }
            });
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(playerInventory, col + row * 9 + 9, 8 + col * 18, 84 + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(playerInventory, col, 8 + col * 18, 142));
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack result = stack.copy();
        int size = AmsBlockEntity.SIZE;
        if (index < size) {
            if (!moveItemStackTo(stack, size, slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else if (stack.getItem() instanceof FilamentSpoolItem) {
            boolean moved = false;
            for (int i = 0; i < size && !moved; i++) {
                Slot target = slots.get(i);
                if (!target.hasItem()) {
                    target.setByPlayer(stack.split(1));
                    moved = true;
                }
            }
            if (!moved) {
                return ItemStack.EMPTY;
            }
        } else {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        if (stack.getCount() == result.getCount()) {
            return ItemStack.EMPTY;
        }
        slot.onTake(player, stack);
        return result;
    }

    @Override
    public boolean stillValid(Player player) {
        return container.stillValid(player);
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        container.stopOpen(player);
    }
}
