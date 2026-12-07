package com.evoled.printcraft.common.block;

import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.PrinterTier;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Containers;
import com.evoled.printcraft.common.item.ColorMixerItem;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.ChatFormatting;
import net.minecraft.world.item.Item;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class PrinterBlock extends BaseEntityBlock implements com.evoled.printcraft.common.energy.PowerConnectable {
    /** The side the printer's front (screen, open side) faces. */
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    /** Powered and working: the screen and lights are up, so the printer casts a little light around it. */
    public static final net.minecraft.world.level.block.state.properties.BooleanProperty LIT =
            net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

    private final PrinterTier tier;
    private final MapCodec<PrinterBlock> codec;

    public PrinterBlock(Properties properties, PrinterTier tier) {
        super(properties);
        this.tier = tier;
        this.codec = simpleCodec(p -> new PrinterBlock(p, tier));
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH).setValue(LIT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LIT);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        if (tier.isDelta()) {
            // a Delta needs its whole frame free: 1x1x4, or 3x3x5 for the XL
            Level level = context.getLevel();
            for (BlockPos p : PrinterFrameBlock.framePositions(tier, context.getClickedPos())) {
                if (level.isOutsideBuildHeight(p) || !level.getBlockState(p).canBeReplaced(context)) {
                    if (context.getPlayer() != null && !level.isClientSide) {
                        context.getPlayer().displayClientMessage(Component.translatable("printcraft.delta.no_room",
                                tier.frameRadius() * 2 + 1, tier.frameRadius() * 2 + 1, tier.frameHeight()), true);
                    }
                    return null;
                }
            }
        }
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable net.minecraft.world.entity.LivingEntity placer,
                            ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (tier.isDelta() && !level.isClientSide) {
            for (BlockPos p : PrinterFrameBlock.framePositions(tier, pos)) {
                level.setBlock(p, ModContent.PRINTER_FRAME.defaultBlockState(), 3);
            }
        }
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    public PrinterTier tier() {
        return tier;
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return codec;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PrinterBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, ModContent.PRINTER_BE, PrinterBlockEntity::serverTick);
    }

    /** Right-click with a Colour Mixer to fit it to the toolhead. */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        if (stack.is(ModContent.GANTRY_FOOT.asItem()) && level.getBlockEntity(pos) instanceof PrinterBlockEntity big
                && big.tier().worldPrinter()) {
            // Create-style: click the controller with feet in hand to place every missing foot
            if (!level.isClientSide) {
                int placed = 0;
                boolean blocked = false;
                for (BlockPos foot : big.gantryFeet()) {
                    if (level.getBlockState(foot).is(ModContent.GANTRY_FOOT)) {
                        continue;
                    }
                    if (!level.getBlockState(foot).canBeReplaced() || (stack.isEmpty() && !player.getAbilities().instabuild)) {
                        blocked = true;
                        continue;
                    }
                    level.setBlock(foot, ModContent.GANTRY_FOOT.defaultBlockState(), 3);
                    stack.consume(1, player);
                    placed++;
                }
                if (placed > 0) {
                    level.playSound(null, pos, SoundEvents.NETHERITE_BLOCK_PLACE, SoundSource.BLOCKS, 0.8f, 1.1f);
                }
                player.displayClientMessage(Component.translatable(blocked ? "printcraft.gantry.blocked"
                        : placed > 0 ? "printcraft.gantry.placed" : "printcraft.gantry.complete", placed), true);
                big.setChanged();
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (stack.is(ModContent.GANTRY_MONITOR) && level.getBlockEntity(pos) instanceof PrinterBlockEntity mounted) {
            // mount the Gantry Monitor on a Large-Format printer
            if (!level.isClientSide) {
                if (!mounted.tier().worldPrinter()) {
                    player.displayClientMessage(Component.translatable("printcraft.gantry_monitor.only_gantry"), true);
                } else if (mounted.attachGantryMonitor()) {
                    stack.consume(1, player);
                    level.playSound(null, pos, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 0.8f, 1.2f);
                    player.displayClientMessage(Component.translatable("printcraft.gantry_monitor.mounted"), true);
                } else {
                    player.displayClientMessage(Component.literal(mounted.lastMessage()), true);
                }
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (stack.is(ModContent.GLUE_STICK) && level.getBlockEntity(pos) instanceof PrinterBlockEntity glued) {
            if (!level.isClientSide) {
                if (glued.applyGlue()) {
                    stack.hurtAndBreak(1, player, net.minecraft.world.entity.LivingEntity.getSlotForHand(hand));
                    level.playSound(null, pos, SoundEvents.HONEY_BLOCK_PLACE, SoundSource.BLOCKS, 0.7f, 1.4f);
                    player.displayClientMessage(Component.translatable("printcraft.glue.applied"), true);
                } else {
                    player.displayClientMessage(Component.translatable("printcraft.glue.no_plate"), true);
                }
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (stack.getItem() instanceof com.evoled.printcraft.common.item.ScraperItem
                && level.getBlockEntity(pos) instanceof PrinterBlockEntity scraped) {
            // pop the part (or the failed print's mess) off the bed
            if (!level.isClientSide) {
                if (scraped.takeFromBed(player)) {
                    stack.hurtAndBreak(1, player, net.minecraft.world.entity.LivingEntity.getSlotForHand(hand));
                    level.playSound(null, pos, SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.BLOCKS, 0.6f, 1.6f);
                } else {
                    player.displayClientMessage(Component.translatable("printcraft.bed.clear"), true);
                }
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (!(stack.getItem() instanceof ColorMixerItem) || !(level.getBlockEntity(pos) instanceof PrinterBlockEntity printer)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide) {
            if (!tier.supportsAms) {
                player.displayClientMessage(Component.translatable("printcraft.mixer.needs_ams")
                        .withStyle(ChatFormatting.RED), true);
            } else if (printer.hasMixer()) {
                player.displayClientMessage(Component.translatable("printcraft.mixer.already"), true);
            } else if (printer.installMixer()) {
                stack.consume(1, player);
                level.playSound(null, pos, SoundEvents.SMITHING_TABLE_USE, SoundSource.BLOCKS, 0.8f, 1.3f);
                level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.0f, 1.2f);
                if (level instanceof ServerLevel sl) {
                    sl.sendParticles(ParticleTypes.WAX_ON, pos.getX() + 0.5, pos.getY() + 0.9, pos.getZ() + 0.5,
                            12, 0.3, 0.2, 0.3, 0.02);
                }
                player.displayClientMessage(Component.translatable("printcraft.mixer.installed")
                        .withStyle(ChatFormatting.LIGHT_PURPLE), true);
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof PrinterBlockEntity printer) {
            if (player.isShiftKeyDown() && printer.bedOccupied()) {
                // sneak + empty hand: take the finished part (or the mess) off the bed
                printer.takeFromBedByHand(player);
                return InteractionResult.SUCCESS;
            }
            if (player.isShiftKeyDown() && printer.builtInMixer()) {
                player.displayClientMessage(Component.translatable("printcraft.mixer.built_in"), true);
                return InteractionResult.SUCCESS;
            }
            if (player.isShiftKeyDown() && printer.hasMixer()) {
                // sneak + empty hand: take the mixer back off
                if (printer.removeMixer()) {
                    ItemStack mixerItem = new ItemStack(ModContent.COLOR_MIXER);
                    if (!player.getInventory().add(mixerItem)) {
                        player.drop(mixerItem, false);
                    }
                    level.playSound(null, pos, SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, 0.8f, 1.0f);
                } else {
                    player.displayClientMessage(Component.translatable("printcraft.mixer.busy"), true);
                }
                return InteractionResult.SUCCESS;
            }
            player.openMenu(printer);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && tier.isDelta() && !level.isClientSide) {
            // take the invisible frame down with the controller
            for (BlockPos p : PrinterFrameBlock.framePositions(tier, pos)) {
                if (PrinterFrameBlock.isFrame(level.getBlockState(p))) {
                    level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                }
            }
        }
        if (!state.is(newState.getBlock())) {
            if (level.getBlockEntity(pos) instanceof PrinterBlockEntity printer) {
                Containers.dropContents(level, pos, printer);
                Containers.dropContents(level, pos, printer.monitor);
                if (!printer.antenna().isEmpty()) {
                    Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, printer.antenna().copy());
                }
                if (printer.gantryMonitor()) {
                    Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                            new ItemStack(ModContent.GANTRY_MONITOR));
                }
                if (printer.hasMixer() && !printer.builtInMixer()) {
                    Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                            new ItemStack(ModContent.COLOR_MIXER));
                }
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof PrinterBlockEntity printer) {
            return printer.comparatorSignal();
        }
        return 0;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.printcraft.printer.resolution", tier.maxResolution, tier.maxResolution,
                tier.maxResolution).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.printcraft.printer.max_temp", tier.maxNozzleTemp).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.printcraft.printer.speed", String.format("%.2f", tier.voxelsPerTick * 20))
                .withStyle(ChatFormatting.GRAY));
        if (tier.isDelta()) {
            tooltip.add(Component.translatable("tooltip.printcraft.printer.built_in_mixer").withStyle(ChatFormatting.LIGHT_PURPLE));
            tooltip.add(Component.translatable("tooltip.printcraft.printer.delta", tier.buildBlocks(),
                    tier.frameRadius() * 2 + 1, tier.frameRadius() * 2 + 1, tier.frameHeight()).withStyle(ChatFormatting.GOLD));
        }
        if (tier.heads > 1) {
            tooltip.add(Component.translatable("tooltip.printcraft.printer.heads", tier.heads).withStyle(ChatFormatting.AQUA));
        }
        if (tier.maxAms > 1) {
            tooltip.add(Component.translatable("tooltip.printcraft.printer.ams_multi", tier.maxAms, tier.maxAms * 4)
                    .withStyle(ChatFormatting.AQUA));
        } else if (tier.supportsAms) {
            tooltip.add(Component.translatable("tooltip.printcraft.printer.ams").withStyle(ChatFormatting.AQUA));
        }
    }
}
