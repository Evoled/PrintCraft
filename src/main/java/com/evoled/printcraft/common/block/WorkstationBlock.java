package com.evoled.printcraft.common.block;

import com.evoled.printcraft.common.ModContent;

import com.evoled.printcraft.common.menu.WorkstationMenu;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import com.evoled.printcraft.common.item.FlashDriveItem;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * A computer running slicer software: open G-code, view the model in 3D, paint colours onto it and
 * send it to any printer within range. Comes as a desktop (monitor + tower) or a laptop.
 */
public class WorkstationBlock extends Block implements EntityBlock {
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    /** How far (blocks) a workstation can reach printers. */
    public static final int RANGE = 32;
    private static final VoxelShape LAPTOP = Shapes.box(2 / 16.0, 0, 3 / 16.0, 14 / 16.0, 7 / 16.0, 13 / 16.0);
    private static final VoxelShape DESKTOP = Shapes.box(0, 0, 2 / 16.0, 1, 15 / 16.0, 14 / 16.0);

    private final boolean laptop;
    private final MapCodec<WorkstationBlock> codec;

    public WorkstationBlock(Properties properties, boolean laptop) {
        super(properties);
        this.laptop = laptop;
        this.codec = simpleCodec(p -> new WorkstationBlock(p, laptop));
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return codec;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return laptop ? LAPTOP : DESKTOP;
    }

    @Nullable
    @Override
    protected MenuProvider getMenuProvider(BlockState state, Level level, BlockPos pos) {
        return new SimpleMenuProvider((id, inventory, player) -> new WorkstationMenu(id, inventory, pos),
                Component.translatable(getDescriptionId()));
    }

    @Override
    public void appendHoverText(ItemStack stack, net.minecraft.world.item.Item.TooltipContext context,
                                java.util.List<Component> tooltip, net.minecraft.world.item.TooltipFlag flag) {
        Integer storage = stack.get(ModContent.COMPUTER_ID);
        if (storage != null) {
            tooltip.add(Component.translatable("tooltip.printcraft.pc.storage", storage).withStyle(net.minecraft.ChatFormatting.AQUA));
        }
        java.util.List<com.evoled.printcraft.common.component.PrintedModelData> files = stack.get(ModContent.DRIVE_FILES);
        if (files != null && !files.isEmpty()) {
            tooltip.add(Component.translatable("tooltip.printcraft.pc.files", files.size(),
                    com.evoled.printcraft.common.component.DriveFiles.PC_CAPACITY).withStyle(net.minecraft.ChatFormatting.GRAY));
        }
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WorkstationBlockEntity(pos, state);
    }

    /** Right-click with a flash drive to plug it in. */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        if (stack.getItem() instanceof com.evoled.printcraft.common.item.ExportModuleItem) {
            if (level.getBlockEntity(pos) instanceof WorkstationBlockEntity ws && !level.isClientSide) {
                if (ws.installExportModule()) {
                    stack.consume(1, player);
                    level.playSound(null, pos, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 0.7f, 1.2f);
                    player.displayClientMessage(Component.translatable("printcraft.ws.export_installed"), true);
                } else {
                    player.displayClientMessage(Component.translatable("printcraft.ws.export_already"), true);
                }
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        boolean floppy = com.evoled.printcraft.common.FloppyFiles.isFloppy(stack);
        if (!(stack.getItem() instanceof FlashDriveItem) && !floppy) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.getBlockEntity(pos) instanceof WorkstationBlockEntity ws) {
            if (floppy && ws.isLaptop()) {
                if (!level.isClientSide) {
                    player.displayClientMessage(Component.translatable("printcraft.ws.laptop_floppy"), true);
                }
                return ItemInteractionResult.sidedSuccess(level.isClientSide);
            }
            if (!ws.drive().isEmpty()) {
                if (!level.isClientSide) {
                    player.displayClientMessage(Component.translatable("printcraft.ws.usb_busy"), true);
                }
                return ItemInteractionResult.sidedSuccess(level.isClientSide);
            }
            if (!level.isClientSide && ws.insert(stack)) {
                stack.consume(1, player);
                level.playSound(null, pos, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 0.7f, 1.6f);
                player.displayClientMessage(Component.translatable(floppy ? "printcraft.ws.floppy_in" : "printcraft.ws.usb_in"), true);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof WorkstationBlockEntity ws) {
            if (!ws.drive().isEmpty()) {
                Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, ws.eject());
            }
            if (ws.removeExportModule()) {
                Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                        new ItemStack(com.evoled.printcraft.common.ModContent.EXPORT_MODULE));
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide) {
            if (level.getBlockEntity(pos) instanceof WorkstationBlockEntity ws) {
                ws.ensureDevice();
                ws.refreshFloppies(); // pick up G-code written to the floppy from a CC computer
            }
            player.openMenu(state.getMenuProvider(level, pos));
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
