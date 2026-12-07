package com.evoled.printcraft.common.menu;

import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.PrinterState;
import com.evoled.printcraft.common.PrinterTier;
import com.evoled.printcraft.common.SpeedMode;
import com.evoled.printcraft.common.block.PrinterBlockEntity;
import com.evoled.printcraft.common.item.BedPlateItem;
import com.evoled.printcraft.common.item.FilamentSpoolItem;
import com.evoled.printcraft.common.item.HotendItem;
import com.evoled.printcraft.common.item.NozzleItem;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Printer GUI container. Vanilla menu plumbing only (ContainerData + clickMenuButton), so it ports
 * to NeoForge unchanged. Machine slots sit in one row under the tabbed panel so they are reachable
 * from every tab.
 */
public class PrinterMenu extends AbstractContainerMenu {
    public static final int GUI_WIDTH = 280;
    public static final int GUI_HEIGHT = 252;
    public static final int ROW_Y = 146;
    public static final int SPOOL_X = 8, SLOT_STEP = 18;
    public static final int PLATE_X = 94, NOZZLE_X = 116, HOTEND_X = 138, OUTPUT_X = 256;
    public static final int INV_X = 60, INV_Y = 170;
    /** Delta XL monitor ports (on the Monitor tab). */
    public static final int MONITOR_X = 14, MONITOR_Y = 34, MONITOR_STEP = 30;

    /** Client: the screen shows the monitor ports only on its Monitor tab. */
    public boolean monitorShown = true;

    private final Container container;
    private final ContainerData data;
    @Nullable
    private final PrinterBlockEntity blockEntity;

    /** Client constructor. */
    public PrinterMenu(int containerId, Inventory playerInventory) {
        this(containerId, playerInventory, new SimpleContainer(PrinterBlockEntity.SIZE),
                new SimpleContainerData(PrinterBlockEntity.DATA_COUNT), null);
    }

    private Container monitorContainer() {
        return blockEntity != null ? blockEntity.monitor : clientMonitor;
    }

    private final Container clientMonitor = new SimpleContainer(PrinterBlockEntity.MONITOR_SLOTS);

    /** Server constructor. */
    public PrinterMenu(int containerId, Inventory playerInventory, PrinterBlockEntity be, ContainerData data) {
        this(containerId, playerInventory, be, data, be);
    }

    private PrinterMenu(int containerId, Inventory playerInventory, Container container, ContainerData data,
                        @Nullable PrinterBlockEntity be) {
        super(ModContent.PRINTER_MENU, containerId);
        checkContainerSize(container, PrinterBlockEntity.SIZE);
        checkContainerDataCount(data, PrinterBlockEntity.DATA_COUNT);
        this.container = container;
        this.data = data;
        this.blockEntity = be;
        container.startOpen(playerInventory.player);

        for (int i = 0; i < 4; i++) {
            final int headIndex = i;
            addSlot(new Slot(container, PrinterBlockEntity.SLOT_SPOOL_0 + i, SPOOL_X + i * SLOT_STEP, ROW_Y) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return isActive() && stack.getItem() instanceof FilamentSpoolItem;
                }

                @Override
                public boolean isActive() {
                    return headIndex < tier().ownSpools();
                }

                @Override
                public int getMaxStackSize() {
                    return 1;
                }
            });
        }
        addSlot(new PartSlot(container, PrinterBlockEntity.SLOT_PLATE, PLATE_X, ROW_Y, BedPlateItem.class));
        addSlot(new Slot(container, PrinterBlockEntity.SLOT_OUTPUT, OUTPUT_X, ROW_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return false;
            }
        });
        addSlot(new PartSlot(container, PrinterBlockEntity.SLOT_NOZZLE, NOZZLE_X, ROW_Y, NozzleItem.class));
        addSlot(new PartSlot(container, PrinterBlockEntity.SLOT_HOTEND, HOTEND_X, ROW_Y, HotendItem.class));

        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(playerInventory, col + row * 9 + 9, INV_X + col * 18, INV_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(playerInventory, col, INV_X + col * 18, INV_Y + 58));
        }
        // Delta XL monitor: three ports for Flash Drives or floppies (added last so other slot numbers stay put)
        Container mon = monitorContainer();
        for (int i = 0; i < PrinterBlockEntity.MONITOR_PORTS; i++) {
            addSlot(new Slot(mon, i, MONITOR_X, MONITOR_Y + i * MONITOR_STEP) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return hasMonitor() && com.evoled.printcraft.common.FloppyFiles.isMedia(stack);
                }

                @Override
                public boolean isActive() {
                    return hasMonitor() && monitorShown;
                }

                @Override
                public int getMaxStackSize() {
                    return 1;
                }

                @Override
                public void onTake(Player player, ItemStack stack) {
                    stack.remove(ModContent.FLOPPY_NAMES); // only meaningful while it's in the port
                    super.onTake(player, stack);
                }
            });
        }
        // the monitor's dock: a CC:Tweaked pocket computer, paired with this printer while it sits here
        addSlot(new Slot(mon, PrinterBlockEntity.DOCK_SLOT, DOCK_X, DOCK_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return hasMonitor() && PrinterBlockEntity.isDockable(stack);
            }

            @Override
            public boolean isActive() {
                return hasMonitor() && monitorShown;
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }
        });
        addDataSlots(data);
    }

    /** Where the pocket computer dock sits on the Monitor tab. */
    public static final int DOCK_X = 62, DOCK_Y = 102;

    /** The printer has a monitor: the Delta XL, or a gantry with a Gantry Monitor mounted. */
    public boolean hasMonitor() {
        return data.get(PrinterBlockEntity.DATA_MONITOR) != 0;
    }

    /** Nozzle / hot-end / plate: one item, only swappable while the printer isn't running. */
    private class PartSlot extends Slot {
        private final Class<?> type;

        PartSlot(Container container, int slot, int x, int y, Class<?> type) {
            super(container, slot, x, y);
            this.type = type;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            if (!type.isInstance(stack.getItem()) || mode().isRunning()) {
                return false;
            }
            // the big printers need their own nozzles and hot ends
            if (getContainerSlot() == PrinterBlockEntity.SLOT_NOZZLE) {
                return com.evoled.printcraft.common.PrinterParts.nozzleFits(tier(), stack);
            }
            if (getContainerSlot() == PrinterBlockEntity.SLOT_HOTEND) {
                return com.evoled.printcraft.common.PrinterParts.hotendFits(tier(), stack);
            }
            return true;
        }

        @Override
        public boolean mayPickup(Player player) {
            return !mode().isRunning();
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }
    }

    // ------------------------------------------------------------------ synced data

    public int get(int index) {
        return data.get(index);
    }

    private int joined(int lo, int hi) {
        return (data.get(hi) << 16) | (data.get(lo) & 0xFFFF);
    }

    public PrinterTier tier() {
        return PrinterTier.byOrdinal(data.get(PrinterBlockEntity.DATA_TIER));
    }

    public PrinterState.Mode mode() {
        return PrinterState.Mode.byOrdinal(data.get(PrinterBlockEntity.DATA_MODE));
    }

    public PrinterState.Problem problem() {
        return PrinterState.Problem.byOrdinal(data.get(PrinterBlockEntity.DATA_PROBLEM));
    }

    public int problemArg() {
        return (short) data.get(PrinterBlockEntity.DATA_PROBLEM_ARG);
    }

    public int nozzleTemp() {
        return data.get(PrinterBlockEntity.DATA_NOZZLE_T);
    }

    public int nozzleTarget() {
        return data.get(PrinterBlockEntity.DATA_NOZZLE_TARGET);
    }

    public int bedTemp() {
        return data.get(PrinterBlockEntity.DATA_BED_T);
    }

    public int bedTarget() {
        return data.get(PrinterBlockEntity.DATA_BED_TARGET);
    }

    public int chamberTemp() {
        return data.get(PrinterBlockEntity.DATA_CHAMBER_T);
    }

    public int progress() {
        return joined(PrinterBlockEntity.DATA_PROGRESS_LO, PrinterBlockEntity.DATA_PROGRESS_HI);
    }

    public int total() {
        return joined(PrinterBlockEntity.DATA_TOTAL_LO, PrinterBlockEntity.DATA_TOTAL_HI);
    }

    public int activeTool() {
        return (short) data.get(PrinterBlockEntity.DATA_ACTIVE_TOOL);
    }

    public boolean hasAms() {
        return data.get(PrinterBlockEntity.DATA_HAS_AMS) != 0;
    }

    public int resolution() {
        return data.get(PrinterBlockEntity.DATA_RES);
    }

    public SpeedMode speedMode() {
        return SpeedMode.byOrdinal(data.get(PrinterBlockEntity.DATA_SPEED));
    }

    /** Corner offset in hundredths of a mm (+ = too close/tight, - = too far/loose). */
    public int corner(int i) {
        return (short) data.get(PrinterBlockEntity.DATA_CORNER_0 + i);
    }

    public boolean levelCompensated() {
        return data.get(PrinterBlockEntity.DATA_LEVEL_COMP) != 0;
    }

    public boolean autoLevelBeforePrint() {
        return data.get(PrinterBlockEntity.DATA_AUTO_LEVEL) != 0;
    }

    /** 0..1000 */
    public int energyPermille() {
        return data.get(PrinterBlockEntity.DATA_ENERGY);
    }

    public long energy() {
        return data.get(PrinterBlockEntity.DATA_ENERGY_HUNDREDS) * 100L;
    }

    /** E/t in use, or -1 while waiting for the buffer to charge. */
    public int energyUse() {
        return (short) data.get(PrinterBlockEntity.DATA_ENERGY_USE);
    }

    public int levelTicks() {
        return data.get(PrinterBlockEntity.DATA_LEVEL_TICKS);
    }

    /** -1 = missing part. */
    public int nozzleHealth() {
        return (short) data.get(PrinterBlockEntity.DATA_NOZZLE_HEALTH);
    }

    public int hotendHealth() {
        return (short) data.get(PrinterBlockEntity.DATA_HOTEND_HEALTH);
    }

    public int plateHealth() {
        return (short) data.get(PrinterBlockEntity.DATA_PLATE_HEALTH);
    }

    public int qualityPercent() {
        return data.get(PrinterBlockEntity.DATA_QUALITY);
    }

    /** Corner the head sits at for the paper test, or -1. */
    public int areaSize() {
        return data.get(PrinterBlockEntity.DATA_AREA);
    }

    public int gantryMask() {
        return data.get(PrinterBlockEntity.DATA_GANTRY);
    }

    public int levelCorner() {
        return (short) data.get(PrinterBlockEntity.DATA_LEVEL_CORNER);
    }

    public int wasteGrams() {
        return data.get(PrinterBlockEntity.DATA_WASTE);
    }

    public int printsDone() {
        return data.get(PrinterBlockEntity.DATA_PRINTS);
    }

    public BlockPos blockPos() {
        int x = joined(PrinterBlockEntity.DATA_X_LO, PrinterBlockEntity.DATA_X_HI);
        int y = (short) data.get(PrinterBlockEntity.DATA_Y);
        int z = joined(PrinterBlockEntity.DATA_Z_LO, PrinterBlockEntity.DATA_Z_HI);
        return new BlockPos(x, y, z);
    }

    /** Server side only. */
    @Nullable
    public PrinterBlockEntity blockEntity() {
        return blockEntity;
    }

    // ------------------------------------------------------------------ interaction

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (blockEntity != null) {
            blockEntity.handleButton(id);
            return true;
        }
        return false;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack result = stack.copy();
        int machineSlots = PrinterBlockEntity.SIZE;
        int invEnd = slots.size() - PrinterBlockEntity.MONITOR_SLOTS;
        if (index >= invEnd) {
            // out of a monitor port into the inventory
            stack.remove(ModContent.FLOPPY_NAMES);
            if (!moveItemStackTo(stack, machineSlots, invEnd, true)) {
                return ItemStack.EMPTY;
            }
        } else if (index < machineSlots) {
            if (!moveItemStackTo(stack, machineSlots, invEnd, true)) {
                return ItemStack.EMPTY;
            }
        } else {
            boolean moved = false;
            if (stack.getItem() instanceof FilamentSpoolItem) {
                for (int i = 0; i < tier().ownSpools() && !moved; i++) {
                    moved = tryInsertOne(slots.get(i), stack);
                }
            } else if (stack.getItem() instanceof NozzleItem) {
                moved = tryInsertOne(slots.get(PrinterBlockEntity.SLOT_NOZZLE), stack);
            } else if (stack.getItem() instanceof HotendItem) {
                moved = tryInsertOne(slots.get(PrinterBlockEntity.SLOT_HOTEND), stack);
            } else if (stack.getItem() instanceof BedPlateItem) {
                moved = tryInsertOne(slots.get(PrinterBlockEntity.SLOT_PLATE), stack);
            } else if (hasMonitor() && com.evoled.printcraft.common.FloppyFiles.isMedia(stack)) {
                for (int i = invEnd; i < invEnd + PrinterBlockEntity.MONITOR_PORTS && !moved; i++) {
                    moved = tryInsertOne(slots.get(i), stack);
                }
            } else if (hasMonitor() && PrinterBlockEntity.isDockable(stack)) {
                moved = tryInsertOne(slots.get(invEnd + PrinterBlockEntity.DOCK_SLOT), stack);
            }
            if (!moved) {
                int hotbarStart = machineSlots + 27;
                if (index < hotbarStart) {
                    if (!moveItemStackTo(stack, hotbarStart, invEnd, false)) {
                        return ItemStack.EMPTY;
                    }
                } else if (!moveItemStackTo(stack, machineSlots, hotbarStart, false)) {
                    return ItemStack.EMPTY;
                }
            }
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

    private static boolean tryInsertOne(Slot target, ItemStack stack) {
        if (!target.hasItem() && target.mayPlace(stack)) {
            target.setByPlayer(stack.split(1));
            return true;
        }
        return false;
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
