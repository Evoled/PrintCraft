package com.evoled.printcraft.common.block;

import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.PrinterTier;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * The space a Delta printer takes up around and above its controller. Invisible (the printer's
 * renderer draws the towers, arms and bed), but solid, so nothing is placed inside the machine.
 * Clicks go to the controller, and breaking any part breaks the whole printer.
 */
public class PrinterFrameBlock extends Block implements com.evoled.printcraft.common.energy.PowerConnectable {
    public static final MapCodec<PrinterFrameBlock> CODEC = simpleCodec(PrinterFrameBlock::new);

    public PrinterFrameBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.block();
    }

    @Override
    protected VoxelShape getVisualShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    @Override
    protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return 1.0f;
    }

    /** All the frame positions of a printer whose controller is at {@code controller}. */
    public static java.util.List<BlockPos> framePositions(PrinterTier tier, BlockPos controller) {
        java.util.List<BlockPos> out = new java.util.ArrayList<>();
        int r = tier.frameRadius();
        for (int dy = 0; dy < tier.frameHeight(); dy++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (dx != 0 || dy != 0 || dz != 0) {
                        out.add(controller.offset(dx, dy, dz));
                    }
                }
            }
        }
        return out;
    }

    /** The printer at this position: the controller itself, or the one a frame block belongs to. */
    @Nullable
    public static PrinterBlockEntity printerAt(BlockGetter level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof PrinterBlockEntity p) {
            return p;
        }
        if (level.getBlockState(pos).getBlock() instanceof PrinterFrameBlock) {
            BlockPos c = controller(level, pos);
            if (c != null && level.getBlockEntity(c) instanceof PrinterBlockEntity p) {
                return p;
            }
        }
        return null;
    }

    /** Where power for this position really goes: a frame block passes it to its controller. */
    public static BlockPos powerTarget(BlockGetter level, BlockPos pos) {
        if (level.getBlockState(pos).getBlock() instanceof PrinterFrameBlock) {
            BlockPos c = controller(level, pos);
            if (c != null) {
                return c;
            }
        }
        return pos;
    }

    /** The printer controller this frame block belongs to, if it's still there. */
    @Nullable
    public static BlockPos controller(BlockGetter level, BlockPos frame) {
        for (int dy = 0; dy >= -5; dy--) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos c = frame.offset(dx, dy, dz);
                    if (level.getBlockState(c).getBlock() instanceof PrinterBlock pb && pb.tier().isDelta()
                            && framePositions(pb.tier(), c).contains(frame)) {
                        return c;
                    }
                }
            }
        }
        return null;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        BlockPos c = controller(level, pos);
        if (c == null) {
            return InteractionResult.PASS;
        }
        return level.getBlockState(c).useWithoutItem(level, player, hit.withPosition(c));
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        BlockPos c = controller(level, pos);
        if (c == null) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        return level.getBlockState(c).useItemOn(stack, level, player, hand, hit.withPosition(c));
    }

    /** Breaking any frame block breaks the printer (which drops itself and clears the rest of the frame). */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!level.isClientSide && !state.is(newState.getBlock())) {
            BlockPos c = controller(level, pos);
            if (c != null) {
                level.destroyBlock(c, true);
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        BlockPos c = controller(level, pos);
        return c == null ? ItemStack.EMPTY : new ItemStack(level.getBlockState(c).getBlock());
    }

    static boolean isFrame(BlockState s) {
        return s.is(ModContent.PRINTER_FRAME);
    }
}
