package com.evoled.printcraft.client.screen;

import com.evoled.printcraft.client.ClientUploader;
import com.evoled.printcraft.client.ModelMesh;
import com.evoled.printcraft.client.ScanCapture;
import com.evoled.printcraft.common.block.AreaScannerBlockEntity;
import com.evoled.printcraft.common.block.ScanMarkerBlock;
import com.evoled.printcraft.common.block.ScannerBlockEntity;
import com.evoled.printcraft.common.menu.MachineMenus;
import com.evoled.printcraft.core.VoxelModel;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.List;

/**
 * The Area Scanner's console: a big live lidar view of the box between its two markers.
 * <pre>
 *  Area Scanner                                  ● LIVE  0.4s
 *  +------------------------------------------+  LINKS
 *  |                                          |  A ✓ 12, 64, -3
 *  |        live 3D view (drag to orbit,      |  B ✓ 20, 70, 5
 *  |        scroll to zoom), changed          |  [Auto-link][✕]
 *  |        voxels flash cyan                 |  DETAIL
 *  |                                          |  [1:1][2×][4×]
 *  +------------------------------------------+  LIVE RATE
 *  9×7×9 → 18³ · needs 0.4 mm   ■■■■■        |  [ Fast 0.5s ]
 *  312 blocks · 2 mobs · 4,120 vox  Δ+12 −3  |  Entities: ON
 *  [        Scan Area        ]  ⚡ ======     |  [media] → [out]
 *  status line
 * </pre>
 */
public class AreaScannerScreen extends AbstractContainerScreen<MachineMenus.AreaScannerMenu> {
    private static final int PX0 = 8, PY0 = 18, PX1 = 170, PY1 = 120;
    private static final int RX = 176, RW = 72;
    private static final int STAT1 = PY1 + 4, STAT2 = PY1 + 14, BTN_Y = PY1 + 26, STATUS_Y = BTN_Y + 18;
    private static final int[] DETAILS = {1, 2, 4};
    /** Live refresh period in ticks; 0 = paused. */
    private static final int[] RATES = {10, 20, 60, 0};
    private static final String[] RATE_KEYS = {"fast", "normal", "slow", "paused"};
    private static final int CYAN = 0xFF33E8FF, LIDAR_GREEN = 0xFF5CF29A;

    private static int detail = 2, rateIndex = 1;
    /** Entity HD: one mob or player from the area at 64 detail, life-size (for the Delta printers). */
    private static boolean hdMode;
    private int hdIndex;
    private int hdEntityId = -1;
    private String hdName = "";
    private int hdCount;
    private int hdScale;
    private Button areaTab, hdTab, prevButton, nextButton;

    @Nullable
    private ScanCapture.Result preview;
    @Nullable
    private ModelMesh mesh, flashMesh;
    private long flashUntil;
    @Nullable
    private BlockPos[] area;
    private int refresh;
    private long lastUpdate;
    private int blocks, mobs, added, removed, recoloured;
    /** Skip the change flash on the next rescan (new detail or new links). */
    private boolean firstScan = true;
    /** Rescan on the next tick, even when paused (opening the screen, the refresh button). */
    private boolean forceScan = true;
    /** Paused and something changed (detail, links) since the frozen snapshot. */
    private boolean stale;
    private String status = "";

    private float yaw = 30, pitch = 22, zoom = 1f;
    private boolean dragging;

    private final Button[] detailButtons = new Button[DETAILS.length];
    private Button rateButton, scanButton, clearButton;

    public AreaScannerScreen(MachineMenus.AreaScannerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = MachineMenus.AreaScannerMenu.WIDTH;
        imageHeight = MachineMenus.AreaScannerMenu.INV_Y + 82;
    }

    @Override
    protected void init() {
        super.init();
        int x = leftPos, y = topPos;
        addRenderableWidget(Button.builder(Component.translatable("printcraft.area.auto_link"),
                        b -> click(MachineMenus.AreaScannerMenu.BTN_AUTO_LINK))
                .bounds(x + RX, y + 50, RW - 16, 12)
                .tooltip(Tooltip.create(Component.translatable("printcraft.area.auto_link_tip"))).build());
        clearButton = addRenderableWidget(Button.builder(Component.literal("✕"),
                        b -> click(MachineMenus.AreaScannerMenu.BTN_CLEAR_LINKS))
                .bounds(x + RX + RW - 14, y + 50, 14, 12)
                .tooltip(Tooltip.create(Component.translatable("printcraft.area.clear_tip"))).build());
        for (int i = 0; i < DETAILS.length; i++) {
            int d = DETAILS[i];
            detailButtons[i] = addRenderableWidget(Button.builder(Component.literal(d == 1 ? "1:1" : d + "×"), b -> {
                        detail = d;
                        changed();
                        updateButtons();
                    }).bounds(x + RX + i * 24, y + 77, 23, 12)
                    .tooltip(Tooltip.create(Component.translatable("printcraft.scan.detail_" + d))).build());
        }
        rateButton = addRenderableWidget(Button.builder(rateLabel(), b -> {
                    float spin = ((Util.getMillis() % 1_000_000L) / 1000f) * 6f;
                    boolean wasPaused = RATES[rateIndex] == 0;
                    rateIndex = (rateIndex + 1) % RATES.length;
                    boolean nowPaused = RATES[rateIndex] == 0;
                    if (nowPaused && !wasPaused) {
                        yaw += spin; // keep the view exactly where it is when freezing
                    } else if (wasPaused && !nowPaused) {
                        yaw -= spin;
                        firstScan = firstScan || stale;
                    }
                    b.setMessage(rateLabel());
                    refresh = Math.min(refresh, 1);
                }).bounds(x + RX, y + 104, RW - 16, 12)
                .tooltip(Tooltip.create(Component.translatable("printcraft.area.rate_tip"))).build());
        addRenderableWidget(Button.builder(Component.literal("\u21BB"), b -> {
                    forceScan = true;
                    firstScan = stale || firstScan;
                }).bounds(x + RX + RW - 14, y + 104, 14, 12)
                .tooltip(Tooltip.create(Component.translatable("printcraft.area.refresh_tip"))).build());
        scanButton = addRenderableWidget(Button.builder(Component.translatable("printcraft.scan.go_area"), b -> scan())
                .bounds(x + PX0, y + BTN_Y, 96, 14).build());
        // mode tabs in the title bar
        areaTab = addRenderableWidget(Button.builder(Component.translatable("printcraft.area.tab_area"), b -> setHd(false))
                .bounds(x + 74, y + 3, 34, 11)
                .tooltip(Tooltip.create(Component.translatable("printcraft.area.tab_area_tip"))).build());
        hdTab = addRenderableWidget(Button.builder(Component.translatable("printcraft.area.tab_hd"), b -> setHd(true))
                .bounds(x + 110, y + 3, 56, 11)
                .tooltip(Tooltip.create(Component.translatable(menu.hasEntityUpgrade() ? "printcraft.area.tab_hd_tip"
                        : "printcraft.area.tab_hd_locked"))).build());
        // entity picker (HD mode), in place of the detail buttons
        prevButton = addRenderableWidget(Button.builder(Component.literal("\u25C0"), b -> pick(-1))
                .bounds(x + RX, y + 77, 14, 12).build());
        nextButton = addRenderableWidget(Button.builder(Component.literal("\u25B6"), b -> pick(1))
                .bounds(x + RX + RW - 14, y + 77, 14, 12).build());
        updateButtons();
    }

    private void setHd(boolean hd) {
        if (hd == hdMode) {
            return;
        }
        hdMode = hd;
        preview = null;
        mesh = null;
        flashMesh = null;
        forceScan = true;
        firstScan = true;
        stale = false;
        updateButtons();
    }

    private void pick(int dir) {
        hdIndex += dir;
        hdEntityId = -1;
        forceScan = true;
        firstScan = true;
    }

    private Component rateLabel() {
        return Component.translatable("printcraft.area.rate_" + RATE_KEYS[rateIndex]);
    }

    private void click(int id) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
            changed();
            refresh = 3; // re-read the links once the server has applied them
        }
    }

    private void updateButtons() {
        boolean hdOk = menu.hasEntityUpgrade();
        if (hdMode && !hdOk) {
            hdMode = false;
        }
        for (int i = 0; i < DETAILS.length; i++) {
            detailButtons[i].visible = !hdMode;
            detailButtons[i].active = detail != DETAILS[i];
        }
        prevButton.visible = nextButton.visible = hdMode;
        prevButton.active = nextButton.active = hdCount > 1;
        areaTab.active = hdMode;
        hdTab.active = !hdMode && hdOk;
        scanButton.setMessage(Component.translatable(hdMode ? "printcraft.area.go_hd" : "printcraft.scan.go_area"));
        AreaScannerBlockEntity be = scanner();
        clearButton.active = be != null && !be.markers().isEmpty();
        scanButton.active = preview != null && menu.scanTicks() == 0;
    }

    @Nullable
    private AreaScannerBlockEntity scanner() {
        if (minecraft == null || minecraft.level == null) {
            return null;
        }
        return minecraft.level.getBlockEntity(menu.scannerPos()) instanceof AreaScannerBlockEntity a ? a : null;
    }

    // ================================================================== live scanning

    /** Detail or links changed: live mode picks it up next tick; paused mode just marks the view stale. */
    private void changed() {
        firstScan = true;
        if (RATES[rateIndex] > 0) {
            refresh = Math.min(refresh, 1);
        } else {
            stale = true;
        }
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        int rate = RATES[rateIndex];
        if (forceScan) {
            forceScan = false;
            refresh = rate > 0 ? rate : 20;
            rescan();
        } else if (--refresh <= 0) {
            if (rate > 0) {
                refresh = hdMode ? Math.max(20, rate) : rate;
                rescan();
            } else {
                // paused: the view stays frozen; only notice that the links moved
                refresh = 20;
                AreaScannerBlockEntity be = scanner();
                BlockPos[] now = be == null ? null : be.area();
                if (!java.util.Arrays.equals(now, area)) {
                    stale = true;
                }
            }
        }
        updateButtons();
    }

    private void rescan() {
        AreaScannerBlockEntity be = scanner();
        Level level = minecraft.level;
        area = be == null ? null : be.area();
        if (area == null || level == null) {
            setPreview(null);
            return;
        }
        status = "";
        ScanCapture.Result r;
        if (hdMode) {
            r = captureHd(level);
        } else {
            r = ScanCapture.captureArea(level, area[0], area[1], detail,
                    p -> level.getBlockEntity(p) instanceof ScanMarkerBlock.Entity || p.equals(menu.scannerPos()),
                    menu.hasEntityUpgrade());
            if (r == null) {
                status = Component.translatable("printcraft.scan.area_too_big", ScanCapture.maxSide(detail)).getString();
            }
        }
        countWorld(level);
        diff(preview, r);
        setPreview(r);
        lastUpdate = Util.getMillis();
        firstScan = false;
        stale = false;
    }

    /** The chosen mob or player in the box, captured life-size at 64 detail. */
    @Nullable
    private ScanCapture.Result captureHd(Level level) {
        int minX = Math.min(area[0].getX(), area[1].getX()), maxX = Math.max(area[0].getX(), area[1].getX());
        int minY = Math.min(area[0].getY(), area[1].getY()), maxY = Math.max(area[0].getY(), area[1].getY());
        int minZ = Math.min(area[0].getZ(), area[1].getZ()), maxZ = Math.max(area[0].getZ(), area[1].getZ());
        List<LivingEntity> list = new java.util.ArrayList<>(level.getEntitiesOfClass(LivingEntity.class,
                new AABB(minX, minY, minZ, maxX + 1, maxY + 1, maxZ + 1), LivingEntity::isAlive));
        list.sort(java.util.Comparator.comparingInt(LivingEntity::getId)); // stable order for the arrows
        hdCount = list.size();
        if (list.isEmpty()) {
            hdName = "";
            hdEntityId = -1;
            status = Component.translatable("printcraft.area.hd_none").getString();
            return null;
        }
        LivingEntity target = null;
        if (hdEntityId >= 0) {
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i).getId() == hdEntityId) {
                    target = list.get(i);
                    hdIndex = i;
                }
            }
        }
        if (target == null) {
            hdIndex = Math.floorMod(hdIndex, list.size());
            target = list.get(hdIndex);
        }
        hdEntityId = target.getId();
        hdName = target.getName().getString();
        ScanCapture.Result r = ScanCapture.captureEntityHD(target);
        hdScale = 1;
        if (r != null) {
            try {
                for (String kv : r.extra().split(";")) {
                    if (kv.startsWith("scale=")) {
                        hdScale = Integer.parseInt(kv.substring(6));
                    }
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return r;
    }

    /** Counts solid blocks and living things inside the box, for the stats line. */
    private void countWorld(Level level) {
        int minX = Math.min(area[0].getX(), area[1].getX()), maxX = Math.max(area[0].getX(), area[1].getX());
        int minY = Math.min(area[0].getY(), area[1].getY()), maxY = Math.max(area[0].getY(), area[1].getY());
        int minZ = Math.min(area[0].getZ(), area[1].getZ()), maxZ = Math.max(area[0].getZ(), area[1].getZ());
        int n = 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        if ((long) (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1) <= 64 * 64 * 64) {
            for (int bx = minX; bx <= maxX; bx++) {
                for (int by = minY; by <= maxY; by++) {
                    for (int bz = minZ; bz <= maxZ; bz++) {
                        p.set(bx, by, bz);
                        if (!level.getBlockState(p).isAir() && !(level.getBlockEntity(p) instanceof ScanMarkerBlock.Entity)) {
                            n++;
                        }
                    }
                }
            }
        }
        blocks = n;
        AABB box = new AABB(minX, minY, minZ, maxX + 1, maxY + 1, maxZ + 1);
        List<LivingEntity> living = level.getEntitiesOfClass(LivingEntity.class, box, LivingEntity::isAlive);
        mobs = living.size();
    }

    /** What changed since the last refresh; changed voxels flash cyan in the view. */
    private void diff(@Nullable ScanCapture.Result before, @Nullable ScanCapture.Result after) {
        added = removed = recoloured = 0;
        flashMesh = null;
        if (before == null || after == null || firstScan
                || before.model().resolution() != after.model().resolution()) {
            return;
        }
        byte[] a = before.model().raw(), b = after.model().raw();
        int res = after.model().resolution();
        byte[] changed = new byte[b.length];
        int any = 0;
        for (int i = 0; i < b.length; i++) {
            int va = a[i] & 0xFF, vb = b[i] & 0xFF;
            if (va == vb) {
                continue;
            }
            if (va == 0) {
                added++;
            } else if (vb == 0) {
                removed++;
            } else if (before.palette()[va - 1] != after.palette()[vb - 1]) {
                recoloured++;
            } else {
                continue; // same colour, different palette slot
            }
            changed[i] = 1;
            any++;
        }
        if (any > 0) {
            int[] pal = new int[8];
            java.util.Arrays.fill(pal, CYAN & 0xFFFFFF);
            flashMesh = ModelMesh.build(res, new VoxelModel(res, changed).raw(), pal, null, 0);
            flashUntil = Util.getMillis() + 700;
        }
    }

    private void setPreview(@Nullable ScanCapture.Result r) {
        preview = r;
        if (r == null) {
            mesh = null;
            flashMesh = null;
            return;
        }
        int[] pal = r.palette().clone();
        for (int i = 0; i < pal.length; i++) {
            if (pal[i] < 0) {
                pal[i] = ModelMesh.DEFAULT_COLOR;
            }
        }
        mesh = ModelMesh.build(r.model().resolution(), r.model().raw(), pal, null, 0);
    }

    private boolean enoughPower() {
        return menu.energyPermille() * 40L >= (long) ScannerBlockEntity.ENERGY_PER_TICK * ScannerBlockEntity.SCAN_TICKS;
    }

    private void scan() {
        if (preview == null) {
            return;
        }
        if (!enoughPower()) {
            status = Component.translatable("printcraft.scan.no_power").getString();
            return;
        }
        String kind = hdMode ? "kind=hd" : "kind=area";
        ClientUploader.sendScan(preview.model(), menu.containerId, preview.name(), preview.palette(),
                preview.extra().isEmpty() ? kind : preview.extra() + ";" + kind);
        status = Component.translatable("printcraft.scan.started", preview.name()).getString();
    }

    /** The nozzle a model of this detail needs, e.g. "0.2 mm". */
    private static String nozzleFor(int res) {
        com.evoled.printcraft.common.item.NozzleItem.Size[] sizes = com.evoled.printcraft.common.item.NozzleItem.Size.values();
        for (int i = sizes.length - 1; i >= 0; i--) {
            if (sizes[i].resolution >= res) {
                return sizes[i].label();
            }
        }
        return "0.2 mm";
    }

    // ================================================================== drawing

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        g.fill(x, y, x + imageWidth, y + imageHeight, Ui.BORDER);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + imageHeight - 1, 0xFF15181C);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + 3, LIDAR_GREEN);
        // right-hand panel
        g.fill(x + RX - 3, y + 15, x + imageWidth - 4, y + STATUS_Y + 10, 0xFF1D2126);

        // the lidar view: dark glass with a polar grid
        g.fill(x + PX0 - 1, y + PY0 - 1, x + PX1 + 1, y + PY1 + 1, 0xFF2E5A44);
        g.fill(x + PX0, y + PY0, x + PX1, y + PY1, 0xFF070B0A);
        for (int gx = PX0 + 9; gx < PX1; gx += 9) {
            g.fill(x + gx, y + PY0, x + gx + 1, y + PY1, 0x0E5CF29A);
        }
        for (int gy = PY0 + 9; gy < PY1; gy += 9) {
            g.fill(x + PX0, y + gy, x + PX1, y + gy + 1, 0x0E5CF29A);
        }
        renderPreview(g);
        // sweep line: a constant scan pass over the view, faster while scanning for real
        long now = Util.getMillis();
        float period = menu.scanTicks() > 0 ? 600f : 2400f;
        float f = (now % (long) period) / period;
        int sx = x + PX0 + (int) ((PX1 - PX0) * f);
        if (RATES[rateIndex] > 0 || menu.scanTicks() > 0) {
            g.fill(sx - 6, y + PY0, sx, y + PY1, 0x185CF29A);
            g.fill(sx, y + PY0, sx + 1, y + PY1, 0x905CF29A);
        }
        // corner brackets
        int c = 0xFF5CF29A;
        bracket(g, x + PX0 + 2, y + PY0 + 2, 1, 1, c);
        bracket(g, x + PX1 - 3, y + PY0 + 2, -1, 1, c);
        bracket(g, x + PX0 + 2, y + PY1 - 3, 1, -1, c);
        bracket(g, x + PX1 - 3, y + PY1 - 3, -1, -1, c);

        // slots
        for (Slot slot : menu.slots) {
            if (slot.isActive()) {
                Ui.slot(g, x + slot.x, y + slot.y);
            }
        }
        // power bar next to the Scan button
        Ui.bar(g, x + PX0 + 110, y + BTN_Y + 5, x + PX1, y + BTN_Y + 9, menu.energyPermille() / 1000f,
                enoughPower() ? 0xFF41C76B : 0xFFE0A030);
    }

    private static void bracket(GuiGraphics g, int x, int y, int dx, int dy, int color) {
        g.fill(Math.min(x, x + dx * 6), y, Math.max(x, x + dx * 6) + 1, y + 1, color);
        g.fill(x, Math.min(y, y + dy * 6), x + 1, Math.max(y, y + dy * 6) + 1, color);
    }

    private void renderPreview(GuiGraphics g) {
        if (mesh == null || preview == null) {
            return;
        }
        int x0 = leftPos + PX0, y0 = topPos + PY0, x1 = leftPos + PX1, y1 = topPos + PY1;
        float time = (Util.getMillis() % 1_000_000L) / 1000f;
        boolean paused = RATES[rateIndex] == 0;
        float shownYaw = dragging || paused ? yaw : yaw + time * 6f; // slow turntable unless held or paused
        float size = Math.min(x1 - x0, y1 - y0) * 0.62f * zoom;
        Matrix4f m = new Matrix4f()
                .translate((x0 + x1) / 2f, (y0 + y1) / 2f + 4, 250)
                .scale(size, -size, size)
                .rotateX((float) Math.toRadians(pitch))
                .rotateY((float) Math.toRadians(shownYaw))
                .translate(-0.5f, -0.5f, -0.5f);
        g.enableScissor(x0, y0, x1, y1);
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.mulPose(m);
        Lighting.setupFor3DItems();
        MultiBufferSource.BufferSource buffers = g.bufferSource();
        VertexConsumer vc = buffers.getBuffer(ModelMesh.renderType());
        ModelMesh.box(pose.last(), vc, -0.04f, -0.025f, -0.04f, 1.04f, 0f, 1.04f, 0x16301F, LightTexture.FULL_BRIGHT,
                OverlayTexture.NO_OVERLAY);
        mesh.render(pose.last(), vc, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        if (flashMesh != null && Util.getMillis() < flashUntil) {
            // changed voxels, drawn a hair larger so they sit over the model
            pose.pushPose();
            pose.translate(0.5f, 0.5f, 0.5f);
            pose.scale(1.004f, 1.004f, 1.004f);
            pose.translate(-0.5f, -0.5f, -0.5f);
            flashMesh.render(pose.last(), vc, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
        g.flush();
        pose.popPose();
        g.disableScissor();
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, 8, 6, Ui.TEXT, false);

        // live indicator
        int rate = RATES[rateIndex];
        String live;
        int liveCol;
        if (rate == 0) {
            live = Component.translatable(stale ? "printcraft.area.paused_stale" : "printcraft.area.paused").getString();
            liveCol = stale ? Ui.WARN : Ui.DIM;
        } else {
            long ago = lastUpdate == 0 ? 0 : Util.getMillis() - lastUpdate;
            live = "● " + Component.translatable("printcraft.area.live").getString()
                    + String.format(java.util.Locale.ROOT, "  %.1fs", ago / 1000f);
            liveCol = (Util.getMillis() / 500) % 2 == 0 ? 0xFFFF5A4F : 0xFFB03A33;
        }
        g.drawString(font, live, imageWidth - 7 - font.width(live), 6, liveCol, false);

        AreaScannerBlockEntity be = scanner();
        List<BlockPos> markers = be == null ? List.of() : be.markers();

        // ---- right panel
        g.drawString(font, Component.translatable("printcraft.area.links"), RX, 18, LIDAR_GREEN, false);
        for (int i = 0; i < 2; i++) {
            String label = (i == 0 ? "A " : "B ");
            boolean ok = i < markers.size() && minecraft.level.getBlockEntity(markers.get(i)) instanceof ScanMarkerBlock.Entity;
            String text = i < markers.size()
                    ? label + (ok ? "✔ " : "✖ ") + markers.get(i).getX() + "," + markers.get(i).getY() + "," + markers.get(i).getZ()
                    : label + "— " + Component.translatable("printcraft.area.unlinked").getString();
            g.drawString(font, font.plainSubstrByWidth(text, RW), RX, 29 + i * 10, ok ? Ui.GOOD : i < markers.size() ? Ui.BAD : Ui.DIM,
                    false);
        }
        if (hdMode) {
            g.drawString(font, Component.translatable("printcraft.area.entity"), RX, 67, LIDAR_GREEN, false);
            String who = hdName.isEmpty() ? "\u2014" : hdName;
            who = font.plainSubstrByWidth(who, RW - 32);
            g.drawString(font, who, RX + RW / 2 - font.width(who) / 2, 79, hdName.isEmpty() ? Ui.DIM : Ui.TEXT, false);
        } else {
            g.drawString(font, Component.translatable("printcraft.area.detail"), RX, 67, LIDAR_GREEN, false);
        }
        g.drawString(font, Component.translatable("printcraft.area.rate"), RX, 94, LIDAR_GREEN, false);
        boolean ents = menu.hasEntityUpgrade();
        g.drawString(font, Component.translatable(ents ? "printcraft.area.entities_on" : "printcraft.area.entities_off"), RX, 121,
                ents ? Ui.GOOD : Ui.DIM, false);
        int sy = MachineMenus.AreaScannerMenu.MEDIA_Y + 5;
        g.drawString(font, "→", (MachineMenus.AreaScannerMenu.MEDIA_X + MachineMenus.AreaScannerMenu.OUT_X + 16) / 2 - 3, sy,
                Ui.DIM, false);

        // ---- stats under the view
        if (area != null && hdMode) {
            if (preview != null) {
                String need = Component.translatable(hdScale >= 3 ? "printcraft.area.hd_needs_xl" : hdScale == 2
                        ? "printcraft.area.hd_needs_delta" : "printcraft.area.hd_needs_any", hdScale).getString();
                g.drawString(font, font.plainSubstrByWidth(need, PX1 - PX0 - 40), PX0, STAT1, 0xFFFFD27F, false);
                int px = PX1;
                for (int i = preview.palette().length - 1; i >= 0; i--) {
                    int col = preview.palette()[i];
                    if (col < 0) {
                        continue;
                    }
                    px -= 8;
                    g.fill(px, STAT1, px + 7, STAT1 + 7, Ui.BORDER);
                    g.fill(px + 1, STAT1 + 1, px + 6, STAT1 + 6, 0xFF000000 | col);
                }
                String counts = Component.translatable("printcraft.area.hd_counts", hdIndex + 1, hdCount,
                        preview.model().filledCount()).getString();
                g.drawString(font, counts, PX0, STAT2, Ui.DIM, false);
            } else {
                g.drawString(font, Component.translatable("printcraft.area.hd_none"), PX0, STAT1, Ui.WARN, false);
            }
        } else if (area != null) {
            int dx = Math.abs(area[0].getX() - area[1].getX()) + 1, dy = Math.abs(area[0].getY() - area[1].getY()) + 1,
                    dz = Math.abs(area[0].getZ() - area[1].getZ()) + 1;
            String size = dx + "×" + dy + "×" + dz;
            if (preview != null) {
                int res = preview.model().resolution();
                size += " → " + res + "³ · " + nozzleFor(res);
            }
            g.drawString(font, size, PX0, STAT1, preview != null ? Ui.TEXT : Ui.WARN, false);
            if (preview != null) {
                int px = PX1;
                for (int i = preview.palette().length - 1; i >= 0; i--) {
                    int col = preview.palette()[i];
                    if (col < 0) {
                        continue;
                    }
                    px -= 8;
                    g.fill(px, STAT1, px + 7, STAT1 + 7, Ui.BORDER);
                    g.fill(px + 1, STAT1 + 1, px + 6, STAT1 + 6, 0xFF000000 | col);
                }
                String counts = Component.translatable("printcraft.area.counts", blocks, mobs,
                        preview.model().filledCount()).getString();
                g.drawString(font, counts, PX0, STAT2, Ui.DIM, false);
                if (added + removed + recoloured > 0 && Util.getMillis() - lastUpdate < 4000) {
                    String delta = "Δ +" + added + " −" + removed + (recoloured > 0 ? " ~" + recoloured : "");
                    g.drawString(font, delta, PX1 - font.width(delta), STAT2, CYAN, false);
                }
            }
        } else {
            g.drawString(font, Component.translatable("printcraft.area.how_to_link"), PX0, STAT1, Ui.WARN, false);
            g.drawString(font, Component.translatable("printcraft.area.how_to_link2"), PX0, STAT2, Ui.DIM, false);
        }

        // ---- status line
        String line;
        int color = Ui.DIM;
        if (menu.scanTicks() > 0) {
            line = Component.translatable("printcraft.scan.scanning",
                    100 - menu.scanTicks() * 100 / ScannerBlockEntity.SCAN_TICKS).getString();
            color = CYAN;
        } else if (!status.isEmpty()) {
            line = status;
            color = Ui.WARN;
        } else if (be != null && !be.message().isEmpty()) {
            line = be.message();
            color = be.message().startsWith("Saved") || be.message().contains("inked") ? 0xFF8FE0A8 : 0xFFE0A030;
        } else {
            boolean cc = ScannerBlockEntity.floppyWriter != null;
            ItemStack media = menu.getSlot(ScannerBlockEntity.SLOT_MEDIA).getItem();
            line = Component.translatable(media.isEmpty() ? (cc ? "printcraft.scan.to_floppy_new" : "printcraft.scan.to_drive_new")
                    : (cc && ScannerBlockEntity.floppyWriter.accepts(media) ? "printcraft.scan.to_floppy"
                    : "printcraft.scan.to_drive")).getString();
        }
        g.drawString(font, font.plainSubstrByWidth(line, imageWidth - 16), PX0, STATUS_Y, color, false);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
        if (scanner() != null && mouseX >= leftPos + 4 && mouseX < leftPos + 70 && mouseY >= topPos + 2 && mouseY < topPos + 15) {
            g.renderTooltip(font, Component.literal(scanner().device().label()), mouseX, mouseY); // its network identity
        }
        if (hoveredSlot != null && !hoveredSlot.hasItem() && hoveredSlot.container != playerInventory()) {
            String key = hoveredSlot.getContainerSlot() == ScannerBlockEntity.SLOT_MEDIA
                    ? (ScannerBlockEntity.floppyWriter != null ? "printcraft.scan.slot_media_cc" : "printcraft.scan.slot_media")
                    : "printcraft.scan.slot_out";
            g.renderTooltip(font, font.split(Component.translatable(key), 160), mouseX, mouseY);
        }
        if (inView(mouseX, mouseY) && preview != null && !dragging) {
            g.renderTooltip(font, font.split(Component.translatable("printcraft.area.view_tip"), 150), mouseX, mouseY);
        }
    }

    private net.minecraft.world.Container playerInventory() {
        return minecraft != null && minecraft.player != null ? minecraft.player.getInventory() : null;
    }

    private boolean inView(double mx, double my) {
        return mx >= leftPos + PX0 && mx < leftPos + PX1 && my >= topPos + PY0 && my < topPos + PY1;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (preview != null && inView(mx, my)) {
            if (button == 1) { // right-click: reset the view
                yaw = 30;
                pitch = 22;
                zoom = 1f;
                return true;
            }
            if (RATES[rateIndex] > 0) {
                yaw += ((Util.getMillis() % 1_000_000L) / 1000f) * 6f; // freeze the turntable where it is
            }
            dragging = true;
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging) {
            yaw += (float) dx * 1.5f;
            pitch = Math.max(-80f, Math.min(80f, pitch + (float) dy * 1.2f));
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (dragging) {
            if (RATES[rateIndex] > 0) {
                yaw -= ((Util.getMillis() % 1_000_000L) / 1000f) * 6f; // resume turning from here
            }
            dragging = false;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (inView(mx, my)) {
            zoom = Math.max(0.5f, Math.min(4f, zoom * (sy > 0 ? 1.15f : 1 / 1.15f)));
            return true;
        }
        return super.mouseScrolled(mx, my, sx, sy);
    }
}
