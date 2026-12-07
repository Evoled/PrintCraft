package com.evoled.printcraft.common.block;

import com.evoled.printcraft.common.energy.EnergyBuffer;
import com.evoled.printcraft.common.energy.PowerAcceptor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** Inventory + energy buffer plumbing shared by the grinder and extruder. */
public abstract class MachineBlockEntity extends BlockEntity implements WorldlyContainer, MenuProvider, PowerAcceptor {
    protected NonNullList<ItemStack> items;
    protected final EnergyBuffer energy;

    protected MachineBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, int size, long capacity) {
        super(type, pos, state);
        this.items = NonNullList.withSize(size, ItemStack.EMPTY);
        this.energy = new EnergyBuffer(capacity, 400, this::setChanged);
    }

    public EnergyBuffer energyBuffer() {
        return energy;
    }

    @Override
    public long acceptEnergy(long amount, boolean simulate) {
        return energy.insert(amount, simulate);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ContainerHelper.saveAllItems(tag, items, registries);
        tag.putLong("Energy", energy.amount());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        items = NonNullList.withSize(items.size(), ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, items, registries);
        energy.set(tag.getLong("Energy"));
    }

    @Override
    public int getContainerSize() {
        return items.size();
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
    public boolean stillValid(Player player) {
        return Container.stillValidBlockEntity(this, player);
    }

    @Override
    public void clearContent() {
        items.clear();
    }

    @Override
    public Component getDisplayName() {
        return getBlockState().getBlock().getName();
    }

    /** Adds a stack to an output slot if it fits; returns false if not. */
    protected boolean output(int slot, ItemStack stack) {
        ItemStack out = items.get(slot);
        if (out.isEmpty()) {
            items.set(slot, stack.copy());
            return true;
        }
        if (ItemStack.isSameItemSameComponents(out, stack) && out.getCount() + stack.getCount() <= out.getMaxStackSize()) {
            out.grow(stack.getCount());
            return true;
        }
        return false;
    }

    protected boolean canOutput(int slot, ItemStack stack) {
        ItemStack out = items.get(slot);
        return out.isEmpty() || ItemStack.isSameItemSameComponents(out, stack)
                && out.getCount() + stack.getCount() <= out.getMaxStackSize();
    }
}
