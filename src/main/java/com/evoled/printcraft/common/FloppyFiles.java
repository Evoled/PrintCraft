package com.evoled.printcraft.common;

import com.evoled.printcraft.PrintCraft;
import com.evoled.printcraft.common.block.ScannerBlockEntity;
import com.evoled.printcraft.common.component.PrintedModelData;
import com.evoled.printcraft.common.item.FlashDriveItem;
import com.evoled.printcraft.core.GcodeParser;
import com.evoled.printcraft.core.ParsedGcode;
import com.evoled.printcraft.core.VoxelModel;
import com.evoled.printcraft.core.Voxelizer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lets a ComputerCraft floppy act like a USB drive: the G-code files on it become models the slicer
 * computer and the Delta XL's monitor can use. Files PrintCraft wrote carry the full model and load
 * exactly; any other G-code is sliced (server side, at 32 detail). Results are cached until the
 * disk's files change.
 */
public final class FloppyFiles {
    /** Detail floppy G-code is sliced at; the computer resamples it to the chosen printer. */
    public static final int RES = 32;
    private static final Map<String, List<PrintedModelData>> CACHE = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, List<PrintedModelData>> eldest) {
            return size() > 32;
        }
    };

    private FloppyFiles() {
    }

    /** ComputerCraft is installed and this is one of its floppy disks. */
    public static boolean isFloppy(ItemStack stack) {
        return !stack.isEmpty() && ScannerBlockEntity.floppyWriter != null && ScannerBlockEntity.floppyWriter.accepts(stack);
    }

    /** A Flash Drive or (with ComputerCraft) a floppy. */
    public static boolean isMedia(ItemStack stack) {
        return stack.getItem() instanceof FlashDriveItem || isFloppy(stack);
    }

    /** The models on a floppy (server side only; empty for anything else). */
    public static synchronized List<PrintedModelData> read(MinecraftServer server, ItemStack disk) {
        if (server == null || !isFloppy(disk)) {
            return List.of();
        }
        String sig = ScannerBlockEntity.floppyWriter.signature(server, disk);
        if (sig.isEmpty()) {
            return List.of();
        }
        List<PrintedModelData> cached = CACHE.get(sig);
        if (cached != null) {
            return cached;
        }
        List<PrintedModelData> out = new ArrayList<>();
        for (String[] f : ScannerBlockEntity.floppyWriter.readFiles(server, disk)) {
            try {
                PrintedModelData d = com.evoled.printcraft.common.storage.ModelFile.load(f[0], f[1]);
                if (d != null) {
                    out.add(d);
                }
            } catch (Exception ex) {
                PrintCraft.LOGGER.warn("Couldn't slice {} from a floppy: {}", f[0], ex.getMessage());
            }
        }
        List<PrintedModelData> result = List.copyOf(out);
        CACHE.put(sig, result);
        return result;
    }

    /** Slices G-code text into a model at {@link #RES} detail (null if it lays down nothing). */
    public static PrintedModelData slice(String name, String gcode) {
        ParsedGcode g = GcodeParser.parse(gcode);
        VoxelModel m = Voxelizer.voxelize(g, RES);
        if (m.filledCount() == 0) {
            return null;
        }
        int[] pal = new int[GcodeParser.MAX_TOOLS];
        Arrays.fill(pal, PrintedModelData.NO_COLOR);
        return PrintedModelData.of(m, pal, name);
    }

    /** Files on a Flash Drive (from its folder on disk), or a floppy's sliced G-code. Server only. */
    public static List<PrintedModelData> files(MinecraftServer server, ItemStack media) {
        if (media.getItem() instanceof FlashDriveItem) {
            return com.evoled.printcraft.common.storage.DeviceStorage.driveFiles(server, media);
        }
        return read(server, media);
    }
}
