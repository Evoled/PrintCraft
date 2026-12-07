package com.evoled.printcraft.client;

import com.evoled.printcraft.common.block.ScanMarkerBlock;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;

/**
 * Draws the scan area between two Scan Markers as a glowing wireframe box, with a pulsing beam from
 * each marker's lens. The marker with the lower position draws the box, so it is drawn once.
 */
public class ScanMarkerRenderer implements BlockEntityRenderer<ScanMarkerBlock.Entity> {
    private static final float T = 0.035f;

    public ScanMarkerRenderer(BlockEntityRendererProvider.Context context) {
    }

    /** The nearest other marker within range, or null. Client side. */
    @Nullable
    public static BlockPos findPartner(Level level, BlockPos self) {
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        int range = ScanMarkerBlock.RANGE;
        int cx0 = (self.getX() - range) >> 4, cx1 = (self.getX() + range) >> 4;
        int cz0 = (self.getZ() - range) >> 4, cz1 = (self.getZ() + range) >> 4;
        for (int cx = cx0; cx <= cx1; cx++) {
            for (int cz = cz0; cz <= cz1; cz++) {
                if (!level.hasChunk(cx, cz)) {
                    continue;
                }
                LevelChunk chunk = level.getChunk(cx, cz);
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (be instanceof ScanMarkerBlock.Entity && !be.getBlockPos().equals(self)) {
                        double d = be.getBlockPos().distSqr(self);
                        if (d <= (double) range * range && d < bestD) {
                            bestD = d;
                            best = be.getBlockPos();
                        }
                    }
                }
            }
        }
        return best;
    }

    @Override
    public void render(ScanMarkerBlock.Entity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light,
                       int overlay) {
        Level level = be.getLevel();
        if (level == null) {
            return;
        }
        long now = level.getGameTime();
        if (now - be.clientPartnerCheck > 40 || now < be.clientPartnerCheck) {
            be.clientPartnerCheck = now;
            BlockPos p = findPartner(level, be.getBlockPos());
            be.clientPartner = p == null ? Long.MIN_VALUE : p.asLong();
        }
        VertexConsumer vc = buffers.getBuffer(ModelMesh.renderType());
        float pulse = (float) (Math.sin((now + partialTick) * 0.15) * 0.5 + 0.5);
        int lens = lerp(0xB02020, 0xFF5050, pulse);
        // glowing lens on top of the tripod
        ModelMesh.box(pose.last(), vc, 6.5f / 16, 8.6f / 16, 6.5f / 16, 9.5f / 16, 9.4f / 16, 9.5f / 16, lens,
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        if (be.clientPartner == Long.MIN_VALUE) {
            return;
        }
        BlockPos self = be.getBlockPos(), other = BlockPos.of(be.clientPartner);
        if (self.asLong() > other.asLong()) {
            return; // the partner draws the box
        }
        // box covering both markers' blocks, in this marker's local space
        float x0 = Math.min(0, other.getX() - self.getX()), y0 = Math.min(0, other.getY() - self.getY()),
                z0 = Math.min(0, other.getZ() - self.getZ());
        float x1 = Math.max(0, other.getX() - self.getX()) + 1, y1 = Math.max(0, other.getY() - self.getY()) + 1,
                z1 = Math.max(0, other.getZ() - self.getZ()) + 1;
        int c = lerp(0xC03030, 0xFF7070, pulse);
        int fb = LightTexture.FULL_BRIGHT, ov = OverlayTexture.NO_OVERLAY;
        // 12 edges
        for (float y : new float[]{y0, y1}) {
            ModelMesh.box(pose.last(), vc, x0, y - T, z0 - T, x1, y + T, z0 + T, c, fb, ov);
            ModelMesh.box(pose.last(), vc, x0, y - T, z1 - T, x1, y + T, z1 + T, c, fb, ov);
            ModelMesh.box(pose.last(), vc, x0 - T, y - T, z0, x0 + T, y + T, z1, c, fb, ov);
            ModelMesh.box(pose.last(), vc, x1 - T, y - T, z0, x1 + T, y + T, z1, c, fb, ov);
        }
        for (float x : new float[]{x0, x1}) {
            for (float z : new float[]{z0, z1}) {
                ModelMesh.box(pose.last(), vc, x - T, y0, z - T, x + T, y1, z + T, c, fb, ov);
            }
        }
        // a scan line sweeping up through the box
        float sweep = y0 + ((now % 80) + partialTick) / 80f * (y1 - y0);
        ModelMesh.box(pose.last(), vc, x0, sweep - 0.01f, z0, x1, sweep + 0.01f, z0 + T * 2, 0xFF9090, fb, ov);
        ModelMesh.box(pose.last(), vc, x0, sweep - 0.01f, z1 - T * 2, x1, sweep + 0.01f, z1, 0xFF9090, fb, ov);
    }

    private static int lerp(int a, int b, float t) {
        int r = (int) (((a >> 16) & 0xFF) + (((b >> 16) & 0xFF) - ((a >> 16) & 0xFF)) * t);
        int g = (int) (((a >> 8) & 0xFF) + (((b >> 8) & 0xFF) - ((a >> 8) & 0xFF)) * t);
        int bl = (int) ((a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * t);
        return (r << 16) | (g << 8) | bl;
    }

    @Override
    public boolean shouldRenderOffScreen(ScanMarkerBlock.Entity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 96;
    }
}
