package com.evoled.printcraft.common.block;

import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.energy.EnergyBuffer;
import com.evoled.printcraft.common.energy.PowerSource;
import com.evoled.printcraft.common.menu.GeneratorMenu;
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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** Combustion generator: furnace fuel in, electricity out to all six neighbours. */
public class GeneratorBlockEntity extends BlockEntity implements WorldlyContainer, MenuProvider {
    public static final int OUTPUT_PER_TICK = 40;
    public static final int PUSH_PER_SIDE = 400;
    public static final long CAPACITY = 40_000;
    private static final int[] SLOTS = {0};

    private NonNullList<ItemStack> items = NonNullList.withSize(1, ItemStack.EMPTY);
    private final EnergyBuffer energy = new EnergyBuffer(CAPACITY, Long.MAX_VALUE, this::setChanged);
    private int burnTime;
    private int burnTimeMax;

    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> burnTimeMax <= 0 ? 0 : burnTime * 1000 / burnTimeMax;
                case 1 -> (int) (energy.fraction() * 1000);
                case 2 -> (int) Math.min(Short.MAX_VALUE, energy.amount() / 10);
                case 3 -> burnTime > 0 ? 1 : 0;
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {
        }

        @Override
        public int getCount() {
            return 4;
        }
    };

    public GeneratorBlockEntity(BlockPos pos, BlockState state) {
        super(ModContent.GENERATOR_BE, pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, GeneratorBlockEntity be) {
        be.tick(level, pos, state);
    }

    private void tick(Level level, BlockPos pos, BlockState state) {
        boolean wasLit = burnTime > 0;
        if (burnTime <= 0 && energy.amount() < energy.capacity() - OUTPUT_PER_TICK) {
            ItemStack fuel = items.get(0);
            int value = fuel.isEmpty() ? 0 : AbstractFurnaceBlockEntity.getFuel().getOrDefault(fuel.getItem(), 0);
            if (value > 0) {
                burnTime = burnTimeMax = value;
                Item item = fuel.getItem();
                fuel.shrink(1);
                if (fuel.isEmpty() && item.hasCraftingRemainingItem() && item.getCraftingRemainingItem() != null) {
                    items.set(0, new ItemStack(item.getCraftingRemainingItem()));
                }
                setChanged();
            }
        }
        if (burnTime > 0) {
            burnTime--;
            energy.insert(OUTPUT_PER_TICK, false);
        }
        PowerSource.pushToNeighbours(level, pos, energy, PUSH_PER_SIDE);
        boolean lit = burnTime > 0;
        if (lit != wasLit && state.getValue(GeneratorBlock.LIT) != lit) {
            level.setBlock(pos, state.setValue(GeneratorBlock.LIT, lit), 3);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ContainerHelper.saveAllItems(tag, items, registries);
        tag.putLong("Energy", energy.amount());
        tag.putInt("Burn", burnTime);
        tag.putInt("BurnMax", burnTimeMax);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        items = NonNullList.withSize(1, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, items, registries);
        energy.set(tag.getLong("Energy"));
        burnTime = tag.getInt("Burn");
        burnTimeMax = tag.getInt("BurnMax");
    }

    // ---------------------------------------------------------------- container

    @Override
    public int getContainerSize() {
        return 1;
    }

    @Override
    public boolean isEmpty() {
        return items.get(0).isEmpty();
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
    public boolean stillValid(Player player) {
        return Container.stillValidBlockEntity(this, player);
    }

    @Override
    public void clearContent() {
        items.clear();
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return AbstractFurnaceBlockEntity.isFuel(stack);
    }

    @Override
    public int[] getSlotsForFace(Direction side) {
        return SLOTS;
    }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction dir) {
        return canPlaceItem(slot, stack);
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction dir) {
        return !AbstractFurnaceBlockEntity.isFuel(stack); // empty buckets only
    }

    @Override
    public Component getDisplayName() {
        return getBlockState().getBlock().getName();
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
        return new GeneratorMenu(containerId, inventory, this, data);
    }
}
