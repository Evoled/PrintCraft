package com.evoled.printcraft.client.screen;

import com.evoled.printcraft.client.ModelMesh;
import com.evoled.printcraft.common.PrinterState.Mode;
import com.evoled.printcraft.common.block.PrinterBlockEntity;
import com.evoled.printcraft.common.net.MonitorControlPayload;
import com.evoled.printcraft.core.GcodeParser;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.joml.Matrix4f;

import java.util.Locale;
import java.util.function.Consumer;

/**
 * The Gantry Monitor's own control screen (right-click the monitor): four camera feeds of the build
 * (front, side, top and a slow orbit; click one to fill the screen), the job's numbers, and the
 * controls: start, pause, cancel, speed, supports, the full printer screen, and the wireless adapter.
 */
public class MonitorScreen extends Screen {
    public static Consumer<CustomPacketPayload> sender = p -> {
    };

    private static final String[] CAMS = {"FRONT", "SIDE", "TOP", "ORBIT"};
    private final BlockPos printerPos;
    private int x0, y0, w, h;
    private int maximised = -1;
    private boolean confirmCancel;
    private Button cancelButton, speedButton, supportsButton, startButton, pauseButton;
    private Button chDown, chUp, clearButton, removeButton;
    private ModelMesh mesh;
    private int meshKey = Integer.MIN_VALUE;

    public MonitorScreen(BlockPos printerPos) {
        super(Component.translatable("block.printcraft.gantry_monitor_block"));
        this.printerPos = printerPos;
    }

    private PrinterBlockEntity printer() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && mc.level.getBlockEntity(printerPos) instanceof PrinterBlockEntity p ? p : null;
    }

    private void send(int action, int arg) {
        sender.accept(new MonitorControlPayload(printerPos, action, arg));
    }

    @Override
    protected void init() {
        w = Math.min(width - 16, 360);
        h = Math.min(height - 16, 236);
        x0 = (width - w) / 2;
        y0 = (height - h) / 2;
        int bx = x0 + w - 6 - 150, by = y0 + h - 58;
        startButton = addRenderableWidget(Button.builder(Component.translatable("printcraft.gui.start"),
                b -> send(MonitorControlPayload.START, 0)).bounds(bx, by, 48, 14).build());
        pauseButton = addRenderableWidget(Button.builder(Component.translatable("printcraft.gui.pause"),
                b -> send(MonitorControlPayload.PAUSE, 0)).bounds(bx + 51, by, 48, 14).build());
        cancelButton = addRenderableWidget(Button.builder(Component.translatable("printcraft.phone.cancel"), b -> {
            if (confirmCancel) {
                send(MonitorControlPayload.CANCEL, 0);
            }
            confirmCancel = !confirmCancel;
        }).bounds(bx + 102, by, 48, 14).build());
        speedButton = addRenderableWidget(Button.builder(Component.empty(), b -> send(MonitorControlPayload.SPEED, 0))
                .bounds(bx, by + 16, 74, 14).tooltip(Tooltip.create(Component.translatable("printcraft.monitor.speed_tip"))).build());
        supportsButton = addRenderableWidget(Button.builder(Component.empty(), b -> send(MonitorControlPayload.SUPPORTS, 0))
                .bounds(bx + 76, by + 16, 74, 14).tooltip(Tooltip.create(Component.translatable("printcraft.gui.supports_tip"))).build());
        addRenderableWidget(Button.builder(Component.translatable("printcraft.monitor.full_screen"),
                b -> send(MonitorControlPayload.OPEN_PRINTER, 0)).bounds(bx, by + 32, 150, 14)
                .tooltip(Tooltip.create(Component.translatable("printcraft.monitor.full_screen_tip"))).build());
        // wireless adapter row (left, under the feeds)
        int wx = x0 + 6, wy = y0 + h - 18;
        chDown = addRenderableWidget(Button.builder(Component.literal("-"), b -> {
            PrinterBlockEntity p = printer();
            if (p != null) {
                send(MonitorControlPayload.CHANNEL, p.wirelessChannel() - (hasShiftDown() ? 100 : 1));
            }
        }).bounds(wx + 74, wy, 12, 12).build());
        chUp = addRenderableWidget(Button.builder(Component.literal("+"), b -> {
            PrinterBlockEntity p = printer();
            if (p != null) {
                send(MonitorControlPayload.CHANNEL, p.wirelessChannel() + (hasShiftDown() ? 100 : 1));
            }
        }).bounds(wx + 88, wy, 12, 12).build());
        clearButton = addRenderableWidget(Button.builder(Component.translatable("printcraft.monitor.clear_screen"),
                b -> send(MonitorControlPayload.CLEAR_SCREEN, 0)).bounds(wx + 104, wy, 54, 12)
                .tooltip(Tooltip.create(Component.translatable("printcraft.monitor.clear_screen_tip"))).build());
        removeButton = addRenderableWidget(Button.builder(Component.translatable("printcraft.monitor.remove_antenna"),
                b -> send(MonitorControlPayload.REMOVE_ANTENNA, 0)).bounds(wx + 160, wy, 40, 12).build());
        updateButtons();
    }

    private void updateButtons() {
        PrinterBlockEntity p = printer();
        if (p == null) {
            return;
        }
        Mode m = p.mode();
        startButton.setMessage(Component.translatable(m == Mode.PAUSED ? "printcraft.gui.resume" : "printcraft.gui.start"));
        startButton.active = m == Mode.IDLE || m == Mode.PAUSED || m == Mode.FAILED || m == Mode.FINISHED;
        pauseButton.active = m.isRunning();
        cancelButton.setMessage(Component.translatable(confirmCancel ? "printcraft.phone.cancel_sure" : "printcraft.phone.cancel"));
        speedButton.setMessage(Component.translatable(p.speedMode().key()));
        supportsButton.setMessage(Component.translatable(p.supports() ? "printcraft.gui.supports_on" : "printcraft.gui.supports_off"));
        supportsButton.active = !m.isRunning() && m != Mode.PAUSED;
        boolean ant = p.hasAntenna();
        boolean cc = ant && PrinterBlockEntity.isCcModem(p.antenna());
        chDown.visible = cc;
        chUp.visible = cc;
        clearButton.visible = ant;
        removeButton.visible = ant;
    }

    @Override
    public void tick() {
        if (printer() == null || Minecraft.getInstance().player == null
                || Minecraft.getInstance().player.distanceToSqr(printerPos.above().getCenter()) > 100) {
            onClose();
            return;
        }
        updateButtons();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ------------------------------------------------------------------ feeds

    private int[] feedRect(int i) {
        int fx0 = x0 + 6, fy0 = y0 + 18, fx1 = x0 + w - 6, fy1 = y0 + h - 64;
        if (maximised >= 0) {
            return new int[]{fx0, fy0, fx1, fy1};
        }
        int mw = (fx1 - fx0 - 4) / 2, mh = (fy1 - fy0 - 4) / 2;
        int cx = fx0 + (i % 2) * (mw + 4), cy = fy0 + (i / 2) * (mh + 4);
        return new int[]{cx, cy, cx + mw, cy + mh};
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) {
            return true;
        }
        for (int i = 0; i < 4; i++) {
            if (maximised >= 0 && i != maximised) {
                continue;
            }
            int[] r = feedRect(i);
            if (mx >= r[0] && mx < r[2] && my >= r[1] && my < r[3]) {
                maximised = maximised >= 0 ? -1 : i;
                return true;
            }
        }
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
        PrinterBlockEntity p = printer();
        g.fill(x0 - 3, y0 - 3, x0 + w + 3, y0 + h + 3, 0xFF15171B);
        g.fill(x0 - 2, y0 - 2, x0 + w + 2, y0 + h + 2, 0xFF2A2E35);
        g.fill(x0, y0, x0 + w, y0 + h, 0xFF0B0E12);
        if (p == null) {
            return;
        }
        g.drawString(font, font.plainSubstrByWidth(p.device().name(), w / 2), x0 + 6, y0 + 5, 0xFFE8892B, false);
        Mode m = p.mode();
        int stateColour = switch (m) {
            case PRINTING -> 0xFF3FCF6A;
            case PAUSED, SWAPPING -> 0xFFFFC53A;
            case FAILED -> 0xFFFF5A4F;
            case FINISHED -> 0xFF48B6FF;
            default -> 0xFFB8BEC8;
        };
        String state = Component.translatable("printcraft.phone.state." + m.name().toLowerCase(Locale.ROOT)).getString();
        g.drawString(font, state, x0 + w - 6 - font.width(state), y0 + 5, stateColour, false);

        float time = p.getLevel() == null ? 0 : p.getLevel().getGameTime() + partialTick;
        for (int i = 0; i < 4; i++) {
            if (maximised >= 0 && i != maximised) {
                continue;
            }
            feed(g, p, i, feedRect(i), time);
        }

        // numbers
        int ty = y0 + h - 58, tx = x0 + 6;
        int total = p.totalVoxels();
        float frac = total == 0 ? 0 : Math.min(1f, p.progress() / (float) total);
        g.drawString(font, font.plainSubstrByWidth(p.job() == null ? Component.translatable("printcraft.monitor.no_job").getString()
                : p.job().name(), w - 170), tx, ty, 0xFFFFFFFF, false);
        g.fill(tx, ty + 11, tx + w - 172, ty + 17, 0xFF2E5A6A);
        g.fill(tx, ty + 11, tx + (int) ((w - 172) * frac), ty + 17, 0xFF3FCF6A);
        String line2 = String.format(Locale.ROOT, "%.1f%%  %d / %d", frac * 100, p.progress(), total);
        int[] plan = p.plan();
        if (plan != null && plan.length > 0 && p.job() != null) {
            int res = p.job().resolution();
            int layer = plan[Math.min(p.progress(), plan.length - 1)] / (res * res) + 1;
            int top = plan[plan.length - 1] / (res * res) + 1;
            line2 += "   " + Component.translatable("printcraft.gui.layer", Math.min(layer, top), top).getString();
        }
        g.drawString(font, line2, tx, ty + 20, 0xFFB8BEC8, false);
        double rate = p.tier().voxelsPerTick * p.speedMode().speed * 20.0;
        int secs = rate <= 0 ? 0 : (int) Math.ceil((total - p.progress()) / rate);
        g.drawString(font, Component.translatable("printcraft.monitor.eta", com.evoled.printcraft.client.screen.Ui.time(secs),
                Math.round(p.temperature())), tx, ty + 30, 0xFF8C919B, false);
        // wireless adapter
        int wy = y0 + h - 18;
        if (p.hasAntenna()) {
            boolean cc = PrinterBlockEntity.isCcModem(p.antenna());
            g.drawString(font, cc ? Component.translatable("printcraft.monitor.channel", p.wirelessChannel())
                    : Component.translatable("printcraft.monitor.antenna"), tx, wy + 2, 0xFF7FD4FF, false);
        } else {
            g.drawString(font, font.plainSubstrByWidth(Component.translatable("printcraft.monitor.no_antenna").getString(), w - 170),
                    tx, wy + 2, 0xFF5A6070, false);
        }
    }

    /** One camera: the build so far, from its angle, with a CCTV frame round it. */
    private void feed(GuiGraphics g, PrinterBlockEntity p, int cam, int[] r, float time) {
        g.fill(r[0] - 1, r[1] - 1, r[2] + 1, r[3] + 1, 0xFF2E5A6A);
        g.fill(r[0], r[1], r[2], r[3], 0xFF06090C);
        byte[] vox = p.printVoxels();
        int[] plan = p.plan();
        if (vox != null && plan != null && p.job() != null) {
            int res = p.job().resolution();
            int count = Math.min(p.progress(), plan.length);
            int step = Math.max(1, plan.length / 400);
            int shown = p.mode().isRunning() ? (count / step) * step : count;
            int key = System.identityHashCode(vox) * 31 + shown;
            if (mesh == null || key != meshKey) {
                int[] pal = new int[GcodeParser.MAX_TOOLS * 2];
                for (int t = 0; t < GcodeParser.MAX_TOOLS; t++) {
                    int c = p.paletteColor(t);
                    pal[t] = c;
                    pal[t + GcodeParser.MAX_TOOLS] = 0xD8D4CC;
                }
                mesh = ModelMesh.build(res, vox, pal, null, plan, shown);
                meshKey = key;
            }
            float yaw = switch (cam) {
                case 1 -> 90f;
                case 2 -> 0f;
                case 3 -> time * 0.8f;
                default -> 0f;
            };
            float pitch = switch (cam) {
                case 2 -> 89f;
                case 3 -> 32f;
                default -> 14f;
            };
            float size = Math.min(r[2] - r[0], r[3] - r[1]) * 0.62f;
            g.enableScissor(r[0], r[1], r[2], r[3]);
            PoseStack pose = g.pose();
            pose.pushPose();
            pose.mulPose(new Matrix4f().translate((r[0] + r[2]) / 2f, (r[1] + r[3]) / 2f + size * 0.12f, 200)
                    .scale(size, -size, size).rotateX((float) Math.toRadians(pitch)).rotateY((float) Math.toRadians(yaw))
                    .translate(-0.5f, -0.3f, -0.5f));
            Lighting.setupFor3DItems();
            MultiBufferSource.BufferSource buffers = g.bufferSource();
            VertexConsumer vc = buffers.getBuffer(ModelMesh.renderType());
            ModelMesh.box(pose.last(), vc, -0.04f, -0.03f, -0.04f, 1.04f, 0f, 1.04f, 0x2C2F35, LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY);
            mesh.render(pose.last(), vc, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            if (p.mode().isRunning() && count < plan.length) {
                // the nozzle, over the block it's laying
                int idx = plan[count];
                float s = 1f / res;
                float hx = (idx % res) * s, hz = ((idx / res) % res) * s, hy = (idx / (res * res)) * s;
                ModelMesh.box(pose.last(), vc, hx - s * 0.2f, hy + s, hz - s * 0.2f, hx + s * 1.2f, hy + s * 1.6f, hz + s * 1.2f,
                        0xFF8A2A, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            }
            g.flush();
            pose.popPose();
            g.disableScissor();
        } else {
            String none = Component.translatable("printcraft.monitor.no_signal").getString();
            g.drawString(font, none, (r[0] + r[2]) / 2 - font.width(none) / 2, (r[1] + r[3]) / 2 - 4, 0xFF5A6070, false);
        }
        // scanlines, label, REC dot and the clock
        for (int y = r[1]; y < r[3]; y += 3) {
            g.fill(r[0], y, r[2], y + 1, 0x18000000);
        }
        g.drawString(font, "CAM " + (cam + 1) + " · " + CAMS[cam], r[0] + 3, r[1] + 3, 0xFFCFE6F0, false);
        if (((int) (time / 10)) % 2 == 0) {
            g.fill(r[2] - 22, r[1] + 4, r[2] - 17, r[1] + 9, 0xFFFF4040);
        }
        g.drawString(font, "REC", r[2] - 16, r[1] + 3, 0xFFFF8080, false);
        long day = p.getLevel() == null ? 0 : (p.getLevel().getDayTime() + 6000) % 24000;
        String clock = String.format(Locale.ROOT, "%02d:%02d", day / 1000, (day % 1000) * 60 / 1000);
        g.drawString(font, clock, r[2] - 3 - font.width(clock), r[3] - 11, 0xFF8C919B, false);
    }
}
