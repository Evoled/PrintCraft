package com.evoled.printcraft.common;

import net.minecraft.nbt.CompoundTag;

import java.util.Arrays;

/**
 * The little screen on the side of a Gantry Monitor once it has a wireless adapter: a text terminal
 * in ComputerCraft's 16 colours, like a small advanced monitor. Computers draw on it over the air
 * (with CC:Tweaked), phones can post notes to it, and when nobody has drawn anything it shows a live
 * dashboard of the printer.
 */
public class SideTerminal {
    public static final int W = 20, H = 8;
    /** ComputerCraft's default palette, by colour index (colours.white = 1 &lt;&lt; 0 ... colours.black = 1 &lt;&lt; 15). */
    public static final int[] PALETTE = {0xF0F0F0, 0xF2B233, 0xE57FD8, 0x99B2F2, 0xDEDE6C, 0x7FCC19, 0xF2B2CC, 0x4C4C4C,
            0x999999, 0x4C99B2, 0xB266E5, 0x3366CC, 0x7F664C, 0x57A64E, 0xCC4C4C, 0x111111};
    public static final int WHITE = 0, ORANGE = 1, LIGHT_BLUE = 3, YELLOW = 4, LIME = 5, GRAY = 7, LIGHT_GRAY = 8, CYAN = 9,
            BLUE = 11, GREEN = 13, RED = 14, BLACK = 15;

    public final char[] chars = new char[W * H];
    public final byte[] fg = new byte[W * H];
    public final byte[] bg = new byte[W * H];
    private int cx, cy;
    private int textColour = WHITE, backColour = BLACK;
    /** Something changed since the last sync. */
    public boolean dirty = true;

    public SideTerminal() {
        clear();
    }

    public void clear() {
        Arrays.fill(chars, ' ');
        Arrays.fill(fg, (byte) textColour);
        Arrays.fill(bg, (byte) backColour);
        dirty = true;
    }

    public void clearLine() {
        if (cy < 0 || cy >= H) {
            return;
        }
        for (int x = 0; x < W; x++) {
            set(x, cy, ' ', textColour, backColour);
        }
    }

    public void setCursorPos(int x, int y) {
        cx = x;
        cy = y;
    }

    public int cursorX() {
        return cx;
    }

    public int cursorY() {
        return cy;
    }

    public void setTextColour(int c) {
        textColour = c & 15;
    }

    public void setBackgroundColour(int c) {
        backColour = c & 15;
    }

    public int textColour() {
        return textColour;
    }

    public int backgroundColour() {
        return backColour;
    }

    /** Writes at the cursor and moves it on (no wrapping, like term.write). */
    public void write(String text) {
        for (int i = 0; i < text.length(); i++) {
            set(cx + i, cy, text.charAt(i), textColour, backColour);
        }
        cx += text.length();
    }

    /** term.blit: text with a colour per character, as hex digits ("0"-"f"). */
    public void blit(String text, String fgs, String bgs) {
        for (int i = 0; i < text.length(); i++) {
            int f = i < fgs.length() ? Character.digit(fgs.charAt(i), 16) : textColour;
            int b = i < bgs.length() ? Character.digit(bgs.charAt(i), 16) : backColour;
            set(cx + i, cy, text.charAt(i), f < 0 ? textColour : f, b < 0 ? backColour : b);
        }
        cx += text.length();
    }

    public void scroll(int n) {
        if (n == 0) {
            return;
        }
        char[] c = chars.clone();
        byte[] f = fg.clone(), b = bg.clone();
        for (int y = 0; y < H; y++) {
            int from = y + n;
            for (int x = 0; x < W; x++) {
                int i = y * W + x;
                if (from >= 0 && from < H) {
                    int j = from * W + x;
                    chars[i] = c[j];
                    fg[i] = f[j];
                    bg[i] = b[j];
                } else {
                    chars[i] = ' ';
                    fg[i] = (byte) textColour;
                    bg[i] = (byte) backColour;
                }
            }
        }
        dirty = true;
    }

    /** Prints a line at the bottom, scrolling the rest up (for notes and messages). */
    public void println(String text, int colour) {
        scroll(1);
        int save = textColour;
        textColour = colour;
        setCursorPos(0, H - 1);
        clearLine();
        write(text.length() > W ? text.substring(0, W) : text);
        textColour = save;
    }

    private void set(int x, int y, char ch, int f, int b) {
        if (x < 0 || y < 0 || x >= W || y >= H) {
            return;
        }
        int i = y * W + x;
        chars[i] = ch < 32 || ch > 126 ? '?' : ch;
        fg[i] = (byte) f;
        bg[i] = (byte) b;
        dirty = true;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putString("C", new String(chars));
        t.putByteArray("F", fg);
        t.putByteArray("B", bg);
        return t;
    }

    public void load(CompoundTag t) {
        String c = t.getString("C");
        byte[] f = t.getByteArray("F"), b = t.getByteArray("B");
        for (int i = 0; i < chars.length; i++) {
            chars[i] = i < c.length() ? c.charAt(i) : ' ';
            fg[i] = i < f.length ? f[i] : WHITE;
            bg[i] = i < b.length ? b[i] : BLACK;
        }
    }
}
