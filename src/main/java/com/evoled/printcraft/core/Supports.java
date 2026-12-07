package com.evoled.printcraft.core;

/**
 * Overhangs and support material, worked out from the voxels the way a slicer would.
 * <p>
 * A voxel is an <b>overhang</b> when nothing is under it and nothing is under any of its four side
 * neighbours either: it's steeper than 45 degrees and would be printed onto thin air. Each overhang
 * gets a column of support underneath, down to the plate or to the model below.
 * <p>
 * In the print voxels, support uses the overhang's own tool (same filament) with
 * {@link #SUPPORT_FLAG} added: value = {@code tool + 1 + 8}. {@link #tool(int)} turns any print voxel
 * back into its tool. Support is printed sparse, so each voxel costs {@link #GRAMS} of a normal one
 * and goes {@link #TIME} as long, and it's snapped off when the part comes off the bed.
 */
public final class Supports {
    /** Added to a voxel value to mark it as support. */
    public static final int SUPPORT_FLAG = 8;
    /** Sparse support: filament per voxel, compared to a solid voxel. */
    public static final double GRAMS = 0.35;
    /** Sparse support: time per voxel, compared to a solid voxel. */
    public static final double TIME = 0.4;

    private Supports() {
    }

    /** The tool (0-7) of a print voxel, model or support. */
    public static int tool(int value) {
        return (value - 1) & 7;
    }

    public static boolean isSupport(int value) {
        return value > SUPPORT_FLAG;
    }

    /** True if the filled voxel at index i would print onto thin air. */
    public static boolean isOverhang(byte[] v, int res, int i) {
        int layer = res * res;
        if (v[i] == 0 || i < layer) {
            return false; // empty, or sitting on the plate
        }
        int x = i % res, z = (i / res) % res;
        int below = i - layer;
        if (v[below] != 0) {
            return false;
        }
        return (x <= 0 || v[below - 1] == 0) && (x >= res - 1 || v[below + 1] == 0)
                && (z <= 0 || v[below - res] == 0) && (z >= res - 1 || v[below + res] == 0);
    }

    /** Overhanging voxels per layer (index = layer). */
    public static int[] overhangsPerLayer(byte[] v, int res) {
        int[] out = new int[res];
        for (int i = res * res; i < v.length; i++) {
            if (isOverhang(v, res, i)) {
                out[i / (res * res)]++;
            }
        }
        return out;
    }

    /**
     * The voxels to print: the model plus support columns under every overhang. Returns the model's
     * own array if nothing needs support.
     */
    public static byte[] withSupports(byte[] v, int res) {
        int layer = res * res;
        byte[] out = null;
        for (int i = layer; i < v.length; i++) {
            if (!isOverhang(v, res, i)) {
                continue;
            }
            byte support = (byte) (tool(v[i]) + 1 + SUPPORT_FLAG);
            for (int j = i - layer; j >= 0 && v[j] == 0; j -= layer) {
                if (out == null) {
                    out = v.clone();
                }
                out[j] = support;
            }
        }
        return out == null ? v : out;
    }

    /** Number of support voxels in print voxels. */
    public static int count(byte[] printVoxels) {
        int n = 0;
        for (byte b : printVoxels) {
            if (isSupport(b)) {
                n++;
            }
        }
        return n;
    }
}
