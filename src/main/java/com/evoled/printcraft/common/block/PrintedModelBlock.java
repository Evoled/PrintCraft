package com.evoled.printcraft.common.block;

import com.evoled.printcraft.common.ModContent;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * A finished print placed in the world. Rendered entirely by its block entity renderer. It turns to
 * face you when placed (16 directions, like a sign), and sneak + right-click with an empty hand turns
 * it a step further.
 */
public class PrintedModelBlock extends BaseEntityBlock {
    public static final MapCodec<PrintedModelBlock> CODEC = simpleCodec(PrintedModelBlock::new);
    public static final net.minecraft.world.level.block.state.properties.IntegerProperty ROTATION =
            net.minecraft.world.level.block.state.properties.BlockStateProperties.ROTATION_16;
    private static final VoxelShape FALLBACK = Shapes.box(0.25, 0, 0.25, 0.75, 0.5, 0.75);

    public PrintedModelBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(ROTATION, 0)
                .setValue(com.evoled.printcraft.common.Glow.PHOSPHOR, false).setValue(com.evoled.printcraft.common.Glow.GLOW, 0));
    }

    /** Glow-in-the-dark prints charge in the light and fade in the dark (on random ticks). */
    @Override
    protected boolean isRandomlyTicking(BlockState state) {
        return state.getValue(com.evoled.printcraft.common.Glow.PHOSPHOR);
    }

    @Override
    protected void randomTick(BlockState state, net.minecraft.server.level.ServerLevel level, BlockPos pos,
                              net.minecraft.util.RandomSource random) {
        com.evoled.printcraft.common.Glow.randomTick(state, level, pos, random);
    }

    /** A glow print keeps the charge the item had. */
    @Override
    public void setPlacedBy(net.minecraft.world.level.Level level, BlockPos pos, BlockState state,
                            @Nullable net.minecraft.world.entity.LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && com.evoled.printcraft.common.Glow.glowingItem(stack)) {
            level.setBlock(pos, state.setValue(com.evoled.printcraft.common.Glow.PHOSPHOR, true)
                    .setValue(com.evoled.printcraft.common.Glow.GLOW, com.evoled.printcraft.common.Glow.itemGlowState(stack, level.getGameTime())), 2);
        }
    }

    @Override
    protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<
            net.minecraft.world.level.block.Block, BlockState> builder) {
        builder.add(ROTATION, com.evoled.printcraft.common.Glow.PHOSPHOR, com.evoled.printcraft.common.Glow.GLOW);
    }

    /** Faces the player who places it. */
    @Override
    public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext context) {
        return defaultBlockState().setValue(ROTATION,
                net.minecraft.world.level.block.state.properties.RotationSegment.convertToSegment(context.getRotation() + 180f));
    }

    /** Sneak + right-click with an empty hand: turn it a sixteenth of a turn. */
    @Override
    protected net.minecraft.world.InteractionResult useWithoutItem(BlockState state, net.minecraft.world.level.Level level,
                                                                   BlockPos pos, net.minecraft.world.entity.player.Player player,
                                                                   net.minecraft.world.phys.BlockHitResult hit) {
        if (!player.isShiftKeyDown()) {
            return net.minecraft.world.InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            level.setBlock(pos, state.setValue(ROTATION, (state.getValue(ROTATION) + 1) & 15), 3);
            level.playSound(null, pos, net.minecraft.sounds.SoundEvents.ITEM_FRAME_ROTATE_ITEM,
                    net.minecraft.sounds.SoundSource.BLOCKS, 0.7f, 1.0f);
            if (level.getBlockEntity(pos) instanceof PrintedModelBlockEntity be) {
                be.setModel(be.model()); // new outline for the new angle
            }
        }
        return net.minecraft.world.InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected BlockState rotate(BlockState state, net.minecraft.world.level.block.Rotation rotation) {
        return state.setValue(ROTATION, rotation.rotate(state.getValue(ROTATION), 16));
    }

    @Override
    protected BlockState mirror(BlockState state, net.minecraft.world.level.block.Mirror mirror) {
        return state.setValue(ROTATION, mirror.mirror(state.getValue(ROTATION), 16));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PrintedModelBlockEntity(pos, state);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (level.getBlockEntity(pos) instanceof PrintedModelBlockEntity be) {
            VoxelShape s = be.shape();
            if (s != null) {
                return s;
            }
        }
        return FALLBACK;
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        ItemStack stack = new ItemStack(ModContent.PRINTED_MODEL_ITEM);
        if (level.getBlockEntity(pos) instanceof PrintedModelBlockEntity be && be.model() != null) {
            stack.set(ModContent.PRINTED_MODEL, be.model());
        }
        if (state.getValue(com.evoled.printcraft.common.Glow.PHOSPHOR) && level instanceof net.minecraft.world.level.Level l) {
            stack.set(ModContent.GLOW_CHARGE, com.evoled.printcraft.common.Glow.fromBlockState(state.getValue(com.evoled.printcraft.common.Glow.GLOW), l.getGameTime()));
        }
        return stack;
    }
}
