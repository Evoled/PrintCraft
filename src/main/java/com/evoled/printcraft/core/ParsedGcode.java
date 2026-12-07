package com.evoled.printcraft.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Result of parsing a G-code file: every extruding move as a straight segment, plus stats.
 * Pure Java - no Minecraft classes - so it can be shared by every loader port.
 */
public final class ParsedGcode {
    /** Packed segments: x0,y0,z0,x1,y1,z1 per segment (millimetres, G-code axes). */
    private float[] coords = new float[6 * 1024];
    /** Tool index (0-3) per segment. */
    private byte[] tools = new byte[1024];
    private int count;

    public double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, minZ = Double.MAX_VALUE;
    public double maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;

    /** Filament length extruded per tool in millimetres. */
    public final double[] filamentMm = new double[GcodeParser.MAX_TOOLS];
    /** Rough print time estimate in seconds, from move lengths and feedrates. */
    public double estimatedSeconds;
    public int layerChanges;
    public int toolChanges;
    public long linesRead;
    public final List<String> warnings = new ArrayList<>();

    void add(double x0, double y0, double z0, double x1, double y1, double z1, int tool) {
        if (count == tools.length) {
            int n = tools.length * 2;
            float[] c = new float[n * 6];
            System.arraycopy(coords, 0, c, 0, count * 6);
            coords = c;
            byte[] t = new byte[n];
            System.arraycopy(tools, 0, t, 0, count);
            tools = t;
        }
        int o = count * 6;
        coords[o] = (float) x0;
        coords[o + 1] = (float) y0;
        coords[o + 2] = (float) z0;
        coords[o + 3] = (float) x1;
        coords[o + 4] = (float) y1;
        coords[o + 5] = (float) z1;
        tools[count] = (byte) tool;
        count++;
        minX = Math.min(minX, Math.min(x0, x1));
        minY = Math.min(minY, Math.min(y0, y1));
        minZ = Math.min(minZ, Math.min(z0, z1));
        maxX = Math.max(maxX, Math.max(x0, x1));
        maxY = Math.max(maxY, Math.max(y0, y1));
        maxZ = Math.max(maxZ, Math.max(z0, z1));
    }

    public int segmentCount() {
        return count;
    }

    public float coord(int segment, int component) {
        return coords[segment * 6 + component];
    }

    public int tool(int segment) {
        return tools[segment];
    }

    public boolean isEmpty() {
        return count == 0;
    }

    public int toolsUsed() {
        int used = 0;
        for (int i = 0; i < count; i++) {
            used |= 1 << tools[i];
        }
        return Integer.bitCount(used);
    }
}
