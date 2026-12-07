package com.evoled.printcraft.client;

import com.evoled.printcraft.PrintCraft;
import com.evoled.printcraft.core.SampleGcode;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * The client-side G-code folder: .minecraft/gcode. Supports plain G-code
 * (.gcode / .gco / .g) and Bambu/Orca ".gcode.3mf" project exports (the G-code inside the zip).
 */
public final class GcodeLibrary {
    private GcodeLibrary() {
    }

    public static Path folder() {
        Path dir = Minecraft.getInstance().gameDirectory.toPath().resolve("gcode");
        try {
            Files.createDirectories(dir);
        } catch (IOException ex) {
            PrintCraft.LOGGER.warn("Could not create gcode folder {}", dir, ex);
        }
        return dir;
    }

    private static final String SAMPLE_MARKER = ".printcraft_samples_v1";
    private static CompletableFuture<Void> sampleInstall;

    /**
     * Writes the built-in sample G-code files into the folder once (in the background).
     * A marker file stops deleted samples from coming back. Returns a future that completes when done.
     */
    public static synchronized CompletableFuture<Void> installSamples() {
        if (sampleInstall != null) {
            return sampleInstall;
        }
        Path dir = folder();
        installParts(dir);
        if (Files.exists(dir.resolve(SAMPLE_MARKER))) {
            sampleInstall = CompletableFuture.completedFuture(null);
            return sampleInstall;
        }
        sampleInstall = CompletableFuture.runAsync(() -> {
            for (SampleGcode.Sample s : SampleGcode.SAMPLES) {
                Path file = dir.resolve(s.fileName() + ".gcode");
                if (Files.exists(file)) {
                    continue;
                }
                try {
                    Files.writeString(file, SampleGcode.generate(s), StandardCharsets.UTF_8);
                } catch (IOException ex) {
                    PrintCraft.LOGGER.warn("Could not write sample {}", file, ex);
                }
            }
            try {
                Files.writeString(dir.resolve(SAMPLE_MARKER),
                        "Delete this file to restore PrintCraft's sample G-code files.\n", StandardCharsets.UTF_8);
            } catch (IOException ex) {
                PrintCraft.LOGGER.warn("Could not write sample marker", ex);
            }
        }, Util.backgroundExecutor());
        return sampleInstall;
    }

    /** The printable part files (Part - Fan Duct...): written whenever they're missing. */
    private static void installParts(Path dir) {
        for (com.evoled.printcraft.common.PrintedParts.Part part : com.evoled.printcraft.common.PrintedParts.PARTS) {
            Path file = dir.resolve(part.fileName() + ".gcode");
            if (Files.exists(file)) {
                continue;
            }
            try {
                Files.writeString(file, com.evoled.printcraft.common.PrintedParts.gcode(part), StandardCharsets.UTF_8);
            } catch (Exception ex) {
                PrintCraft.LOGGER.warn("Could not write part file {}", file, ex);
            }
        }
    }

    public static boolean isSupported(Path p) {
        String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
        return n.endsWith(".gcode") || n.endsWith(".gco") || n.endsWith(".g") || n.endsWith(".3mf");
    }

    public static List<Path> list() {
        List<Path> out = new ArrayList<>();
        try (Stream<Path> s = Files.list(folder())) {
            s.filter(Files::isRegularFile).filter(GcodeLibrary::isSupported)
                    .sorted(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)))
                    .forEach(out::add);
        } catch (IOException ex) {
            PrintCraft.LOGGER.warn("Could not list gcode folder", ex);
        }
        return out;
    }

    public static String displayName(Path p) {
        String n = p.getFileName().toString();
        String lower = n.toLowerCase(Locale.ROOT);
        for (String ext : new String[]{".gcode.3mf", ".3mf", ".gcode", ".gco", ".g"}) {
            if (lower.endsWith(ext)) {
                return n.substring(0, n.length() - ext.length());
            }
        }
        return n;
    }

    /** Opens the G-code text. For .3mf, returns the first plate's G-code from inside the archive. */
    public static Reader open(Path p) throws IOException {
        String lower = p.getFileName().toString().toLowerCase(Locale.ROOT);
        if (lower.endsWith(".3mf")) {
            ZipInputStream zip = new ZipInputStream(Files.newInputStream(p));
            ZipEntry e;
            while ((e = zip.getNextEntry()) != null) {
                String name = e.getName().toLowerCase(Locale.ROOT);
                if (!e.isDirectory() && name.endsWith(".gcode")) {
                    return new BufferedReader(new InputStreamReader(zip, StandardCharsets.UTF_8), 1 << 16);
                }
            }
            zip.close();
            throw new IOException("No G-code inside " + p.getFileName() + " (export it with 'Export plate sliced file')");
        }
        return Files.newBufferedReader(p, StandardCharsets.UTF_8);
    }

    /** The full PrintCraft model inside a G-code file saved by PrintCraft, or null for any other G-code. */
    public static com.evoled.printcraft.common.component.PrintedModelData embeddedModel(Path p) {
        try (Reader r = open(p)) {
            return com.evoled.printcraft.common.storage.ModelFile.readFrom(r);
        } catch (Exception ex) {
            return null;
        }
    }
}
