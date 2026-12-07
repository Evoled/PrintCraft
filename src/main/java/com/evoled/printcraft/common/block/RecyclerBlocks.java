package com.evoled.printcraft.common.block;

import com.evoled.printcraft.common.ModContent;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** The two recycling machines' blocks. */
public final class RecyclerBlocks {
    private RecyclerBlocks() {
    }

    /** Shreds plastic scrap (and unwanted prints) into pellets. */
    public static class Grinder extends MachineBlock {
        public static final MapCodec<Grinder> CODEC = simpleCodec(Grinder::new);

        public Grinder(Properties properties) {
            super(properties);
        }

        @Override
        protected MapCodec<? extends BaseEntityBlock> codec() {
            return CODEC;
        }

        @Nullable
        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new GrinderBlockEntity(pos, state);
        }

        @Nullable
        @Override
        public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
            return level.isClientSide ? null : createTickerHelper(type, ModContent.GRINDER_BE, GrinderBlockEntity::serverTick);
        }
    }

    /** Melts pellets and winds new filament onto an empty spool. */
    public static class Extruder extends MachineBlock {
        public static final MapCodec<Extruder> CODEC = simpleCodec(Extruder::new);

        public Extruder(Properties properties) {
            super(properties);
        }

        @Override
        protected MapCodec<? extends BaseEntityBlock> codec() {
            return CODEC;
        }

        @Nullable
        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new ExtruderBlockEntity(pos, state);
        }

        @Nullable
        @Override
        public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
            return level.isClientSide ? null : createTickerHelper(type, ModContent.EXTRUDER_BE, ExtruderBlockEntity::serverTick);
        }
    }
}
