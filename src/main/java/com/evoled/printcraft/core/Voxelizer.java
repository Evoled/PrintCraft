package com.evoled.printcraft.core;

/**
 * Rasterises extrusion segments into a voxel grid. The model is scaled uniformly so its largest
 * dimension fills the grid, centred on X/Z and sitting on the build plate (Y = 0).
 * G-code axes map to Minecraft axes as: G-code X -> X, G-code Y -> Z (flipped so the front of the
 * bed faces the player), G-code Z -> Y (up).
 */
public final class Voxelizer {
    private Voxelizer() {
    }

    public static VoxelModel voxelize(ParsedGcode g, int resolution) {
        VoxelModel model = VoxelModel.empty(resolution);
        if (g.isEmpty()) {
            return model;
        }
        double sizeX = g.maxX - g.minX;
        double sizeY = g.maxY - g.minY;
        double sizeZ = g.maxZ - g.minZ;
        // A single-layer print still needs one voxel of height.
        double largest = Math.max(1e-3, Math.max(sizeX, Math.max(sizeY, sizeZ)));
        double scale = resolution / largest;           // voxels per mm
        double voxelMm = 1.0 / scale;

        // Centre on X/Z
        double usedX = sizeX * scale;
        double usedZ = sizeY * scale;
        double offX = (resolution - usedX) / 2.0;
        double offZ = (resolution - usedZ) / 2.0;

        double step = voxelMm * 0.4;
        for (int s = 0; s < g.segmentCount(); s++) {
            double x0 = g.coord(s, 0), y0 = g.coord(s, 1), z0 = g.coord(s, 2);
            double x1 = g.coord(s, 3), y1 = g.coord(s, 4), z1 = g.coord(s, 5);
            int value = g.tool(s) + 1;
            double len = Math.sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0) + (z1 - z0) * (z1 - z0));
            int samples = Math.max(1, (int) Math.ceil(len / step));
            for (int i = 0; i <= samples; i++) {
                double t = (double) i / samples;
                double gx = x0 + (x1 - x0) * t;
                double gy = y0 + (y1 - y0) * t;
                double gz = z0 + (z1 - z0) * t;
                int vx = (int) Math.floor((gx - g.minX) * scale + offX);
                int vz = resolution - 1 - (int) Math.floor((gy - g.minY) * scale + offZ);
                int vy = (int) Math.floor((gz - g.minZ) * scale);
                if (vx < 0) vx = 0;
                if (vx >= resolution) vx = resolution - 1;
                if (vy < 0) vy = 0;
                if (vy >= resolution) vy = resolution - 1;
                if (vz < 0) vz = 0;
                if (vz >= resolution) vz = resolution - 1;
                model.set(vx, vy, vz, value);
            }
        }
        return model;
    }
}
