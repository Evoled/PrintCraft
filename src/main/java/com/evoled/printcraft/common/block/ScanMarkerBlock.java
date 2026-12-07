package com.evoled.printcraft.common.block;

import com.evoled.printcraft.common.ModContent;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * Scan Marker: a little laser tripod. Place two at opposite corners of something you want to scan;
 * they draw the box between them, and a 3D Scanner within {@link #RANGE} blocks can scan it in Area mode.
 */
public class ScanMarkerBlock extends BaseEntityBlock {
    public static final MapCodec<ScanMarkerBlock> CODEC = simpleCodec(ScanMarkerBlock::new);
    /** How far a scanner (and a partner marker) can be. */
    public static final int RANGE = 32;
    private static final VoxelShape SHAPE = Shapes.box(5 / 16.0, 0, 5 / 16.0, 11 / 16.0, 10 / 16.0, 11 / 16.0);

    public ScanMarkerBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    /** Sneak + right-click with an empty hand: pick this marker to link to an Area Scanner. */
    @Override
    protected net.minecraft.world.InteractionResult useWithoutItem(BlockState state, net.minecraft.world.level.Level level,
                                                                   BlockPos pos, net.minecraft.world.entity.player.Player player,
                                                                   net.minecraft.world.phys.BlockHitResult hit) {
        if (!level.isClientSide) {
            AreaScannerBlockEntity.PENDING_LINKS.put(player.getUUID(), pos.immutable());
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable("printcraft.marker.picked"), true);
            level.playSound(null, pos, net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_HIT,
                    net.minecraft.sounds.SoundSource.BLOCKS, 1.0f, 1.8f);
        }
        return net.minecraft.world.InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Placing a marker links it to the nearest Area Scanner in range that still needs one. */
    @Override
    public void setPlacedBy(net.minecraft.world.level.Level level, BlockPos pos, BlockState state,
                            @Nullable net.minecraft.world.entity.LivingEntity placer, net.minecraft.world.item.ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level.isClientSide) {
            return;
        }
        AreaScannerBlockEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (BlockEntity be : AreaScannerBlockEntity.blockEntitiesNear(level, pos, AreaScannerBlockEntity.LINK_RANGE)) {
            if (be instanceof AreaScannerBlockEntity a && a.area() == null) {
                double d = a.getBlockPos().distSqr(pos);
                if (d < bestD) {
                    bestD = d;
                    best = a;
                }
            }
        }
        if (best != null) {
            String msg = best.link(pos);
            if (placer instanceof net.minecraft.world.entity.player.Player p) {
                p.displayClientMessage(net.minecraft.network.chat.Component.literal("Area Scanner at " + best.getBlockPos().toShortString()
                        + ": " + msg), true);
            }
        }
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new Entity(pos, state);
    }

    /** Marker block entity: lets clients find markers quickly; the renderer caches its partner here. */
    public static class Entity extends BlockEntity {
        public long clientPartner = Long.MIN_VALUE;
        public long clientPartnerCheck;

        public Entity(BlockPos pos, BlockState state) {
            super(ModContent.SCAN_MARKER_BE, pos, state);
        }

    }
}
