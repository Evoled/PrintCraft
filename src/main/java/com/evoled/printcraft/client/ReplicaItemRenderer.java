package com.evoled.printcraft.client;

import com.evoled.printcraft.common.item.ReplicaItem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** Draws a replica as the item it copies: same model in every view (hand, inventory, dropped, frames). */
public final class ReplicaItemRenderer {
    private ReplicaItemRenderer() {
    }

    public static void render(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers,
                              int light, int overlay) {
        Item original = ReplicaItem.original(stack);
        if (original == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        pose.pushPose();
        pose.translate(0.5f, 0.5f, 0.5f); // undo the builtin renderer offset; the real model applies its own
        mc.getItemRenderer().renderStatic(new ItemStack(original), context, light, overlay, pose, buffers, mc.level, 0);
        pose.popPose();
    }
}
