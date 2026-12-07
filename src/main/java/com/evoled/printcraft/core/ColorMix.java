package com.evoled.printcraft.core;

/**
 * Filament colour mixing, as done by a mixing hotend: several filaments are fed at once in set
 * proportions and blend in the melt zone.
 * <p>
 * Molten plastic mixes roughly like pigment (subtractive): each filament absorbs some of the light,
 * so cyan + yellow gives green, not grey. That's modelled as a weighted geometric mean per channel,
 * which is linear in log space. Finding the proportions for a wanted colour is then a small least
 * squares problem with the weights kept on the simplex (all >= 0, summing to 1).
 */
public final class ColorMix {
    /** Weights below this are dropped (a feeder can't meter tiny amounts). */
    public static final double MIN_WEIGHT = 0.05;
    private static final double FLOOR = 10.0; // pure black/0 channels would be -infinity in log space

    private ColorMix() {
    }

    /**
     * Proportions of each available filament that best reproduce {@code target}.
     *
     * @param target RGB wanted
     * @param colors RGB of each feed slot, or -1 where nothing usable is loaded
     * @return a weight per slot (0 for unused/unavailable), summing to 1; all zero if nothing is available
     */
    public static double[] weights(int target, int[] colors) {
        int n = colors.length;
        double[] w = new double[n];
        double[][] l = new double[n][];
        int avail = 0;
        for (int i = 0; i < n; i++) {
            if (colors[i] >= 0) {
                l[i] = log(colors[i]);
                avail++;
            }
        }
        if (avail == 0) {
            return w;
        }
        double[] t = log(target);
        // start evenly; projected gradient descent on |sum w_i l_i - t|^2
        double norm = 0;
        for (int i = 0; i < n; i++) {
            if (l[i] != null) {
                w[i] = 1.0 / avail;
                norm += l[i][0] * l[i][0] + l[i][1] * l[i][1] + l[i][2] * l[i][2];
            }
        }
        double step = 1.0 / Math.max(0.05, norm);
        double[] grad = new double[n];
        for (int iter = 0; iter < 600; iter++) {
            double[] r = new double[3];
            for (int i = 0; i < n; i++) {
                if (l[i] != null) {
                    for (int c = 0; c < 3; c++) {
                        r[c] += w[i] * l[i][c];
                    }
                }
            }
            for (int c = 0; c < 3; c++) {
                r[c] -= t[c];
            }
            for (int i = 0; i < n; i++) {
                grad[i] = l[i] == null ? 0 : 2 * (r[0] * l[i][0] + r[1] * l[i][1] + r[2] * l[i][2]);
                w[i] -= step * grad[i];
            }
            projectToSimplex(w, l);
        }
        // drop slivers and renormalise
        double sum = 0;
        int best = -1;
        for (int i = 0; i < n; i++) {
            if (best < 0 || w[i] > w[best]) {
                best = i;
            }
            if (w[i] < MIN_WEIGHT) {
                w[i] = 0;
            }
            sum += w[i];
        }
        if (sum <= 0) {
            w[best] = 1;
            return w;
        }
        for (int i = 0; i < n; i++) {
            w[i] /= sum;
        }
        return w;
    }

    /** The colour that comes out of the nozzle for these proportions. */
    public static int mix(double[] weights, int[] colors) {
        double[] acc = new double[3];
        double sum = 0;
        for (int i = 0; i < weights.length && i < colors.length; i++) {
            if (weights[i] <= 0 || colors[i] < 0) {
                continue;
            }
            double[] li = log(colors[i]);
            for (int c = 0; c < 3; c++) {
                acc[c] += weights[i] * li[c];
            }
            sum += weights[i];
        }
        if (sum <= 0) {
            return -1;
        }
        int r = channel(acc[0] / sum), g = channel(acc[1] / sum), b = channel(acc[2] / sum);
        return (r << 16) | (g << 8) | b;
    }

    /** Convenience: the best colour these filaments can make for {@code target}. */
    public static int closest(int target, int[] colors) {
        return mix(weights(target, colors), colors);
    }

    /** Index of the largest weight, or -1. */
    public static int primary(double[] weights) {
        int best = -1;
        for (int i = 0; i < weights.length; i++) {
            if (weights[i] > 0 && (best < 0 || weights[i] > weights[best])) {
                best = i;
            }
        }
        return best;
    }

    private static double[] log(int rgb) {
        return new double[]{
                Math.log(Math.max(FLOOR, (rgb >> 16) & 0xFF) / 255.0),
                Math.log(Math.max(FLOOR, (rgb >> 8) & 0xFF) / 255.0),
                Math.log(Math.max(FLOOR, rgb & 0xFF) / 255.0)};
    }

    private static int channel(double logValue) {
        return (int) Math.max(0, Math.min(255, Math.round(Math.exp(logValue) * 255.0)));
    }

    /** Euclidean projection of the available weights onto {w >= 0, sum w = 1}. */
    private static void projectToSimplex(double[] w, double[][] l) {
        int n = 0;
        for (int i = 0; i < w.length; i++) {
            if (l[i] != null) {
                n++;
            } else {
                w[i] = 0;
            }
        }
        double[] u = new double[n];
        int k = 0;
        for (int i = 0; i < w.length; i++) {
            if (l[i] != null) {
                u[k++] = w[i];
            }
        }
        java.util.Arrays.sort(u); // ascending; walk it from the largest down
        double cum = 0, theta = 0;
        for (int j = n - 1, cnt = 1; j >= 0; j--, cnt++) {
            cum += u[j];
            double th = (cum - 1) / cnt;
            if (u[j] - th > 0) {
                theta = th;
            }
        }
        for (int i = 0; i < w.length; i++) {
            if (l[i] != null) {
                w[i] = Math.max(0, w[i] - theta);
            }
        }
    }
}
