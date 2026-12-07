package com.evoled.printcraft.client;

import com.evoled.printcraft.common.PrinterState.Mode;
import com.evoled.printcraft.common.PrinterTier;
import com.evoled.printcraft.common.block.AmsBlockEntity;
import com.evoled.printcraft.common.block.PrinterBlock;
import com.evoled.printcraft.common.block.PrinterBlockEntity;
import com.evoled.printcraft.common.component.PrintedModelData;
import com.evoled.printcraft.core.GcodeParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Arrays;

/**
 * Draws a printer's moving parts: bed and part, gantry/arm, print heads with spinning part-cooling
 * fans and a bead of plastic at the nozzle, spools that turn while feeding, and the PTFE tubes from
 * the spools (or the AMS) to the head. Everything is in pixels (1/16 block) in the printer's own
 * frame (front = south), rotated to the block's facing.
 *
 * Motion is smoothed on the client: the server syncs progress a few times a second together with
 * the deposition rate, and the renderer advances the head continuously between updates.
 */
public class PrinterRenderer implements BlockEntityRenderer<PrinterBlockEntity> {
    private static final float AX = 2f, AZ = 2f, A = 12f;
    /**
     * Printed parts are drawn at this size (pixels) so the tallest model still fits between the bed
     * and the nozzle/gantry on every style: the build volume is 12 px wide but only ~9.6 px tall.
     */
    private static final float S = 9.6f;
    private static final float PX = AX + (A - S) / 2f, PZ = AZ + (A - S) / 2f;
    private static final float SLINGER_BED_TOP = 3.2f;
    private static final float COREXY_NOZZLE_TIP = 12.4f;
    private static final float COREXY_BED_LOW = 2.6f;

    private static final int HEAD_COLOR = 0x26292E;
    private static final int RAIL_COLOR = 0xA7ADB6;
    private static final int ARM_COLOR = 0x3B3F46;
    private static final int BED_BASE = 0x2C2F35;
    private static final int BED_SHEET = 0xC9A24F;
    private static final int NOZZLE_HOT = 0xFF5A1F;
    private static final int NOZZLE_COLD = 0xB08D57;
    private static final int TUBE = 0xDCE6EC;
    private static final int SPOOL_FLANGE = 0x2B2E34;

    public PrinterRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(PrinterBlockEntity be, float partialTick, PoseStack poseStack, MultiBufferSource buffers,
                       int light, int overlay) {
        PrinterTier tier = be.tier();
        PrinterTier.Style style = tier.style;
        if (style == PrinterTier.Style.GANTRY) {
            LargePrinterRenderer.render(be, partialTick, poseStack, buffers, light, overlay);
            return;
        }
        if (style == PrinterTier.Style.DELTA) {
            renderDelta(be, partialTick, poseStack, buffers, light, overlay);
            return;
        }
        VertexConsumer vc = buffers.getBuffer(ModelMesh.renderType());
        PrintedModelData job = be.job();
        int[] plan = be.plan();
        Mode mode = be.mode();
        boolean active = mode == Mode.PRINTING || mode == Mode.HEATING || mode == Mode.SWAPPING;
        boolean printing = mode == Mode.PRINTING;
        boolean hot = be.temperature() > 60;

        // ---- frame timing for smooth motion
        long now = Util.getMillis();
        double dtTicks = be.clientLastFrame == 0 ? 0 : Math.min(5.0, (now - be.clientLastFrame) / 50.0);
        be.clientLastFrame = now;
        if (hot || printing) {
            be.clientSpin = (float) ((be.clientSpin + dtTicks * (printing ? 40 : 15)) % 360);
        }

        poseStack.pushPose();
        BlockState state = be.getBlockState();
        Direction facing = state.hasProperty(PrinterBlock.FACING) ? state.getValue(PrinterBlock.FACING) : Direction.SOUTH;
        poseStack.translate(0.5, 0, 0.5);
        poseStack.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
        poseStack.translate(-0.5, 0, -0.5);

        // ---- smoothed progress -> nozzle position in part coordinates (0..1)
        int count = 0;
        boolean showPath = false;
        float hx = 0.08f, hy = 0.9f, hz = 0.08f;
        if (job != null && plan != null && plan.length > 0) {
            double target = Math.min(be.progress(), plan.length);
            double shown = be.clientShownProgress;
            if (!printing || shown < 0 || shown > plan.length) {
                shown = target;
            } else {
                shown += be.clientRate * dtTicks;
                double maxAhead = be.clientRate * 8 + 0.5;
                if (shown > target + maxAhead) {
                    shown = target + maxAhead;
                }
                if (shown < target - 0.5) {
                    shown += (target - shown) * Math.min(1.0, dtTicks * 0.4);
                }
                shown = Math.min(shown, plan.length);
            }
            be.clientShownProgress = shown;
            count = (int) Math.floor(shown);
            showPath = active || count > 0;
            if (showPath) {
                int res = job.resolution();
                int i0 = Math.min(count, plan.length - 1);
                int i1 = Math.min(i0 + 1, plan.length - 1);
                float f = printing ? (float) (shown - Math.floor(shown)) : 0f;
                float[] p0 = voxelCentre(plan[i0], res);
                float[] p1 = voxelCentre(plan[i1], res);
                hx = p0[0] + (p1[0] - p0[0]) * f;
                hy = p0[1] + (p1[1] - p0[1]) * f;
                hz = p0[2] + (p1[2] - p0[2]) * f;
            }
        } else {
            be.clientShownProgress = -1;
        }

        // ---- auto bed levelling probe
        Probe probe = mode == Mode.LEVELING && be.getLevel() != null ? probe(be, partialTick) : null;

        // ---- bed + nozzle placement for this style
        float bedTop;
        float bedShiftZ = 0;
        float nozzleX, nozzleY, nozzleZ;
        if (probe != null) {
            if (style.bedMovesDown()) {
                bedTop = COREXY_NOZZLE_TIP - 1.2f;
                nozzleX = AX + probe.u * A;
                nozzleZ = AZ + probe.v * A;
                nozzleY = bedTop + 1.2f * (1 - probe.dip);
            } else {
                bedTop = SLINGER_BED_TOP;
                bedShiftZ = 8f - (AZ + probe.v * A);
                nozzleX = AX + probe.u * A;
                nozzleZ = 8f;
                nozzleY = bedTop + 1.4f * (1 - probe.dip);
            }
        } else if (!style.bedMovesDown() && mode == Mode.IDLE && be.clientLevelCorner >= 0) {
            // manual levelling paper test: head over the chosen corner, nozzle resting on paper
            int c = be.clientLevelCorner;
            float tu = (c % 2 == 0) ? 0.06f : 0.94f;
            float tv = (c < 2) ? 0.06f : 0.94f;
            float k = (float) Math.min(1.0, dtTicks * 0.25);
            be.clientLvlU += (tu - be.clientLvlU) * k;
            be.clientLvlV += (tv - be.clientLvlV) * k;
            bedTop = SLINGER_BED_TOP;
            bedShiftZ = 8f - (AZ + be.clientLvlV * A);
            nozzleX = AX + be.clientLvlU * A;
            nozzleZ = 8f;
            boolean arrived = Math.abs(tu - be.clientLvlU) < 0.01f && Math.abs(tv - be.clientLvlV) < 0.01f;
            nozzleY = bedTop + (arrived ? 0.1f : 1.5f);
            // the sheet of paper under the nozzle
            box(poseStack, vc, nozzleX - 1.6f, bedTop, nozzleZ - 1.2f, nozzleX + 1.6f, bedTop + 0.06f, nozzleZ + 2.4f,
                    0xF4F1E8, light, overlay);
        } else if (style.bedMovesDown()) {
            bedTop = showPath ? Math.max(COREXY_BED_LOW, COREXY_NOZZLE_TIP - hy * S) : COREXY_BED_LOW;
            nozzleX = showPath ? PX + hx * S : AX + 1;
            nozzleZ = showPath ? PZ + hz * S : AZ + 1;
            nozzleY = showPath ? bedTop + hy * S : COREXY_NOZZLE_TIP;
        } else {
            bedTop = SLINGER_BED_TOP;
            if (showPath) {
                bedShiftZ = 8f - (PZ + hz * S);
            } else if (be.bedOccupied()) {
                bedShiftZ = 3.5f; // done: bed slides out to the front to present the part
            }
            nozzleX = showPath ? PX + hx * S : AX + 0.5f;
            nozzleZ = 8f;
            nozzleY = showPath ? bedTop + hy * S : 13.0f;
        }
        // when not printing, glide to the park/home position instead of jumping there
        boolean free = probe == null && !printing && !(mode == Mode.IDLE && be.clientLevelCorner >= 0 && !style.bedMovesDown());
        if (be.clientPark == null || !free) {
            be.clientPark = new float[]{nozzleX, nozzleY, nozzleZ, bedTop, bedShiftZ};
        } else {
            float k = (float) Math.min(1.0, dtTicks * 0.12);
            float[] pk = be.clientPark;
            float[] tgt = {nozzleX, nozzleY, nozzleZ, bedTop, bedShiftZ};
            for (int i = 0; i < 5; i++) {
                pk[i] += (tgt[i] - pk[i]) * k;
            }
            nozzleX = pk[0];
            nozzleY = pk[1];
            nozzleZ = pk[2];
            bedTop = pk[3];
            bedShiftZ = pk[4];
        }

        // ---- bed plate
        box(poseStack, vc, AX - 0.6f, bedTop - 1.0f, AZ - 0.6f + bedShiftZ, AX + A + 0.6f, bedTop - 0.3f,
                AZ + A + 0.6f + bedShiftZ, BED_BASE, light, overlay);
        box(poseStack, vc, AX - 0.4f, bedTop - 0.3f, AZ - 0.4f + bedShiftZ, AX + A + 0.4f, bedTop - 0.02f,
                AZ + A + 0.4f + bedShiftZ, BED_SHEET, light, overlay);

        // ---- probe marks and touch flash
        if (probe != null) {
            for (int i = 0; i < probe.done; i++) {
                float[] uv = probePoint(i);
                float px = AX + uv[0] * A, pz = AZ + uv[1] * A + bedShiftZ;
                box(poseStack, vc, px - 0.3f, bedTop - 0.02f, pz - 0.3f, px + 0.3f, bedTop + 0.08f, pz + 0.3f, 0x3FCF6A,
                        LightTexture.FULL_BRIGHT, overlay);
            }
            if (probe.dip > 0.85f) {
                box(poseStack, vc, nozzleX - 0.5f, bedTop - 0.02f, nozzleZ - 0.5f, nozzleX + 0.5f, bedTop + 0.12f,
                        nozzleZ + 0.5f, 0x7CFF9A, LightTexture.FULL_BRIGHT, overlay);
            }
        }

        // ---- the part printed so far
        if (job != null && plan != null) {
            int[] palette = supportPalette(be);
            int key = ((count * 31 + Arrays.hashCode(palette)) * 31 + Arrays.hashCode(be.clientMaterials())) * 31 + be.defects() + (be.supportsActive() ? 7919 : 0);
            if (!(be.clientRenderCache instanceof ModelMesh) || be.clientRenderModel != job || be.clientRenderCount != key) {
                be.clientRenderCache = ModelMesh.build(job.resolution(), be.printVoxels(), palette, be.clientMaterials(), plan, count,
                        be.defects(), be.defectSeed());
                be.clientRenderModel = job;
                be.clientRenderCount = key;
            }
            poseStack.pushPose();
            poseStack.translate(PX / 16f, bedTop / 16f, (PZ + bedShiftZ) / 16f);
            poseStack.scale(S / 16f, S / 16f, S / 16f);
            ((ModelMesh) be.clientRenderCache).render(poseStack.last(), vc, light, overlay);
            poseStack.popPose();
        }

        // ---- the finished part waiting on the bed, or a failed print's spaghetti
        PrintedModelData onBed = be.bedPart();
        if (onBed != null && !active && be.progress() == 0) {
            if (be.clientBedKey != onBed) {
                be.clientBedCache = ModelMesh.build(onBed);
                be.clientBedKey = onBed;
            }
            poseStack.pushPose();
            poseStack.translate(PX / 16f, bedTop / 16f, (PZ + bedShiftZ) / 16f);
            poseStack.scale(S / 16f, S / 16f, S / 16f);
            ((ModelMesh) be.clientBedCache).render(poseStack.last(), vc, light, overlay);
            poseStack.popPose();
        }
        if (be.messOnBed()) {
            Object key = "mess" + be.messSeed() + ":" + be.messColor();
            if (!key.equals(be.clientBedKey) || !(be.clientBedCache instanceof ModelMesh)) {
                be.clientBedCache = spaghetti(be.messSeed(), be.messColor());
                be.clientBedKey = key;
            }
            poseStack.pushPose();
            poseStack.translate(PX / 16f, bedTop / 16f, (PZ + bedShiftZ) / 16f);
            poseStack.scale(S / 16f, S / 16f, S / 16f);
            ((ModelMesh) be.clientBedCache).render(poseStack.last(), vc, light, overlay);
            poseStack.popPose();
        }

        // ---- motion system, heads, spools and tubes
        int activeTool = Math.max(0, be.activeTool());
        int beadColor = printing ? be.clientPrintColor(activeTool) : -1;
        boolean spinning = printing;
        float spoolAngle = be.clientSpin * 0.5f;
        java.util.List<Direction> amsSides = amsDirections(be, facing);
        Direction amsSide = amsSides.isEmpty() ? null : amsSides.get(0);

        switch (style) {
            case CANTILEVER -> {
                float armY = nozzleY + 2.6f;
                box(poseStack, vc, 3f, armY, 7.0f, nozzleX + 1.2f, armY + 1.4f, 9.0f, ARM_COLOR, light, overlay);
                box(poseStack, vc, 3f, armY + 1.4f, 7.6f, nozzleX, armY + 1.7f, 8.4f, RAIL_COLOR, light, overlay);
                head(poseStack, vc, nozzleX, nozzleY, nozzleZ, HEAD_COLOR, hot, beadColor, be.clientSpin, light, overlay);
                // spool on the side of the column
                spool(poseStack, vc, -1.6f, 12.5f, 8f, 2.6f, be.clientOwnColors[0], be.clientOwnFill[0], spinning ? spoolAngle : 0,
                        light, overlay);
                tube(poseStack, vc, new float[]{0.2f, 14.2f, 8f}, new float[]{nozzleX, nozzleY + 2.4f, nozzleZ}, 3f, be.clientOwnColors[0],
                        light, overlay);
            }
            case BEDSLINGER -> {
                float barY = nozzleY + 2.4f;
                box(poseStack, vc, 2f, barY, 7.3f, 14f, barY + 0.8f, 7.9f, RAIL_COLOR, light, overlay);
                box(poseStack, vc, 2f, barY, 8.1f, 14f, barY + 0.8f, 8.7f, RAIL_COLOR, light, overlay);
                // lead screws turn with Z
                box(poseStack, vc, 0.7f, 2.2f, 7.7f, 1.3f, 15f, 8.3f, 0x8C8F95, light, overlay);
                box(poseStack, vc, 14.7f, 2.2f, 7.7f, 15.3f, 15f, 8.3f, 0x8C8F95, light, overlay);
                head(poseStack, vc, nozzleX, nozzleY, nozzleZ, HEAD_COLOR, hot, beadColor, be.clientSpin, light, overlay);
                if (amsSide != null) {
                    tube(poseStack, vc, sideEntry(amsSide), new float[]{nozzleX, nozzleY + 2.4f, nozzleZ}, 3f, beadColor, light, overlay);
                } else {
                    // spool on top of the frame
                    spool(poseStack, vc, 8f, 18.6f, 8f, 2.4f, be.clientOwnColors[0], be.clientOwnFill[0],
                            spinning ? spoolAngle : 0, light, overlay);
                    tube(poseStack, vc, new float[]{8f, 16.2f, 8f}, new float[]{nozzleX, nozzleY + 2.4f, nozzleZ}, 2.5f, be.clientOwnColors[0],
                            light, overlay);
                }
            }
            case COREXY_ENCLOSED -> {
                float barY = COREXY_NOZZLE_TIP + 2.0f;
                float tipY = probe != null ? nozzleY : COREXY_NOZZLE_TIP;
                box(poseStack, vc, 1f, barY, nozzleZ - 0.5f, 15f, barY + 0.7f, nozzleZ + 0.5f, RAIL_COLOR, light, overlay);
                // Y carriages riding the side rails
                box(poseStack, vc, 1.2f, barY - 0.3f, nozzleZ - 0.9f, 2.4f, barY + 1.0f, nozzleZ + 0.9f, ARM_COLOR, light, overlay);
                box(poseStack, vc, 13.6f, barY - 0.3f, nozzleZ - 0.9f, 14.8f, barY + 1.0f, nozzleZ + 0.9f, ARM_COLOR, light, overlay);
                head(poseStack, vc, nozzleX, tipY, nozzleZ, HEAD_COLOR, hot, beadColor, be.clientSpin, light, overlay);
                float[] headIn = {nozzleX, tipY + 2.4f, nozzleZ};
                if (amsSide != null) {
                    for (Direction side : amsSides) {
                        tube(poseStack, vc, sideEntry(side), headIn, 3f, beadColor, light, overlay);
                    }
                } else {
                    spool(poseStack, vc, 8f, 10f, -2.4f, 2.6f, be.clientOwnColors[0], be.clientOwnFill[0],
                            spinning ? spoolAngle : 0, light, overlay);
                    tube(poseStack, vc, new float[]{8f, 15.8f, 1.0f}, headIn, 3f, be.clientOwnColors[0], light, overlay);
                }
            }
            case COREXY_TOOLCHANGER -> {
                float barY = COREXY_NOZZLE_TIP + 2.0f;
                box(poseStack, vc, 1f, barY, nozzleZ - 0.5f, 15f, barY + 0.7f, nozzleZ + 0.5f, RAIL_COLOR, light, overlay);
                box(poseStack, vc, nozzleX - 1.3f, barY - 0.4f, nozzleZ - 1.3f, nozzleX + 1.3f, barY, nozzleZ + 1.3f,
                        ARM_COLOR, light, overlay);
                box(poseStack, vc, 1f, COREXY_NOZZLE_TIP + 0.4f, 0.6f, 15f, COREXY_NOZZLE_TIP + 0.9f, 1.4f, RAIL_COLOR,
                        light, overlay);
                for (Direction side : amsSides) {
                    // AMS feeds into the tool dock
                    tube(poseStack, vc, sideEntry(side), new float[]{8f, COREXY_NOZZLE_TIP + 1.0f, 1.2f}, 3f, light, overlay);
                }
                int activeHead = activeTool % tier.heads;
                boolean fedByAms = !amsSides.isEmpty();
                for (int h = 0; h < tier.heads; h++) {
                    int color = h == activeHead && active ? be.clientSpoolColor(activeTool) : be.clientSpoolColor(h);
                    int body = color < 0 ? HEAD_COLOR : darken(color);
                    boolean thisActive = (h == activeHead && active) || (probe != null && h == activeHead);
                    float hxp, hyp, hzp;
                    if (thisActive) {
                        hxp = nozzleX;
                        hyp = probe != null ? nozzleY : COREXY_NOZZLE_TIP;
                        hzp = nozzleZ;
                    } else {
                        hxp = 3.0f + h * 3.33f;
                        hyp = COREXY_NOZZLE_TIP - 0.3f;
                        hzp = 2.0f;
                    }
                    head(poseStack, vc, hxp, hyp, hzp, body, thisActive && hot, thisActive ? beadColor : -1,
                            thisActive ? be.clientSpin : 0, light, overlay);
                    // one spool per head along the top-back, each with its own tube
                    float sx = 3.0f + h * 3.33f;
                    int own = be.clientOwnColors[h];
                    if (own >= 0) {
                        boolean ownFeeding = thisActive && spinning && be.clientActiveSource == h;
                        spool(poseStack, vc, sx, 18.0f, 0.8f, 1.5f, own, be.clientOwnFill[h], ownFeeding ? spoolAngle : 0, light,
                                overlay);
                        tube(poseStack, vc, new float[]{sx, 16.4f, 1.2f}, new float[]{hxp, hyp + 2.4f, hzp}, 2.2f, own, light, overlay);
                    } else if (fedByAms) {
                        tube(poseStack, vc, new float[]{8f, COREXY_NOZZLE_TIP + 1.0f, 1.2f}, new float[]{hxp, hyp + 2.4f, hzp},
                                1.5f, light, overlay);
                    }
                }
            }
        }
        if (be.hasMixer()) {
            float mx = nozzleX, mz = nozzleZ;
            float my = switch (style) {
                case COREXY_ENCLOSED, COREXY_TOOLCHANGER -> probe != null ? nozzleY : COREXY_NOZZLE_TIP;
                default -> nozzleY;
            };
            boolean blending = printing && be.mixTarget(activeTool) >= 0;
            float time = be.getLevel() == null ? 0 : (be.getLevel().getGameTime() % 24000L) + partialTick;
            mixer(poseStack, vc, be, mx, my, mz, blending, active, time, light, overlay);
        }
        poseStack.popPose();
    }

    // ================================================================== delta (Kossel-style)

    private static final int DELTA_FRAME = 0x2B2E34, DELTA_TOWER = 0x3A3F47, DELTA_RAIL = 0x9AA0A8, DELTA_CARRIAGE = 0x2EC4B6,
            DELTA_XL_CARRIAGE = 0xE84A8B, DELTA_ARM = 0x1E1F22, DELTA_BALL = 0xC8CDD4;

    /**
     * A delta printer: three vertical towers around a round fixed bed, a carriage riding each tower, and
     * a pair of parallel carbon arms from each carriage down to the effector (the hot end). The
     * carriages' heights come from real delta inverse kinematics, so the arms swing as the head moves.
     * Everything is in pixels; the Delta is 1x1x4 blocks, the XL 3x3x5.
     */
    private void renderDelta(PrinterBlockEntity be, float partialTick, PoseStack poseStack, MultiBufferSource buffers, int light,
                             int overlay) {
        PrinterTier tier = be.tier();
        boolean xl = tier.frameRadius() > 0;
        VertexConsumer vc = buffers.getBuffer(ModelMesh.renderType());
        PrintedModelData job = be.job();
        int[] plan = be.plan();
        Mode mode = be.mode();
        boolean active = mode == Mode.PRINTING || mode == Mode.HEATING || mode == Mode.SWAPPING;
        boolean printing = mode == Mode.PRINTING;
        boolean hot = be.temperature() > 60;

        long now = Util.getMillis();
        double dtTicks = be.clientLastFrame == 0 ? 0 : Math.min(5.0, (now - be.clientLastFrame) / 50.0);
        be.clientLastFrame = now;
        if (hot || printing) {
            be.clientSpin = (float) ((be.clientSpin + dtTicks * (printing ? 40 : 15)) % 360);
        }

        poseStack.pushPose();
        BlockState state = be.getBlockState();
        Direction facing = state.hasProperty(PrinterBlock.FACING) ? state.getValue(PrinterBlock.FACING) : Direction.SOUTH;
        poseStack.translate(0.5, 0, 0.5);
        poseStack.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
        poseStack.translate(-0.5, 0, -0.5);

        final float cx = 8f, cz = 8f;
        float towerR = xl ? 21.5f : 6.6f;
        float armL = xl ? 33f : 13.8f;
        float bedR = xl ? 22f : 7.4f;
        float bedTop = xl ? 5.5f : 4.6f;
        // leave room above the top ring for the built-in AMS, inside the space the frame reserves
        float topY = tier.frameHeight() * 16f - 2f - (xl ? 10.5f : 8.5f);
        float effR = xl ? 3.4f : 2.0f;
        float carIn = xl ? 1.6f : 1.0f;
        float tw = xl ? 1.6f : 0.75f;

        // the model cube: life-size statues fill sc blocks; a 1-block model fits the bed
        int sc = job == null ? 1 : job.scale();
        float modelPx = sc > 1 ? sc * 16f : Math.min(16f, bedR * 1.9f);
        float mx0 = cx - modelPx / 2f, mz0 = cz - modelPx / 2f;

        // ---- smoothed progress -> head position
        int count = 0;
        boolean showPath = false;
        float hx = 0.5f, hy = 0.9f, hz = 0.5f;
        if (job != null && plan != null && plan.length > 0) {
            double target = Math.min(be.progress(), plan.length);
            double shown = be.clientShownProgress;
            if (!printing || shown < 0 || shown > plan.length) {
                shown = target;
            } else {
                shown += be.clientRate * dtTicks;
                double maxAhead = be.clientRate * 8 + 0.5;
                if (shown > target + maxAhead) {
                    shown = target + maxAhead;
                }
                if (shown < target - 0.5) {
                    shown += (target - shown) * Math.min(1.0, dtTicks * 0.4);
                }
                shown = Math.min(shown, plan.length);
            }
            be.clientShownProgress = shown;
            count = (int) Math.floor(shown);
            showPath = active || count > 0;
            if (showPath) {
                int res = job.resolution();
                int i0 = Math.min(count, plan.length - 1);
                int i1 = Math.min(i0 + 1, plan.length - 1);
                float f = printing ? (float) (shown - Math.floor(shown)) : 0f;
                float[] p0 = voxelCentre(plan[i0], res);
                float[] p1 = voxelCentre(plan[i1], res);
                hx = p0[0] + (p1[0] - p0[0]) * f;
                hy = p0[1] + (p1[1] - p0[1]) * f;
                hz = p0[2] + (p1[2] - p0[2]) * f;
            }
        } else {
            be.clientShownProgress = -1;
        }

        Probe probe = mode == Mode.LEVELING && be.getLevel() != null ? probe(be, partialTick) : null;
        float parkY = topY - 4f - (float) Math.sqrt(armL * armL - (towerR - carIn - effR) * (towerR - carIn - effR));
        float ex, ey, ez;
        if (probe != null) {
            ex = cx + (probe.u - 0.5f) * bedR * 1.3f;
            ez = cz + (probe.v - 0.5f) * bedR * 1.3f;
            ey = bedTop + 1.4f * (1 - probe.dip);
        } else if (showPath) {
            ex = mx0 + hx * modelPx;
            ey = bedTop + hy * modelPx;
            ez = mz0 + hz * modelPx;
        } else {
            ex = cx;
            ey = parkY;
            ez = cz;
        }
        boolean free = probe == null && !printing;
        if (be.clientPark == null || !free) {
            be.clientPark = new float[]{ex, ey, ez, 0, 0};
        } else {
            float k = (float) Math.min(1.0, dtTicks * 0.12);
            float[] pk = be.clientPark;
            pk[0] += (ex - pk[0]) * k;
            pk[1] += (ey - pk[1]) * k;
            pk[2] += (ez - pk[2]) * k;
            ex = pk[0];
            ey = pk[1];
            ez = pk[2];
        }

        // ---- base, bed and top
        if (xl) {
            box(poseStack, vc, -15.5f, 0, -15.5f, 31.5f, 3.2f, 31.5f, DELTA_FRAME, light, overlay);
            octagon(poseStack, vc, cx, cz, 3.2f, 4.2f, 23.5f, 0x23262B, light, overlay);
        }
        octagon(poseStack, vc, cx, cz, bedTop - 1.0f, bedTop - 0.3f, bedR + 0.6f, BED_BASE, light, overlay);
        octagon(poseStack, vc, cx, cz, bedTop - 0.3f, bedTop - 0.02f, bedR, BED_SHEET, light, overlay);
        if (probe != null) {
            for (int i = 0; i < probe.done; i++) {
                float[] uv = probePoint(i);
                float px = cx + (uv[0] - 0.5f) * bedR * 1.3f, pz = cz + (uv[1] - 0.5f) * bedR * 1.3f;
                box(poseStack, vc, px - 0.3f, bedTop - 0.02f, pz - 0.3f, px + 0.3f, bedTop + 0.08f, pz + 0.3f, 0x3FCF6A,
                        LightTexture.FULL_BRIGHT, overlay);
            }
        }

        float[][] towers = new float[3][];
        for (int k = 0; k < 3; k++) {
            // the XL turns its frame so the back is a flat side between two towers (where its AMS sits)
            double a = Math.toRadians(k * 120.0 + (xl ? 60.0 : 0.0));
            towers[k] = new float[]{(float) Math.sin(a), -(float) Math.cos(a)}; // unit vector: back, front-right, front-left
        }
        float baseTop = xl ? 3.2f : 1.5f;
        for (int k = 0; k < 3; k++) {
            float tx = cx + towers[k][0] * towerR, tz = cz + towers[k][1] * towerR;
            // tower: a pair of rails with a belt between
            box(poseStack, vc, tx - tw, baseTop, tz - tw, tx + tw, topY + 1.2f, tz + tw, DELTA_TOWER, light, overlay);
            float rx = towers[k][1] * tw * 0.9f, rz = -towers[k][0] * tw * 0.9f; // along the tower's face
            box(poseStack, vc, tx + rx - 0.25f, baseTop, tz + rz - 0.25f, tx + rx + 0.25f, topY, tz + rz + 0.25f, DELTA_RAIL,
                    light, overlay);
            box(poseStack, vc, tx - rx - 0.25f, baseTop, tz - rz - 0.25f, tx - rx + 0.25f, topY, tz - rz + 0.25f, DELTA_RAIL,
                    light, overlay);
            // feet and top corner blocks
            box(poseStack, vc, tx - tw - 0.6f, baseTop - 0.4f, tz - tw - 0.6f, tx + tw + 0.6f, baseTop + 1.6f, tz + tw + 0.6f,
                    DELTA_FRAME, light, overlay);
            box(poseStack, vc, tx - tw - 0.6f, topY, tz - tw - 0.6f, tx + tw + 0.6f, topY + 2f, tz + tw + 0.6f, DELTA_FRAME,
                    light, overlay);
        }
        // top triangle and base triangle of extrusions
        for (int k = 0; k < 3; k++) {
            int n = (k + 1) % 3;
            float[] a = {cx + towers[k][0] * towerR, topY + 1f, cz + towers[k][1] * towerR};
            float[] b = {cx + towers[n][0] * towerR, topY + 1f, cz + towers[n][1] * towerR};
            rod(poseStack, vc, a, b, xl ? 1.0f : 0.55f, DELTA_FRAME, light, overlay);
            if (!xl) {
                float[] a2 = {a[0], baseTop + 0.6f, a[2]}, b2 = {b[0], baseTop + 0.6f, b[2]};
                rod(poseStack, vc, a2, b2, 0.55f, DELTA_FRAME, light, overlay);
            }
        }

        // ---- the part printed so far (rebuilt in steps on big statues, not every voxel)
        if (job != null && plan != null) {
            int[] palette = supportPalette(be);
            int step = Math.max(1, plan.length / 500);
            int shownCount = printing ? (count / step) * step : count;
            int key = ((shownCount * 31 + Arrays.hashCode(palette)) * 31 + Arrays.hashCode(be.clientMaterials())) * 31 + be.defects() + (be.supportsActive() ? 7919 : 0);
            if (!(be.clientRenderCache instanceof ModelMesh) || be.clientRenderModel != job || be.clientRenderCount != key) {
                be.clientRenderCache = ModelMesh.build(job.resolution(), be.printVoxels(), palette, be.clientMaterials(), plan,
                        shownCount, be.defects(), be.defectSeed());
                be.clientRenderModel = job;
                be.clientRenderCount = key;
            }
            poseStack.pushPose();
            poseStack.translate(mx0 / 16f, bedTop / 16f, mz0 / 16f);
            poseStack.scale(modelPx / 16f, modelPx / 16f, modelPx / 16f);
            ((ModelMesh) be.clientRenderCache).render(poseStack.last(), vc, light, overlay);
            poseStack.popPose();
        }
        PrintedModelData onBed = be.bedPart();
        if (onBed != null && !active && be.progress() == 0) {
            if (be.clientBedKey != onBed) {
                be.clientBedCache = ModelMesh.build(onBed);
                be.clientBedKey = onBed;
            }
            float bpx = onBed.scale() > 1 ? onBed.scale() * 16f : Math.min(16f, bedR * 1.9f);
            poseStack.pushPose();
            poseStack.translate((cx - bpx / 2f) / 16f, bedTop / 16f, (cz - bpx / 2f) / 16f);
            poseStack.scale(bpx / 16f, bpx / 16f, bpx / 16f);
            ((ModelMesh) be.clientBedCache).render(poseStack.last(), vc, light, overlay);
            poseStack.popPose();
        }
        if (be.messOnBed()) {
            Object key = "mess" + be.messSeed() + ":" + be.messColor();
            if (!key.equals(be.clientBedKey) || !(be.clientBedCache instanceof ModelMesh)) {
                be.clientBedCache = spaghetti(be.messSeed(), be.messColor());
                be.clientBedKey = key;
            }
            float mp = bedR * 1.6f;
            poseStack.pushPose();
            poseStack.translate((cx - mp / 2f) / 16f, bedTop / 16f, (cz - mp / 2f) / 16f);
            poseStack.scale(mp / 16f, mp / 16f, mp / 16f);
            ((ModelMesh) be.clientBedCache).render(poseStack.last(), vc, light, overlay);
            poseStack.popPose();
        }

        // ---- carriages and arms (inverse kinematics)
        int carColor = xl ? DELTA_XL_CARRIAGE : DELTA_CARRIAGE;
        float attachY = ey + 3.0f; // arms meet the effector just above the hot end
        float spread = xl ? 2.2f : 1.1f;
        for (int k = 0; k < 3; k++) {
            float ux = towers[k][0], uz = towers[k][1];
            float tx = cx + ux * towerR, tz = cz + uz * towerR;
            float cax = tx - ux * carIn, caz = tz - uz * carIn;      // carriage pivot, just in front of the tower
            float eax = ex + ux * effR, eaz = ez + uz * effR;        // effector pivot on that side
            float d = (float) Math.hypot(cax - eax, caz - eaz);
            d = Math.min(d, armL * 0.97f);
            float carY = attachY + (float) Math.sqrt(armL * armL - d * d);
            carY = Math.min(carY, topY - 1.6f);
            box(poseStack, vc, tx - tw - 0.5f - ux * 0.6f, carY - 1.2f, tz - tw - 0.5f - uz * 0.6f,
                    tx + tw + 0.5f - ux * 0.6f, carY + 1.4f, tz + tw + 0.5f - uz * 0.6f, carColor, light, overlay);
            // two parallel arms, side by side across the tower's face
            float px = uz * spread, pz = -ux * spread;
            for (int side = -1; side <= 1; side += 2) {
                float[] top = {cax + px * side, carY, caz + pz * side};
                float[] bottom = {eax + px * side, attachY, eaz + pz * side};
                rod(poseStack, vc, top, bottom, xl ? 0.32f : 0.2f, DELTA_ARM, light, overlay);
                box(poseStack, vc, top[0] - 0.3f, top[1] - 0.3f, top[2] - 0.3f, top[0] + 0.3f, top[1] + 0.3f, top[2] + 0.3f,
                        DELTA_BALL, light, overlay);
                box(poseStack, vc, bottom[0] - 0.3f, bottom[1] - 0.3f, bottom[2] - 0.3f, bottom[0] + 0.3f, bottom[1] + 0.3f,
                        bottom[2] + 0.3f, DELTA_BALL, light, overlay);
            }
        }
        if (xl) {
            // the monitor on the front: a screen with the job's progress, and three ports for drives and floppies
            // mounted on the front tower at eye level
            float mz = 31.2f, sx0 = 0.5f, sx1 = 15.5f, sy0 = 19f, sy1 = 30f;
            box(poseStack, vc, 6.8f, sy0 + 3f, 29.5f, 9.2f, sy1 - 3f, mz, DELTA_FRAME, light, overlay); // VESA bracket
            box(poseStack, vc, sx0, sy0, mz, sx1, sy1, mz + 1.0f, 0x1B1D22, light, overlay);                // bezel
            boolean on = hot || printing || mode != Mode.IDLE || job != null;
            int glass = on ? 0x0F3A4A : 0x0B0D10;
            box(poseStack, vc, sx0 + 0.8f, sy0 + 0.8f, mz + 1.0f, sx1 - 0.8f, sy1 - 0.8f, mz + 1.08f, glass,
                    on ? LightTexture.FULL_BRIGHT : light, overlay);
            if (on && plan != null && plan.length > 0) {
                float f = Math.min(1f, count / (float) plan.length);
                box(poseStack, vc, sx0 + 2f, sy0 + 2f, mz + 1.08f, sx0 + 2f + (sx1 - sx0 - 4f) * f, sy0 + 3f, mz + 1.14f,
                        DELTA_XL_CARRIAGE, LightTexture.FULL_BRIGHT, overlay);
            }
            if (on) {
                // a little turntable preview: the part's colour block in the middle of the screen
                int pc = be.clientPrintColor(Math.max(0, be.activeTool()));
                box(poseStack, vc, 6.2f, sy0 + 4.5f, mz + 1.08f, 9.8f, sy0 + 8.5f, mz + 1.14f, pc >= 0 ? pc : 0x6FD3E0,
                        LightTexture.FULL_BRIGHT, overlay);
            }
            // ports under the screen, with whatever's plugged in sticking out
            for (int p = 0; p < PrinterBlockEntity.MONITOR_PORTS; p++) {
                float px = 1.6f + p * 4.6f;
                box(poseStack, vc, px, sy0 - 2.6f, mz, px + 3.6f, sy0 - 0.4f, mz + 1.0f, 0x23262B, light, overlay);
                box(poseStack, vc, px + 0.6f, sy0 - 1.9f, mz + 1.0f, px + 3.0f, sy0 - 1.1f, mz + 1.04f, 0x05070A, light, overlay);
                int kind = be.monitorKind(p);
                if (kind == 1) { // flash drive
                    box(poseStack, vc, px + 0.9f, sy0 - 1.8f, mz + 1.0f, px + 2.7f, sy0 - 1.2f, mz + 3.2f, 0x3D8BFF, light, overlay);
                    box(poseStack, vc, px + 1.5f, sy0 - 1.65f, mz + 3.2f, px + 2.1f, sy0 - 1.35f, mz + 3.25f, 0x7FE3A0,
                            LightTexture.FULL_BRIGHT, overlay);
                } else if (kind == 2) { // floppy half in the drive
                    box(poseStack, vc, px + 0.2f, sy0 - 1.75f, mz + 1.0f, px + 3.4f, sy0 - 1.25f, mz + 2.6f, 0x2B2E34, light, overlay);
                    box(poseStack, vc, px + 0.8f, sy0 - 1.7f, mz + 1.8f, px + 2.8f, sy0 - 1.3f, mz + 2.62f, 0xC8CDD4, light, overlay);
                }
            }
        }
        // effector plate and hot end
        octagon(poseStack, vc, ex, ez, attachY - 0.5f, attachY + 0.4f, effR + 0.7f, DELTA_FRAME, light, overlay);
        int activeTool = Math.max(0, be.activeTool());
        int beadColor = printing ? be.clientPrintColor(activeTool) : -1;
        if (xl) {
            highFlowHead(poseStack, vc, ex, ey, ez, hot, beadColor, be.clientSpin, light, overlay);
        } else {
            head(poseStack, vc, ex, ey, ez, HEAD_COLOR, hot, beadColor, be.clientSpin, light, overlay);
        }

        // ---- filament: AMS tubes, or a spool on top of the frame
        java.util.List<Direction> amsSides = amsDirections(be, facing);
        float[] headIn = {ex, attachY + 0.5f, ez};
        // built-in AMS on top of the frame: four spools (C, M, Y, W) in an open enclosure, each feeding the mixer
        // Delta: on top of its 1x1 frame. XL: on the top rail along the flat back edge between the two back towers
        float amsZ = xl ? cz - towerR * 0.5f - 1.2f : cz;
        builtInAms(poseStack, vc, be, xl, cx, amsZ, topY, headIn, printing, light, overlay);
        for (Direction side : amsSides) {
            tube(poseStack, vc, deltaSideEntry(side, tier.frameRadius()), headIn, 6f, beadColor, light, overlay);
        }
        if (be.hasMixer()) {
            boolean blending = printing && be.mixTarget(activeTool) >= 0;
            float time = be.getLevel() == null ? 0 : (be.getLevel().getGameTime() % 24000L) + partialTick;
            mixer(poseStack, vc, be, ex, ey, ez, blending, active, time, light, overlay);
        }
        poseStack.popPose();
    }

    /**
     * The Delta's built-in AMS, sitting on the top of the frame: a tray and lid joined by corner posts
     * (open, so you can see the spools), a front strip of status LEDs in each spool's colour, and a PTFE
     * tube from each loaded spool down to the effector. Spools turn while they feed the mixer.
     */
    private static void builtInAms(PoseStack poseStack, VertexConsumer vc, PrinterBlockEntity be, boolean xl, float cx,
                                   float cz, float topY, float[] headIn, boolean printing, int light, int overlay) {
        float w = xl ? 16.5f : 7.8f, d = xl ? 5.6f : 5.2f;   // half width / half depth
        float r = xl ? 3.4f : 2.5f, step = xl ? 8.2f : 3.85f;
        float y0 = topY + 2f, y1 = y0 + r * 2 + 1.6f;
        // tray, lid, back and end panels (open at the front so the spools show), on two saddle brackets
        box(poseStack, vc, cx - w, y0, cz - d, cx + w, y0 + 0.8f, cz + d, 0x26292E, light, overlay);
        box(poseStack, vc, cx - w, y1, cz - d, cx + w, y1 + 0.7f, cz + d, 0x2F333A, light, overlay);
        box(poseStack, vc, cx - w + 1f, y1 + 0.7f, cz - d + 1f, cx + w - 1f, y1 + 0.8f, cz + d - 1f, 0x3D4A55, light, overlay);
        box(poseStack, vc, cx - w, y0, cz - d, cx + w, y1, cz - d + 0.5f, 0x1E2024, light, overlay);
        box(poseStack, vc, cx - w, y0, cz - d, cx - w + 0.5f, y1, cz + d, 0x1E2024, light, overlay);
        box(poseStack, vc, cx + w - 0.5f, y0, cz - d, cx + w, y1, cz + d, 0x1E2024, light, overlay);
        for (int sx = -1; sx <= 1; sx += 2) {
            box(poseStack, vc, cx + sx * (w - 0.4f) - 0.4f, y0, cz + d - 0.8f, cx + sx * (w - 0.4f) + 0.4f, y1, cz + d,
                    0x1E2024, light, overlay);
            float bx = cx + sx * w * 0.55f;
            box(poseStack, vc, bx - 1.2f, topY + 0.6f, cz - 1.6f, bx + 1.2f, y0, cz + 1.6f, DELTA_FRAME, light, overlay);
        }
        boolean blending = printing && be.clientBlending();
        double[] weights = blending ? be.clientMixWeights(be.activeTool()) : null;
        for (int i = 0; i < 4; i++) {
            float sx = cx + (i - 1.5f) * step;
            int col = be.clientOwnColors[i];
            // only the spools actually going into this blend (or the one printing as-is) turn
            boolean feeding = printing && (blending ? weights != null && i < weights.length && weights[i] > 0.01
                    : be.activeTool() == i);
            spool(poseStack, vc, sx, y0 + 0.8f + r + 0.2f, cz, r, col, be.clientOwnFill[i],
                    feeding ? be.clientSpin * 0.5f : 0, light, overlay);
            // status LED on the front of the tray
            box(poseStack, vc, sx - 0.6f, y0 + 0.2f, cz + d, sx + 0.6f, y0 + 0.6f, cz + d + 0.08f,
                    col >= 0 ? col : 0x3A3D44, col >= 0 ? LightTexture.FULL_BRIGHT : light, overlay);
            if (col >= 0) {
                // out of the tray's floor and down through the frame to the head
                tube(poseStack, vc, new float[]{sx, y0 - 0.2f, cz + d - 1.2f}, headIn, -4f, col, light, overlay);
            }
        }
    }

    /** Where an AMS beside a delta feeds in, on the edge of its footprint. */
    private static float[] deltaSideEntry(Direction local, int radius) {
        float e = 16f + radius * 16f + 0.2f, w = -radius * 16f - 0.2f;
        return switch (local) {
            case EAST -> new float[]{e, 13f, 8f};
            case WEST -> new float[]{w, 13f, 8f};
            case NORTH -> new float[]{8f, 13f, w};
            case SOUTH -> new float[]{8f, 13f, e};
            default -> new float[]{8f, 16.2f, 8f};
        };
    }

    /** A flat octagon (two squares, one turned 45 degrees) centred on (x, z), with apothem r. */
    private static void octagon(PoseStack poseStack, VertexConsumer vc, float x, float z, float y0, float y1, float r, int color,
                                int light, int overlay) {
        float a = r * 0.924f;
        box(poseStack, vc, x - a, y0, z - a, x + a, y1, z + a, color, light, overlay);
        poseStack.pushPose();
        poseStack.translate(x / 16f, 0, z / 16f);
        poseStack.mulPose(Axis.YP.rotationDegrees(45));
        box(poseStack, vc, -a, y0, -a, a, y1, a, color, light, overlay);
        poseStack.popPose();
    }

    /** A straight bar of square section from a to b (pixels). */
    private static void rod(PoseStack poseStack, VertexConsumer vc, float[] a, float[] b, float t, int color, int light,
                            int overlay) {
        float dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-3f) {
            return;
        }
        poseStack.pushPose();
        poseStack.translate(a[0] / 16f, a[1] / 16f, a[2] / 16f);
        poseStack.mulPose(new org.joml.Quaternionf().rotationTo(0, 1, 0, dx / len, dy / len, dz / len));
        box(poseStack, vc, -t, 0, -t, t, len, t, color, light, overlay);
        poseStack.popPose();
    }

    /**
     * Colour Mixer attachment beside the hot end: a dark chamber with a window onto a spinning
     * static-mixer rotor, four feed inlets on top in the loaded filament colours (they pump while
     * blending), and an LED ring that glows the colour being mixed.
     */
    private static void mixer(PoseStack poseStack, VertexConsumer vc, PrinterBlockEntity be, float x, float y, float z,
                              boolean blending, boolean active, float time, int light, int overlay) {
        int mixColor = blending ? be.clientPrintColor(Math.max(0, be.activeTool())) : -1;
        float x0 = x + 1.15f, x1 = x + 2.45f;
        // mounting bracket to the hot end
        box(poseStack, vc, x + 1.05f, y + 1.6f, z - 0.3f, x0, y + 2.2f, z + 0.3f, 0x6A6F78, light, overlay);
        // chamber body
        box(poseStack, vc, x0, y + 0.75f, z - 0.75f, x1, y + 3.0f, z + 0.75f, 0x2B2F36, light, overlay);
        // window on the front with the blend glowing behind it
        int glass = mixColor >= 0 ? mixColor : 0x1A3A44;
        int glassLight = mixColor >= 0 ? LightTexture.FULL_BRIGHT : light;
        box(poseStack, vc, x0 + 0.2f, y + 1.0f, z + 0.75f, x1 - 0.2f, y + 2.75f, z + 0.8f, glass, glassLight, overlay);
        // spinning rotor blades in the window
        float spin = blending ? time * 38f : active ? time * 6f : 0f;
        int blade = mixColor >= 0 ? lighten(mixColor) : 0x5A6470;
        poseStack.pushPose();
        poseStack.translate((x0 + x1) / 2f / 16f, (y + 1.87f) / 16f, (z + 0.83f) / 16f);
        for (int k = 0; k < 3; k++) {
            poseStack.pushPose();
            poseStack.translate(0, (k - 1) * 0.5f / 16f, 0);
            poseStack.mulPose(Axis.ZP.rotationDegrees(spin + k * 60f));
            ModelMesh.box(poseStack.last(), vc, -0.42f / 16f, -0.07f / 16f, 0, 0.42f / 16f, 0.07f / 16f, 0.05f / 16f, blade,
                    glassLight, overlay);
            poseStack.popPose();
        }
        poseStack.popPose();
        // four feed inlets on top, in the loaded colours; they pump in turn while blending
        for (int k = 0; k < 4; k++) {
            int c = be.clientSpoolColor(k);
            float ix = x0 + 0.15f + k * 0.28f;
            float pump = blending && c >= 0 ? (float) (Math.sin(time * 0.6f + k * 1.6f) * 0.5 + 0.5) * 0.35f : 0f;
            box(poseStack, vc, ix, y + 3.0f, z - 0.15f, ix + 0.2f, y + 3.45f + pump, z + 0.15f,
                    c >= 0 ? c : 0x3A3D44, light, overlay);
            box(poseStack, vc, ix - 0.03f, y + 3.45f + pump, z - 0.18f, ix + 0.23f, y + 3.55f + pump, z + 0.18f,
                    0x9AA0A8, light, overlay);
        }
        // LED ring: cycles through the rainbow while idle-active, shows the blend while mixing
        int led;
        if (mixColor >= 0) {
            led = mixColor;
        } else if (active) {
            led = net.minecraft.util.Mth.hsvToRgb((time * 0.01f) % 1f, 0.7f, 1f) & 0xFFFFFF;
        } else {
            led = 0x4A2F5E;
        }
        box(poseStack, vc, x0 - 0.02f, y + 0.6f, z - 0.77f, x1 + 0.02f, y + 0.75f, z + 0.77f, led,
                active ? LightTexture.FULL_BRIGHT : light, overlay);
    }

    private static int lighten(int rgb) {
        int r = ((rgb >> 16) & 0xFF), g = ((rgb >> 8) & 0xFF), b = (rgb & 0xFF);
        r = r + (255 - r) / 2;
        g = g + (255 - g) / 2;
        b = b + (255 - b) / 2;
        return (r << 16) | (g << 8) | b;
    }

    /** A seeded tangle of plastic strands: what's left on the bed when a print turns to spaghetti. */
    private static ModelMesh spaghetti(int seed, int color) {
        java.util.Random rnd = new java.util.Random(seed);
        return ModelMesh.strands(b -> {
            // loose loops lying on the bed
            for (int i = 0; i < 46; i++) {
                float x0 = 0.1f + rnd.nextFloat() * 0.8f, z0 = 0.1f + rnd.nextFloat() * 0.8f;
                float x1 = Math.max(0.02f, Math.min(0.98f, x0 + (rnd.nextFloat() - 0.5f) * 0.5f));
                float z1 = Math.max(0.02f, Math.min(0.98f, z0 + (rnd.nextFloat() - 0.5f) * 0.5f));
                float y0 = rnd.nextFloat() * 0.12f, y1 = rnd.nextFloat() * 0.12f;
                int c = shade(color, 0.8f + rnd.nextFloat() * 0.35f);
                b.strand(x0, y0, z0, x1, y1, z1, 0.008f, -0.04f - rnd.nextFloat() * 0.1f, c, 1);
            }
            // a bird's nest piled up in the middle where the nozzle kept going
            for (int i = 0; i < 26; i++) {
                double a0 = rnd.nextDouble() * Math.PI * 2, a1 = a0 + 1.5 + rnd.nextDouble() * 2;
                float rad = 0.08f + rnd.nextFloat() * 0.16f;
                float y = 0.05f + rnd.nextFloat() * 0.3f;
                b.strand(0.5f + (float) Math.cos(a0) * rad, y, 0.5f + (float) Math.sin(a0) * rad,
                        0.5f + (float) Math.cos(a1) * rad, y + (rnd.nextFloat() - 0.5f) * 0.12f, 0.5f + (float) Math.sin(a1) * rad,
                        0.008f, -0.05f, shade(color, 0.75f + rnd.nextFloat() * 0.4f), 1);
            }
        });
    }

    private static int shade(int rgb, float f) {
        int r = Math.min(255, (int) (((rgb >> 16) & 0xFF) * f)), g = Math.min(255, (int) (((rgb >> 8) & 0xFF) * f)),
                b = Math.min(255, (int) ((rgb & 0xFF) * f));
        return (r << 16) | (g << 8) | b;
    }

    // ================================================================== helpers

    /**
     * Colours for the part on the bed: tools 0-7 as printed, and 8-15 the same colours washed out for
     * support material (support voxels are tool + 8).
     */
    private static int[] supportPalette(PrinterBlockEntity be) {
        int[] palette = new int[GcodeParser.MAX_TOOLS * 2];
        for (int i = 0; i < GcodeParser.MAX_TOOLS; i++) {
            int c = be.paletteColor(i);
            palette[i] = c;
            int base = c == com.evoled.printcraft.common.component.PrintedModelData.NO_COLOR ? 0xC8C8C8 : c;
            int r = (base >> 16) & 255, g = (base >> 8) & 255, b = base & 255;
            palette[i + GcodeParser.MAX_TOOLS] = ((r + 2 * 235) / 3 << 16) | ((g + 2 * 232) / 3 << 8) | (b + 2 * 220) / 3;
        }
        return palette;
    }

    private static float[] voxelCentre(int idx, int res) {
        return new float[]{(idx % res + 0.5f) / res, (idx / (res * res) + 1f) / res, ((idx / res) % res + 0.5f) / res};
    }

    /** Where each AMS the printer uses sits, in the printer's own (rotated) frame. */
    private static java.util.List<Direction> amsDirections(PrinterBlockEntity be, Direction facing) {
        java.util.List<Direction> out = new java.util.ArrayList<>(2);
        if (be.getLevel() == null) {
            return out;
        }
        int steps = switch (facing) {
            case WEST -> 1;
            case NORTH -> 2;
            case EAST -> 3;
            default -> 0;
        };
        for (AmsBlockEntity ams : be.amsUnits()) {
            int ddx = ams.getBlockPos().getX() - be.getBlockPos().getX(), ddy = ams.getBlockPos().getY() - be.getBlockPos().getY(),
                    ddz = ams.getBlockPos().getZ() - be.getBlockPos().getZ();
            Direction d = Direction.fromDelta(ddx, ddy, ddz);
            if (d == null) {
                // beside a Delta XL's frame: whichever side it's mostly on
                d = Math.abs(ddx) >= Math.abs(ddz) ? (ddx > 0 ? Direction.EAST : Direction.WEST)
                        : (ddz > 0 ? Direction.SOUTH : Direction.NORTH);
            }
            if (d == null) {
                continue;
            }
            Direction local = d;
            if (d.getAxis().isHorizontal()) {
                for (int i = 0; i < steps; i++) {
                    local = local.getCounterClockWise();
                }
            }
            out.add(local);
        }
        return out;
    }

    /** Entry point on the printer's side facing the AMS. */
    private static float[] sideEntry(Direction local) {
        return switch (local) {
            case EAST -> new float[]{16.2f, 13f, 8f};
            case WEST -> new float[]{-0.2f, 13f, 8f};
            case NORTH -> new float[]{8f, 13f, -0.2f};
            case SOUTH -> new float[]{8f, 13f, 16.2f};
            default -> new float[]{8f, 16.2f, 8f};
        };
    }

    private static int darken(int rgb) {
        int r = ((rgb >> 16) & 0xFF) * 3 / 5, g = ((rgb >> 8) & 0xFF) * 3 / 5, b = (rgb & 0xFF) * 3 / 5;
        return (r << 16) | (g << 8) | b;
    }

    /** A tool head with its nozzle tip at (x, y, z), a spinning part-cooling fan and an optional plastic bead. */
    private static void head(PoseStack poseStack, VertexConsumer vc, float x, float y, float z, int color, boolean hot,
                             int beadColor, float fanAngle, int light, int overlay) {
        // hot-end body + heatsink fins
        box(poseStack, vc, x - 1.1f, y + 0.6f, z - 1.1f, x + 1.1f, y + 2.4f, z + 1.1f, color, light, overlay);
        for (int i = 0; i < 3; i++) {
            float fy = y + 1.0f + i * 0.5f;
            box(poseStack, vc, x - 1.25f, fy, z - 0.9f, x - 1.1f, fy + 0.2f, z + 0.9f, 0x9AA0A8, light, overlay);
        }
        // fan housing + spinning blades on the front
        box(poseStack, vc, x - 0.9f, y + 0.8f, z + 1.1f, x + 0.9f, y + 2.2f, z + 1.25f, 0x101114, light, overlay);
        poseStack.pushPose();
        poseStack.translate(x / 16f, (y + 1.5f) / 16f, (z + 1.3f) / 16f);
        poseStack.mulPose(Axis.ZP.rotationDegrees(fanAngle * 9));
        ModelMesh.box(poseStack.last(), vc, -0.7f / 16f, -0.12f / 16f, 0, 0.7f / 16f, 0.12f / 16f, 0.08f / 16f, 0x5A5F68,
                light, overlay);
        ModelMesh.box(poseStack.last(), vc, -0.12f / 16f, -0.7f / 16f, 0, 0.12f / 16f, 0.7f / 16f, 0.08f / 16f, 0x5A5F68,
                light, overlay);
        poseStack.popPose();
        // heater block + brass nozzle
        box(poseStack, vc, x - 0.6f, y + 0.4f, z - 0.6f, x + 0.6f, y + 0.8f, z + 0.6f, 0xB9BDC4, light, overlay);
        box(poseStack, vc, x - 0.3f, y, z - 0.3f, x + 0.3f, y + 0.45f, z + 0.3f, hot ? NOZZLE_HOT : NOZZLE_COLD,
                hot ? LightTexture.FULL_BRIGHT : light, overlay);
        if (beadColor >= 0) {
            box(poseStack, vc, x - 0.18f, y - 0.25f, z - 0.18f, x + 0.18f, y, z + 0.18f, beadColor, light, overlay);
        }
    }

    /**
     * The Delta XL's High-Flow hot end: finned sink with a front fan, a tall volcano heater block in a
     * red silicone sock, a long brass nozzle, and an orange printed fan duct round it. Pixel units;
     * (x, y, z) is the nozzle tip.
     */
    private static void highFlowHead(PoseStack poseStack, VertexConsumer vc, float x, float y, float z, boolean hot,
                                     int beadColor, float fanAngle, int light, int overlay) {
        int lit = hot ? LightTexture.FULL_BRIGHT : light;
        // heat sink core and fins
        box(poseStack, vc, x - 0.8f, y + 2.3f, z - 0.8f, x + 0.8f, y + 4.4f, z + 0.8f, HEAD_COLOR, light, overlay);
        for (int i = 0; i < 5; i++) {
            float fy = y + 2.45f + i * 0.4f;
            box(poseStack, vc, x - 1.25f, fy, z - 1.25f, x + 1.25f, fy + 0.18f, z + 1.25f, 0x9AA0A8, light, overlay);
        }
        // fan on the front
        box(poseStack, vc, x - 1.0f, y + 2.4f, z + 1.25f, x + 1.0f, y + 4.3f, z + 1.45f, 0x101114, light, overlay);
        poseStack.pushPose();
        poseStack.translate(x / 16f, (y + 3.35f) / 16f, (z + 1.5f) / 16f);
        poseStack.mulPose(Axis.ZP.rotationDegrees(fanAngle * 9));
        ModelMesh.box(poseStack.last(), vc, -0.85f / 16f, -0.14f / 16f, 0, 0.85f / 16f, 0.14f / 16f, 0.08f / 16f, 0x5A5F68,
                light, overlay);
        ModelMesh.box(poseStack.last(), vc, -0.14f / 16f, -0.85f / 16f, 0, 0.14f / 16f, 0.85f / 16f, 0.08f / 16f, 0x5A5F68,
                light, overlay);
        poseStack.popPose();
        // heat break
        box(poseStack, vc, x - 0.18f, y + 1.9f, z - 0.18f, x + 0.18f, y + 2.35f, z + 0.18f, 0xB9BDC4, light, overlay);
        // volcano block in its sock
        box(poseStack, vc, x - 0.75f, y + 0.7f, z - 0.55f, x + 0.75f, y + 1.95f, z + 0.55f, hot ? 0xE0553A : 0xC8402E, lit,
                overlay);
        box(poseStack, vc, x - 0.8f, y + 0.9f, z - 0.6f, x + 0.8f, y + 1.1f, z + 0.6f, 0xB9BDC4, light, overlay);
        // long brass nozzle: hex, then the tip
        box(poseStack, vc, x - 0.38f, y + 0.4f, z - 0.38f, x + 0.38f, y + 0.72f, z + 0.38f, 0x8E6C2C, light, overlay);
        box(poseStack, vc, x - 0.22f, y, z - 0.22f, x + 0.22f, y + 0.42f, z + 0.22f, hot ? NOZZLE_HOT : NOZZLE_COLD, lit, overlay);
        // printed fan duct: cheeks down both sides and a ring round the nozzle
        for (int side = -1; side <= 1; side += 2) {
            float cx = x + side * 1.3f;
            box(poseStack, vc, cx - 0.15f, y + 0.35f, z - 0.6f, cx + 0.15f, y + 2.6f, z + 0.6f, 0xE8892B, light, overlay);
        }
        box(poseStack, vc, x - 1.45f, y + 0.3f, z - 1.0f, x + 1.45f, y + 0.55f, z - 0.8f, 0xB3631A, light, overlay);
        box(poseStack, vc, x - 1.45f, y + 0.3f, z + 0.8f, x + 1.45f, y + 0.55f, z + 1.0f, 0xB3631A, light, overlay);
        if (beadColor >= 0) {
            box(poseStack, vc, x - 0.24f, y - 0.35f, z - 0.24f, x + 0.24f, y, z + 0.24f, beadColor, light, overlay);
        }
    }

    /** A spool turning around the X axis. */
    private static void spool(PoseStack poseStack, VertexConsumer vc, float cx, float cy, float cz, float r, int color,
                              float angle, int light, int overlay) {
        spool(poseStack, vc, cx, cy, cz, r, color, 1f, angle, light, overlay);
    }

    /** A spool turning around the X axis; the wound filament shrinks towards the hub as it empties. */
    private static void spool(PoseStack poseStack, VertexConsumer vc, float cx, float cy, float cz, float r, int color,
                              float fill, float angle, int light, int overlay) {
        poseStack.pushPose();
        poseStack.translate(cx / 16f, cy / 16f, cz / 16f);
        poseStack.mulPose(Axis.XP.rotationDegrees(angle));
        float w = 1.6f;
        int fil = color < 0 ? 0x3A3D44 : color;
        for (int k = 0; k < 2; k++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.XP.rotationDegrees(k * 45f));
            // flanges (two rotated squares make an octagon)
            sbox(poseStack, vc, -w - 0.3f, -r, -r, -w, r, r, SPOOL_FLANGE, light, overlay);
            sbox(poseStack, vc, w, -r, -r, w + 0.3f, r, r, SPOOL_FLANGE, light, overlay);
            if (color >= 0 && fill > 0) {
                float hub = r * 0.3f;
                float fr = hub + (r * 0.82f - hub) * Math.max(0.05f, Math.min(1f, fill));
                sbox(poseStack, vc, -w, -fr, -fr, w, fr, fr, fil, light, overlay);
            }
            poseStack.popPose();
        }
        // hub
        sbox(poseStack, vc, -w - 0.5f, -0.35f, -0.35f, w + 0.5f, 0.35f, 0.35f, 0x8C8F95, light, overlay);
        poseStack.popPose();
    }

    /** A PTFE tube drawn as a smooth curve from a to b (pixels), sagging upwards by lift. */
    private static void tube(PoseStack poseStack, VertexConsumer vc, float[] a, float[] b, float lift, int light, int overlay) {
        tube(poseStack, vc, a, b, lift, -1, light, overlay);
    }

    /**
     * A PTFE feed tube: one continuous, round, translucent-looking white tube following a cubic curve
     * from a to b (pixels), arching by {@code lift}. With a filament colour it's tinted by the strand inside.
     */
    private static void tube(PoseStack poseStack, VertexConsumer vc, float[] a, float[] b, float lift, int filament,
                             int light, int overlay) {
        float[] c1 = {a[0], a[1] + lift, a[2]};
        float[] c2 = {b[0], b[1] + lift * 1.3f, b[2]};
        float len = (float) Math.sqrt((b[0] - a[0]) * (b[0] - a[0]) + (b[1] - a[1]) * (b[1] - a[1]) + (b[2] - a[2]) * (b[2] - a[2]))
                + Math.abs(lift) * 2;
        int n = Math.max(12, Math.min(64, (int) (len / 0.7f)));
        float[][] pts = new float[n + 1][];
        for (int i = 0; i <= n; i++) {
            float t = i / (float) n, u = 1 - t;
            pts[i] = new float[]{
                    (u * u * u * a[0] + 3 * u * u * t * c1[0] + 3 * u * t * t * c2[0] + t * t * t * b[0]) / 16f,
                    (u * u * u * a[1] + 3 * u * u * t * c1[1] + 3 * u * t * t * c2[1] + t * t * t * b[1]) / 16f,
                    (u * u * u * a[2] + 3 * u * u * t * c1[2] + 3 * u * t * t * c2[2] + t * t * t * b[2]) / 16f};
        }
        int color = TUBE;
        if (filament >= 0) {
            // milky PTFE with the filament showing through
            int fr = (filament >> 16) & 0xFF, fg = (filament >> 8) & 0xFF, fb = filament & 0xFF;
            int tr = (TUBE >> 16) & 0xFF, tg = (TUBE >> 8) & 0xFF, tb = TUBE & 0xFF;
            color = ((tr * 3 + fr * 2) / 5) << 16 | ((tg * 3 + fg * 2) / 5) << 8 | ((tb * 3 + fb * 2) / 5);
        }
        ModelMesh.tube(poseStack.last(), vc, pts, 0.3f / 16f, color, 8, light, overlay);
        // ferrules where the tube is pushed into its fittings
        box(poseStack, vc, a[0] - 0.45f, a[1] - 0.45f, a[2] - 0.45f, a[0] + 0.45f, a[1] + 0.45f, a[2] + 0.45f, 0x5A5F68, light, overlay);
        box(poseStack, vc, b[0] - 0.45f, b[1] - 0.45f, b[2] - 0.45f, b[0] + 0.45f, b[1] + 0.45f, b[2] + 0.45f, 0x5A5F68, light, overlay);
    }

    private record Probe(float u, float v, float dip, int done) {
    }

    private static final int PROBE_GRID = 4;

    private static float[] probePoint(int i) {
        int gz = i / PROBE_GRID;
        int gx = i % PROBE_GRID;
        if ((gz & 1) == 1) {
            gx = PROBE_GRID - 1 - gx;
        }
        float step = 0.76f / (PROBE_GRID - 1);
        return new float[]{0.12f + gx * step, 0.12f + gz * step};
    }

    private static Probe probe(PrinterBlockEntity be, float partialTick) {
        float elapsed = (be.getLevel().getGameTime() - be.levelStartTick()) + partialTick;
        int points = PROBE_GRID * PROBE_GRID;
        float per = PrinterBlockEntity.AUTO_LEVEL_TICKS / (float) points;
        int i = Math.max(0, Math.min(points - 1, (int) (elapsed / per)));
        float phase = Math.max(0, Math.min(1, (elapsed - i * per) / per));
        float[] cur = probePoint(i);
        float[] prev = i == 0 ? new float[]{0.05f, 0.05f} : probePoint(i - 1);
        float u, v, dip;
        if (phase < 0.4f) {
            float t = phase / 0.4f;
            t = t * t * (3 - 2 * t);
            u = prev[0] + (cur[0] - prev[0]) * t;
            v = prev[1] + (cur[1] - prev[1]) * t;
            dip = 0;
        } else {
            u = cur[0];
            v = cur[1];
            dip = (float) Math.sin(Math.PI * (phase - 0.4f) / 0.6f);
        }
        int done = i + (phase > 0.7f ? 1 : 0);
        return new Probe(u, v, dip, done);
    }

    private static void box(PoseStack poseStack, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1,
                            float z1, int color, int light, int overlay) {
        ModelMesh.box(poseStack.last(), vc, x0 / 16f, y0 / 16f, z0 / 16f, x1 / 16f, y1 / 16f, z1 / 16f, color, light, overlay);
    }

    /** Box in pixels relative to the current pose origin. */
    private static void sbox(PoseStack poseStack, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1,
                             float z1, int color, int light, int overlay) {
        box(poseStack, vc, x0, y0, z0, x1, y1, z1, color, light, overlay);
    }

    @Override
    public boolean shouldRenderOffScreen(PrinterBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 128;
    }
}
