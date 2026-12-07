package com.evoled.printcraft.common;

import java.util.Locale;

/**
 * Printer tiers. Detail comes from the nozzle (0.2 mm = finest) but is capped by the printer's
 * maximum resolution. Speed is voxels per tick with a 0.4 mm nozzle in Standard mode.
 */
public enum PrinterTier {
    //            style                      maxRes speed maxNoz maxBed heat  bedHeat heads AMSx swap purge autoLvl enclosed motionE drift
    BASIC(Style.CANTILEVER, 16, 0.75, 240, 80, 0.50, 0.25, 1, 0, 0, 0.0, false, false, 4, 5),
    PRO(Style.BEDSLINGER, 24, 2.00, 280, 110, 1.20, 0.40, 1, 1, 50, 1.5, false, false, 8, 3),
    INDUSTRIAL(Style.COREXY_ENCLOSED, 32, 5.00, 350, 120, 2.50, 0.70, 1, 2, 30, 1.0, true, true, 16, 3),
    TOOLCHANGER(Style.COREXY_TOOLCHANGER, 24, 2.50, 300, 110, 1.50, 0.50, 4, 2, 12, 1.5, true, false, 14, 2),
    /** Large-format gantry printer: builds the model in the world at one block per voxel. */
    LARGE(Style.GANTRY, 32, 0.60, 280, 90, 1.50, 0.60, 1, 2, 40, 2.0, true, false, 40, 0),
    /** Kossel-style delta: tall and thin, 4 blocks high. Life-size statues up to 2 blocks (players, zombies...). */
    DELTA(Style.DELTA, 64, 3.00, 300, 110, 2.00, 0.60, 1, 1, 40, 1.2, true, false, 20, 0),
    /** Big delta: 3x3 footprint, 5 blocks high. Life-size statues up to 3 blocks (endermen, golems, horses). */
    DELTA_XL(Style.DELTA, 64, 5.00, 320, 120, 3.00, 0.90, 1, 1, 30, 1.0, true, true, 30, 0);

    /** Physical layout, used by the block model and renderer. */
    public enum Style {
        CANTILEVER, BEDSLINGER, COREXY_ENCLOSED, COREXY_TOOLCHANGER, GANTRY,
        /** Three towers with carriages and parallel arms moving the effector; round fixed bed. */
        DELTA;

        public boolean bedMovesDown() {
            return this == COREXY_ENCLOSED || this == COREXY_TOOLCHANGER;
        }
    }

    public final Style style;
    public final int maxResolution;
    public final double voxelsPerTick;
    public final int maxNozzleTemp;
    public final int maxBedTemp;
    public final double heatPerTick;
    public final double bedHeatPerTick;
    public final int heads;
    public final boolean supportsAms;
    /** How many AMS units can be attached (each adds 4 filaments). */
    public final int maxAms;
    public final int swapTicks;
    public final double purgeGrams;
    /** Has a probe and levels itself; lower tiers must be levelled by hand. */
    public final boolean autoLevel;
    /** Enclosed build chamber (keeps heat in, ABS prints well). */
    public final boolean enclosed;
    /** Energy per tick for motors while printing. */
    public final int motionEnergy;
    /** How far (hundredths of a mm) each bed corner can drift per print. */
    public final int levelDrift;

    PrinterTier(Style style, int maxResolution, double voxelsPerTick, int maxNozzleTemp, int maxBedTemp,
                double heatPerTick, double bedHeatPerTick, int heads, int maxAms, int swapTicks,
                double purgeGrams, boolean autoLevel, boolean enclosed, int motionEnergy, int levelDrift) {
        this.style = style;
        this.maxResolution = maxResolution;
        this.voxelsPerTick = voxelsPerTick;
        this.maxNozzleTemp = maxNozzleTemp;
        this.maxBedTemp = maxBedTemp;
        this.heatPerTick = heatPerTick;
        this.bedHeatPerTick = bedHeatPerTick;
        this.heads = heads;
        this.maxAms = maxAms;
        this.supportsAms = maxAms > 0;
        this.swapTicks = swapTicks;
        this.purgeGrams = purgeGrams;
        this.autoLevel = autoLevel;
        this.enclosed = enclosed;
        this.motionEnergy = motionEnergy;
        this.levelDrift = levelDrift;
    }

    /** Grams laid down as a purge/prime line at the start of each print (the tool changer primes in its dock). */
    public double primeGrams() {
        return switch (this) {
            case BASIC -> 3;
            case PRO -> 2;
            case INDUSTRIAL -> 1;
            case TOOLCHANGER -> 0;
            case LARGE -> 20;
            case DELTA -> 1.5;
            case DELTA_XL -> 2;
        };
    }

    /** Tallest statue (blocks) this printer can make at life size: the model's scale must fit. */
    public int buildBlocks() {
        return switch (this) {
            case DELTA -> 2;
            case DELTA_XL -> 3;
            default -> 1;
        };
    }

    /** Usable bed diameter in blocks (how wide a statue can be). */
    public double buildDiameter() {
        return switch (this) {
            case DELTA -> 0.92;
            case DELTA_XL -> 2.7;
            default -> 1.0;
        };
    }

    /** The frame around the controller: blocks out from it on each side (0 = 1x1 footprint). */
    public int frameRadius() {
        return this == DELTA_XL ? 1 : 0;
    }

    /** Total height of the machine in blocks, controller included. */
    public int frameHeight() {
        return switch (this) {
            case DELTA -> 4;
            case DELTA_XL -> 5;
            default -> 1;
        };
    }

    /** Spool slots on the printer itself: one per head, or the four in a Delta's built-in AMS. */
    public int ownSpools() {
        return isDelta() ? 4 : heads;
    }

    /**
     * Built-in AMS (both Deltas): T1-T4 come from the four spools in the AMS mounted on top of the
     * frame, which the built-in mixer blends from; an extra AMS beside the machine adds T5-T8.
     */
    public int internalFeeds() {
        return isDelta() ? 4 : 0;
    }

    public boolean isDelta() {
        return style == Style.DELTA;
    }

    /** Prints into the world (full-size blocks) rather than onto a bed. */
    public boolean worldPrinter() {
        return this == LARGE;
    }

    /** Build-area sizes (blocks per side) a large-format printer can be set to: they match scan details. */
    public static final int[] AREA_SIZES = {8, 12, 16, 32};

    /** Filament per voxel for this printer: a whole block of plastic for the large-format printer. */
    public double gramsPer(int resolution) {
        return worldPrinter() ? 15.0 : gramsPerVoxel(resolution);
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Grams of filament per voxel at a resolution: a solid 16^3 block of plastic is ~1 kg. */
    public static double gramsPerVoxel(int resolution) {
        double edge = 16.0 / Math.max(1, resolution);
        return 0.25 * edge * edge * edge;
    }

    public static PrinterTier byOrdinal(int ordinal) {
        PrinterTier[] v = values();
        return ordinal >= 0 && ordinal < v.length ? v[ordinal] : BASIC;
    }
}
