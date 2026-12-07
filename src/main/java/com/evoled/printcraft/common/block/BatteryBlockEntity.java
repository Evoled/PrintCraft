package com.evoled.printcraft.common.block;

import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.energy.EnergyBuffer;
import com.evoled.printcraft.common.energy.PowerAcceptor;
import com.evoled.printcraft.common.energy.PowerSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Battery storage: takes energy from generators, panels and cables (up to 2 kE/t), and pushes it out
 * to printers and machines on its cable run (up to 2 kE/t per side) - but never into another battery,
 * so banks of them don't pass energy back and forth. Keeps its charge when broken.
 * The Creative Battery is always full and never runs down.
 */
public class BatteryBlockEntity extends BlockEntity implements PowerAcceptor {
    public static final long CAPACITY = 1_000_000;
    public static final long IO_PER_TICK = 2_000;

    private final EnergyBuffer energy = new EnergyBuffer(CAPACITY, IO_PER_TICK, this::setChanged);

    public BatteryBlockEntity(BlockPos pos, BlockState state) {
        super(ModContent.BATTERY_BE, pos, state);
    }

    public boolean creative() {
        return getBlockState().getBlock() instanceof BatteryBlock b && b.creative();
    }

    public long energy() {
        return creative() ? CAPACITY : energy.amount();
    }

    public int percent() {
        return (int) (energy() * 100 / CAPACITY);
    }

    public EnergyBuffer energyBuffer() {
        return energy;
    }

    @Override
    public long acceptEnergy(long amount, boolean simulate) {
        return creative() ? 0 : energy.insert(amount, simulate);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, BatteryBlockEntity be) {
        if (be.creative()) {
            be.energy.set(CAPACITY); // bottomless
        }
        PowerSource.pushToNeighbours(level, pos, be.energy, IO_PER_TICK, t -> !(t instanceof BatteryBlockEntity));
        if (be.creative()) {
            be.energy.set(CAPACITY);
        }
        int charge = be.creative() ? 4 : be.energy.amount() <= 0 ? 0 : (int) Math.min(4, 1 + be.energy.amount() * 4 / (CAPACITY + 1));
        if (state.getValue(BatteryBlock.CHARGE) != charge) {
            level.setBlock(pos, state.setValue(BatteryBlock.CHARGE, charge), 3);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putLong("Energy", energy.amount());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        energy.set(tag.getLong("Energy"));
    }

    // keeps its charge when broken and placed again
    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        Long stored = input.get(ModContent.STORED_ENERGY);
        if (stored != null) {
            energy.set(stored);
        }
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder builder) {
        super.collectImplicitComponents(builder);
        if (!creative() && energy.amount() > 0) {
            builder.set(ModContent.STORED_ENERGY, energy.amount());
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void removeComponentsFromTag(CompoundTag tag) {
        tag.remove("Energy");
    }
}
