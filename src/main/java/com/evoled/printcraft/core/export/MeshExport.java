package com.evoled.printcraft.core.export;

import com.evoled.printcraft.core.VoxelModel;

import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Turns a voxel model into a triangle mesh and writes it in formats real slicers open:
 * <ul>
 *   <li><b>3MF</b>: one object made of a part per colour, each part tagged with its colour. Bambu
 *       Studio, OrcaSlicer, PrusaSlicer and Cura load it as one object whose parts you assign to
 *       filaments.</li>
 *   <li><b>STL</b>: binary, the outside surface only, one colour.</li>
 *   <li><b>OBJ</b>: a {@code .obj} plus a {@code .mtl} with each colour as a material.</li>
 * </ul>
 * Pure Java (no Minecraft classes). The model is turned upright for slicers: Minecraft's up (Y)
 * becomes Z, it's centred on X/Y and sits on Z = 0, and it's scaled so its widest side is the
 * chosen size in millimetres.
 */
public final class MeshExport {
    public enum Format {
        THREE_MF("3MF", "3mf"), STL("STL", "stl"), OBJ("OBJ", "obj");

        public final String label;
        public final String ext;

        Format(String label, String ext) {
            this.label = label;
            this.ext = ext;
        }

        public Format next() {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    /** Sizes offered for the widest side, in millimetres. */
    public static final int[] SIZES_MM = {25, 50, 75, 100, 150, 200, 256};

    /** One colour's surface: vertices (x, y, z in mm) and triangles (vertex indices). */
    public static final class Part {
        public final int tool;
        public final int color;
        final List<float[]> verts = new ArrayList<>();
        final List<int[]> tris = new ArrayList<>();
        private final Map<Long, Integer> index = new HashMap<>();

        Part(int tool, int color) {
            this.tool = tool;
            this.color = color;
        }

        int vertex(int gx, int gy, int gz, Frame f) {
            long key = ((long) gx << 42) | ((long) gy << 21) | gz;
            Integer i = index.get(key);
            if (i != null) {
                return i;
            }
            verts.add(f.place(gx, gy, gz));
            index.put(key, verts.size() - 1);
            return verts.size() - 1;
        }

        public int triangles() {
            return tris.size();
        }
    }

    /** Voxel grid corners to millimetres: Minecraft (x, y up, z) to slicer (x, -z, y up), centred. */
    static final class Frame {
        final double mm;
        final double cx, cy, z0;

        Frame(double mm, double cx, double cy, double z0) {
            this.mm = mm;
            this.cx = cx;
            this.cy = cy;
            this.z0 = z0;
        }

        float[] place(int gx, int gy, int gz) {
            return new float[]{
                    (float) ((gx - cx) * mm),
                    (float) ((cy - gz) * mm),
                    (float) ((gy - z0) * mm)};
        }
    }

    private static final int[][] DIRS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    private MeshExport() {
    }

    /**
     * Builds the mesh. {@code colours[t]} is the RGB of tool t (voxel value t + 1). With
     * {@code byColour} each colour becomes a closed part of its own; without it there is one part:
     * the outside surface.
     */
    public static List<Part> build(VoxelModel model, int[] colours, boolean byColour, double widestMm) {
        int r = model.resolution();
        int minX = r, minY = r, minZ = r, maxX = -1, maxY = -1, maxZ = -1;
        for (int y = 0; y < r; y++) {
            for (int z = 0; z < r; z++) {
                for (int x = 0; x < r; x++) {
                    if (model.get(x, y, z) != 0) {
                        minX = Math.min(minX, x);
                        maxX = Math.max(maxX, x);
                        minY = Math.min(minY, y);
                        maxY = Math.max(maxY, y);
                        minZ = Math.min(minZ, z);
                        maxZ = Math.max(maxZ, z);
                    }
                }
            }
        }
        List<Part> parts = new ArrayList<>();
        if (maxX < 0) {
            return parts;
        }
        int extent = Math.max(maxX - minX + 1, Math.max(maxY - minY + 1, maxZ - minZ + 1));
        Frame f = new Frame(widestMm / extent, (minX + maxX + 1) / 2.0, (minZ + maxZ + 1) / 2.0, minY);
        Map<Integer, Part> byTool = new HashMap<>();
        for (int y = 0; y < r; y++) {
            for (int z = 0; z < r; z++) {
                for (int x = 0; x < r; x++) {
                    int v = model.get(x, y, z);
                    if (v == 0) {
                        continue;
                    }
                    int key = byColour ? v : 1;
                    Part part = byTool.computeIfAbsent(key, k -> {
                        int tool = k - 1;
                        int c = colours != null && tool < colours.length && colours[tool] >= 0 ? colours[tool] : 0xB0B0B0;
                        Part p = new Part(tool, c & 0xFFFFFF);
                        parts.add(p);
                        return p;
                    });
                    for (int[] d : DIRS) {
                        int nx = x + d[0], ny = y + d[1], nz = z + d[2];
                        int n = nx < 0 || ny < 0 || nz < 0 || nx >= r || ny >= r || nz >= r ? 0 : model.get(nx, ny, nz);
                        if (byColour ? n == v : n != 0) {
                            continue;
                        }
                        face(part, f, x, y, z, d);
                    }
                }
            }
        }
        parts.sort((a, b) -> Integer.compare(a.tool, b.tool));
        return parts;
    }

    /** Two triangles for the face of voxel (x, y, z) facing d, wound to face outwards. */
    private static void face(Part p, Frame f, int x, int y, int z, int[] d) {
        int[][] c = new int[4][];
        if (d[0] != 0) {
            int fx = d[0] > 0 ? x + 1 : x;
            c[0] = new int[]{fx, y, z};
            c[1] = new int[]{fx, y + 1, z};
            c[2] = new int[]{fx, y + 1, z + 1};
            c[3] = new int[]{fx, y, z + 1};
        } else if (d[1] != 0) {
            int fy = d[1] > 0 ? y + 1 : y;
            c[0] = new int[]{x, fy, z};
            c[1] = new int[]{x + 1, fy, z};
            c[2] = new int[]{x + 1, fy, z + 1};
            c[3] = new int[]{x, fy, z + 1};
        } else {
            int fz = d[2] > 0 ? z + 1 : z;
            c[0] = new int[]{x, y, fz};
            c[1] = new int[]{x + 1, y, fz};
            c[2] = new int[]{x + 1, y + 1, fz};
            c[3] = new int[]{x, y + 1, fz};
        }
        int[] idx = new int[4];
        for (int i = 0; i < 4; i++) {
            idx[i] = p.vertex(c[i][0], c[i][1], c[i][2], f);
        }
        // outward normal in slicer space: (dx, -dz, dy)
        float[] want = {d[0], -d[2], d[1]};
        float[] a = p.verts.get(idx[0]), b = p.verts.get(idx[1]), cc = p.verts.get(idx[2]);
        float[] n = cross(sub(b, a), sub(cc, a));
        boolean flip = n[0] * want[0] + n[1] * want[1] + n[2] * want[2] < 0;
        if (flip) {
            p.tris.add(new int[]{idx[0], idx[2], idx[1]});
            p.tris.add(new int[]{idx[0], idx[3], idx[2]});
        } else {
            p.tris.add(new int[]{idx[0], idx[1], idx[2]});
            p.tris.add(new int[]{idx[0], idx[2], idx[3]});
        }
    }

    private static float[] sub(float[] a, float[] b) {
        return new float[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    private static float[] cross(float[] a, float[] b) {
        return new float[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    // ================================================================== writing

    /**
     * Writes the model to {@code folder} as {@code <baseName>.<ext>} (OBJ also writes a .mtl).
     * Returns the main file written.
     */
    public static Path export(VoxelModel model, int[] colours, String baseName, Format format, double widestMm,
                              Path folder) throws IOException {
        Files.createDirectories(folder);
        List<Part> parts = build(model, colours, format != Format.STL, widestMm);
        if (parts.isEmpty()) {
            throw new IOException("The model is empty");
        }
        Path out = folder.resolve(baseName + "." + format.ext);
        switch (format) {
            case STL -> writeStl(parts, baseName, out);
            case OBJ -> writeObj(parts, baseName, out, folder.resolve(baseName + ".mtl"));
            case THREE_MF -> write3mf(parts, baseName, out);
        }
        return out;
    }

    static void writeStl(List<Part> parts, String name, Path out) throws IOException {
        int count = 0;
        for (Part p : parts) {
            count += p.tris.size();
        }
        ByteBuffer buf = ByteBuffer.allocate(84 + count * 50).order(ByteOrder.LITTLE_ENDIAN);
        byte[] header = new byte[80];
        byte[] text = ("PrintCraft export: " + name).getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(text, 0, header, 0, Math.min(79, text.length));
        // a header must not start with "solid" or some programs read it as ASCII STL
        buf.put(header);
        buf.putInt(count);
        for (Part p : parts) {
            for (int[] t : p.tris) {
                float[] a = p.verts.get(t[0]), b = p.verts.get(t[1]), c = p.verts.get(t[2]);
                float[] n = cross(sub(b, a), sub(c, a));
                float len = (float) Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
                if (len > 0) {
                    n[0] /= len;
                    n[1] /= len;
                    n[2] /= len;
                }
                for (float v : n) {
                    buf.putFloat(v);
                }
                for (float[] vert : new float[][]{a, b, c}) {
                    buf.putFloat(vert[0]).putFloat(vert[1]).putFloat(vert[2]);
                }
                buf.putShort((short) 0);
            }
        }
        Files.write(out, buf.array());
    }

    static void writeObj(List<Part> parts, String name, Path obj, Path mtl) throws IOException {
        try (Writer w = Files.newBufferedWriter(mtl, StandardCharsets.UTF_8)) {
            w.write("# PrintCraft export: " + name + "\n");
            for (Part p : parts) {
                w.write("\nnewmtl " + matName(p) + "\n");
                w.write(String.format(Locale.ROOT, "Kd %.4f %.4f %.4f\n", ((p.color >> 16) & 255) / 255f,
                        ((p.color >> 8) & 255) / 255f, (p.color & 255) / 255f));
                w.write("Ka 0 0 0\nKs 0.05 0.05 0.05\nd 1\nillum 1\n");
            }
        }
        try (Writer w = Files.newBufferedWriter(obj, StandardCharsets.UTF_8)) {
            w.write("# PrintCraft export: " + name + " (millimetres, Z up)\n");
            w.write("mtllib " + mtl.getFileName() + "\n");
            int base = 1;
            for (Part p : parts) {
                w.write("\no " + matName(p) + "\nusemtl " + matName(p) + "\n");
                for (float[] v : p.verts) {
                    w.write(String.format(Locale.ROOT, "v %.4f %.4f %.4f\n", v[0], v[1], v[2]));
                }
                for (int[] t : p.tris) {
                    w.write("f " + (t[0] + base) + " " + (t[1] + base) + " " + (t[2] + base) + "\n");
                }
                base += p.verts.size();
            }
        }
    }

    private static String matName(Part p) {
        return String.format(Locale.ROOT, "T%d_%06X", p.tool + 1, p.color);
    }

    static void write3mf(List<Part> parts, String name, Path out) throws IOException {
        try (OutputStream file = Files.newOutputStream(out); ZipOutputStream zip = new ZipOutputStream(file)) {
            zip.putNextEntry(new ZipEntry("[Content_Types].xml"));
            zip.write(("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                    + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">\n"
                    + " <Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>\n"
                    + " <Default Extension=\"model\" ContentType=\"application/vnd.ms-package.3dmanufacturing-3dmodel+xml\"/>\n"
                    + "</Types>\n").getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("_rels/.rels"));
            zip.write(("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                    + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">\n"
                    + " <Relationship Target=\"/3D/3dmodel.model\" Id=\"rel0\" "
                    + "Type=\"http://schemas.microsoft.com/3dmanufacturing/2013/01/3dmodel\"/>\n"
                    + "</Relationships>\n").getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("3D/3dmodel.model"));
            Writer w = new OutputStreamWriter(zip, StandardCharsets.UTF_8);
            w.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
            w.write("<model unit=\"millimeter\" xml:lang=\"en-US\" "
                    + "xmlns=\"http://schemas.microsoft.com/3dmanufacturing/core/2015/02\">\n");
            w.write(" <metadata name=\"Title\">" + xml(name) + "</metadata>\n");
            w.write(" <metadata name=\"Application\">PrintCraft</metadata>\n");
            w.write(" <resources>\n");
            w.write("  <basematerials id=\"1\">\n");
            for (Part p : parts) {
                w.write(String.format(Locale.ROOT, "   <base name=\"%s\" displaycolor=\"#%06XFF\"/>\n", matName(p), p.color));
            }
            w.write("  </basematerials>\n");
            for (int i = 0; i < parts.size(); i++) {
                Part p = parts.get(i);
                w.write(String.format(Locale.ROOT, "  <object id=\"%d\" name=\"%s\" type=\"model\" pid=\"1\" pindex=\"%d\">\n",
                        i + 2, xml(name + " - " + matName(p)), i));
                w.write("   <mesh>\n    <vertices>\n");
                for (float[] v : p.verts) {
                    w.write(String.format(Locale.ROOT, "     <vertex x=\"%.4f\" y=\"%.4f\" z=\"%.4f\"/>\n", v[0], v[1], v[2]));
                }
                w.write("    </vertices>\n    <triangles>\n");
                for (int[] t : p.tris) {
                    w.write("     <triangle v1=\"" + t[0] + "\" v2=\"" + t[1] + "\" v3=\"" + t[2] + "\"/>\n");
                }
                w.write("    </triangles>\n   </mesh>\n  </object>\n");
            }
            int whole = parts.size() + 2;
            if (parts.size() > 1) {
                w.write("  <object id=\"" + whole + "\" name=\"" + xml(name) + "\" type=\"model\">\n   <components>\n");
                for (int i = 0; i < parts.size(); i++) {
                    w.write("    <component objectid=\"" + (i + 2) + "\"/>\n");
                }
                w.write("   </components>\n  </object>\n");
            }
            w.write(" </resources>\n <build>\n");
            // sit it in the middle of a 256 mm bed
            w.write("  <item objectid=\"" + (parts.size() > 1 ? whole : 2) + "\" transform=\"1 0 0 0 1 0 0 0 1 128 128 0\"/>\n");
            w.write(" </build>\n</model>\n");
            w.flush();
            zip.closeEntry();
        }
    }

    private static String xml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    /** Rough triangle count for a status line (without writing anything). */
    public static int triangles(List<Part> parts) {
        int n = 0;
        for (Part p : parts) {
            n += p.tris.size();
        }
        return n;
    }
}
