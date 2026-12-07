package com.evoled.printcraft.common.block;

import com.evoled.printcraft.common.FilamentMaterial;
import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.PrinterTier;
import com.evoled.printcraft.common.component.PrintedModelData;
import com.evoled.printcraft.common.item.PlasticItem;
import com.evoled.printcraft.common.menu.MachineMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Plastic grinder. Scrap -> pellets one-for-one (5 g each). Unwanted printed models are shredded
 * too: you get pellets of the model's main colour for the plastic it contains.
 */
public class GrinderBlockEntity extends MachineBlockEntity {
    public static final int SLOT_IN = 0, SLOT_OUT = 1;
    public static final int TICKS_PER_ITEM = 30;
    public static final int ENERGY_PER_TICK = 10;
    private static final int[] TOP = {SLOT_IN};
    private static final int[] BOTTOM = {SLOT_OUT};

    private int progress;

    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> (int) (energy.fraction() * 1000);
                case 1 -> progress;
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {
        }

        @Override
        public int getCount() {
            return 2;
        }
    };

    public GrinderBlockEntity(BlockPos pos, BlockState state) {
        super(ModContent.GRINDER_BE, pos, state, 2, 20_000);
    }

    /** What one input item grinds into (empty if it isn't grindable). */
    public static ItemStack resultFor(ItemStack in) {
        if (in.is(ModContent.PLASTIC_SCRAP)) {
            FilamentMaterial m = PlasticItem.material(in);
            return PlasticItem.of(ModContent.PELLETS, m == null ? FilamentMaterial.PLA : m, PlasticItem.color(in), 1);
        }
        PrintedModelData model = in.get(ModContent.PRINTED_MODEL);
        if (in.is(ModContent.PRINTED_MODEL_ITEM) && model != null) {
            int[] perTool = new int[com.evoled.printcraft.core.GcodeParser.MAX_TOOLS];
            for (byte b : model.voxels()) {
                if (b > 0) {
                    perTool[b - 1]++;
                }
            }
            int best = 0;
            for (int t = 1; t < perTool.length; t++) {
                if (perTool[t] > perTool[best]) {
                    best = t;
                }
            }
            int color = model.paletteColor(best) == PrintedModelData.NO_COLOR ? 0xD8D8D8 : model.paletteColor(best);
            int grams = (int) Math.round(model.filledCount() * PrinterTier.gramsPerVoxel(model.resolution())
                    * model.scale() * model.scale() * model.scale());
            int count = Math.max(1, Math.min(64, grams / PlasticItem.GRAMS));
            int mat = model.material(best);
            return PlasticItem.of(ModContent.PELLETS, mat < 0 ? FilamentMaterial.PLA : FilamentMaterial.byOrdinal(mat), color, count);
        }
        if (in.is(ModContent.REPLICA)) {
            // a printed replica is a handful of plastic in its material
            FilamentMaterial m = com.evoled.printcraft.common.item.ReplicaItem.material(in);
            return PlasticItem.of(ModContent.PELLETS, m, m.defaultColor, 3);
        }
        return ItemStack.EMPTY;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, GrinderBlockEntity be) {
        ItemStack in = be.items.get(SLOT_IN);
        ItemStack result = in.isEmpty() ? ItemStack.EMPTY : resultFor(in);
        boolean working = false;
        if (!result.isEmpty() && be.canOutput(SLOT_OUT, result) && be.energy.consume(ENERGY_PER_TICK)) {
            working = true;
            if (++be.progress >= TICKS_PER_ITEM) {
                be.progress = 0;
                be.output(SLOT_OUT, result);
                in.shrink(1);
                be.setChanged();
            }
        } else if (result.isEmpty()) {
            be.progress = 0;
        }
        MachineBlock.setLit(level, pos, state, working);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("Progress", progress);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        progress = tag.getInt("Progress");
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return slot == SLOT_IN && !resultFor(stack).isEmpty();
    }

    @Override
    public int[] getSlotsForFace(Direction side) {
        return side == Direction.DOWN ? BOTTOM : TOP;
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
        return new MachineMenus.GrinderMenu(containerId, inventory, this, data);
    }
}
