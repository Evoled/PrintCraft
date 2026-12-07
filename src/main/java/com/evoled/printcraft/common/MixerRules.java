package com.evoled.printcraft.common;

import net.minecraft.world.item.DyeColor;

/**
 * Which filaments a Colour Mixer can blend. Like a real CMYW mixing hotend it only takes the process
 * colours, and only from the AMS: cyan, magenta, yellow and white must all be loaded there for it to
 * work. Black is optional and deepens dark shades. Any other colour loaded is ignored by the mixer.
 */
public final class MixerRules {
    public static final int CYAN = 0, MAGENTA = 1, YELLOW = 2, WHITE = 3, BLACK = 4;
    /** The colours that must be in the AMS, in display order. */
    public static final DyeColor[] REQUIRED = {DyeColor.CYAN, DyeColor.MAGENTA, DyeColor.YELLOW, DyeColor.WHITE};
    private static final DyeColor[] ROLES = {DyeColor.CYAN, DyeColor.MAGENTA, DyeColor.YELLOW, DyeColor.WHITE, DyeColor.BLACK};
    /** How far (RGB distance) a spool may be from the dye colour and still count. */
    private static final int TOLERANCE = 48;

    private MixerRules() {
    }

    public static int rgb(DyeColor dye) {
        return dye.getTextureDiffuseColor() & 0xFFFFFF;
    }

    /** CYAN/MAGENTA/YELLOW/WHITE/BLACK for a spool colour, or -1 if the mixer can't use it. */
    public static int role(int color) {
        if (color < 0) {
            return -1;
        }
        // it must be nearest to that dye of all 16, and close to it
        DyeColor best = null;
        long bestD = Long.MAX_VALUE;
        for (DyeColor d : DyeColor.values()) {
            long dist = dist(color, rgb(d));
            if (dist < bestD) {
                bestD = dist;
                best = d;
            }
        }
        if (bestD > (long) TOLERANCE * TOLERANCE) {
            return -1;
        }
        for (int i = 0; i < ROLES.length; i++) {
            if (ROLES[i] == best) {
                return i;
            }
        }
        return -1;
    }

    /**
     * The feeds the mixer may draw from: AMS slots holding a process colour. Everything else is -1.
     *
     * @param colors colour per feed slot (-1 = empty)
     * @param fromAms whether each slot is an AMS slot
     */
    public static int[] mixFeeds(int[] colors, boolean[] fromAms) {
        int[] out = new int[colors.length];
        for (int i = 0; i < colors.length; i++) {
            out[i] = i < fromAms.length && fromAms[i] && role(colors[i]) >= 0 ? colors[i] : -1;
        }
        return out;
    }

    /** Which required colours are present among the mixer feeds (CYAN, MAGENTA, YELLOW, WHITE). */
    public static boolean[] present(int[] mixFeeds) {
        boolean[] have = new boolean[REQUIRED.length];
        for (int c : mixFeeds) {
            int r = role(c);
            if (r >= 0 && r < have.length) {
                have[r] = true;
            }
        }
        return have;
    }

    public static boolean ready(int[] mixFeeds) {
        for (boolean b : present(mixFeeds)) {
            if (!b) {
                return false;
            }
        }
        return true;
    }

    private static long dist(int a, int b) {
        int dr = ((a >> 16) & 0xFF) - ((b >> 16) & 0xFF), dg = ((a >> 8) & 0xFF) - ((b >> 8) & 0xFF), db = (a & 0xFF) - (b & 0xFF);
        return (long) dr * dr + (long) dg * dg + (long) db * db;
    }
}
