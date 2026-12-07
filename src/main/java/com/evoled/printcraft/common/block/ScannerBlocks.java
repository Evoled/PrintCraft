package com.evoled.printcraft.common.block;

import com.evoled.printcraft.common.ModContent;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/** The 3D scanner block: a turntable platform with a scanning head. Mobs can stand on it. */
public final class ScannerBlocks {
    private ScannerBlocks() {
    }

    public static class Scanner extends MachineBlock {
        public static final MapCodec<Scanner> CODEC = simpleCodec(Scanner::new);
        private static final VoxelShape SHAPE = Shapes.box(0, 0, 0, 1, 6 / 16.0, 1);

        public Scanner(Properties properties) {
            super(properties);
        }

        @Override
        protected MapCodec<? extends BaseEntityBlock> codec() {
            return CODEC;
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return SHAPE;
        }

        @Nullable
        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new ScannerBlockEntity(pos, state);
        }

        @Override
        protected net.minecraft.world.ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack stack, BlockState state,
                                                                      Level level, BlockPos pos,
                                                                      net.minecraft.world.entity.player.Player player,
                                                                      net.minecraft.world.InteractionHand hand,
                                                                      net.minecraft.world.phys.BlockHitResult hit) {
            if (stack.is(ModContent.ENTITY_UPGRADE)) {
                return fitUpgrade(stack, level, pos, player);
            }
            return super.useItemOn(stack, state, level, pos, player, hand, hit);
        }

        @Nullable
        @Override
        public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
            return level.isClientSide ? null : createTickerHelper(type, ModContent.SCANNER_BE, ScannerBlockEntity::serverTick);
        }
    }

    /** Right-click the desktop scanner with an Entity Scan Upgrade to fit it. */
    public static net.minecraft.world.ItemInteractionResult fitUpgrade(net.minecraft.world.item.ItemStack stack, Level level,
                                                                     BlockPos pos, net.minecraft.world.entity.player.Player player) {
        if (level.getBlockEntity(pos) instanceof ScannerBlockEntity be) {
            if (!level.isClientSide) {
                if (be.installEntityUpgrade()) {
                    stack.consume(1, player);
                    level.playSound(null, pos, net.minecraft.sounds.SoundEvents.SMITHING_TABLE_USE,
                            net.minecraft.sounds.SoundSource.BLOCKS, 0.8f, 1.4f);
                    player.displayClientMessage(net.minecraft.network.chat.Component.translatable(be.isAreaScanner()
                            ? "printcraft.scan.upgrade_fitted_area" : "printcraft.scan.upgrade_fitted"), true);
                } else {
                    player.displayClientMessage(net.minecraft.network.chat.Component.translatable("printcraft.scan.upgrade_already"), true);
                }
            }
            return net.minecraft.world.ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    /**
     * The Area Scanner: a lidar tower. Link two Scan Markers to it (sneak-click a marker, then sneak-click
     * the scanner); it scans everything between them, live.
     */
    public static class AreaScanner extends MachineBlock {
        public static final MapCodec<AreaScanner> CODEC = simpleCodec(AreaScanner::new);
        private static final VoxelShape SHAPE = Shapes.or(Shapes.box(0, 0, 0, 1, 4 / 16.0, 1),
                Shapes.box(5 / 16.0, 4 / 16.0, 5 / 16.0, 11 / 16.0, 1, 11 / 16.0));

        public AreaScanner(Properties properties) {
            super(properties);
        }

        @Override
        protected MapCodec<? extends BaseEntityBlock> codec() {
            return CODEC;
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return SHAPE;
        }

        @Nullable
        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new AreaScannerBlockEntity(pos, state);
        }

        @Nullable
        @Override
        public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
            return level.isClientSide ? null : createTickerHelper(type, ModContent.AREA_SCANNER_BE, ScannerBlockEntity::serverTick);
        }

        @Override
        protected net.minecraft.world.ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack stack, BlockState state,
                                                                    Level level, BlockPos pos,
                                                                    net.minecraft.world.entity.player.Player player,
                                                                    net.minecraft.world.InteractionHand hand,
                                                                    net.minecraft.world.phys.BlockHitResult hit) {
            if (stack.is(ModContent.ENTITY_UPGRADE)) {
                return fitUpgrade(stack, level, pos, player);
            }
            if (stack.is(ModContent.SCAN_MARKER.asItem()) && level.getBlockEntity(pos) instanceof AreaScannerBlockEntity be) {
                // clicking the scanner with markers in hand: link the nearest markers already placed
                if (!level.isClientSide) {
                    player.displayClientMessage(net.minecraft.network.chat.Component.literal(be.autoLink()), true);
                }
                return net.minecraft.world.ItemInteractionResult.sidedSuccess(level.isClientSide);
            }
            return super.useItemOn(stack, state, level, pos, player, hand, hit);
        }

        @Override
        protected net.minecraft.world.InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                                       net.minecraft.world.entity.player.Player player,
                                                                       net.minecraft.world.phys.BlockHitResult hit) {
            boolean pending = AreaScannerBlockEntity.PENDING_LINKS.containsKey(player.getUUID());
            if ((player.isShiftKeyDown() || pending) && level.getBlockEntity(pos) instanceof AreaScannerBlockEntity be) {
                if (!level.isClientSide) {
                    BlockPos marker = AreaScannerBlockEntity.PENDING_LINKS.remove(player.getUUID());
                    String msg = marker == null
                            ? "Linked markers: " + be.markers().size() + "/2. Right-click a Scan Marker, then this scanner."
                            : be.link(marker);
                    player.displayClientMessage(net.minecraft.network.chat.Component.literal(msg), true);
                    if (marker != null) {
                        level.playSound(null, pos, net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME,
                                net.minecraft.sounds.SoundSource.BLOCKS, 1.0f, 1.5f);
                    }
                }
                return net.minecraft.world.InteractionResult.sidedSuccess(level.isClientSide);
            }
            return super.useWithoutItem(state, level, pos, player, hit);
        }
    }
}
