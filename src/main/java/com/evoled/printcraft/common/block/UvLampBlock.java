package com.evoled.printcraft.common.block;

import com.evoled.printcraft.common.Glow;
import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.component.GlowCharge;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;

/**
 * UV Lamp: a blacklight tube that mounts on any face. While on (right-click to switch, or a redstone
 * signal turns it off) it charges every glow-in-the-dark print, printed block and dropped glow item in
 * front of it - and the glow prints held by players standing in its light.
 */
public class UvLampBlock extends BaseEntityBlock {
    public static final MapCodec<UvLampBlock> CODEC = simpleCodec(UvLampBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    /** How far the blacklight reaches, in blocks. */
    public static final int RANGE = 7;
    private static final Map<Direction, VoxelShape> SHAPES = new EnumMap<>(Direction.class);

    static {
        SHAPES.put(Direction.UP, box(2, 0, 5, 14, 3, 11));
        SHAPES.put(Direction.DOWN, box(2, 13, 5, 14, 16, 11));
        SHAPES.put(Direction.NORTH, box(2, 5, 13, 14, 11, 16));
        SHAPES.put(Direction.SOUTH, box(2, 5, 0, 14, 11, 3));
        SHAPES.put(Direction.WEST, box(13, 5, 2, 16, 11, 14));
        SHAPES.put(Direction.EAST, box(0, 5, 2, 3, 11, 14));
    }

    public UvLampBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.UP).setValue(LIT, true));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LIT);
    }

    /** Shines away from the face it was placed on. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getClickedFace())
                .setValue(LIT, !context.getLevel().hasNeighborSignal(context.getClickedPos()));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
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
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide) {
            boolean on = !state.getValue(LIT);
            level.setBlock(pos, state.setValue(LIT, on), 3);
            level.playSound(null, pos, SoundEvents.STONE_BUTTON_CLICK_ON, SoundSource.BLOCKS, 0.4f, on ? 1.6f : 1.2f);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** A redstone signal switches it off (like a light switch on the wall). */
    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
        if (!level.isClientSide) {
            boolean powered = level.hasNeighborSignal(pos);
            boolean wasPowered = level.getBlockEntity(pos) instanceof Entity e && e.powered;
            if (powered != wasPowered && level.getBlockEntity(pos) instanceof Entity e2) {
                e2.powered = powered;
                level.setBlock(pos, state.setValue(LIT, !powered), 3);
            }
        }
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new Entity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, ModContent.UV_LAMP_BE, (l, p, s, be) -> be.tick(l, p, s));
    }

    /** Ticks once a second while on, charging whatever glows in front of it. */
    public static class Entity extends BlockEntity {
        boolean powered;

        public Entity(BlockPos pos, BlockState state) {
            super(ModContent.UV_LAMP_BE, pos, state);
        }

        void tick(Level level, BlockPos pos, BlockState state) {
            if (!state.getValue(LIT) || (level.getGameTime() + pos.asLong()) % 20 != 0) {
                return;
            }
            Direction f = state.getValue(FACING);
            for (BlockPos p : BlockPos.betweenClosed(pos.offset(-RANGE, -RANGE, -RANGE), pos.offset(RANGE, RANGE, RANGE))) {
                int dx = p.getX() - pos.getX(), dy = p.getY() - pos.getY(), dz = p.getZ() - pos.getZ();
                // only in front of the tube, and within a ball
                if (dx * f.getStepX() + dy * f.getStepY() + dz * f.getStepZ() < 0 || dx * dx + dy * dy + dz * dz > RANGE * RANGE) {
                    continue;
                }
                Glow.uvCharge(level, p);
            }
            AABB area = new AABB(pos).inflate(RANGE);
            long now = level.getGameTime();
            for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, area, e -> Glow.glowingItem(e.getItem()))) {
                ItemStack copy = item.getItem().copy();
                if (Glow.chargeItem(copy, GlowCharge.FULL, now)) {
                    item.setItem(copy);
                }
            }
            for (Player player : level.getEntitiesOfClass(Player.class, area)) {
                Glow.chargeItem(player.getMainHandItem(), GlowCharge.FULL, now);
                Glow.chargeItem(player.getOffhandItem(), GlowCharge.FULL, now);
            }
        }
    }
}
