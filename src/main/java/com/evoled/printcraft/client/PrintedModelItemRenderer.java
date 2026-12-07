package com.evoled.printcraft.client;

import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.component.PrintedModelData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Renders printed model items in hand, in the inventory and as dropped items.
 * Loader-agnostic static method; the Fabric layer hooks it into BuiltinItemRendererRegistry
 * (NeoForge would use a BlockEntityWithoutLevelRenderer).
 */
public final class PrintedModelItemRenderer {
    private static final Map<PrintedModelData, ModelMesh> CACHE = Collections.synchronizedMap(new WeakHashMap<>());

    private PrintedModelItemRenderer() {
    }

    public static void render(ItemStack stack, ItemDisplayContext mode, PoseStack poseStack, MultiBufferSource buffers,
                              int light, int overlay) {
        PrintedModelData model = stack.get(ModContent.PRINTED_MODEL);
        VertexConsumer vc = buffers.getBuffer(ModelMesh.renderType());
        if (model == null) {
            // Blank model: a small grey cube on a plate
            ModelMesh.box(poseStack.last(), vc, 0.3f, 0f, 0.3f, 0.7f, 0.4f, 0.7f, ModelMesh.DEFAULT_COLOR, light, overlay);
            return;
        }
        ModelMesh mesh = CACHE.computeIfAbsent(model, ModelMesh::build);
        // a charged glow-in-the-dark print glows in the hand, on the ground and in item frames
        float glow = 0f;
        net.minecraft.client.multiplayer.ClientLevel lvl = net.minecraft.client.Minecraft.getInstance().level;
        if (lvl != null && com.evoled.printcraft.common.Glow.hasGlow(model)) {
            glow = com.evoled.printcraft.common.Glow.itemLevel(stack, lvl.getGameTime())
                    / (float) com.evoled.printcraft.common.component.GlowCharge.FULL;
        }
        mesh.render(poseStack.last(), vc, light, overlay, glow);
    }
}
