package com.evoled.printcraft.common.component;

import com.evoled.printcraft.core.GcodeParser;
import com.evoled.printcraft.core.VoxelModel;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Immutable printed-model data stored on printed model items and blocks (and on printer jobs).
 * Voxels hold 0 for empty or (tool + 1); palette maps tool -> RGB colour of the filament used.
 * <p>
 * Extras: {@code materials} maps tool -> filament material ordinal (-1 = unknown, shown as plain
 * plastic); {@code sourceItem} is the id of the item a scan was taken from (prints as a replica of it);
 * {@code minResolution} is the detail a structure scan needs (the printer's nozzle must reach it).
 */
public final class PrintedModelData {
    public static final int NO_COLOR = -1;

    public static final Codec<PrintedModelData> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("res").forGetter(PrintedModelData::resolution),
            Codec.BYTE_BUFFER.fieldOf("voxels").forGetter(d -> ByteBuffer.wrap(VoxelModel.rleEncode(d.voxels))),
            Codec.INT.listOf().fieldOf("palette").forGetter(PrintedModelData::paletteList),
            Codec.STRING.optionalFieldOf("name", "").forGetter(PrintedModelData::name),
            Codec.INT.listOf().optionalFieldOf("materials", List.of()).forGetter(PrintedModelData::materialList),
            Codec.STRING.optionalFieldOf("source", "").forGetter(PrintedModelData::sourceItem),
            Codec.INT.optionalFieldOf("min_res", 0).forGetter(PrintedModelData::minResolution),
            Codec.INT.optionalFieldOf("defects", 0).forGetter(PrintedModelData::defects),
            Codec.INT.optionalFieldOf("defect_seed", 0).forGetter(PrintedModelData::defectSeed),
            Codec.INT.optionalFieldOf("scale", 1).forGetter(PrintedModelData::scale)
    ).apply(i, PrintedModelData::fromCodec));

    public static final StreamCodec<ByteBuf, PrintedModelData> STREAM_CODEC = StreamCodec.of(
            (buf, d) -> {
                FriendlyByteBuf f = new FriendlyByteBuf(buf);
                f.writeVarInt(d.resolution);
                f.writeByteArray(VoxelModel.rleEncode(d.voxels));
                for (int c : d.palette) {
                    f.writeInt(c);
                }
                f.writeUtf(d.name, 128);
                for (int m : d.materials) {
                    f.writeByte(m);
                }
                f.writeUtf(d.sourceItem, 256);
                f.writeVarInt(d.minResolution);
                f.writeVarInt(d.defects);
                f.writeInt(d.defectSeed);
                f.writeVarInt(d.scale);
            },
            buf -> {
                FriendlyByteBuf f = new FriendlyByteBuf(buf);
                int res = f.readVarInt();
                byte[] rle = f.readByteArray(1 << 20);
                int[] pal = new int[GcodeParser.MAX_TOOLS];
                for (int i = 0; i < pal.length; i++) {
                    pal[i] = f.readInt();
                }
                String name = f.readUtf(128);
                int[] mats = new int[GcodeParser.MAX_TOOLS];
                for (int i = 0; i < mats.length; i++) {
                    mats[i] = f.readByte();
                }
                String source = f.readUtf(256);
                int minRes = f.readVarInt();
                int defects = f.readVarInt();
                int seed = f.readInt();
                int scale = f.readVarInt();
                return new PrintedModelData(res, VoxelModel.rleDecode(rle, res * res * res), pal, name, mats, source, minRes,
                        defects, seed, scale);
            });

    private final int resolution;
    private final byte[] voxels;
    private final int[] palette;
    private final String name;
    private final int[] materials;
    private final String sourceItem;
    private final int minResolution;
    /** {@link com.evoled.printcraft.core.PrintDefects} flags this print came out with, and their seed. */
    private final int defects;
    private final int defectSeed;
    /**
     * Blocks per model edge: 1 for everything a desktop printer makes; 2 or 3 for life-size statues
     * from the Delta printers (a 2-block cube holds a player at full size).
     */
    private final int scale;
    private final int hash;
    private int filledCache = -1;

    public PrintedModelData(int resolution, byte[] voxels, int[] palette, String name) {
        this(resolution, voxels, palette, name, null, "", 0);
    }

    public PrintedModelData(int resolution, byte[] voxels, int[] palette, String name, int[] materials, String sourceItem,
                            int minResolution) {
        this(resolution, voxels, palette, name, materials, sourceItem, minResolution, 0, 0);
    }

    public PrintedModelData(int resolution, byte[] voxels, int[] palette, String name, int[] materials, String sourceItem,
                            int minResolution, int defects, int defectSeed) {
        this(resolution, voxels, palette, name, materials, sourceItem, minResolution, defects, defectSeed, 1);
    }

    public PrintedModelData(int resolution, byte[] voxels, int[] palette, String name, int[] materials, String sourceItem,
                            int minResolution, int defects, int defectSeed, int scale) {
        if (resolution < 1 || resolution > VoxelModel.MAX_RESOLUTION) {
            throw new IllegalArgumentException("Bad resolution " + resolution);
        }
        if (voxels.length != resolution * resolution * resolution) {
            throw new IllegalArgumentException("Voxel count mismatch");
        }
        this.resolution = resolution;
        this.voxels = voxels;
        this.palette = Arrays.copyOf(palette, GcodeParser.MAX_TOOLS);
        this.name = name == null ? "" : name;
        this.materials = new int[GcodeParser.MAX_TOOLS];
        Arrays.fill(this.materials, -1);
        if (materials != null) {
            System.arraycopy(materials, 0, this.materials, 0, Math.min(materials.length, this.materials.length));
        }
        this.sourceItem = sourceItem == null ? "" : sourceItem;
        this.minResolution = Math.max(0, minResolution);
        this.defects = defects;
        this.defectSeed = defectSeed;
        this.scale = Math.max(1, Math.min(MAX_SCALE, scale));
        int h = resolution;
        h = 31 * h + Arrays.hashCode(voxels);
        h = 31 * h + Arrays.hashCode(this.palette);
        h = 31 * h + this.name.hashCode();
        h = 31 * h + Arrays.hashCode(this.materials);
        h = 31 * h + this.sourceItem.hashCode();
        h = 31 * h + this.minResolution;
        h = 31 * h + defects;
        h = 31 * h + defectSeed;
        h = 31 * h + this.scale;
        this.hash = h;
    }

    public static PrintedModelData of(VoxelModel model, int[] palette, String name) {
        return new PrintedModelData(model.resolution(), model.raw().clone(), palette, name);
    }

    private static PrintedModelData fromCodec(int res, ByteBuffer buffer, List<Integer> pal, String name, List<Integer> mats,
                                              String source, int minRes, int defects, int seed, int scale) {
        ByteBuffer dup = buffer.duplicate();
        byte[] rle = new byte[dup.remaining()];
        dup.get(rle);
        int[] palette = new int[GcodeParser.MAX_TOOLS];
        Arrays.fill(palette, NO_COLOR);
        for (int i = 0; i < Math.min(pal.size(), palette.length); i++) {
            palette[i] = pal.get(i);
        }
        int[] materials = new int[GcodeParser.MAX_TOOLS];
        Arrays.fill(materials, -1);
        for (int i = 0; i < Math.min(mats.size(), materials.length); i++) {
            materials[i] = mats.get(i);
        }
        return new PrintedModelData(res, VoxelModel.rleDecode(rle, res * res * res), palette, name, materials, source, minRes,
                defects, seed, scale);
    }

    public int resolution() {
        return resolution;
    }

    /** Shared array - do not modify. */
    public byte[] voxels() {
        return voxels;
    }

    public int paletteColor(int tool) {
        return tool >= 0 && tool < palette.length ? palette[tool] : NO_COLOR;
    }

    public int[] palette() {
        return palette.clone();
    }

    private List<Integer> paletteList() {
        List<Integer> l = new ArrayList<>(palette.length);
        for (int c : palette) {
            l.add(c);
        }
        return l;
    }

    public String name() {
        return name;
    }

    public PrintedModelData withPalette(int[] newPalette) {
        return new PrintedModelData(resolution, voxels, newPalette, name, materials, sourceItem, minResolution, defects, defectSeed, scale);
    }

    public PrintedModelData withMaterials(int[] newMaterials) {
        return new PrintedModelData(resolution, voxels, palette, name, newMaterials, sourceItem, minResolution, defects, defectSeed, scale);
    }

    public PrintedModelData withSource(String itemId) {
        return new PrintedModelData(resolution, voxels, palette, name, materials, itemId, minResolution, defects, defectSeed, scale);
    }

    public PrintedModelData withMinResolution(int res) {
        return new PrintedModelData(resolution, voxels, palette, name, materials, sourceItem, res, defects, defectSeed, scale);
    }

    /** A copy with defects baked in: new voxels (lumps, holes, shifted layers) plus the flags for stringing. */
    public PrintedModelData withDefects(byte[] newVoxels, int newDefects, int seed) {
        return new PrintedModelData(resolution, newVoxels, palette, name, materials, sourceItem, minResolution, newDefects, seed, scale);
    }

    /** Largest life-size statue: a 3-block cube (the Delta XL's build volume). */
    public static final int MAX_SCALE = 3;

    public int scale() {
        return scale;
    }

    /** A copy printed at another size (blocks per model edge). */
    public PrintedModelData withScale(int newScale) {
        return new PrintedModelData(resolution, voxels, palette, name, materials, sourceItem, minResolution, defects, defectSeed,
                newScale);
    }

    public int defects() {
        return defects;
    }

    public int defectSeed() {
        return defectSeed;
    }

    /** Filament material ordinal per tool (-1 = unknown). */
    public int material(int tool) {
        return tool >= 0 && tool < materials.length ? materials[tool] : -1;
    }

    public int[] materials() {
        return materials.clone();
    }

    private List<Integer> materialList() {
        List<Integer> l = new ArrayList<>(materials.length);
        for (int m : materials) {
            l.add(m);
        }
        return l;
    }

    /** Registry id of the item this was scanned from ("" if not an item scan). */
    public String sourceItem() {
        return sourceItem;
    }

    /** Detail (voxels per side) a printer must reach to print this, or 0 for any. */
    public int minResolution() {
        return minResolution;
    }

    public VoxelModel toVoxelModel() {
        return new VoxelModel(resolution, voxels);
    }

    public int filledCount() {
        if (filledCache < 0) {
            int n = 0;
            for (byte b : voxels) {
                if (b != 0) {
                    n++;
                }
            }
            filledCache = n;
        }
        return filledCache;
    }

    /** Bounding box of filled voxels as {minX,minY,minZ,maxX,maxY,maxZ} (max exclusive), or null if empty. */
    public int[] bounds() {
        int minX = resolution, minY = resolution, minZ = resolution, maxX = -1, maxY = -1, maxZ = -1;
        for (int y = 0; y < resolution; y++) {
            for (int z = 0; z < resolution; z++) {
                for (int x = 0; x < resolution; x++) {
                    if (voxels[(y * resolution + z) * resolution + x] != 0) {
                        minX = Math.min(minX, x);
                        minY = Math.min(minY, y);
                        minZ = Math.min(minZ, z);
                        maxX = Math.max(maxX, x);
                        maxY = Math.max(maxY, y);
                        maxZ = Math.max(maxZ, z);
                    }
                }
            }
        }
        if (maxX < 0) {
            return null;
        }
        return new int[]{minX, minY, minZ, maxX + 1, maxY + 1, maxZ + 1};
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof PrintedModelData other)) {
            return false;
        }
        return hash == other.hash && resolution == other.resolution && name.equals(other.name)
                && Arrays.equals(palette, other.palette) && Arrays.equals(voxels, other.voxels)
                && Arrays.equals(materials, other.materials) && sourceItem.equals(other.sourceItem)
                && minResolution == other.minResolution && defects == other.defects && defectSeed == other.defectSeed
                && scale == other.scale;
    }

    @Override
    public int hashCode() {
        return hash;
    }
}
