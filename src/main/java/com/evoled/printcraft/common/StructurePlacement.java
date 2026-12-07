package com.evoled.printcraft.common;

import com.evoled.printcraft.common.component.PrintedModelData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Where each block of a Printed Structure goes. The structure stands on the block you click, its
 * front row nearest you, centred left-to-right, and runs away from you. Same layout the gantry printed
 * it in (model +Z faced the printer's front), so it looks the way it did under the gantry.
 */
public final class StructurePlacement {
    private StructurePlacement() {
    }

    /** Filled-voxel bounds {minX, minY, minZ, maxX, maxY, maxZ}, or null if empty. */
    public static int[] bounds(PrintedModelData data) {
        int r = data.resolution();
        byte[] v = data.voxels();
        int minX = r, minY = r, minZ = r, maxX = -1, maxY = -1, maxZ = -1;
        for (int i = 0; i < v.length; i++) {
            if (v[i] != 0) {
                int x = i % r, z = (i / r) % r, y = i / (r * r);
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
                minZ = Math.min(minZ, z);
                maxZ = Math.max(maxZ, z);
            }
        }
        return maxX < 0 ? null : new int[]{minX, minY, minZ, maxX, maxY, maxZ};
    }

    /** The block position of voxel (x, y, z), for a structure placed at {@code origin} facing away along {@code f}. */
    public static BlockPos voxelPos(int[] b, BlockPos origin, Direction f, int x, int y, int z) {
        Direction right = f.getClockWise();
        int cx = (b[0] + b[3]) / 2;
        return origin.relative(right, x - cx).relative(f, b[5] - z).above(y - b[1]);
    }

    /** Size {width, depth, height} in blocks. */
    public static int[] size(int[] b) {
        return new int[]{b[3] - b[0] + 1, b[5] - b[2] + 1, b[4] - b[1] + 1};
    }

    /** Blocks a structure leaves alone: storage and other block entities, and anything unbreakable. */
    public static boolean protectedBlock(BlockGetter level, BlockPos pos, BlockState state) {
        return state.hasBlockEntity() || state.getDestroySpeed(level, pos) < 0;
    }

    /** Model rotation about Y (degrees, Minecraft's YP) that lines the model up with {@code f}. */
    public static float yRotation(Direction f) {
        return 180f - f.toYRot();
    }
}
