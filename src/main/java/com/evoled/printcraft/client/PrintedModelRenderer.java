package com.evoled.printcraft.client;

import com.evoled.printcraft.common.block.PrintedModelBlockEntity;
import com.evoled.printcraft.common.component.PrintedModelData;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;

/** Draws a placed printed model block. */
public class PrintedModelRenderer implements BlockEntityRenderer<PrintedModelBlockEntity> {
    public PrintedModelRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(PrintedModelBlockEntity be, float partialTick, PoseStack poseStack, MultiBufferSource buffers,
                       int light, int overlay) {
        PrintedModelData model = be.model();
        if (model == null) {
            return;
        }
        if (!(be.clientRenderCache instanceof ModelMesh) || be.clientRenderModel != model) {
            be.clientRenderCache = ModelMesh.build(model);
            be.clientRenderModel = model;
        }
        // turned to face whoever placed it (16 steps, like a sign)
        int rot = be.getBlockState().hasProperty(com.evoled.printcraft.common.block.PrintedModelBlock.ROTATION)
                ? be.getBlockState().getValue(com.evoled.printcraft.common.block.PrintedModelBlock.ROTATION) : 0;
        poseStack.pushPose();
        if (rot != 0) {
            poseStack.translate(0.5f, 0, 0.5f);
            poseStack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-rot * 22.5f));
            poseStack.translate(-0.5f, 0, -0.5f);
        }
        renderModel(be, model, poseStack, buffers, light, overlay);
        poseStack.popPose();
    }

    private void renderModel(PrintedModelBlockEntity be, PrintedModelData model, PoseStack poseStack, MultiBufferSource buffers,
                             int light, int overlay) {
        net.minecraft.world.level.block.state.BlockState st = be.getBlockState();
        float glow = st.hasProperty(com.evoled.printcraft.common.Glow.GLOW)
                ? st.getValue(com.evoled.printcraft.common.Glow.GLOW) / (float) com.evoled.printcraft.common.Glow.MAX : 0f;
        int sc = model.scale();
        if (sc > 1) {
            // life-size statue: the model cube is sc blocks, centred on this block, standing on its floor
            poseStack.pushPose();
            poseStack.translate((1 - sc) / 2f, 0, (1 - sc) / 2f);
            poseStack.scale(sc, sc, sc);
            ((ModelMesh) be.clientRenderCache).render(poseStack.last(), buffers.getBuffer(ModelMesh.renderType()), light, overlay, glow);
            poseStack.popPose();
            return;
        }
        ((ModelMesh) be.clientRenderCache).render(poseStack.last(), buffers.getBuffer(ModelMesh.renderType()), light, overlay, glow);
    }

    @Override
    public boolean shouldRenderOffScreen(PrintedModelBlockEntity be) {
        return be.model() != null && be.model().scale() > 1;
    }

    @Override
    public int getViewDistance() {
        return 96;
    }
}
