package com.evoled.printcraft.common.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Vector3f;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/**
 * A loose bundle of power cables stuck to a surface: the floor, a wall or a ceiling. It runs along
 * that surface to neighbouring cables and machines, curves round corners and knots up at junctions.
 * Where two surfaces meet it carries on round the corner: it wraps over an outside edge (the top of a
 * block to its side) and climbs an inside corner (the floor up a wall). You can walk through it.
 * <p>
 * Connections are stored in the bundle's own frame: {@link #N}, {@link #E}, {@link #S}, {@link #W} are
 * the directions along its surface as they'd be for a bundle lying on the floor, turned with the
 * surface. That keeps the block-state count small and lets one set of piece models serve all six
 * surfaces. It is a {@link CableBlock} as far as the power network is concerned.
 */
public class FloorCableBlock extends CableBlock {
    public static final MapCodec<FloorCableBlock> CODEC = simpleCodec(FloorCableBlock::new);
    /** The surface the bundle is stuck to (DOWN = lying on the floor). */
    public static final DirectionProperty FACE = DirectionProperty.create("face");
    public static final EnumProperty<Link> N = EnumProperty.create("n", Link.class);
    public static final EnumProperty<Link> E = EnumProperty.create("e", Link.class);
    public static final EnumProperty<Link> S = EnumProperty.create("s", Link.class);
    public static final EnumProperty<Link> W = EnumProperty.create("w", Link.class);
    private static final EnumProperty<Link>[] LINKS = linkProps();
    /** Climbing off the surface: up an inside corner (n/e/s/w, local) or a stem straight out. */
    public static final EnumProperty<Bend> BEND = EnumProperty.create("bend", Bend.class);
    /** Set when the bundle was told to climb a wall (clicked again on that wall): keeps the climb. */
    public static final BooleanProperty CLIMB = BooleanProperty.create("climb");

    private static final double T = 2.5 / 16.0;
    private static final Map<Direction, VoxelShape> SHAPES = new EnumMap<>(Direction.class);
    /** The six surfaces' rotations (as the blockstate applies them: x first, then y). */
    private static final Map<Direction, int[]> ROT = new EnumMap<>(Direction.class);
    /** World direction of each local direction (n, e, s, w) for each surface. */
    private static final Map<Direction, Direction[]> LOCAL = new EnumMap<>(Direction.class);

    static {
        SHAPES.put(Direction.DOWN, Shapes.box(0, 0, 0, 1, T, 1));
        SHAPES.put(Direction.UP, Shapes.box(0, 1 - T, 0, 1, 1, 1));
        SHAPES.put(Direction.NORTH, Shapes.box(0, 0, 0, 1, 1, T));
        SHAPES.put(Direction.SOUTH, Shapes.box(0, 0, 1 - T, 1, 1, 1));
        SHAPES.put(Direction.WEST, Shapes.box(0, 0, 0, T, 1, 1));
        SHAPES.put(Direction.EAST, Shapes.box(1 - T, 0, 0, 1, 1, 1));
        ROT.put(Direction.DOWN, new int[]{0, 0});
        ROT.put(Direction.UP, new int[]{180, 0});
        ROT.put(Direction.NORTH, new int[]{270, 0});
        ROT.put(Direction.EAST, new int[]{270, 90});
        ROT.put(Direction.SOUTH, new int[]{270, 180});
        ROT.put(Direction.WEST, new int[]{270, 270});
        Direction[] floor = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
        for (Direction face : Direction.values()) {
            Direction[] w = new Direction[4];
            for (int i = 0; i < 4; i++) {
                w[i] = turn(floor[i], ROT.get(face));
            }
            LOCAL.put(face, w);
        }
    }

    public enum Link implements StringRepresentable {
        /** Not connected. */
        NONE,
        /** Connected along the surface. */
        SIDE,
        /** Connected round an outside edge to a bundle on the next face of the same block (draws the elbow). */
        WRAP;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public enum Bend implements StringRepresentable {
        NONE, N, E, S, W, STEM;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }

        static Bend local(int i) {
            return values()[1 + i];
        }
    }

    @SuppressWarnings("unchecked")
    private static EnumProperty<Link>[] linkProps() {
        return new EnumProperty[]{N, E, S, W};
    }

    /** Rotates a direction the way a blockstate variant rotates its model (x, then y). */
    private static Direction turn(Direction d, int[] rot) {
        Vector3f v = new Vector3f(d.getStepX(), d.getStepY(), d.getStepZ());
        v.rotateX((float) Math.toRadians(-rot[0]));
        v.rotateY((float) Math.toRadians(-rot[1]));
        return Direction.getNearest(v.x, v.y, v.z);
    }

    /** Which local direction (0 n, 1 e, 2 s, 3 w) a world direction is on this surface, or -1. */
    private static int localIndex(Direction face, Direction world) {
        Direction[] w = LOCAL.get(face);
        for (int i = 0; i < 4; i++) {
            if (w[i] == world) {
                return i;
            }
        }
        return -1;
    }

    public FloorCableBlock(Properties properties) {
        super(properties);
        BlockState s = stateDefinition.any().setValue(FACE, Direction.DOWN).setValue(BEND, Bend.NONE).setValue(CLIMB, false);
        for (EnumProperty<Link> p : LINKS) {
            s = s.setValue(p, Link.NONE);
        }
        registerDefaultState(s);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        // not the boxed cable's six sides: a bundle stores its links in its own frame
        builder.add(FACE, N, E, S, W, BEND, CLIMB);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction face = context.getClickedFace().getOpposite();
        BlockState here = context.getLevel().getBlockState(context.getClickedPos());
        if (here.getBlock() instanceof FloorCableBlock && face.getAxis() != here.getValue(FACE).getAxis()) {
            // clicked a wall beside a bundle that already lies here: make it climb that wall
            int i = localIndex(here.getValue(FACE), face);
            if (i >= 0) {
                return connect(here.setValue(CLIMB, true).setValue(BEND, Bend.local(i)), context.getLevel(),
                        context.getClickedPos());
            }
        }
        BlockState s = defaultBlockState().setValue(FACE, face);
        if (!canSurvive(s, context.getLevel(), context.getClickedPos())) {
            s = defaultBlockState().setValue(FACE, Direction.DOWN);
            if (!canSurvive(s, context.getLevel(), context.getClickedPos())) {
                return null;
            }
        }
        return connect(s, context.getLevel(), context.getClickedPos());
    }

    /** Another bundle on a different surface of this space: let it in, so this one climbs to it. */
    @Override
    protected boolean canBeReplaced(BlockState state, BlockPlaceContext context) {
        if (context.getItemInHand().getItem() instanceof net.minecraft.world.item.BlockItem bi && bi.getBlock() == this) {
            Direction face = context.getClickedFace().getOpposite();
            return face.getAxis() != state.getValue(FACE).getAxis() && !state.getValue(CLIMB)
                    && context.getLevel().getBlockState(context.getClickedPos().relative(face))
                    .isFaceSturdy(context.getLevel(), context.getClickedPos().relative(face), face.getOpposite());
        }
        return false;
    }

    /** Works out every link and the climb for a bundle on its surface. */
    private BlockState connect(BlockState s, BlockGetter level, BlockPos pos) {
        Direction face = s.getValue(FACE);
        Direction[] w = LOCAL.get(face);
        for (int i = 0; i < 4; i++) {
            Direction d = w[i];
            BlockPos np = pos.relative(d);
            BlockState n = level.getBlockState(np);
            Link link = Link.NONE;
            if (connectsTo(n)) {
                link = Link.SIDE;
            } else if (!n.isSolidRender(level, np)) {
                // round the outside edge: a bundle stuck to the next face of the block we're on
                BlockState round = level.getBlockState(np.relative(face));
                if (round.getBlock() instanceof FloorCableBlock && round.getValue(FACE) == d.getOpposite()) {
                    // only one of the pair draws the elbow over the edge
                    link = face.ordinal() < d.getOpposite().ordinal() ? Link.WRAP : Link.SIDE;
                } else if (round.getBlock() instanceof FloorCableBlock && round.getValue(FACE) == face
                        && climbDir(round) == d.getOpposite()) {
                    // a bundle at the foot of this block climbing up its side: meet it over the edge
                    link = Link.WRAP;
                }
            }
            s = s.setValue(LINKS[i], link);
        }
        // off the surface
        Direction away = face.getOpposite();
        BlockState n = level.getBlockState(pos.relative(away));
        Bend bend = Bend.NONE;
        if (n.getBlock() instanceof FloorCableBlock && n.getValue(FACE).getAxis() != face.getAxis()) {
            int i = localIndex(face, n.getValue(FACE));
            if (i >= 0) {
                bend = Bend.local(i); // climb the inside corner to the run on that wall
            }
        } else if (connectsTo(n) && !(n.getBlock() instanceof FloorCableBlock)) {
            bend = Bend.STEM;
        }
        if (bend == Bend.NONE && s.getValue(CLIMB)) {
            bend = s.getValue(BEND); // told to climb: keep going up that wall
        }
        if (bend == Bend.NONE) {
            // a bundle on top of the block beside this one: climb its side to reach it
            for (int i = 0; i < 4; i++) {
                BlockPos wall = pos.relative(w[i]);
                BlockState up = level.getBlockState(wall.relative(away));
                if (up.getBlock() instanceof FloorCableBlock && up.getValue(FACE) == face
                        && level.getBlockState(wall).isSolidRender(level, wall)
                        && !level.getBlockState(pos.relative(away)).isSolidRender(level, pos.relative(away))) {
                    bend = Bend.local(i);
                    break;
                }
            }
        }
        return s.setValue(BEND, bend);
    }

    /** The world direction a bundle climbs (up the side of the block beside it), or null. */
    @org.jetbrains.annotations.Nullable
    private static Direction climbDir(BlockState s) {
        Bend b = s.getValue(BEND);
        if (b == Bend.NONE || b == Bend.STEM) {
            return null;
        }
        return LOCAL.get(s.getValue(FACE))[b.ordinal() - 1];
    }

    /**
     * Bundles this one links to diagonally: round an outside edge, or up the side of a block to a
     * bundle on top of it. The power network follows these as well as the six neighbours.
     */
    public static java.util.List<BlockPos> edgeLinks(BlockGetter level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        java.util.List<BlockPos> out = new java.util.ArrayList<>();
        if (!(s.getBlock() instanceof FloorCableBlock)) {
            return out;
        }
        Direction face = s.getValue(FACE);
        Direction climb = climbDir(s);
        for (Direction d : LOCAL.get(face)) {
            BlockPos down = pos.relative(d).relative(face);
            BlockState a = level.getBlockState(down);
            if (a.getBlock() instanceof FloorCableBlock && !level.getBlockState(pos.relative(d)).isSolidRender(level, pos.relative(d))
                    && (a.getValue(FACE) == d.getOpposite() || (a.getValue(FACE) == face && climbDir(a) == d.getOpposite()))) {
                out.add(down);
            }
            BlockPos up = pos.relative(d).relative(face.getOpposite());
            BlockState b = level.getBlockState(up);
            if (climb == d && b.getBlock() instanceof FloorCableBlock && b.getValue(FACE) == face) {
                out.add(up);
            }
        }
        return out;
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState, LevelAccessor level,
                                     BlockPos pos, BlockPos neighborPos) {
        if (direction == state.getValue(FACE) && !canSurvive(state, level, pos)) {
            return Blocks.AIR.defaultBlockState();
        }
        return connect(state, level, pos);
    }

    /** Bundles round an outside edge are diagonal to each other, so tell the partner when one appears or goes. */
    private void refreshAroundEdges(net.minecraft.world.level.Level level, BlockPos pos, Direction face) {
        for (Direction d : LOCAL.get(face)) {
            // round the outside edge below, and up the side to a bundle on top of the next block
            for (BlockPos partner : new BlockPos[]{pos.relative(d).relative(face), pos.relative(d).relative(face.getOpposite())}) {
                BlockState ps = level.getBlockState(partner);
                if (ps.getBlock() instanceof FloorCableBlock fc) {
                    BlockState updated = fc.connect(ps, level, partner);
                    if (updated != ps) {
                        level.setBlock(partner, updated, 3);
                    }
                }
            }
        }
    }

    @Override
    protected void onPlace(BlockState state, net.minecraft.world.level.Level level, BlockPos pos, BlockState oldState,
                           boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!level.isClientSide && !oldState.is(this)) {
            refreshAroundEdges(level, pos, state.getValue(FACE));
        }
    }

    @Override
    protected void onRemove(BlockState state, net.minecraft.world.level.Level level, BlockPos pos, BlockState newState,
                            boolean movedByPiston) {
        super.onRemove(state, level, pos, newState, movedByPiston);
        if (!level.isClientSide && !newState.is(this)) {
            refreshAroundEdges(level, pos, state.getValue(FACE));
        }
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        Direction face = state.getValue(FACE);
        BlockPos on = pos.relative(face);
        return level.getBlockState(on).isFaceSturdy(level, on, face.getOpposite());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACE));
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }
}
