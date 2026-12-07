package com.evoled.printcraft.common.block;

import com.evoled.printcraft.common.FilamentMaterial;
import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.item.FilamentSpoolItem;
import com.evoled.printcraft.common.item.PlasticItem;
import com.evoled.printcraft.common.menu.MachineMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Filament extruder: melts pellets and winds the strand onto an empty spool. Pellets of different
 * colours blend (the spool's colour is the weighted average). One material per spool. A full spool
 * pops out at 1000 g; "Cut" finishes a partial spool early.
 */
public class ExtruderBlockEntity extends MachineBlockEntity {
    public static final int SLOT_PELLETS = 0, SLOT_SPOOL = 1, SLOT_OUT = 2;
    public static final int TICKS_PER_PELLET = 8;
    public static final int ENERGY_PER_TICK = 20;
    public static final int BUTTON_CUT = 0;
    private static final int[] TOP = {SLOT_PELLETS};
    private static final int[] SIDE = {SLOT_SPOOL, SLOT_PELLETS};
    private static final int[] BOTTOM = {SLOT_OUT};

    private int grams;
    private int material = -1;
    private long rSum, gSum, bSum;
    private int timer;
    private boolean working;

    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            int c = color();
            return switch (index) {
                case 0 -> (int) (energy.fraction() * 1000);
                case 1 -> grams;
                case 2 -> material;
                case 3 -> c & 0xFFFF;
                case 4 -> (c >>> 16) & 0xFF;
                case 5 -> working ? 1 : 0;
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {
        }

        @Override
        public int getCount() {
            return 6;
        }
    };

    public ExtruderBlockEntity(BlockPos pos, BlockState state) {
        super(ModContent.EXTRUDER_BE, pos, state, 3, 30_000);
    }

    private int color() {
        if (grams <= 0) {
            return 0;
        }
        int r = (int) (rSum / grams), g = (int) (gSum / grams), b = (int) (bSum / grams);
        return (r << 16) | (g << 8) | b;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, ExtruderBlockEntity be) {
        be.tick(level, pos, state);
    }

    private void tick(Level level, BlockPos pos, BlockState state) {
        ItemStack pellets = items.get(SLOT_PELLETS);
        boolean hasSpool = items.get(SLOT_SPOOL).is(ModContent.EMPTY_SPOOL);
        FilamentMaterial pm = pellets.is(ModContent.PELLETS) ? PlasticItem.material(pellets) : null;
        boolean compatible = pm != null && (material < 0 || material == pm.ordinal());
        working = false;
        if (hasSpool && compatible && grams < FilamentSpoolItem.SPOOL_GRAMS && energy.consume(ENERGY_PER_TICK)) {
            working = true;
            if (++timer >= TICKS_PER_PELLET) {
                timer = 0;
                int c = PlasticItem.color(pellets);
                int add = PlasticItem.GRAMS;
                rSum += (long) ((c >> 16) & 0xFF) * add;
                gSum += (long) ((c >> 8) & 0xFF) * add;
                bSum += (long) (c & 0xFF) * add;
                grams += add;
                material = pm.ordinal();
                pellets.shrink(1);
                setChanged();
            }
        }
        if (grams >= FilamentSpoolItem.SPOOL_GRAMS) {
            finishSpool();
        }
        MachineBlock.setLit(level, pos, state, working);
    }

    /** Cuts the strand and outputs the spool wound so far. */
    public boolean finishSpool() {
        if (grams <= 0 || material < 0 || !items.get(SLOT_OUT).isEmpty() || !items.get(SLOT_SPOOL).is(ModContent.EMPTY_SPOOL)) {
            return false;
        }
        FilamentMaterial m = FilamentMaterial.values()[material];
        ItemStack spool = new ItemStack(ModContent.SPOOLS.get(m));
        spool.setDamageValue(Math.max(0, spool.getMaxDamage() - Math.min(grams, FilamentSpoolItem.SPOOL_GRAMS)));
        spool.set(DataComponents.DYED_COLOR, new DyedItemColor(color(), true));
        items.get(SLOT_SPOOL).shrink(1);
        items.set(SLOT_OUT, spool);
        grams = 0;
        material = -1;
        rSum = gSum = bSum = 0;
        setChanged();
        return true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("Grams", grams);
        tag.putInt("Material", material);
        tag.putLong("R", rSum);
        tag.putLong("G", gSum);
        tag.putLong("B", bSum);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        grams = tag.getInt("Grams");
        material = tag.contains("Material") ? tag.getInt("Material") : -1;
        rSum = tag.getLong("R");
        gSum = tag.getLong("G");
        bSum = tag.getLong("B");
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return switch (slot) {
            case SLOT_PELLETS -> stack.is(ModContent.PELLETS);
            case SLOT_SPOOL -> stack.is(ModContent.EMPTY_SPOOL);
            default -> false;
        };
    }

    @Override
    public int[] getSlotsForFace(Direction side) {
        return side == Direction.DOWN ? BOTTOM : side == Direction.UP ? TOP : SIDE;
    }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction dir) {
        return canPlaceItem(slot, stack);
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction dir) {
        return slot == SLOT_OUT;
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
        return new MachineMenus.ExtruderMenu(containerId, inventory, this, data);
    }
}
