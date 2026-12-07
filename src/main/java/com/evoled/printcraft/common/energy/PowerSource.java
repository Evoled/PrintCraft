package com.evoled.printcraft.common.energy;

import com.evoled.printcraft.common.block.CableBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Helper for generators: push energy into neighbouring acceptors and cable networks. */
public final class PowerSource {
    /** Max cable blocks walked when looking for consumers on a network. */
    public static final int MAX_CABLES = 2048;

    /**
     * Optional hook set by the loader layer to push into other mods' energy storages
     * (e.g. Tech Reborn machines). Args: (level, neighbour pos, side of the neighbour, amount) -> accepted.
     */
    public static ForeignPush foreignPush = null;

    @FunctionalInterface
    public interface ForeignPush {
        long push(Level level, BlockPos pos, Direction side, long amount);
    }

    private PowerSource() {
    }

    /** Pushes up to maxPerTarget into each neighbour (or each consumer on an attached cable run). */
    public static long pushToNeighbours(Level level, BlockPos pos, EnergyBuffer buffer, long maxPerTarget) {
        return pushToNeighbours(level, pos, buffer, maxPerTarget, be -> true);
    }

    /** As above, only into block entities {@code allow} accepts (batteries don't feed other batteries). */
    public static long pushToNeighbours(Level level, BlockPos pos, EnergyBuffer buffer, long maxPerTarget,
                                        java.util.function.Predicate<BlockEntity> allow) {
        long total = 0;
        Set<BlockPos> visitedCables = null;
        for (Direction d : Direction.values()) {
            if (buffer.amount() <= 0) {
                break;
            }
            BlockPos np = pos.relative(d);
            if (level.getBlockState(np).getBlock() instanceof CableBlock) {
                if (visitedCables == null) {
                    visitedCables = new HashSet<>();
                }
                if (visitedCables.contains(np)) {
                    continue; // same network reached from another side
                }
                for (Target t : findTargets(level, np, pos, visitedCables)) {
                    if (buffer.amount() <= 0) {
                        break;
                    }
                    total += offer(level, t.pos, t.side, buffer, maxPerTarget, allow);
                }
            } else {
                total += offer(level, np, d.getOpposite(), buffer, maxPerTarget, allow);
            }
        }
        return total;
    }

    private static long offer(Level level, BlockPos target, Direction side, EnergyBuffer buffer, long max,
                              java.util.function.Predicate<BlockEntity> allow) {
        target = com.evoled.printcraft.common.block.PrinterFrameBlock.powerTarget(level, target); // Delta frames feed the controller
        long offer = Math.min(max, buffer.amount());
        if (offer <= 0) {
            return 0;
        }
        BlockEntity be = level.getBlockEntity(target);
        if (be != null && !allow.test(be)) {
            return 0;
        }
        long accepted = 0;
        if (be instanceof PowerAcceptor acceptor) {
            accepted = acceptor.acceptEnergy(offer, false);
        } else if (foreignPush != null && be != null) {
            accepted = foreignPush.push(level, target, side, offer);
        }
        if (accepted > 0) {
            buffer.extract(accepted);
        }
        return accepted;
    }

    private record Target(BlockPos pos, Direction side) {
    }

    /** Walks a cable run and returns every non-cable block entity touching it (except the source). */
    private static List<Target> findTargets(Level level, BlockPos start, BlockPos source, Set<BlockPos> visited) {
        List<Target> targets = new ArrayList<>();
        Set<BlockPos> seenTargets = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(start);
        visited.add(start);
        while (!queue.isEmpty() && visited.size() <= MAX_CABLES) {
            BlockPos cable = queue.poll();
            // cable bundles also link diagonally: over an edge, or up a block's side to one on top
            for (BlockPos edge : com.evoled.printcraft.common.block.FloorCableBlock.edgeLinks(level, cable)) {
                if (!edge.equals(source) && visited.add(edge)) {
                    queue.add(edge);
                }
            }
            for (Direction d : Direction.values()) {
                BlockPos n = cable.relative(d);
                if (n.equals(source)) {
                    continue;
                }
                if (level.getBlockState(n).getBlock() instanceof CableBlock) {
                    if (visited.add(n)) {
                        queue.add(n);
                    }
                } else {
                    // a Delta's invisible frame passes power on to the printer controller
                    BlockPos t = com.evoled.printcraft.common.block.PrinterFrameBlock.powerTarget(level, n);
                    if (level.getBlockEntity(t) != null && seenTargets.add(t)) {
                        targets.add(new Target(t, d.getOpposite()));
                    }
                }
            }
        }
        return targets;
    }
}
