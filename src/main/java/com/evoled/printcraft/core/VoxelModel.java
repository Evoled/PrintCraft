package com.evoled.printcraft.core;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;

/**
 * A cubic voxel grid. Each cell holds 0 (empty) or 1..4 (tool index + 1).
 * Index layout: (y * res + z) * res + x, with Y up (Minecraft orientation).
 */
public final class VoxelModel {
    /** 64 is for life-size statues on the Delta printers (0.1 mm nozzle); everything else tops out at 32. */
    public static final int MAX_RESOLUTION = 64;

    private final int resolution;
    private final byte[] voxels;

    public VoxelModel(int resolution, byte[] voxels) {
        if (resolution < 1 || resolution > MAX_RESOLUTION) {
            throw new IllegalArgumentException("Bad resolution " + resolution);
        }
        if (voxels.length != resolution * resolution * resolution) {
            throw new IllegalArgumentException("Voxel array size mismatch");
        }
        this.resolution = resolution;
        this.voxels = voxels;
    }

    public static VoxelModel empty(int resolution) {
        return new VoxelModel(resolution, new byte[resolution * resolution * resolution]);
    }

    public int resolution() {
        return resolution;
    }

    /** The backing array. Callers must not modify it after the model is shared. */
    public byte[] raw() {
        return voxels;
    }

    public int index(int x, int y, int z) {
        return (y * resolution + z) * resolution + x;
    }

    public int get(int x, int y, int z) {
        return voxels[index(x, y, z)];
    }

    public void set(int x, int y, int z, int value) {
        voxels[index(x, y, z)] = (byte) value;
    }

    public int filledCount() {
        int n = 0;
        for (byte b : voxels) {
            if (b != 0) {
                n++;
            }
        }
        return n;
    }

    /** Number of voxels per tool (index 0..3). */
    public int[] countsPerTool() {
        int[] c = new int[GcodeParser.MAX_TOOLS];
        for (byte b : voxels) {
            if (b > 0 && b <= c.length) {
                c[b - 1]++;
            }
        }
        return c;
    }

    /** Nearest-neighbour resample to another resolution (keeps tool values). */
    public VoxelModel resample(int newRes) {
        if (newRes == resolution) {
            return new VoxelModel(resolution, voxels.clone());
        }
        VoxelModel out = VoxelModel.empty(newRes);
        for (int y = 0; y < newRes; y++) {
            int sy = Math.min(resolution - 1, (int) ((y + 0.5) * resolution / newRes));
            for (int z = 0; z < newRes; z++) {
                int sz = Math.min(resolution - 1, (int) ((z + 0.5) * resolution / newRes));
                for (int x = 0; x < newRes; x++) {
                    int sx = Math.min(resolution - 1, (int) ((x + 0.5) * resolution / newRes));
                    out.set(x, y, z, get(sx, sy, sz));
                }
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- serialisation

    /** Run-length encoding: repeated (value byte, run length varint). */
    public static byte[] rleEncode(byte[] data) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(16, data.length / 8));
        int i = 0;
        while (i < data.length) {
            byte v = data[i];
            int run = 1;
            while (i + run < data.length && data[i + run] == v) {
                run++;
            }
            out.write(v);
            writeVarInt(out, run);
            i += run;
        }
        return out.toByteArray();
    }

    public static byte[] rleDecode(byte[] rle, int expectedLength) {
        byte[] out = new byte[expectedLength];
        int pos = 0;
        int[] cursor = {0};
        while (cursor[0] < rle.length) {
            byte v = rle[cursor[0]++];
            int run = readVarInt(rle, cursor);
            if (run <= 0 || pos + run > expectedLength) {
                throw new IllegalArgumentException("Corrupt voxel data");
            }
            Arrays.fill(out, pos, pos + run, v);
            pos += run;
        }
        if (pos != expectedLength) {
            throw new IllegalArgumentException("Voxel data length mismatch");
        }
        return out;
    }

    /** Compact transport form: [resolution byte] + RLE body. */
    public byte[] encode() {
        byte[] body = rleEncode(voxels);
        byte[] out = new byte[body.length + 1];
        out[0] = (byte) resolution;
        System.arraycopy(body, 0, out, 1, body.length);
        return out;
    }

    public static VoxelModel decode(byte[] data) {
        if (data.length < 1) {
            throw new IllegalArgumentException("Empty voxel payload");
        }
        int res = data[0] & 0xFF;
        if (res < 1 || res > MAX_RESOLUTION) {
            throw new IllegalArgumentException("Bad resolution " + res);
        }
        byte[] body = Arrays.copyOfRange(data, 1, data.length);
        byte[] vox = rleDecode(body, res * res * res);
        for (byte b : vox) {
            if (b < 0 || b > GcodeParser.MAX_TOOLS) {
                throw new IllegalArgumentException("Bad voxel value " + b);
            }
        }
        return new VoxelModel(res, vox);
    }

    private static void writeVarInt(ByteArrayOutputStream out, int value) {
        while ((value & ~0x7F) != 0) {
            out.write((value & 0x7F) | 0x80);
            value >>>= 7;
        }
        out.write(value);
    }

    private static int readVarInt(byte[] in, int[] cursor) {
        int value = 0;
        int shift = 0;
        while (true) {
            if (cursor[0] >= in.length) {
                throw new IllegalArgumentException("Truncated varint");
            }
            byte b = in[cursor[0]++];
            value |= (b & 0x7F) << shift;
            if ((b & 0x80) == 0) {
                return value;
            }
            shift += 7;
            if (shift > 28) {
                throw new IllegalArgumentException("Varint too long");
            }
        }
    }
}
