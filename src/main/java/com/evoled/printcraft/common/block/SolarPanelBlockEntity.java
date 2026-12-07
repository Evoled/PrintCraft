package com.evoled.printcraft.common.block;

import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.energy.EnergyBuffer;
import com.evoled.printcraft.common.energy.PowerSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Makes up to 12 E/t in full daylight with open sky (less in rain, none at night).
 * Connect several panels to a printer with power cables.
 */
public class SolarPanelBlockEntity extends BlockEntity {
    public static final int PEAK_OUTPUT = 12;
    private final EnergyBuffer energy = new EnergyBuffer(4_000, 200, this::setChanged);

    public SolarPanelBlockEntity(BlockPos pos, BlockState state) {
        super(ModContent.SOLAR_BE, pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, SolarPanelBlockEntity be) {
        if (level.isDay() && level.canSeeSky(pos.above())) {
            int out = level.isRaining() ? PEAK_OUTPUT / 3 : PEAK_OUTPUT;
            be.energy.insert(out, false);
        }
        PowerSource.pushToNeighbours(level, pos, be.energy, 200);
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
}
