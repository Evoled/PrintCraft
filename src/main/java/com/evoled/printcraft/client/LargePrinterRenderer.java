package com.evoled.printcraft.client;

import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.PrinterState.Mode;
import com.evoled.printcraft.common.block.PrinterBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

/**
 * The Large-Format Printer's gantry, drawn from the controller: four posts on the Gantry Feet, rails along
 * both sides, a bridge that travels along them, a carriage that runs across the bridge and a Z column
 * carrying the hot end down to the block being laid. Missing feet show as red ghost outlines.
 */
public final class LargePrinterRenderer {
    private static final int FRAME = 0x3A3F47, RAIL = 0x8C8F95, CARRIAGE = 0xE8C547, HOTEND = 0x2B2E33;

    private LargePrinterRenderer() {
    }

    public static void render(PrinterBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light,
                              int overlay) {
        Level level = be.getLevel();
        if (level == null) {
            return;
        }
        VertexConsumer vc = buffers.getBuffer(ModelMesh.renderType());
        BlockPos origin = be.getBlockPos();
        int res = Math.max(1, be.areaSize());
        float top = (be.zoneFloorY() - origin.getY()) + res + 1.6f;
        BlockPos[] feet = be.gantryFeet();
        int fb = LightTexture.FULL_BRIGHT, ov = OverlayTexture.NO_OVERLAY;

        boolean complete = true;
        boolean holdingFeet = holdingFeet();
        for (BlockPos foot : feet) {
            if (!level.getBlockState(foot).is(ModContent.GANTRY_FOOT)) {
                complete = false;
                float x = foot.getX() - origin.getX(), y = foot.getY() - origin.getY(), z = foot.getZ() - origin.getZ();
                boolean blocked = !level.getBlockState(foot).canBeReplaced();
                if (holdingFeet && !blocked) {
                    // Create-style schematic ghost: the real block, see-through, gently pulsing
                    ghostBlock(pose, buffers, x, y, z, level.getGameTime() + partialTick);
                    // asking for the translucent buffer ends the solid one: fetch it again before drawing more
                    vc = buffers.getBuffer(ModelMesh.renderType());
                    outline(pose, vc, x, y, z, x + 1, y + 1, z + 1, 0x7FD4FF, fb, ov);
                } else {
                    outline(pose, vc, x, y, z, x + 1, y + 1, z + 1, blocked ? 0xFF8020 : 0xFF4040, fb, ov);
                }
            }
        }
        if (be.gantryMonitor()) {
            // the monitor faces the same way as the printer's front
            gantryMonitor(be, pose, vc, be.facing().getOpposite(), be.plan(), light, overlay);
            if (be.hasAntenna() && be.getLevel() != null && be.getLevel().getGameTime() - be.monitorMountedAt() > 30) {
                sideScreen(be, pose, buffers, be.facing().getOpposite());
                vc = buffers.getBuffer(ModelMesh.renderType()); // the text used its own buffers
            }
        }
        if (!complete) {
            return;
        }

        // posts: aluminium extrusion with dark slots, a base plate, gussets, and a cap where the rail sits
        for (BlockPos foot : feet) {
            float x = foot.getX() - origin.getX() + 0.5f, z = foot.getZ() - origin.getZ() + 0.5f, y = foot.getY() - origin.getY();
            ModelMesh.box(pose.last(), vc, x - 0.17f, y + 1f, z - 0.17f, x + 0.17f, top - 0.05f, z + 0.17f, POST, light, overlay);
            for (int sx = -1; sx <= 1; sx += 2) { // the T-slots down each face
                ModelMesh.box(pose.last(), vc, x + sx * 0.172f - 0.012f, y + 1.05f, z - 0.035f, x + sx * 0.172f + 0.012f,
                        top - 0.1f, z + 0.035f, SLOT, light, overlay);
                ModelMesh.box(pose.last(), vc, x - 0.035f, y + 1.05f, z + sx * 0.172f - 0.012f, x + 0.035f, top - 0.1f,
                        z + sx * 0.172f + 0.012f, SLOT, light, overlay);
            }
            ModelMesh.box(pose.last(), vc, x - 0.34f, y + 1f, z - 0.34f, x + 0.34f, y + 1.08f, z + 0.34f, FRAME, light, overlay);
            ModelMesh.box(pose.last(), vc, x - 0.26f, top - 0.1f, z - 0.26f, x + 0.26f, top + 0.02f, z + 0.26f, FRAME, light, overlay);
        }
        rail(pose, vc, feet[0], feet[2], origin, top, light, overlay);
        rail(pose, vc, feet[1], feet[3], origin, top, light, overlay);

        // where the head should be: over the block being laid, or parked at the near end
        Direction f = be.facing(), right = f.getClockWise();
        float tx, ty, tz;
        Mode mode = be.mode();
        int[] plan = be.plan();
        boolean working = (mode == Mode.PRINTING || mode == Mode.PAUSED || mode == Mode.SWAPPING) && plan != null
                && be.job() != null && plan.length > 0;
        if (working) {
            int idx = plan[Math.min(be.progress(), plan.length - 1)];
            BlockPos at = be.worldVoxelPos(idx, be.job().resolution());
            tx = at.getX() - origin.getX() + 0.5f;
            ty = at.getY() - origin.getY() + 1.05f;
            tz = at.getZ() - origin.getZ() + 0.5f;
        } else {
            BlockPos park = origin.relative(f, 1);
            tx = park.getX() - origin.getX() + 0.5f;
            ty = top - 1.4f;
            tz = park.getZ() - origin.getZ() + 0.5f;
        }
        if (be.clientGantry == null) {
            be.clientGantry = new float[]{tx, ty, tz};
        }
        float[] g = be.clientGantry;
        float k = Math.min(1f, 0.08f + partialTick * 0.05f);
        g[0] += (tx - g[0]) * k;
        g[1] += (ty - g[1]) * k;
        g[2] += (tz - g[2]) * k;

        // bridge across the two rails at the head's position along the build
        float leftLat = lateral(feet[0], origin, right) + 0.5f, rightLat = lateral(feet[1], origin, right) + 0.5f;
        float headLat = g[0] * right.getStepX() + g[2] * right.getStepZ();
        float headFwd = g[0] * f.getStepX() + g[2] * f.getStepZ();
        float[] a = toXZ(f, right, headFwd, leftLat), b = toXZ(f, right, headFwd, rightLat);
        float bt = 0.2f;
        // the bridge: a dark extrusion beam with a yellow rail carriage riding each side rail
        ModelMesh.box(pose.last(), vc, Math.min(a[0], b[0]) - bt, top + 0.12f, Math.min(a[1], b[1]) - bt,
                Math.max(a[0], b[0]) + bt, top + 0.42f, Math.max(a[1], b[1]) + bt, FRAME, light, overlay);
        ModelMesh.box(pose.last(), vc, Math.min(a[0], b[0]) - bt * 0.6f, top + 0.42f, Math.min(a[1], b[1]) - bt * 0.6f,
                Math.max(a[0], b[0]) + bt * 0.6f, top + 0.46f, Math.max(a[1], b[1]) + bt * 0.6f, RAIL, light, overlay);
        for (float[] end : new float[][]{a, b}) {
            ModelMesh.box(pose.last(), vc, end[0] - 0.32f, top + 0.02f, end[1] - 0.32f, end[0] + 0.32f, top + 0.3f, end[1] + 0.32f,
                    CARRIAGE, light, overlay);
        }
        // carriage on the bridge, Z column down to the hot end
        ModelMesh.box(pose.last(), vc, g[0] - 0.36f, top - 0.2f, g[2] - 0.36f, g[0] + 0.36f, top + 0.5f, g[2] + 0.36f,
                CARRIAGE, light, overlay);
        ModelMesh.box(pose.last(), vc, g[0] - 0.2f, top + 0.5f, g[2] - 0.2f, g[0] + 0.2f, top + 0.78f, g[2] + 0.2f, MOTOR,
                light, overlay); // Z motor on top
        // drag chain: a run of links along the left rail from its back end to the bridge
        float chainEnd = headFwd;
        float chainLat = leftLat - 0.5f;
        float backFwd = (feet[0].getX() - origin.getX()) * f.getStepX() + (feet[0].getZ() - origin.getZ()) * f.getStepZ() + 0.5f;
        float chainStart = Math.min(backFwd, chainEnd);
        for (float d = chainStart; d < Math.max(backFwd, chainEnd) - 0.05f; d += 0.3f) {
            float[] c0 = toXZ(f, right, d, chainLat);
            ModelMesh.box(pose.last(), vc, c0[0] - 0.12f, top + 0.18f, c0[1] - 0.12f, c0[0] + 0.12f, top + 0.36f, c0[1] + 0.12f,
                    ((int) (d * 3.33f) & 1) == 0 ? CHAIN : CHAIN_LIGHT, light, overlay);
        }
        // status light tower on the front-left post
        BlockPos lampFoot = feet[0];
        float lx = lampFoot.getX() - origin.getX() + 0.5f, lz = lampFoot.getZ() - origin.getZ() + 0.5f;
        Mode m = be.mode();
        int lamp = m == Mode.PRINTING ? 0x3FCF6A : m == Mode.PAUSED || m == Mode.SWAPPING ? 0xFFC53A
                : m == Mode.FAILED ? 0xFF4A3A : m == Mode.FINISHED ? 0x48B6FF : 0x3A3F47;
        ModelMesh.box(pose.last(), vc, lx - 0.06f, top + 0.02f, lz - 0.06f, lx + 0.06f, top + 0.3f, lz + 0.06f, FRAME, light, overlay);
        ModelMesh.box(pose.last(), vc, lx - 0.12f, top + 0.3f, lz - 0.12f, lx + 0.12f, top + 0.55f, lz + 0.12f, lamp,
                m == Mode.IDLE ? light : fb, overlay);
        ModelMesh.box(pose.last(), vc, lx - 0.13f, top + 0.55f, lz - 0.13f, lx + 0.13f, top + 0.6f, lz + 0.13f, FRAME, light, overlay);

        boolean printing = mode == Mode.PRINTING;
        boolean hot = printing || be.temperature() > 60;
        float time = be.getLevel() == null ? 0 : (be.getLevel().getGameTime() % 24000L) + partialTick;
        gantryHead(pose, vc, g[0], g[1], g[2], top, f, right, hot, printing ? fb : light, time, light, overlay);
        if (printing && be.activeTool() >= 0) {
            int bead = be.clientPrintColor(be.activeTool());
            if (bead >= 0) {
                // a thick 2 mm bead coming out of the big nozzle
                ModelMesh.box(pose.last(), vc, g[0] - 0.09f, g[1] - 0.14f, g[2] - 0.09f, g[0] + 0.09f, g[1], g[2] + 0.09f,
                        bead, light, overlay);
            }
        }
    }

    private static final int POST = 0x9BA1AA, SLOT = 0x2A2E35, MOTOR = 0x1C1E22, CHAIN = 0x1E2024, CHAIN_LIGHT = 0x34383F;

    /**
     * The Gantry Monitor on its pole above the controller, facing you: a screen with the job's progress,
     * three USB / floppy ports along the bottom edge, and a cradle on the right for a pocket computer or
     * phone. When it's mounted it rises up out of the printer.
     */
    private static void gantryMonitor(PrinterBlockEntity be, PoseStack pose, VertexConsumer vc, Direction f, int[] plan,
                                      int light, int overlay) {
        PoseStack.Pose p = pose.last();
        int fb = LightTexture.FULL_BRIGHT;
        // rising out of the printer: 0 when just mounted, 1 after a second and a half
        float rise = 1f;
        if (be.getLevel() != null) {
            float t = (be.getLevel().getGameTime() - be.monitorMountedAt()) / 30f;
            rise = t < 0 ? 1f : Math.min(1f, t);
            rise = 1f - (1f - rise) * (1f - rise); // ease out
        }
        float dy = -0.95f * (1f - rise);
        // screen faces back towards you (away from the build)
        Direction back = f.getOpposite(), side = f.getClockWise();
        float bx = back.getStepX(), bz = back.getStepZ(), sx = side.getStepX(), sz = side.getStepZ();
        float cx = 0.5f, cz = 0.5f;
        // pole
        ModelMesh.box(p, vc, 0.45f, 0.9f + dy, 0.45f, 0.55f, 1.4f + dy, 0.55f, FRAME, light, overlay);
        // housing
        boxAt(p, vc, cx, cz, 0.4f, 0.1f, 1.34f + dy, 1.98f + dy, sx, sz, bx, bz, 0x1B1D22, light, overlay);
        Mode m = be.mode();
        boolean on = rise > 0.95f && (m != Mode.IDLE || be.job() != null || be.temperature() > 40);
        float fx = cx + bx * 0.102f, fz = cz + bz * 0.102f;
        boxAt(p, vc, fx, fz, 0.36f, 0.004f, 1.44f, 1.94f, sx, sz, bx, bz, on ? 0x0F3A4A : 0x0B0D10, on ? fb : light, overlay);
        if (rise < 1f) {
            return; // ports and screen contents once it's up
        }
        if (on && plan != null && plan.length > 0) {
            float frac = Math.min(1f, be.progress() / (float) plan.length);
            float w = 0.32f * frac;
            float ox = fx + bx * 0.006f - sx * (0.32f - w), oz = fz + bz * 0.006f - sz * (0.32f - w);
            boxAt(p, vc, ox, oz, Math.max(0.004f, w), 0.004f, 1.49f, 1.53f, sx, sz, bx, bz, 0x3FCF6A, fb, overlay);
            int pc = be.clientPrintColor(Math.max(0, be.activeTool()));
            boxAt(p, vc, fx + bx * 0.006f, fz + bz * 0.006f, 0.09f, 0.004f, 1.6f, 1.84f, sx, sz, bx, bz, pc >= 0 ? pc : 0x6FD3E0,
                    fb, overlay);
        }
        // ports along the bottom edge, with whatever's plugged in sticking out
        for (int i = 0; i < PrinterBlockEntity.MONITOR_PORTS; i++) {
            float off = com.evoled.printcraft.common.block.GantryMonitorBlock.PORT_OFFSETS[i];
            float px = cx + bx * 0.104f + sx * off, pz = cz + bz * 0.104f + sz * off;
            boxAt(p, vc, px, pz, 0.06f, 0.004f, 1.36f, 1.41f, sx, sz, bx, bz, 0x05070A, light, overlay);
            int kind = be.monitorKind(i);
            if (kind == 1) { // flash drive
                boxAt(p, vc, px + bx * 0.05f, pz + bz * 0.05f, 0.035f, 0.05f, 1.365f, 1.405f, sx, sz, bx, bz, 0x3D8BFF, light, overlay);
                boxAt(p, vc, px + bx * 0.1f, pz + bz * 0.1f, 0.01f, 0.004f, 1.38f, 1.39f, sx, sz, bx, bz, 0x7FE3A0, fb, overlay);
            } else if (kind == 2) { // floppy, half in
                boxAt(p, vc, px + bx * 0.045f, pz + bz * 0.045f, 0.055f, 0.045f, 1.37f, 1.395f, sx, sz, bx, bz, 0x2B2E34, light, overlay);
            }
        }
        // the wireless adapter on top, and the side screen it lights up
        if (be.hasAntenna()) {
            boolean cc = PrinterBlockEntity.isCcModem(be.antenna());
            boolean ender = cc && net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(be.antenna().getItem()).getPath()
                    .equals("wireless_modem_advanced");
            float ax = cx - sx * 0.28f, az = cz - sz * 0.28f;
            if (cc) {
                // a CC modem: a little stone (or gold-trimmed ender) box with its light
                boxAt(p, vc, ax, az, 0.09f, 0.07f, 1.98f, 2.1f, sx, sz, bx, bz, ender ? 0x2F3A2E : 0x8E8E86, light, overlay);
                boxAt(p, vc, ax, az, 0.1f, 0.08f, 2.07f, 2.11f, sx, sz, bx, bz, ender ? 0xE0B83A : 0x6E6E68, light, overlay);
                boxAt(p, vc, ax + bx * 0.072f, az + bz * 0.072f, 0.03f, 0.003f, 2.02f, 2.05f, sx, sz, bx, bz, 0xFF3A3A, fb, overlay);
            } else {
                // PrintCraft Antenna: a whip with a blinking tip
                ModelMesh.box(p, vc, ax - 0.02f, 1.98f, az - 0.02f, ax + 0.02f, 2.45f, az + 0.02f, 0x2B2E33, light, overlay);
                boolean blink = be.getLevel() != null && (be.getLevel().getGameTime() / 10) % 2 == 0;
                ModelMesh.box(p, vc, ax - 0.035f, 2.45f, az - 0.035f, ax + 0.035f, 2.52f, az + 0.035f, blink ? 0xFF4A3A : 0x5A1E1A,
                        blink ? fb : light, overlay);
            }
            // side screen housing to the left of the monitor
            boxAt(p, vc, cx - sx * 0.66f, cz - sz * 0.66f, 0.25f, 0.06f, 1.43f, 1.87f, sx, sz, bx, bz, 0x23262B, light, overlay);
            boxAt(p, vc, cx - sx * 0.43f, cz - sz * 0.43f, 0.02f, 0.03f, 1.6f, 1.7f, sx, sz, bx, bz, FRAME, light, overlay);
        }
        // the cradle on the right, and what's docked in it
        float off = com.evoled.printcraft.common.block.GantryMonitorBlock.CRADLE_OFFSET;
        float rx = cx + sx * off + bx * 0.06f, rz = cz + sz * off + bz * 0.06f;
        boxAt(p, vc, rx, rz, 0.06f, 0.06f, 1.34f, 1.39f, sx, sz, bx, bz, FRAME, light, overlay);
        int dock = (be.monitorKinds() >> 6) & 3;
        if (dock == 1) { // CC pocket computer: cream case, green screen
            boxAt(p, vc, rx, rz, 0.055f, 0.02f, 1.39f, 1.62f, sx, sz, bx, bz, 0xE5E3D8, light, overlay);
            boxAt(p, vc, rx + bx * 0.021f, rz + bz * 0.021f, 0.04f, 0.002f, 1.45f, 1.6f, sx, sz, bx, bz, 0x1F2A1F, fb, overlay);
        } else if (dock == 2) { // PrintCraft Phone: dark slab, blue screen
            boxAt(p, vc, rx, rz, 0.05f, 0.015f, 1.39f, 1.6f, sx, sz, bx, bz, 0x23262B, light, overlay);
            boxAt(p, vc, rx + bx * 0.016f, rz + bz * 0.016f, 0.04f, 0.002f, 1.41f, 1.58f, sx, sz, bx, bz, 0x2F8FD0, fb, overlay);
        }
    }

    /**
     * The side screen's contents: a 20 x 8 terminal in ComputerCraft's colours, on the little panel to
     * the left of the monitor.
     */
    private static void sideScreen(PrinterBlockEntity be, PoseStack pose, MultiBufferSource buffers, Direction f) {
        com.evoled.printcraft.common.SideTerminal t = be.sideTerm;
        Direction back = f.getOpposite(), side = f.getClockWise();
        float bx = back.getStepX(), bz = back.getStepZ(), sx = side.getStepX(), sz = side.getStepZ();
        float left = -0.89f;
        float px = 0.5f + sx * left + bx * 0.062f, pz = 0.5f + sz * left + bz * 0.062f;
        float scale = 0.46f / (com.evoled.printcraft.common.SideTerminal.W * 6f);
        int fb = LightTexture.FULL_BRIGHT;
        pose.pushPose();
        pose.translate(px, 1.84f, pz);
        pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees((float) Math.toDegrees(Math.atan2(bx, bz))));
        pose.scale(scale, -scale, scale);
        VertexConsumer vc = buffers.getBuffer(ModelMesh.renderType());
        int w = com.evoled.printcraft.common.SideTerminal.W, h = com.evoled.printcraft.common.SideTerminal.H;
        // cell backgrounds, a run at a time
        for (int y = 0; y < h; y++) {
            int x = 0;
            while (x < w) {
                int c = t.bg[y * w + x];
                int end = x;
                while (end < w && t.bg[y * w + end] == c) {
                    end++;
                }
                ModelMesh.box(pose.last(), vc, x * 6f, y * 9f, -0.6f, end * 6f, (y + 1) * 9f, -0.2f,
                        com.evoled.printcraft.common.SideTerminal.PALETTE[c & 15], fb, OverlayTexture.NO_OVERLAY);
                x = end;
            }
        }
        // the characters, each centred in its cell (CC's text is monospaced)
        net.minecraft.client.gui.Font font = net.minecraft.client.Minecraft.getInstance().font;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                char ch = t.chars[y * w + x];
                if (ch == ' ') {
                    continue;
                }
                String str = String.valueOf(ch);
                float cxp = x * 6f + (6f - font.width(str)) / 2f;
                font.drawInBatch(str, cxp, y * 9f + 1f, 0xFF000000 | com.evoled.printcraft.common.SideTerminal.PALETTE[t.fg[y * w + x] & 15],
                        false, pose.last().pose(), buffers, net.minecraft.client.gui.Font.DisplayMode.POLYGON_OFFSET, 0, fb);
            }
        }
        pose.popPose();
    }

    private static final int BRASS = 0xC9A04E, BRASS_DARK = 0x8E6C2C, ALU = 0xB9BDC4, SOCK = 0xC8402E, FIN = 0x9AA0A8,
            DUCT = 0xE8892B, DUCT_DARK = 0xB3631A, FAN = 0x15171B;

    /**
     * The gantry's tool head, built like a big real one: a Z column down from the carriage to a printed
     * mount bracket, a finned heat sink with its fan, the heat break, a tall volcano heater block in a
     * red silicone sock, and a stepped 2 mm brass nozzle, with an orange printed fan duct round it
     * blowing on the fresh plastic. Units are blocks; (x, y, z) is the nozzle tip.
     */
    private static void gantryHead(PoseStack pose, VertexConsumer vc, float x, float y, float z, float top, Direction f,
                                   Direction right, boolean hot, int hotLight, float time, int light, int overlay) {
        PoseStack.Pose p = pose.last();
        float fx = f.getStepX(), fz = f.getStepZ(), rx = right.getStepX(), rz = right.getStepZ();
        // Z column (lead screw) and the printed mount bracket it carries
        ModelMesh.box(p, vc, x - 0.07f, y + 1.2f, z - 0.07f, x + 0.07f, top - 0.2f, z + 0.07f, RAIL, light, overlay);
        boxAt(p, vc, x, z, 0.34f, 0.10f, y + 1.1f, y + 1.22f, rx, rz, fx, fz, DUCT, light, overlay);
        boxAt(p, vc, x - fx * 0.2f, z - fz * 0.2f, 0.30f, 0.05f, y + 0.75f, y + 1.2f, rx, rz, fx, fz, DUCT_DARK, light, overlay);
        // heat sink: core and fins
        ModelMesh.box(p, vc, x - 0.12f, y + 0.72f, z - 0.12f, x + 0.12f, y + 1.1f, z + 0.12f, HOTEND, light, overlay);
        for (int i = 0; i < 6; i++) {
            float fy = y + 0.74f + i * 0.062f;
            ModelMesh.box(p, vc, x - 0.24f, fy, z - 0.24f, x + 0.24f, fy + 0.03f, z + 0.24f, FIN, light, overlay);
        }
        // fan on the front of the sink, blades turning
        float cx = x + fx * 0.27f, cz = z + fz * 0.27f;
        boxAt(p, vc, cx, cz, 0.22f, 0.03f, y + 0.72f, y + 1.08f, rx, rz, fx, fz, FAN, light, overlay);
        float spin = time * 40f;
        for (int b = 0; b < 3; b++) {
            double a = Math.toRadians(spin + b * 120);
            float ox = (float) Math.cos(a) * 0.1f, oy = (float) Math.sin(a) * 0.1f;
            float bx = cx + fx * 0.035f + rx * ox, bz = cz + fz * 0.035f + rz * ox;
            ModelMesh.box(p, vc, bx - 0.03f, y + 0.9f + oy - 0.03f, bz - 0.03f, bx + 0.03f, y + 0.9f + oy + 0.03f, bz + 0.03f,
                    0x5A5F68, light, overlay);
        }
        // heat break
        ModelMesh.box(p, vc, x - 0.05f, y + 0.6f, z - 0.05f, x + 0.05f, y + 0.74f, z + 0.05f, ALU, light, overlay);
        // volcano heater block in its silicone sock (glows a little when hot)
        boxAt(p, vc, x, z, 0.21f, 0.15f, y + 0.26f, y + 0.62f, rx, rz, fx, fz, hot ? 0xE0553A : SOCK, hot ? hotLight : light, overlay);
        boxAt(p, vc, x, z, 0.23f, 0.17f, y + 0.30f, y + 0.36f, rx, rz, fx, fz, ALU, light, overlay);
        // stepped brass nozzle: hex, then the cone, then the tip
        int tip = hot ? 0xFF8A2A : BRASS;
        ModelMesh.box(p, vc, x - 0.14f, y + 0.18f, z - 0.14f, x + 0.14f, y + 0.26f, z + 0.14f, BRASS_DARK, light, overlay);
        ModelMesh.box(p, vc, x - 0.10f, y + 0.08f, z - 0.10f, x + 0.10f, y + 0.18f, z + 0.10f, BRASS, light, overlay);
        ModelMesh.box(p, vc, x - 0.06f, y, z - 0.06f, x + 0.06f, y + 0.08f, z + 0.06f, tip, hot ? hotLight : light, overlay);
        // printed fan duct: two cheeks down the sides and a ring round the nozzle
        for (int side = -1; side <= 1; side += 2) {
            float dx = x + rx * 0.3f * side, dz = z + rz * 0.3f * side;
            boxAt(p, vc, dx, dz, 0.04f, 0.14f, y + 0.12f, y + 0.72f, rx, rz, fx, fz, DUCT, light, overlay);
        }
        boxAt(p, vc, x + fx * 0.28f, z + fz * 0.28f, 0.34f, 0.04f, y + 0.1f, y + 0.18f, rx, rz, fx, fz, DUCT, light, overlay);
        boxAt(p, vc, x - fx * 0.28f, z - fz * 0.28f, 0.34f, 0.04f, y + 0.1f, y + 0.18f, rx, rz, fx, fz, DUCT, light, overlay);
        for (int side = -1; side <= 1; side += 2) {
            boxAt(p, vc, x + rx * 0.3f * side, z + rz * 0.3f * side, 0.04f, 0.28f, y + 0.1f, y + 0.18f, rx, rz, fx, fz,
                    DUCT_DARK, light, overlay);
        }
    }

    /** A box centred on (x, z): halfR across the head (along right), halfF along its facing. */
    private static void boxAt(PoseStack.Pose p, VertexConsumer vc, float x, float z, float halfR, float halfF, float y0, float y1,
                              float rx, float rz, float fx, float fz, int color, int light, int overlay) {
        float hx = Math.abs(rx) * halfR + Math.abs(fx) * halfF, hz = Math.abs(rz) * halfR + Math.abs(fz) * halfF;
        ModelMesh.box(p, vc, x - hx, y0, z - hz, x + hx, y1, z + hz, color, light, overlay);
    }

    private static float lateral(BlockPos p, BlockPos origin, Direction right) {
        return (p.getX() - origin.getX()) * right.getStepX() + (p.getZ() - origin.getZ()) * right.getStepZ();
    }

    /** Block-relative x/z of a point given as (forward, lateral) along the controller's axes. */
    private static float[] toXZ(Direction f, Direction right, float fwd, float lat) {
        return new float[]{f.getStepX() * fwd + right.getStepX() * lat, f.getStepZ() * fwd + right.getStepZ() * lat};
    }

    private static void rail(PoseStack pose, VertexConsumer vc, BlockPos a, BlockPos b, BlockPos origin, float top, int light,
                             int overlay) {
        float ax = a.getX() - origin.getX() + 0.5f, az = a.getZ() - origin.getZ() + 0.5f;
        float bx = b.getX() - origin.getX() + 0.5f, bz = b.getZ() - origin.getZ() + 0.5f;
        float t = 0.15f;
        // the extrusion the rail is bolted to, then the steel linear rail on top, then a motor at the back end
        ModelMesh.box(pose.last(), vc, Math.min(ax, bx) - t, top - 0.12f, Math.min(az, bz) - t, Math.max(ax, bx) + t,
                top + 0.02f, Math.max(az, bz) + t, FRAME, light, overlay);
        float rt = 0.06f;
        ModelMesh.box(pose.last(), vc, Math.min(ax, bx) - rt, top + 0.02f, Math.min(az, bz) - rt, Math.max(ax, bx) + rt,
                top + 0.1f, Math.max(az, bz) + rt, RAIL, light, overlay);
        ModelMesh.box(pose.last(), vc, bx - 0.22f, top + 0.02f, bz - 0.22f, bx + 0.22f, top + 0.4f, bz + 0.22f, MOTOR, light, overlay);
        ModelMesh.box(pose.last(), vc, bx - 0.23f, top + 0.33f, bz - 0.23f, bx + 0.23f, top + 0.4f, bz + 0.23f, RAIL, light, overlay);
    }

    private static boolean holdingFeet() {
        net.minecraft.client.player.LocalPlayer p = net.minecraft.client.Minecraft.getInstance().player;
        return p != null && (p.getMainHandItem().is(ModContent.GANTRY_FOOT.asItem())
                || p.getOffhandItem().is(ModContent.GANTRY_FOOT.asItem()));
    }

    private static void ghostBlock(PoseStack pose, MultiBufferSource buffers, float x, float y, float z, float time) {
        float alpha = 0.35f + 0.15f * (float) Math.sin(time * 0.15f);
        net.minecraft.world.level.block.state.BlockState state = ModContent.GANTRY_FOOT.defaultBlockState();
        net.minecraft.client.renderer.block.BlockRenderDispatcher br = net.minecraft.client.Minecraft.getInstance().getBlockRenderer();
        VertexConsumer translucent = new AlphaConsumer(buffers.getBuffer(net.minecraft.client.renderer.RenderType.entityTranslucent(
                net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS)), alpha);
        pose.pushPose();
        pose.translate(x + 0.02f, y + 0.02f, z + 0.02f);
        pose.scale(0.96f, 0.96f, 0.96f);
        br.getModelRenderer().renderModel(pose.last(), translucent, state, br.getBlockModel(state), 0.75f, 0.9f, 1f,
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    private static void outline(PoseStack pose, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1, float z1,
                                int c, int light, int overlay) {
        float t = 0.03f;
        for (float y : new float[]{y0, y1}) {
            ModelMesh.box(pose.last(), vc, x0, y - t, z0 - t, x1, y + t, z0 + t, c, light, overlay);
            ModelMesh.box(pose.last(), vc, x0, y - t, z1 - t, x1, y + t, z1 + t, c, light, overlay);
            ModelMesh.box(pose.last(), vc, x0 - t, y - t, z0, x0 + t, y + t, z1, c, light, overlay);
            ModelMesh.box(pose.last(), vc, x1 - t, y - t, z0, x1 + t, y + t, z1, c, light, overlay);
        }
        for (float x : new float[]{x0, x1}) {
            for (float z : new float[]{z0, z1}) {
                ModelMesh.box(pose.last(), vc, x - t, y0, z - t, x + t, y1, z + t, c, light, overlay);
            }
        }
    }
}
