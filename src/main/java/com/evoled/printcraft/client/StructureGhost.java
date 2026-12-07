package com.evoled.printcraft.client;

import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.StructurePlacement;
import com.evoled.printcraft.common.component.PrintedModelData;
import com.evoled.printcraft.common.item.PrintedStructureItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * While you hold a Printed Structure and look at a block, a see-through ghost shows exactly where it
 * will go, with a box round it. Blocks it would break are outlined in orange; storage and other blocks
 * it will leave alone are outlined in blue.
 */
public final class StructureGhost {
    private static PrintedModelData cachedFor;
    private static ModelMesh cachedMesh;

    private StructureGhost() {
    }

    public static void render(PoseStack pose, MultiBufferSource buffers, Camera camera, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !(mc.hitResult instanceof BlockHitResult hit)
                || hit.getType() != HitResult.Type.BLOCK) {
            return;
        }
        ItemStack held = mc.player.getMainHandItem();
        if (!(held.getItem() instanceof PrintedStructureItem)) {
            held = mc.player.getOffhandItem();
            if (!(held.getItem() instanceof PrintedStructureItem)) {
                return;
            }
        }
        PrintedModelData data = held.get(ModContent.PRINTED_MODEL);
        int[] b = data == null ? null : StructurePlacement.bounds(data);
        if (b == null) {
            return;
        }
        if (data != cachedFor) {
            cachedFor = data;
            cachedMesh = ModelMesh.build(data.resolution(), data.voxels(), data.palette(), data.materials(), null, 0);
        }
        BlockPos origin = hit.getBlockPos().relative(hit.getDirection());
        Direction f = mc.player.getDirection();
        Vec3 cam = camera.getPosition();
        float time = mc.level.getGameTime() + partialTick;
        float alpha = 0.38f + 0.1f * (float) Math.sin(time * 0.12f);

        // the structure itself, see-through
        pose.pushPose();
        pose.translate(origin.getX() + 0.5 - cam.x, origin.getY() + 0.5 - cam.y, origin.getZ() + 0.5 - cam.z);
        pose.mulPose(Axis.YP.rotationDegrees(StructurePlacement.yRotation(f)));
        int cx = (b[0] + b[3]) / 2;
        pose.translate(-(cx + 0.5f), -(b[1] + 0.5f), -(b[5] + 0.5f));
        int r = data.resolution();
        pose.scale(r, r, r);
        VertexConsumer ghost = new AlphaConsumer(buffers.getBuffer(RenderType.entityTranslucent(ModelMesh.FINISHES)), alpha);
        cachedMesh.render(pose.last(), ghost, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        pose.popPose();

        // a box round the whole thing, and the blocks it will break or leave alone
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        BlockPos c0 = StructurePlacement.voxelPos(b, origin, f, b[0], b[1], b[2]);
        BlockPos c1 = StructurePlacement.voxelPos(b, origin, f, b[3], b[4], b[5]);
        double x0 = Math.min(c0.getX(), c1.getX()) - cam.x, y0 = Math.min(c0.getY(), c1.getY()) - cam.y;
        double z0 = Math.min(c0.getZ(), c1.getZ()) - cam.z;
        double x1 = Math.max(c0.getX(), c1.getX()) + 1 - cam.x, y1 = Math.max(c0.getY(), c1.getY()) + 1 - cam.y;
        double z1 = Math.max(c0.getZ(), c1.getZ()) + 1 - cam.z;
        LevelRenderer.renderLineBox(pose, lines, x0, y0, z0, x1, y1, z1, 1f, 1f, 1f, 0.9f);
        byte[] v = data.voxels();
        int marked = 0;
        for (int y = b[1]; y <= b[4] && marked < 400; y++) {
            for (int z = b[2]; z <= b[5] && marked < 400; z++) {
                for (int x = b[0]; x <= b[3] && marked < 400; x++) {
                    if (v[(y * r + z) * r + x] == 0) {
                        continue;
                    }
                    BlockPos p = StructurePlacement.voxelPos(b, origin, f, x, y, z);
                    var state = mc.level.getBlockState(p);
                    if (state.canBeReplaced()) {
                        continue;
                    }
                    boolean keep = StructurePlacement.protectedBlock(mc.level, p, state);
                    double px = p.getX() - cam.x, py = p.getY() - cam.y, pz = p.getZ() - cam.z;
                    LevelRenderer.renderLineBox(pose, lines, px + 0.02, py + 0.02, pz + 0.02, px + 0.98, py + 0.98, pz + 0.98,
                            keep ? 0.35f : 1f, keep ? 0.65f : 0.55f, keep ? 1f : 0.15f, 1f);
                    marked++;
                }
            }
        }
    }
}
