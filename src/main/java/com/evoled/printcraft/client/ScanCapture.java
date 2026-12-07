package com.evoled.printcraft.client;

import com.evoled.printcraft.PrintCraft;
import com.evoled.printcraft.core.GcodeParser;
import com.evoled.printcraft.core.VoxelModel;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Turns things in the world into coloured voxel models (client side, where textures and entity
 * models live):
 * <ul>
 *   <li>block items: the block's real collision shape, coloured from its texture;</li>
 *   <li>other items: their sprite extruded into a thick 3D cut-out;</li>
 *   <li>mobs: their model's cubes in the current pose, each coloured from the mob's skin.</li>
 * </ul>
 * Colours are reduced to at most 8 (one per printer tool) with k-means.
 */
public final class ScanCapture {
    public static final int RES = 32;

    /** A capture. {@code extra} carries details for the server, e.g. "src=minecraft:netherite_pickaxe;minres=32". */
    public record Result(VoxelModel model, int[] palette, String name, String extra) {
        public Result(VoxelModel model, int[] palette, String name) {
            this(model, palette, name, "");
        }

        public Result withExtra(String more) {
            return new Result(model, palette, name, extra.isEmpty() ? more : extra + ";" + more);
        }
    }

    /** Nozzle detail levels (voxels per side), smallest first; a scan's detail rounds up to one of these. */
    private static final int[] DETAILS = {8, 12, 16, 32};

    // ================================================================== structures

    /** Largest area side (in blocks) for a detail of {@code voxelsPerBlock}. */
    public static int maxSide(int voxelsPerBlock) {
        return 32 / voxelsPerBlock;
    }

    /**
     * Scans every block in a box into a model, {@code voxelsPerBlock} voxels per block edge (1 = one voxel
     * per block, for printing back at full size). Blocks keep their real shape at 2x and 4x (slabs, stairs,
     * fences) and take their colour from their texture and in-world tint (grass, leaves, water...).
     * The detail is rounded up to a nozzle size, and the result requires that nozzle.
     */
    /** The block sitting on top of the desktop scanner, as placed (stairs facing, slabs, tinted grass...). */
    @Nullable
    public static Result captureBlockInWorld(net.minecraft.world.level.Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        String name = state.getBlock().getName().getString();
        int tint = -1;
        try {
            tint = Minecraft.getInstance().getBlockColors().getColor(state, level, pos, 0);
        } catch (Exception ignored) {
        }
        Result r = captureBlock(state, name, tint);
        if (r == null) {
            return null;
        }
        net.minecraft.world.item.Item item = state.getBlock().asItem();
        return item == net.minecraft.world.item.Items.AIR ? r
                : r.withExtra("src=" + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item));
    }

    @Nullable
    public static Result captureArea(net.minecraft.world.level.Level level, BlockPos a, BlockPos b, int voxelsPerBlock,
                                     java.util.function.Predicate<BlockPos> skip) {
        return captureArea(level, a, b, voxelsPerBlock, skip, false);
    }

    @Nullable
    public static Result captureArea(net.minecraft.world.level.Level level, BlockPos a, BlockPos b, int voxelsPerBlock,
                                     java.util.function.Predicate<BlockPos> skip, boolean entities) {
        int x0 = Math.min(a.getX(), b.getX()), y0 = Math.min(a.getY(), b.getY()), z0 = Math.min(a.getZ(), b.getZ());
        int dx = Math.abs(a.getX() - b.getX()) + 1, dy = Math.abs(a.getY() - b.getY()) + 1, dz = Math.abs(a.getZ() - b.getZ()) + 1;
        int grid = Math.max(dx, Math.max(dy, dz)) * voxelsPerBlock;
        int res = -1;
        for (int d : DETAILS) {
            if (d >= grid) {
                res = d;
                break;
            }
        }
        if (res < 0) {
            return null; // too big for this detail
        }
        int ox = (res - dx * voxelsPerBlock) / 2, oz = (res - dz * voxelsPerBlock) / 2;
        int[] colors = new int[res * res * res];
        Arrays.fill(colors, -1);
        Map<BlockState, Integer> texCache = new HashMap<>();
        Minecraft mc = Minecraft.getInstance();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        boolean any = false;
        for (int by = 0; by < dy; by++) {
            for (int bz = 0; bz < dz; bz++) {
                for (int bx = 0; bx < dx; bx++) {
                    pos.set(x0 + bx, y0 + by, z0 + bz);
                    BlockState state = level.getBlockState(pos);
                    if (state.isAir() || skip.test(pos)) {
                        continue;
                    }
                    VoxelShape shape = state.getShape(level, pos);
                    if (shape.isEmpty()) {
                        if (state.getFluidState().isEmpty()) {
                            continue;
                        }
                        shape = net.minecraft.world.phys.shapes.Shapes.block(); // water/lava as full blocks
                    }
                    int base = texCache.computeIfAbsent(state, st -> {
                        BakedModel model = mc.getBlockRenderer().getBlockModel(st);
                        NativeImage img = loadSprite(model.getParticleIcon());
                        if (img == null) {
                            return 0x9A9A9A;
                        }
                        int c = averageColor(img);
                        img.close();
                        return c;
                    });
                    int tint = -1;
                    try {
                        tint = mc.getBlockColors().getColor(state, level, pos, 0);
                    } catch (Exception ignored) {
                    }
                    int color = tinted(base, tint);
                    List<AABB> boxes = shape.toAabbs();
                    for (int sy = 0; sy < voxelsPerBlock; sy++) {
                        for (int sz = 0; sz < voxelsPerBlock; sz++) {
                            for (int sx = 0; sx < voxelsPerBlock; sx++) {
                                if (voxelsPerBlock > 1) {
                                    double cx = (sx + 0.5) / voxelsPerBlock, cy = (sy + 0.5) / voxelsPerBlock,
                                            cz = (sz + 0.5) / voxelsPerBlock;
                                    boolean inside = false;
                                    for (AABB box : boxes) {
                                        if (cx >= box.minX && cx <= box.maxX && cy >= box.minY && cy <= box.maxY
                                                && cz >= box.minZ && cz <= box.maxZ) {
                                            inside = true;
                                            break;
                                        }
                                    }
                                    if (!inside) {
                                        continue;
                                    }
                                }
                                int vx = ox + bx * voxelsPerBlock + sx, vy = by * voxelsPerBlock + sy,
                                        vz = oz + bz * voxelsPerBlock + sz;
                                colors[(vy * res + vz) * res + vx] = color;
                                any = true;
                            }
                        }
                    }
                }
            }
        }
        if (entities) {
            // mobs and players standing in the area, in their current pose
            AABB box = new AABB(x0, y0, z0, x0 + dx, y0 + dy, z0 + dz);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, LivingEntity::isAlive)) {
                List<float[]> pts = entityPoints(e);
                if (pts == null) {
                    continue;
                }
                float scale = e.getScale();
                org.joml.Quaternionf rot = com.mojang.math.Axis.YP.rotationDegrees(180f - e.yBodyRot);
                Vector3f w = new Vector3f();
                for (float[] pt : pts) {
                    // the living-entity renderer's transform: flip X/Y, raise by 1.501, turn to face its body yaw
                    w.set(-pt[0] * scale, (1.501f - pt[1]) * scale, pt[2] * scale);
                    rot.transform(w);
                    double wx = e.getX() + w.x, wy = e.getY() + w.y, wz = e.getZ() + w.z;
                    int vx = (int) Math.floor((wx - x0) * voxelsPerBlock) + ox;
                    int vy = (int) Math.floor((wy - y0) * voxelsPerBlock);
                    int vz = (int) Math.floor((wz - z0) * voxelsPerBlock) + oz;
                    if (vx >= 0 && vy >= 0 && vz >= 0 && vx < res && vy < res && vz < res) {
                        colors[(vy * res + vz) * res + vx] = Float.floatToRawIntBits(pt[3]);
                        any = true;
                    }
                }
            }
        }
        if (!any) {
            return null;
        }
        String name = "Structure " + dx + "x" + dy + "x" + dz;
        return build(colors, name).withExtra("minres=" + res + ";vpb=" + voxelsPerBlock);
    }



    private ScanCapture() {
    }

    // ================================================================== items / blocks

    @Nullable
    public static Result captureItem(ItemStack stack) {
        if (stack.isEmpty()) {
            return null;
        }
        String name = stack.getHoverName().getString();
        // Only treat it as a block when the item is drawn as a 3D block. Redstone, string, doors,
        // saplings, sugar cane... are block items too, but they look like flat sprites.
        Minecraft mc = Minecraft.getInstance();
        BakedModel itemModel = mc.getItemRenderer().getModel(stack, mc.level, mc.player, 0);
        if (stack.getItem() instanceof BlockItem bi && itemModel.isGui3d()) {
            Result r = captureBlock(bi.getBlock().defaultBlockState(), name);
            if (r != null) {
                return r.withExtra("src=" + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()));
            }
        }
        Result r = captureSprite(stack, name);
        // remember what it was, so it can be printed as a look-alike replica of that item
        return r == null ? null : r.withExtra("src=" + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    @Nullable
    private static Result captureBlock(BlockState state, String name) {
        return captureBlock(state, name, -1);
    }

    @Nullable
    private static Result captureBlock(BlockState state, String name, int worldTint) {
        VoxelShape shape = state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        if (shape.isEmpty()) {
            return null;
        }
        List<AABB> boxes = shape.toAabbs();
        BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
        NativeImage img = loadSprite(model.getParticleIcon());
        int tint = worldTint;
        if (tint == -1) {
            try {
                tint = Minecraft.getInstance().getBlockColors().getColor(state, null, null, 0);
            } catch (Exception ignored) {
                // some colour providers need a world; use the plain texture
            }
        }
        int fallback = tinted(img == null ? 0x9A9A9A : averageColor(img), tint);
        int[] colors = new int[RES * RES * RES];
        Arrays.fill(colors, -1);
        boolean any = false;
        for (int y = 0; y < RES; y++) {
            for (int z = 0; z < RES; z++) {
                for (int x = 0; x < RES; x++) {
                    double cx = (x + 0.5) / RES, cy = (y + 0.5) / RES, cz = (z + 0.5) / RES;
                    boolean inside = false;
                    for (AABB b : boxes) {
                        if (cx >= b.minX && cx <= b.maxX && cy >= b.minY && cy <= b.maxY && cz >= b.minZ && cz <= b.maxZ) {
                            inside = true;
                            break;
                        }
                    }
                    if (!inside) {
                        continue;
                    }
                    any = true;
                    int c = fallback;
                    if (img != null) {
                        int frame = img.getWidth();
                        // front-on projection of the texture (good for logs, ores, wool...)
                        int px = Math.min(frame - 1, x * frame / RES);
                        int py = Math.min(frame - 1, (RES - 1 - y) * frame / RES);
                        int s = argb(img.getPixelRGBA(px, py));
                        if ((s >>> 24) > 40) {
                            c = tinted(s & 0xFFFFFF, tint);
                        }
                    }
                    colors[(y * RES + z) * RES + x] = c;
                }
            }
        }
        if (img != null) {
            img.close();
        }
        return any ? build(colors, name) : null;
    }

    @Nullable
    private static Result captureSprite(ItemStack stack, String name) {
        Minecraft mc = Minecraft.getInstance();
        BakedModel model = mc.getItemRenderer().getModel(stack, mc.level, mc.player, 0);
        NativeImage img = loadSprite(model.getParticleIcon());
        if (img == null) {
            return null;
        }
        int tint = -1;
        try {
            tint = itemTint(stack); // leather armour, spawn eggs, potions...
        } catch (Exception ignored) {
        }
        int frame = img.getWidth();
        int[] colors = new int[RES * RES * RES];
        Arrays.fill(colors, -1);
        boolean any = false;
        int zMin = RES / 2 - 2, zMax = RES / 2 + 1; // 4 voxels thick
        for (int y = 0; y < RES; y++) {
            for (int x = 0; x < RES; x++) {
                int px = Math.min(frame - 1, x * frame / RES);
                int py = Math.min(frame - 1, (RES - 1 - y) * frame / RES);
                int c = argb(img.getPixelRGBA(px, py));
                if ((c >>> 24) < 100) {
                    continue;
                }
                any = true;
                for (int z = zMin; z <= zMax; z++) {
                    colors[(y * RES + z) * RES + x] = tinted(c & 0xFFFFFF, tint);
                }
            }
        }
        img.close();
        return any ? build(colors, name) : null;
    }

    // ================================================================== entities

    /** Detail of life-size statue scans (needs the 0.1 mm nozzle on a Delta printer). */
    public static final int HD_RES = 64;

    /**
     * A life-size, high-detail scan of one mob or player: 64 voxels across a cube just big enough to hold
     * it at full size (1, 2 or 3 blocks), standing upright and facing the printer's front. Prints as a
     * statue as big as the real thing on a Delta (up to 2 blocks) or Delta XL (up to 3).
     */
    @Nullable
    public static Result captureEntityHD(Entity entity) {
        List<float[]> pts = entityPoints(entity);
        if (pts == null || pts.isEmpty()) {
            return null;
        }
        float sc = entity instanceof LivingEntity le ? le.getScale() : 1f;
        // first pass: how big it is in blocks
        float[] bb = worldBounds(pts, sc);
        float size = Math.max(bb[3] - bb[0], Math.max(bb[4] - bb[1], bb[5] - bb[2]));
        int blocks = Math.max(1, Math.min(com.evoled.printcraft.common.component.PrintedModelData.MAX_SCALE,
                (int) Math.ceil(size + 0.02f)));
        // sample densely enough that every voxel gets a point (a voxel is blocks/64 of a block)
        float voxelPx = blocks * 16f / HD_RES;
        if (voxelPx * 0.7f < 0.34f) {
            List<float[]> finer = entityPoints(entity, voxelPx * 0.7f);
            if (finer != null && !finer.isEmpty()) {
                pts = finer;
            }
        }
        int res = HD_RES;
        float perBlock = res / (float) blocks;
        float offX = (blocks - (bb[3] - bb[0])) / 2f, offZ = (blocks - (bb[5] - bb[2])) / 2f;
        int[] colors = new int[res * res * res];
        Arrays.fill(colors, -1);
        boolean any = false;
        for (float[] pt : pts) {
            float wx = pt[0] * sc, wy = (1.501f - pt[1]) * sc, wz = -pt[2] * sc; // upright, facing +Z
            int vx = (int) Math.floor((wx - bb[0] + offX) * perBlock);
            int vy = (int) Math.floor((wy - bb[1]) * perBlock);
            int vz = (int) Math.floor((wz - bb[2] + offZ) * perBlock);
            if (vx >= 0 && vy >= 0 && vz >= 0 && vx < res && vy < res && vz < res) {
                colors[(vy * res + vz) * res + vx] = Float.floatToRawIntBits(pt[3]);
                any = true;
            }
        }
        if (!any) {
            return null;
        }
        String name = entity.getName().getString() + " (life-size)";
        return buildDetailed(colors, name).withExtra("minres=" + res + ";scale=" + blocks);
    }

    /** Bounds {minX, minY, minZ, maxX, maxY, maxZ} in blocks of model points stood upright facing +Z. */
    private static float[] worldBounds(List<float[]> pts, float sc) {
        float[] b = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (float[] pt : pts) {
            float x = pt[0] * sc, y = (1.501f - pt[1]) * sc, z = -pt[2] * sc;
            b[0] = Math.min(b[0], x);
            b[1] = Math.min(b[1], y);
            b[2] = Math.min(b[2], z);
            b[3] = Math.max(b[3], x);
            b[4] = Math.max(b[4], y);
            b[5] = Math.max(b[5], z);
        }
        return b;
    }

    @Nullable
    public static Result captureEntity(Entity entity) {
        String name = entity.getName().getString();
        List<float[]> points = entityPoints(entity);
        if (points == null || points.isEmpty()) {
            return captureBox(entity, name);
        }
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, minZ = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
        for (float[] v : points) {
            minX = Math.min(minX, v[0]);
            minY = Math.min(minY, v[1]);
            minZ = Math.min(minZ, v[2]);
            maxX = Math.max(maxX, v[0]);
            maxY = Math.max(maxY, v[1]);
            maxZ = Math.max(maxZ, v[2]);
        }
        float size = Math.max(maxX - minX, Math.max(maxY - minY, maxZ - minZ));
        float scale = (RES - 1) / Math.max(1e-3f, size);
        float offX = (RES - (maxX - minX) * scale) / 2f, offZ = (RES - (maxZ - minZ) * scale) / 2f;
        int[] colors = new int[RES * RES * RES];
        Arrays.fill(colors, -1);
        for (float[] pt : points) {
            int x = clamp((int) ((pt[0] - minX) * scale + offX));
            int y = clamp((int) ((maxY - pt[1]) * scale)); // flip: model Y is down
            int z = clamp((int) ((pt[2] - minZ) * scale + offZ));
            // entity models face -Z; print so the face looks at the printer's front (+Z)
            z = RES - 1 - z;
            colors[(y * RES + z) * RES + x] = Float.floatToRawIntBits(pt[3]);
        }
        return buildDetailed(colors, name);
    }

    /**
     * Points filling every cube of a living entity's model in its current pose, in model space (blocks,
     * Y pointing down), each coloured from the exact skin pixel on the nearest face of its cube. That
     * keeps faces, eyes and clothing, and the outer skin layer (hats, jackets, sleeves) where it isn't
     * transparent. Each entry is {x, y, z, colour bits}. Null if the entity has no model we can read.
     */
    @Nullable
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static List<float[]> entityPoints(Entity entity) {
        return entityPoints(entity, 0.34f);
    }

    /** As {@link #entityPoints(Entity)}, sampling every {@code step} model pixels (smaller = denser). */
    @Nullable
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static List<float[]> entityPoints(Entity entity, float step) {
        Minecraft mc = Minecraft.getInstance();
        EntityRenderer<? super Entity> renderer = mc.getEntityRenderDispatcher().getRenderer(entity);
        if (!(renderer instanceof LivingEntityRenderer<?, ?> lr) || !(entity instanceof LivingEntity living)) {
            return null;
        }
        EntityModel model = lr.getModel();
        try {
            model.prepareMobModel(living, 0, 0, 0);
            model.setupAnim(living, 0, 0, entity.tickCount, 0, 0);
        } catch (Exception ignored) {
            // some models need render state we don't have; the default pose is fine
        }
        List<ModelPart> roots = rootParts(model);
        if (roots.isEmpty()) {
            return null;
        }
        NativeImage skin = null;
        try {
            skin = loadTexture(((EntityRenderer) renderer).getTextureLocation(entity));
        } catch (Exception ignored) {
        }
        record Placed(Matrix4f pose, ModelPart.Cube cube) {
        }
        List<Placed> cubes = new ArrayList<>();
        Set<ModelPart.Cube> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (ModelPart root : roots) {
            if (!root.visible) {
                continue;
            }
            root.visit(new PoseStack(), (pose, path, index, cube) -> {
                if (seen.add(cube)) {
                    cubes.add(new Placed(new Matrix4f(pose.pose()), cube));
                }
            });
        }
        List<float[]> points = new ArrayList<>();
        Vector3f v = new Vector3f();
        for (Placed p : cubes) {
            ModelPart.Cube c = p.cube();
            float sx = Math.max(0.01f, c.maxX - c.minX), sy = Math.max(0.01f, c.maxY - c.minY), sz = Math.max(0.01f, c.maxZ - c.minZ);
            // about three samples per skin pixel: enough to keep every pixel of a face
            int nx = Math.max(2, (int) Math.ceil(sx / step)), ny = Math.max(2, (int) Math.ceil(sy / step)),
                    nz = Math.max(2, (int) Math.ceil(sz / step));
            int flat = cubeColor(c, skin);
            for (int i = 0; i <= nx; i++) {
                for (int j = 0; j <= ny; j++) {
                    for (int k = 0; k <= nz; k++) {
                        float lx = c.minX + sx * i / nx, ly = c.minY + sy * j / ny, lz = c.minZ + sz * k / nz;
                        int color;
                        if (skin != null) {
                            color = texel(c, skin, lx, ly, lz);
                            if (color == -1) {
                                continue; // transparent pixel of an overlay layer
                            }
                        } else {
                            color = flat;
                        }
                        v.set(lx / 16f, ly / 16f, lz / 16f);
                        p.pose().transformPosition(v);
                        points.add(new float[]{v.x, v.y, v.z, Float.intBitsToFloat(color)});
                    }
                }
            }
        }
        if (skin != null) {
            skin.close();
        }
        return points;
    }

    /**
     * Skin colour at a point of a cube (cube-local pixels): the texel of the nearest face, found by
     * projecting onto that face's polygon. -1 if the texel is transparent.
     */
    private static int texel(ModelPart.Cube c, NativeImage skin, float x, float y, float z) {
        if (c.polygons == null || c.polygons.length == 0) {
            return 0x9A9A9A;
        }
        float[] dist = {x - c.minX, c.maxX - x, y - c.minY, c.maxY - y, z - c.minZ, c.maxZ - z};
        float[][] normals = {{-1, 0, 0}, {1, 0, 0}, {0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}};
        int best = 0;
        for (int f = 1; f < 6; f++) {
            if (dist[f] < dist[best]) {
                best = f;
            }
        }
        ModelPart.Polygon face = null;
        for (ModelPart.Polygon poly : c.polygons) {
            if (poly.normal.x() * normals[best][0] + poly.normal.y() * normals[best][1] + poly.normal.z() * normals[best][2] > 0.5f) {
                face = poly;
                break;
            }
        }
        if (face == null || face.vertices.length < 3) {
            return 0x9A9A9A;
        }
        ModelPart.Vertex v0 = face.vertices[0], v1 = face.vertices[1], v2 = face.vertices[2];
        // p = v1 + a*(v0 - v1) + b*(v2 - v1) on the face rectangle
        float ex = v0.pos.x() - v1.pos.x(), ey = v0.pos.y() - v1.pos.y(), ez = v0.pos.z() - v1.pos.z();
        float fx = v2.pos.x() - v1.pos.x(), fy = v2.pos.y() - v1.pos.y(), fz = v2.pos.z() - v1.pos.z();
        float px = x - v1.pos.x(), py = y - v1.pos.y(), pz = z - v1.pos.z();
        float ee = ex * ex + ey * ey + ez * ez, ff = fx * fx + fy * fy + fz * fz;
        float a = ee < 1e-6f ? 0 : Math.max(0, Math.min(1, (px * ex + py * ey + pz * ez) / ee));
        float b = ff < 1e-6f ? 0 : Math.max(0, Math.min(1, (px * fx + py * fy + pz * fz) / ff));
        float u = v1.u + a * (v0.u - v1.u) + b * (v2.u - v1.u);
        float vv = v1.v + a * (v0.v - v1.v) + b * (v2.v - v1.v);
        int w = skin.getWidth(), h = skin.getHeight();
        int tx = clampTo((int) (u * w), w), ty = clampTo((int) (vv * h), h);
        int argbC = argb(skin.getPixelRGBA(tx, ty));
        return (argbC >>> 24) < 40 ? -1 : argbC & 0xFFFFFF;
    }

    /** Fallback for non-living entities: their bounding box in a flat colour. */
    private static Result captureBox(Entity e, String name) {
        AABB b = e.getBoundingBox();
        double w = b.getXsize(), h = b.getYsize(), d = b.getZsize();
        double max = Math.max(w, Math.max(h, d));
        int[] colors = new int[RES * RES * RES];
        Arrays.fill(colors, -1);
        int ex = (int) (w / max * RES), ey = (int) (h / max * RES), ez = (int) (d / max * RES);
        int ox = (RES - ex) / 2, oz = (RES - ez) / 2;
        for (int y = 0; y < Math.max(1, ey); y++) {
            for (int z = oz; z < oz + Math.max(1, ez); z++) {
                for (int x = ox; x < ox + Math.max(1, ex); x++) {
                    colors[(y * RES + z) * RES + x] = 0x9A9A9A;
                }
            }
        }
        return build(colors, name);
    }

    /** Top-level model parts: every ModelPart field of the model, minus those that are children of others. */
    private static List<ModelPart> rootParts(EntityModel<?> model) {
        if (model instanceof HierarchicalModel<?> h) {
            return List.of(h.root());
        }
        List<ModelPart> all = new ArrayList<>();
        Class<?> c = model.getClass();
        while (c != null && c != Object.class) {
            for (Field f : c.getDeclaredFields()) {
                if (ModelPart.class.isAssignableFrom(f.getType()) && !java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                    try {
                        f.setAccessible(true);
                        Object v = f.get(model);
                        if (v instanceof ModelPart mp && !all.contains(mp)) {
                            all.add(mp);
                        }
                    } catch (Exception ignored) {
                    }
                }
            }
            c = c.getSuperclass();
        }
        Set<ModelPart> descendants = Collections.newSetFromMap(new IdentityHashMap<>());
        for (ModelPart p : all) {
            p.getAllParts().filter(child -> child != p).forEach(descendants::add);
        }
        List<ModelPart> roots = new ArrayList<>();
        for (ModelPart p : all) {
            if (!descendants.contains(p)) {
                roots.add(p);
            }
        }
        return roots;
    }

    /** Average skin colour of a cube's front face (or its first face). */
    private static int cubeColor(ModelPart.Cube cube, @Nullable NativeImage skin) {
        if (skin == null || cube.polygons == null || cube.polygons.length == 0) {
            return 0x9A9A9A;
        }
        ModelPart.Polygon face = cube.polygons[0];
        for (ModelPart.Polygon p : cube.polygons) {
            if (p.normal.z() < -0.5f) {
                face = p;
                break;
            }
        }
        float u0 = 1, v0 = 1, u1 = 0, v1 = 0;
        for (ModelPart.Vertex v : face.vertices) {
            u0 = Math.min(u0, v.u);
            u1 = Math.max(u1, v.u);
            v0 = Math.min(v0, v.v);
            v1 = Math.max(v1, v.v);
        }
        int w = skin.getWidth(), h = skin.getHeight();
        int x0 = clampTo((int) (u0 * w), w), x1 = clampTo((int) Math.ceil(u1 * w), w);
        int y0 = clampTo((int) (v0 * h), h), y1 = clampTo((int) Math.ceil(v1 * h), h);
        long r = 0, g = 0, b = 0, n = 0;
        for (int y = y0; y <= Math.max(y0, y1 - 1); y++) {
            for (int x = x0; x <= Math.max(x0, x1 - 1); x++) {
                int c = argb(skin.getPixelRGBA(x, y));
                if ((c >>> 24) < 40) {
                    continue;
                }
                r += (c >> 16) & 0xFF;
                g += (c >> 8) & 0xFF;
                b += c & 0xFF;
                n++;
            }
        }
        if (n == 0) {
            return 0x9A9A9A;
        }
        return (int) ((r / n) << 16 | (g / n) << 8 | (b / n));
    }

    // ================================================================== colour quantisation

    private static Result build(int[] colors, String name) {
        return build(colors, name, MIN_SHARE, MERGE_DIST);
    }

    /** Mobs and players: keep small details like eyes and mouths (they're a tiny share of the voxels). */
    private static Result buildDetailed(int[] colors, String name) {
        return build(colors, name, 0.004, 30);
    }

    private static Result build(int[] colors, String name, double minShare, int mergeDist) {
        // unique colours with counts
        Map<Integer, Integer> counts = new HashMap<>();
        for (int c : colors) {
            if (c >= 0) {
                counts.merge(c, 1, Integer::sum);
            }
        }
        int k = Math.min(GcodeParser.MAX_TOOLS, counts.size());
        int[] centres = new int[k];
        List<Map.Entry<Integer, Integer>> sorted = new ArrayList<>(counts.entrySet());
        sorted.sort((a, b) -> b.getValue() - a.getValue());
        // seed with frequent colours that are reasonably different from each other
        int filled = 0;
        for (int minDist = 60; filled < k && minDist >= 0; minDist -= 20) {
            for (Map.Entry<Integer, Integer> e : sorted) {
                if (filled >= k) {
                    break;
                }
                boolean far = true;
                for (int i = 0; i < filled; i++) {
                    if (dist(centres[i], e.getKey()) < Math.max(1, minDist * minDist)) {
                        far = false;
                        break;
                    }
                }
                if (far) {
                    centres[filled++] = e.getKey();
                }
            }
        }
        k = filled;
        // a few rounds of k-means
        for (int iter = 0; iter < 8 && k > 1; iter++) {
            long[][] acc = new long[k][4];
            for (Map.Entry<Integer, Integer> e : counts.entrySet()) {
                int ci = nearest(centres, k, e.getKey());
                int c = e.getKey(), n = e.getValue();
                acc[ci][0] += (long) ((c >> 16) & 0xFF) * n;
                acc[ci][1] += (long) ((c >> 8) & 0xFF) * n;
                acc[ci][2] += (long) (c & 0xFF) * n;
                acc[ci][3] += n;
            }
            for (int i = 0; i < k; i++) {
                if (acc[i][3] > 0) {
                    centres[i] = (int) ((acc[i][0] / acc[i][3]) << 16 | (acc[i][1] / acc[i][3]) << 8 | (acc[i][2] / acc[i][3]));
                }
            }
        }
        // merge shades that a printer couldn't tell apart anyway, and colours used by only a few voxels;
        // fewer colours = far fewer colour changes and less purge waste
        k = mergeClose(centres, k, counts, minShare, mergeDist);
        byte[] vox = new byte[colors.length];
        for (int i = 0; i < colors.length; i++) {
            if (colors[i] >= 0) {
                vox[i] = (byte) (nearest(centres, Math.max(1, k), colors[i]) + 1);
            }
        }
        int[] palette = new int[GcodeParser.MAX_TOOLS];
        Arrays.fill(palette, -1);
        System.arraycopy(centres, 0, palette, 0, k);
        int res = (int) Math.round(Math.cbrt(colors.length)); // area scans use 8-32, single scans RES
        return new Result(new VoxelModel(res, vox), palette, name);
    }

    private static final int MERGE_DIST = 52;
    private static final double MIN_SHARE = 0.03;

    private static int mergeClose(int[] centres, int k, Map<Integer, Integer> counts, double minShare, int mergeDist) {
        long total = 0;
        for (int n : counts.values()) {
            total += n;
        }
        while (k > 1) {
            long[] size = new long[k];
            for (Map.Entry<Integer, Integer> e : counts.entrySet()) {
                size[nearest(centres, k, e.getKey())] += e.getValue();
            }
            // drop an empty or tiny cluster first
            int drop = -1;
            for (int i = 0; i < k; i++) {
                if (size[i] < total * minShare && (drop < 0 || size[i] < size[drop])) {
                    drop = i;
                }
            }
            if (drop >= 0) {
                centres[drop] = centres[k - 1];
                k--;
                continue;
            }
            // otherwise merge the closest pair if they're near-identical shades
            int a = -1, b = -1;
            long best = (long) mergeDist * mergeDist;
            for (int i = 0; i < k; i++) {
                for (int j = i + 1; j < k; j++) {
                    long d = dist(centres[i], centres[j]);
                    if (d < best) {
                        best = d;
                        a = i;
                        b = j;
                    }
                }
            }
            if (a < 0) {
                break;
            }
            long na = Math.max(1, size[a]), nb = Math.max(1, size[b]), n = na + nb;
            int ca = centres[a], cb = centres[b];
            int r = (int) ((((ca >> 16) & 0xFF) * na + ((cb >> 16) & 0xFF) * nb) / n);
            int g = (int) ((((ca >> 8) & 0xFF) * na + ((cb >> 8) & 0xFF) * nb) / n);
            int bl = (int) (((ca & 0xFF) * na + (cb & 0xFF) * nb) / n);
            centres[a] = (r << 16) | (g << 8) | bl;
            centres[b] = centres[k - 1];
            k--;
        }
        return k;
    }

    private static int nearest(int[] centres, int k, int c) {
        int best = 0;
        long bestD = Long.MAX_VALUE;
        for (int i = 0; i < k; i++) {
            long d = dist(centres[i], c);
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }

    private static long dist(int a, int b) {
        int dr = ((a >> 16) & 0xFF) - ((b >> 16) & 0xFF), dg = ((a >> 8) & 0xFF) - ((b >> 8) & 0xFF), db = (a & 0xFF) - (b & 0xFF);
        return (long) dr * dr + (long) dg * dg + (long) db * db;
    }

    // ================================================================== textures

    @Nullable
    private static NativeImage loadSprite(TextureAtlasSprite sprite) {
        ResourceLocation n = sprite.contents().name();
        return loadTexture(ResourceLocation.fromNamespaceAndPath(n.getNamespace(), "textures/" + n.getPath() + ".png"));
    }

    @Nullable
    private static NativeImage loadTexture(ResourceLocation location) {
        try {
            Optional<Resource> res = Minecraft.getInstance().getResourceManager().getResource(location);
            if (res.isEmpty()) {
                return downloadTexture(location); // e.g. a player's skin
            }
            try (InputStream in = res.get().open()) {
                return NativeImage.read(in);
            }
        } catch (Exception ex) {
            PrintCraft.LOGGER.debug("Could not read texture {}", location, ex);
            return null;
        }
    }

    /** Reads a texture that only exists on the GPU (downloaded player skins). Render thread only. */
    @Nullable
    private static NativeImage downloadTexture(ResourceLocation location) {
        try {
            net.minecraft.client.renderer.texture.AbstractTexture tex = Minecraft.getInstance().getTextureManager()
                    .getTexture(location);
            com.mojang.blaze3d.systems.RenderSystem.bindTexture(tex.getId());
            int w = com.mojang.blaze3d.platform.GlStateManager._getTexLevelParameter(
                    org.lwjgl.opengl.GL11.GL_TEXTURE_2D, 0, org.lwjgl.opengl.GL11.GL_TEXTURE_WIDTH);
            int h = com.mojang.blaze3d.platform.GlStateManager._getTexLevelParameter(
                    org.lwjgl.opengl.GL11.GL_TEXTURE_2D, 0, org.lwjgl.opengl.GL11.GL_TEXTURE_HEIGHT);
            if (w <= 0 || h <= 0 || w > 1024 || h > 1024) {
                return null;
            }
            NativeImage img = new NativeImage(w, h, false);
            img.downloadTexture(0, false);
            return img;
        } catch (Exception ex) {
            PrintCraft.LOGGER.debug("Could not download texture {}", location, ex);
            return null;
        }
    }

    private static int averageColor(NativeImage img) {
        long r = 0, g = 0, b = 0, n = 0;
        int frame = img.getWidth();
        for (int y = 0; y < Math.min(frame, img.getHeight()); y++) {
            for (int x = 0; x < frame; x++) {
                int c = argb(img.getPixelRGBA(x, y));
                if ((c >>> 24) < 40) {
                    continue;
                }
                r += (c >> 16) & 0xFF;
                g += (c >> 8) & 0xFF;
                b += c & 0xFF;
                n++;
            }
        }
        return n == 0 ? 0x9A9A9A : (int) ((r / n) << 16 | (g / n) << 8 | (b / n));
    }

    /** Tint the game applies to an item's first layer, or -1 for none. */
    private static int itemTint(ItemStack stack) {
        net.minecraft.world.item.component.DyedItemColor dyed = stack.get(net.minecraft.core.component.DataComponents.DYED_COLOR);
        if (dyed != null) {
            return dyed.rgb() & 0xFFFFFF;
        }
        if (stack.getItem() instanceof net.minecraft.world.item.SpawnEggItem egg) {
            return egg.getColor(0) & 0xFFFFFF;
        }
        net.minecraft.world.item.alchemy.PotionContents potion = stack.get(net.minecraft.core.component.DataComponents.POTION_CONTENTS);
        if (potion != null) {
            return potion.getColor() & 0xFFFFFF;
        }
        return -1;
    }

    /** Multiplies a texture colour by a tint (-1 = no tint), like the game does for grass or dyed items. */
    private static int tinted(int rgb, int tint) {
        if (tint == -1) {
            return rgb;
        }
        int r = ((rgb >> 16) & 0xFF) * ((tint >> 16) & 0xFF) / 255;
        int g = ((rgb >> 8) & 0xFF) * ((tint >> 8) & 0xFF) / 255;
        int b = (rgb & 0xFF) * (tint & 0xFF) / 255;
        return (r << 16) | (g << 8) | b;
    }

    /** NativeImage stores ABGR; convert to ARGB. */
    private static int argb(int abgr) {
        int a = (abgr >>> 24) & 0xFF, b = (abgr >> 16) & 0xFF, g = (abgr >> 8) & 0xFF, r = abgr & 0xFF;
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(RES - 1, v));
    }

    private static int clampTo(int v, int size) {
        return Math.max(0, Math.min(size - 1, v));
    }
}
