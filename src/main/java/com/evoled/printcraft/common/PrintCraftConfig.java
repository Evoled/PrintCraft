package com.evoled.printcraft.common;

import com.evoled.printcraft.PrintCraft;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * {@code config/printcraft.toml}: a flat list of {@code key = value} settings with comments. Missing
 * keys get their defaults written back, so the file always lists every setting. Read at startup.
 */
public final class PrintCraftConfig {
    // ---- general
    public static boolean logBanner = true;
    // ---- printing
    public static boolean requirePower = true;
    public static double printSpeed = 1.0;
    public static boolean printDefects = true;
    public static boolean spaghetti = true;
    public static double unattendedSpaghettiChance = 0.006;
    public static int unattendedRange = 24;
    public static boolean purgeWaste = true;
    public static boolean filamentMoisture = true;
    public static boolean partWear = true;
    // ---- world
    public static boolean prismaticShardLoot = true;
    // ---- fun
    public static int laptopCrashOdds = 4000;
    /** Save computer and Flash Drive files as .pcm instead of PrintCraft G-code. */
    public static boolean driveFormatPcm = false;

    private record Setting(String key, String comment, String section) {
    }

    private static final List<Setting> SETTINGS = List.of(
            new Setting("log_banner", "Print the PrintCraft ASCII banner in the log at startup.", "general"),
            new Setting("require_power", "Printers need electricity. false = they always run as if powered.", "printing"),
            new Setting("print_speed", "Multiplies every printer's speed (2.0 = twice as fast, 0.5 = half).", "printing"),
            new Setting("print_defects", "Stringing, blobs, under-extrusion and layer shifts can happen.", "printing"),
            new Setting("spaghetti", "Prints can break loose and turn into spaghetti.", "printing"),
            new Setting("unattended_spaghetti_chance", "Chance per layer of spaghetti with no player nearby (0.006 = 0.6%).", "printing"),
            new Setting("unattended_range", "Blocks a player must be within for a print to count as watched.", "printing"),
            new Setting("purge_waste", "Purge lines and colour changes make plastic scrap. false = no waste anywhere.", "printing"),
            new Setting("filament_moisture", "Filament soaks up moisture over time and needs drying.", "printing"),
            new Setting("part_wear", "Nozzles, hotends and bed plates wear out.", "printing"),
            new Setting("drive_format", "How computers and Flash Drives save files: \"gcode\" = real G-code with the full PrintCraft model inside (works in other programs too), \"pcm\" = PrintCraft-only compressed file (smaller). Both always load.", "storage"),
            new Setting("prismatic_shard_loot", "Prismatic Shards appear in ancient city, end city, bastion and trial vault loot.", "world"),
            new Setting("laptop_crash_odds", "The laptop blue-screens once in this many slicer actions. 0 = never.", "fun"));

    private PrintCraftConfig() {
    }

    public static void load(Path configDir) {
        Path file = configDir.resolve("printcraft.toml");
        Map<String, String> values = new LinkedHashMap<>();
        if (Files.exists(file)) {
            try {
                for (String raw : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    String line = raw.strip();
                    int hash = line.indexOf('#');
                    if (hash >= 0) {
                        line = line.substring(0, hash).strip();
                    }
                    if (line.isEmpty() || line.startsWith("[")) {
                        continue;
                    }
                    int eq = line.indexOf('=');
                    if (eq > 0) {
                        values.put(line.substring(0, eq).strip().toLowerCase(Locale.ROOT), line.substring(eq + 1).strip()
                                .replace("\"", ""));
                    }
                }
            } catch (IOException ex) {
                PrintCraft.LOGGER.warn("Couldn't read {}, using defaults", file, ex);
            }
        }
        logBanner = bool(values, "log_banner", logBanner);
        requirePower = bool(values, "require_power", requirePower);
        printSpeed = Math.max(0.05, Math.min(20, dbl(values, "print_speed", printSpeed)));
        printDefects = bool(values, "print_defects", printDefects);
        spaghetti = bool(values, "spaghetti", spaghetti);
        unattendedSpaghettiChance = Math.max(0, Math.min(1, dbl(values, "unattended_spaghetti_chance", unattendedSpaghettiChance)));
        unattendedRange = Math.max(0, Math.min(256, (int) dbl(values, "unattended_range", unattendedRange)));
        purgeWaste = bool(values, "purge_waste", purgeWaste);
        filamentMoisture = bool(values, "filament_moisture", filamentMoisture);
        partWear = bool(values, "part_wear", partWear);
        prismaticShardLoot = bool(values, "prismatic_shard_loot", prismaticShardLoot);
        laptopCrashOdds = Math.max(0, (int) dbl(values, "laptop_crash_odds", laptopCrashOdds));
        driveFormatPcm = values.getOrDefault("drive_format", driveFormatPcm ? "pcm" : "gcode").strip()
                .toLowerCase(Locale.ROOT).startsWith("pcm");
        write(file);
    }

    /** Rewrites the file with every setting, its comment and current value. */
    private static void write(Path file) {
        Map<String, String> current = new LinkedHashMap<>();
        current.put("log_banner", String.valueOf(logBanner));
        current.put("require_power", String.valueOf(requirePower));
        current.put("print_speed", String.valueOf(printSpeed));
        current.put("print_defects", String.valueOf(printDefects));
        current.put("spaghetti", String.valueOf(spaghetti));
        current.put("unattended_spaghetti_chance", String.valueOf(unattendedSpaghettiChance));
        current.put("unattended_range", String.valueOf(unattendedRange));
        current.put("purge_waste", String.valueOf(purgeWaste));
        current.put("filament_moisture", String.valueOf(filamentMoisture));
        current.put("part_wear", String.valueOf(partWear));
        current.put("drive_format", driveFormatPcm ? "\"pcm\"" : "\"gcode\"");
        current.put("prismatic_shard_loot", String.valueOf(prismaticShardLoot));
        current.put("laptop_crash_odds", String.valueOf(laptopCrashOdds));
        List<String> out = new ArrayList<>();
        out.add("# PrintCraft settings. Change a value and restart the game (or the server).");
        out.add("# Delete a line to get its default back.");
        String section = "";
        for (Setting s : SETTINGS) {
            if (!s.section().equals(section)) {
                section = s.section();
                out.add("");
                out.add("[" + section + "]");
            }
            out.add("# " + s.comment());
            out.add(s.key() + " = " + current.get(s.key()));
        }
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, out, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            PrintCraft.LOGGER.warn("Couldn't write {}", file, ex);
        }
    }

    private static boolean bool(Map<String, String> v, String key, boolean def) {
        String s = v.get(key);
        return s == null ? def : s.equalsIgnoreCase("true") || s.equals("1") || s.equalsIgnoreCase("yes") || s.equalsIgnoreCase("on");
    }

    private static double dbl(Map<String, String> v, String key, double def) {
        try {
            return v.containsKey(key) ? Double.parseDouble(v.get(key)) : def;
        } catch (NumberFormatException ex) {
            return def;
        }
    }
}
