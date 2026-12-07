package com.evoled.printcraft.common.block;

import com.evoled.printcraft.common.FloppyFiles;
import com.evoled.printcraft.common.ModContent;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The Gantry Monitor as it stands on its pole above a Large-Format printer's controller. Drawn by the
 * printer's renderer (it rises out of the printer when mounted); this block is what you touch:
 * <ul>
 *   <li>right-click: the monitor's control screen (camera feeds of the build, controls, side screen);</li>
 *   <li>sneak + right-click with a CC wireless modem or a PrintCraft Antenna: fit it on top;</li>
 *   <li>sneak + right-click a port with a Flash Drive or floppy: plug it into that port (see {@link #sneakUse});</li>
 *   <li>sneak + right-click the cradle on the right with a pocket computer or PrintCraft Phone: dock it;</li>
 *   <li>sneak + right-click a port or the cradle with an empty hand: take out what's there;</li>
 *   <li>break it: the monitor drops, with anything plugged in.</li>
 * </ul>
 */
public class GantryMonitorBlock extends Block {
    public static final MapCodec<GantryMonitorBlock> CODEC = simpleCodec(GantryMonitorBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    /** Where the three ports sit across the screen, and the cradle, as offsets from the centre. */
    public static final float[] PORT_OFFSETS = {-0.24f, 0f, 0.24f};
    public static final float CRADLE_OFFSET = 0.43f;
    /** Opens the monitor's control screen for the printer at this position (client; set by the client layer). */
    public static java.util.function.Consumer<BlockPos> openMonitor = p -> {
    };

    public GantryMonitorBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE; // the printer draws it
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        // pole, plus the screen and cradle, thin front to back
        Direction facing = state.getValue(FACING);
        VoxelShape pole = Shapes.box(0.44, 0, 0.44, 0.56, 0.4, 0.56);
        VoxelShape screen = facing.getAxis() == Direction.Axis.Z
                ? Shapes.box(0.02, 0.33, 0.38, 0.98, 1.0, 0.62)
                : Shapes.box(0.38, 0.33, 0.02, 0.62, 1.0, 0.98);
        return Shapes.or(pole, screen);
    }

    /** The printer this monitor belongs to (the controller below), or null. */
    public static PrinterBlockEntity printer(BlockGetter level, BlockPos pos) {
        return level.getBlockEntity(pos.below()) instanceof PrinterBlockEntity p && p.gantryMonitor() ? p : null;
    }

    /** Which slot a hit points at: 0-2 a port, 3 the cradle. */
    private static int slotAt(BlockState state, BlockPos pos, Vec3 hit) {
        Direction side = state.getValue(FACING).getClockWise(); // the screen's "right" as you face it
        double s = (hit.x - pos.getX() - 0.5) * side.getStepX() + (hit.z - pos.getZ() - 0.5) * side.getStepZ();
        // seen from the front the screen's right is the facing's counter-clockwise; flip to match the renderer
        s = -s;
        if (s > (PORT_OFFSETS[2] + CRADLE_OFFSET) / 2) {
            return PrinterBlockEntity.DOCK_SLOT;
        }
        int best = 0;
        for (int i = 1; i < PORT_OFFSETS.length; i++) {
            if (Math.abs(s - PORT_OFFSETS[i]) < Math.abs(s - PORT_OFFSETS[best])) {
                best = i;
            }
        }
        return best;
    }

    /**
     * Sneak + right-click with a drive, floppy, pocket computer or phone. Minecraft doesn't pass sneaking
     * clicks with an item to the block, so the loader layer calls this from its use-block event.
     */
    public static InteractionResult sneakUse(Level level, BlockPos pos, BlockState state, Player player, ItemStack stack,
                                             Vec3 hit) {
        PrinterBlockEntity printer = printer(level, pos);
        if (printer != null && PrinterBlockEntity.isAntenna(stack)) {
            // a wireless adapter goes on top of the monitor
            if (!level.isClientSide) {
                if (printer.attachAntenna(stack)) {
                    stack.shrink(1);
                    level.playSound(null, pos, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 0.8f, 0.8f);
                }
                player.displayClientMessage(Component.literal(printer.lastMessage()), true);
            }
            return InteractionResult.SUCCESS;
        }
        boolean media = FloppyFiles.isMedia(stack);
        boolean pocket = PrinterBlockEntity.isDockable(stack);
        if (printer == null || (!media && !pocket)) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        int slot = pocket ? PrinterBlockEntity.DOCK_SLOT : slotAt(state, pos, hit);
        if (media && slot == PrinterBlockEntity.DOCK_SLOT) {
            slot = 0;
        }
        if (media && !printer.monitor.getItem(slot).isEmpty()) {
            // that port's taken: the next free one
            for (int i = 0; i < PrinterBlockEntity.MONITOR_PORTS; i++) {
                if (printer.monitor.getItem(i).isEmpty()) {
                    slot = i;
                    break;
                }
            }
        }
        if (!printer.monitor.getItem(slot).isEmpty()) {
            player.displayClientMessage(Component.translatable(pocket ? "printcraft.monitor.dock_busy"
                    : "printcraft.monitor.ports_full"), true);
        } else {
            printer.monitor.setItem(slot, stack.split(1));
            level.playSound(null, pos, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 0.7f, pocket ? 1.0f : 1.5f);
            player.displayClientMessage(Component.translatable(pocket ? "printcraft.monitor.docked"
                    : "printcraft.monitor.plugged", slot + 1), true);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        // not sneaking: an item in hand still opens the printer's screen
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        PrinterBlockEntity printer = printer(level, pos);
        if (printer == null) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            if (player.isShiftKeyDown()) {
                // take out whatever is in the port (or cradle) you're pointing at
                int slot = slotAt(state, pos, hit.getLocation());
                ItemStack out = printer.monitor.removeItem(slot, 1);
                if (!out.isEmpty()) {
                    out.remove(ModContent.FLOPPY_NAMES);
                    if (!player.getInventory().add(out)) {
                        player.drop(out, false);
                    }
                    printer.monitor.setChanged();
                    level.playSound(null, pos, SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, 0.7f, 1.2f);
                }
            }
        } else if (!player.isShiftKeyDown()) {
            // the monitor's own control screen: camera feeds and controls
            openMonitor.accept(pos.below());
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !level.isClientSide) {
            PrinterBlockEntity printer = printer(level, pos);
            if (printer != null) {
                printer.detachGantryMonitor(); // drops the monitor and what's plugged in
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor,
                                     net.minecraft.world.level.LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        // no printer under it any more: it goes too
        if (direction == Direction.DOWN && !(neighbor.getBlock() instanceof PrinterBlock)) {
            return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        }
        return state;
    }
}
