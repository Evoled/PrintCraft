package com.evoled.printcraft.client;

import com.evoled.printcraft.common.block.AreaScannerBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import org.joml.Matrix4f;

/**
 * Area Scanner: a lidar head that spins on top of the tower (fast while scanning), and a laser beam
 * from it to each linked Scan Marker.
 */
public class AreaScannerRenderer implements BlockEntityRenderer<AreaScannerBlockEntity> {
    public AreaScannerRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(AreaScannerBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light,
                       int overlay) {
        if (be.getLevel() == null) {
            return;
        }
        VertexConsumer vc = buffers.getBuffer(ModelMesh.renderType());
        float t = be.getLevel().getGameTime() + partialTick;
        boolean scanning = be.scanTicks() > 0;
        int fb = LightTexture.FULL_BRIGHT, ov = OverlayTexture.NO_OVERLAY;

        // lidar head: a drum with a glowing window, spinning
        pose.pushPose();
        pose.translate(0.5, 1.0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(t * (scanning ? 30f : 4f)));
        ModelMesh.box(pose.last(), vc, -0.17f, 0f, -0.17f, 0.17f, 0.22f, 0.17f, 0x2B2E33, light, ov);
        ModelMesh.box(pose.last(), vc, 0.17f, 0.05f, -0.06f, 0.18f, 0.17f, 0.06f, scanning ? 0xFF4040 : 0x7A2020,
                scanning ? fb : light, ov);
        ModelMesh.box(pose.last(), vc, -0.12f, 0.22f, -0.12f, 0.12f, 0.26f, 0.12f, 0x8C8F95, light, ov);
        pose.popPose();

        // beams to the linked markers
        BlockPos origin = be.getBlockPos();
        float pulse = (float) (Math.sin(t * 0.2) * 0.5 + 0.5);
        int beam = scanning ? 0xFF5050 : (0x802020 + ((int) (pulse * 0x40) << 16));
        for (BlockPos m : be.markers()) {
            float tx = m.getX() - origin.getX() + 0.5f, ty = m.getY() - origin.getY() + 0.56f, tz = m.getZ() - origin.getZ() + 0.5f;
            beam(pose, vc, 0.5f, 1.11f, 0.5f, tx, ty, tz, 0.025f, beam, fb, ov);
        }
    }

    /** A thin glowing line between two points (two crossed ribbons). */
    private static void beam(PoseStack pose, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1, float z1,
                             float w, int color, int light, int overlay) {
        Matrix4f m = pose.last().pose();
        int r = (color >> 16) & 0xFF, g = (color >> 8) & 0xFF, b = color & 0xFF;
        float dx = x1 - x0, dz = z1 - z0;
        float len = (float) Math.sqrt(dx * dx + dz * dz);
        float sx = len < 1e-4f ? w : -dz / len * w, sz = len < 1e-4f ? 0 : dx / len * w;
        float[][] quads = {
                {x0 - sx, y0, z0 - sz, x0 + sx, y0, z0 + sz, x1 + sx, y1, z1 + sz, x1 - sx, y1, z1 - sz},
                {x0, y0 - w, z0, x0, y0 + w, z0, x1, y1 + w, z1, x1, y1 - w, z1}};
        for (float[] q : quads) {
            for (int c = 0; c < 4; c++) {
                vc.addVertex(m, q[c * 3], q[c * 3 + 1], q[c * 3 + 2]).setColor(r, g, b, 255)
                        .setUv(0.02f, 0.5f).setOverlay(overlay).setLight(light).setNormal(pose.last(), 0, 1, 0);
            }
        }
    }

    @Override
    public boolean shouldRenderOffScreen(AreaScannerBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 96;
    }
}
