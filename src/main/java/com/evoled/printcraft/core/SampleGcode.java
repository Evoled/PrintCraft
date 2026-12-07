package com.evoled.printcraft.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Generates real G-code for a set of sample shapes, the way a slicer would: a purge line, then
 * layer by layer, each layer filled with alternating-direction scan lines, grouped by tool with
 * T0..T3 tool changes for multi-colour samples. The output goes through the normal parser and
 * voxelizer, so samples behave exactly like files from a real slicer.
 */
public final class SampleGcode {
    private SampleGcode() {
    }

    /** Returns the tool (0-3) printed at a point, or -1 for empty. Coordinates in mm, x/y centred, z from bed. */
    @FunctionalInterface
    public interface Shape {
        int toolAt(double x, double y, double z);
    }

    public record Sample(String id, String fileName, double width, double height, Shape shape) {
    }

    private static final double W = 40.0;

    public static final List<Sample> SAMPLES = List.of(
            new Sample("cube", "Sample Cube", W, W, (x, y, z) -> box(x, y, W) ? 0 : -1),
            new Sample("cylinder", "Sample Cylinder", W, W, (x, y, z) -> r(x, y) <= W / 2 ? 0 : -1),
            new Sample("pyramid", "Sample Pyramid", W, W * 0.75,
                    (x, y, z) -> Math.max(Math.abs(x), Math.abs(y)) <= (W / 2) * (1 - z / (W * 0.75)) ? 0 : -1),
            new Sample("cone", "Sample Cone", W, W, (x, y, z) -> r(x, y) <= (W / 2) * (1 - z / W) ? 0 : -1),
            new Sample("sphere", "Sample Sphere", W, W,
                    (x, y, z) -> x * x + y * y + (z - W / 2) * (z - W / 2) <= (W / 2) * (W / 2) ? 0 : -1),
            new Sample("torus", "Sample Torus", W, W * 0.3, (x, y, z) -> {
                double R = W * 0.35, tube = W * 0.15;
                double q = r(x, y) - R;
                double dz = z - tube;
                return q * q + dz * dz <= tube * tube ? 0 : -1;
            }),
            new Sample("vase", "Sample Vase", W, W * 1.25, (x, y, z) -> {
                double h = W * 1.25;
                double radius = W * (0.30 + 0.12 * Math.sin(z / h * Math.PI * 1.6 + 0.4));
                double rr = r(x, y);
                if (rr > radius) {
                    return -1;
                }
                return (z < 1.5 || rr > radius - 2.0) ? 0 : -1;
            }),
            new Sample("gear", "Sample Gear", W, W * 0.25, (x, y, z) -> {
                double rr = r(x, y);
                if (rr < W * 0.1) {
                    return -1; // axle hole
                }
                double a = Math.atan2(y, x);
                int teeth = 14;
                double tooth = Math.cos(a * teeth) > 0.1 ? 1 : 0;
                double outer = W * 0.42 + tooth * W * 0.08;
                return rr <= outer ? 0 : -1;
            }),
            new Sample("heart", "Sample Heart (2 colour)", W, W * 0.3, (x, y, z) -> {
                double u = x / (W * 0.42), v = y / (W * 0.42) + 0.15;
                double f = Math.pow(u * u + v * v - 1, 3) - u * u * v * v * v;
                if (f > 0) {
                    return -1;
                }
                return z < W * 0.3 * 0.5 ? 0 : 1;
            }),
            new Sample("house", "Sample House (2 colour)", W, W, (x, y, z) -> {
                double half = W * 0.38;
                double wallTop = W * 0.55;
                if (Math.abs(x) > half + 2 || Math.abs(y) > half) {
                    return -1;
                }
                if (z <= wallTop) {
                    if (Math.abs(x) > half) {
                        return -1;
                    }
                    // door on the front face
                    if (y < -half + 3 && Math.abs(x) < W * 0.08 && z < W * 0.28) {
                        return -1;
                    }
                    // windows on the sides
                    if (Math.abs(x) > half - 3 && Math.abs(y) < W * 0.08 && z > W * 0.2 && z < W * 0.38) {
                        return -1;
                    }
                    return 0;
                }
                // gable roof (overhangs the walls a little)
                double roofH = W - wallTop;
                double t = (z - wallTop) / roofH;
                if (Math.abs(x) <= (half + 2) * (1 - t)) {
                    return 1;
                }
                // chimney
                if (x > half * 0.3 && x < half * 0.6 && Math.abs(y - half * 0.3) < 3 && z < W * 0.95) {
                    return 1;
                }
                return -1;
            }),
            new Sample("two_tone", "Sample Two-Tone Tower (2 colour)", W * 0.6, W * 1.25,
                    (x, y, z) -> !box(x, y, W * 0.6) ? -1 : z < W * 1.25 / 2 ? 0 : 1),
            new Sample("rainbow", "Sample Rainbow Cube (4 colour)", W, W,
                    (x, y, z) -> !box(x, y, W) ? -1 : Math.min(3, (int) (z / (W / 4)))),
            new Sample("quadrants", "Sample Quad Cylinder (4 colour)", W, W * 0.6, (x, y, z) -> {
                if (r(x, y) > W / 2) {
                    return -1;
                }
                return (x >= 0 ? 0 : 1) + (y >= 0 ? 0 : 2);
            })
    );

    private static boolean box(double x, double y, double width) {
        return Math.abs(x) <= width / 2 && Math.abs(y) <= width / 2;
    }

    private static double r(double x, double y) {
        return Math.sqrt(x * x + y * y);
    }

    public static Sample byId(String id) {
        for (Sample s : SAMPLES) {
            if (s.id().equalsIgnoreCase(id)) {
                return s;
            }
        }
        return null;
    }

    public static List<String> ids() {
        List<String> out = new ArrayList<>();
        for (Sample s : SAMPLES) {
            out.add(s.id());
        }
        return out;
    }

    /** Builds the G-code text for a sample. Bed centre is at X110 Y110 like a typical 220 mm printer. */
    public static String generate(Sample s) {
        return generate(s, 0.3, s.width() / 40.0);
    }

    /**
     * Turns a voxel model (e.g. a 3D scan) into G-code that re-creates it: one layer per voxel row,
     * scan lines a little closer than a voxel so every voxel is hit, T0..T7 for its colours.
     */
    public static String fromModel(VoxelModel model, String name) {
        int res = model.resolution();
        int top = 0;
        for (int y = 0; y < res; y++) {
            for (int i = 0; i < res * res; i++) {
                if (model.raw()[y * res * res + i] != 0) {
                    top = y + 1;
                    break;
                }
            }
        }
        final double width = 40.0;
        final double voxel = width / res;
        double height = Math.max(voxel, top * voxel);
        Sample sample = new Sample("scan", name, width, height, (x, y, z) -> {
            int vx = (int) Math.floor((x + width / 2) / voxel);
            int vz = res - 1 - (int) Math.floor((y + width / 2) / voxel);
            int vy = (int) Math.floor(z / voxel);
            if (vx < 0 || vy < 0 || vz < 0 || vx >= res || vy >= res || vz >= res) {
                return -1;
            }
            return model.get(vx, vy, vz) - 1;
        });
        return generate(sample, voxel, voxel * 0.8);
    }

    public static String generate(Sample s, double layer, double spacing) {
        final double cx = 110, cy = 110;
        final double step = spacing / 2.0;
        final double ePerMm = 0.033;
        StringBuilder g = new StringBuilder(256 * 1024);
        g.append("; generated by PrintCraft - sample '").append(s.fileName()).append("'\n");
        g.append("; size ").append(fmt(s.width())).append(" x ").append(fmt(s.width())).append(" x ")
                .append(fmt(s.height())).append(" mm\n");
        g.append("G90\nM83 ; relative extrusion\nG28\n");
        g.append("M104 S205\nM109 S205\n");
        g.append(";TYPE:Custom\nG1 Z0.3 F600\nG1 X10 Y10 F6000\nG1 X200 Y10 E9 F1500 ; purge line\n");
        int currentTool = 0;
        g.append("T0\n");
        int layers = (int) Math.ceil(s.height() / layer);
        double half = s.width() / 2.0;
        // Overhang allowance: shapes such as the house roof extend slightly past width/2.
        double scanHalf = half + 3;
        for (int li = 0; li < layers; li++) {
            double z = (li + 0.5) * layer;
            double zPrint = (li + 1) * layer;
            g.append(";LAYER_CHANGE\n;Z:").append(fmt(zPrint)).append('\n');
            g.append("G1 Z").append(fmt(zPrint)).append(" F600\n");
            boolean alongX = (li & 1) == 0;
            // Collect runs per tool so each layer does at most one change per colour.
            List<List<double[]>> runsByTool = new ArrayList<>();
            for (int t = 0; t < GcodeParser.MAX_TOOLS; t++) {
                runsByTool.add(new ArrayList<>());
            }
            int lineIndex = 0;
            for (double a = -scanHalf; a <= scanHalf; a += spacing, lineIndex++) {
                boolean forward = (lineIndex & 1) == 0;
                int runTool = -1;
                double runStart = 0;
                for (double b = -scanHalf; b <= scanHalf + step; b += step) {
                    double px = alongX ? b : a;
                    double py = alongX ? a : b;
                    int t = b > scanHalf ? -1 : s.shape().toolAt(px, py, z);
                    if (t != runTool) {
                        if (runTool >= 0) {
                            double end = b - step;
                            addRun(runsByTool.get(runTool), alongX, a, runStart, Math.max(runStart + 0.05, end), forward);
                        }
                        runTool = t;
                        runStart = b;
                    }
                }
            }
            // keep the tool that is already loaded first
            int[] order = new int[GcodeParser.MAX_TOOLS];
            int k = 0;
            order[k++] = currentTool;
            for (int t = 0; t < GcodeParser.MAX_TOOLS; t++) {
                if (t != currentTool) {
                    order[k++] = t;
                }
            }
            for (int t : order) {
                List<double[]> runs = runsByTool.get(t);
                if (runs.isEmpty()) {
                    continue;
                }
                if (t != currentTool) {
                    g.append("T").append(t).append('\n');
                    currentTool = t;
                }
                g.append(";TYPE:Solid infill\n");
                for (double[] run : runs) {
                    double x0 = cx + run[0], y0 = cy + run[1], x1 = cx + run[2], y1 = cy + run[3];
                    double len = Math.hypot(x1 - x0, y1 - y0);
                    g.append("G0 X").append(fmt(x0)).append(" Y").append(fmt(y0)).append(" F9000\n");
                    g.append("G1 X").append(fmt(x1)).append(" Y").append(fmt(y1)).append(" E")
                            .append(fmt(Math.max(0.001, len * ePerMm))).append(" F3000\n");
                }
            }
        }
        g.append(";TYPE:Custom\nG1 Z").append(fmt(layers * layer + 10)).append(" F600\nM104 S0\nM84\n");
        return g.toString();
    }

    private static void addRun(List<double[]> runs, boolean alongX, double a, double b0, double b1, boolean forward) {
        double s = forward ? b0 : b1;
        double e = forward ? b1 : b0;
        if (alongX) {
            runs.add(new double[]{s, a, e, a});
        } else {
            runs.add(new double[]{a, s, a, e});
        }
    }

    private static String fmt(double v) {
        return String.format(Locale.ROOT, "%.3f", v);
    }
}
