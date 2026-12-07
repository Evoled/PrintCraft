package com.evoled.printcraft.common.storage;

import com.evoled.printcraft.PrintCraft;
import com.evoled.printcraft.common.FloppyFiles;
import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.component.PrintedModelData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * PrintCraft's own file storage, kept as real files in the world save (like ComputerCraft's
 * {@code computercraft/computer/<id>}, but ours):
 * <pre>
 *   saves/&lt;world&gt;/printcraft/computers/&lt;id&gt;/   a Slicer Workstation's or Laptop's storage
 *   saves/&lt;world&gt;/printcraft/drives/&lt;id&gt;/      a Flash Drive
 * </pre>
 * Models are saved as PrintCraft G-code ({@code <name>.gcode}: real G-code with the full model in a
 * comment block, see {@link ModelFile}) or, if the config's {@code drive_format} is {@code pcm}, as
 * {@code <name>.pcm} (compressed NBT, smaller). Both kinds always load. Any other {@code .gcode},
 * {@code .gco} or {@code .g} file you copy into one of these folders shows up too, sliced like a floppy's. Each computer and drive
 * gets a number the first time it stores something, and keeps it (the drive item and a broken
 * computer's item carry it).
 */
public final class DeviceStorage {
    public static final String MODEL_EXT = ".pcm";
    public static final String GCODE_EXT = ".gcode";

    /** The extension new saves get, from the config. */
    public static String saveExt() {
        return com.evoled.printcraft.common.PrintCraftConfig.driveFormatPcm ? MODEL_EXT : GCODE_EXT;
    }

    public enum Kind {
        COMPUTER("computers"), DRIVE("drives");

        final String folder;

        Kind(String folder) {
            this.folder = folder;
        }
    }

    /** One file: where it lives and what's in it. */
    public record Entry(Path path, PrintedModelData data) {
    }

    private static final Map<String, List<Entry>> CACHE = new HashMap<>();

    private DeviceStorage() {
    }

    private static Path root(MinecraftServer server, Kind kind) {
        return server.getWorldPath(LevelResource.ROOT).resolve("printcraft").resolve(kind.folder);
    }

    public static Path dir(MinecraftServer server, Kind kind, int id) {
        return root(server, kind).resolve(Integer.toString(id));
    }

    /** A new, unused number for a computer or drive (and its empty folder). */
    public static synchronized int newId(MinecraftServer server, Kind kind) {
        Path root = root(server, kind);
        int next = 0;
        try {
            Files.createDirectories(root);
            try (Stream<Path> s = Files.list(root)) {
                for (Path p : (Iterable<Path>) s::iterator) {
                    try {
                        next = Math.max(next, Integer.parseInt(p.getFileName().toString()) + 1);
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
            Files.createDirectories(root.resolve(Integer.toString(next)));
        } catch (IOException ex) {
            PrintCraft.LOGGER.warn("Couldn't create storage folder for {} {}", kind, next, ex);
        }
        return next;
    }

    /** Every file in a device's folder, oldest first. */
    public static synchronized List<Entry> list(MinecraftServer server, Kind kind, int id) {
        if (server == null || id < 0) {
            return List.of();
        }
        Path dir = dir(server, kind, id);
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        List<Path> paths = new ArrayList<>();
        StringBuilder sig = new StringBuilder(dir.toString());
        try (Stream<Path> s = Files.list(dir)) {
            for (Path p : (Iterable<Path>) s::iterator) {
                String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
                if (Files.isRegularFile(p) && (n.endsWith(MODEL_EXT) || n.endsWith(".gcode") || n.endsWith(".gco") || n.endsWith(".g"))) {
                    paths.add(p);
                    sig.append('|').append(n).append(':').append(Files.size(p)).append(':')
                            .append(Files.getLastModifiedTime(p).toMillis());
                }
            }
        } catch (IOException ex) {
            return List.of();
        }
        List<Entry> cached = CACHE.get(sig.toString());
        if (cached != null) {
            return cached;
        }
        paths.sort(Comparator.comparingLong((Path p) -> {
            try {
                return Files.getLastModifiedTime(p).toMillis();
            } catch (IOException e) {
                return 0L;
            }
        }).thenComparing(p -> p.getFileName().toString()));
        List<Entry> out = new ArrayList<>();
        for (Path p : paths) {
            PrintedModelData d = read(p);
            if (d != null) {
                out.add(new Entry(p, d));
            }
        }
        CACHE.keySet().removeIf(k -> k.startsWith(dir + "|") || k.equals(dir.toString()));
        CACHE.put(sig.toString(), List.copyOf(out));
        return out;
    }

    public static List<PrintedModelData> files(MinecraftServer server, Kind kind, int id) {
        return list(server, kind, id).stream().map(Entry::data).toList();
    }

    private static PrintedModelData read(Path p) {
        String n = p.getFileName().toString();
        try {
            if (n.toLowerCase(Locale.ROOT).endsWith(MODEL_EXT)) {
                CompoundTag tag = NbtIo.readCompressed(p, NbtAccounter.unlimitedHeap());
                return PrintedModelData.CODEC.parse(NbtOps.INSTANCE, tag.get("Model")).result().orElse(null);
            }
            try (java.io.Reader r = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
                PrintedModelData embedded = ModelFile.readFrom(r);
                if (embedded != null) {
                    return embedded; // PrintCraft G-code: the exact model, no slicing
                }
            }
            return FloppyFiles.slice(n.substring(0, n.lastIndexOf('.')), Files.readString(p, StandardCharsets.UTF_8));
        } catch (Exception ex) {
            PrintCraft.LOGGER.warn("Couldn't read {}: {}", p, ex.getMessage());
            return null;
        }
    }

    /**
     * Saves a model (replacing one of the same name). If the device is full the oldest file is deleted
     * first. Returns true if something had to go.
     */
    public static synchronized boolean save(MinecraftServer server, Kind kind, int id, PrintedModelData file, int capacity) {
        Path dir = dir(server, kind, id);
        String base = safeName(file.name());
        Path target = dir.resolve(base + saveExt());
        // the same name in the other format is the same file: replace it
        Path other = dir.resolve(base + (saveExt().equals(MODEL_EXT) ? GCODE_EXT : MODEL_EXT));
        boolean dropped = false;
        try {
            Files.createDirectories(dir);
            boolean replacing = Files.exists(target) || Files.exists(other);
            Files.deleteIfExists(other);
            if (!replacing) {
                List<Entry> existing = list(server, kind, id);
                for (int i = 0; existing.size() - i >= capacity && i < existing.size(); i++) {
                    Files.deleteIfExists(existing.get(i).path());
                    dropped = true;
                }
            }
            if (target.getFileName().toString().endsWith(MODEL_EXT)) {
                CompoundTag tag = new CompoundTag();
                PrintedModelData.CODEC.encodeStart(NbtOps.INSTANCE, file).result().ifPresent(t -> tag.put("Model", t));
                NbtIo.writeCompressed(tag, target);
            } else {
                Files.writeString(target, ModelFile.toGcode(file), StandardCharsets.UTF_8);
            }
        } catch (IOException | RuntimeException ex) {
            PrintCraft.LOGGER.warn("Couldn't save {} to {}", file.name(), dir, ex);
        }
        return dropped;
    }

    public static synchronized void delete(MinecraftServer server, Kind kind, int id, int index) {
        List<Entry> files = list(server, kind, id);
        if (index >= 0 && index < files.size()) {
            try {
                Files.deleteIfExists(files.get(index).path());
            } catch (IOException ex) {
                PrintCraft.LOGGER.warn("Couldn't delete {}", files.get(index).path(), ex);
            }
        }
    }

    /** A file name for a model name: letters, digits, spaces, dashes and underscores. */
    public static String safeName(String name) {
        String s = name == null ? "" : name.replaceAll("[^A-Za-z0-9 _()-]+", "_").trim();
        if (s.isEmpty()) {
            s = "model";
        }
        return s.length() > 48 ? s.substring(0, 48) : s;
    }

    // ================================================================== Flash Drives

    /** The drive's number, giving it one (and moving any files stored the old way onto disk). */
    public static int driveId(MinecraftServer server, ItemStack drive) {
        Integer id = drive.get(ModContent.DRIVE_ID);
        if (id != null) {
            return id;
        }
        int newId = newId(server, Kind.DRIVE);
        drive.set(ModContent.DRIVE_ID, newId);
        // drives from before: files were kept on the item
        List<PrintedModelData> legacy = new ArrayList<>();
        PrintedModelData single = drive.get(ModContent.PRINTED_MODEL);
        if (single != null) {
            legacy.add(single);
        }
        List<PrintedModelData> old = drive.get(ModContent.DRIVE_FILES);
        if (old != null) {
            legacy.addAll(old);
        }
        for (PrintedModelData f : legacy) {
            save(server, Kind.DRIVE, newId, f, com.evoled.printcraft.common.component.DriveFiles.USB_CAPACITY);
        }
        drive.remove(ModContent.PRINTED_MODEL);
        drive.remove(ModContent.DRIVE_FILES);
        updateIndex(server, drive);
        return newId;
    }

    public static List<PrintedModelData> driveFiles(MinecraftServer server, ItemStack drive) {
        if (server == null || drive.isEmpty()) {
            return List.of();
        }
        List<PrintedModelData> files = files(server, Kind.DRIVE, driveId(server, drive));
        updateIndex(server, drive);
        return files;
    }

    public static boolean addToDrive(MinecraftServer server, ItemStack drive, PrintedModelData file) {
        boolean dropped = save(server, Kind.DRIVE, driveId(server, drive), file,
                com.evoled.printcraft.common.component.DriveFiles.USB_CAPACITY);
        updateIndex(server, drive);
        return dropped;
    }

    public static void deleteFromDrive(MinecraftServer server, ItemStack drive, int index) {
        delete(server, Kind.DRIVE, driveId(server, drive), index);
        updateIndex(server, drive);
    }

    /** Keeps the list of file names on the drive item up to date (for its tooltip and the XL's monitor). */
    private static void updateIndex(MinecraftServer server, ItemStack drive) {
        Integer id = drive.get(ModContent.DRIVE_ID);
        if (id == null) {
            return;
        }
        List<String> names = files(server, Kind.DRIVE, id).stream().map(PrintedModelData::name).toList();
        if (!names.equals(drive.get(ModContent.DRIVE_INDEX))) {
            drive.set(ModContent.DRIVE_INDEX, names);
        }
    }

    /** File names on a drive, as far as the item knows (works on the client). */
    public static List<String> driveNames(ItemStack drive) {
        List<String> names = drive.get(ModContent.DRIVE_INDEX);
        if (names != null) {
            return names;
        }
        List<String> out = new ArrayList<>();
        PrintedModelData single = drive.get(ModContent.PRINTED_MODEL);
        if (single != null) {
            out.add(single.name());
        }
        List<PrintedModelData> old = drive.get(ModContent.DRIVE_FILES);
        if (old != null) {
            old.forEach(f -> out.add(f.name()));
        }
        return out;
    }
}
