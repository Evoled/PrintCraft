package com.evoled.printcraft.client;

import com.evoled.printcraft.common.net.UploadModelPayload;
import com.evoled.printcraft.core.GcodeParser;
import com.evoled.printcraft.core.ParsedGcode;
import com.evoled.printcraft.core.VoxelModel;
import com.evoled.printcraft.core.Voxelizer;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * Slices (parses + voxelises) a G-code file on a background thread, then streams the compact
 * voxel model to the server in chunks. The raw G-code never crosses the network.
 */
public final class ClientUploader {
    /** Set by the loader layer: sends a serverbound payload. */
    public static Consumer<CustomPacketPayload> sender = p -> {
    };

    private static volatile boolean busy;
    private static volatile String status = "";
    private static int nextUploadId = 1;

    private ClientUploader() {
    }

    public static boolean isBusy() {
        return busy;
    }

    public static String status() {
        return status;
    }

    public static void upload(Path file, int containerId, int resolution) {
        if (busy) {
            return;
        }
        busy = true;
        String name = GcodeLibrary.displayName(file);
        status = "Slicing " + name + "...";
        CompletableFuture.supplyAsync(() -> {
            com.evoled.printcraft.common.component.PrintedModelData embedded = GcodeLibrary.embeddedModel(file);
            if (embedded != null) {
                return (Object) embedded; // PrintCraft G-code: the exact model, no slicing
            }
            try (Reader reader = GcodeLibrary.open(file)) {
                ParsedGcode g = GcodeParser.parse(reader);
                if (g.isEmpty()) {
                    throw new IllegalStateException("No extrusion moves found");
                }
                return (Object) Voxelizer.voxelize(g, resolution);
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        }, Util.backgroundExecutor()).whenComplete((result, error) -> Minecraft.getInstance().execute(() -> {
            busy = false;
            if (error != null) {
                Throwable root = error;
                while (root.getCause() != null) {
                    root = root.getCause();
                }
                status = "Error: " + root.getMessage();
                return;
            }
            if (result instanceof com.evoled.printcraft.common.component.PrintedModelData d) {
                sendEmbedded(d, containerId, resolution);
                return;
            }
            send((VoxelModel) result, containerId, name);
        }));
    }

    /** Sends a model read from PrintCraft G-code with everything it carries: colours, source and size. */
    private static void sendEmbedded(com.evoled.printcraft.common.component.PrintedModelData d, int containerId, int resolution) {
        if (d.minResolution() > resolution) {
            status = "Error: \"" + d.name() + "\" needs " + d.minResolution() + " detail - fit the 0.1 mm nozzle";
            return;
        }
        VoxelModel model = d.toVoxelModel();
        if (model.resolution() != resolution) {
            model = model.resample(resolution);
        }
        int[] colours = new int[GcodeParser.MAX_TOOLS];
        boolean any = false;
        for (int t = 0; t < colours.length; t++) {
            int c = d.paletteColor(t);
            colours[t] = c == com.evoled.printcraft.common.component.PrintedModelData.NO_COLOR ? -1 : c;
            any |= colours[t] >= 0;
        }
        StringBuilder extra = new StringBuilder();
        if (!d.sourceItem().isEmpty()) {
            extra.append("src=").append(d.sourceItem()).append(';');
        }
        if (d.scale() > 1) {
            extra.append("scale=").append(d.scale()).append(';');
        }
        sendTo(model, containerId, d.name(), 0L, any ? colours : new int[0], extra.toString());
    }

    /** Sends an already-voxelised (e.g. colour-painted) model to a specific printer from a workstation. */
    public static void sendModel(VoxelModel model, int containerId, String name, long target) {
        sendTo(model, containerId, name, target, new int[0]);
    }

    /** Sends a sliced model plus, per tool, a colour for the printer's Colour Mixer to blend (-1 = none). */
    public static void sendModel(VoxelModel model, int containerId, String name, long target, int[] mixTargets) {
        sendTo(model, containerId, name, target, mixTargets);
    }

    /** Sends a model to a printer / save target with colours and extra details (source item, required detail). */
    public static void sendModel(VoxelModel model, int containerId, String name, long target, int[] palette, String extra) {
        sendTo(model, containerId, name, target, palette, extra);
    }

    /** Sends a captured scan (with its suggested colours) to the open 3D scanner. */
    public static void sendScan(VoxelModel model, int containerId, String name, int[] palette) {
        sendScan(model, containerId, name, palette, "");
    }

    /** Scan with extra details, e.g. "src=minecraft:netherite_pickaxe" or "minres=32". */
    public static void sendScan(VoxelModel model, int containerId, String name, int[] palette, String extra) {
        sendTo(model, containerId, name, 0L, palette, extra);
    }

    private static void send(VoxelModel model, int containerId, String fullName) {
        sendTo(model, containerId, fullName, 0L, new int[0]);
    }

    private static void sendTo(VoxelModel model, int containerId, String fullName, long target, int[] palette) {
        sendTo(model, containerId, fullName, target, palette, "");
    }

    private static void sendTo(VoxelModel model, int containerId, String fullName, long target, int[] palette,
                               String extra) {
        String name = fullName.length() > 60 ? fullName.substring(0, 60) : fullName;
        byte[] bytes = model.encode();
        int chunk = UploadModelPayload.CHUNK_SIZE;
        int parts = (bytes.length + chunk - 1) / chunk;
        if (parts > UploadModelPayload.MAX_PARTS) {
            status = "Error: model too detailed to upload";
            return;
        }
        int id = nextUploadId++;
        for (int i = 0; i < parts; i++) {
            byte[] part = Arrays.copyOfRange(bytes, i * chunk, Math.min(bytes.length, (i + 1) * chunk));
            sender.accept(new UploadModelPayload(containerId, target, id, i, parts, name, palette, extra, part));
        }
        status = "Sent " + name + " (" + model.filledCount() + " voxels)";
    }

    public static void clearStatus() {
        if (!busy) {
            status = "";
        }
    }
}
