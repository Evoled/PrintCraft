package com.evoled.printcraft.client.screen;

import com.evoled.printcraft.client.ClientUploader;
import com.evoled.printcraft.client.ModelMesh;
import com.evoled.printcraft.client.ScanCapture;
import com.evoled.printcraft.common.block.ScannerBlockEntity;
import com.evoled.printcraft.common.menu.MachineMenus;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.Comparator;
import java.util.List;

/**
 * 3D scanner screen.
 * <pre>
 *  3D Scanner                         Redstone Dust
 *  [scan]  +--------------------------------------+
 *          |                                      |
 *  [media] |          live 3D preview             |
 *     v    |                                      |
 *  [out]   +--------------------------------------+
 *          ■ ■ ■ colours                  128 vox
 *          [Item] [Mob]        [    Scan    ]
 *          power ===========                 42%
 *          status line
 * </pre>
 */
public class ScannerScreen extends AbstractContainerScreen<MachineMenus.ScannerMenu> {
    private static final int PX0 = 32, PY0 = 18, PX1 = 170, PY1 = 104;
    private static final int INFO_Y = PY1 + 3;
    private static final int BTN_Y = PY1 + 15;
    private static final int POWER_Y = BTN_Y + 17;

    @Nullable
    private ScanCapture.Result preview;
    @Nullable
    private ModelMesh mesh;
    private ItemStack previewStack = ItemStack.EMPTY;
    private int previewEntity = -1;
    private boolean mobMode;
    /** Area mode: scan everything between two Scan Markers. */
    private boolean areaMode;
    /** Area detail: voxels per block edge (1 = full size). */
    private int detail = 2;
    @Nullable
    private BlockPos[] area;
    private Button areaButton;
    private final Button[] detailButtons = new Button[3];
    private static final int[] DETAILS = {1, 2, 4};
    private int refresh;
    /** Manual rotation from dragging, added on top of the gentle automatic sway. */
    private float yawOffset;
    private boolean dragging;
    private String status = "";

    private Button itemButton;
    private Button mobButton;
    private Button scanButton;

    public ScannerScreen(MachineMenus.ScannerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 176;
        imageHeight = MachineMenus.ScannerMenu.INV_Y + 82;
        inventoryLabelY = MachineMenus.ScannerMenu.INV_Y - 11;
    }

    @Override
    protected void init() {
        super.init();
        int x = leftPos, y = topPos;
        // the Area Scanner only does areas; the desktop scanner does items/blocks on top, and mobs with the upgrade
        areaMode = menu.isArea();
        itemButton = addRenderableWidget(Button.builder(Component.translatable("printcraft.scan.item_mode"), b -> {
            mobMode = false;
            invalidate();
        }).bounds(x + PX0, y + BTN_Y, 36, 13)
                .tooltip(Tooltip.create(Component.translatable("printcraft.scan.item_tip"))).build());
        mobButton = addRenderableWidget(Button.builder(Component.translatable("printcraft.scan.mob_mode"), b -> {
            mobMode = true;
            invalidate();
        }).bounds(x + PX0 + 38, y + BTN_Y, 36, 13)
                .tooltip(Tooltip.create(Component.translatable(menu.hasEntityUpgrade() ? "printcraft.scan.mob_tip"
                        : "printcraft.scan.mob_locked"))).build());
        areaButton = itemButton; // kept for layout code paths; the Area Scanner hides the mode buttons
        int scanX = areaMode ? PX0 : PX0 + 76;
        scanButton = addRenderableWidget(Button.builder(Component.translatable(areaMode ? "printcraft.scan.go_area"
                        : "printcraft.scan.go"), b -> scan())
                .bounds(x + scanX, y + BTN_Y, PX1 - scanX, 13).build());
        for (int i = 0; i < DETAILS.length; i++) {
            int d = DETAILS[i];
            detailButtons[i] = addRenderableWidget(Button.builder(
                            Component.literal(d == 1 ? "1:1" : d + "\u00D7"), b -> {
                                detail = d;
                                invalidate();
                            }).bounds(x + PX0 + i * 23, y + INFO_Y - 2, 22, 11)
                    .tooltip(Tooltip.create(Component.translatable("printcraft.scan.detail_" + d))).build());
        }
        updateButtons();
    }

    private void invalidate() {
        preview = null;
        mesh = null;
        previewStack = ItemStack.EMPTY;
        previewEntity = -1;
        refresh = 0;
        yawOffset = 0;
        status = "";
        updateButtons();
    }

    private void updateButtons() {
        if (itemButton == null) {
            return;
        }
        itemButton.visible = !areaMode;
        mobButton.visible = !areaMode;
        itemButton.active = mobMode;
        mobButton.active = !mobMode && menu.hasEntityUpgrade();
        for (int i = 0; i < DETAILS.length; i++) {
            detailButtons[i].visible = areaMode;
            detailButtons[i].active = detail != DETAILS[i];
        }
        scanButton.active = preview != null && menu.scanTicks() == 0;
    }

    @Nullable
    private LivingEntity mobOnPlatform() {
        if (minecraft == null || minecraft.level == null) {
            return null;
        }
        BlockPos p = menu.scannerPos();
        AABB box = new AABB(p).expandTowards(0, 2.5, 0).inflate(0.2, 0, 0.2);
        List<LivingEntity> list = minecraft.level.getEntitiesOfClass(LivingEntity.class, box,
                LivingEntity::isAlive); // mobs and players (scan yourself or a friend)
        return list.stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(p.getCenter()))).orElse(null);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (areaMode) {
            if (--refresh <= 0) {
                refresh = 20; // live: rescan the area (blocks, mobs and players) every second
                area = findArea();
                status = "";
                if (area == null) {
                    setPreview(null);
                } else {
                    ScanCapture.Result r = ScanCapture.captureArea(minecraft.level, area[0], area[1], detail,
                            p -> minecraft.level.getBlockEntity(p) instanceof com.evoled.printcraft.common.block.ScanMarkerBlock.Entity
                                    || p.equals(menu.scannerPos()), true);
                    setPreview(r);
                    if (r == null) {
                        status = Component.translatable("printcraft.scan.area_too_big",
                                ScanCapture.maxSide(detail)).getString();
                    }
                }
            }
            updateButtons();
            return;
        }
        if (mobMode) {
            LivingEntity mob = mobOnPlatform();
            int id = mob == null ? -1 : mob.getId();
            // mobs move, so refresh the preview every second
            if (id != previewEntity || --refresh <= 0) {
                previewEntity = id;
                refresh = 20;
                setPreview(mob == null ? null : ScanCapture.captureEntity(mob));
            }
        } else {
            ItemStack target = menu.getSlot(0).getItem();
            if (!target.isEmpty()) {
                if (!ItemStack.isSameItemSameComponents(target, previewStack)) {
                    previewStack = target.copy();
                    setPreview(ScanCapture.captureItem(target));
                    status = "";
                }
            } else if (--refresh <= 0) {
                // nothing in the slot: scan the block sitting on top of the scanner (as placed, e.g. stairs facing)
                refresh = 20;
                previewStack = ItemStack.EMPTY;
                BlockPos above = menu.scannerPos().above();
                setPreview(minecraft.level.getBlockState(above).isAir() ? null
                        : ScanCapture.captureBlockInWorld(minecraft.level, above));
            }
        }
        updateButtons();
    }

    private void setPreview(@Nullable ScanCapture.Result r) {
        preview = r;
        mesh = r == null ? null : ModelMesh.build(r.model().resolution(), r.model().raw(), palette(r), null, 0);
    }

    /** The two Scan Markers nearest this scanner (within range): the area's corners, or null. */
    @Nullable
    private BlockPos[] findArea() {
        if (minecraft == null || minecraft.level == null) {
            return null;
        }
        if (minecraft.level.getBlockEntity(menu.scannerPos()) instanceof com.evoled.printcraft.common.block.AreaScannerBlockEntity a) {
            return a.area(); // its two linked markers
        }
        BlockPos here = menu.scannerPos();
        BlockPos first = null, second = null;
        double d1 = Double.MAX_VALUE, d2 = Double.MAX_VALUE;
        int range = com.evoled.printcraft.common.block.ScanMarkerBlock.RANGE;
        for (int cx = (here.getX() - range) >> 4; cx <= (here.getX() + range) >> 4; cx++) {
            for (int cz = (here.getZ() - range) >> 4; cz <= (here.getZ() + range) >> 4; cz++) {
                if (!minecraft.level.hasChunk(cx, cz)) {
                    continue;
                }
                for (net.minecraft.world.level.block.entity.BlockEntity be
                        : minecraft.level.getChunk(cx, cz).getBlockEntities().values()) {
                    if (!(be instanceof com.evoled.printcraft.common.block.ScanMarkerBlock.Entity)) {
                        continue;
                    }
                    double d = be.getBlockPos().distSqr(here);
                    if (d > (double) range * range) {
                        continue;
                    }
                    if (d < d1) {
                        second = first;
                        d2 = d1;
                        first = be.getBlockPos();
                        d1 = d;
                    } else if (d < d2) {
                        second = be.getBlockPos();
                        d2 = d;
                    }
                }
            }
        }
        return first == null || second == null ? null : new BlockPos[]{first, second};
    }

    /** The nozzle a model of this detail needs, e.g. "0.2 mm". */
    private static String nozzleFor(int res) {
        for (int i = com.evoled.printcraft.common.item.NozzleItem.Size.values().length - 1; i >= 0; i--) {
            com.evoled.printcraft.common.item.NozzleItem.Size sz = com.evoled.printcraft.common.item.NozzleItem.Size.values()[i];
            if (sz.resolution >= res) {
                return sz.label();
            }
        }
        return "0.2 mm";
    }

    private static int[] palette(ScanCapture.Result r) {
        int[] pal = r.palette().clone();
        for (int i = 0; i < pal.length; i++) {
            if (pal[i] < 0) {
                pal[i] = ModelMesh.DEFAULT_COLOR;
            }
        }
        return pal;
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
        String kind = areaMode ? "area" : mobMode ? "mob" : "item";
        ClientUploader.sendScan(preview.model(), menu.containerId, preview.name(), preview.palette(),
                preview.extra().isEmpty() ? "kind=" + kind : preview.extra() + ";kind=" + kind);
        status = Component.translatable("printcraft.scan.started", preview.name()).getString();
    }

    @Nullable
    private ScannerBlockEntity scanner() {
        if (minecraft == null || minecraft.level == null) {
            return null;
        }
        return minecraft.level.getBlockEntity(menu.scannerPos()) instanceof ScannerBlockEntity be ? be : null;
    }

    // ================================================================== drawing

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        g.fill(x, y, x + imageWidth, y + imageHeight, Ui.BORDER);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + imageHeight - 1, Ui.BG);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + 3, 0xFF33C9E8);

        // slot column with a little flow line: scan + media -> out
        g.fill(x + 16, y + 38, x + 18, y + 52, 0xFF2C3138);
        g.fill(x + 16, y + 70, x + 18, y + 85, 0xFF2C3138);
        g.fill(x + 14, y + 80, x + 20, y + 81, 0xFF2C3138);
        g.fill(x + 15, y + 81, x + 19, y + 82, 0xFF2C3138);
        g.fill(x + 16, y + 82, x + 18, y + 83, 0xFF2C3138);
        for (Slot slot : menu.slots) {
            Ui.slot(g, x + slot.x, y + slot.y);
        }
        drawGhosts(g);

        // preview window
        g.fill(x + PX0 - 1, y + PY0 - 1, x + PX1 + 1, y + PY1 + 1, Ui.BORDER);
        g.fill(x + PX0, y + PY0, x + PX1, y + PY1, 0xFF0D1116);
        for (int gx = PX0 + 10; gx < PX1; gx += 10) {
            g.fill(x + gx, y + PY0, x + gx + 1, y + PY1, 0x12FFFFFF);
        }
        for (int gy = PY0 + 10; gy < PY1; gy += 10) {
            g.fill(x + PX0, y + gy, x + PX1, y + gy + 1, 0x12FFFFFF);
        }
        renderPreview(g, partialTick);
        int ticks = menu.scanTicks();
        if (ticks > 0) {
            // laser line sweeping up the preview while the scan runs
            float f = 1f - ticks / (float) ScannerBlockEntity.SCAN_TICKS;
            int ly = y + PY1 - 2 - (int) ((PY1 - PY0 - 4) * f);
            g.fill(x + PX0, ly - 3, x + PX1, ly, 0x3033E8FF);
            g.fill(x + PX0, ly, x + PX1, ly + 1, 0xFF33E8FF);
        }

        // power bar
        int bx0 = x + PX0 + 12, bx1 = x + PX1 - 26;
        Ui.bar(g, bx0, y + POWER_Y + 2, bx1, y + POWER_Y + 6, menu.energyPermille() / 1000f,
                enoughPower() ? 0xFF41C76B : 0xFFE0A030);
    }

    /** Faint hints in empty slots so they don't need text labels. */
    private void drawGhosts(GuiGraphics g) {
        int x = leftPos, y = topPos;
        Slot target = menu.getSlot(0), media = menu.getSlot(1);
        if (!target.hasItem()) {
            int sx = x + target.x, sy = y + target.y;
            // dashed box = "something to scan"
            for (int i = 2; i < 14; i += 3) {
                g.fill(sx + i, sy + 2, sx + i + 2, sy + 3, 0x40FFFFFF);
                g.fill(sx + i, sy + 13, sx + i + 2, sy + 14, 0x40FFFFFF);
                g.fill(sx + 2, sy + i, sx + 3, sy + i + 2, 0x40FFFFFF);
                g.fill(sx + 13, sy + i, sx + 14, sy + i + 2, 0x40FFFFFF);
            }
        }
        if (!media.hasItem()) {
            int sx = x + media.x, sy = y + media.y;
            // drive outline
            g.fill(sx + 6, sy + 2, sx + 10, sy + 6, 0x30FFFFFF);
            g.fill(sx + 5, sy + 6, sx + 11, sy + 14, 0x30FFFFFF);
        }
    }

    private void renderPreview(GuiGraphics g, float partialTick) {
        if (mesh == null || preview == null) {
            return;
        }
        // sway left and right around the front instead of spinning, so flat items never go edge-on
        float time = (Util.getMillis() % 100_000L) / 1000f;
        float yaw = dragging ? yawOffset : yawOffset + (float) Math.sin(time * 0.9) * 40f;
        int x0 = leftPos + PX0, y0 = topPos + PY0, x1 = leftPos + PX1, y1 = topPos + PY1;
        float size = Math.min(x1 - x0, y1 - y0) * 0.72f;
        Matrix4f m = new Matrix4f()
                .translate((x0 + x1) / 2f, (y0 + y1) / 2f + 3, 250)
                .scale(size, -size, size)
                .rotateX((float) Math.toRadians(18))
                .rotateY((float) Math.toRadians(yaw))
                .translate(-0.5f, -0.5f, -0.5f);
        g.enableScissor(x0, y0, x1, y1);
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.mulPose(m);
        Lighting.setupFor3DItems();
        MultiBufferSource.BufferSource buffers = g.bufferSource();
        VertexConsumer vc = buffers.getBuffer(ModelMesh.renderType());
        ModelMesh.box(pose.last(), vc, -0.05f, -0.03f, -0.05f, 1.05f, 0f, 1.05f, 0x23343C, LightTexture.FULL_BRIGHT,
                OverlayTexture.NO_OVERLAY);
        mesh.render(pose.last(), vc, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        g.flush();
        pose.popPose();
        g.disableScissor();
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, 8, 7, Ui.TEXT, false);
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, Ui.DIM, false);

        // what's being scanned, right-aligned in the title row
        String head;
        int headColor;
        if (preview != null) {
            head = preview.name();
            headColor = 0xFF8FE8FF;
        } else {
            head = Component.translatable(areaMode ? (area == null ? "printcraft.scan.no_area" : "printcraft.scan.area_empty")
                    : mobMode ? "printcraft.scan.no_mob" : "printcraft.scan.no_item").getString();
            headColor = Ui.DIM;
        }
        int titleW = font.width(title) + 10;
        head = font.plainSubstrByWidth(head, imageWidth - 8 - titleW);
        g.drawString(font, head, imageWidth - 7 - font.width(head), 7, headColor, false);

        // info strip under the preview: suggested colours + size (area mode: detail buttons + nozzle needed)
        if (areaMode) {
            String info;
            int col = Ui.DIM;
            if (area != null) {
                int dx = Math.abs(area[0].getX() - area[1].getX()) + 1, dy = Math.abs(area[0].getY() - area[1].getY()) + 1,
                        dz = Math.abs(area[0].getZ() - area[1].getZ()) + 1;
                info = dx + "\u00D7" + dy + "\u00D7" + dz;
                if (preview != null) {
                    int res = preview.model().resolution();
                    info += " \u2192 " + nozzleFor(res);
                } else {
                    col = Ui.WARN;
                }
            } else {
                info = Component.translatable("printcraft.scan.place_markers").getString();
                col = Ui.WARN;
            }
            int ix = PX0 + 3 * 23 + 2;
            g.drawString(font, font.plainSubstrByWidth(info, PX1 - ix), PX1 - Math.min(PX1 - ix, font.width(info)), INFO_Y,
                    col, false);
        } else if (preview != null) {
            int sx = PX0;
            for (int c : preview.palette()) {
                if (c < 0) {
                    continue;
                }
                g.fill(sx, INFO_Y, sx + 8, INFO_Y + 8, Ui.BORDER);
                g.fill(sx + 1, INFO_Y + 1, sx + 7, INFO_Y + 7, 0xFF000000 | c);
                sx += 10;
            }
            String cnt = Component.translatable("printcraft.scan.voxels", preview.model().filledCount()).getString();
            g.drawString(font, cnt, PX1 - font.width(cnt), INFO_Y, Ui.DIM, false);
        } else {
            g.drawString(font, Component.translatable("printcraft.scan.drag_hint"), PX0, INFO_Y, 0xFF555A63, false);
        }

        // power row
        g.drawString(font, "⚡", PX0, POWER_Y, enoughPower() ? 0xFF41C76B : 0xFFE0A030, false);
        String pct = menu.energyPermille() / 10 + "%";
        g.drawString(font, pct, PX1 - font.width(pct), POWER_Y, Ui.DIM, false);

        // status line
        boolean cc = ScannerBlockEntity.floppyWriter != null;
        ItemStack media = menu.getSlot(1).getItem();
        String outKey = media.isEmpty() ? (cc ? "printcraft.scan.to_floppy_new" : "printcraft.scan.to_drive_new")
                : (cc && ScannerBlockEntity.floppyWriter.accepts(media) ? "printcraft.scan.to_floppy" : "printcraft.scan.to_drive");
        String line;
        int color = Ui.DIM;
        ScannerBlockEntity be = scanner();
        if (menu.scanTicks() > 0) {
            line = Component.translatable("printcraft.scan.scanning",
                    100 - menu.scanTicks() * 100 / ScannerBlockEntity.SCAN_TICKS).getString();
            color = 0xFF33E8FF;
        } else if (!status.isEmpty()) {
            line = status;
            color = status.equals(Component.translatable("printcraft.scan.no_power").getString()) ? 0xFFE0A030 : Ui.TEXT;
        } else if (be != null && !be.message().isEmpty()) {
            line = be.message();
            color = be.message().startsWith("Saved") ? 0xFF8FE0A8 : 0xFFE0A030;
        } else {
            line = Component.translatable(outKey).getString();
        }
        g.drawString(font, font.plainSubstrByWidth(line, PX1 - PX0), PX0, POWER_Y + 10, color, false);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
        if (scanner() != null && mouseX >= leftPos + 4 && mouseX < leftPos + 70 && mouseY >= topPos + 2 && mouseY < topPos + 15) {
            g.renderTooltip(font, Component.literal(scanner().device().label()), mouseX, mouseY); // its network identity
        }
        // explain the slots when they are empty
        if (hoveredSlot != null && !hoveredSlot.hasItem() && hoveredSlot.container != playerInventory()) {
            String key = switch (hoveredSlot.getContainerSlot()) {
                case ScannerBlockEntity.SLOT_TARGET -> "printcraft.scan.slot_target";
                case ScannerBlockEntity.SLOT_MEDIA -> ScannerBlockEntity.floppyWriter != null
                        ? "printcraft.scan.slot_media_cc" : "printcraft.scan.slot_media";
                default -> "printcraft.scan.slot_out";
            };
            g.renderTooltip(font, font.split(Component.translatable(key), 160), mouseX, mouseY);
        }
    }

    private net.minecraft.world.Container playerInventory() {
        return minecraft != null && minecraft.player != null ? minecraft.player.getInventory() : null;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (preview != null && mx >= leftPos + PX0 && mx < leftPos + PX1 && my >= topPos + PY0 && my < topPos + PY1) {
            float time = (Util.getMillis() % 100_000L) / 1000f;
            yawOffset += (float) Math.sin(time * 0.9) * 40f; // freeze where it currently is
            dragging = true;
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging) {
            yawOffset += (float) dx * 1.5f;
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (dragging) {
            float time = (Util.getMillis() % 100_000L) / 1000f;
            yawOffset -= (float) Math.sin(time * 0.9) * 40f; // resume the sway from here
            dragging = false;
        }
        return super.mouseReleased(mx, my, button);
    }
}
