package com.evoled.printcraft.common;

import net.minecraft.world.item.DyeColor;

import java.util.Locale;

/**
 * Human names for filament colours: the dye colour it matches ("Cyan"), otherwise a description from
 * its hue, lightness and saturation ("Deep Sky Blue", "Pale Rose", "Warm Gray"), plus its hex code.
 */
public final class ColorNames {
    private ColorNames() {
    }

    /** How close (RGB distance) a colour must be to a dye colour to be called by the dye's name. */
    private static final int DYE_MATCH = 26;

    public static String hex(int rgb) {
        return String.format(Locale.ROOT, "#%06X", rgb & 0xFFFFFF);
    }

    /** The dye this colour is (near enough), or null. */
    public static DyeColor dye(int rgb) {
        DyeColor best = null;
        long bestD = Long.MAX_VALUE;
        for (DyeColor d : DyeColor.values()) {
            int c = d.getTextureDiffuseColor() & 0xFFFFFF;
            long dr = ((c >> 16) & 0xFF) - ((rgb >> 16) & 0xFF), dg = ((c >> 8) & 0xFF) - ((rgb >> 8) & 0xFF),
                    db = (c & 0xFF) - (rgb & 0xFF);
            long dist = dr * dr + dg * dg + db * db;
            if (dist < bestD) {
                bestD = dist;
                best = d;
            }
        }
        return bestD <= (long) DYE_MATCH * DYE_MATCH ? best : null;
    }

    /** "Cyan", "Light Gray", "Deep Teal", "Pale Rose"... */
    public static String name(int rgb) {
        DyeColor d = dye(rgb);
        if (d != null) {
            return title(d.getName().replace('_', ' '));
        }
        float r = ((rgb >> 16) & 0xFF) / 255f, g = ((rgb >> 8) & 0xFF) / 255f, b = (rgb & 0xFF) / 255f;
        float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
        float l = (max + min) / 2f, delta = max - min;
        float s = delta < 1e-4f ? 0 : delta / (1 - Math.abs(2 * l - 1));
        float h = 0;
        if (delta > 1e-4f) {
            if (max == r) {
                h = 60 * (((g - b) / delta) % 6);
            } else if (max == g) {
                h = 60 * ((b - r) / delta + 2);
            } else {
                h = 60 * ((r - g) / delta + 4);
            }
        }
        if (h < 0) {
            h += 360;
        }
        // greys (with a hint of warmth or coolness)
        if (s < 0.12f || delta < 0.06f) {
            String grey = l > 0.93f ? "White" : l > 0.75f ? "Silver" : l > 0.55f ? "Light Gray" : l > 0.32f ? "Gray"
                    : l > 0.12f ? "Charcoal" : "Black";
            if (delta >= 0.03f && l > 0.12f && l <= 0.93f) {
                grey = ((h < 70 || h > 300) ? "Warm " : (h > 170 && h < 260) ? "Cool " : "") + grey;
            }
            return grey;
        }
        // browns and tans: dull, darkish oranges and yellows
        if (h >= 15 && h < 60 && s < 0.5f && l >= 0.7f) {
            return l > 0.86f ? "Cream" : "Beige";
        }
        if (h >= 15 && h < 55 && (l < 0.45f || s < 0.45f) && l < 0.7f) {
            return l < 0.22f ? "Dark Brown" : l < 0.43f ? "Brown" : s < 0.35f ? "Tan" : "Light Brown";
        }
        if (h >= 55 && h < 95 && l < 0.42f && s < 0.6f) {
            return l < 0.2f ? "Dark Olive" : "Olive";
        }
        String hue;
        if (h < 10 || h >= 345) {
            hue = "Red";
        } else if (h < 22) {
            hue = "Vermilion";
        } else if (h < 38) {
            hue = "Orange";
        } else if (h < 50) {
            hue = "Amber";
        } else if (h < 64) {
            hue = "Yellow";
        } else if (h < 85) {
            hue = "Chartreuse";
        } else if (h < 105) {
            hue = "Lime";
        } else if (h < 150) {
            hue = "Green";
        } else if (h < 172) {
            hue = "Mint";
        } else if (h < 188) {
            hue = "Teal";
        } else if (h < 200) {
            hue = "Cyan";
        } else if (h < 215) {
            hue = "Sky Blue";
        } else if (h < 240) {
            hue = "Blue";
        } else if (h < 258) {
            hue = "Indigo";
        } else if (h < 275) {
            hue = "Violet";
        } else if (h < 295) {
            hue = "Purple";
        } else if (h < 318) {
            hue = "Magenta";
        } else if (h < 335) {
            hue = "Pink";
        } else {
            hue = "Rose";
        }
        // pinks are pale reds
        if (hue.equals("Red") && l > 0.68f) {
            hue = "Pink";
        }
        String shade = l > 0.82f ? "Pale " : l > 0.66f ? "Light " : l < 0.2f ? "Deep " : l < 0.33f ? "Dark " : "";
        String vivid = s > 0.85f && l > 0.4f && l < 0.62f ? "Bright " : s < 0.3f ? "Dusty " : "";
        return (shade.isEmpty() ? vivid : shade) + hue;
    }

    /** "Sky Blue #4FA3E8" */
    public static String describe(int rgb) {
        return name(rgb) + " " + hex(rgb);
    }

    private static String title(String s) {
        StringBuilder sb = new StringBuilder();
        for (String w : s.split(" ")) {
            if (!w.isEmpty()) {
                sb.append(sb.length() > 0 ? " " : "").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
            }
        }
        return sb.toString();
    }
}
