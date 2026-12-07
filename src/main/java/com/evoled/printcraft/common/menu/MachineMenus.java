package com.evoled.printcraft.common.menu;

import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.block.ExtruderBlockEntity;
import com.evoled.printcraft.common.block.GrinderBlockEntity;
import com.evoled.printcraft.common.block.ScannerBlockEntity;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** Menus for the recycling machines. */
public final class MachineMenus {
    private MachineMenus() {
    }

    /** Base: machine slots first, then the player inventory at the standard 176x166 layout. */
    public abstract static class Base extends AbstractContainerMenu {
        protected final Container container;
        protected final ContainerData data;
        private final int machineSlots;

        protected Base(MenuType<?> type, int id, Inventory inv, Container container, ContainerData data, int machineSlots) {
            this(type, id, inv, container, data, machineSlots, 84);
        }

        protected Base(MenuType<?> type, int id, Inventory inv, Container container, ContainerData data, int machineSlots,
                       int invY) {
            this(type, id, inv, container, data, machineSlots, 8, invY);
        }

        protected Base(MenuType<?> type, int id, Inventory inv, Container container, ContainerData data, int machineSlots,
                       int invX, int invY) {
            super(type, id);
            checkContainerSize(container, machineSlots);
            checkContainerDataCount(data, data.getCount());
            this.container = container;
            this.data = data;
            this.machineSlots = machineSlots;
            addMachineSlots();
            for (int row = 0; row < 3; row++) {
                for (int col = 0; col < 9; col++) {
                    addSlot(new Slot(inv, col + row * 9 + 9, invX + col * 18, invY + row * 18));
                }
            }
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inv, col, invX + col * 18, invY + 58));
            }
            addDataSlots(data);
        }

        protected abstract void addMachineSlots();

        public int get(int i) {
            return data.get(i);
        }

        @Override
        public ItemStack quickMoveStack(Player player, int index) {
            Slot slot = slots.get(index);
            if (!slot.hasItem()) {
                return ItemStack.EMPTY;
            }
            ItemStack stack = slot.getItem();
            ItemStack result = stack.copy();
            if (index < machineSlots) {
                if (!moveItemStackTo(stack, machineSlots, slots.size(), true)) {
                    return ItemStack.EMPTY;
                }
            } else {
                boolean moved = false;
                for (int i = 0; i < machineSlots && !moved; i++) {
                    if (slots.get(i).mayPlace(stack)) {
                        moved = moveItemStackTo(stack, i, i + 1, false);
                    }
                }
                if (!moved) {
                    return ItemStack.EMPTY;
                }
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

    private static Slot input(Container c, int index, int x, int y) {
        return new Slot(c, index, x, y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return container.canPlaceItem(index, stack);
            }
        };
    }

    private static Slot output(Container c, int index, int x, int y) {
        return new Slot(c, index, x, y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return false;
            }
        };
    }

    // ------------------------------------------------------------------ grinder

    public static class GrinderMenu extends Base {
        public GrinderMenu(int id, Inventory inv) {
            this(id, inv, new SimpleContainer(2) {
                @Override
                public boolean canPlaceItem(int slot, ItemStack stack) {
                    return slot == 0 && !GrinderBlockEntity.resultFor(stack).isEmpty();
                }
            }, new SimpleContainerData(2));
        }

        public GrinderMenu(int id, Inventory inv, Container container, ContainerData data) {
            super(ModContent.GRINDER_MENU, id, inv, container, data, 2);
        }

        @Override
        protected void addMachineSlots() {
            addSlot(input(container, GrinderBlockEntity.SLOT_IN, 44, 35));
            addSlot(output(container, GrinderBlockEntity.SLOT_OUT, 116, 35));
        }

        public int energyPermille() {
            return get(0);
        }

        public int progress() {
            return get(1);
        }
    }

    // ------------------------------------------------------------------ extruder

    public static class ExtruderMenu extends Base {
        @Nullable
        private final ExtruderBlockEntity be;

        public ExtruderMenu(int id, Inventory inv) {
            super(ModContent.EXTRUDER_MENU, id, inv, new SimpleContainer(3) {
                @Override
                public boolean canPlaceItem(int slot, ItemStack stack) {
                    return slot == 0 ? stack.is(ModContent.PELLETS) : slot == 1 && stack.is(ModContent.EMPTY_SPOOL);
                }
            }, new SimpleContainerData(6), 3);
            this.be = null;
        }

        public ExtruderMenu(int id, Inventory inv, ExtruderBlockEntity be, ContainerData data) {
            super(ModContent.EXTRUDER_MENU, id, inv, be, data, 3);
            this.be = be;
        }

        @Override
        protected void addMachineSlots() {
            addSlot(input(container, ExtruderBlockEntity.SLOT_PELLETS, 26, 35));
            addSlot(input(container, ExtruderBlockEntity.SLOT_SPOOL, 62, 35));
            addSlot(output(container, ExtruderBlockEntity.SLOT_OUT, 134, 35));
        }

        @Override
        public boolean clickMenuButton(Player player, int id) {
            if (id == ExtruderBlockEntity.BUTTON_CUT && be != null) {
                be.finishSpool();
                return true;
            }
            return false;
        }

        public int energyPermille() {
            return get(0);
        }

        public int grams() {
            return get(1);
        }

        public int material() {
            return (short) get(2);
        }

        public int color() {
            return (get(3) & 0xFFFF) | ((get(4) & 0xFF) << 16);
        }

        public boolean working() {
            return get(5) != 0;
        }
    }

    // ------------------------------------------------------------------ 3D scanner

    public static class ScannerMenu extends Base {
        public static final int INV_Y = 167;

        public ScannerMenu(int id, Inventory inv) {
            super(ModContent.SCANNER_MENU, id, inv, new SimpleContainer(3), new SimpleContainerData(ScannerBlockEntity.DATA_COUNT), 3, INV_Y);
        }

        public ScannerMenu(int id, Inventory inv, Container container, ContainerData data) {
            super(ModContent.SCANNER_MENU, id, inv, container, data, 3, INV_Y);
        }

        protected ScannerMenu(MenuType<?> type, int id, Inventory inv, Container container, ContainerData data, int invX, int invY) {
            super(type, id, inv, container, data, 3, invX, invY);
        }

        @Override
        protected void addMachineSlots() {
            addSlot(new Slot(container, ScannerBlockEntity.SLOT_TARGET, 9, 20) {
                @Override
                public int getMaxStackSize() {
                    return 1;
                }
            });
            addSlot(input(container, ScannerBlockEntity.SLOT_MEDIA, 9, 52));
            addSlot(output(container, ScannerBlockEntity.SLOT_OUT, 9, 86));
        }

        public int energyPermille() {
            return get(0);
        }

        public int scanTicks() {
            return get(1);
        }

        /** This is the large Area Scanner. */
        public boolean isArea() {
            return get(7) == 1;
        }

        /** Entity Scan Upgrade fitted (small scanner). */
        public boolean hasEntityUpgrade() {
            return get(8) == 1;
        }

        public net.minecraft.core.BlockPos scannerPos() {
            int x = (get(3) << 16) | (get(2) & 0xFFFF);
            int y = (short) get(4);
            int z = (get(6) << 16) | (get(5) & 0xFFFF);
            return new net.minecraft.core.BlockPos(x, y, z);
        }
    }

    /** The Area Scanner's own console: wider, no target slot (it scans between its markers). */
    public static class AreaScannerMenu extends ScannerMenu {
        public static final int WIDTH = 256, INV_X = 48, INV_Y = 178;
        public static final int BTN_AUTO_LINK = 1, BTN_CLEAR_LINKS = 2;
        public static final int MEDIA_X = 184, MEDIA_Y = 136, OUT_X = 228;

        public AreaScannerMenu(int id, Inventory inv) {
            this(id, inv, new SimpleContainer(3), new SimpleContainerData(ScannerBlockEntity.DATA_COUNT));
        }

        public AreaScannerMenu(int id, Inventory inv, Container container, ContainerData data) {
            super(ModContent.AREA_SCANNER_MENU, id, inv, container, data, INV_X, INV_Y);
        }

        @Override
        protected void addMachineSlots() {
            // the target slot exists for the shared block entity, but is hidden and refuses items
            addSlot(new Slot(container, ScannerBlockEntity.SLOT_TARGET, -10000, -10000) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return false;
                }

                @Override
                public boolean isActive() {
                    return false;
                }
            });
            addSlot(input(container, ScannerBlockEntity.SLOT_MEDIA, MEDIA_X, MEDIA_Y));
            addSlot(output(container, ScannerBlockEntity.SLOT_OUT, OUT_X, MEDIA_Y));
        }

        @Override
        public boolean clickMenuButton(Player player, int id) {
            if (player.level().getBlockEntity(scannerPos()) instanceof com.evoled.printcraft.common.block.AreaScannerBlockEntity a) {
                if (id == BTN_AUTO_LINK) {
                    a.autoLink();
                    return true;
                }
                if (id == BTN_CLEAR_LINKS) {
                    a.clearLinks();
                    return true;
                }
            }
            return false;
        }
    }
}
