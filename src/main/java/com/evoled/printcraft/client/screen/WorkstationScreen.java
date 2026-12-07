package com.evoled.printcraft.client.screen;

import com.evoled.printcraft.client.ClientUploader;
import com.evoled.printcraft.client.GcodeLibrary;
import com.evoled.printcraft.client.ModelMesh;
import com.evoled.printcraft.common.PrinterTier;
import com.evoled.printcraft.common.block.PrinterBlockEntity;
import com.evoled.printcraft.common.PrinterState.Mode;
import com.evoled.printcraft.common.block.WorkstationBlock;
import com.evoled.printcraft.common.block.WorkstationBlockEntity;
import com.evoled.printcraft.common.component.PrintedModelData;
import com.evoled.printcraft.common.net.RemoteControlPayload;
import net.minecraft.client.gui.components.AbstractWidget;
import com.evoled.printcraft.common.menu.WorkstationMenu;
import com.evoled.printcraft.core.ColorMix;
import com.evoled.printcraft.core.GcodeParser;
import com.evoled.printcraft.core.ParsedGcode;
import com.evoled.printcraft.core.PrintPlan;
import com.evoled.printcraft.core.VoxelModel;
import com.evoled.printcraft.core.Voxelizer;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.Reader;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/**
 * Slicer software on the workstation / laptop. Open a G-code file, orbit and zoom the voxel model,
 * paint which filament (T1-T4) prints where, check the stats, and send it to a printer in range.
 *
 * Controls: right-drag = orbit, scroll = zoom, left-click/drag = use the selected tool.
 */
public class WorkstationScreen extends AbstractContainerScreen<WorkstationMenu> {
    private enum Tool {BRUSH, FILL, LAYER, ADD, REMOVE, SHAPE}

    /** Shapes the Shape tool places (click the tool again to cycle). */
    private enum Shape {CUBE, SPHERE, CYLINDER}

    private static final int SIDEBAR = 122;
    private static final int[] DEFAULT_COLORS = {0xE04848, 0x3D8BFF, 0xF2D13A, 0xF2F2F2, 0x3FCF6A, 0xB65CFF, 0xFF8A1F, 0x202226};
    private static final int TOOLS = GcodeParser.MAX_TOOLS;
    private static final int SW_W = 26, SW_H = 11, SW_Y = 16 + 83 + 69;

    /** Kept across openings so your painting isn't lost when you close the screen. */
    private static final class Session {
        @Nullable
        Path file;
        String name = "";
        @Nullable
        VoxelModel model;
        /** The model's own colours (tool numbers from the G-code, or scan colours), before mapping. */
        @Nullable
        byte[] original;
        /** Filament mapping: model colour (1-8) -> printer slot (1-8). Index 0 unused. */
        int[] map = identityMap();
        /** Per tool id: colour the printer's Colour Mixer should blend for it, or -1 (plain spool). */
        int[] mixTargets = noMix();
        /** Per model colour (1-8): the colour you want it printed in, overriding the scanned one (-1 = keep). */
        int[] rowColors = new int[]{-1, -1, -1, -1, -1, -1, -1, -1, -1};
        /** Undo entries are the voxels plus the mapping (9 bytes) and the mix colours (8 x 4 bytes). */
        final ArrayDeque<byte[]> undo = new ArrayDeque<>();
        float yaw = 35, pitch = 25, zoom = 1f;
        int color;
        Tool tool = Tool.BRUSH;
        int brush = 1;
        long printer;
        String status = "";
        boolean busy;
        @Nullable
        PrintedModelData usb;
        /** Item a scan came from (prints as a replica of it), or "". */
        String source = "";
        /** Detail a structure scan needs (0 = any). */
        int minRes;
        /** Blocks per model edge: 2 or 3 for life-size statues (Delta printers only). */
        int scale = 1;
        @Nullable
        int[] suggested;
    }

    private static final Session S = new Session();

    private List<Path> files = new ArrayList<>();
    private int fileScroll;
    private int selectedFile = -1;
    private final List<PrinterBlockEntity> printers = new ArrayList<>();

    @Nullable
    private ModelMesh mesh;
    private int meshHash = Integer.MIN_VALUE;
    private int[] hover;
    private final Button[] editButtons = new Button[3];
    private static Shape shape = Shape.CUBE;

    /** Editing the model's shape needs a printer finer than the Basic's. */
    private boolean canEdit() {
        PrinterBlockEntity p = printer();
        return p != null && p.tier() != PrinterTier.BASIC && S.model != null;
    }
    private boolean rotating;

    private Button supportsButton;
    private Button sendButton;
    private Button ejectButton;
    private Button prepareTab;
    private Button devicesTab;
    private final Button[] toolButtons = new Button[3];
    private final Button[] remoteButtons = new Button[4];
    private final List<AbstractWidget> prepareWidgets = new ArrayList<>();
    private final List<AbstractWidget> deviceWidgets = new ArrayList<>();
    private static boolean devicesOpen;
    private int deviceScroll;
    private int rescan;
    private static final int ROW_H = 27;

    public WorkstationScreen(WorkstationMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    // ================================================================== setup

    @Override
    protected void init() {
        imageWidth = Math.min(width - 8, 420);
        imageHeight = Math.min(height - 8, 250);
        super.init();
        prepareWidgets.clear();
        deviceWidgets.clear();
        files = GcodeLibrary.list();
        scanPrinters();

        int x = leftPos + 4, y = topPos;
        int by = y + 16 + 8 * 10 + 3;
        // tabs
        int tx = leftPos + imageWidth - 4;
        devicesTab = addRenderableWidget(Button.builder(Component.translatable("printcraft.ws.tab_devices"), b -> setTab(true))
                .bounds(tx - 54, y + 3, 54, 11).build());
        prepareTab = addRenderableWidget(Button.builder(Component.translatable("printcraft.ws.tab_prepare"), b -> setTab(false))
                .bounds(tx - 110, y + 3, 54, 11).build());

        prepare(Button.builder(Component.translatable("printcraft.ws.open"), b -> openSelected())
                .bounds(x, by, 30, 12).build());
        prepare(Button.builder(Component.translatable("printcraft.gui.folder"),
                b -> Util.getPlatform().openFile(GcodeLibrary.folder().toFile())).bounds(x + 31, by, 35, 12).build());
        prepare(Button.builder(Component.literal("\u21BB"), b -> {
                    files = GcodeLibrary.list();
                    scanPrinters();
                    clickButton(WorkstationMenu.BTN_REFRESH); // re-read floppies too
                }).bounds(x + 67, by, 14, 12)
                .tooltip(Tooltip.create(Component.translatable("printcraft.gui.refresh"))).build());
        ejectButton = prepare(Button.builder(Component.translatable("printcraft.ws.eject"), b -> eject())
                .bounds(x + 82, by, 32, 12)
                .tooltip(Tooltip.create(Component.translatable("printcraft.ws.eject_tip"))).build());

        prepare(Button.builder(Component.literal("<"), b -> cyclePrinter(-1)).bounds(x, by + 15, 12, 12).build());
        // the selected printer's name sits between the arrows as a label (the Devices tab lists them all)
        prepare(Button.builder(Component.literal(">"), b -> cyclePrinter(1)).bounds(x + 102, by + 15, 12, 12).build());

        // supports for the selected printer (same setting as its Files tab)
        supportsButton = prepare(Button.builder(Component.empty(), b -> remote(PrinterBlockEntity.BUTTON_SUPPORTS))
                .bounds(x + 30, by + 28, 52, 11)
                .tooltip(Tooltip.create(Component.translatable("printcraft.gui.supports_tip"))).build());
        String[] toolKeys = {"printcraft.ws.brush", "printcraft.ws.fill", "printcraft.ws.layer"};
        String[] toolTips = {"printcraft.ws.brush_tip", "printcraft.ws.fill_tip", "printcraft.ws.layer_tip"};
        for (int i = 0; i < 3; i++) {
            Tool t = Tool.values()[i];
            toolButtons[i] = prepare(Button.builder(Component.translatable(toolKeys[i]), b -> {
                        S.tool = t;
                        updateWidgets();
                    }).bounds(x + i * 38, by + 40, 37, 12)
                    .tooltip(Tooltip.create(Component.translatable(toolTips[i]))).build());
        }
        // model editing: add / remove voxels, place shapes (not on a Basic printer's coarse detail)
        String[] editKeys = {"printcraft.ws.add", "printcraft.ws.remove", "printcraft.ws.shape"};
        for (int i = 0; i < 3; i++) {
            Tool t = Tool.values()[3 + i];
            editButtons[i] = prepare(Button.builder(Component.translatable(editKeys[i]), b -> {
                        if (t == Tool.SHAPE && S.tool == Tool.SHAPE) {
                            shape = Shape.values()[(shape.ordinal() + 1) % Shape.values().length];
                        }
                        S.tool = t;
                        updateWidgets();
                    }).bounds(x + i * 19, by + 54, 18, 12)
                    .tooltip(Tooltip.create(Component.translatable(editKeys[i] + "_tip"))).build());
        }
        prepare(Button.builder(Component.literal("-"), b -> S.brush = Math.max(0, S.brush - 1))
                .bounds(x + 60, by + 54, 12, 12).build());
        prepare(Button.builder(Component.literal("+"), b -> S.brush = Math.min(4, S.brush + 1))
                .bounds(x + 102, by + 54, 12, 12).build());

        prepare(Button.builder(Component.translatable("printcraft.ws.undo"), b -> undo())
                .bounds(x, by + 95, 36, 12).build());
        prepare(Button.builder(Component.translatable("printcraft.ws.map"), b -> mapOpen = S.model != null && !mapOpen)
                .bounds(x + 38, by + 95, 38, 12)
                .tooltip(Tooltip.create(Component.translatable("printcraft.ws.map_tip"))).build());
        prepare(Button.builder(Component.translatable("printcraft.ws.reset"), b -> resetColors())
                .bounds(x + 78, by + 95, 36, 12)
                .tooltip(Tooltip.create(Component.translatable("printcraft.ws.reset_tip"))).build());
        sendButton = prepare(Button.builder(Component.translatable("printcraft.ws.send"), b -> send())
                .bounds(x, by + 109, 114, 16).build());
        // only shown once an Export Module is installed (see updateWidgets)
        exportButton = addRenderableWidget(Button.builder(Component.translatable("printcraft.ws.export_button"), b -> openExport())
                .bounds(x + 75, by + 109, 39, 16)
                .tooltip(Tooltip.create(Component.translatable("printcraft.ws.export_button_tip"))).build());
        exportButton.visible = false;
        // storage: save the current model, delete or copy a stored file
        saveButton = prepare(Button.builder(Component.translatable("printcraft.ws.save"), b -> openSave())
                .bounds(x, by + 128, 36, 12)
                .tooltip(Tooltip.create(Component.translatable("printcraft.ws.save_tip"))).build());
        deleteButton = prepare(Button.builder(Component.translatable("printcraft.ws.delete"), b -> deleteSelected())
                .bounds(x + 37, by + 128, 38, 12).build());
        copyButton = prepare(Button.builder(Component.translatable("printcraft.ws.copy"), b -> copySelected())
                .bounds(x + 76, by + 128, 38, 12).build());
        nameBox = new net.minecraft.client.gui.components.EditBox(font, 0, 0, 150, 14,
                Component.translatable("printcraft.ws.save_name"));
        nameBox.setMaxLength(40);
        nameBox.visible = false;
        addRenderableWidget(nameBox);

        // Devices tab: actions for the selected printer
        int dy = topPos + imageHeight - 18;
        int dx = leftPos + 6;
        String[] keys = {"printcraft.gui.start", "printcraft.gui.pause", "printcraft.gui.stop", "printcraft.ws.dev_level"};
        int[] ids = {RemoteControlPayload.START, RemoteControlPayload.PAUSE, RemoteControlPayload.STOP,
                RemoteControlPayload.AUTO_LEVEL};
        for (int i = 0; i < keys.length; i++) {
            int id = ids[i];
            remoteButtons[i] = device(Button.builder(Component.translatable(keys[i]), b -> remote(id))
                    .bounds(dx + i * 62, dy, 60, 14).build());
        }
        device(Button.builder(Component.translatable("printcraft.ws.dev_use"), b -> setTab(false))
                .bounds(dx + 4 * 62, dy, 80, 14)
                .tooltip(Tooltip.create(Component.translatable("printcraft.ws.dev_use_tip"))).build());
        device(Button.builder(Component.literal("\u21BB"), b -> scanPrinters())
                .bounds(leftPos + imageWidth - 22, dy, 16, 14)
                .tooltip(Tooltip.create(Component.translatable("printcraft.gui.refresh"))).build());
        device(Button.builder(Component.translatable("printcraft.net.button"), b -> openNetwork(!netOpen))
                .bounds(dx + 4 * 62 + 84, dy, 60, 14)
                .tooltip(Tooltip.create(Component.translatable("printcraft.net.button_tip"))).build());
        // network settings panel (opened from the Devices tab)
        int[] nr = netRect();
        netName = new net.minecraft.client.gui.components.EditBox(font, nr[0] + 90, nr[1] + 24, nr[2] - nr[0] - 100, 14,
                Component.translatable("printcraft.net.name"));
        netName.setMaxLength(com.evoled.printcraft.common.DeviceInfo.MAX_NAME);
        netMac = new net.minecraft.client.gui.components.EditBox(font, nr[0] + 90, nr[1] + 44, nr[2] - nr[0] - 100, 14,
                Component.translatable("printcraft.net.mac"));
        netMac.setMaxLength(17);
        addRenderableWidget(netName);
        addRenderableWidget(netMac);
        netApply = addRenderableWidget(Button.builder(Component.translatable("printcraft.net.apply"), b -> applyNetwork(false))
                .bounds(nr[0] + 8, nr[3] - 20, 70, 14).build());
        netNew = addRenderableWidget(Button.builder(Component.translatable("printcraft.net.new_mac"), b -> applyNetwork(true))
                .bounds(nr[0] + 82, nr[3] - 20, 70, 14)
                .tooltip(Tooltip.create(Component.translatable("printcraft.net.new_mac_tip"))).build());
        netClose = addRenderableWidget(Button.builder(Component.translatable("printcraft.net.close"), b -> openNetwork(false))
                .bounds(nr[2] - 62, nr[3] - 20, 54, 14).build());
        setTab(devicesOpen);
        openNetwork(netOpen);
    }

    // ================================================================== network settings (this computer)

    private boolean netOpen;
    private net.minecraft.client.gui.components.EditBox netName, netMac;
    private Button netApply, netNew, netClose;

    private int[] netRect() {
        int w = 260, h = 112;
        int x0 = leftPos + (imageWidth - w) / 2, y0 = topPos + 34;
        return new int[]{x0, y0, x0 + w, y0 + h};
    }

    private void openNetwork(boolean open) {
        netOpen = open && devicesOpen;
        for (AbstractWidget w : new AbstractWidget[]{netName, netMac, netApply, netNew, netClose}) {
            if (w != null) {
                w.visible = netOpen;
            }
        }
        WorkstationBlockEntity ws = station();
        if (netOpen && ws != null) {
            netName.setValue(ws.device().name());
            netMac.setValue(ws.device().mac());
            setFocused(netName);
            netName.setFocused(true);
        } else if (netName != null) {
            netName.setFocused(false);
            netMac.setFocused(false);
        }
    }

    private void applyNetwork(boolean newMac) {
        ClientUploader.sender.accept(new com.evoled.printcraft.common.net.DeviceConfigPayload(menu.workstationPos(),
                netName.getValue(), newMac ? "" : netMac.getValue()));
        netRefresh = 6; // re-read the device once the server has applied it
    }

    private int netRefresh;

    private void renderNetworkPanel(GuiGraphics g) {
        int[] r = netRect();
        g.pose().pushPose();
        g.fill(r[0] - 2, r[1] - 2, r[2] + 2, r[3] + 2, 0xC0000000);
        Ui.panel(g, r[0], r[1], r[2], r[3]);
        g.fill(r[0], r[1], r[2], r[1] + 2, 0xFF3D8BFF);
        WorkstationBlockEntity ws = station();
        g.drawString(font, Component.translatable("printcraft.net.title"), r[0] + 8, r[1] + 7, Ui.TEXT, false);
        g.drawString(font, Component.translatable("printcraft.net.name"), r[0] + 8, r[1] + 27, Ui.DIM, false);
        g.drawString(font, Component.translatable("printcraft.net.mac"), r[0] + 8, r[1] + 47, Ui.DIM, false);
        if (ws != null) {
            String storage = Component.translatable("printcraft.net.storage", ws.storageId() < 0 ? "-" : "computers/" + ws.storageId())
                    .getString();
            Integer drive = ws.drive().get(com.evoled.printcraft.common.ModContent.DRIVE_ID);
            String usb = ws.drive().isEmpty() ? Component.translatable("printcraft.net.no_usb").getString()
                    : com.evoled.printcraft.common.FloppyFiles.isFloppy(ws.drive()) ? "Floppy"
                    : "USB #" + (drive == null ? "?" : drive);
            g.drawString(font, storage + "   " + usb, r[0] + 8, r[1] + 66, Ui.DIM, false);
            g.drawString(font, Component.translatable("printcraft.net.kind_pc", ws.deviceKind(), printers.size()), r[0] + 8,
                    r[1] + 77, Ui.DIM, false);
        }
        g.pose().popPose();
    }

    // ================================================================== saving files

    private Button saveButton;
    private Button deleteButton;
    private Button copyButton;
    private net.minecraft.client.gui.components.EditBox nameBox;
    private boolean saveOpen;
    private int deleteArmed = -1;
    private int lastDrive = -1;

    /** Save panel rectangle (screen coords): x0, y0, x1, y1. */
    private int[] saveRect() {
        int w = Math.min(vx1() - vx0() - 16, 240), h = 84;
        int x0 = (vx0() + vx1()) / 2 - w / 2, y0 = (vy0() + vy1()) / 2 - h / 2;
        return new int[]{x0, y0, x0 + w, y0 + h};
    }

    private void openSave() {
        if (S.model == null) {
            S.status = Component.translatable("printcraft.ws.save_nothing").getString();
            return;
        }
        mapOpen = false;
        if (exportOpen) {
            closeExport();
        }
        saveOpen = true;
        int[] r = saveRect();
        nameBox.setX(r[0] + 8);
        nameBox.setY(r[1] + 20);
        nameBox.setWidth(r[2] - r[0] - 16);
        nameBox.setValue(S.name == null ? "" : S.name);
        nameBox.visible = true;
        setFocused(nameBox);
        nameBox.setFocused(true);
    }

    private void closeSave() {
        saveOpen = false;
        nameBox.visible = false;
        nameBox.setFocused(false);
    }

    /** Whether a CC Disk Drive with a floppy in it sits next to this computer. */
    private boolean floppyAvailable() {
        if (com.evoled.printcraft.common.block.ScannerBlockEntity.floppyWriter == null || minecraft == null
                || minecraft.level == null) {
            return false;
        }
        BlockPos ws = menu.workstationPos();
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
            net.minecraft.world.level.block.state.BlockState st = minecraft.level.getBlockState(ws.relative(d));
            if (!net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).toString()
                    .equals("computercraft:disk_drive")) {
                continue;
            }
            for (net.minecraft.world.level.block.state.properties.Property<?> prop : st.getProperties()) {
                if (prop.getName().equals("state") && st.getValue(prop).toString().equalsIgnoreCase("full")) {
                    return true;
                }
            }
        }
        return false;
    }

    private void doSave(long target) {
        if (S.model == null) {
            return;
        }
        String name = nameBox.getValue().trim();
        if (name.isEmpty()) {
            name = S.name == null || S.name.isEmpty() ? "untitled" : S.name;
        }
        // keep the colours as they look now, so the file reopens the same on any printer
        int[] pal = palette();
        ClientUploader.sendModel(S.model, menu.containerId, name, target, pal, extraInfo());
        S.name = name;
        closeSave();
        playClick();
    }

    private void renderSavePanelBg(GuiGraphics g) {
        int[] r = saveRect();
        g.fill(r[0] - 1, r[1] - 1, r[2] + 1, r[3] + 1, Ui.BORDER);
        g.fill(r[0], r[1], r[2], r[3], 0xFF191C21);
        g.fill(r[0], r[1], r[2], r[1] + 1, Ui.ACCENT);
    }

    private void renderSavePanelLabels(GuiGraphics g, int mouseX, int mouseY) {
        int[] r = saveRect();
        g.pose().pushPose();
        g.pose().translate(-leftPos, -topPos, 0);
        g.drawString(font, Component.translatable("printcraft.ws.save_title"), r[0] + 8, r[1] + 6, Ui.TEXT, false);
        int bw = (r[2] - r[0] - 16 - 8) / 3, by = r[1] + 42;
        boolean usb = station() != null && !station().drive().isEmpty();
        boolean floppy = floppyAvailable();
        drawSaveButton(g, r[0] + 8, by, bw, "printcraft.ws.save_pc", true, mouseX, mouseY);
        drawSaveButton(g, r[0] + 12 + bw, by, bw, "printcraft.ws.save_usb", usb, mouseX, mouseY);
        drawSaveButton(g, r[0] + 16 + 2 * bw, by, bw, "printcraft.ws.save_floppy", floppy, mouseX, mouseY);
        String used = Component.translatable("printcraft.ws.save_space", pcRows(),
                com.evoled.printcraft.common.component.DriveFiles.PC_CAPACITY,
                usb ? usbRows() + "/" + com.evoled.printcraft.common.component.DriveFiles.USB_CAPACITY : "-").getString();
        g.drawString(font, font.plainSubstrByWidth(used, r[2] - r[0] - 70), r[0] + 8, r[3] - 15, Ui.DIM, false);
        drawFlatButton(g, r[2] - 56, r[3] - 18, 50, Component.translatable("gui.cancel").getString(), mouseX, mouseY);
        g.pose().popPose();
    }

    private void drawSaveButton(GuiGraphics g, int x, int y, int w, String key, boolean enabled, int mouseX, int mouseY) {
        boolean hov = enabled && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + 15;
        g.fill(x, y, x + w, y + 15, hov ? 0xFF8A909C : Ui.BORDER);
        g.fill(x + 1, y + 1, x + w - 1, y + 14, enabled ? (hov ? 0xFF3A404A : 0xFF2A2E35) : 0xFF1E2025);
        String t = font.plainSubstrByWidth(Component.translatable(key).getString(), w - 4);
        g.drawString(font, t, x + w / 2 - font.width(t) / 2, y + 4, enabled ? Ui.TEXT : 0xFF5A6070, false);
    }

    private boolean saveClick(double mx, double my, int button) {
        int[] r = saveRect();
        if (nameBox.mouseClicked(mx, my, button)) {
            setFocused(nameBox);
            return true;
        }
        if (mx < r[0] || mx >= r[2] || my < r[1] || my >= r[3]) {
            if (mx >= vx0() && mx < vx1() && my >= vy0() && my < vy1()) {
                closeSave();
                return true;
            }
            return false;
        }
        int bw = (r[2] - r[0] - 16 - 8) / 3, by = r[1] + 42;
        if (my >= by && my < by + 15) {
            if (mx >= r[0] + 8 && mx < r[0] + 8 + bw) {
                doSave(com.evoled.printcraft.common.net.UploadModelPayload.SAVE_TO_PC);
            } else if (mx >= r[0] + 12 + bw && mx < r[0] + 12 + 2 * bw && station() != null && !station().drive().isEmpty()) {
                doSave(com.evoled.printcraft.common.net.UploadModelPayload.SAVE_TO_USB);
            } else if (mx >= r[0] + 16 + 2 * bw && mx < r[0] + 16 + 3 * bw && floppyAvailable()) {
                doSave(com.evoled.printcraft.common.net.UploadModelPayload.SAVE_TO_FLOPPY);
            }
            return true;
        }
        if (my >= r[3] - 18 && mx >= r[2] - 56) {
            closeSave();
        }
        return true;
    }

    // ================================================================== export (Export Module)

    private Button exportButton;
    private boolean exportOpen;
    private com.evoled.printcraft.core.export.MeshExport.Format exportFormat =
            com.evoled.printcraft.core.export.MeshExport.Format.THREE_MF;
    private int exportSize = 3; // 100 mm
    /** Where exports go: 0 = the game's printcraft_exports folder, 1 = this computer, 2 = the Flash Drive. */
    private int exportDest = 0;
    private static final String[] DEST_KEYS = {"printcraft.export.dest_game", "printcraft.export.dest_pc",
            "printcraft.export.dest_usb"};
    private boolean exportBusy;
    private String exportNote = "";
    /** Cached for the size preview: model it was worked out for, and its voxel extents + colour count. */
    private VoxelModel exportFor;
    private final int[] exportDims = new int[4];

    private static final com.evoled.printcraft.core.export.MeshExport.Format[] FORMATS =
            com.evoled.printcraft.core.export.MeshExport.Format.values();

    private boolean canExport() {
        return station() != null && station().hasExportModule();
    }

    private static Path exportFolder() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("printcraft_exports");
    }

    /** A Flash Drive (not a floppy) is plugged in. */
    private boolean exportUsbReady() {
        return station() != null && !station().drive().isEmpty() && !station().driveIsFloppy();
    }

    /**
     * The folder the chosen destination writes to, or null when it's on a server we can't open
     * (multiplayer) or doesn't exist yet.
     */
    @org.jetbrains.annotations.Nullable
    private Path exportDestFolder() {
        if (exportDest == 0) {
            return exportFolder();
        }
        net.minecraft.client.server.IntegratedServer server = Minecraft.getInstance().getSingleplayerServer();
        WorkstationBlockEntity ws = station();
        if (server == null || ws == null) {
            return null;
        }
        if (exportDest == 1) {
            return ws.storageId() < 0 ? null : com.evoled.printcraft.common.storage.DeviceStorage.dir(server,
                    com.evoled.printcraft.common.storage.DeviceStorage.Kind.COMPUTER, ws.storageId());
        }
        Integer id = ws.drive().get(com.evoled.printcraft.common.ModContent.DRIVE_ID);
        return id == null ? null : com.evoled.printcraft.common.storage.DeviceStorage.dir(server,
                com.evoled.printcraft.common.storage.DeviceStorage.Kind.DRIVE, id);
    }

    /** Export window rectangle (screen coords): x0, y0, x1, y1. */
    private int[] exportRect() {
        int w = Math.min(vx1() - vx0() - 16, 290), h = 176;
        int x0 = (vx0() + vx1()) / 2 - w / 2, y0 = (vy0() + vy1()) / 2 - h / 2;
        return new int[]{x0, y0, x0 + w, y0 + h};
    }

    private void openExport() {
        if (S.model == null) {
            S.status = Component.translatable("printcraft.ws.export_nothing").getString();
            return;
        }
        if (!canExport()) {
            return;
        }
        closeSave();
        mapOpen = false;
        exportOpen = true;
        exportNote = "";
        int[] r = exportRect();
        nameBox.setX(r[0] + 44);
        nameBox.setY(r[1] + 18);
        nameBox.setWidth(r[2] - r[0] - 52);
        nameBox.setValue(S.name == null ? "" : S.name);
        nameBox.visible = true;
        setFocused(nameBox);
        nameBox.setFocused(true);
        playClick();
    }

    private void closeExport() {
        exportOpen = false;
        nameBox.visible = false;
        nameBox.setFocused(false);
    }

    /** Width, depth, height of the model's filled voxels and how many colours it has. */
    private int[] exportDims() {
        VoxelModel m = S.model;
        if (m == null || m == exportFor) {
            return exportDims;
        }
        exportFor = m;
        int r = m.resolution();
        int minX = r, minY = r, minZ = r, maxX = -1, maxY = -1, maxZ = -1;
        boolean[] used = new boolean[256];
        int colours = 0;
        for (int y = 0; y < r; y++) {
            for (int z = 0; z < r; z++) {
                for (int x = 0; x < r; x++) {
                    int v = m.get(x, y, z);
                    if (v != 0) {
                        minX = Math.min(minX, x);
                        maxX = Math.max(maxX, x);
                        minY = Math.min(minY, y);
                        maxY = Math.max(maxY, y);
                        minZ = Math.min(minZ, z);
                        maxZ = Math.max(maxZ, z);
                        if (!used[v & 255]) {
                            used[v & 255] = true;
                            colours++;
                        }
                    }
                }
            }
        }
        exportDims[0] = Math.max(0, maxX - minX + 1);
        exportDims[1] = Math.max(0, maxZ - minZ + 1);
        exportDims[2] = Math.max(0, maxY - minY + 1);
        exportDims[3] = colours;
        return exportDims;
    }

    private void renderExportPanelBg(GuiGraphics g) {
        int[] r = exportRect();
        g.fill(r[0] - 1, r[1] - 1, r[2] + 1, r[3] + 1, Ui.BORDER);
        g.fill(r[0], r[1], r[2], r[3], 0xFF191C21);
        g.fill(r[0], r[1], r[2], r[1] + 1, Ui.ACCENT);
    }

    /** The three format cards: x of each and their width. */
    private int[] formatCards(int[] r) {
        int cw = (r[2] - r[0] - 16 - 8) / 3;
        return new int[]{r[0] + 8, r[0] + 12 + cw, r[0] + 16 + 2 * cw, cw};
    }

    private void renderExportPanelLabels(GuiGraphics g, int mouseX, int mouseY) {
        int[] r = exportRect();
        g.pose().pushPose();
        g.pose().translate(-leftPos, -topPos, 0);
        int x0 = r[0] + 8, w = r[2] - r[0] - 16;
        g.drawString(font, Component.translatable("printcraft.export.title"), x0, r[1] + 6, Ui.TEXT, false);
        g.drawString(font, Component.translatable("printcraft.export.name"), x0, r[1] + 21, Ui.DIM, false);

        // 1. pick a format
        g.drawString(font, Component.translatable("printcraft.export.step_format"), x0, r[1] + 37, Ui.DIM, false);
        int[] c = formatCards(r);
        int cy = r[1] + 47;
        for (int i = 0; i < FORMATS.length; i++) {
            com.evoled.printcraft.core.export.MeshExport.Format f = FORMATS[i];
            boolean sel = f == exportFormat;
            boolean hov = mouseX >= c[i] && mouseX < c[i] + c[3] && mouseY >= cy && mouseY < cy + 28;
            g.fill(c[i], cy, c[i] + c[3], cy + 28, sel ? Ui.ACCENT : hov ? 0xFF8A909C : Ui.BORDER);
            g.fill(c[i] + 1, cy + 1, c[i] + c[3] - 1, cy + 27, sel ? 0xFF1F3A2A : hov ? 0xFF2E333B : 0xFF22252B);
            String title = f.label + (i == 0 ? " ★" : "");
            g.drawString(font, title, c[i] + c[3] / 2 - font.width(title) / 2, cy + 5, sel ? Ui.TEXT : 0xFFB8BEC8, false);
            String sub = font.plainSubstrByWidth(Component.translatable("printcraft.export.card_" + f.ext).getString(), c[3] - 4);
            g.drawString(font, sub, c[i] + c[3] / 2 - font.width(sub) / 2, cy + 16, sel ? 0xFF8FE0A8 : Ui.DIM, false);
        }
        int[] dims = exportDims();
        String detail = Component.translatable("printcraft.export.for_" + exportFormat.ext,
                exportFormat == com.evoled.printcraft.core.export.MeshExport.Format.STL ? 1 : Math.max(1, dims[3])).getString();
        drawWrapped(g, detail, x0, r[1] + 79, w, 0xFFB8BEC8, 2);

        // 2. pick a size
        int sy = r[1] + 101;
        g.drawString(font, Component.translatable("printcraft.export.step_size"), x0, sy + 3, Ui.DIM, false);
        int sx = x0 + font.width(Component.translatable("printcraft.export.step_size").getString()) + 6;
        drawSaveButtonText(g, sx, sy, 14, "<", true, mouseX, mouseY);
        String mmText = com.evoled.printcraft.core.export.MeshExport.SIZES_MM[exportSize] + " mm";
        g.drawString(font, mmText, sx + 17 + 24 - font.width(mmText) / 2, sy + 4, Ui.TEXT, false);
        drawSaveButtonText(g, sx + 68, sy, 14, ">", true, mouseX, mouseY);
        int ext = Math.max(dims[0], Math.max(dims[1], dims[2]));
        if (ext > 0) {
            double mm = com.evoled.printcraft.core.export.MeshExport.SIZES_MM[exportSize] / (double) ext;
            String size = Component.translatable("printcraft.export.dims", Math.round(dims[0] * mm),
                    Math.round(dims[1] * mm), Math.round(dims[2] * mm)).getString();
            g.drawString(font, font.plainSubstrByWidth(size, r[2] - (sx + 88) - 8), sx + 88, sy + 4, Ui.DIM, false);
        }

        // 3. where to save it
        int dy = r[1] + 121;
        String destLabel = Component.translatable("printcraft.export.step_dest").getString();
        g.drawString(font, destLabel, x0, dy + 4, Ui.DIM, false);
        int[] d = destButtons(r);
        for (int i = 0; i < 3; i++) {
            boolean ok = i != 2 || exportUsbReady();
            boolean sel = exportDest == i;
            boolean hov = ok && mouseX >= d[i] && mouseX < d[i] + d[3] && mouseY >= dy && mouseY < dy + 15;
            g.fill(d[i], dy, d[i] + d[3], dy + 15, sel ? Ui.ACCENT : hov ? 0xFF8A909C : Ui.BORDER);
            g.fill(d[i] + 1, dy + 1, d[i] + d[3] - 1, dy + 14, sel ? 0xFF1F3A2A : !ok ? 0xFF1E2025 : hov ? 0xFF3A404A : 0xFF2A2E35);
            String t = font.plainSubstrByWidth(Component.translatable(DEST_KEYS[i]).getString(), d[3] - 4);
            g.drawString(font, t, d[i] + d[3] / 2 - font.width(t) / 2, dy + 4, !ok ? 0xFF5A6070 : sel ? Ui.TEXT : 0xFFB8BEC8, false);
        }

        // result of the last export, or where files go
        String note = !exportNote.isEmpty() ? exportNote
                : Component.translatable("printcraft.export.where_" + exportDest).getString();
        int noteCol = exportNote.startsWith("\u2714") ? 0xFF7FE3A0 : exportNote.startsWith("\u2716") ? 0xFFFF8A7A : Ui.DIM;
        g.drawString(font, font.plainSubstrByWidth(note, w), x0, r[1] + 140, noteCol, false);

        // 3. export
        int by = r[3] - 21;
        int bw = (w - 8) / 3;
        drawSaveButtonText(g, x0, by, bw, Component.translatable(exportBusy ? "printcraft.ws.export_working"
                : "printcraft.export.go", exportFormat.label).getString(), !exportBusy, mouseX, mouseY);
        drawSaveButtonText(g, x0 + bw + 4, by, bw, Component.translatable("printcraft.export.open_folder").getString(),
                exportDestFolder() != null, mouseX, mouseY);
        drawSaveButtonText(g, x0 + 2 * (bw + 4), by, bw, Component.translatable("gui.cancel").getString(), true, mouseX, mouseY);
        g.pose().popPose();
    }

    /** The three destination buttons: x of each and their width. */
    private int[] destButtons(int[] r) {
        int x = r[0] + 8 + font.width(Component.translatable("printcraft.export.step_dest").getString()) + 6;
        int bw = (r[2] - 8 - x - 8) / 3;
        return new int[]{x, x + bw + 4, x + 2 * (bw + 4), bw};
    }

    private void drawWrapped(GuiGraphics g, String text, int x, int y, int w, int color, int maxLines) {
        int line = 0;
        for (net.minecraft.util.FormattedCharSequence seq : font.split(Component.literal(text), w)) {
            if (line++ >= maxLines) {
                break;
            }
            g.drawString(font, seq, x, y, color, false);
            y += 10;
        }
    }

    private void drawSaveButtonText(GuiGraphics g, int x, int y, int w, String text, boolean enabled, int mouseX, int mouseY) {
        boolean hov = enabled && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + 15;
        g.fill(x, y, x + w, y + 15, hov ? 0xFF8A909C : Ui.BORDER);
        g.fill(x + 1, y + 1, x + w - 1, y + 14, enabled ? (hov ? 0xFF3A404A : 0xFF2A2E35) : 0xFF1E2025);
        String t = font.plainSubstrByWidth(text, w - 4);
        g.drawString(font, t, x + w / 2 - font.width(t) / 2, y + 4, enabled ? Ui.TEXT : 0xFF5A6070, false);
    }

    private boolean exportPanelClick(double mx, double my, int button) {
        int[] r = exportRect();
        if (nameBox.mouseClicked(mx, my, button)) {
            setFocused(nameBox);
            return true;
        }
        if (mx < r[0] || mx >= r[2] || my < r[1] || my >= r[3]) {
            if (mx >= vx0() && mx < vx1() && my >= vy0() && my < vy1()) {
                closeExport();
                return true;
            }
            return false;
        }
        int x0 = r[0] + 8, w = r[2] - r[0] - 16;
        int[] c = formatCards(r);
        int cy = r[1] + 47;
        if (my >= cy && my < cy + 28) {
            for (int i = 0; i < FORMATS.length; i++) {
                if (mx >= c[i] && mx < c[i] + c[3]) {
                    exportFormat = FORMATS[i];
                    exportNote = "";
                    playClick();
                }
            }
            return true;
        }
        int sy = r[1] + 101;
        int sx = x0 + font.width(Component.translatable("printcraft.export.step_size").getString()) + 6;
        int n = com.evoled.printcraft.core.export.MeshExport.SIZES_MM.length;
        if (my >= sy && my < sy + 15) {
            if (mx >= sx && mx < sx + 14) {
                exportSize = (exportSize + n - 1) % n;
                playClick();
            } else if (mx >= sx + 68 && mx < sx + 82) {
                exportSize = (exportSize + 1) % n;
                playClick();
            }
            return true;
        }
        int dy = r[1] + 121;
        if (my >= dy && my < dy + 15) {
            int[] d = destButtons(r);
            for (int i = 0; i < 3; i++) {
                if (mx >= d[i] && mx < d[i] + d[3] && (i != 2 || exportUsbReady())) {
                    exportDest = i;
                    exportNote = "";
                    playClick();
                }
            }
            return true;
        }
        int by = r[3] - 21, bw = (w - 8) / 3;
        if (my >= by && my < by + 15) {
            if (mx >= x0 && mx < x0 + bw) {
                doExport();
            } else if (mx >= x0 + bw + 4 && mx < x0 + 2 * bw + 4) {
                Path folder = exportDestFolder();
                if (folder != null) {
                    playClick();
                    try {
                        java.nio.file.Files.createDirectories(folder);
                    } catch (java.io.IOException ignored) {
                    }
                    Util.getPlatform().openFile(folder.toFile());
                }
            } else if (mx >= x0 + 2 * (bw + 4) && mx < x0 + 3 * bw + 8) {
                playClick();
                closeExport();
            }
        }
        return true;
    }

    /** Writes the model as it looks now (colours included) to .minecraft/printcraft_exports. */
    private void doExport() {
        if (S.model == null || exportBusy || !canExport()) {
            return;
        }
        playClick();
        String name = nameBox.getValue().trim();
        if (name.isEmpty()) {
            name = S.name == null || S.name.isEmpty() ? "untitled" : S.name;
        }
        String file = com.evoled.printcraft.common.storage.DeviceStorage.safeName(name);
        VoxelModel model = S.model;
        int[] colours = palette();
        com.evoled.printcraft.core.export.MeshExport.Format format = exportFormat;
        int mm = com.evoled.printcraft.core.export.MeshExport.SIZES_MM[exportSize];
        if (exportDest == 2 && !exportUsbReady()) {
            exportDest = 0;
        }
        if (exportDest > 0) {
            // the computer or its Flash Drive keeps the file: the server writes it next to their saved files
            ClientUploader.sendModel(model, menu.containerId, name, exportDest == 1
                            ? com.evoled.printcraft.common.net.UploadModelPayload.EXPORT_TO_PC
                            : com.evoled.printcraft.common.net.UploadModelPayload.EXPORT_TO_USB,
                    colours, "fmt=" + format.ext + ";mm=" + mm);
            exportNote = "\u2714 " + Component.translatable("printcraft.export.sent_" + exportDest,
                    file + "." + format.ext).getString();
            S.status = exportNote;
            return;
        }
        exportBusy = true;
        exportNote = Component.translatable("printcraft.ws.export_working").getString();
        CompletableFuture.supplyAsync(() -> {
            try {
                return com.evoled.printcraft.core.export.MeshExport.export(model, colours, file, format, mm, exportFolder());
            } catch (java.io.IOException ex) {
                throw new java.io.UncheckedIOException(ex);
            }
        }, Util.backgroundExecutor()).whenComplete((path, error) -> Minecraft.getInstance().execute(() -> {
            exportBusy = false;
            if (error != null) {
                Throwable root = error;
                while (root.getCause() != null) {
                    root = root.getCause();
                }
                exportNote = "✖ " + Component.translatable("printcraft.ws.export_failed", root.getMessage()).getString();
                return;
            }
            long kb = 0;
            try {
                kb = java.nio.file.Files.size(path) / 1024;
            } catch (java.io.IOException ignored) {
            }
            exportNote = "✔ " + Component.translatable("printcraft.ws.export_done", path.getFileName().toString(), kb).getString();
            S.status = exportNote;
        }));
    }

    private void deleteSelected() {
        if (selectedFile < 0 || storedEntry(selectedFile) == null) {
            return;
        }
        if (deleteArmed != selectedFile) {
            deleteArmed = selectedFile; // ask once more
            updateWidgets();
            return;
        }
        int kind = entryKind(selectedFile);
        int idx = kind == 0 ? selectedFile : selectedFile - usbRows();
        clickButton((kind == 0 ? WorkstationMenu.BTN_DELETE_USB : WorkstationMenu.BTN_DELETE_PC) + idx);
        deleteArmed = -1;
        selectedFile = -1;
        updateWidgets();
    }

    private void copySelected() {
        if (selectedFile < 0 || storedEntry(selectedFile) == null) {
            return;
        }
        int kind = entryKind(selectedFile);
        if (kind == 0) {
            clickButton(WorkstationMenu.BTN_USB_TO_PC + selectedFile);
            S.status = Component.translatable("printcraft.ws.copied_pc").getString();
        } else if (station() != null && !station().drive().isEmpty()) {
            clickButton(WorkstationMenu.BTN_PC_TO_USB + selectedFile - usbRows());
            S.status = Component.translatable("printcraft.ws.copied_usb").getString();
        }
    }

    private void clickButton(int id) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }
    }

    private void updateStorageButtons() {
        if (deleteButton == null) {
            return;
        }
        boolean stored = selectedFile >= 0 && selectedFile < entryCount() && storedEntry(selectedFile) != null;
        if (!stored) {
            deleteArmed = -1;
        }
        deleteButton.active = stored;
        deleteButton.setMessage(Component.translatable(deleteArmed == selectedFile && stored
                ? "printcraft.ws.delete_sure" : "printcraft.ws.delete"));
        int kind = stored ? entryKind(selectedFile) : -1;
        copyButton.active = kind == 0 || (kind == 1 && station() != null && !station().drive().isEmpty());
        copyButton.setMessage(Component.translatable(kind == 1 ? "printcraft.ws.copy_usb" : "printcraft.ws.copy_pc"));
        saveButton.active = S.model != null;
    }

    private <T extends AbstractWidget> T prepare(T w) {
        prepareWidgets.add(w);
        return addRenderableWidget(w);
    }

    private <T extends AbstractWidget> T device(T w) {
        deviceWidgets.add(w);
        return addRenderableWidget(w);
    }

    private void setTab(boolean devices) {
        devicesOpen = devices;
        if (!devices && netOpen) {
            openNetwork(false);
        }
        if (nameBox != null && devices) {
            closeSave();
        }
        for (AbstractWidget w : prepareWidgets) {
            w.visible = !devices;
        }
        for (AbstractWidget w : deviceWidgets) {
            w.visible = devices;
        }
        if (devices) {
            scanPrinters();
        }
        updateWidgets();
    }

    private void remote(int button) {
        PrinterBlockEntity p = printer();
        if (p != null) {
            ClientUploader.sender.accept(new RemoteControlPayload(menu.containerId, p.getBlockPos().asLong(), button));
        }
    }

    // ================================================================== USB drive

    @Nullable
    private WorkstationBlockEntity station() {
        if (minecraft == null || minecraft.level == null) {
            return null;
        }
        return minecraft.level.getBlockEntity(menu.workstationPos()) instanceof WorkstationBlockEntity ws ? ws : null;
    }

    private List<PrintedModelData> usbFiles() {
        WorkstationBlockEntity ws = station();
        return ws == null ? List.of() : ws.usbFiles();
    }

    /** "USB", "Floppy" (in the port) or "Disk" (in a Disk Drive beside the computer). */
    private String usbLabel(int i) {
        WorkstationBlockEntity ws = station();
        return ws == null ? "USB" : ws.usbSource(i);
    }

    private List<PrintedModelData> pcFiles() {
        WorkstationBlockEntity ws = station();
        return ws == null ? List.of() : ws.pcFiles();
    }

    /** Rows above the G-code files: the drive's files, then the computer's own. */
    private int usbRows() {
        return usbFiles().size();
    }

    private int pcRows() {
        return pcFiles().size();
    }

    private int entryCount() {
        return files.size() + usbRows() + pcRows();
    }

    /** 0 = file on the USB drive, 1 = saved on this computer, 2 = G-code in the folder. */
    private int entryKind(int i) {
        return i < usbRows() ? 0 : i < usbRows() + pcRows() ? 1 : 2;
    }

    @Nullable
    private PrintedModelData storedEntry(int i) {
        return switch (entryKind(i)) {
            case 0 -> usbFiles().get(i);
            case 1 -> pcFiles().get(i - usbRows());
            default -> null;
        };
    }

    private String entryName(int i) {
        return switch (entryKind(i)) {
            case 0 -> usbLabel(i) + ": " + usbFiles().get(i).name();
            case 1 -> "PC: " + pcFiles().get(i - usbRows()).name();
            default -> GcodeLibrary.displayName(files.get(i - usbRows() - pcRows()));
        };
    }

    /**
     * What the selected printer offers for colour mixing, shown whenever a USB drive or saved file is
     * used: whether a Colour Mixer is fitted, whether its AMS has cyan/magenta/yellow/white, and if not,
     * whether another printer in range has one.
     */
    private String mixerReport() {
        PrinterBlockEntity p = printer();
        if (p == null) {
            return Component.translatable("printcraft.ws.mix_report.no_printer").getString();
        }
        String name = printerName(p);
        if (p.hasMixer()) {
            return Component.translatable(p.clientMixerReady() ? "printcraft.ws.mix_report.ready"
                    : "printcraft.ws.mix_report.needs", name).getString();
        }
        for (PrinterBlockEntity o : printers) {
            if (o != p && o.hasMixer()) {
                return Component.translatable("printcraft.ws.mix_report.elsewhere", name, printerName(o)).getString();
            }
        }
        return Component.translatable("printcraft.ws.mix_report.none", name).getString();
    }

    private int mixerReportColor() {
        PrinterBlockEntity p = printer();
        return p != null && p.hasMixer() && p.clientMixerReady() ? Ui.GOOD : Ui.WARN;
    }

    private void eject() {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, 0);
        }
        selectedFile = -1;
    }

    private static int[] noMix() {
        int[] m = new int[TOOLS];
        Arrays.fill(m, -1);
        return m;
    }

    private static int[] identityMap() {
        int[] m = new int[TOOLS + 1];
        for (int i = 0; i <= TOOLS; i++) {
            m[i] = i;
        }
        return m;
    }

    /** Real colour of each feed slot on the printer (-1 = nothing loaded). */
    private static int[] feedColors(@Nullable PrinterBlockEntity p) {
        int[] c = noMix();
        if (p != null) {
            for (int slot = 0; slot < Math.min(TOOLS, p.toolCount()); slot++) {
                c[slot] = p.clientSpoolColor(slot);
            }
        }
        return c;
    }

    /**
     * Picks a printer slot for each model colour: the loaded spool closest in colour. With a Colour
     * Mixer fitted, colours no spool matches well are blended instead ({@code mixOut} gets their colour
     * under a free tool number). Model colours with no known colour keep their own tool number.
     */
    private static int[] autoMap(@Nullable int[] sourceColors, @Nullable PrinterBlockEntity p, int[] mixOut, boolean[] used) {
        int[] map = identityMap();
        Arrays.fill(mixOut, -1);
        if (p == null || sourceColors == null) {
            return map;
        }
        int[] feeds = feedColors(p);
        boolean anyMix = p.hasMixer() && p.clientAnyMixFeed();
        // creative any-colour spools: each can be one model colour exactly (keep them out of the
        // nearest-colour search, they'd win every time)
        boolean[] anySlot = new boolean[TOOLS];
        for (int slot = 0; slot < TOOLS; slot++) {
            if (!p.hasMixer() && p.clientAnyColor(slot)) {
                anySlot[slot] = true;
                feeds[slot] = -1;
            }
        }
        boolean[] wantsMix = new boolean[TOOLS + 1];
        for (int t = 0; t < TOOLS; t++) {
            int want = t < sourceColors.length ? sourceColors[t] : -1;
            if (want < 0) {
                continue;
            }
            int best = -1;
            long bestD = Long.MAX_VALUE;
            for (int slot = 0; slot < TOOLS; slot++) {
                if (feeds[slot] < 0) {
                    continue;
                }
                long d = colourDistance(want, feeds[slot]);
                if (d < bestD) {
                    bestD = d;
                    best = slot;
                }
            }
            if (best >= 0) {
                map[t + 1] = best + 1;
            }
            if (anyMix && (best < 0 || bestD > 0)) {
                wantsMix[t + 1] = true; // the mixer's creative spool makes it exactly
                continue;
            }
            if (p.hasMixer() && p.clientMixerReady() && best >= 0 && bestD > 1500) {
                int blend = ColorMix.closest(want, p.clientMixFeeds());
                if (blend >= 0 && colourDistance(want, blend) * 10 < bestD * 6) {
                    wantsMix[t + 1] = true; // blending gets clearly closer than any single spool
                }
            }
        }
        for (int src = 1; src <= TOOLS; src++) {
            if (wantsMix[src]) {
                int id = freeToolId(map, mixOut, src, -1, used);
                map[src] = id;
                mixOut[id - 1] = sourceColors[src - 1];
            }
        }
        // no mixer: give colours to the any-colour slots, worst-matched colours first
        boolean any = false;
        for (boolean b : anySlot) {
            any |= b;
        }
        if (any) {
            Integer[] order = new Integer[TOOLS];
            long[] miss = new long[TOOLS];
            for (int t = 0; t < TOOLS; t++) {
                order[t] = t;
                int want = t < sourceColors.length ? sourceColors[t] : -1;
                if (want < 0 || !used[t + 1]) {
                    miss[t] = -1;
                    continue;
                }
                long bestD = Long.MAX_VALUE;
                for (int slot = 0; slot < TOOLS; slot++) {
                    if (feeds[slot] >= 0) {
                        bestD = Math.min(bestD, colourDistance(want, feeds[slot]));
                    }
                }
                miss[t] = bestD;
            }
            Arrays.sort(order, (a, b) -> Long.compare(miss[b], miss[a]));
            int slot = 0;
            for (int t : order) {
                if (miss[t] <= 0) {
                    continue; // no colour, unused, or a spool already matches it exactly
                }
                while (slot < TOOLS && !anySlot[slot]) {
                    slot++;
                }
                if (slot >= TOOLS) {
                    break;
                }
                map[t + 1] = slot + 1;
                mixOut[slot] = sourceColors[t];
                slot++;
            }
        }
        return map;
    }

    /**
     * A tool number for a mixed colour: one no other model colour prints with (plain or mixed),
     * preferring numbers whose slot is empty so it's clear on the printer.
     */
    private static int freeToolId(int[] map, int[] mix, int src, int avoid, boolean[] used) {
        boolean[] taken = new boolean[TOOLS + 1];
        for (int r = 1; r <= TOOLS; r++) {
            if (r != src && used[r]) {
                taken[map[r]] = true;
            }
        }
        for (int i = 0; i < TOOLS; i++) {
            if (mix[i] >= 0 && map[src] != i + 1) {
                taken[i + 1] = true;
            }
        }
        for (int id = TOOLS; id >= 1; id--) { // from the top: T8, T7... are usually the empty ones
            if (!taken[id] && id != avoid) {
                return id;
            }
        }
        return map[src];
    }

    private static byte[] applyMap(byte[] source, int[] map) {
        byte[] out = new byte[source.length];
        for (int i = 0; i < source.length; i++) {
            int v = source[i] & 0xFF;
            out[i] = v > 0 && v <= TOOLS ? (byte) map[v] : source[i];
        }
        return out;
    }

    /**
     * Changes the mapping. Voxels still showing their mapped colour follow the new mapping; voxels
     * you painted by hand keep your paint.
     */
    private void remap(int[] newMap) {
        remap(newMap, S.mixTargets);
    }

    private void remap(int[] newMap, int[] newMix) {
        if (S.model == null || S.original == null) {
            return;
        }
        S.mixTargets = newMix.clone();
        byte[] raw = S.model.raw();
        for (int i = 0; i < raw.length; i++) {
            int src = S.original[i] & 0xFF;
            if (src > 0 && src <= TOOLS && (raw[i] & 0xFF) == S.map[src]) {
                raw[i] = (byte) newMap[src];
            }
        }
        S.map = newMap.clone();
        meshHash = Integer.MIN_VALUE;
    }

    /** Perceptual-ish colour distance (weighted RGB). */
    private static long colourDistance(int a, int b) {
        int rm = (((a >> 16) & 0xFF) + ((b >> 16) & 0xFF)) / 2;
        int dr = ((a >> 16) & 0xFF) - ((b >> 16) & 0xFF);
        int dg = ((a >> 8) & 0xFF) - ((b >> 8) & 0xFF);
        int db = (a & 0xFF) - (b & 0xFF);
        return (long) (2 + rm / 256.0) * 256 * dr * dr / 256 + 4L * dg * dg + (long) ((2 + (255 - rm) / 256.0) * db * db);
    }

    /** Loads a scan from the flash drive, resampled to the selected printer's detail level. */
    private void openUsb(PrintedModelData d) {
        laptopCrashRoll();
        PrinterBlockEntity p = printer();
        int res = p != null && p.clientResolution > 0 ? p.clientResolution : d.resolution();
        if (d.minResolution() > 0) {
            // a scan that needs a given detail is never shown blurrier than it was scanned: you see exactly
            // what the scanner saw, and Send asks for the right nozzle instead
            res = Math.max(res, d.minResolution());
        }
        VoxelModel model = d.toVoxelModel();
        if (model.resolution() != res) {
            model = model.resample(res);
        }
        S.file = null;
        S.usb = d;
        S.name = d.name();
        S.source = d.sourceItem();
        S.minRes = d.minResolution();
        S.scale = d.scale();
        S.original = model.raw().clone();
        Arrays.fill(S.rowColors, -1);
        int[] mix = noMix();
        S.map = autoMap(d.palette(), p, mix, usedFlags(S.original));
        S.mixTargets = mix;
        S.model = new VoxelModel(model.resolution(), applyMap(S.original, S.map));
        S.suggested = d.palette();
        S.undo.clear();
        S.status = mixerReport();
        if (S.minRes > 0 && (p == null || p.clientResolution < S.minRes)) {
            S.status = nozzleNeeded();
        }
        meshHash = Integer.MIN_VALUE;
        mapOpen = true; // like a slicer: check which filament each scanned colour uses
        updateWidgets();
    }

    /**
     * Status and warnings as a readable banner across the top of the preview: wrapped onto as many
     * lines as needed, on a dark panel, with a coloured stripe (orange = needs attention, red = can't
     * print, green = done).
     */
    private void renderMessages(GuiGraphics g, int hx, @Nullable PrinterBlockEntity p) {
        java.util.List<String> msgs = new java.util.ArrayList<>();
        java.util.List<Integer> cols = new java.util.ArrayList<>();
        if (!S.status.isEmpty()) {
            msgs.add(S.status);
            cols.add(statusColor(S.status));
        }
        if (p != null && S.model != null && p.clientResolution != S.model.resolution() && S.minRes == 0) {
            msgs.add(Component.translatable("printcraft.ws.res_mismatch").getString());
            cols.add(Ui.BAD);
        }
        if (S.scale > 1 && (p == null || S.scale > p.tier().buildBlocks()) && !S.status.contains("Delta")) {
            msgs.add(Component.translatable(S.scale >= 3 ? "printcraft.ws.statue_xl" : "printcraft.ws.statue", S.scale).getString());
            cols.add(0xFFFFD27F);
        }
        if (msgs.isEmpty()) {
            return;
        }
        int x0 = hx - 1, x1 = imageWidth - 7, w = x1 - x0 - 10;
        java.util.List<net.minecraft.util.FormattedCharSequence> lines = new java.util.ArrayList<>();
        java.util.List<Integer> lineCols = new java.util.ArrayList<>();
        for (int i = 0; i < msgs.size(); i++) {
            for (net.minecraft.util.FormattedCharSequence l : font.split(Component.literal(msgs.get(i)), w)) {
                lines.add(l);
                lineCols.add(cols.get(i));
            }
        }
        int y0 = 15, h = lines.size() * 10 + 5;
        g.pose().pushPose();
        g.pose().translate(0, 0, 300);
        g.fill(x0, y0, x1, y0 + h, 0xF0101318);
        g.fill(x0, y0, x1, y0 + 1, 0xFF2A2F38);
        g.fill(x0, y0 + h - 1, x1, y0 + h, 0xFF2A2F38);
        int y = y0 + 3;
        for (int i = 0; i < lines.size(); i++) {
            g.fill(x0, y - 2, x0 + 3, y + 9, lineCols.get(i));
            g.drawString(font, lines.get(i), x0 + 7, y, lineCols.get(i), false);
            y += 10;
        }
        g.pose().popPose();
    }

    private static int statusColor(String st) {
        String l = st.toLowerCase(Locale.ROOT);
        if (l.startsWith("sent") || l.startsWith("saved") || l.startsWith("loaded") || l.startsWith("copied")
                || l.contains("\u2713") || l.contains("\u2714")) {
            return 0xFF7FE3A0;
        }
        if (l.contains("can't") || l.contains("cannot") || l.contains("needs") || l.contains("no ")
                || l.contains("missing") || l.contains("too ")) {
            return 0xFFFFA040;
        }
        return 0xFFE8E8E8;
    }

    /** Details that travel with the model: the item it was scanned from and the detail it needs. */
    private static String extraInfo() {
        StringBuilder sb = new StringBuilder();
        if (S.source != null && !S.source.isEmpty()) {
            sb.append("src=").append(S.source);
        }
        if (S.minRes > 0) {
            if (sb.length() > 0) {
                sb.append(';');
            }
            sb.append("minres=").append(S.minRes);
        }
        if (S.scale > 1) {
            if (sb.length() > 0) {
                sb.append(';');
            }
            sb.append("scale=").append(S.scale);
        }
        return sb.toString();
    }

    /** "This scan needs a 0.2 mm nozzle (32 detail); <printer> has 16." */
    private String nozzleNeeded() {
        String need = "0.2 mm";
        for (int i = com.evoled.printcraft.common.item.NozzleItem.Size.values().length - 1; i >= 0; i--) {
            com.evoled.printcraft.common.item.NozzleItem.Size sz = com.evoled.printcraft.common.item.NozzleItem.Size.values()[i];
            if (sz.resolution >= S.minRes) {
                need = sz.label();
                break;
            }
        }
        PrinterBlockEntity p = printer();
        if (p != null && p.tier().worldPrinter()) {
            return Component.translatable("printcraft.ws.needs_area", S.minRes, printerName(p), p.clientResolution).getString();
        }
        return Component.translatable("printcraft.ws.needs_nozzle", need, S.minRes,
                p == null ? "-" : printerName(p), p == null ? 0 : p.clientResolution).getString();
    }

    private void scanPrinters() {
        printers.clear();
        if (minecraft == null || minecraft.level == null) {
            return;
        }
        BlockPos ws = menu.workstationPos();
        int range = WorkstationBlock.RANGE;
        ChunkPos c0 = new ChunkPos(ws.offset(-range, 0, -range));
        ChunkPos c1 = new ChunkPos(ws.offset(range, 0, range));
        for (int cx = c0.x; cx <= c1.x; cx++) {
            for (int cz = c0.z; cz <= c1.z; cz++) {
                LevelChunk chunk = minecraft.level.getChunkSource().getChunk(cx, cz, false);
                if (chunk == null) {
                    continue;
                }
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (be instanceof PrinterBlockEntity p && p.getBlockPos().distSqr(ws) <= (double) range * range) {
                        printers.add(p);
                    }
                }
            }
        }
        printers.sort(Comparator.comparingDouble(p -> p.getBlockPos().distSqr(ws)));
        if (printer() == null && !printers.isEmpty()) {
            S.printer = printers.get(0).getBlockPos().asLong();
        }
    }

    @Nullable
    private PrinterBlockEntity printer() {
        for (PrinterBlockEntity p : printers) {
            if (p.getBlockPos().asLong() == S.printer && !p.isRemoved()) {
                return p;
            }
        }
        return null;
    }

    private void cyclePrinter(int dir) {
        if (printers.isEmpty()) {
            scanPrinters();
            return;
        }
        int cur = -1;
        for (int k = 0; k < printers.size(); k++) {
            if (printers.get(k).getBlockPos().asLong() == S.printer) {
                cur = k;
            }
        }
        int next = Math.floorMod(cur + dir, printers.size());
        selectPrinter(printers.get(next));
    }

    private void selectPrinter(PrinterBlockEntity p) {
        boolean changed = S.printer != p.getBlockPos().asLong();
        S.printer = p.getBlockPos().asLong();
        if (changed && S.model != null && p.clientResolution > 0 && p.clientResolution != S.model.resolution()) {
            S.status = Component.translatable("printcraft.ws.reslice").getString();
            if (S.file != null) {
                openFile(S.file); // re-slice at the new printer's detail
            } else if (S.usb != null) {
                openUsb(S.usb);
            }
        }
        updateWidgets();
    }

    /** Short display name: tier + its number among printers of that tier, nearest first. */
    private String printerName(PrinterBlockEntity p) {
        if (p.device().assigned()) {
            return p.device().name(); // its network name
        }
        int n = 0;
        for (PrinterBlockEntity o : printers) {
            if (o.tier() == p.tier()) {
                n++;
            }
            if (o == p) {
                break;
            }
        }
        return Component.translatable("printcraft.tier." + p.tier().id()).getString() + " #" + n;
    }

    private void updateWidgets() {
        PrinterBlockEntity p = printer();
        if (supportsButton != null) {
            boolean on = p != null && p.supports();
            supportsButton.setMessage(Component.translatable(on ? "printcraft.ws.sup_on" : "printcraft.ws.sup_off")
                    .withStyle(on ? net.minecraft.ChatFormatting.GREEN : net.minecraft.ChatFormatting.GRAY));
            supportsButton.active = p != null && !p.tier().worldPrinter() && !p.mode().isRunning()
                    && p.mode() != Mode.PAUSED;
        }
        for (Button rb : remoteButtons) {
            if (rb != null) {
                rb.active = p != null;
            }
        }
        if (p != null && remoteButtons[0] != null) {
            Mode m = p.mode();
            boolean running = m == Mode.PRINTING || m == Mode.HEATING || m == Mode.LEVELING || m == Mode.SWAPPING;
            remoteButtons[0].active = !running && (p.job() != null);
            remoteButtons[1].active = running;
            remoteButtons[2].active = running || m == Mode.PAUSED;
            remoteButtons[3].active = p.tier().autoLevel && !running && m != Mode.PAUSED;
        }
        updateStorageButtons();
        if (ejectButton != null) {
            ejectButton.active = station() != null && !station().drive().isEmpty();
        }
        if (prepareTab != null) {
            prepareTab.active = devicesOpen;
            devicesTab.active = !devicesOpen;
        }
        for (int i = 0; i < 3; i++) {
            if (toolButtons[i] != null) {
                toolButtons[i].active = S.tool != Tool.values()[i];
            }
        }
        if (editButtons[0] != null) {
            boolean editable = canEdit();
            if (!editable && S.tool.ordinal() >= 3) {
                S.tool = Tool.BRUSH;
            }
            for (int e = 0; e < editButtons.length; e++) {
                Tool et = Tool.values()[3 + e];
                editButtons[e].active = editable && (S.tool != et || et == Tool.SHAPE);
                if (et == Tool.SHAPE) {
                    editButtons[e].setMessage(Component.literal(switch (shape) {
                        case CUBE -> "\u25A0";
                        case SPHERE -> "\u25CF";
                        case CYLINDER -> "\u25AE";
                    }));
                }
                editButtons[e].setTooltip(Tooltip.create(Component.translatable(editable
                        ? new String[]{"printcraft.ws.add_tip", "printcraft.ws.remove_tip", "printcraft.ws.shape_tip"}[e]
                        : "printcraft.ws.edit_locked")));
            }
        }
        if (sendButton != null) {
            sendButton.active = S.model != null && p != null && !S.busy && p.clientResolution == S.model.resolution();
            boolean export = canExport() && !devicesOpen;
            if (exportButton != null) {
                exportButton.visible = export;
                exportButton.active = S.model != null;
                sendButton.setWidth(export ? 73 : 114);
                sendButton.setMessage(Component.translatable(export ? "printcraft.ws.send_short" : "printcraft.ws.send"));
            }
        }
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (netRefresh > 0 && --netRefresh == 0 && netOpen && station() != null) {
            netName.setValue(station().device().name());
            netMac.setValue(station().device().mac());
        }
        WorkstationBlockEntity wsBe = station();
        int driveNow = wsBe != null && !wsBe.drive().isEmpty() ? 1 : 0;
        String noPrinter = Component.translatable("printcraft.ws.mix_report.no_printer").getString();
        if (S.status != null && S.status.endsWith(noPrinter) && printer() != null) {
            // the report was made before the printers were found: redo it
            S.status = S.status.substring(0, S.status.length() - noPrinter.length()) + mixerReport();
        }
        if (driveNow == 1 && lastDrive != 1) {
            if (printers.isEmpty()) {
                scanPrinters();
            }
            // a USB drive was plugged in (or was already in when the screen opened): report the mixer
            S.status = Component.translatable("printcraft.ws.usb_connected").getString() + "  \u00B7  " + mixerReport();
        }
        lastDrive = driveNow;
        if (--rescan <= 0) {
            rescan = 40; // pick up printers placed or broken while the screen is open
            scanPrinters();
        }
        updateWidgets();
    }

    // ================================================================== file / model

    private void openSelected() {
        if (selectedFile < 0 || selectedFile >= entryCount()) {
            return;
        }
        PrintedModelData stored = storedEntry(selectedFile);
        if (stored != null) {
            openUsb(stored);
            String from = Component.translatable(entryKind(selectedFile) == 0 ? "printcraft.ws.opened_usb"
                    : "printcraft.ws.opened_pc").getString();
            PrinterBlockEntity cur = printer();
            S.status = S.minRes > 0 && (cur == null || cur.clientResolution < S.minRes) ? nozzleNeeded()
                    : from + "  \u00B7  " + mixerReport();
        } else {
            openFile(files.get(selectedFile - usbRows() - pcRows()));
        }
    }

    private void openFile(Path file) {
        if (S.busy) {
            return;
        }
        PrinterBlockEntity p = printer();
        int res = p != null && p.clientResolution > 0 ? p.clientResolution : 16;
        S.busy = true;
        S.status = Component.translatable("printcraft.ws.slicing").getString();
        CompletableFuture.supplyAsync(() -> {
            PrintedModelData embedded = GcodeLibrary.embeddedModel(file);
            if (embedded != null) {
                return (Object) embedded; // PrintCraft G-code: open the exact model, colours and all
            }
            try (Reader reader = GcodeLibrary.open(file)) {
                ParsedGcode g = GcodeParser.parse(reader);
                if (g.isEmpty()) {
                    throw new IllegalStateException("No extrusion moves found");
                }
                return (Object) Voxelizer.voxelize(g, res);
            } catch (Exception ex) {
                throw new RuntimeException(ex.getMessage(), ex);
            }
        }, Util.backgroundExecutor()).whenComplete((result, error) -> {
            if (minecraft == null) {
                return;
            }
            minecraft.execute(() -> {
                S.busy = false;
                if (error != null) {
                    Throwable root = error;
                    while (root.getCause() != null) {
                        root = root.getCause();
                    }
                    S.status = "Error: " + root.getMessage();
                    return;
                }
                if (result instanceof PrintedModelData stored) {
                    openUsb(stored);
                    S.status = Component.translatable("printcraft.ws.opened_pcgcode", stored.name()).getString()
                            + "  \u00B7  " + S.status;
                    updateWidgets();
                    return;
                }
                VoxelModel model = (VoxelModel) result;
                S.file = file;
                S.usb = null;
                S.source = "";
                S.minRes = 0;
                S.scale = 1;
                S.suggested = null;
                S.name = GcodeLibrary.displayName(file);
                S.model = model;
                S.original = model.raw().clone();
                S.map = identityMap();
                S.mixTargets = noMix();
                Arrays.fill(S.rowColors, -1);
                S.undo.clear();
                S.status = "";
                meshHash = Integer.MIN_VALUE;
                updateWidgets();
            });
        });
    }

    private void pushUndo() {
        if (S.model == null) {
            return;
        }
        byte[] raw = S.model.raw();
        int extra = S.original != null && S.original.length == raw.length ? raw.length : 0;
        byte[] entry = Arrays.copyOf(raw, raw.length + TOOLS + 1 + TOOLS * 4 + extra);
        if (extra > 0) {
            System.arraycopy(S.original, 0, entry, raw.length + TOOLS + 1 + TOOLS * 4, extra);
        }
        for (int i = 0; i <= TOOLS; i++) {
            entry[raw.length + i] = (byte) S.map[i];
        }
        for (int i = 0; i < TOOLS; i++) {
            int v = S.mixTargets[i];
            int o = raw.length + TOOLS + 1 + i * 4;
            entry[o] = (byte) (v >> 24);
            entry[o + 1] = (byte) (v >> 16);
            entry[o + 2] = (byte) (v >> 8);
            entry[o + 3] = (byte) v;
        }
        S.undo.push(entry);
        while (S.undo.size() > 30) {
            S.undo.removeLast();
        }
    }

    private void undo() {
        if (S.model != null && !S.undo.isEmpty()) {
            byte[] prev = S.undo.pop();
            int n = S.model.raw().length;
            System.arraycopy(prev, 0, S.model.raw(), 0, Math.min(n, prev.length));
            if (prev.length == n + TOOLS + 1 + TOOLS * 4 + n && S.original != null && S.original.length == n) {
                System.arraycopy(prev, n + TOOLS + 1 + TOOLS * 4, S.original, 0, n);
            }
            if (prev.length >= n + TOOLS + 1 + TOOLS * 4) {
                for (int i = 0; i <= TOOLS; i++) {
                    S.map[i] = prev[n + i];
                }
                for (int i = 0; i < TOOLS; i++) {
                    int o = n + TOOLS + 1 + i * 4;
                    S.mixTargets[i] = (prev[o] << 24) | ((prev[o + 1] & 0xFF) << 16) | ((prev[o + 2] & 0xFF) << 8)
                            | (prev[o + 3] & 0xFF);
                }
            }
            meshHash = Integer.MIN_VALUE;
        }
    }

    private void resetColors() {
        if (S.model != null && S.original != null) {
            pushUndo();
            byte[] mapped = applyMap(S.original, S.map);
            System.arraycopy(mapped, 0, S.model.raw(), 0, mapped.length);
            meshHash = Integer.MIN_VALUE;
        }
    }

    private void send() {
        laptopCrashRoll();
        PrinterBlockEntity p = printer();
        if (S.model == null || p == null) {
            return;
        }
        // like a slicer: don't send a job that uses an empty slot, open the mapping instead
        int[] counts = new int[TOOLS];
        for (byte b : S.model.raw()) {
            int v = b & 0xFF;
            if (v > 0 && v <= TOOLS) {
                counts[v - 1]++;
            }
        }
        for (int i = 0; i < TOOLS; i++) {
            if (counts[i] > 0 && !loaded(i) && !mapOpen) {
                mapOpen = true;
                S.status = Component.translatable("printcraft.ws.map_needed").getString();
                return;
            }
        }
        if (S.scale > p.tier().buildBlocks()) {
            // a life-size statue needs a printer tall enough to hold it
            S.status = Component.translatable(S.scale >= 3 ? "printcraft.ws.needs_delta_xl" : "printcraft.ws.needs_delta",
                    S.scale, printerName(p)).getString();
            return;
        }
        if (S.minRes > p.clientResolution) {
            // a detailed structure scan needs a fine enough nozzle
            S.status = nozzleNeeded();
            return;
        }
        mapOpen = false;
        boolean anyMix = false;
        for (int m : S.mixTargets) {
            anyMix |= m >= 0;
        }
        boolean anySpool = false;
        for (int i = 0; i < TOOLS; i++) {
            anySpool |= S.mixTargets[i] >= 0 && p.clientAnyColor(i);
        }
        int[] mix = anyMix && (p.hasMixer() || anySpool) ? S.mixTargets : new int[0];
        ClientUploader.sendModel(S.model, menu.containerId, S.name, p.getBlockPos().asLong(), mix, extraInfo());
        S.status = Component.translatable("printcraft.ws.sent",
                Component.translatable("printcraft.tier." + p.tier().id())).getString();
    }

    /** Colours of every filament the selected printer can reach (its heads/spool and all AMS slots). */
    private VoxelModel supportFor;
    private int supportForCount = -1;
    private final int[] supportCache = new int[2];

    /** For the open model: support voxels it would need, and its overhanging voxels. */
    private int[] supportInfo() {
        int filled = S.model == null ? -1 : S.model.filledCount();
        if (S.model != supportFor || filled != supportForCount) { // edits change the count
            supportFor = S.model;
            supportForCount = filled;
            supportCache[0] = 0;
            supportCache[1] = 0;
            if (S.model != null) {
                byte[] raw = S.model.raw();
                int res = S.model.resolution();
                supportCache[0] = com.evoled.printcraft.core.Supports.count(
                        com.evoled.printcraft.core.Supports.withSupports(raw, res));
                for (int n : com.evoled.printcraft.core.Supports.overhangsPerLayer(raw, res)) {
                    supportCache[1] += n;
                }
            }
        }
        return supportCache;
    }

    private int[] palette() {
        PrinterBlockEntity p = printer();
        int[] out = new int[TOOLS];
        int[] feeds = p == null ? noMix() : p.clientMixFeeds();
        for (int i = 0; i < TOOLS; i++) {
            int c = p == null ? -1 : p.clientSpoolColor(i);
            out[i] = c >= 0 ? c : DEFAULT_COLORS[i];
            if (isMixTool(i)) {
                // a creative any-colour spool (on the tool, or feeding the mixer) makes the exact colour
                out[i] = p.clientAnyColor(i) || (p.hasMixer() && p.clientAnyMixFeed()) ? S.mixTargets[i]
                        : mixPreview(S.mixTargets[i], feeds);
            }
        }
        return out;
    }

    /** Whether this tool number is a blended colour (Colour Mixer). */
    private boolean isMixTool(int tool) {
        PrinterBlockEntity p = printer();
        return p != null && (p.hasMixer() || p.clientAnyColor(tool)) && tool >= 0 && tool < TOOLS && S.mixTargets[tool] >= 0;
    }

    private int mixKey;
    private final int[] mixCache = new int[TOOLS];

    /** What the mixer will actually make for a target colour with the loaded filaments (cached). */
    private int mixPreview(int target, int[] feeds) {
        int key = Arrays.hashCode(feeds) * 31 + Arrays.hashCode(S.mixTargets);
        if (key != mixKey) {
            mixKey = key;
            Arrays.fill(mixCache, -2);
        }
        for (int i = 0; i < TOOLS; i++) {
            if (S.mixTargets[i] == target) {
                if (mixCache[i] == -2) {
                    int m = ColorMix.closest(target, feeds);
                    mixCache[i] = m < 0 ? target : m;
                }
                return mixCache[i];
            }
        }
        int m = ColorMix.closest(target, feeds);
        return m < 0 ? target : m;
    }

    /** Whether the printer actually has filament loaded for this tool. */
    private boolean loaded(int tool) {
        PrinterBlockEntity p = printer();
        if (isMixTool(tool)) {
            return p != null && (p.clientAnyColor(tool) || p.clientMixerReady());
        }
        return p != null && tool < p.toolCount() && p.clientSpoolColor(tool) >= 0;
    }

    private int swatchX(int i) {
        return 4 + (i % 4) * 29;
    }

    private int swatchY(int i) {
        return SW_Y + (i / 4) * (SW_H + 2);
    }

    /** Colour changes that purge (AMS swaps). Tool-changer swaps between its own heads are free. */
    private int purgeChanges(int res, PrinterTier tier) {
        if (S.model == null) {
            return 0;
        }
        int[] order = PrintPlan.buildOrder(res, S.model.raw());
        int n = 0, last = -1;
        for (int idx : order) {
            int t = S.model.raw()[idx] - 1;
            if (last >= 0 && t != last) {
                boolean headSwap = tier.heads > 1 && t < tier.heads && last < tier.heads;
                if (!headSwap) {
                    n++;
                }
            }
            last = t;
        }
        return n;
    }

    // ================================================================== painting

    private void applyTool(int[] hit) {
        VoxelModel m = S.model;
        if (m == null || hit == null) {
            return;
        }
        int res = m.resolution();
        byte value = (byte) (S.color + 1);
        byte[] v = m.raw();
        switch (S.tool) {
            case BRUSH -> {
                int r = S.brush;
                for (int dy = -r; dy <= r; dy++) {
                    for (int dz = -r; dz <= r; dz++) {
                        for (int dx = -r; dx <= r; dx++) {
                            if (dx * dx + dy * dy + dz * dz > r * r + r) {
                                continue;
                            }
                            int x = hit[0] + dx, y = hit[1] + dy, z = hit[2] + dz;
                            if (x < 0 || y < 0 || z < 0 || x >= res || y >= res || z >= res) {
                                continue;
                            }
                            int i = m.index(x, y, z);
                            if (v[i] != 0) {
                                v[i] = value;
                            }
                        }
                    }
                }
            }
            case FILL -> {
                int start = m.index(hit[0], hit[1], hit[2]);
                byte from = v[start];
                if (from == value) {
                    return;
                }
                ArrayDeque<Integer> q = new ArrayDeque<>();
                q.add(start);
                v[start] = value;
                int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
                while (!q.isEmpty()) {
                    int i = q.poll();
                    int x = i % res, z = (i / res) % res, y = i / (res * res);
                    for (int[] d : dirs) {
                        int nx = x + d[0], ny = y + d[1], nz = z + d[2];
                        if (nx < 0 || ny < 0 || nz < 0 || nx >= res || ny >= res || nz >= res) {
                            continue;
                        }
                        int ni = m.index(nx, ny, nz);
                        if (v[ni] == from) {
                            v[ni] = value;
                            q.add(ni);
                        }
                    }
                }
            }
            case ADD, REMOVE, SHAPE -> {
                if (!canEdit()) {
                    return;
                }
                boolean remove = S.tool == Tool.REMOVE;
                byte put = remove ? 0 : value;
                int r = S.tool == Tool.SHAPE ? Math.max(1, S.brush + 1) : S.brush;
                byte[] orig = S.original != null && S.original.length == v.length ? S.original : null;
                for (int dy = -r; dy <= (S.tool == Tool.SHAPE && shape == Shape.CYLINDER ? 2 * r : r); dy++) {
                    for (int dz = -r; dz <= r; dz++) {
                        for (int dx = -r; dx <= r; dx++) {
                            boolean in;
                            if (S.tool == Tool.SHAPE) {
                                in = switch (shape) {
                                    case CUBE -> true;
                                    case SPHERE -> dx * dx + dy * dy + dz * dz <= r * r + r;
                                    case CYLINDER -> dy >= 0 && dx * dx + dz * dz <= r * r + r; // standing up from the click
                                };
                            } else {
                                in = dx * dx + dy * dy + dz * dz <= r * r + r;
                            }
                            int x = hit[0] + dx, y = hit[1] + dy, z = hit[2] + dz;
                            if (!in || x < 0 || y < 0 || z < 0 || x >= res || y >= res || z >= res) {
                                continue;
                            }
                            int i = m.index(x, y, z);
                            if (!remove && S.tool == Tool.ADD && v[i] != 0) {
                                continue; // adding only fills empty space
                            }
                            v[i] = put;
                            if (orig != null) {
                                orig[i] = put;
                            }
                        }
                    }
                }
            }
            case LAYER -> {
                for (int y = hit[1]; y < res; y++) {
                    for (int z = 0; z < res; z++) {
                        for (int x = 0; x < res; x++) {
                            int i = m.index(x, y, z);
                            if (v[i] != 0) {
                                v[i] = value;
                            }
                        }
                    }
                }
            }
        }
        meshHash = Integer.MIN_VALUE;
    }

    // ================================================================== view transform + picking

    private int vx0() {
        return leftPos + SIDEBAR + 2;
    }

    private int vy0() {
        return topPos + 16;
    }

    private int vx1() {
        return leftPos + imageWidth - 4;
    }

    private int vy1() {
        return topPos + imageHeight - 28;
    }

    private Matrix4f viewMatrix() {
        float cx = (vx0() + vx1()) / 2f, cy = (vy0() + vy1()) / 2f;
        float size = Math.min(vx1() - vx0(), vy1() - vy0()) * 0.62f * S.zoom;
        return new Matrix4f()
                .translate(cx, cy, 250)
                .scale(size, -size, size)
                .rotateX((float) Math.toRadians(S.pitch))
                .rotateY((float) Math.toRadians(S.yaw))
                .translate(-0.5f, -0.5f, -0.5f);
    }

    /**
     * Where Add and Shape put things: the empty cell just in front of the surface under the mouse, or
     * the cell on the build plate (y = 0) if the ray doesn't hit the model.
     */
    @Nullable
    private int[] pickPlace(double mx, double my) {
        VoxelModel m = S.model;
        if (m == null) {
            return null;
        }
        int res = m.resolution();
        int[] hit = pick(mx, my);
        Matrix4f inv = viewMatrix().invert();
        Vector3f a = inv.transformPosition(new Vector3f((float) mx, (float) my, 2000));
        Vector3f b = inv.transformPosition(new Vector3f((float) mx, (float) my, -2000));
        double ox = a.x * res, oy = a.y * res, oz = a.z * res;
        double dx = (b.x - a.x) * res, dy = (b.y - a.y) * res, dz = (b.z - a.z) * res;
        if (hit != null) {
            // step back along the ray to the cell before the hit voxel
            double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
            double cx = hit[0] + 0.5, cy = hit[1] + 0.5, cz = hit[2] + 0.5;
            double ax = Math.abs(dx), ay = Math.abs(dy), az = Math.abs(dz);
            int[] prev = hit.clone();
            // the face the ray came through is on the axis it travels most along, entering against its direction
            double tx = ax < 1e-9 ? Double.MAX_VALUE : ((dx > 0 ? hit[0] : hit[0] + 1) - ox) / dx;
            double ty = ay < 1e-9 ? Double.MAX_VALUE : ((dy > 0 ? hit[1] : hit[1] + 1) - oy) / dy;
            double tz = az < 1e-9 ? Double.MAX_VALUE : ((dz > 0 ? hit[2] : hit[2] + 1) - oz) / dz;
            double tEnter = Math.max(tx == Double.MAX_VALUE ? -1 : tx, Math.max(ty == Double.MAX_VALUE ? -1 : ty,
                    tz == Double.MAX_VALUE ? -1 : tz));
            if (tEnter == tx) {
                prev[0] -= dx > 0 ? 1 : -1;
            } else if (tEnter == ty) {
                prev[1] -= dy > 0 ? 1 : -1;
            } else {
                prev[2] -= dz > 0 ? 1 : -1;
            }
            if (prev[0] < 0 || prev[1] < 0 || prev[2] < 0 || prev[0] >= res || prev[1] >= res || prev[2] >= res) {
                return null;
            }
            return prev;
        }
        // no model under the mouse: the build plate
        if (Math.abs(dy) < 1e-9) {
            return null;
        }
        double t = (0.0 - oy) / dy;
        int x = (int) Math.floor(ox + dx * t), z = (int) Math.floor(oz + dz * t);
        return x >= 0 && z >= 0 && x < res && z < res ? new int[]{x, 0, z} : null;
    }

    /** Ray-casts the mouse into the voxel grid; returns {x,y,z} of the first filled voxel or null. */
    @Nullable
    private int[] pick(double mx, double my) {
        VoxelModel m = S.model;
        if (m == null || mx < vx0() || mx > vx1() || my < vy0() || my > vy1()) {
            return null;
        }
        Matrix4f inv = viewMatrix().invert();
        Vector3f a = inv.transformPosition(new Vector3f((float) mx, (float) my, 2000));
        Vector3f b = inv.transformPosition(new Vector3f((float) mx, (float) my, -2000));
        int res = m.resolution();
        double ox = a.x * res, oy = a.y * res, oz = a.z * res;
        double dx = (b.x - a.x) * res, dy = (b.y - a.y) * res, dz = (b.z - a.z) * res;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        dx /= len;
        dy /= len;
        dz /= len;
        // clip to the grid box
        double t0 = 0, t1 = len;
        double[] o = {ox, oy, oz}, d = {dx, dy, dz};
        for (int k = 0; k < 3; k++) {
            if (Math.abs(d[k]) < 1e-9) {
                if (o[k] < 0 || o[k] > res) {
                    return null;
                }
            } else {
                double ta = (0 - o[k]) / d[k], tb = (res - o[k]) / d[k];
                t0 = Math.max(t0, Math.min(ta, tb));
                t1 = Math.min(t1, Math.max(ta, tb));
            }
        }
        if (t0 > t1) {
            return null;
        }
        double t = t0 + 1e-4;
        int x = (int) Math.floor(ox + dx * t), y = (int) Math.floor(oy + dy * t), z = (int) Math.floor(oz + dz * t);
        int sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
        double tdx = Math.abs(1 / dx), tdy = Math.abs(1 / dy), tdz = Math.abs(1 / dz);
        double px = ox + dx * t, py = oy + dy * t, pz = oz + dz * t;
        double tmx = dx == 0 ? Double.MAX_VALUE : ((sx > 0 ? Math.floor(px) + 1 - px : px - Math.floor(px)) * tdx);
        double tmy = dy == 0 ? Double.MAX_VALUE : ((sy > 0 ? Math.floor(py) + 1 - py : py - Math.floor(py)) * tdy);
        double tmz = dz == 0 ? Double.MAX_VALUE : ((sz > 0 ? Math.floor(pz) + 1 - pz : pz - Math.floor(pz)) * tdz);
        for (int steps = 0; steps < res * 3 + 3; steps++) {
            if (x >= 0 && y >= 0 && z >= 0 && x < res && y < res && z < res && m.get(x, y, z) != 0) {
                return new int[]{x, y, z};
            }
            if (tmx < tmy && tmx < tmz) {
                x += sx;
                tmx += tdx;
            } else if (tmy < tmz) {
                y += sy;
                tmy += tdy;
            } else {
                z += sz;
                tmz += tdz;
            }
            if (x < -1 || y < -1 || z < -1 || x > res || y > res || z > res) {
                return null;
            }
        }
        return null;
    }

    // ================================================================== drawing

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        g.fill(x, y, x + imageWidth, y + imageHeight, Ui.BORDER);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + imageHeight - 1, Ui.BG);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + 2, Ui.ACCENT);
        if (devicesOpen) {
            renderDevices(g, mouseX, mouseY);
            if (netOpen) {
                renderNetworkPanel(g);
            }
            return;
        }
        // sidebar file list
        int lx = x + 4, ly = y + 16;
        Ui.panel(g, lx - 1, ly - 1, lx + 115, ly + 81);
        for (int row = 0; row < 8; row++) {
            int i = fileScroll + row;
            if (i >= entryCount()) {
                break;
            }
            int ry = ly + row * 10;
            int kind = entryKind(i);
            if (kind == 0) {
                g.fill(lx, ry, lx + 114, ry + 10, 0x403D8BFF);
            } else if (kind == 1) {
                g.fill(lx, ry, lx + 114, ry + 10, 0x303FCF6A);
            }
            if (i == selectedFile) {
                g.fill(lx, ry, lx + 114, ry + 10, 0x8000AE42);
            } else if (mouseX >= lx && mouseX < lx + 114 && mouseY >= ry && mouseY < ry + 10) {
                g.fill(lx, ry, lx + 114, ry + 10, 0x30FFFFFF);
            }
        }
        // colour swatches
        int[] pal = palette();
        for (int i = 0; i < TOOLS; i++) {
            int sx = x + swatchX(i), sy = y + swatchY(i);
            g.fill(sx - 1, sy - 1, sx + SW_W + 1, sy + SW_H + 1, i == S.color ? 0xFFFFFFFF : Ui.BORDER);
            g.fill(sx, sy, sx + SW_W, sy + SW_H, loaded(i) ? 0xFF000000 | pal[i] : 0xFF2A2D33);
            if (!loaded(i)) {
                // empty slot: show the colour faintly
                g.fill(sx + 2, sy + 2, sx + 6, sy + SW_H - 2, 0x80000000 | pal[i]);
            }
        }
        // viewport
        g.fill(vx0() - 1, vy0() - 1, vx1() + 1, vy1() + 1, Ui.BORDER);
        g.fill(vx0(), vy0(), vx1(), vy1(), 0xFF101318);
        if (saveOpen) {
            renderSavePanelBg(g);
        } else if (exportOpen) {
            renderExportPanelBg(g);
        } else {
            renderViewport(g, mouseX, mouseY);
        }
    }

    private void renderViewport(GuiGraphics g, int mouseX, int mouseY) {
        VoxelModel m = S.model;
        if (m == null) {
            return;
        }
        int[] pal = palette();
        int hash = java.util.Arrays.hashCode(m.raw()) * 31 + java.util.Arrays.hashCode(pal);
        if (mesh == null || hash != meshHash) {
            mesh = ModelMesh.build(m.resolution(), m.raw(), pal, null, 0);
            meshHash = hash;
        }
        hover = rotating ? null : pick(mouseX, mouseY);

        g.enableScissor(vx0(), vy0(), vx1(), vy1());
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.mulPose(viewMatrix());
        Lighting.setupFor3DItems();
        MultiBufferSource.BufferSource buffers = g.bufferSource();
        VertexConsumer vc = buffers.getBuffer(ModelMesh.renderType());
        // build plate under the model
        ModelMesh.box(pose.last(), vc, -0.05f, -0.03f, -0.05f, 1.05f, 0f, 1.05f, 0x2C2F35, LightTexture.FULL_BRIGHT,
                OverlayTexture.NO_OVERLAY);
        mesh.render(pose.last(), vc, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        if (hover != null) {
            float s = 1f / m.resolution();
            float pad = s * 0.08f;
            int c = pal[S.color];
            ModelMesh.box(pose.last(), vc, hover[0] * s - pad, hover[1] * s - pad, hover[2] * s - pad,
                    (hover[0] + 1) * s + pad, (hover[1] + 1) * s + pad, (hover[2] + 1) * s + pad,
                    brighten(c), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        }
        g.flush();
        pose.popPose();
        g.disableScissor();
    }

    private static int brighten(int c) {
        int r = Math.min(255, ((c >> 16) & 0xFF) + 70), gr = Math.min(255, ((c >> 8) & 0xFF) + 70), b = Math.min(255, (c & 0xFF) + 70);
        return (r << 16) | (gr << 8) | b;
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, 6, 5, Ui.TEXT, false);
        if (devicesOpen) {
            if (!netOpen) {
                renderDeviceLabels(g, mouseX, mouseY);
            }
            return;
        }
        boolean warned = false;
        // file names (a plugged-in flash drive shows first)
        for (int row = 0; row < 8; row++) {
            int i = fileScroll + row;
            if (i >= entryCount()) {
                break;
            }
            int kind = entryKind(i);
            g.drawString(font, font.plainSubstrByWidth(entryName(i), 110), 6, 17 + row * 10,
                    i == selectedFile ? 0xFFFFFFFF : kind == 0 ? (usbLabel(i).equals("USB") ? 0xFF8FC0FF : 0xFFFFC070)
                            : kind == 1 ? 0xFF9FE6B4 : Ui.TEXT, false);
        }
        int by = 16 + 83;
        PrinterBlockEntity sel = printer();
        if (!devicesOpen) {
            // selected printer, between the < > arrows
            int lx0 = 17, lx1 = 105, ly = by + 15;
            g.fill(lx0, ly, lx1, ly + 12, Ui.BORDER);
            g.fill(lx0 + 1, ly + 1, lx1 - 1, ly + 11, 0xFF15181D);
            String pn = sel == null ? Component.translatable("printcraft.ws.no_printer").getString() : printerName(sel);
            pn = font.plainSubstrByWidth(pn, lx1 - lx0 - 6);
            g.drawString(font, pn, (lx0 + lx1) / 2 - font.width(pn) / 2, ly + 2, sel == null ? Ui.WARN : Ui.TEXT, false);
        }
        g.drawString(font, Component.translatable("printcraft.ws.tools"), 4, by + 30, Ui.DIM, false);
        if (sel != null && sel.hasMixer()) {
            boolean ready = sel.clientMixerReady();
            String badge = Component.translatable(ready ? "printcraft.ws.badge_ready" : "printcraft.ws.badge_needs").getString();
            int bw = font.width(badge) + 6, bx = 118 - bw;
            g.fill(bx, by + 28, bx + bw, by + 39, ready ? 0xFF3FCF6A : 0xFFE0A030);
            g.fill(bx + 1, by + 29, bx + bw - 1, by + 38, 0xFF2A1838);
            g.drawString(font, badge, bx + 3, by + 30, ready ? 0xFFB9F5C9 : 0xFFFFD79A, false);
        }
        // (the size row holds the Add / Remove / Shape buttons on its left)
        String size = String.valueOf(S.brush + 1);
        g.drawString(font, size, 87 - font.width(size) / 2, by + 57, Ui.TEXT, false);
        int[] palLabels = palette();
        for (int i = 0; i < TOOLS; i++) {
            int c = palLabels[i];
            int lum = ((c >> 16) & 0xFF) * 3 + ((c >> 8) & 0xFF) * 6 + (c & 0xFF);
            int textColor = !loaded(i) ? Ui.DIM : lum > 1100 ? 0xFF101010 : 0xFFF0F0F0;
            g.drawString(font, "T" + (i + 1), swatchX(i) + 8, swatchY(i) + 2, textColor, false);
        }

        // header: model + printer
        int hx = SIDEBAR + 4;
        String head = S.model == null ? Component.translatable("printcraft.ws.no_model").getString()
                : S.name + "  " + S.model.resolution() + "³";
        int headW = imageWidth - hx - 118;
        g.drawString(font, font.plainSubstrByWidth(head, headW), hx, 5, Ui.TEXT, false);
        if (S.suggested != null && S.model != null) {
            // colours the scanner picked up, as a guide for which filaments to load
            int sx = hx + Math.min(headW, font.width(head)) + 6;
            for (int c : S.suggested) {
                if (c < 0 || sx > imageWidth - 124) {
                    continue;
                }
                g.fill(sx, 5, sx + 6, 12, 0xFF000000 | c);
                sx += 8;
            }
        }

        // stats footer
        PrinterBlockEntity p = printer();
        int fy = imageHeight - 25;
        if (S.model != null) {
            int[] counts = S.model.countsPerTool();
            int res = S.model.resolution();
            int total = S.model.filledCount();
            int changes = PrintPlan.countToolChanges(PrintPlan.buildOrder(res, S.model.raw()), S.model.raw());
            double grams = total * PrinterTier.gramsPerVoxel(res) * S.scale * S.scale * S.scale;
            StringBuilder sb = new StringBuilder();
            int[] pal = palette();
            int cx = hx;
            for (int i = 0; i < TOOLS; i++) {
                if (counts[i] == 0) {
                    continue;
                }
                g.fill(cx, fy, cx + 6, fy + 7, 0xFF000000 | pal[i]);
                String t = String.format(Locale.ROOT, "%.0fg", counts[i] * PrinterTier.gramsPerVoxel(res) * S.scale * S.scale * S.scale);
                g.drawString(font, t, cx + 8, fy, Ui.TEXT, false);
                cx += 12 + font.width(t);
            }
            int[] sup = supportInfo();
            boolean supOn = p != null && p.supportsActive();
            double supGrams = supOn ? sup[0] * com.evoled.printcraft.core.Supports.GRAMS * PrinterTier.gramsPerVoxel(res)
                    * S.scale * S.scale * S.scale : 0;
            sb.append(String.format(Locale.ROOT, "%.0fg total  ", grams + supGrams));
            if (supGrams > 0) {
                sb.append(Component.translatable("printcraft.ws.supports_grams", Math.round(supGrams)).getString()).append("  ");
            }
            sb.append(Component.translatable("printcraft.ws.changes", changes).getString());
            if (p != null) {
                PrinterTier tier = p.tier();
                boolean multi = p.toolCount() > 1;
                // a Colour Mixer meters colours into its chamber: no purges, no waste
                double waste = p != null && p.hasMixer() ? 0 : tier.primeGrams() + purgeChanges(res, tier) * tier.purgeGrams;
                sb.append(String.format(Locale.ROOT, "  waste ~%.0fg", waste));
                int secs = (int) Math.ceil((total + (supOn ? sup[0] * com.evoled.printcraft.core.Supports.TIME : 0))
                        / (tier.voxelsPerTick * 20.0));
                sb.append("  ~").append(Ui.time(secs));
                if (!multi && changes > 0) {
                    g.drawString(font, Component.translatable("printcraft.ws.single_colour"), hx, fy - 11, Ui.WARN, false);
                    warned = true;
                }
            }
            g.drawString(font, font.plainSubstrByWidth(sb.toString(), imageWidth - hx - 8), hx, fy + 12, Ui.DIM, false);
            if (p != null && !supOn && sup[1] > 0 && !warned && !p.tier().worldPrinter()) {
                // steep overhangs and supports are off: say so (they're switched on in the printer's Files tab)
                g.drawString(font, font.plainSubstrByWidth(Component.translatable("printcraft.ws.overhang_warn", sup[1]).getString(),
                        imageWidth - hx - 8), hx, fy - 11, Ui.WARN, false);
                warned = true;
            }
            for (int i = 0; i < TOOLS; i++) {
                if (counts[i] > 0 && !loaded(i) && p != null) {
                    g.fill(hx - 2, fy - 13, imageWidth - 6, fy - 1, 0xFF15181D);
                    g.drawString(font, Component.translatable("printcraft.ws.missing_filament", "T" + (i + 1)),
                            hx, fy - 11, Ui.BAD, false);
                    warned = true;
                    break;
                }
            }
        }
        if (!saveOpen && !exportOpen) {
            renderMessages(g, hx, p); // a window over the viewport hides the banner
        }
        if (!warned && !mapOpen) {
            g.drawString(font, font.plainSubstrByWidth(Component.translatable("printcraft.ws.controls").getString(),
                    imageWidth - hx - 10), hx + 2, vy1() - topPos - 10, 0xFF5A6070, false);
        }
        if (saveOpen) {
            renderSavePanelLabels(g, mouseX, mouseY);
        }
        if (exportOpen) {
            if (!canExport() || devicesOpen) {
                closeExport();
            } else {
                renderExportPanelLabels(g, mouseX, mouseY);
            }
        }
        if (mapOpen && S.model != null && S.original != null) {
            g.pose().pushPose();
            g.pose().translate(-leftPos, -topPos, 800);
            renderMapPanel(g, mouseX, mouseY);
            g.pose().popPose();
        }
    }

    // ================================================================== filament mapping

    private boolean mapOpen;
    /** Model colour whose target-colour picker is open, or 0. */
    private int pickRow;
    private static final int MAP_ROW = 18, MAP_CHIP = 17;
    /** Quick colours for the target picker: the 16 dye colours. */
    private static final int[] PICK = {0xF9FFFE, 0x9D9D97, 0x474F52, 0x1D1D21, 0x835432, 0xB02E26, 0xF9801D, 0xFED83D,
            0x80C71F, 0x5E7C16, 0x169C9C, 0x3AB3DA, 0x3C44AA, 0x8932B8, 0xC74EBD, 0xF38BAA};

    private static boolean[] usedFlags(@Nullable byte[] source) {
        boolean[] used = new boolean[TOOLS + 1];
        if (source != null) {
            for (byte b : source) {
                int v = b & 0xFF;
                if (v > 0 && v <= TOOLS) {
                    used[v] = true;
                }
            }
        }
        return used;
    }

    /** Model colours actually used, in order. */
    private int[] usedSources() {
        boolean[] used = usedFlags(S.original);
        int n = 0;
        int[] tmp = new int[TOOLS];
        for (int i = 1; i <= TOOLS; i++) {
            if (used[i]) {
                tmp[n++] = i;
            }
        }
        return Arrays.copyOf(tmp, n);
    }

    /** The colour each model colour should come out as (picked, else scanned, else unknown = -1). */
    private int[] rowTargets() {
        int[] t = noMix();
        for (int src = 1; src <= TOOLS; src++) {
            if (S.rowColors[src] >= 0) {
                t[src - 1] = S.rowColors[src];
            } else if (S.suggested != null && src - 1 < S.suggested.length) {
                t[src - 1] = S.suggested[src - 1];
            }
        }
        return t;
    }

    private boolean mixerFitted() {
        PrinterBlockEntity p = printer();
        return p != null && p.hasMixer();
    }

    private int chipCount() {
        PrinterBlockEntity p = printer();
        return Math.min(TOOLS, p == null ? TOOLS : Math.max(1, p.toolCount()));
    }

    /** Panel rectangle in screen coordinates: x0, y0, x1, y1. */
    private int[] mapRect() {
        int rows = Math.max(1, usedSources().length);
        int want = 100 + chipCount() * MAP_CHIP + (mixerFitted() ? 34 : 0) + 6;
        int w = Math.min(vx1() - vx0() - 12, Math.max(250, want));
        int h = 30 + rows * MAP_ROW + 22;
        int x0 = (vx0() + vx1()) / 2 - w / 2, y0 = Math.max(vy0() + 6, (vy0() + vy1()) / 2 - h / 2);
        return new int[]{x0, y0, x0 + w, y0 + h};
    }

    private int sourceColor(int src) {
        if (S.rowColors[src] >= 0) {
            return S.rowColors[src];
        }
        if (S.suggested != null && src - 1 < S.suggested.length && S.suggested[src - 1] >= 0) {
            return S.suggested[src - 1];
        }
        return DEFAULT_COLORS[src - 1];
    }

    private int mixChipX(int x0) {
        return x0 + 96 + chipCount() * MAP_CHIP + 4;
    }

    private boolean mixHoverTip;

    private void renderMapPanel(GuiGraphics g, int mouseX, int mouseY) {
        mixHoverTip = false;
        int[] r = mapRect();
        int x0 = r[0], y0 = r[1], x1 = r[2], y1 = r[3];
        g.fill(x0 - 1, y0 - 1, x1 + 1, y1 + 1, Ui.BORDER);
        g.fill(x0, y0, x1, y1, 0xF0191C21);
        g.fill(x0, y0, x1, y0 + 1, Ui.ACCENT);
        g.drawString(font, Component.translatable("printcraft.ws.map_title"), x0 + 6, y0 + 5, Ui.TEXT, false);
        if (mixerFitted()) {
            String mx = Component.translatable("printcraft.ws.map_mixer").getString();
            g.drawString(font, mx, x1 - 6 - font.width(mx), y0 + 5, 0xFFD58CFF, false);
        }
        String sub = Component.translatable(S.suggested != null ? "printcraft.ws.map_scan" : "printcraft.ws.map_file").getString();
        g.drawString(font, font.plainSubstrByWidth(sub, x1 - x0 - 12), x0 + 6, y0 + 16, Ui.DIM, false);

        PrinterBlockEntity p = printer();
        int[] feeds = feedColors(p);
        int[] used = usedSources();
        long total = 0;
        int[] counts = new int[TOOLS + 1];
        for (byte b : S.original) {
            int v = b & 0xFF;
            if (v > 0 && v <= TOOLS) {
                counts[v]++;
                total++;
            }
        }
        int chips = chipCount();
        boolean mixer = mixerFitted();
        for (int row = 0; row < used.length; row++) {
            int src = used[row];
            int ry = y0 + 30 + row * MAP_ROW;
            boolean rowMixed = S.mixTargets[S.map[src] - 1] >= 0 && mixer;
            // model colour (click to choose the colour you want)
            boolean swHov = mouseX >= x0 + 6 && mouseX < x0 + 20 && mouseY >= ry + 1 && mouseY < ry + 15;
            g.fill(x0 + 6, ry + 1, x0 + 20, ry + 15, swHov || pickRow == src ? 0xFFFFFFFF : Ui.BORDER);
            g.fill(x0 + 7, ry + 2, x0 + 19, ry + 14, 0xFF000000 | sourceColor(src));
            String label = S.suggested != null
                    ? Component.translatable("printcraft.ws.map_colour", src).getString()
                    : "T" + src;
            g.drawString(font, label, x0 + 24, ry + 4, Ui.TEXT, false);
            String pct = Math.max(1, Math.round(counts[src] * 100f / Math.max(1, total))) + "%";
            g.drawString(font, pct, x0 + 82 - font.width(pct), ry + 4, Ui.DIM, false);
            g.drawString(font, "\u2192", x0 + 86, ry + 4, Ui.DIM, false);
            // printer slots
            for (int slot = 0; slot < chips; slot++) {
                int cx = x0 + 96 + slot * MAP_CHIP;
                boolean sel = !rowMixed && S.map[src] == slot + 1;
                boolean has = feeds[slot] >= 0;
                boolean hov = mouseX >= cx && mouseX < cx + MAP_CHIP - 2 && mouseY >= ry && mouseY < ry + 16;
                g.fill(cx, ry, cx + MAP_CHIP - 2, ry + 16, sel ? 0xFFFFFFFF : hov ? 0xFF8A909C : Ui.BORDER);
                g.fill(cx + 1, ry + 1, cx + MAP_CHIP - 3, ry + 15, has ? 0xFF000000 | feeds[slot] : 0xFF2A2D33);
                String n = Integer.toString(slot + 1);
                int tc = has ? (luma(feeds[slot]) > 140 ? 0xFF15181D : 0xFFFFFFFF) : 0xFF5A6070;
                g.drawString(font, n, cx + (MAP_CHIP - 2) / 2 - font.width(n) / 2 + 1, ry + 4, tc, false);
                if (!has) {
                    g.fill(cx + 2, ry + 13, cx + MAP_CHIP - 4, ry + 14, Ui.BAD);
                }
            }
            if (mixer) {
                // MIX chip: shows the blend the mixer can make for this colour
                int cx = mixChipX(x0);
                boolean hov = mouseX >= cx && mouseX < cx + 28 && mouseY >= ry && mouseY < ry + 16;
                boolean ready = p != null && p.clientMixerReady();
                int blend = ready ? mixPreview(sourceColor(src), p.clientMixFeeds()) : 0x2A2D33;
                int hue = (int) ((Util.getMillis() / 8) % 360);
                g.fill(cx, ry, cx + 28, ry + 16, !ready ? (rowMixed ? Ui.BAD : Ui.BORDER)
                        : rowMixed ? 0xFF000000 | net.minecraft.util.Mth.hsvToRgb(hue / 360f, 0.6f, 1f)
                        : hov ? 0xFF8A909C : Ui.BORDER);
                g.fill(cx + 1, ry + 1, cx + 27, ry + 15, 0xFF000000 | blend);
                // little rainbow stripe = "blended"
                for (int k = 0; k < 4; k++) {
                    g.fill(cx + 2 + k * 6, ry + 12, cx + 7 + k * 6, ry + 14,
                            0xFF000000 | new int[]{0x00B7EB, 0xE6007E, 0xF2D13A, 0xF2F2F2}[k]);
                }
                String mx = "MIX";
                g.drawString(font, mx, cx + 14 - font.width(mx) / 2, ry + 3, luma(blend) > 140 ? 0xFF15181D : 0xFFFFFFFF,
                        false);
                if (hov && !ready) {
                    mixHoverTip = true;
                }
            }
        }
        if (used.length == 0) {
            g.drawString(font, Component.translatable("printcraft.ws.map_empty"), x0 + 6, y0 + 32, Ui.DIM, false);
        }
        // footer buttons
        int by = y1 - 18;
        drawFlatButton(g, x0 + 6, by, 60, Component.translatable("printcraft.ws.map_auto").getString(), mouseX, mouseY);
        drawFlatButton(g, x1 - 56, by, 50, Component.translatable("printcraft.ws.map_done").getString(), mouseX, mouseY);
        String hint = Component.translatable(!mixer ? "printcraft.ws.map_hint"
                : p != null && p.clientMixerReady() ? "printcraft.ws.map_hint_mix" : "printcraft.ws.map_mix_needs").getString();
        int hintColor = mixer && (p == null || !p.clientMixerReady()) ? Ui.WARN : 0xFF5A6070;
        int hw = x1 - 56 - (x0 + 72) - 6;
        if (hw > 30) {
            g.drawString(font, font.plainSubstrByWidth(hint, hw), x0 + 72, by + 3, hintColor, false);
        }
        if (pickRow > 0) {
            renderPicker(g, mouseX, mouseY);
        }
        if (mixHoverTip) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 100);
            g.renderTooltip(font, java.util.stream.Stream.of(Component.translatable("printcraft.ws.map_mix_needs"),
                            Component.translatable("printcraft.gui.mixer_how").withStyle(net.minecraft.ChatFormatting.GRAY))
                    .flatMap(c -> font.split(c, 220).stream()).toList(), mouseX, mouseY);
            g.pose().popPose();
        }
    }

    /** Where the colour picker pops up: under its row. x0, y0, x1, y1. */
    private int[] pickerRect() {
        int[] r = mapRect();
        int[] used = usedSources();
        int row = 0;
        for (int i = 0; i < used.length; i++) {
            if (used[i] == pickRow) {
                row = i;
            }
        }
        int px = r[0] + 4, py = r[1] + 30 + row * MAP_ROW + 17;
        return new int[]{px, py, px + 8 * 14 + 6, py + 2 * 14 + 18};
    }

    private void renderPicker(GuiGraphics g, int mouseX, int mouseY) {
        int[] q = pickerRect();
        g.pose().pushPose();
        g.pose().translate(0, 0, 50);
        g.fill(q[0] - 1, q[1] - 1, q[2] + 1, q[3] + 1, 0xFFFFFFFF);
        g.fill(q[0], q[1], q[2], q[3], 0xFF101216);
        for (int i = 0; i < PICK.length; i++) {
            int cx = q[0] + 3 + (i % 8) * 14, cy = q[1] + 3 + (i / 8) * 14;
            boolean hov = mouseX >= cx && mouseX < cx + 12 && mouseY >= cy && mouseY < cy + 12;
            g.fill(cx, cy, cx + 12, cy + 12, hov ? 0xFFFFFFFF : Ui.BORDER);
            g.fill(cx + 1, cy + 1, cx + 11, cy + 11, 0xFF000000 | PICK[i]);
        }
        String reset = Component.translatable(S.suggested != null ? "printcraft.ws.pick_scan" : "printcraft.ws.pick_none").getString();
        int ry = q[3] - 13;
        boolean hov = mouseX >= q[0] + 3 && mouseX < q[2] - 3 && mouseY >= ry && mouseY < ry + 11;
        g.drawString(font, font.plainSubstrByWidth(reset, q[2] - q[0] - 6), q[0] + 4, ry + 2, hov ? Ui.TEXT : Ui.DIM, false);
        g.pose().popPose();
    }

    private void drawFlatButton(GuiGraphics g, int x, int y, int w, String text, int mouseX, int mouseY) {
        boolean hov = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + 13;
        g.fill(x, y, x + w, y + 13, hov ? 0xFF8A909C : Ui.BORDER);
        g.fill(x + 1, y + 1, x + w - 1, y + 12, hov ? 0xFF3A404A : 0xFF2A2E35);
        g.drawString(font, text, x + w / 2 - font.width(text) / 2, y + 3, Ui.TEXT, false);
    }

    private static int luma(int c) {
        return (((c >> 16) & 0xFF) * 3 + ((c >> 8) & 0xFF) * 6 + (c & 0xFF)) / 10;
    }

    /** Sends model colour {@code src} to a plain printer slot (1-8). */
    private void mapToSlot(int src, int slot) {
        int[] m = S.map.clone();
        int[] mix = S.mixTargets.clone();
        boolean[] used = usedFlags(S.original);
        int old = m[src];
        if (mix[old - 1] >= 0) {
            mix[old - 1] = -1; // it was blended: free its tool number
        }
        // if another colour is being blended under this slot's tool number, move that blend elsewhere
        if (mix[slot - 1] >= 0) {
            for (int r = 1; r <= TOOLS; r++) {
                if (r != src && used[r] && m[r] == slot) {
                    int target = mix[slot - 1];
                    mix[slot - 1] = -1;
                    m[src] = slot;
                    int id = freeToolId(m, mix, r, slot, used);
                    m[r] = id;
                    mix[id - 1] = target;
                }
            }
            mix[slot - 1] = -1;
        }
        m[src] = slot;
        pushUndo();
        remap(m, mix);
    }

    /** Blends model colour {@code src} with the Colour Mixer. */
    private void mapToMix(int src) {
        int[] m = S.map.clone();
        int[] mix = S.mixTargets.clone();
        boolean[] used = usedFlags(S.original);
        int id;
        if (mix[m[src] - 1] >= 0) {
            id = m[src]; // already blended: just update the colour
        } else {
            id = freeToolId(m, mix, src, -1, used);
        }
        m[src] = id;
        mix[id - 1] = sourceColor(src);
        pushUndo();
        remap(m, mix);
    }

    /** Handles a click while the mapping panel is open. Returns true if it used the click. */
    private boolean mapClick(double mx, double my, int button) {
        if (pickRow > 0) {
            int[] q = pickerRect();
            if (mx >= q[0] && mx < q[2] && my >= q[1] && my < q[3]) {
                for (int i = 0; i < PICK.length; i++) {
                    int cx = q[0] + 3 + (i % 8) * 14, cy = q[1] + 3 + (i / 8) * 14;
                    if (mx >= cx && mx < cx + 12 && my >= cy && my < cy + 12) {
                        setRowColor(pickRow, PICK[i]);
                        pickRow = 0;
                        return true;
                    }
                }
                if (my >= q[3] - 13) {
                    setRowColor(pickRow, -1);
                    pickRow = 0;
                }
                return true;
            }
            pickRow = 0;
        }
        int[] r = mapRect();
        int x0 = r[0], y0 = r[1], x1 = r[2], y1 = r[3];
        boolean inside = mx >= x0 && mx < x1 && my >= y0 && my < y1;
        if (!inside) {
            // clicking elsewhere in the 3D view closes the panel; other buttons still work
            if (mx >= vx0() && mx < vx1() && my >= vy0() && my < vy1()) {
                mapOpen = false;
                return true;
            }
            return false;
        }
        if (button != 0) {
            return true;
        }
        int by = y1 - 18;
        if (my >= by && my < by + 13) {
            if (mx >= x0 + 6 && mx < x0 + 66) {
                pushUndo();
                int[] mix = noMix();
                int[] m = autoMap(rowTargets(), printer(), mix, usedFlags(S.original));
                remap(m, mix);
                playClick();
                return true;
            }
            if (mx >= x1 - 56 && mx < x1 - 6) {
                mapOpen = false;
                return true;
            }
        }
        int[] used = usedSources();
        int chips = chipCount();
        for (int row = 0; row < used.length; row++) {
            int src = used[row];
            int ry = y0 + 30 + row * MAP_ROW;
            if (my < ry || my >= ry + 16) {
                continue;
            }
            if (mx >= x0 + 6 && mx < x0 + 20) {
                pickRow = pickRow == src ? 0 : src;
                playClick();
                return true;
            }
            boolean rowMixed = S.mixTargets[S.map[src] - 1] >= 0;
            for (int slot = 0; slot < chips; slot++) {
                int cx = x0 + 96 + slot * MAP_CHIP;
                if (mx >= cx && mx < cx + MAP_CHIP - 2 && (rowMixed || S.map[src] != slot + 1)) {
                    mapToSlot(src, slot + 1);
                    playClick();
                    return true;
                }
            }
            int mxc = mixChipX(x0);
            if (mixerFitted() && mx >= mxc && mx < mxc + 28) {
                PrinterBlockEntity pr = printer();
                if (pr == null || !pr.clientMixerReady()) {
                    S.status = Component.translatable("printcraft.ws.map_mix_needs").getString();
                    return true;
                }
                mapToMix(src);
                playClick();
                return true;
            }
        }
        return true;
    }

    /** Sets the colour you want a model colour printed in; blended rows follow it, plain rows re-match. */
    private void setRowColor(int src, int color) {
        S.rowColors[src] = color;
        int id = S.map[src];
        if (S.mixTargets[id - 1] >= 0) {
            mapToMix(src); // update the blend
        } else if (color >= 0 && mixerFitted() && printer() != null && printer().clientMixerReady()) {
            mapToMix(src); // a picked colour with a mixer fitted: blend it
        } else if (color >= 0) {
            // no mixer: use the closest loaded spool
            int[] feeds = feedColors(printer());
            int best = -1;
            long bestD = Long.MAX_VALUE;
            for (int slot = 0; slot < TOOLS; slot++) {
                if (feeds[slot] >= 0 && colourDistance(color, feeds[slot]) < bestD) {
                    bestD = colourDistance(color, feeds[slot]);
                    best = slot;
                }
            }
            if (best >= 0 && best + 1 != id) {
                mapToSlot(src, best + 1);
            }
        }
    }

    private void playClick() {
        if (minecraft != null) {
            minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                    net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.4f));
        }
    }

    // ================================================================== Devices tab

    private long lastClick;

    private int listX0() {
        return leftPos + 6;
    }

    private int listX1() {
        return leftPos + imageWidth - 6;
    }

    private int listY0() {
        return topPos + 30;
    }

    private int deviceRows() {
        return Math.max(1, (topPos + imageHeight - 24 - listY0()) / ROW_H);
    }

    private int deviceAt(double mx, double my) {
        if (mx < listX0() || mx >= listX1() || my < listY0()) {
            return -1;
        }
        int row = (int) ((my - listY0()) / ROW_H);
        if (row >= deviceRows()) {
            return -1;
        }
        int i = deviceScroll + row;
        return i < printers.size() ? i : -1;
    }

    private static int tierColor(PrinterTier t) {
        return switch (t) {
            case BASIC -> 0xFFE08A3C;
            case PRO -> 0xFF3FCF6A;
            case INDUSTRIAL -> 0xFF3D8BFF;
            case TOOLCHANGER -> 0xFFB65CFF;
            case LARGE -> 0xFFE8C547;
            case DELTA -> 0xFF2EC4B6;
            case DELTA_XL -> 0xFFE84A8B;
        };
    }

    private static int modeColor(Mode m) {
        return switch (m) {
            case PRINTING -> Ui.GOOD;
            case HEATING, LEVELING, SWAPPING -> 0xFF33C9E8;
            case PAUSED -> Ui.WARN;
            case FAILED -> Ui.BAD;
            case FINISHED -> 0xFF8FE0A8;
            default -> Ui.DIM;
        };
    }

    private void renderDevices(GuiGraphics g, int mouseX, int mouseY) {
        int x0 = listX0(), x1 = listX1();
        Ui.panel(g, x0 - 1, listY0() - 13, x1 + 1, topPos + imageHeight - 22);
        g.fill(x0, listY0() - 1, x1, listY0(), Ui.BORDER);
        int rows = deviceRows();
        for (int row = 0; row < rows; row++) {
            int i = deviceScroll + row;
            if (i >= printers.size()) {
                break;
            }
            PrinterBlockEntity p = printers.get(i);
            int ry = listY0() + row * ROW_H;
            boolean sel = p.getBlockPos().asLong() == S.printer;
            boolean hov = mouseX >= x0 && mouseX < x1 && mouseY >= ry && mouseY < ry + ROW_H;
            g.fill(x0, ry, x1, ry + ROW_H - 1, sel ? 0xFF22352B : hov ? Ui.PANEL_HI : (row % 2 == 0 ? Ui.PANEL : 0xFF212429));
            if (sel) {
                g.fill(x0, ry, x0 + 2, ry + ROW_H - 1, Ui.ACCENT);
            }
            // tier badge
            g.fill(x0 + 5, ry + 4, x0 + 23, ry + 22, 0xFF101216);
            g.fill(x0 + 6, ry + 5, x0 + 22, ry + 21, tierColor(p.tier()));
            // progress bar
            int total = p.totalVoxels();
            float frac = total > 0 ? p.progress() / (float) total : 0f;
            Mode m = p.mode();
            int bx0 = x0 + 190, bx1 = Math.min(x1 - 110, bx0 + 90);
            if (bx1 > bx0 + 20) {
                Ui.bar(g, bx0, ry + 17, bx1, ry + 21, m == Mode.FINISHED ? 1f : frac, modeColor(m));
            }
            // filament swatches
            int sx = x1 - 6 - 8 * 9;
            for (int t = 0; t < GcodeParser.MAX_TOOLS; t++) {
                int c = t < p.toolCount() ? p.clientSpoolColor(t) : -2;
                if (c == -2) {
                    continue;
                }
                int cx = sx + t * 9;
                g.fill(cx - 1, ry + 15, cx + 8, ry + 23, Ui.BORDER);
                g.fill(cx, ry + 16, cx + 7, ry + 22, c >= 0 ? 0xFF000000 | c : Ui.SLOT_BG);
                boolean feeding = p.clientBlending()
                        ? p.clientMixWeights(p.activeTool())[t] > 0
                        : t == p.activeTool() && (m == Mode.PRINTING || m == Mode.SWAPPING);
                if (feeding) {
                    g.fill(cx, ry + 23, cx + 7, ry + 24, 0xFFFFFFFF);
                }
            }
        }
        if (printers.size() > rows) {
            // scrollbar
            int track = rows * ROW_H;
            int h = Math.max(10, track * rows / printers.size());
            int max = printers.size() - rows;
            int ty = listY0() + (track - h) * deviceScroll / Math.max(1, max);
            g.fill(x1 - 3, ty, x1 - 1, ty + h, 0xFF6A707C);
        }
    }

    private void renderDeviceLabels(GuiGraphics g, int mouseX, int mouseY) {
        int ox = leftPos, oy = topPos;
        int x0 = listX0() - ox, x1 = listX1() - ox;
        int hy = listY0() - oy - 11;
        g.drawString(font, Component.translatable("printcraft.ws.dev_header", printers.size(), WorkstationBlock.RANGE),
                x0 + 4, hy, Ui.DIM, false);
        PrinterBlockEntity selected = printer();
        if (selected != null) {
            String sel = Component.translatable("printcraft.ws.dev_selected", printerName(selected)).getString();
            g.drawString(font, sel, x1 - 4 - font.width(sel), hy, Ui.GOOD, false);
        }
        BlockPos ws = menu.workstationPos();
        if (printers.isEmpty()) {
            g.drawString(font, Component.translatable("printcraft.ws.dev_none"), x0 + 8, listY0() - oy + 8, Ui.WARN, false);
            g.drawString(font, Component.translatable("printcraft.ws.dev_none_hint", WorkstationBlock.RANGE),
                    x0 + 8, listY0() - oy + 20, Ui.DIM, false);
        }
        int rows = deviceRows();
        for (int row = 0; row < rows; row++) {
            int i = deviceScroll + row;
            if (i >= printers.size()) {
                break;
            }
            PrinterBlockEntity p = printers.get(i);
            int ry = listY0() - oy + row * ROW_H;
            BlockPos pos = p.getBlockPos();
            int dist = (int) Math.round(Math.sqrt(pos.distSqr(ws)));
            String tierLetter = p.tier().id().substring(0, 1).toUpperCase(Locale.ROOT);
            g.drawString(font, tierLetter, x0 + 14 - font.width(tierLetter) / 2, ry + 9, 0xFF101216, false);
            g.drawString(font, printerName(p), x0 + 28, ry + 4, Ui.TEXT, false);
            if (p.hasMixer()) {
                int bx = x0 + 32 + font.width(printerName(p));
                g.fill(bx, ry + 3, bx + 21, ry + 12, 0xFF6B3A8C);
                g.drawString(font, "MIX", bx + 2, ry + 4, 0xFFF0D8FF, false);
            }
            String where = (p.device().assigned() ? p.device().mac() + "  \u00B7 " : "")
                    + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + "  \u00B7 " + dist + "m";
            g.drawString(font, where, x0 + 28, ry + 15, Ui.DIM, false);

            Mode m = p.mode();
            String state = Component.translatable("printcraft.state." + m.name().toLowerCase(Locale.ROOT)).getString();
            int total = p.totalVoxels();
            if ((m == Mode.PRINTING || m == Mode.PAUSED) && total > 0) {
                state += String.format(Locale.ROOT, "  %d%%", p.progress() * 100 / total);
            }
            g.drawString(font, font.plainSubstrByWidth(state, 120), x0 + 190, ry + 4, modeColor(m), false);
            String job = p.job() != null ? p.job().name() : Component.translatable("printcraft.ws.dev_no_job").getString();
            int jx = x0 + 190 + Math.min(120, font.width(state)) + 8;
            int jw = x1 - 118 - jx;
            if (jw > 20) {
                g.drawString(font, font.plainSubstrByWidth(job, jw), jx, ry + 4, Ui.DIM, false);
            }
            String temps = String.format(Locale.ROOT, "N %.0f\u00B0  B %.0f\u00B0  %s",
                    p.temperature(), p.bedTemperature(), p.clientResolution > 0 ? p.clientResolution + "\u00B3" : "--");
            g.drawString(font, temps, x1 - 6 - font.width(temps), ry + 4, Ui.DIM, false);
        }
        // tooltip with the printer's last message
        int hov = deviceAt(mouseX, mouseY);
        if (hov >= 0) {
            String msg = printers.get(hov).lastMessage();
            if (msg != null && !msg.isEmpty()) {
                g.renderTooltip(font, Component.literal(msg), mouseX - ox, mouseY - oy);
            }
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
        if (crashStart > 0) {
            renderCrash(g);
        }
    }

    // ================================================================== easter egg: the laptop runs out of memory

    /** Chance per slicer action that the laptop gives up (it really isn't built for this). */
    private static final int CRASH_ODDS = 4000;
    private static final long CRASH_MS = 7000;
    private long crashStart;

    /** Very, very, very rarely: the laptop blue-screens from running out of memory while slicing. */
    private void laptopCrashRoll() {
        WorkstationBlockEntity ws = station();
        // (a laptop named "...lowmem..." is short on memory, so it crashes much more often: handy to see it)
        int odds = ws != null && ws.device().name().toLowerCase(java.util.Locale.ROOT).contains("lowmem") ? 3
                : com.evoled.printcraft.common.PrintCraftConfig.laptopCrashOdds;
        if (odds <= 0) {
            return; // turned off in the config
        }
        if (crashStart == 0 && ws != null && ws.isLaptop() && java.util.concurrent.ThreadLocalRandom.current().nextInt(odds) == 0) {
            crashStart = Util.getMillis();
            if (minecraft != null) {
                minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                        net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BASS.value(), 0.5f));
            }
        }
    }

    private void renderCrash(GuiGraphics g) {
        long t = Util.getMillis() - crashStart;
        if (t > CRASH_MS) {
            crashStart = 0;
            onClose(); // "restarting"
            return;
        }
        g.pose().pushPose();
        g.pose().translate(0, 0, 900);
        g.fill(0, 0, width, height, 0xFF0B5CAD);
        int x = Math.max(12, width / 2 - 170), y = Math.max(12, height / 2 - 70);
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(4, 4, 1);
        g.drawString(font, ":(", 0, 0, 0xFFFFFFFF, false);
        g.pose().popPose();
        y += 44;
        int pct = (int) Math.min(100, t * 100 / (CRASH_MS - 1200));
        String[] lines = {
                Component.translatable("printcraft.bsod.line1").getString(),
                Component.translatable("printcraft.bsod.line2").getString(),
                "",
                Component.translatable("printcraft.bsod.progress", pct).getString(),
                "",
                Component.translatable("printcraft.bsod.stop").getString(),
                Component.translatable("printcraft.bsod.what").getString()};
        for (String l : lines) {
            g.drawString(font, l, x, y, 0xFFFFFFFF, false);
            y += 11;
        }
        g.pose().popPose();
    }

    // ================================================================== input

    private boolean inViewport(double mx, double my) {
        return mx >= vx0() && mx < vx1() && my >= vy0() && my < vy1();
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (crashStart > 0) {
            return true; // it's not responding
        }
        if (saveOpen && !devicesOpen && saveClick(mx, my, button)) {
            return true;
        }
        if (exportOpen && !devicesOpen && exportPanelClick(mx, my, button)) {
            return true;
        }
        if (mapOpen && !devicesOpen && S.model != null && mapClick(mx, my, button)) {
            return true;
        }
        if (devicesOpen && netOpen) {
            // the network panel is on top: only its own widgets take clicks
            return super.mouseClicked(mx, my, button) || true;
        }
        if (devicesOpen) {
            if (button == 0) {
                int idx = deviceAt(mx, my);
                if (idx >= 0) {
                    PrinterBlockEntity p = printers.get(idx);
                    long now = Util.getMillis();
                    boolean dbl = p.getBlockPos().asLong() == S.printer && now - lastClick < 350;
                    lastClick = now;
                    selectPrinter(p);
                    if (dbl) {
                        setTab(false);
                    }
                    return true;
                }
            }
            return super.mouseClicked(mx, my, button);
        }
        // file list
        int lx = leftPos + 4, ly = topPos + 16;
        if (button == 0 && mx >= lx && mx < lx + 114 && my >= ly && my < ly + 80) {
            int i = fileScroll + (int) ((my - ly) / 10);
            if (i < entryCount()) {
                if (i == selectedFile) {
                    openSelected();
                } else {
                    selectedFile = i;
                }
            }
            return true;
        }
        // swatches
        if (button == 0) {
            for (int i = 0; i < TOOLS; i++) {
                int sx = leftPos + swatchX(i), sy2 = topPos + swatchY(i);
                if (mx >= sx && mx < sx + SW_W && my >= sy2 && my < sy2 + SW_H) {
                    S.color = i;
                    return true;
                }
            }
        }
        if (inViewport(mx, my)) {
            if (button == 1) {
                rotating = true;
                return true;
            }
            if (button == 0 && S.model != null) {
                int[] hit = S.tool == Tool.ADD || S.tool == Tool.SHAPE ? pickPlace(mx, my) : pick(mx, my);
                if (hit != null) {
                    pushUndo();
                    applyTool(hit);
                    laptopCrashRoll();
                }
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dragX, double dragY) {
        if (devicesOpen) {
            return super.mouseDragged(mx, my, button, dragX, dragY);
        }
        if (button == 1 && rotating) {
            S.yaw += (float) dragX * 0.8f;
            S.pitch = Math.max(-89, Math.min(89, S.pitch + (float) dragY * 0.8f));
            return true;
        }
        if (button == 0 && !saveOpen && !exportOpen && (S.tool == Tool.BRUSH || S.tool == Tool.REMOVE) && inViewport(mx, my) && S.model != null) {
            int[] hit = pick(mx, my);
            if (hit != null) {
                applyTool(hit);
            }
            return true;
        }
        return super.mouseDragged(mx, my, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (button == 1) {
            rotating = false;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        if (devicesOpen) {
            deviceScroll = Math.max(0, Math.min(Math.max(0, printers.size() - deviceRows()),
                    deviceScroll - (int) Math.signum(scrollY)));
            return true;
        }
        if (inViewport(mx, my)) {
            S.zoom = Math.max(0.3f, Math.min(4f, S.zoom * (scrollY > 0 ? 1.12f : 1 / 1.12f)));
            return true;
        }
        int lx = leftPos + 4, ly = topPos + 16;
        if (mx >= lx && mx < lx + 114 && my >= ly && my < ly + 80) {
            fileScroll = Math.max(0, Math.min(Math.max(0, entryCount() - 8), fileScroll - (int) Math.signum(scrollY)));
            return true;
        }
        return super.mouseScrolled(mx, my, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (crashStart > 0) {
            return true;
        }
        if (netOpen) {
            if (keyCode == 256) { // Esc closes the panel, not the computer
                openNetwork(false);
                return true;
            }
            if (keyCode == 257 || keyCode == 335) {
                applyNetwork(false);
                return true;
            }
            if (keyCode == 258) { // Tab between the two boxes
                boolean toMac = netName.isFocused();
                netName.setFocused(!toMac);
                netMac.setFocused(toMac);
                setFocused(toMac ? netMac : netName);
                return true;
            }
            net.minecraft.client.gui.components.EditBox box = netMac.isFocused() ? netMac : netName;
            return box.keyPressed(keyCode, scanCode, modifiers) || box.canConsumeInput() || true;
        }
        if (exportOpen) {
            if (keyCode == 256) { // Esc
                closeExport();
                return true;
            }
            if (keyCode == 257 || keyCode == 335) { // Enter exports
                doExport();
                return true;
            }
            return nameBox.keyPressed(keyCode, scanCode, modifiers) || nameBox.canConsumeInput() || true;
        }
        if (saveOpen) {
            if (keyCode == 256) { // Esc
                closeSave();
                return true;
            }
            if (keyCode == 257 || keyCode == 335) { // Enter saves to this computer
                doSave(com.evoled.printcraft.common.net.UploadModelPayload.SAVE_TO_PC);
                return true;
            }
            // typing a name: don't let E close the screen or 1-8 change colour
            return nameBox.keyPressed(keyCode, scanCode, modifiers) || nameBox.canConsumeInput() || true;
        }
        // Ctrl+Z
        if (keyCode == 90 && (modifiers & 2) != 0) {
            undo();
            return true;
        }
        if (keyCode == 256 && mapOpen) { // Esc closes the mapping panel first
            mapOpen = false;
            return true;
        }
        if (keyCode == 258) { // Tab switches between Prepare and Devices
            setTab(!devicesOpen);
            return true;
        }
        if (keyCode >= 49 && keyCode <= 56 && !devicesOpen) { // 1-8 pick colour
            S.color = keyCode - 49;
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
