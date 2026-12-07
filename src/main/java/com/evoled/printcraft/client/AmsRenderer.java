package com.evoled.printcraft.client;

import com.evoled.printcraft.common.PrinterState.Mode;
import com.evoled.printcraft.common.block.AmsBlockEntity;
import com.evoled.printcraft.common.block.PrinterBlockEntity;
import com.evoled.printcraft.common.item.FilamentSpoolItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;

/**
 * Shows the four spools inside the AMS through its glass lid. The spool feeding the connected
 * printer turns; a status light shows green (connected to an Industrial printer), red (next to a
 * printer that can't use an AMS) or off (no printer).
 */
public class AmsRenderer implements BlockEntityRenderer<AmsBlockEntity> {
    private static final float[] CENTRES = {2.7f, 6.2f, 9.8f, 13.3f};

    public AmsRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(AmsBlockEntity ams, float partialTick, PoseStack poseStack, MultiBufferSource buffers,
                       int light, int overlay) {
        VertexConsumer vc = buffers.getBuffer(ModelMesh.renderType());
        PrinterBlockEntity printer = null;
        int unitIndex = -1;
        boolean incompatible = false;
        if (ams.getLevel() != null) {
            for (Direction d : Direction.values()) {
                if (com.evoled.printcraft.common.block.PrinterFrameBlock.printerAt(ams.getLevel(), ams.getBlockPos().relative(d))
                        instanceof PrinterBlockEntity p) {
                    int idx = p.amsIndex(ams);
                    if (idx >= 0) {
                        printer = p;
                        unitIndex = idx;
                        break;
                    }
                    incompatible = true; // Basic printer, or this printer already has its maximum AMS units
                }
            }
        }
        // how fast each slot is feeding (0 = still): one spool normally, every spool in a Colour Mixer blend
        float[] feed = new float[AmsBlockEntity.SIZE];
        if (printer != null && (printer.mode() == Mode.PRINTING || printer.mode() == Mode.SWAPPING)) {
            if (printer.clientBlending()) {
                double[] w = printer.clientMixWeights(printer.activeTool());
                for (int t = 0; t < w.length; t++) {
                    if (w[t] > 0 && t / 4 == unitIndex) {
                        feed[t % 4] = (float) Math.max(0.25, w[t]);
                    }
                }
            } else {
                int src = printer.clientActiveSource;
                if (src >= 100 && src < 1000 && (src - 100) / 4 == unitIndex) {
                    feed[(src - 100) % 4] = 1f;
                }
            }
        }
        float angle = (Util.getMillis() % 3600) / 10f;

        for (int i = 0; i < AmsBlockEntity.SIZE; i++) {
            ItemStack s = ams.getItem(i);
            int color = FilamentSpoolItem.isUsable(s) ? FilamentSpoolItem.color(s) : -1;
            boolean present = s.getItem() instanceof FilamentSpoolItem || !s.isEmpty();
            if (!present) {
                continue;
            }
            float left = FilamentSpoolItem.isUsable(s) ? FilamentSpoolItem.gramsLeft(s) / (float) FilamentSpoolItem.SPOOL_GRAMS : 0;
            poseStack.pushPose();
            poseStack.translate(CENTRES[i] / 16f, 6.0f / 16f, 8f / 16f);
            if (feed[i] > 0) {
                poseStack.mulPose(Axis.XP.rotationDegrees((angle * feed[i] * 1.6f) % 360f));
            }
            float r = 3.3f, w = 1.25f; // octagon circumradius r*sqrt2 stays under the lid
            for (int k = 0; k < 2; k++) {
                poseStack.pushPose();
                poseStack.mulPose(Axis.XP.rotationDegrees(k * 45f));
                box(poseStack, vc, -w - 0.25f, -r, -r, -w, r, r, 0x2B2E34, light, overlay);
                box(poseStack, vc, w, -r, -r, w + 0.25f, r, r, 0x2B2E34, light, overlay);
                if (color >= 0) {
                    float fr = 1.0f + (r * 0.85f - 1.0f) * left;
                    box(poseStack, vc, -w, -fr, -fr, w, fr, fr, color, light, overlay);
                }
                poseStack.popPose();
            }
            box(poseStack, vc, -w - 0.4f, -0.5f, -0.5f, w + 0.4f, 0.5f, 0.5f, 0x9A9EA6, light, overlay);
            poseStack.popPose();

            // slot LED on the front: lit when this slot is feeding
            int led = feed[i] > 0 ? 0x3FCF6A : color >= 0 ? 0x2A6E40 : 0x40444C;
            box(poseStack, vc, CENTRES[i] - 0.6f, 1.0f, 16.0f, CENTRES[i] + 0.6f, 1.6f, 16.15f, led,
                    feed[i] > 0 ? LightTexture.FULL_BRIGHT : light, overlay);
        }

        // connection status light
        int status = printer != null ? 0x3FCF6A : incompatible ? 0xFF4A3F : 0x30333A;
        box(poseStack, vc, 13.8f, 9.0f, 16.0f, 15.0f, 10.0f, 16.2f, status,
                printer != null || incompatible ? LightTexture.FULL_BRIGHT : light, overlay);
    }

    private static void box(PoseStack poseStack, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1,
                            float z1, int color, int light, int overlay) {
        ModelMesh.box(poseStack.last(), vc, x0 / 16f, y0 / 16f, z0 / 16f, x1 / 16f, y1 / 16f, z1 / 16f, color, light, overlay);
    }
}
