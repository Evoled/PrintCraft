package com.evoled.printcraft.common.block;

import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.energy.EnergyBuffer;
import com.evoled.printcraft.common.energy.PowerAcceptor;
import com.evoled.printcraft.common.item.FilamentSpoolItem;
import com.evoled.printcraft.common.menu.DryerMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Heats spools to their drying temperature and pulls moisture out much faster than an AMS
 * (1% every 2 seconds at temperature). Runs on power; idles when everything inside is dry.
 */
public class DryerBlockEntity extends BlockEntity implements WorldlyContainer, MenuProvider, PowerAcceptor {
    public static final int MAX_SLOTS = 4;
    public static final int DRY_INTERVAL = 40;
    private static final int[] ALL = {0, 1, 2, 3};

    private NonNullList<ItemStack> items = NonNullList.withSize(MAX_SLOTS, ItemStack.EMPTY);
    private final EnergyBuffer energy = new EnergyBuffer(20_000, 400, this::setChanged);
    private double temperature = 20;
    private int target;
    private int energyUse;

    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> (int) (energy.fraction() * 1000);
                case 1 -> (int) Math.round(temperature);
                case 2 -> target;
                case 3 -> slots();
                case 4 -> energyUse;
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {
        }

        @Override
        public int getCount() {
            return 5;
        }
    };

    public DryerBlockEntity(BlockPos pos, BlockState state) {
        super(ModContent.DRYER_BE, pos, state);
    }

    public int slots() {
        return getBlockState().getBlock() instanceof DryerBlock d ? d.slots() : 1;
    }

    /** Hottest drying temperature needed by any wet spool inside (0 = nothing to dry). */
    private int wantedTemperature() {
        int t = 0;
        for (int i = 0; i < slots(); i++) {
            ItemStack s = items.get(i);
            if (s.getItem() instanceof FilamentSpoolItem spool && FilamentSpoolItem.moisture(s) > 0) {
                t = Math.max(t, spool.material().dryTemp());
            }
        }
        return t;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, DryerBlockEntity be) {
        be.target = be.wantedTemperature();
        boolean heating = false;
        if (be.target > 0) {
            int need = be.slots() == 1 ? 6 : 16;
            if (be.energy.consume(need)) {
                heating = true;
                be.energyUse = need;
            } else {
                be.energyUse = 0;
            }
        } else {
            be.energyUse = 0;
        }
        if (heating) {
            be.temperature = Math.min(be.target, be.temperature + 0.25);
        } else {
            be.temperature = Math.max(20, be.temperature - 0.1);
        }
        if (heating && be.temperature >= be.target - 3 && level.getGameTime() % DRY_INTERVAL == 0) {
            for (int i = 0; i < be.slots(); i++) {
                ItemStack s = be.items.get(i);
                if (FilamentSpoolItem.moisture(s) > 0) {
                    FilamentSpoolItem.addMoisture(s, -10);
                }
            }
            be.setChanged();
        }
        boolean lit = heating;
        if (state.getValue(DryerBlock.LIT) != lit) {
            level.setBlock(pos, state.setValue(DryerBlock.LIT, lit), 3);
        }
    }

    @Override
    public long acceptEnergy(long amount, boolean simulate) {
        return energy.insert(amount, simulate);
    }

    public EnergyBuffer energyBuffer() {
        return energy;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ContainerHelper.saveAllItems(tag, items, registries);
        tag.putLong("Energy", energy.amount());
        tag.putDouble("Temp", temperature);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        items = NonNullList.withSize(MAX_SLOTS, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, items, registries);
        energy.set(tag.getLong("Energy"));
        temperature = tag.contains("Temp") ? tag.getDouble("Temp") : 20;
    }

    // ---------------------------------------------------------------- container

    @Override
    public int getContainerSize() {
        return MAX_SLOTS;
    }

    @Override
    public boolean isEmpty() {
        for (ItemStack s : items) {
            if (!s.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public ItemStack getItem(int slot) {
        return items.get(slot);
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        ItemStack r = ContainerHelper.removeItem(items, slot, amount);
        if (!r.isEmpty()) {
            setChanged();
        }
        return r;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        return ContainerHelper.takeItem(items, slot);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        items.set(slot, stack);
        stack.limitSize(getMaxStackSize(stack));
        setChanged();
    }

    @Override
    public int getMaxStackSize() {
        return 1;
    }

    @Override
    public boolean stillValid(Player player) {
        return Container.stillValidBlockEntity(this, player);
    }

    @Override
    public void clearContent() {
        items.clear();
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return slot < slots() && stack.getItem() instanceof FilamentSpoolItem;
    }

    @Override
    public int[] getSlotsForFace(Direction side) {
        return ALL;
    }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction dir) {
        return dir != Direction.DOWN && canPlaceItem(slot, stack) && items.get(slot).isEmpty();
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction dir) {
        // hoppers below take spools out once they are fully dry
        return dir == Direction.DOWN && FilamentSpoolItem.moisture(stack) == 0;
    }

    @Override
    public Component getDisplayName() {
        return getBlockState().getBlock().getName();
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
        return new DryerMenu(containerId, inventory, this, data);
    }
}
