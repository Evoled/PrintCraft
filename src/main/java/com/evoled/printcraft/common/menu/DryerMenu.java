package com.evoled.printcraft.common.menu;

import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.block.DryerBlockEntity;
import com.evoled.printcraft.common.item.FilamentSpoolItem;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Shared by the 1- and 4-spool dryers; slots beyond the dryer's size are inactive. */
public class DryerMenu extends AbstractContainerMenu {
    public static final int SLOT_Y = 26;
    /** Slot 0 is centred so the single dryer looks right; the quad fills both sides. */
    public static final int[] SLOT_X = {72, 98, 46, 124};
    private final Container container;
    private final ContainerData data;

    public DryerMenu(int containerId, Inventory inventory) {
        this(containerId, inventory, new SimpleContainer(DryerBlockEntity.MAX_SLOTS), new SimpleContainerData(5));
    }

    public DryerMenu(int containerId, Inventory inventory, Container container, ContainerData data) {
        super(ModContent.DRYER_MENU, containerId);
        checkContainerSize(container, DryerBlockEntity.MAX_SLOTS);
        checkContainerDataCount(data, 5);
        this.container = container;
        this.data = data;
        for (int i = 0; i < DryerBlockEntity.MAX_SLOTS; i++) {
            final int index = i;
            addSlot(new Slot(container, i, SLOT_X[i], SLOT_Y) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return isActive() && stack.getItem() instanceof FilamentSpoolItem;
                }

                @Override
                public boolean isActive() {
                    return index < slots();
                }

                @Override
                public int getMaxStackSize() {
                    return 1;
                }
            });
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + row * 9 + 9, 8 + col * 18, 84 + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, 8 + col * 18, 142));
        }
        addDataSlots(data);
    }

    public int energyPermille() {
        return data.get(0);
    }

    public int temperature() {
        return data.get(1);
    }

    public int target() {
        return data.get(2);
    }

    public int slots() {
        return Math.max(1, data.get(3));
    }

    public int energyUse() {
        return data.get(4);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack result = stack.copy();
        int size = DryerBlockEntity.MAX_SLOTS;
        if (index < size) {
            if (!moveItemStackTo(stack, size, slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else if (stack.getItem() instanceof FilamentSpoolItem) {
            boolean moved = false;
            for (int i = 0; i < slots() && !moved; i++) {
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
        return result;
    }

    @Override
    public boolean stillValid(Player player) {
        return container.stillValid(player);
    }
}
