package com.evoled.printcraft.common.block;

import com.evoled.printcraft.common.ModContent;
import com.mojang.serialization.MapCodec;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * A battery bank: stores energy from generators and panels and feeds it out to printers on the same
 * cable run when they need it (at night, between fuel loads). The Creative Battery never runs dry
 * and is only in the creative menu. The charge shows on the front as 0-4 lit bars.
 */
public class BatteryBlock extends BaseEntityBlock implements com.evoled.printcraft.common.energy.PowerConnectable {
    public static final IntegerProperty CHARGE = IntegerProperty.create("charge", 0, 4);

    private final boolean creative;
    private final MapCodec<BatteryBlock> codec;

    public BatteryBlock(Properties properties, boolean creative) {
        super(properties);
        this.creative = creative;
        this.codec = simpleCodec(p -> new BatteryBlock(p, creative));
        registerDefaultState(stateDefinition.any().setValue(CHARGE, creative ? 4 : 0));
    }

    public boolean creative() {
        return creative;
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return codec;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(CHARGE);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BatteryBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, ModContent.BATTERY_BE, BatteryBlockEntity::serverTick);
    }

    /** Right-click: how full is it? */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof BatteryBlockEntity b) {
            player.displayClientMessage(creative
                    ? Component.translatable("printcraft.battery.creative_status")
                    : Component.translatable("printcraft.battery.status", com.evoled.printcraft.common.energy.EnergyBuffer.format(b.energy()),
                    com.evoled.printcraft.common.energy.EnergyBuffer.format(BatteryBlockEntity.CAPACITY), b.percent()), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof BatteryBlockEntity b ? Math.round(b.percent() * 15 / 100f) : 0;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        if (creative) {
            tooltip.add(Component.translatable("tooltip.printcraft.battery.creative").withStyle(ChatFormatting.LIGHT_PURPLE));
            return;
        }
        Long stored = stack.get(ModContent.STORED_ENERGY);
        tooltip.add(Component.translatable("tooltip.printcraft.battery.capacity",
                com.evoled.printcraft.common.energy.EnergyBuffer.format(stored == null ? 0 : stored),
                com.evoled.printcraft.common.energy.EnergyBuffer.format(BatteryBlockEntity.CAPACITY)).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.printcraft.battery.hint").withStyle(ChatFormatting.DARK_GRAY));
    }
}
