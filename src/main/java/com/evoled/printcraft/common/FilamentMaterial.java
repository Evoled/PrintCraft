package com.evoled.printcraft.common;

import java.util.Locale;

/**
 * Filament profiles, modelled on typical slicer defaults. Each material has a nozzle and bed
 * temperature window; printing outside it causes stalls (too cold), stringing (too hot) or
 * first-layer adhesion failures (bed too cold).
 */
public enum FilamentMaterial {
    //   nozzle min/rec/max   bed min/rec/max   speed  colour     enclosure
    PLA(190, 215, 230, 45, 55, 65, 1.00, 0xF2F2F2, false),
    PETG(230, 245, 260, 65, 75, 85, 0.85, 0x5FA8D3, false),
    ABS(245, 260, 280, 90, 100, 110, 0.90, 0x3A3A3A, true),
    TPU(210, 225, 240, 30, 40, 60, 0.50, 0xE8892B, false),
    /** PLA loaded with metal powder (any mod's ingots): heavy, brushed-metal look, abrasive. */
    METAL(195, 215, 235, 50, 60, 70, 0.85, 0xA8ACB0, false),
    /** PLA loaded with crushed gems/minerals: glittery stone look, abrasive. */
    MINERAL(200, 215, 230, 50, 60, 70, 0.90, 0xC8D8D8, false),
    /** Carbon-fibre filled PETG: stiff, matte woven look, very abrasive. */
    CARBON(240, 255, 270, 70, 80, 90, 0.80, 0x2B2B2E, false);

    /** Surface finishes, one per tile of the finish texture. */
    public static final int FINISH_PLAIN = 0, FINISH_PLASTIC = 1, FINISH_GLOSSY = 2, FINISH_RUBBER = 3, FINISH_METAL = 4,
            FINISH_MINERAL = 5, FINISH_CARBON = 6, FINISH_MATTE = 7;

    public final int nozzleMin, nozzleRecommended, nozzleMax;
    public final int bedMin, bedRecommended, bedMax;
    /** Print speed multiplier (TPU is flexible and must print slowly). */
    public final double speedMultiplier;
    /** Colour of an undyed spool. */
    public final int defaultColor;
    /** Warps on open-frame printers (prints much better enclosed). */
    public final boolean prefersEnclosure;

    FilamentMaterial(int nozzleMin, int nozzleRecommended, int nozzleMax, int bedMin, int bedRecommended, int bedMax,
                     double speedMultiplier, int defaultColor, boolean prefersEnclosure) {
        this.nozzleMin = nozzleMin;
        this.nozzleRecommended = nozzleRecommended;
        this.nozzleMax = nozzleMax;
        this.bedMin = bedMin;
        this.bedRecommended = bedRecommended;
        this.bedMax = bedMax;
        this.speedMultiplier = speedMultiplier;
        this.defaultColor = defaultColor;
        this.prefersEnclosure = prefersEnclosure;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String translationKey() {
        return "material.printcraft." + id();
    }

    /** Drying temperature for a filament dryer, in °C. */
    public int dryTemp() {
        return switch (this) {
            case PLA -> 50;
            case PETG -> 65;
            case ABS -> 80;
            case TPU -> 55;
            case METAL, MINERAL -> 50;
            case CARBON -> 65;
        };
    }

    public String displayName() {
        return switch (this) {
            case METAL -> "Metal";
            case MINERAL -> "Gem";
            case CARBON -> "PETG-CF";
            default -> name();
        };
    }

    /** Filled filaments grind brass nozzles down fast; hardened steel shrugs it off. */
    public boolean abrasive() {
        return this == METAL || this == MINERAL || this == CARBON;
    }

    /** How a printed surface looks in this material (a tile of the finish texture). */
    public int finish() {
        return switch (this) {
            case PLA -> FINISH_PLASTIC;
            case PETG -> FINISH_GLOSSY;
            case ABS -> FINISH_MATTE;
            case TPU -> FINISH_RUBBER;
            case METAL -> FINISH_METAL;
            case MINERAL -> FINISH_MINERAL;
            case CARBON -> FINISH_CARBON;
        };
    }

    /** The plain plastic a filled filament is made from (itself for the plain ones). */
    public FilamentMaterial base() {
        return switch (this) {
            case METAL, MINERAL -> PLA;
            case CARBON -> PETG;
            default -> this;
        };
    }

    public static FilamentMaterial byOrdinal(int i) {
        FilamentMaterial[] v = values();
        if (i >= 0) {
            i &= ~Glow.BIT; // glow-in-the-dark is a flag on top of the material
        }
        return i >= 0 && i < v.length ? v[i] : PLA;
    }

    /** First-layer adhesion factor (0..1) from bed temperature alone. */
    public double bedTempFactor(double bedTemp) {
        if (bedTemp < bedMin) {
            return Math.max(0.15, 1.0 - (bedMin - bedTemp) / 40.0);
        }
        if (bedTemp > bedMax + 10) {
            return 0.85; // too soft, elephant's foot
        }
        return 1.0;
    }
}
