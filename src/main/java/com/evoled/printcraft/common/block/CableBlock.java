package com.evoled.printcraft.common.block;

import com.evoled.printcraft.common.energy.PowerConnectable;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Insulated power cable. Connects to other cables and to PrintCraft power blocks; generators and
 * solar panels push energy into a cable run and it is shared out to every printer/dryer on it.
 */
public class CableBlock extends Block {
    public static final MapCodec<CableBlock> CODEC = simpleCodec(CableBlock::new);
    public static final Map<Direction, BooleanProperty> PROPS = new EnumMap<>(Direction.class);

    static {
        PROPS.put(Direction.NORTH, BlockStateProperties.NORTH);
        PROPS.put(Direction.SOUTH, BlockStateProperties.SOUTH);
        PROPS.put(Direction.EAST, BlockStateProperties.EAST);
        PROPS.put(Direction.WEST, BlockStateProperties.WEST);
        PROPS.put(Direction.UP, BlockStateProperties.UP);
        PROPS.put(Direction.DOWN, BlockStateProperties.DOWN);
    }

    private static final double MIN = 5.5 / 16, MAX = 10.5 / 16;
    private static final VoxelShape CORE = Shapes.box(MIN, MIN, MIN, MAX, MAX, MAX);
    private static final Map<Direction, VoxelShape> ARMS = new EnumMap<>(Direction.class);

    static {
        ARMS.put(Direction.NORTH, Shapes.box(MIN, MIN, 0, MAX, MAX, MIN));
        ARMS.put(Direction.SOUTH, Shapes.box(MIN, MIN, MAX, MAX, MAX, 1));
        ARMS.put(Direction.WEST, Shapes.box(0, MIN, MIN, MIN, MAX, MAX));
        ARMS.put(Direction.EAST, Shapes.box(MAX, MIN, MIN, 1, MAX, MAX));
        ARMS.put(Direction.DOWN, Shapes.box(MIN, 0, MIN, MAX, MIN, MAX));
        ARMS.put(Direction.UP, Shapes.box(MIN, MAX, MIN, MAX, 1, MAX));
    }

    private final Map<BlockState, VoxelShape> shapes = new ConcurrentHashMap<>();

    public CableBlock(Properties properties) {
        super(properties);
        BlockState s = stateDefinition.any();
        for (BooleanProperty p : PROPS.values()) {
            if (s.hasProperty(p)) { // floor bundles keep their links their own way
                s = s.setValue(p, false);
            }
        }
        registerDefaultState(s);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PROPS.values().toArray(new BooleanProperty[0]));
    }

    public static boolean connectsTo(BlockState neighbour) {
        return neighbour.getBlock() instanceof CableBlock || neighbour.getBlock() instanceof PowerConnectable;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState s = defaultBlockState();
        BlockPos pos = context.getClickedPos();
        for (Direction d : Direction.values()) {
            s = s.setValue(PROPS.get(d), connectsTo(context.getLevel().getBlockState(pos.relative(d))));
        }
        return s;
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState, LevelAccessor level,
                                     BlockPos pos, BlockPos neighborPos) {
        return state.setValue(PROPS.get(direction), connectsTo(neighborState));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shapes.computeIfAbsent(state, st -> {
            VoxelShape shape = CORE;
            for (Direction d : Direction.values()) {
                if (st.getValue(PROPS.get(d))) {
                    shape = Shapes.or(shape, ARMS.get(d));
                }
            }
            return shape;
        });
    }
}
