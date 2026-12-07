package com.evoled.printcraft.common.storage;

import com.evoled.printcraft.PrintCraft;
import com.evoled.printcraft.common.component.PrintedModelData;
import com.evoled.printcraft.core.SampleGcode;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.Locale;

/**
 * PrintCraft G-code: a real, printable G-code file with the full PrintCraft model tucked into
 * comment lines at the top.
 * <pre>
 *   ; PRINTCRAFT_MODEL_BEGIN v1
 *   ; PCM H4sIAAAAAAAA/+3dB3gU1RqA4dmEJBAIhN5...
 *   ; PCM ...
 *   ; PRINTCRAFT_MODEL_END
 *   G90 ...                                 (ordinary G-code from here on)
 * </pre>
 * Anything that only understands G-code (a ComputerCraft {@code print3d}, a real slicer's preview, a
 * real printer) skips comments and sees an ordinary print. PrintCraft finds the block and loads the
 * model exactly as it was saved: every colour, the full detail, the material per tool, the life-size
 * scale and where it was scanned from. G-code without the block is sliced like any other file.
 */
public final class ModelFile {
    public static final String BEGIN = "; PRINTCRAFT_MODEL_BEGIN";
    public static final String DATA = "; PCM ";
    public static final String END = "; PRINTCRAFT_MODEL_END";
    public static final int VERSION = 1;
    /** Data characters per comment line (keeps lines short for firmware and editors). */
    private static final int LINE = 76;
    /** The block is always at the top; give up after this many characters without finding it. */
    private static final int SEARCH_LIMIT = 4096;

    private ModelFile() {
    }

    /** The whole file: a readable header, the embedded model, then G-code that prints it. */
    public static String toGcode(PrintedModelData file) {
        StringBuilder out = new StringBuilder(1 << 16);
        out.append("; ").append(file.name()).append(" - saved by PrintCraft\n");
        out.append("; detail ").append(file.resolution());
        if (file.scale() > 1) {
            out.append(", life-size ").append(file.scale()).append(" blocks");
        }
        if (file.minResolution() > 0) {
            out.append(", needs ").append(file.minResolution()).append(" detail");
        }
        out.append('\n');
        StringBuilder colours = new StringBuilder();
        for (int t = 0; t < 8; t++) {
            int c = file.paletteColor(t);
            if (c != PrintedModelData.NO_COLOR) {
                colours.append(colours.isEmpty() ? "" : " ").append('T').append(t).append('=')
                        .append(String.format(Locale.ROOT, "#%06X", c & 0xFFFFFF));
            }
        }
        if (!colours.isEmpty()) {
            out.append("; colours ").append(colours).append('\n');
        }
        out.append(embed(file));
        out.append(SampleGcode.fromModel(file.toVoxelModel(), file.name()));
        return out.toString();
    }

    /** Just the comment block holding the model (ends with a newline). */
    public static String embed(PrintedModelData file) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Version", VERSION);
        PrintedModelData.CODEC.encodeStart(NbtOps.INSTANCE, file).result().ifPresent(t -> tag.put("Model", t));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try {
            NbtIo.writeCompressed(tag, bytes);
        } catch (IOException ex) {
            throw new IllegalStateException("Couldn't pack " + file.name(), ex);
        }
        String data = Base64.getEncoder().encodeToString(bytes.toByteArray());
        StringBuilder out = new StringBuilder(data.length() + data.length() / LINE * 8 + 64);
        out.append(BEGIN).append(" v").append(VERSION).append('\n');
        for (int i = 0; i < data.length(); i += LINE) {
            out.append(DATA).append(data, i, Math.min(data.length(), i + LINE)).append('\n');
        }
        out.append(END).append('\n');
        return out.toString();
    }

    /** True if the text starts with a PrintCraft model block (cheap: only looks at the top). */
    public static boolean hasModel(String gcode) {
        return gcode != null && gcode.substring(0, Math.min(gcode.length(), SEARCH_LIMIT)).contains(BEGIN);
    }

    /**
     * The model embedded in PrintCraft G-code, or null if there isn't one (or it's damaged, in which
     * case the caller slices the G-code instead).
     */
    public static PrintedModelData read(String gcode) {
        if (!hasModel(gcode)) {
            return null;
        }
        int start = gcode.indexOf(BEGIN);
        int end = gcode.indexOf(END, start);
        if (end < 0) {
            return null;
        }
        StringBuilder data = new StringBuilder(end - start);
        for (String line : gcode.substring(start, end).split("\n")) {
            String l = line.strip();
            if (l.startsWith(DATA.strip())) {
                data.append(l.substring(DATA.strip().length()).strip());
            }
        }
        try {
            byte[] raw = Base64.getDecoder().decode(data.toString());
            CompoundTag tag = NbtIo.readCompressed(new ByteArrayInputStream(raw), NbtAccounter.unlimitedHeap());
            if (tag.getInt("Version") > VERSION) {
                PrintCraft.LOGGER.warn("A PrintCraft G-code file is from a newer version; slicing its G-code instead");
                return null;
            }
            Tag model = tag.get("Model");
            return model == null ? null : PrintedModelData.CODEC.parse(NbtOps.INSTANCE, model).result().orElse(null);
        } catch (Exception ex) {
            PrintCraft.LOGGER.warn("The PrintCraft block in a G-code file is damaged ({}); slicing its G-code instead", ex.getMessage());
            return null;
        }
    }

    /**
     * Reads just enough of a G-code stream to find an embedded model: the top of the file, and if a
     * block starts there, up to its end. Null if there's no (readable) block. Doesn't close the reader.
     */
    public static PrintedModelData readFrom(java.io.Reader reader) throws IOException {
        StringBuilder text = new StringBuilder(SEARCH_LIMIT);
        char[] buf = new char[8192];
        boolean found = false;
        int n;
        while ((n = reader.read(buf)) > 0) {
            text.append(buf, 0, n);
            if (!found) {
                found = hasModel(text.toString());
                if (!found && text.length() >= SEARCH_LIMIT) {
                    return null;
                }
            }
            if (found && text.indexOf(END) >= 0) {
                return read(text.toString());
            }
        }
        return found ? read(text.toString()) : null;
    }

    /** Reads a G-code file the best way: the embedded model if it has one, otherwise sliced. */
    public static PrintedModelData load(String name, String gcode) {
        PrintedModelData embedded = read(gcode);
        if (embedded != null) {
            return embedded;
        }
        return com.evoled.printcraft.common.FloppyFiles.slice(name, gcode);
    }
}
