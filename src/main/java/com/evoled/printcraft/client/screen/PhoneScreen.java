package com.evoled.printcraft.client.screen;

import com.evoled.printcraft.common.net.PhonePayloads;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;
import java.util.function.Consumer;

/**
 * The PrintCraft Phone's screen: a little handset showing the paired printer's state, job, progress,
 * temperatures and last message, with Start, Pause and Cancel. It asks the server for news twice a
 * second while it's open.
 */
public class PhoneScreen extends Screen {
    /** Sends a payload to the server (set by the loader layer). */
    public static Consumer<CustomPacketPayload> sender = p -> {
    };
    /** The latest answer from the printer. */
    private static volatile PhonePayloads.Status latest;

    private static final int W = 132, H = 222;
    private int x0, y0, tick;
    private boolean confirmCancel;
    private Button cancelButton;
    private net.minecraft.client.gui.components.EditBox noteBox;
    private Button noteButton;

    public PhoneScreen() {
        super(Component.translatable("item.printcraft.print_phone"));
    }

    public static void receive(PhonePayloads.Status status) {
        latest = status;
    }

    @Override
    protected void init() {
        x0 = (width - W) / 2;
        y0 = (height - H) / 2;
        int by = y0 + H - 46, bw = (W - 20) / 3;
        addRenderableWidget(Button.builder(Component.translatable("printcraft.phone.start"),
                b -> send(PhonePayloads.START)).bounds(x0 + 8, by, bw, 16).build());
        addRenderableWidget(Button.builder(Component.translatable("printcraft.phone.pause"),
                b -> send(PhonePayloads.PAUSE)).bounds(x0 + 10 + bw, by, bw, 16).build());
        cancelButton = addRenderableWidget(Button.builder(Component.translatable("printcraft.phone.cancel"), b -> {
            if (confirmCancel) {
                send(PhonePayloads.CANCEL);
                confirmCancel = false;
            } else {
                confirmCancel = true;
            }
            updateCancel();
        }).bounds(x0 + 12 + 2 * bw, by, bw, 16).build());
        // a note for the monitor's side screen (needs a wireless adapter on the monitor)
        noteBox = addRenderableWidget(new net.minecraft.client.gui.components.EditBox(font, x0 + 8, by + 19, W - 50, 14,
                Component.translatable("printcraft.phone.note")));
        noteBox.setMaxLength(80);
        noteBox.setHint(Component.translatable("printcraft.phone.note_hint"));
        noteButton = addRenderableWidget(Button.builder(Component.translatable("printcraft.phone.send"), b -> sendNote())
                .bounds(x0 + W - 40, by + 18, 32, 16).build());
        send(PhonePayloads.REFRESH);
    }

    private void sendNote() {
        String text = noteBox.getValue().strip();
        if (!text.isEmpty()) {
            sender.accept(new PhonePayloads.Action(PhonePayloads.NOTE, text));
            noteBox.setValue("");
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (noteBox.isFocused() && (keyCode == 257 || keyCode == 335)) {
            sendNote();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void updateCancel() {
        cancelButton.setMessage(Component.translatable(confirmCancel ? "printcraft.phone.cancel_sure" : "printcraft.phone.cancel"));
    }

    private void send(int action) {
        sender.accept(new PhonePayloads.Action(action));
    }

    @Override
    public void tick() {
        if (++tick % 10 == 0) {
            send(PhonePayloads.REFRESH);
        }
        PhonePayloads.Status s = latest;
        boolean screen = s != null && s.connected() && s.screen();
        noteBox.visible = screen;
        noteButton.visible = screen;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // background (blur) and our panel first, then the buttons on top
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        drawPanel(g, mouseX, mouseY, partialTick);
    }

    private void drawPanel(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // the handset
        g.fill(x0 - 4, y0 - 4, x0 + W + 4, y0 + H + 4, 0xFF15171B);
        g.fill(x0 - 3, y0 - 3, x0 + W + 3, y0 + H + 3, 0xFF2A2E35);
        g.fill(x0, y0, x0 + W, y0 + H, 0xFF0B1A22);
        g.fill(x0 + W / 2 - 12, y0 - 2, x0 + W / 2 + 12, y0, 0xFF0B0C0F); // earpiece
        PhonePayloads.Status s = latest;
        int tx = x0 + 7, y = y0 + 6;
        g.drawString(font, "PrintCraft", tx, y, 0xFFE8892B, false);
        y += 12;
        if (s == null) {
            g.drawString(font, Component.translatable("printcraft.phone.connecting"), tx, y, 0xFF8C919B, false);
            return;
        }
        g.drawString(font, font.plainSubstrByWidth(s.name(), W - 14), tx, y, 0xFFFFFFFF, false);
        y += 14;
        if (!s.connected()) {
            for (FormattedCharSequence line : font.split(Component.translatable("printcraft.phone.out_of_reach"), W - 14)) {
                g.drawString(font, line, tx, y, 0xFFFF8A7A, false);
                y += 10;
            }
            return;
        }
        int stateColour = switch (s.state()) {
            case "printing" -> 0xFF3FCF6A;
            case "paused", "swapping" -> 0xFFFFC53A;
            case "failed" -> 0xFFFF5A4F;
            case "finished" -> 0xFF48B6FF;
            default -> 0xFFB8BEC8;
        };
        g.drawString(font, Component.translatable("printcraft.phone.state." + s.state()), tx, y, stateColour, false);
        y += 12;
        g.drawString(font, font.plainSubstrByWidth(s.job().isEmpty() ? "-" : s.job(), W - 14), tx, y, 0xFFCFE6F0, false);
        y += 12;
        // progress bar
        float frac = s.total() <= 0 ? 0 : Math.min(1f, s.progress() / (float) s.total());
        g.fill(tx, y, x0 + W - 7, y + 8, 0xFF2E5A6A);
        g.fill(tx + 1, y + 1, tx + 1 + (int) ((W - 16) * frac), y + 7, 0xFF3FCF6A);
        y += 11;
        g.drawString(font, String.format(java.util.Locale.ROOT, "%.1f%%  (%d / %d)", frac * 100, s.progress(), s.total()), tx, y,
                0xFF8C919B, false);
        y += 13;
        g.drawString(font, Component.translatable("printcraft.phone.nozzle", s.nozzle(), s.nozzleTarget()), tx, y, 0xFFB8BEC8, false);
        y += 10;
        g.drawString(font, Component.translatable("printcraft.phone.bed", s.bed(), s.bedTarget()), tx, y, 0xFFB8BEC8, false);
        y += 14;
        List<FormattedCharSequence> lines = font.split(Component.literal(s.message()), W - 14);
        for (int i = 0; i < Math.min(4, lines.size()); i++) {
            g.drawString(font, lines.get(i), tx, y, 0xFFFFD79A, false);
            y += 10;
        }
    }
}
