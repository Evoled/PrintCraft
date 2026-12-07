package com.evoled.printcraft.client;

import com.evoled.printcraft.common.block.MachineBlock;
import com.evoled.printcraft.common.block.ScannerBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** Draws the spinning turntable ring and, while scanning, a laser plane sweeping up and down. */
public class ScannerRenderer implements BlockEntityRenderer<ScannerBlockEntity> {
    public ScannerRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(ScannerBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light,
                       int overlay) {
        if (be.getLevel() == null) {
            return;
        }
        long now = be.getLevel().getGameTime();
        boolean scanning = be.scanTicks() > 0;
        float t = (now - be.scanStart()) + partialTick;
        VertexConsumer vc = buffers.getBuffer(ModelMesh.renderType());
        // match the block model's rotation so the beam comes from the scan head at the back
        float yRot = switch (be.getBlockState().getValue(MachineBlock.FACING)) {
            case EAST -> 90;
            case SOUTH -> 180;
            case WEST -> 270;
            default -> 0;
        };
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-yRot));
        pose.translate(-0.5, 0, -0.5);

        // turntable: four marker studs that spin while scanning
        pose.pushPose();
        pose.translate(0.5, 6.05 / 16.0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(scanning ? t * 9f : 0));
        for (int i = 0; i < 4; i++) {
            pose.mulPose(Axis.YP.rotationDegrees(90));
            ModelMesh.box(pose.last(), vc, 0.30f, 0, -0.025f, 0.38f, 0.02f, 0.025f,
                    scanning ? 0x33E8FF : 0x2A6D7A, scanning ? LightTexture.FULL_BRIGHT : light, OverlayTexture.NO_OVERLAY);
        }
        pose.popPose();

        if (!scanning) {
            pose.popPose();
            return;
        }
        // laser plane bouncing between the platform and ~2.2 blocks up (covers mobs)
        float phase = (t % 40f) / 40f;
        float h = phase < 0.5f ? phase * 2 : 2 - phase * 2;
        float y = 6.2f / 16f + h * 1.9f;
        ModelMesh.box(pose.last(), vc, 0.04f, y, 0.04f, 0.96f, y + 0.012f, 0.96f, 0x33E8FF,
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        // emitter beam from the scan head (back pillar) to the plane
        if (y < 0.74f) {
            ModelMesh.box(pose.last(), vc, 0.485f, y, 0.70f, 0.515f, 0.75f, 0.73f, 0x88F4FF,
                    LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        }
        // the lens glows while scanning
        ModelMesh.box(pose.last(), vc, 0.44f, 0.745f, 0.665f, 0.56f, 0.752f, 0.765f, 0xBDF8FF,
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }
}
