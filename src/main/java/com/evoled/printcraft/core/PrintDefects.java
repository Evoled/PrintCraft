package com.evoled.printcraft.core;

import java.util.Random;

/**
 * Things that go wrong on real printers, and what they do to a printed part:
 * <ul>
 *   <li>{@link #STRINGING} - wet filament, too hot or a worn nozzle: thin hairs of plastic between parts
 *       of the model (drawn by the renderer, the voxels are unchanged);</li>
 *   <li>{@link #BLOBS} - a badly worn nozzle: lumps of plastic stuck to the surface;</li>
 *   <li>{@link #UNDER_EXTRUSION} - a nearly dead nozzle: holes where plastic didn't come out;</li>
 *   <li>{@link #LAYER_SHIFT} - Ludicrous speed skipping steps, or a curled-up overhang catching the nozzle:
 *       everything above one layer slides sideways;</li>
 *   <li>{@link #DROOP} - steep overhangs printed without supports: they sag down a layer or leave gaps.</li>
 * </ul>
 * Defects are seeded so the same print always looks the same.
 */
public final class PrintDefects {
    public static final int STRINGING = 1, BLOBS = 2, UNDER_EXTRUSION = 4, LAYER_SHIFT = 8, DROOP = 16;

    private PrintDefects() {
    }

    /**
     * Applies the shape-changing defects to a copy of the voxels.
     *
     * @param shiftLayer first layer that slid (LAYER_SHIFT), shiftX/shiftZ how far
     */
    public static byte[] apply(byte[] voxels, int res, int defects, long seed, int shiftLayer, int shiftX, int shiftZ) {
        byte[] out = voxels.clone();
        Random rnd = new Random(seed);
        if ((defects & DROOP) != 0) {
            // unsupported overhangs sag: most drop a layer, some don't stick at all
            Random droop = new Random(seed ^ 0x6A09E667L);
            int layer = res * res;
            for (int i = layer; i < voxels.length; i++) {
                if (!Supports.isOverhang(voxels, res, i)) {
                    continue;
                }
                double r = droop.nextDouble();
                if (r < 0.12) {
                    out[i] = 0;
                } else if (r < 0.65 && out[i - layer] == 0) {
                    out[i - layer] = out[i];
                    out[i] = 0;
                }
            }
        }
        if ((defects & LAYER_SHIFT) != 0 && shiftLayer > 0 && shiftLayer < res && (shiftX != 0 || shiftZ != 0)) {
            byte[] moved = out.clone();
            for (int y = shiftLayer; y < res; y++) {
                for (int z = 0; z < res; z++) {
                    for (int x = 0; x < res; x++) {
                        moved[(y * res + z) * res + x] = 0;
                    }
                }
            }
            for (int y = shiftLayer; y < res; y++) {
                for (int z = 0; z < res; z++) {
                    for (int x = 0; x < res; x++) {
                        byte v = out[(y * res + z) * res + x];
                        int nx = x + shiftX, nz = z + shiftZ;
                        if (v != 0 && nx >= 0 && nz >= 0 && nx < res && nz < res) {
                            moved[(y * res + nz) * res + nx] = v;
                        }
                    }
                }
            }
            out = moved;
        }
        if ((defects & UNDER_EXTRUSION) != 0) {
            // knock out ~8% of the surface voxels
            byte[] src = out.clone();
            for (int i = 0; i < src.length; i++) {
                if (src[i] != 0 && exposed(src, res, i) && rnd.nextDouble() < 0.08) {
                    out[i] = 0;
                }
            }
        }
        if ((defects & BLOBS) != 0) {
            // stick a lump of the neighbouring colour on ~10% of the surface
            byte[] src = out.clone();
            int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}};
            for (int i = 0; i < src.length; i++) {
                if (src[i] == 0 || !exposed(src, res, i) || rnd.nextDouble() >= 0.10) {
                    continue;
                }
                int x = i % res, z = (i / res) % res, y = i / (res * res);
                int[] d = dirs[rnd.nextInt(dirs.length)];
                int nx = x + d[0], ny = y + d[1], nz = z + d[2];
                if (nx >= 0 && ny >= 0 && nz >= 0 && nx < res && ny < res && nz < res) {
                    int j = (ny * res + nz) * res + nx;
                    if (out[j] == 0) {
                        out[j] = src[i];
                    }
                }
            }
        }
        return out;
    }

    private static boolean exposed(byte[] v, int res, int i) {
        int x = i % res, z = (i / res) % res, y = i / (res * res);
        int[][] n = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (int[] d : n) {
            int nx = x + d[0], ny = y + d[1], nz = z + d[2];
            if (nx < 0 || ny < 0 || nz < 0 || nx >= res || ny >= res || nz >= res || v[(ny * res + nz) * res + nx] == 0) {
                return true;
            }
        }
        return false;
    }

    /**
     * Stringing hairs: pairs of surface points on the same layer with a gap between them, in model
     * units (0..1). Each entry is {x0, y0, z0, x1, y1, z1, tool}.
     */
    public static float[][] strings(byte[] voxels, int res, long seed, int maxStrings) {
        Random rnd = new Random(seed ^ 0x5DEECE66DL);
        java.util.List<float[]> out = new java.util.ArrayList<>();
        for (int attempt = 0; attempt < maxStrings * 40 && out.size() < maxStrings; attempt++) {
            int y = rnd.nextInt(res), z = rnd.nextInt(res), x = rnd.nextInt(res);
            int i = (y * res + z) * res + x;
            if (voxels[i] == 0) {
                continue;
            }
            // walk out in a random direction across empty space to another solid voxel on this layer
            int dx = rnd.nextBoolean() ? 1 : -1, dz = rnd.nextInt(3) - 1;
            if (rnd.nextBoolean()) {
                int t = dx;
                dx = dz;
                dz = t;
            }
            if (dx == 0 && dz == 0) {
                continue;
            }
            int cx = x + dx, cz = z + dz, gap = 0;
            while (cx >= 0 && cz >= 0 && cx < res && cz < res && voxels[(y * res + cz) * res + cx] == 0) {
                cx += dx;
                cz += dz;
                gap++;
            }
            if (gap < 1 || gap > res / 2 || cx < 0 || cz < 0 || cx >= res || cz >= res) {
                continue;
            }
            float s = 1f / res;
            float yy = (y + 0.35f + rnd.nextFloat() * 0.5f) * s;
            out.add(new float[]{(x + 0.5f + dx * 0.5f) * s, yy, (z + 0.5f + dz * 0.5f) * s,
                    (cx + 0.5f - dx * 0.5f) * s, yy - rnd.nextFloat() * 0.3f * s, (cz + 0.5f - dz * 0.5f) * s, voxels[i] - 1});
        }
        return out.toArray(new float[0][]);
    }
}
