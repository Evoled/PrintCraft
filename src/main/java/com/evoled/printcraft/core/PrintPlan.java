package com.evoled.printcraft.core;

import java.util.Arrays;

/**
 * Turns a voxel model into the order the nozzle visits voxels, the way a slicer would:
 * layer by layer from the plate up, grouped by tool inside each layer (continuing with the
 * tool that finished the previous layer to save a swap), with serpentine rows.
 * The order is deterministic, so server and client compute identical plans from the same model.
 * Support voxels ({@link Supports}) print with their tool, in the same pass as the model.
 */
public final class PrintPlan {
    private PrintPlan() {
    }

    public static int[] buildOrder(int res, byte[] voxels) {
        int filled = 0;
        for (byte b : voxels) {
            if (b != 0) {
                filled++;
            }
        }
        int[] order = new int[filled];
        int n = 0;
        int lastTool = -1;
        boolean[] present = new boolean[GcodeParser.MAX_TOOLS];
        for (int y = 0; y < res; y++) {
            Arrays.fill(present, false);
            int base = y * res * res;
            for (int i = 0; i < res * res; i++) {
                byte b = voxels[base + i];
                if (b != 0) {
                    present[Supports.tool(b)] = true;
                }
            }
            // tool order for this layer: last tool first, then ascending
            int[] toolOrder = new int[GcodeParser.MAX_TOOLS];
            int k = 0;
            if (lastTool >= 0 && present[lastTool]) {
                toolOrder[k++] = lastTool;
            }
            for (int t = 0; t < GcodeParser.MAX_TOOLS; t++) {
                if (present[t] && t != lastTool) {
                    toolOrder[k++] = t;
                }
            }
            for (int ti = 0; ti < k; ti++) {
                int tool = toolOrder[ti];

                for (int z = 0; z < res; z++) {
                    boolean forward = ((z + y) & 1) == 0;
                    for (int xi = 0; xi < res; xi++) {
                        int x = forward ? xi : res - 1 - xi;
                        int idx = base + z * res + x;
                        if (voxels[idx] != 0 && Supports.tool(voxels[idx]) == tool) {
                            order[n++] = idx;
                        }
                    }
                }
                lastTool = tool;
            }
        }
        return order;
    }

    /** Number of tool changes the plan needs. */
    public static int countToolChanges(int[] order, byte[] voxels) {
        int changes = 0;
        int last = -1;
        for (int idx : order) {
            int t = Supports.tool(voxels[idx]);
            if (last != -1 && t != last) {
                changes++;
            }
            last = t;
        }
        return changes;
    }
}
