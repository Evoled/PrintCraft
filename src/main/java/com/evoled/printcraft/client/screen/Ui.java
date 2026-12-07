package com.evoled.printcraft.client.screen;

import net.minecraft.client.gui.GuiGraphics;

import java.util.Locale;

/** Shared flat "printer app" styling for PrintCraft screens. */
public final class Ui {
    public static final int BG = 0xFF1B1D22;
    public static final int PANEL = 0xFF24272E;
    public static final int PANEL_HI = 0xFF2D3139;
    public static final int BORDER = 0xFF3A3F49;
    public static final int SLOT_BG = 0xFF101216;
    public static final int TEXT = 0xFFE8E8E8;
    public static final int DIM = 0xFF8C919B;
    public static final int GOOD = 0xFF3FCF6A;
    public static final int WARN = 0xFFFFB347;
    public static final int BAD = 0xFFFF5A4F;
    public static final int ACCENT = 0xFF00AE42;

    private Ui() {
    }

    public static void slot(GuiGraphics g, int x, int y) {
        g.fill(x - 1, y - 1, x + 17, y + 17, BORDER);
        g.fill(x, y, x + 16, y + 16, SLOT_BG);
    }

    public static void panel(GuiGraphics g, int x0, int y0, int x1, int y1) {
        g.fill(x0, y0, x1, y1, BORDER);
        g.fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, PANEL);
    }

    public static void bar(GuiGraphics g, int x0, int y0, int x1, int y1, float frac, int color) {
        g.fill(x0 - 1, y0 - 1, x1 + 1, y1 + 1, BORDER);
        g.fill(x0, y0, x1, y1, SLOT_BG);
        int w = (int) ((x1 - x0) * Math.max(0f, Math.min(1f, frac)));
        if (w > 0) {
            g.fill(x0, y0, x0 + w, y1, color);
        }
    }

    public static String energy(long e) {
        if (e >= 1_000_000) {
            return String.format(Locale.ROOT, "%.1f ME", e / 1_000_000.0);
        }
        if (e >= 1000) {
            return String.format(Locale.ROOT, "%.1f kE", e / 1000.0);
        }
        return e + " E";
    }

    public static String time(int seconds) {
        if (seconds >= 3600) {
            return String.format(Locale.ROOT, "%dh%02dm", seconds / 3600, (seconds / 60) % 60);
        }
        return String.format(Locale.ROOT, "%dm%02ds", seconds / 60, seconds % 60);
    }

    public static int healthColor(int pct) {
        return pct > 50 ? GOOD : pct > 20 ? WARN : BAD;
    }
}
