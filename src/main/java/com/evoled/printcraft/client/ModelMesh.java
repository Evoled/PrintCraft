package com.evoled.printcraft.client;

import com.evoled.printcraft.PrintCraft;
import com.evoled.printcraft.common.component.PrintedModelData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * A pre-built list of exposed voxel faces in model space (0..1 cube). Built once per model / progress
 * step and replayed every frame, so only visible faces are ever sent to the GPU.
 */
public final class ModelMesh {
    /** Strip of 8 surface finishes (tile 0 is plain white, used for solid boxes). */
    public static final ResourceLocation FINISHES = PrintCraft.id("textures/misc/finishes.png");
    /** finishes.png is a strip of 16 tiles: 0-7 the filament finishes, then the machine materials. */
    private static final float TILE = 1f / 16f;
    /** Added to a quad's finish tile when its filament glows in the dark. */
    private static final int GLOW_FLAG = 100;
    /** Tiles of finishes.png for machine parts; their LabPBR maps make them read as metal, plastic or light under shaders. */
    public static final int MACHINE_AUTO = -1, MACHINE_PLAIN = 0, MACHINE_METAL = 8, MACHINE_DARK = 9, MACHINE_LIGHT = 10;
    public static final int DEFAULT_COLOR = 0xD8D8D8;
    private static final int FLOATS_PER_QUAD = 17; // 4 * xyz, normal xyz, colour, finish

    /** Face corner offsets for +X,-X,+Y,-Y,+Z,-Z (counter-clockwise seen from outside). */
    private static final int[][][] FACES = {
            {{1, 0, 0}, {1, 1, 0}, {1, 1, 1}, {1, 0, 1}},   // +X
            {{0, 0, 1}, {0, 1, 1}, {0, 1, 0}, {0, 0, 0}},   // -X
            {{0, 1, 0}, {0, 1, 1}, {1, 1, 1}, {1, 1, 0}},   // +Y
            {{0, 0, 1}, {0, 0, 0}, {1, 0, 0}, {1, 0, 1}},   // -Y
            {{1, 0, 1}, {1, 1, 1}, {0, 1, 1}, {0, 0, 1}},   // +Z
            {{0, 0, 0}, {0, 1, 0}, {1, 1, 0}, {1, 0, 0}},   // -Z
    };
    private static final int[][] NORMALS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    private final float[] data;
    private final int quads;

    private ModelMesh(float[] data, int quads) {
        this.data = data;
        this.quads = quads;
    }

    public static RenderType renderType() {
        return RenderType.entityCutoutNoCull(FINISHES);
    }

    public static ModelMesh build(PrintedModelData model) {
        return build(model.resolution(), model.voxels(), model.palette(), model.materials(), null, 0, model.defects(),
                model.defectSeed());
    }

    public static ModelMesh build(int res, byte[] voxels, int[] palette, @Nullable int[] order, int count) {
        return build(res, voxels, palette, null, order, count);
    }

    /**
     * @param order if non-null, only the first {@code count} voxels of this order are shown
     *              (partially printed model)
     */
    /**
     * @param materials filament material ordinal per tool (picks the surface finish), or null for plain plastic
     */
    public static ModelMesh build(int res, byte[] voxels, int[] palette, @Nullable int[] materials, @Nullable int[] order,
                                  int count) {
        return build(res, voxels, palette, materials, order, count, 0, 0);
    }

    /**
     * @param defects {@link com.evoled.printcraft.core.PrintDefects} flags; stringing adds thin hairs of plastic
     */
    public static ModelMesh build(int res, byte[] voxels, int[] palette, @Nullable int[] materials, @Nullable int[] order,
                                  int count, int defects, long defectSeed) {
        int[] finishes = new int[palette.length];
        for (int t = 0; t < finishes.length; t++) {
            int m = materials != null && t < materials.length ? materials[t] : -1;
            finishes[t] = m < 0 ? com.evoled.printcraft.common.FilamentMaterial.FINISH_PLASTIC
                    : com.evoled.printcraft.common.FilamentMaterial.byOrdinal(m).finish();
            if (com.evoled.printcraft.common.Glow.isGlow(m)) {
                finishes[t] += GLOW_FLAG; // glow-in-the-dark: drawn brighter when charged
            }
        }
        byte[] occ;
        if (order != null) {
            occ = new byte[voxels.length];
            int n = Math.min(count, order.length);
            for (int i = 0; i < n; i++) {
                occ[order[i]] = voxels[order[i]];
            }
        } else {
            occ = voxels;
        }
        float[] buf = new float[FLOATS_PER_QUAD * 256];
        int q = 0;
        float s = 1.0f / res;
        for (int y = 0; y < res; y++) {
            for (int z = 0; z < res; z++) {
                for (int x = 0; x < res; x++) {
                    int v = occ[(y * res + z) * res + x];
                    if (v == 0) {
                        continue;
                    }
                    int tool = v - 1;
                    int color = tool < palette.length && palette[tool] != PrintedModelData.NO_COLOR
                            ? palette[tool] : DEFAULT_COLOR;
                    for (int f = 0; f < 6; f++) {
                        int nx = x + NORMALS[f][0], ny = y + NORMALS[f][1], nz = z + NORMALS[f][2];
                        if (nx >= 0 && ny >= 0 && nz >= 0 && nx < res && ny < res && nz < res
                                && occ[(ny * res + nz) * res + nx] != 0) {
                            continue;
                        }
                        if ((q + 1) * FLOATS_PER_QUAD > buf.length) {
                            float[] grown = new float[buf.length * 2];
                            System.arraycopy(buf, 0, grown, 0, buf.length);
                            buf = grown;
                        }
                        int o = q * FLOATS_PER_QUAD;
                        for (int c = 0; c < 4; c++) {
                            buf[o++] = (x + FACES[f][c][0]) * s;
                            buf[o++] = (y + FACES[f][c][1]) * s;
                            buf[o++] = (z + FACES[f][c][2]) * s;
                        }
                        buf[o++] = NORMALS[f][0];
                        buf[o++] = NORMALS[f][1];
                        buf[o++] = NORMALS[f][2];
                        buf[o++] = Float.intBitsToFloat(color);
                        buf[o] = tool < finishes.length ? finishes[tool] : 1;
                        q++;
                    }
                }
            }
        }
        if ((defects & com.evoled.printcraft.core.PrintDefects.STRINGING) != 0) {
            float[][] hairs = com.evoled.printcraft.core.PrintDefects.strings(occ, res, defectSeed, Math.max(6, res));
            Builder b = new Builder(buf, q);
            for (float[] h : hairs) {
                int tool = (int) h[6];
                int color = tool < palette.length && palette[tool] != PrintedModelData.NO_COLOR ? palette[tool] : DEFAULT_COLOR;
                b.strand(h[0], h[1], h[2], h[3], h[4], h[5], 0.14f / res, 0.6f / res, color, 1);
            }
            buf = b.buf;
            q = b.quads;
        }
        return new ModelMesh(buf, q);
    }

    /** Builds a mesh of free-form strands (e.g. a spaghetti failure). */
    public static ModelMesh strands(java.util.function.Consumer<Builder> body) {
        Builder b = new Builder(new float[FLOATS_PER_QUAD * 64], 0);
        body.accept(b);
        return new ModelMesh(b.buf, b.quads);
    }

    /** Appends arbitrary quads to a mesh buffer. */
    public static final class Builder {
        float[] buf;
        int quads;

        Builder(float[] buf, int quads) {
            this.buf = buf;
            this.quads = quads;
        }

        public void quad(float[] p, float nx, float ny, float nz, int color, int finish) {
            if ((quads + 1) * FLOATS_PER_QUAD > buf.length) {
                float[] grown = new float[Math.max(buf.length * 2, FLOATS_PER_QUAD * 16)];
                System.arraycopy(buf, 0, grown, 0, buf.length);
                buf = grown;
            }
            int o = quads * FLOATS_PER_QUAD;
            System.arraycopy(p, 0, buf, o, 12);
            buf[o + 12] = nx;
            buf[o + 13] = ny;
            buf[o + 14] = nz;
            buf[o + 15] = Float.intBitsToFloat(color);
            buf[o + 16] = finish;
            quads++;
        }

        /**
         * A thin drooping strand of plastic from a to b: a few segments sagging by {@code sag}, each drawn as
         * two crossed ribbons {@code width} wide.
         */
        public void strand(float ax, float ay, float az, float bx, float by, float bz, float width, float sag, int color,
                           int finish) {
            int segs = 4;
            float px = ax, py = ay, pz = az;
            for (int i = 1; i <= segs; i++) {
                float t = i / (float) segs;
                float x = ax + (bx - ax) * t, z = az + (bz - az) * t;
                float y = ay + (by - ay) * t - sag * 4 * t * (1 - t);
                ribbon(px, py, pz, x, y, z, width, color, finish);
                px = x;
                py = y;
                pz = z;
            }
        }

        private void ribbon(float x0, float y0, float z0, float x1, float y1, float z1, float w, int color, int finish) {
            float dx = x1 - x0, dz = z1 - z0;
            float len = (float) Math.sqrt(dx * dx + dz * dz);
            float sx = len < 1e-5f ? w : -dz / len * w, sz = len < 1e-5f ? 0 : dx / len * w;
            // flat ribbon (seen from above) and an upright one (seen from the side)
            quad(new float[]{x0 - sx, y0, z0 - sz, x0 + sx, y0, z0 + sz, x1 + sx, y1, z1 + sz, x1 - sx, y1, z1 - sz},
                    0, 1, 0, color, finish);
            quad(new float[]{x0, y0 - w, z0, x0, y0 + w, z0, x1, y1 + w, z1, x1, y1 - w, z1},
                    len < 1e-5f ? 1 : -dz / len, 0, len < 1e-5f ? 0 : dx / len, color, finish);
        }
    }

    public int quadCount() {
        return quads;
    }

    public void render(PoseStack.Pose pose, VertexConsumer vc, int light, int overlay) {
        render(pose, vc, light, overlay, 0f);
    }

    /**
     * @param glow how charged the glow-in-the-dark parts are (0-1): they are lit at least that brightly,
     *             so they show up in the dark
     */
    public void render(PoseStack.Pose pose, VertexConsumer vc, int light, int overlay, float glow) {
        int glowLight = light;
        if (glow > 0) {
            int block = Math.max(net.minecraft.client.renderer.LightTexture.block(light), Math.round(4 + glow * 11));
            glowLight = net.minecraft.client.renderer.LightTexture.pack(Math.min(15, block),
                    net.minecraft.client.renderer.LightTexture.sky(light));
        }
        for (int i = 0; i < quads; i++) {
            int o = i * FLOATS_PER_QUAD;
            float nx = data[o + 12], ny = data[o + 13], nz = data[o + 14];
            int color = Float.floatToRawIntBits(data[o + 15]);
            float finish = data[o + 16];
            int quadLight = light;
            if (finish >= GLOW_FLAG) {
                finish -= GLOW_FLAG;
                quadLight = glowLight;
            }
            float u0 = finish * TILE + 0.002f, u1 = u0 + TILE - 0.004f;
            int r = (color >> 16) & 0xFF, g = (color >> 8) & 0xFF, b = color & 0xFF;
            for (int c = 0; c < 4; c++) {
                int p = o + c * 3;
                vc.addVertex(pose, data[p], data[p + 1], data[p + 2])
                        .setColor(r, g, b, 255)
                        .setUv(c == 0 || c == 1 ? u0 : u1, c == 1 || c == 2 ? 0f : 1f)
                        .setOverlay(overlay)
                        .setLight(quadLight)
                        .setNormal(pose, nx, ny, nz);
            }
        }
    }

    /** Emits a solid axis-aligned box directly (used for the print head and gantry). */
    public static void box(PoseStack.Pose pose, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1,
                           float z1, int color, int light, int overlay) {
        box(pose, vc, x0, y0, z0, x1, y1, z1, color, light, overlay, MACHINE_AUTO);
    }

    /**
     * Picks the machine material from a part's colour: light greys are bare metal (frames, rails, rods,
     * nozzles), near-black is powder-coat and rubber, anything coloured stays plain paint/plastic.
     */
    public static int machineFinish(int color) {
        int r = (color >> 16) & 0xFF, g = (color >> 8) & 0xFF, b = color & 0xFF;
        int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
        float sat = max == 0 ? 0f : (max - min) / (float) max;
        float lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f;
        if (sat < 0.16f && lum >= 0.33f) {
            return MACHINE_METAL;
        }
        if (lum < 0.2f) {
            return MACHINE_DARK;
        }
        return MACHINE_PLAIN;
    }

    public static void box(PoseStack.Pose pose, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1,
                           float z1, int color, int light, int overlay, int finish) {
        // parts drawn full-bright are lit lamps, LEDs and screens: give them the glowing material
        int tile = finish != MACHINE_AUTO ? finish : light == 0xF000F0 ? MACHINE_LIGHT : machineFinish(color);
        float u0 = tile * TILE + 0.002f, u1 = u0 + TILE - 0.004f;
        int r = (color >> 16) & 0xFF, g = (color >> 8) & 0xFF, b = color & 0xFF;
        float[] lo = {x0, y0, z0};
        float[] hi = {x1, y1, z1};
        for (int f = 0; f < 6; f++) {
            for (int c = 0; c < 4; c++) {
                float px = FACES[f][c][0] == 0 ? lo[0] : hi[0];
                float py = FACES[f][c][1] == 0 ? lo[1] : hi[1];
                float pz = FACES[f][c][2] == 0 ? lo[2] : hi[2];
                vc.addVertex(pose, px, py, pz)
                        .setColor(r, g, b, 255)
                        .setUv(c == 0 || c == 1 ? u0 : u1, c == 1 || c == 2 ? 0.01f : 0.99f)
                        .setOverlay(overlay)
                        .setLight(light)
                        .setNormal(pose, NORMALS[f][0], NORMALS[f][1], NORMALS[f][2]);
            }
        }
    }

    /**
     * A smooth round tube through {@code points} (block units): rings of {@code sides} vertices carried
     * along the curve with a rotation-minimising frame, so it never twists or pinches, joined by quads.
     * Used for PTFE feed tubes; the colour can carry a tint of the filament inside.
     */
    public static void tube(PoseStack.Pose pose, VertexConsumer vc, float[][] points, float radius, int color, int sides,
                            int light, int overlay) {
        int n = points.length;
        if (n < 2) {
            return;
        }
        float[][][] ring = new float[n][sides][];
        float[][][] norm = new float[n][sides][];
        org.joml.Vector3f t = new org.joml.Vector3f(), nrm = new org.joml.Vector3f(), bin = new org.joml.Vector3f();
        for (int i = 0; i < n; i++) {
            float[] a = points[Math.max(0, i - 1)], b = points[Math.min(n - 1, i + 1)];
            t.set(b[0] - a[0], b[1] - a[1], b[2] - a[2]);
            if (t.lengthSquared() < 1e-12f) {
                t.set(0, 1, 0);
            }
            t.normalize();
            if (i == 0) {
                // any vector across the tube to start the frame
                nrm.set(Math.abs(t.y) < 0.9f ? 0 : 1, Math.abs(t.y) < 0.9f ? 1 : 0, 0);
            }
            // parallel transport: keep the previous normal, minus its component along the new tangent
            nrm.sub(new org.joml.Vector3f(t).mul(nrm.dot(t)));
            if (nrm.lengthSquared() < 1e-12f) {
                nrm.set(1, 0, 0).sub(new org.joml.Vector3f(t).mul(t.x));
            }
            nrm.normalize();
            t.cross(nrm, bin).normalize();
            for (int k = 0; k < sides; k++) {
                double ang = 2 * Math.PI * k / sides;
                float c = (float) Math.cos(ang), s = (float) Math.sin(ang);
                float dx = nrm.x * c + bin.x * s, dy = nrm.y * c + bin.y * s, dz = nrm.z * c + bin.z * s;
                ring[i][k] = new float[]{points[i][0] + dx * radius, points[i][1] + dy * radius, points[i][2] + dz * radius};
                norm[i][k] = new float[]{dx, dy, dz};
            }
        }
        int r = (color >> 16) & 0xFF, g = (color >> 8) & 0xFF, b = color & 0xFF;
        int[][] quad = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
        for (int i = 0; i < n - 1; i++) {
            for (int k = 0; k < sides; k++) {
                for (int[] q : quad) {
                    int ii = i + q[0], kk = (k + q[1]) % sides;
                    float[] p = ring[ii][kk], nv = norm[ii][kk];
                    vc.addVertex(pose, p[0], p[1], p[2])
                            .setColor(r, g, b, 255)
                            .setUv(q[1] == 0 ? 0.002f : TILE - 0.002f, q[0] == 0 ? 0.01f : 0.99f)
                            .setOverlay(overlay)
                            .setLight(light)
                            .setNormal(pose, nv[0], nv[1], nv[2]);
                }
            }
        }
    }
}
