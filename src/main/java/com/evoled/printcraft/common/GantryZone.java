package com.evoled.printcraft.common;

import com.evoled.printcraft.common.block.PrinterBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Marking out a custom build zone: put four Gantry Feet at the corners of a rectangle (same height),
 * then sneak + right-click any of them. The feet are found, the nearest Large-Format printer takes the
 * zone, and it prints the biggest square that fits between them.
 */
public final class GantryZone {
    /** How far apart feet may be (the build is at most 64 across). */
    private static final int MAX_SPAN = 66;
    /** How far the printer may be from the zone. */
    private static final int PRINTER_RANGE = 24;

    private GantryZone() {
    }

    /** Sneak + right-click on a foot. Returns true if it handled the click. */
    public static boolean locate(Level level, BlockPos clicked, Player player) {
        if (level.isClientSide) {
            return true;
        }
        BlockPos[] rect = findRectangle(level, clicked);
        if (rect == null) {
            player.displayClientMessage(Component.translatable("printcraft.zone.no_rectangle"), true);
            return true;
        }
        PrinterBlockEntity printer = nearestGantry(level, rect);
        if (printer == null) {
            player.displayClientMessage(Component.translatable("printcraft.zone.no_printer", PRINTER_RANGE), true);
            return true;
        }
        String msg = printer.setCustomZone(rect);
        player.displayClientMessage(Component.literal(msg), true);
        level.playSound(null, clicked, SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.BLOCKS, 0.8f, 1.4f);
        return true;
    }

    /** The smallest rectangle of four feet (same height) with the clicked one at a corner, or null. */
    private static BlockPos[] findRectangle(Level level, BlockPos a) {
        BlockPos[] best = null;
        long bestArea = Long.MAX_VALUE;
        for (Direction dx : new Direction[]{Direction.EAST, Direction.WEST}) {
            for (int i = 2; i <= MAX_SPAN; i++) {
                BlockPos b = a.relative(dx, i);
                if (!isFoot(level, b)) {
                    continue;
                }
                for (Direction dz : new Direction[]{Direction.SOUTH, Direction.NORTH}) {
                    for (int j = 2; j <= MAX_SPAN; j++) {
                        BlockPos c = a.relative(dz, j);
                        if (!isFoot(level, c) || !isFoot(level, b.relative(dz, j))) {
                            continue;
                        }
                        long area = (long) i * j;
                        if (area < bestArea) {
                            bestArea = area;
                            best = new BlockPos[]{a, b, c, b.relative(dz, j)};
                        }
                        break; // the nearest foot this way is the corner
                    }
                }
                break; // the nearest foot this way is the corner
            }
        }
        return best;
    }

    private static boolean isFoot(Level level, BlockPos p) {
        return level.isLoaded(p) && level.getBlockState(p).is(ModContent.GANTRY_FOOT);
    }

    /** The nearest Large-Format printer to the zone (within range of its edge). */
    private static PrinterBlockEntity nearestGantry(Level level, BlockPos[] rect) {
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE, y = rect[0].getY();
        for (BlockPos p : rect) {
            minX = Math.min(minX, p.getX());
            maxX = Math.max(maxX, p.getX());
            minZ = Math.min(minZ, p.getZ());
            maxZ = Math.max(maxZ, p.getZ());
        }
        double cx = (minX + maxX) / 2.0, cz = (minZ + maxZ) / 2.0;
        PrinterBlockEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (int chX = (minX - PRINTER_RANGE) >> 4; chX <= (maxX + PRINTER_RANGE) >> 4; chX++) {
            for (int chZ = (minZ - PRINTER_RANGE) >> 4; chZ <= (maxZ + PRINTER_RANGE) >> 4; chZ++) {
                if (!level.hasChunk(chX, chZ)) {
                    continue;
                }
                LevelChunk chunk = level.getChunk(chX, chZ);
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (!(be instanceof PrinterBlockEntity p) || !p.tier().worldPrinter()) {
                        continue;
                    }
                    BlockPos pp = p.getBlockPos();
                    if (pp.getX() < minX - PRINTER_RANGE || pp.getX() > maxX + PRINTER_RANGE || pp.getZ() < minZ - PRINTER_RANGE
                            || pp.getZ() > maxZ + PRINTER_RANGE || Math.abs(pp.getY() - y) > 16) {
                        continue;
                    }
                    double d = Math.hypot(pp.getX() - cx, pp.getZ() - cz);
                    if (d < bestD) {
                        bestD = d;
                        best = p;
                    }
                }
            }
        }
        return best;
    }
}
