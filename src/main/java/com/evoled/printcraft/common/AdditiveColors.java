package com.evoled.printcraft.common;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Colours for filament fillers, by keyword in the item's id. Covers vanilla and the common modded
 * metals and gems (tin, bronze, osmium, manasteel, ruby, certus quartz...); anything unknown gets a
 * neutral metal or stone grey.
 */
public final class AdditiveColors {
    private static final Map<String, Integer> KEYWORDS = new LinkedHashMap<>();

    static {
        // longer / more specific names first
        put(0x6A4A8A, "refined_obsidian");
        put(0x4FD24F, "terrasteel");
        put(0x4A9BE8, "manasteel");
        put(0xF08BD8, "elementium");
        put(0x1E6B6B, "enderium");
        put(0xE0682A, "signalum");
        put(0xF0E7A0, "lumium");
        put(0xBFE4F2, "certus");
        put(0x4A4446, "netherite");
        put(0x8A9098, "steel");
        put(0xF5D04A, "gold");
        put(0xC9C9C9, "iron");
        put(0xC4693D, "copper");
        put(0xD8DCE0, "tin");
        put(0xE3E8EC, "silver");
        put(0x5A6170, "lead");
        put(0xD6D1A8, "nickel");
        put(0xD0D6DA, "aluminum", "aluminium");
        put(0xB8C0C4, "zinc");
        put(0xB8803A, "bronze");
        put(0xD4AC4A, "brass");
        put(0xE8D980, "electrum");
        put(0xB8BFB0, "invar");
        put(0xD49A6A, "constantan");
        put(0xD8E4EC, "platinum");
        put(0xA4B6C8, "osmium");
        put(0x6CC45A, "uranium");
        put(0xD0D8E0, "iridium");
        put(0xB0B4C0, "titanium");
        put(0x707478, "tungsten");
        put(0x3A6AD0, "cobalt");
        put(0xD8DCE4, "chrome");
        put(0x9AE0E8, "mithril");
        put(0xD24A4A, "adamantite");
        put(0x6ACF6A, "orichalcum");
        put(0xF0A060, "palladium");
        put(0x5DE3DA, "diamond");
        put(0x34C46A, "emerald");
        put(0x9B6BD6, "amethyst");
        put(0xEDE6DE, "quartz");
        put(0x2A55B8, "lapis");
        put(0xD02A3A, "ruby");
        put(0x2A4AD0, "sapphire");
        put(0x8AD24A, "peridot");
        put(0xE8A830, "topaz");
        put(0x6AB8A8, "prismarine");
        put(0x9AE0E0, "fluorite");
        put(0xC21E1E, "redstone");
        put(0xE8C860, "glowstone");
        put(0x2A1F3A, "obsidian");
        put(0x4FB07A, "jade");
        put(0x2E2E30, "coal", "carbon", "graphite");
    }

    private AdditiveColors() {
    }

    private static void put(int color, String... words) {
        for (String w : words) {
            KEYWORDS.put(w, color);
        }
    }

    /** Colour for a filler item id like "techreborn:bronze_ingot"; {@code fallback} if unknown. */
    public static int of(String itemId, int fallback) {
        String path = itemId.toLowerCase(Locale.ROOT);
        int colon = path.indexOf(':');
        if (colon >= 0) {
            path = path.substring(colon + 1);
        }
        for (Map.Entry<String, Integer> e : KEYWORDS.entrySet()) {
            if (path.contains(e.getKey())) {
                return e.getValue();
            }
        }
        return fallback;
    }

    /** a blended towards b by t (0..1). */
    public static int blend(int a, int b, double t) {
        int r = (int) Math.round(((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
        int g = (int) Math.round(((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
        int bl = (int) Math.round((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
        return (r << 16) | (g << 8) | bl;
    }
}
