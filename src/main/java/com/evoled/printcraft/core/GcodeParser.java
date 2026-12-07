package com.evoled.printcraft.core;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.util.Locale;

/**
 * Streaming G-code parser. Understands the subset of Marlin / Klipper / Bambu / Prusa G-code that
 * matters for reconstructing the printed shape:
 * G0/G1 moves, G2/G3 arcs, G90/G91, M82/M83, G92, G20/G21, T0..Tn tool changes,
 * slicer feature comments (skirts and purge lines are skipped) and layer-change comments.
 */
public final class GcodeParser {
    public static final int MAX_TOOLS = 8;
    /** Hard cap so a broken or enormous file cannot exhaust memory. */
    public static final int MAX_SEGMENTS = 4_000_000;

    private double x, y, z, e;
    private double feed = 1800; // mm/min
    private boolean absXYZ = true;
    private boolean absE = true;
    /** Set by M83: extrusion stays relative even after G90 (Marlin E_MODE_REL behaviour). */
    private boolean eRelativeMode;
    private double unit = 1.0;
    private int tool;
    private boolean skipFeature;
    private boolean sawLayerMarker;
    private boolean afterFirstLayerMarker;
    private final ParsedGcode out = new ParsedGcode();

    private GcodeParser() {
    }

    public static ParsedGcode parse(String text) {
        try {
            return parse(new StringReader(text));
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /**
     * Parses the whole stream. If the file contains slicer layer markers, extrusions before the first
     * marker (start G-code purge / prime lines) are ignored so they don't distort the model bounds.
     */
    public static ParsedGcode parse(Reader reader) throws IOException {
        GcodeParser p = new GcodeParser();
        BufferedReader br = reader instanceof BufferedReader b ? b : new BufferedReader(reader, 1 << 16);
        // First pass is done inline: we cannot know about layer markers until we see one, so we
        // buffer nothing and instead track "before first marker" segments and drop them afterwards
        // if a marker turns up.
        ParsedGcode preMarker = new ParsedGcode();
        String line;
        while ((line = br.readLine()) != null) {
            p.out.linesRead++;
            p.handleLine(line, preMarker);
            if (p.out.segmentCount() + preMarker.segmentCount() > MAX_SEGMENTS) {
                p.out.warnings.add("File truncated at " + MAX_SEGMENTS + " segments");
                break;
            }
        }
        if (!p.sawLayerMarker) {
            // No markers at all: everything we collected counts.
            for (int i = 0; i < preMarker.segmentCount(); i++) {
                p.out.add(preMarker.coord(i, 0), preMarker.coord(i, 1), preMarker.coord(i, 2),
                        preMarker.coord(i, 3), preMarker.coord(i, 4), preMarker.coord(i, 5), preMarker.tool(i));
            }
        }
        return p.out;
    }

    private void handleLine(String raw, ParsedGcode preMarker) {
        String line = raw.strip();
        if (line.isEmpty()) {
            return;
        }
        if (line.charAt(0) == ';') {
            handleComment(line.substring(1).strip());
            return;
        }
        int semi = line.indexOf(';');
        if (semi >= 0) {
            line = line.substring(0, semi).strip();
        }
        if (line.isEmpty()) {
            return;
        }
        // Strip optional line number "N123 ... *checksum"
        if (line.charAt(0) == 'N' || line.charAt(0) == 'n') {
            int sp = line.indexOf(' ');
            if (sp < 0) {
                return;
            }
            line = line.substring(sp + 1).strip();
        }
        int star = line.indexOf('*');
        if (star >= 0) {
            line = line.substring(0, star).strip();
        }
        if (line.isEmpty()) {
            return;
        }

        char letter = Character.toUpperCase(line.charAt(0));
        int codeEnd = 1;
        while (codeEnd < line.length() && (Character.isDigit(line.charAt(codeEnd)) || line.charAt(codeEnd) == '.')) {
            codeEnd++;
        }
        if (codeEnd == 1) {
            return; // macro or unknown (e.g. Klipper EXCLUDE_OBJECT_DEFINE)
        }
        String num = line.substring(1, codeEnd);
        if (letter == 'T') {
            try {
                int t = Integer.parseInt(num);
                int newTool = Math.floorMod(t, MAX_TOOLS);
                if (newTool != tool) {
                    out.toolChanges++;
                }
                tool = newTool;
            } catch (NumberFormatException ignored) {
            }
            return;
        }
        String params = line.substring(codeEnd);
        if (letter == 'G') {
            switch (num) {
                case "0", "00", "1", "01" -> move(params, preMarker);
                case "2", "02" -> arc(params, true, preMarker);
                case "3", "03" -> arc(params, false, preMarker);
                case "20" -> unit = 25.4;
                case "21" -> unit = 1.0;
                case "28" -> home(params);
                case "90" -> {
                    absXYZ = true;
                    absE = !eRelativeMode;
                }
                case "91" -> {
                    absXYZ = false;
                    absE = false;
                }
                case "92" -> setPosition(params);
                default -> {
                }
            }
        } else if (letter == 'M') {
            switch (num) {
                case "82" -> {
                    absE = true;
                    eRelativeMode = false;
                }
                case "83" -> {
                    absE = false;
                    eRelativeMode = true;
                }
                default -> {
                }
            }
        }
    }

    private void handleComment(String c) {
        String lower = c.toLowerCase(Locale.ROOT);
        // Layer markers used by Cura, PrusaSlicer, OrcaSlicer, Bambu Studio, SuperSlicer, Simplify3D, IdeaMaker
        if (lower.startsWith("layer:") || lower.startsWith("layer_change") || lower.startsWith("change_layer")
                || lower.startsWith("layer ") || lower.startsWith("layer_z") || lower.startsWith("z_height")
                || lower.startsWith("before_layer_change")) {
            if (!lower.startsWith("layer_count") && !lower.startsWith("layer_height")) {
                sawLayerMarker = true;
                afterFirstLayerMarker = true;
                out.layerChanges++;
            }
            return;
        }
        String feature = null;
        if (lower.startsWith("type:")) {
            feature = lower.substring(5).strip();
        } else if (lower.startsWith("feature:")) {
            feature = lower.substring(8).strip();
        }
        if (feature != null) {
            skipFeature = feature.contains("skirt") || feature.contains("purge") || feature.contains("prime line")
                    || feature.equals("custom") || feature.contains("wipe");
        }
    }

    private void home(String params) {
        String p = params.toUpperCase(Locale.ROOT);
        boolean all = !(p.contains("X") || p.contains("Y") || p.contains("Z"));
        if (all || p.contains("X")) {
            x = 0;
        }
        if (all || p.contains("Y")) {
            y = 0;
        }
        if (all || p.contains("Z")) {
            z = 0;
        }
    }

    private void setPosition(String params) {
        double[] v = readParams(params);
        if (!Double.isNaN(v[0])) {
            x = v[0] * unit;
        }
        if (!Double.isNaN(v[1])) {
            y = v[1] * unit;
        }
        if (!Double.isNaN(v[2])) {
            z = v[2] * unit;
        }
        if (!Double.isNaN(v[3])) {
            e = v[3] * unit;
        }
        if (Double.isNaN(v[0]) && Double.isNaN(v[1]) && Double.isNaN(v[2]) && Double.isNaN(v[3])) {
            e = 0; // bare G92 resets all, E is what matters
        }
    }

    /** Indices: 0 X, 1 Y, 2 Z, 3 E, 4 F, 5 I, 6 J, 7 R */
    private static double[] readParams(String params) {
        double[] v = {Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN};
        int i = 0;
        int n = params.length();
        while (i < n) {
            char ch = Character.toUpperCase(params.charAt(i));
            int slot = switch (ch) {
                case 'X' -> 0;
                case 'Y' -> 1;
                case 'Z' -> 2;
                case 'E' -> 3;
                case 'F' -> 4;
                case 'I' -> 5;
                case 'J' -> 6;
                case 'R' -> 7;
                default -> -1;
            };
            i++;
            int start = i;
            while (i < n) {
                char d = params.charAt(i);
                if ((d >= '0' && d <= '9') || d == '.' || d == '-' || d == '+') {
                    i++;
                } else {
                    break;
                }
            }
            if (slot >= 0 && i > start) {
                try {
                    v[slot] = Double.parseDouble(params.substring(start, i));
                } catch (NumberFormatException ignored) {
                }
            }
            while (i < n && params.charAt(i) == ' ') {
                i++;
            }
        }
        return v;
    }

    private void move(String params, ParsedGcode preMarker) {
        double[] v = readParams(params);
        double nx = x, ny = y, nz = z, ne = e;
        if (!Double.isNaN(v[0])) {
            nx = absXYZ ? v[0] * unit : x + v[0] * unit;
        }
        if (!Double.isNaN(v[1])) {
            ny = absXYZ ? v[1] * unit : y + v[1] * unit;
        }
        if (!Double.isNaN(v[2])) {
            nz = absXYZ ? v[2] * unit : z + v[2] * unit;
        }
        double de = 0;
        if (!Double.isNaN(v[3])) {
            if (absE) {
                ne = v[3] * unit;
                de = ne - e;
            } else {
                de = v[3] * unit;
                ne = e + de;
            }
        }
        if (!Double.isNaN(v[4]) && v[4] > 0) {
            feed = v[4] * unit;
        }
        segment(nx, ny, nz, de, preMarker);
        x = nx;
        y = ny;
        z = nz;
        e = ne;
    }

    private void arc(String params, boolean clockwise, ParsedGcode preMarker) {
        double[] v = readParams(params);
        double ex = Double.isNaN(v[0]) ? x : (absXYZ ? v[0] * unit : x + v[0] * unit);
        double ey = Double.isNaN(v[1]) ? y : (absXYZ ? v[1] * unit : y + v[1] * unit);
        double ez = Double.isNaN(v[2]) ? z : (absXYZ ? v[2] * unit : z + v[2] * unit);
        double totalDe = 0;
        double ne = e;
        if (!Double.isNaN(v[3])) {
            if (absE) {
                ne = v[3] * unit;
                totalDe = ne - e;
            } else {
                totalDe = v[3] * unit;
                ne = e + totalDe;
            }
        }
        if (!Double.isNaN(v[4]) && v[4] > 0) {
            feed = v[4] * unit;
        }
        double cx, cy;
        if (!Double.isNaN(v[5]) || !Double.isNaN(v[6])) {
            cx = x + (Double.isNaN(v[5]) ? 0 : v[5] * unit);
            cy = y + (Double.isNaN(v[6]) ? 0 : v[6] * unit);
        } else if (!Double.isNaN(v[7])) {
            // R form: compute centre from radius
            double r = v[7] * unit;
            double mx = (x + ex) / 2, my = (y + ey) / 2;
            double dx = ex - x, dy = ey - y;
            double d = Math.hypot(dx, dy);
            if (d == 0 || Math.abs(r) < d / 2) {
                segment(ex, ey, ez, totalDe, preMarker);
                x = ex;
                y = ey;
                z = ez;
                e = ne;
                return;
            }
            double h = Math.sqrt(r * r - (d / 2) * (d / 2));
            double sign = (clockwise ^ r < 0) ? 1 : -1;
            cx = mx + sign * h * (dy / d);
            cy = my - sign * h * (dx / d);
        } else {
            segment(ex, ey, ez, totalDe, preMarker);
            x = ex;
            y = ey;
            z = ez;
            e = ne;
            return;
        }
        double r = Math.hypot(x - cx, y - cy);
        double a0 = Math.atan2(y - cy, x - cx);
        double a1 = Math.atan2(ey - cy, ex - cx);
        double sweep = a1 - a0;
        if (clockwise && sweep >= 0) {
            sweep -= Math.PI * 2;
        } else if (!clockwise && sweep <= 0) {
            sweep += Math.PI * 2;
        }
        int steps = Math.max(1, (int) Math.ceil(Math.abs(sweep) * r / 1.0)); // ~1 mm chords
        steps = Math.min(steps, 360);
        double sz = z;
        for (int i = 1; i <= steps; i++) {
            double t = (double) i / steps;
            double a = a0 + sweep * t;
            double px = i == steps ? ex : cx + Math.cos(a) * r;
            double py = i == steps ? ey : cy + Math.sin(a) * r;
            double pz = sz + (ez - sz) * t;
            segment(px, py, pz, totalDe / steps, preMarker);
            x = px;
            y = py;
            z = pz;
        }
        e = ne;
    }

    private void segment(double nx, double ny, double nz, double de, ParsedGcode preMarker) {
        double len = Math.sqrt((nx - x) * (nx - x) + (ny - y) * (ny - y) + (nz - z) * (nz - z));
        if (len > 0 && feed > 0) {
            out.estimatedSeconds += len / (feed / 60.0);
        }
        if (de <= 1e-6 || len < 1e-6) {
            return; // travel, retract or pure extrusion
        }
        if (skipFeature) {
            return;
        }
        // Ignore extrusion that is wildly out of proportion (purge blobs on the spot)
        boolean xyMove = Math.abs(nx - x) > 1e-6 || Math.abs(ny - y) > 1e-6;
        if (!xyMove) {
            return;
        }
        out.filamentMm[tool] += de;
        if (afterFirstLayerMarker) {
            out.add(x, y, z, nx, ny, nz, tool);
        } else {
            preMarker.add(x, y, z, nx, ny, nz, tool);
        }
    }
}
