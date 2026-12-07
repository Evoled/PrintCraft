package com.evoled.printcraft.common.energy;

/**
 * A simple energy store measured in E (1 E = 1 FE / 1 Tech Reborn energy unit).
 * Loader-agnostic; the loader layer exposes it to other mods' energy APIs.
 */
public final class EnergyBuffer {
    private final long capacity;
    private final long maxInsert;
    private long amount;
    private final Runnable onChange;

    public EnergyBuffer(long capacity, long maxInsert, Runnable onChange) {
        this.capacity = capacity;
        this.maxInsert = maxInsert;
        this.onChange = onChange;
    }

    /** "1.2 kE", "3.4 ME" */
    public static String format(long e) {
        if (e >= 1_000_000) {
            return String.format(java.util.Locale.ROOT, "%.1f ME", e / 1_000_000.0);
        }
        if (e >= 1000) {
            return String.format(java.util.Locale.ROOT, "%.1f kE", e / 1000.0);
        }
        return e + " E";
    }

    public long amount() {
        return amount;
    }

    public long capacity() {
        return capacity;
    }

    public long maxInsert() {
        return maxInsert;
    }

    public void set(long value) {
        long v = Math.max(0, Math.min(capacity, value));
        if (v != amount) {
            amount = v;
            onChange.run();
        }
    }

    /** Inserts up to max E, returns how much was accepted. */
    public long insert(long max, boolean simulate) {
        long accepted = Math.min(Math.min(max, maxInsert), capacity - amount);
        if (accepted > 0 && !simulate) {
            amount += accepted;
            onChange.run();
        }
        return Math.max(0, accepted);
    }

    /** Uses exactly the amount if available. */
    public boolean consume(long need) {
        if (need <= 0) {
            return true;
        }
        if (amount < need) {
            return false;
        }
        amount -= need;
        onChange.run();
        return true;
    }

    /** Extracts up to max E, returns how much was taken. */
    public long extract(long max) {
        long taken = Math.min(max, amount);
        if (taken > 0) {
            amount -= taken;
            onChange.run();
        }
        return taken;
    }

    public float fraction() {
        return capacity == 0 ? 0 : (float) amount / capacity;
    }
}
