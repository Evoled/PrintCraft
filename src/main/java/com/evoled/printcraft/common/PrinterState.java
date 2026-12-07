package com.evoled.printcraft.common;

import java.util.Locale;

/** What the printer is doing, plus the reason it might be stuck. */
public final class PrinterState {
    private PrinterState() {
    }

    public enum Mode {
        IDLE, HEATING, LEVELING, PRINTING, SWAPPING, PAUSED, FINISHED, FAILED;

        public String key() {
            return "printcraft.state." + name().toLowerCase(Locale.ROOT);
        }

        public boolean isRunning() {
            return this == HEATING || this == LEVELING || this == PRINTING || this == SWAPPING;
        }

        public static Mode byOrdinal(int i) {
            Mode[] v = values();
            return i >= 0 && i < v.length ? v[i] : IDLE;
        }
    }

    public enum Problem {
        NONE, NO_JOB, NO_POWER, NO_FILAMENT, TOO_HOT_FOR_TIER, OUTPUT_FULL, NO_AMS, NO_NOZZLE, WRONG_NOZZLE,
        NO_HOTEND, NO_PLATE, NOZZLE_TOO_COLD, BED_TOO_HOT_FOR_TIER, DETACHED, NOZZLE_BROKE, HOTEND_BROKE, MIXER_FEEDS, NO_GANTRY, AREA_BLOCKED, BED_NOT_CLEAR, SPAGHETTI, SPAGHETTI_DETECTED,
        /** A life-size statue bigger than this printer's build volume (needs a Delta / Delta XL). */
        TOO_BIG;

        public String key() {
            return "printcraft.problem." + name().toLowerCase(Locale.ROOT);
        }

        /** Problems that are serious enough to show in red. */
        public boolean isError() {
            return this != NONE;
        }

        public static Problem byOrdinal(int i) {
            Problem[] v = values();
            return i >= 0 && i < v.length ? v[i] : NONE;
        }
    }
}
