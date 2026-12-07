package com.evoled.printcraft.common;

import java.util.Locale;

/** Print speed presets, like a slicer's/printer's speed profiles. Faster = more wear and risk. */
public enum SpeedMode {
    SILENT(0.5, 1.00, 0.7, 0.8),
    STANDARD(1.0, 1.00, 1.0, 1.0),
    SPORT(1.24, 0.97, 1.3, 1.25),
    LUDICROUS(1.66, 0.90, 1.8, 1.6);

    public final double speed;
    /** Multiplier on first-layer quality. */
    public final double quality;
    /** Multiplier on nozzle/hotend wear. */
    public final double wear;
    /** Multiplier on motor energy use. */
    public final double energy;

    SpeedMode(double speed, double quality, double wear, double energy) {
        this.speed = speed;
        this.quality = quality;
        this.wear = wear;
        this.energy = energy;
    }

    public String key() {
        return "printcraft.speed." + name().toLowerCase(Locale.ROOT);
    }

    public static SpeedMode byOrdinal(int i) {
        SpeedMode[] v = values();
        return i >= 0 && i < v.length ? v[i] : STANDARD;
    }
}
