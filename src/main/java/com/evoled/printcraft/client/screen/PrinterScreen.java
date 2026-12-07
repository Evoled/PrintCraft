package com.evoled.printcraft.client.screen;

import com.evoled.printcraft.client.ClientUploader;
import com.evoled.printcraft.client.GcodeLibrary;
import com.evoled.printcraft.common.FilamentMaterial;
import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.PrinterState.Mode;
import com.evoled.printcraft.common.PrinterState.Problem;
import com.evoled.printcraft.common.PrinterTier;
import com.evoled.printcraft.common.SpeedMode;
import com.evoled.printcraft.common.block.PrinterBlockEntity;
import com.evoled.printcraft.common.component.PrintedModelData;
import com.evoled.printcraft.common.item.BedPlateItem;
import com.evoled.printcraft.common.item.FilamentSpoolItem;
import com.evoled.printcraft.common.item.NozzleItem;
import com.evoled.printcraft.common.menu.PrinterMenu;
import com.evoled.printcraft.core.GcodeParser;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Printer control panel laid out like a desktop printer app's device page: live view on the left,
 * temperature/speed controls and filament on the right, plus Files, Filament and Maintenance tabs.
 * Machine slots (filament, plate, nozzle, hot-end, output) and the power bar sit under the panel.
 * Drawn with flat fills, so it needs no texture.
 */
public class PrinterScreen extends AbstractContainerScreen<PrinterMenu> {
    private enum Tab {DEVICE, FILES, FILAMENT, MAINTENANCE, MONITOR, NETWORK}

    private static final int TOP = 17;
    private static final int LIST_X = 6, LIST_Y = 20, LIST_W = 194, ROW_H = 10, ROWS = 10;

    private Tab tab = Tab.DEVICE;
    private final Map<Tab, List<AbstractWidget>> tabWidgets = new EnumMap<>(Tab.class);
    private final Map<Tab, Button> tabButtons = new EnumMap<>(Tab.class);

    // files
    private List<Path> files = new ArrayList<>();
    private int scroll;
    private int selected = -1;

    // widgets that change label/state
    private Button loadButton;
    private Button supportsButton;
    private Button startButton;
    private Button pauseButton;
    private Button stopButton;
    private Button speedLabel;
    private Button autoLevelButton;
    private Button autoLevelToggle;
    private Button loosenButton;
    private Button tightenButton;
    private Button parkButton;

    // live view cache
    @Nullable
    private PrintedModelData cameraModel;
    private ItemStack cameraStack = ItemStack.EMPTY;
    private int cameraKey = Integer.MIN_VALUE;

    public PrinterScreen(PrinterMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = PrinterMenu.GUI_WIDTH;
        imageHeight = PrinterMenu.GUI_HEIGHT;
        inventoryLabelX = PrinterMenu.INV_X;
        inventoryLabelY = PrinterMenu.INV_Y - 10;
        titleLabelX = 6;
        titleLabelY = 5;
    }

    // ================================================================== setup

    @Override
    protected void init() {
        super.init();
        builtFor = menu.tier();
        tabWidgets.clear();
        tabButtons.clear();
        for (Tab t : Tab.values()) {
            tabWidgets.put(t, new ArrayList<>());
        }
        refreshFiles();
        GcodeLibrary.installSamples().thenRun(() -> {
            if (minecraft != null) {
                minecraft.execute(this::refreshFiles);
            }
        });

        int x = leftPos, y = topPos;
        // ---- tabs (the Delta XL has a fifth: its USB / floppy monitor)
        boolean monitor = menu.hasMonitor();
        builtMonitor = monitor;
        int tabCount = monitor ? 6 : 4, tw = monitor ? 44 : 50;
        int tx = x + imageWidth - 4 - tabCount * (tw + 1);
        for (Tab t : Tab.values()) {
            if ((t == Tab.MONITOR || t == Tab.NETWORK) && !monitor) {
                continue;
            }
            Button b = addRenderableWidget(Button.builder(Component.translatable("printcraft.tab." + t.name().toLowerCase(Locale.ROOT)),
                    btn -> switchTab(t)).bounds(tx, y + 2, tw, 13).build());
            tabButtons.put(t, b);
            tx += tw + 1;
        }
        menu.monitorShown = tab == Tab.MONITOR;
        // network settings (Delta XL): name and MAC
        netName = add(Tab.NETWORK, new net.minecraft.client.gui.components.EditBox(font, x + 96, y + 32, 170, 14,
                Component.translatable("printcraft.net.name")));
        netName.setMaxLength(com.evoled.printcraft.common.DeviceInfo.MAX_NAME);
        netMac = add(Tab.NETWORK, new net.minecraft.client.gui.components.EditBox(font, x + 96, y + 52, 170, 14,
                Component.translatable("printcraft.net.mac")));
        netMac.setMaxLength(17);
        add(Tab.NETWORK, Button.builder(Component.translatable("printcraft.net.apply"), b -> applyNetwork(false))
                .bounds(x + 96, y + 72, 82, 14).build());
        add(Tab.NETWORK, Button.builder(Component.translatable("printcraft.net.new_mac"), b -> applyNetwork(true))
                .bounds(x + 184, y + 72, 82, 14)
                .tooltip(Tooltip.create(Component.translatable("printcraft.net.new_mac_tip"))).build());
        fillNetwork();
        add(Tab.MONITOR, Button.builder(Component.translatable("printcraft.monitor.print"), b -> monitorPrint())
                .bounds(x + 206, y + 121, 68, 14).build());
        if (menu.tier().worldPrinter()) {
            // the Gantry Monitor comes off again (it drops, with anything plugged in)
            add(Tab.MONITOR, Button.builder(Component.translatable("printcraft.monitor.detach"),
                            b -> click(PrinterBlockEntity.BUTTON_DETACH_MONITOR)).bounds(x + 136, y + 121, 68, 14)
                    .tooltip(Tooltip.create(Component.translatable("printcraft.monitor.detach_tip"))).build());
        }

        // ---- device
        int rx = x + 144;
        add(Tab.DEVICE, small("-", x + 246, y + TOP + 2, PrinterBlockEntity.BUTTON_NOZZLE_DOWN, "printcraft.tip.nozzle_down"));
        add(Tab.DEVICE, small("+", x + 260, y + TOP + 2, PrinterBlockEntity.BUTTON_NOZZLE_UP, "printcraft.tip.nozzle_up"));
        add(Tab.DEVICE, small("-", x + 246, y + TOP + 18, PrinterBlockEntity.BUTTON_BED_DOWN, "printcraft.tip.bed_down"));
        add(Tab.DEVICE, small("+", x + 260, y + TOP + 18, PrinterBlockEntity.BUTTON_BED_UP, "printcraft.tip.bed_up"));
        if (menu.tier().worldPrinter()) {
            // large-format: cycle the build-area size (8 / 12 / 16 / 32 blocks)
            add(Tab.DEVICE, small("\u2194", x + 260, y + TOP + 34, PrinterBlockEntity.BUTTON_AREA, "printcraft.tip.area"));
        }
        add(Tab.DEVICE, Button.builder(Component.literal("<"), b -> cycleSpeed(-1)).bounds(rx + 50, y + TOP + 50, 12, 12).build());
        speedLabel = add(Tab.DEVICE, Button.builder(Component.empty(), b -> cycleSpeed(1)).bounds(rx + 63, y + TOP + 50, 52, 12).build());
        add(Tab.DEVICE, Button.builder(Component.literal(">"), b -> cycleSpeed(1)).bounds(rx + 116, y + TOP + 50, 12, 12).build());
        startButton = add(Tab.DEVICE, Button.builder(Component.translatable("printcraft.gui.start"),
                b -> click(PrinterBlockEntity.BUTTON_START)).bounds(rx, y + 121, 42, 14).build());
        pauseButton = add(Tab.DEVICE, Button.builder(Component.translatable("printcraft.gui.pause"),
                b -> click(PrinterBlockEntity.BUTTON_PAUSE)).bounds(rx + 44, y + 121, 42, 14).build());
        stopButton = add(Tab.DEVICE, Button.builder(Component.translatable("printcraft.gui.stop"),
                b -> click(menu.mode() == Mode.IDLE ? PrinterBlockEntity.BUTTON_UNLOAD : PrinterBlockEntity.BUTTON_STOP))
                .bounds(rx + 88, y + 121, 42, 14).build());

        // ---- files
        loadButton = add(Tab.FILES, Button.builder(Component.translatable("printcraft.gui.load"), b -> loadSelected())
                .bounds(x + 206, y + LIST_Y, 68, 14).build());
        add(Tab.FILES, Button.builder(Component.translatable("printcraft.gui.folder"),
                b -> Util.getPlatform().openFile(GcodeLibrary.folder().toFile())).bounds(x + 206, y + LIST_Y + 16, 68, 14).build());
        add(Tab.FILES, Button.builder(Component.translatable("printcraft.gui.refresh"), b -> refreshFiles())
                .bounds(x + 206, y + LIST_Y + 32, 68, 14).build());
        // slicer setting: support under overhangs (costs a little filament, stops sagging and curl)
        supportsButton = add(Tab.FILES, Button.builder(Component.empty(), b -> click(PrinterBlockEntity.BUTTON_SUPPORTS))
                .bounds(x + 206, y + LIST_Y + 48, 68, 14)
                .tooltip(Tooltip.create(Component.translatable("printcraft.gui.supports_tip"))).build());

        // ---- filament
        // with a Colour Mixer fitted the two buttons share the row with the mixer status strip
        boolean mixerRow = blockEntity() != null && blockEntity().hasMixer();
        int bw = mixerRow ? 64 : 132;
        add(Tab.FILAMENT, Button.builder(Component.translatable(mixerRow ? "printcraft.gui.recommended_short"
                        : "printcraft.gui.recommended"),
                b -> click(PrinterBlockEntity.BUTTON_RECOMMENDED)).bounds(x + 6, y + 122, bw, 13)
                .tooltip(Tooltip.create(Component.translatable("printcraft.gui.recommended"))).build());
        add(Tab.FILAMENT, Button.builder(Component.translatable("printcraft.gui.heaters_off"), b -> {
            click(PrinterBlockEntity.BUTTON_NOZZLE_OFF);
            click(PrinterBlockEntity.BUTTON_BED_OFF);
        }).bounds(x + (mixerRow ? 72 : 142), y + 122, bw, 13).build());

        // ---- maintenance: paper-test knob controls for the selected corner
        loosenButton = add(Tab.MAINTENANCE, Button.builder(Component.translatable("printcraft.gui.loosen"),
                        b -> turnSelected(false, hasShiftDown())).bounds(x + 6, y + 121, 44, 14)
                .tooltip(Tooltip.create(Component.translatable("printcraft.tip.loosen"))).build());
        tightenButton = add(Tab.MAINTENANCE, Button.builder(Component.translatable("printcraft.gui.tighten"),
                        b -> turnSelected(true, hasShiftDown())).bounds(x + 51, y + 121, 44, 14)
                .tooltip(Tooltip.create(Component.translatable("printcraft.tip.tighten"))).build());
        parkButton = add(Tab.MAINTENANCE, Button.builder(Component.translatable("printcraft.gui.park"),
                b -> click(PrinterBlockEntity.BUTTON_PARK)).bounds(x + 96, y + 121, 42, 14).build());
        autoLevelButton = add(Tab.MAINTENANCE, Button.builder(Component.translatable("printcraft.gui.auto_level"),
                b -> click(PrinterBlockEntity.BUTTON_AUTO_LEVEL)).bounds(x + 6, y + 107, 132, 13).build());
        autoLevelToggle = add(Tab.MAINTENANCE, Button.builder(Component.empty(),
                b -> click(PrinterBlockEntity.BUTTON_TOGGLE_AUTO_LEVEL)).bounds(x + 6, y + 122, 132, 13).build());

        switchTab(tab);
    }

    private <T extends AbstractWidget> T add(Tab t, T widget) {
        addRenderableWidget(widget);
        tabWidgets.get(t).add(widget);
        return widget;
    }

    private Button small(String label, int x, int y, int buttonId, String tip) {
        return Button.builder(Component.literal(label), b -> click(buttonId)).bounds(x, y, 12, 12)
                .tooltip(Tooltip.create(Component.translatable(tip))).build();
    }

    private void switchTab(Tab t) {
        tab = t;
        menu.monitorShown = t == Tab.MONITOR;
        if (t == Tab.NETWORK) {
            fillNetwork();
        }
        for (Map.Entry<Tab, List<AbstractWidget>> e : tabWidgets.entrySet()) {
            for (AbstractWidget w : e.getValue()) {
                w.visible = e.getKey() == t;
            }
        }
        for (Map.Entry<Tab, Button> e : tabButtons.entrySet()) {
            e.getValue().active = e.getKey() != t;
        }
        updateWidgets();
    }

    private void cycleSpeed(int dir) {
        int n = SpeedMode.values().length;
        int next = Math.floorMod(menu.speedMode().ordinal() + dir, n);
        click(PrinterBlockEntity.BUTTON_SPEED_0 + next);
    }

    private void refreshFiles() {
        files = GcodeLibrary.list();
        if (selected >= files.size()) {
            selected = -1;
        }
        scroll = Math.max(0, Math.min(scroll, Math.max(0, files.size() - ROWS)));
    }

    private void click(int id) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }
    }

    private void loadSelected() {
        if (selected < 0 || selected >= files.size() || menu.resolution() <= 0) {
            return;
        }
        ClientUploader.upload(files.get(selected), menu.containerId, menu.resolution());
    }

    @Nullable
    private PrinterBlockEntity blockEntity() {
        if (minecraft == null || minecraft.level == null) {
            return null;
        }
        return minecraft.level.getBlockEntity(menu.blockPos()) instanceof PrinterBlockEntity be ? be : null;
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (netRefresh > 0 && --netRefresh == 0) {
            fillNetwork();
        }
        if (menu.tier() != builtFor || menu.hasMonitor() != builtMonitor) {
            // the printer's tier arrives with the first data sync, which can be after the screen was built:
            // rebuild so the tier's own controls (Monitor tab, area button, mixer row...) appear
            rebuildWidgets();
            if ((tab == Tab.MONITOR || tab == Tab.NETWORK) && !menu.hasMonitor()) {
                switchTab(Tab.DEVICE);
            } else {
                switchTab(tab);
            }
        }
        updateWidgets();
    }

    /** The tier the widgets were built for. */
    private PrinterTier builtFor;

    private void updateWidgets() {
        if (startButton == null) {
            return;
        }
        Mode mode = menu.mode();
        PrinterTier tier = menu.tier();
        loadButton.active = selected >= 0 && !ClientUploader.isBusy() && !mode.isRunning() && mode != Mode.PAUSED
                && menu.resolution() > 0;
        startButton.active = mode == Mode.IDLE || mode == Mode.PAUSED || mode == Mode.FAILED || mode == Mode.FINISHED;
        startButton.setMessage(Component.translatable(mode == Mode.PAUSED ? "printcraft.gui.resume"
                : mode == Mode.FAILED ? "printcraft.gui.retry" : "printcraft.gui.start"));
        pauseButton.active = mode.isRunning();
        stopButton.setMessage(Component.translatable(mode == Mode.IDLE ? "printcraft.gui.unload" : "printcraft.gui.stop"));
        speedLabel.setMessage(Component.translatable(menu.speedMode().key()));
        PrinterBlockEntity supBe = blockEntity();
        boolean supOn = supBe != null && supBe.supports();
        supportsButton.setMessage(Component.translatable(supOn ? "printcraft.gui.supports_on" : "printcraft.gui.supports_off")
                .withStyle(supOn ? net.minecraft.ChatFormatting.GREEN : net.minecraft.ChatFormatting.GRAY));
        supportsButton.active = !mode.isRunning() && mode != Mode.PAUSED && !tier.worldPrinter();
        boolean manual = !tier.autoLevel;
        boolean idle = !mode.isRunning();
        boolean selected = menu.levelCorner() >= 0;
        for (Button b : new Button[]{loosenButton, tightenButton, parkButton}) {
            b.visible = tab == Tab.MAINTENANCE && manual;
            b.active = idle && selected;
        }
        autoLevelButton.visible = tab == Tab.MAINTENANCE && !manual;
        autoLevelButton.active = idle && mode != Mode.PAUSED;
        autoLevelToggle.visible = tab == Tab.MAINTENANCE && !manual;
        autoLevelToggle.setMessage(Component.translatable(menu.autoLevelBeforePrint()
                ? "printcraft.gui.level_before_on" : "printcraft.gui.level_before_off"));
    }

    // ================================================================== drawing: background

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        g.fill(x, y, x + imageWidth, y + imageHeight, Ui.BORDER);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + imageHeight - 1, Ui.BG);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + 2, accent(menu.tier()));
        // content panel
        g.fill(x + 3, y + TOP - 1, x + imageWidth - 3, y + 138, Ui.PANEL);

        switch (tab) {
            case DEVICE -> deviceBg(g, x, y);
            case FILES -> filesBg(g, x, y, mouseX, mouseY);
            case FILAMENT -> filamentBg(g, x, y);
            case MAINTENANCE -> maintenanceBg(g, x, y);
            case MONITOR -> monitorBg(g, x, y, mouseX, mouseY);
            case NETWORK -> {
            }
        }

        // machine row
        for (Slot slot : menu.slots) {
            if (slot.isActive()) {
                Ui.slot(g, x + slot.x, y + slot.y);
            }
        }
        // power bar between the parts and the output
        int px0 = x + 162, px1 = x + 248, py = y + PrinterMenu.ROW_Y + 9;
        Ui.bar(g, px0, py, px1, py + 5, menu.energyPermille() / 1000f, 0xFF41C76B);
    }

    // ================================================================== network (Delta XL)

    private net.minecraft.client.gui.components.EditBox netName, netMac;
    private int netRefresh;

    private void fillNetwork() {
        PrinterBlockEntity be = blockEntity();
        if (be != null && netName != null) {
            netName.setValue(be.device().name());
            netMac.setValue(be.device().mac());
        }
    }

    private void applyNetwork(boolean newMac) {
        com.evoled.printcraft.client.ClientUploader.sender.accept(new com.evoled.printcraft.common.net.DeviceConfigPayload(
                menu.blockPos(), netName.getValue(), newMac ? "" : netMac.getValue()));
        netRefresh = 6;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (tab == Tab.NETWORK && netName != null && (netName.isFocused() || netMac.isFocused())) {
            net.minecraft.client.gui.components.EditBox box = netMac.isFocused() ? netMac : netName;
            if (keyCode == 256) { // Esc: stop typing (a second Esc closes)
                box.setFocused(false);
                setFocused(null);
                return true;
            }
            if (keyCode == 257 || keyCode == 335) {
                applyNetwork(false);
                return true;
            }
            // typing: don't let E (inventory key) close the screen
            return box.keyPressed(keyCode, scanCode, modifiers) || box.canConsumeInput() || true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void networkLabels(GuiGraphics g) {
        PrinterBlockEntity be = blockEntity();
        g.drawString(font, Component.translatable("printcraft.net.title"), 10, 20, Ui.TEXT, false);
        g.drawString(font, Component.translatable("printcraft.net.name"), 10, 35, Ui.DIM, false);
        g.drawString(font, Component.translatable("printcraft.net.mac"), 10, 55, Ui.DIM, false);
        if (be == null) {
            return;
        }
        // which computers can see this printer
        int seen = 0;
        net.minecraft.core.BlockPos here = be.getBlockPos();
        int range = com.evoled.printcraft.common.block.WorkstationBlock.RANGE;
        for (net.minecraft.world.level.block.entity.BlockEntity o : com.evoled.printcraft.common.block.AreaScannerBlockEntity
                .blockEntitiesNear(minecraft.level, here, range)) {
            if (o instanceof com.evoled.printcraft.common.block.WorkstationBlockEntity) {
                seen++;
            }
        }
        g.drawString(font, Component.translatable("printcraft.net.kind", be.deviceKind(), seen), 10, 94, Ui.DIM, false);
        g.drawString(font, Component.translatable("printcraft.net.ports", PrinterBlockEntity.MONITOR_PORTS), 10, 105, Ui.DIM, false);
        g.drawString(font, Component.translatable("printcraft.net.hint"), 10, 120, 0xFF5A6070, false);
    }

    // ================================================================== Delta XL monitor

    private static final int MON_X = 60, MON_Y = 20, MON_W = 214, MON_ROWS = 7, MON_ROW_H = 11;
    /** The Monitor/Network tabs were built (they come and go with a Gantry Monitor). */
    private boolean builtMonitor;
    private int monSel = -1, monScroll;

    /** One file on a monitor port: {port, index on that drive}, its name, and a detail note. */
    private record MonEntry(int port, int index, String name, String info, boolean floppy) {
    }

    private List<MonEntry> monitorEntries() {
        List<MonEntry> out = new ArrayList<>();
        int first = menu.slots.size() - PrinterBlockEntity.MONITOR_SLOTS;
        for (int p = 0; p < PrinterBlockEntity.MONITOR_PORTS; p++) {
            ItemStack st = menu.slots.get(first + p).getItem();
            if (st.isEmpty()) {
                continue;
            }
            if (st.getItem() instanceof com.evoled.printcraft.common.item.FlashDriveItem) {
                List<String> files = com.evoled.printcraft.common.storage.DeviceStorage.driveNames(st);
                Integer id = st.get(com.evoled.printcraft.common.ModContent.DRIVE_ID);
                for (int i = 0; i < files.size(); i++) {
                    out.add(new MonEntry(p, i, files.get(i), id == null ? "USB" : "USB #" + id, false));
                }
            } else {
                List<String> names = st.getOrDefault(com.evoled.printcraft.common.ModContent.FLOPPY_NAMES, List.of());
                for (int i = 0; i < names.size(); i++) {
                    out.add(new MonEntry(p, i, names.get(i), "G-code", true));
                }
            }
        }
        return out;
    }

    private void monitorPrint() {
        List<MonEntry> list = monitorEntries();
        if (monSel >= 0 && monSel < list.size()) {
            MonEntry e = list.get(monSel);
            click(PrinterBlockEntity.BUTTON_MONITOR + e.port() * 100 + e.index());
        }
    }

    private boolean inMonitorList(double mx, double my) {
        double rx = mx - leftPos, ry = my - topPos;
        return tab == Tab.MONITOR && rx >= MON_X && rx < MON_X + MON_W && ry >= MON_Y && ry < MON_Y + MON_ROWS * MON_ROW_H;
    }

    private void monitorBg(GuiGraphics g, int x, int y, int mouseX, int mouseY) {
        // port column, styled like the monitor's front panel
        Ui.panel(g, x + 6, y + 19, x + 54, y + 119);
        for (int p = 0; p < PrinterBlockEntity.MONITOR_PORTS; p++) {
            int sy = y + PrinterMenu.MONITOR_Y + p * PrinterMenu.MONITOR_STEP;
            g.fill(x + 34, sy + 5, x + 50, sy + 11, 0xFF101216); // the port's slot opening
            g.fill(x + 36, sy + 7, x + 48, sy + 9, 0xFF2A2F38);
        }
        // pocket computer dock, under the file list
        g.fill(x + PrinterMenu.DOCK_X - 1, y + PrinterMenu.DOCK_Y - 1, x + PrinterMenu.DOCK_X + 17, y + PrinterMenu.DOCK_Y + 17, Ui.BORDER);
        g.fill(x + PrinterMenu.DOCK_X, y + PrinterMenu.DOCK_Y, x + PrinterMenu.DOCK_X + 16, y + PrinterMenu.DOCK_Y + 16, 0xFF101216);
        // file list "screen"
        int lx = x + MON_X, ly = y + MON_Y;
        g.fill(lx - 1, ly - 1, lx + MON_W + 1, ly + MON_ROWS * MON_ROW_H + 1, 0xFF2E5A6A);
        g.fill(lx, ly, lx + MON_W, ly + MON_ROWS * MON_ROW_H, 0xFF0B1A22);
        List<MonEntry> list = monitorEntries();
        monScroll = Math.max(0, Math.min(monScroll, Math.max(0, list.size() - MON_ROWS)));
        for (int row = 0; row < MON_ROWS; row++) {
            int i = monScroll + row;
            if (i >= list.size()) {
                break;
            }
            int ry = ly + row * MON_ROW_H;
            boolean hover = mouseX >= lx && mouseX < lx + MON_W && mouseY >= ry && mouseY < ry + MON_ROW_H;
            if (i == monSel) {
                g.fill(lx, ry, lx + MON_W, ry + MON_ROW_H, 0x80E84A8B);
            } else if (hover) {
                g.fill(lx, ry, lx + MON_W, ry + MON_ROW_H, 0x30FFFFFF);
            }
        }
    }

    private void monitorLabels(GuiGraphics g) {
        for (int p = 0; p < PrinterBlockEntity.MONITOR_PORTS; p++) {
            g.drawString(font, Component.translatable("printcraft.monitor.port", p + 1), 9, PrinterMenu.MONITOR_Y - 10
                    + p * PrinterMenu.MONITOR_STEP, Ui.DIM, false);
        }
        List<MonEntry> list = monitorEntries();
        if (list.isEmpty()) {
            g.drawString(font, Component.translatable("printcraft.monitor.empty"), MON_X + 4, MON_Y + 3, 0xFF6F8FA0, false);
            g.drawString(font, Component.translatable("printcraft.monitor.empty2"), MON_X + 4, MON_Y + 14, 0xFF6F8FA0, false);
        }
        for (int row = 0; row < MON_ROWS; row++) {
            int i = monScroll + row;
            if (i >= list.size()) {
                break;
            }
            MonEntry e = list.get(i);
            int ry = MON_Y + row * MON_ROW_H + 2;
            String tag = (e.floppy() ? "F" : "U") + (e.port() + 1);
            g.drawString(font, tag, MON_X + 3, ry, e.floppy() ? 0xFFFFC070 : 0xFF8FC0FF, false);
            int infoW = font.width(e.info());
            g.drawString(font, font.plainSubstrByWidth(e.name(), MON_W - 28 - infoW), MON_X + 20, ry,
                    i == monSel ? 0xFFFFFFFF : 0xFFCFE6F0, false);
            g.drawString(font, e.info(), MON_X + MON_W - 3 - infoW, ry, 0xFF6F8FA0, false);
        }
        // the dock: what's docked and what it does
        ItemStack docked = menu.slots.get(menu.slots.size() - PrinterBlockEntity.MONITOR_SLOTS + PrinterBlockEntity.DOCK_SLOT).getItem();
        int dx = PrinterMenu.DOCK_X + 21;
        g.drawString(font, Component.translatable("printcraft.monitor.dock"), dx, PrinterMenu.DOCK_Y, Ui.DIM, false);
        g.drawString(font, font.plainSubstrByWidth(Component.translatable(docked.isEmpty() ? "printcraft.monitor.dock_empty"
                : "printcraft.monitor.dock_paired").getString(), MON_X + MON_W - dx), dx, PrinterMenu.DOCK_Y + 9,
                docked.isEmpty() ? 0xFF6F8FA0 : Ui.GOOD, false);
        // mixer status under the list (printers with a mixer)
        PrinterBlockEntity be = blockEntity();
        if (be != null && be.hasMixer()) {
            boolean ready = be.clientMixerReady();
            g.drawString(font, Component.translatable(ready ? "printcraft.monitor.mix_ready" : "printcraft.monitor.mix_needs"),
                    MON_X, 125, ready ? Ui.GOOD : Ui.WARN, false);
        }
    }

    private void deviceBg(GuiGraphics g, int x, int y) {
        // live view
        int cx0 = x + 6, cy0 = y + 19, cx1 = x + 138, cy1 = y + 104;
        g.fill(cx0, cy0, cx1, cy1, Ui.BORDER);
        g.fill(cx0 + 1, cy0 + 1, cx1 - 1, cy1 - 1, 0xFF0B0C0F);
        // bed line
        g.fill(cx0 + 20, cy1 - 14, cx1 - 20, cy1 - 12, 0xFFC9A24F);
        // progress bar
        int total = menu.total();
        float frac = total <= 0 ? 0 : menu.progress() / (float) total;
        Ui.bar(g, x + 7, y + 118, x + 137, y + 122, frac, Ui.ACCENT);
        // right column rows
        int rx = x + 144;
        for (int i = 0; i < 5; i++) {
            int ry = y + TOP + 1 + i * 16;
            g.fill(rx, ry, x + 274, ry + 14, Ui.PANEL_HI);
        }
        // filament strip
        PrinterBlockEntity be = blockEntity();
        int slots = cardCount();
        int step = slots > 4 ? 16 : 33;
        boolean blending = be != null && be.clientBlending();
        double[] w = blending ? be.clientMixWeights(menu.activeTool()) : null;
        for (int i = 0; i < slots; i++) {
            int sx = rx + i * step, sy = y + 99;
            ItemStack s = spool(be, i);
            int color = s.getItem() instanceof FilamentSpoolItem ? 0xFF000000 | FilamentSpoolItem.color(s) : 0xFF30333A;
            // while blending, every spool feeding the mix lights up (with its share underneath)
            boolean active = w != null ? i < w.length && w[i] > 0
                    : menu.activeTool() == i && menu.mode().isRunning();
            g.fill(sx - 1, sy - 1, sx + step - 3, sy + 9, active ? 0xFFFFFFFF : Ui.BORDER);
            g.fill(sx, sy, sx + step - 4, sy + 8, color);
            if (w != null && i < w.length && w[i] > 0) {
                int bw = Math.max(1, (int) Math.round((step - 4) * w[i]));
                g.fill(sx, sy + 10, sx + bw, sy + 12, color);
            }
        }
    }

    private void filesBg(GuiGraphics g, int x, int y, int mouseX, int mouseY) {
        int lx = x + LIST_X, ly = y + LIST_Y;
        Ui.panel(g, lx - 1, ly - 1, lx + LIST_W + 1, ly + ROWS * ROW_H + 1);
        for (int row = 0; row < ROWS; row++) {
            int i = scroll + row;
            if (i >= files.size()) {
                break;
            }
            int ry = ly + row * ROW_H;
            boolean hover = mouseX >= lx && mouseX < lx + LIST_W && mouseY >= ry && mouseY < ry + ROW_H;
            if (i == selected) {
                g.fill(lx, ry, lx + LIST_W, ry + ROW_H, 0x8000AE42);
            } else if (hover) {
                g.fill(lx, ry, lx + LIST_W, ry + ROW_H, 0x30FFFFFF);
            }
        }
        if (files.size() > ROWS) {
            int trackH = ROWS * ROW_H;
            int thumbH = Math.max(8, trackH * ROWS / files.size());
            int thumbY = ly + (trackH - thumbH) * scroll / Math.max(1, files.size() - ROWS);
            g.fill(lx + LIST_W - 3, thumbY, lx + LIST_W - 1, thumbY + thumbH, Ui.DIM);
        }
    }

    private void filamentBg(GuiGraphics g, int x, int y) {
        PrinterBlockEntity be = blockEntity();
        int cards = cardCount();
        if (cards > 4) {
            for (int i = 0; i < cards; i++) {
                int cx = x + 6 + (i % 4) * 67, cy = y + 19 + (i / 4) * 51;
                Ui.panel(g, cx, cy, cx + 65, cy + 49);
                ItemStack s = spool(be, i);
                if (s.getItem() instanceof FilamentSpoolItem) {
                    g.fill(cx + 4, cy + 4, cx + 14, cy + 14, 0xFF000000 | FilamentSpoolItem.color(s));
                    Ui.bar(g, cx + 4, cy + 43, cx + 61, cy + 45, FilamentSpoolItem.gramsLeft(s) / (float) FilamentSpoolItem.SPOOL_GRAMS,
                            0xFF000000 | FilamentSpoolItem.color(s));
                }
            }
            return;
        }
        for (int i = 0; i < cards; i++) {
            int cx = x + 6 + (i % 2) * 136, cy = y + 19 + (i / 2) * 51;
            Ui.panel(g, cx, cy, cx + 132, cy + 49);
            ItemStack s = spool(be, i);
            if (s.getItem() instanceof FilamentSpoolItem) {
                g.fill(cx + 4, cy + 4, cx + 20, cy + 20, Ui.BORDER);
                g.fill(cx + 5, cy + 5, cx + 19, cy + 19, 0xFF000000 | FilamentSpoolItem.color(s));
                // grams bar
                Ui.bar(g, cx + 5, cy + 42, cx + 127, cy + 45, FilamentSpoolItem.gramsLeft(s) / (float) FilamentSpoolItem.SPOOL_GRAMS,
                        0xFF000000 | FilamentSpoolItem.color(s));
            }
        }
    }

    // bed diagram geometry (relative to the GUI)
    private static final int BED_X0 = 24, BED_Y0 = 31, BED_X1 = 120, BED_Y1 = 89;

    private int[] dialCentre(int corner) {
        int cx = corner % 2 == 0 ? BED_X0 + 9 : BED_X1 - 9;
        int cy = corner < 2 ? BED_Y0 + 9 : BED_Y1 - 9;
        return new int[]{cx, cy};
    }

    private void maintenanceBg(GuiGraphics g, int x, int y) {
        boolean auto = menu.tier().autoLevel;
        // ---- left: bed
        Ui.panel(g, x + 4, y + 17, x + 140, y + 137);
        int bx0 = x + BED_X0, by0 = y + BED_Y0, bx1 = x + BED_X1, by1 = y + BED_Y1;
        g.fill(bx0 - 1, by0 - 1, bx1 + 1, by1 + 1, Ui.BORDER);
        // heat-map of the bed tilt (bilinear between the corners)
        int n = 8;
        int cw = (bx1 - bx0) / n, ch = (by1 - by0) / n;
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                double u = (i + 0.5) / n, v = (j + 0.5) / n;
                double val = menu.corner(0) * (1 - u) * (1 - v) + menu.corner(1) * u * (1 - v)
                        + menu.corner(2) * (1 - u) * v + menu.corner(3) * u * v;
                if (auto && menu.levelCompensated()) {
                    val /= 10.0;
                }
                int c = heat(val);
                // blend with the PEI gold so it still reads as a bed
                int r = (((c >> 16) & 0xFF) + 0xC9) / 2, gr = (((c >> 8) & 0xFF) + 0xA2) / 2, b = ((c & 0xFF) + 0x4F) / 2;
                g.fill(bx0 + i * cw, by0 + j * ch, bx0 + (i + 1) * cw, by0 + (j + 1) * ch, 0xFF000000 | (r << 16) | (gr << 8) | b);
            }
        }
        if (!auto) {
            int sel = menu.levelCorner();
            for (int c = 0; c < 4; c++) {
                int[] d = dialCentre(c);
                int px = x + d[0], py = y + d[1];
                int off = menu.corner(c);
                g.fill(px - 7, py - 7, px + 7, py + 7, c == sel ? 0xFFFFFFFF : cornerColor(off));
                g.fill(px - 6, py - 6, px + 6, py + 6, 0xFF2A2D33);
                g.fill(px - 4, py - 4, px + 4, py + 4, 0xFF3C414B);
                // knob pointer: rotates as the knob is turned (one full turn = 0.5 mm)
                double a = off / 50.0 * Math.PI * 2 - Math.PI / 2;
                for (int k = 1; k <= 4; k++) {
                    int tx = px + (int) Math.round(Math.cos(a) * k * 1.4);
                    int ty = py + (int) Math.round(Math.sin(a) * k * 1.4);
                    g.fill(tx, ty, tx + 1, ty + 1, 0xFFE8E8E8);
                }
            }
            // paper-drag gauge for the selected corner
            int gx0 = x + 8, gx1 = x + 136, gy = y + 103;
            g.fill(gx0 - 1, gy - 1, gx1 + 1, gy + 6, Ui.BORDER);
            int mid = (gx0 + gx1) / 2;
            int tol = (gx1 - gx0) * PrinterBlockEntity.LEVEL_TOLERANCE / 60;
            g.fill(gx0, gy, mid - tol, gy + 5, 0xFF2E5A8A);
            g.fill(mid - tol, gy, mid + tol, gy + 5, 0xFF2F8F4E);
            g.fill(mid + tol, gy, gx1, gy + 5, 0xFF8A3A2E);
            if (sel >= 0) {
                int off = Math.max(-30, Math.min(30, menu.corner(sel)));
                int mx = mid + off * (gx1 - gx0) / 60;
                g.fill(mx - 1, gy - 2, mx + 2, gy + 7, 0xFFFFFFFF);
            }
        }
        // ---- right: part health cards
        int rx = x + 144;
        String[] keys = {"printcraft.gui.part_nozzle", "printcraft.gui.part_hotend", "printcraft.gui.part_plate"};
        int[] health = {menu.nozzleHealth(), menu.hotendHealth(), menu.plateHealth()};
        for (int i = 0; i < 3; i++) {
            int cy = y + 17 + i * 23;
            Ui.panel(g, rx, cy, x + 276, cy + 21);
            Ui.bar(g, rx + 4, cy + 14, x + 272, cy + 17, Math.max(0, health[i]) / 100f, Ui.healthColor(health[i]) | 0xFF000000);
        }
        Ui.panel(g, rx, y + 87, x + 276, y + 137);
    }

    private void healthBar(GuiGraphics g, int rx, int by, int health) {
        Ui.bar(g, rx, by, rx + 122, by + 4, Math.max(0, health) / 100f, Ui.healthColor(health) | 0xFF000000);
    }

    private static int heat(double hundredths) {
        double t = Math.max(-1, Math.min(1, hundredths / 25.0));
        int r, gr, b;
        if (t >= 0) {
            r = 60 + (int) (195 * t);
            gr = 200 - (int) (120 * t);
            b = 80 - (int) (60 * t);
        } else {
            r = 60 + (int) (20 * -t);
            gr = 200 - (int) (60 * -t);
            b = 80 + (int) (175 * -t);
        }
        return 0xFF000000 | (r << 16) | (gr << 8) | b;
    }

    private static int cornerColor(int offset) {
        int a = Math.abs(offset);
        if (a <= PrinterBlockEntity.LEVEL_TOLERANCE) {
            return Ui.GOOD;
        }
        return a <= 12 ? Ui.WARN : Ui.BAD;
    }

    // ================================================================== drawing: labels

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        // short tier name so it never runs into the tab buttons
        Component shortTitle = Component.translatable("printcraft.tier." + menu.tier().id());
        if (menu.tier() != PrinterTier.DELTA_XL) {
            g.drawString(font, font.plainSubstrByWidth(shortTitle.getString(), 62), titleLabelX, titleLabelY, Ui.TEXT, false);
        }
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, Ui.DIM, false);

        // machine row captions
        int capY = PrinterMenu.ROW_Y - 9;
        g.drawString(font, Component.translatable(menu.tier().heads > 1 ? "printcraft.gui.heads"
                : menu.tier().internalFeeds() > 0 ? "printcraft.gui.mixer_spools" : menu.hasAms() ? "printcraft.gui.spool_ams" : "printcraft.gui.spool"), PrinterMenu.SPOOL_X, capY, Ui.DIM, false);
        g.drawString(font, Component.translatable("printcraft.gui.parts"), PrinterMenu.PLATE_X, capY, Ui.DIM, false);
        g.drawString(font, Component.translatable("printcraft.gui.output"), PrinterMenu.OUTPUT_X - 6, capY, Ui.DIM, false);
        String power = "\u26A1 " + Ui.energy(menu.energy()) + (menu.energyUse() > 0 ? "  -" + menu.energyUse() + " E/t"
                : menu.energyUse() < 0 ? "  " + Component.translatable("printcraft.gui.charging").getString() : "");
        g.drawString(font, power, 162, PrinterMenu.ROW_Y, menu.energyPermille() > 0 ? Ui.TEXT : Ui.BAD, false);

        switch (tab) {
            case DEVICE -> deviceLabels(g);
            case FILES -> filesLabels(g);
            case FILAMENT -> filamentLabels(g);
            case MAINTENANCE -> maintenanceLabels(g);
            case MONITOR -> monitorLabels(g);
            case NETWORK -> networkLabels(g);
        }
    }

    private void deviceLabels(GuiGraphics g) {
        PrinterBlockEntity be = blockEntity();
        PrinterTier tier = menu.tier();
        Mode mode = menu.mode();

        // live view: the part as printed so far
        renderCamera(g, be);
        g.drawString(font, Component.translatable("printcraft.gui.live"), 10, 22, 0xFFE04848, false);
        if (be != null && be.hasMixer()) {
            mixerBadge(g, be, 9, 33);
        }
        Component modeText = Component.translatable(mode.key());
        g.drawString(font, modeText, 134 - font.width(modeText), 22, modeColor(mode), false);
        if (mode == Mode.LEVELING) {
            String p = Component.translatable("printcraft.gui.probing").getString() + " "
                    + (100 - menu.levelTicks() * 100 / 120) + "%";
            g.drawString(font, p, 72 - font.width(p) / 2, 34, Ui.WARN, false);
        }
        Problem problem = menu.problem();
        if (problem != Problem.NONE) {
            g.fill(7, 90, 137, 103, 0xE0602020);
            String msg = problemText(problem).getString();
            g.drawString(font, font.plainSubstrByWidth("⚠ " + msg, 126), 10, 93, 0xFFFFD0D0, false);
        }

        // job + progress
        PrintedModelData job = be == null ? null : be.job();
        g.drawString(font, job == null ? Component.translatable("printcraft.gui.no_job").getString()
                : font.plainSubstrByWidth(job.name(), 128), 7, 107, job == null ? Ui.DIM : Ui.TEXT, false);
        int total = menu.total();
        if (total > 0) {
            int pct = Math.round(menu.progress() * 100f / total);
            String line = layerText(be) + "  " + pct + "%";
            if (mode == Mode.PRINTING || mode == Mode.SWAPPING) {
                line += "  -" + Ui.time(remainingSeconds(be));
            }
            g.drawString(font, line, 7, 126, Ui.DIM, false);
        }

        // right column
        int rx = 147;
        row(g, rx, TOP + 4, "printcraft.gui.nozzle", tempText(menu.nozzleTemp(), menu.nozzleTarget()),
                nozzleColor(be));
        row(g, rx, TOP + 20, "printcraft.gui.bed", tempText(menu.bedTemp(), menu.bedTarget()), bedColor(be));
        if (tier.worldPrinter()) {
            int a = menu.areaSize();
            row(g, rx, TOP + 36, "printcraft.gui.area", a + "\u00B3", Ui.TEXT);
        } else if (tier.enclosed) {
            row(g, rx, TOP + 36, "printcraft.gui.chamber", menu.chamberTemp() + "°C", Ui.TEXT);
        } else {
            BedPlateItem.Type plate = menu.slots.get(PrinterBlockEntity.SLOT_PLATE).getItem().getItem() instanceof BedPlateItem bp ? bp.type() : null;
            row(g, rx, TOP + 36, "printcraft.gui.plate", plate == null
                    ? Component.translatable("printcraft.gui.missing").getString()
                    : Component.translatable("item.printcraft." + plate.id).getString(), plate == null ? Ui.BAD : Ui.TEXT);
        }
        g.drawString(font, Component.translatable("printcraft.gui.speed"), rx, TOP + 53, Ui.DIM, false);
        int q = menu.qualityPercent();
        int lvl = levelErrorClient();
        if (tier.worldPrinter()) {
            // gantry status instead of adhesion: the build sits on the world, not a bed
            int feet = Integer.bitCount(menu.gantryMask() & 15);
            String gantry = Component.translatable("printcraft.gui.gantry", feet).getString();
            g.drawString(font, gantry, rx, TOP + 69, feet == 4 ? Ui.GOOD : Ui.BAD, false);
            titleLabelX = 6;
            titleLabelY = 5;
            return;
        }
        String adhesion = Component.translatable("printcraft.gui.adhesion").getString() + " " + q + "%";
        g.drawString(font, adhesion, rx, TOP + 69, q >= 90 ? Ui.GOOD : q >= 70 ? Ui.WARN : Ui.BAD, false);
        PrinterBlockEntity glueBe = blockEntity();
        if (glueBe != null && glueBe.glueLeft() > 0) {
            // little glue badge after the adhesion figure
            String glue = "+" + Component.translatable("printcraft.gui.glue", glueBe.glueLeft()).getString();
            g.drawString(font, glue, rx + font.width(adhesion) + 4, TOP + 69, 0xFFC08CE6, false);
        }
        String level = lvl <= PrinterBlockEntity.LEVEL_TOLERANCE
                ? Component.translatable("printcraft.gui.level_short_ok").getString()
                : Component.translatable("printcraft.gui.level_short_bad").getString();
        g.drawString(font, level, 272 - font.width(level), TOP + 69,
                lvl <= PrinterBlockEntity.LEVEL_TOLERANCE ? Ui.GOOD : Ui.WARN, false);

        // filament strip labels
        int slots = cardCount();
        int step = slots > 4 ? 16 : 33;
        for (int i = 0; i < slots; i++) {
            ItemStack s = spool(be, i);
            String label = slots > 4 ? "T" + (i + 1)
                    : s.getItem() instanceof FilamentSpoolItem spool ? spool.material().displayName() : "--";
            int sx = 144 + i * step;
            g.drawString(font, label, sx + (step - 4) / 2 - font.width(label) / 2, 110, Ui.DIM, false);
        }
    }

    private void row(GuiGraphics g, int rx, int ry, String key, String value, int valueColor) {
        g.drawString(font, Component.translatable(key), rx, ry, Ui.DIM, false);
        g.drawString(font, value, rx + 40, ry, valueColor, false);
    }

    private static String tempText(int current, int target) {
        return current + " / " + (target > 0 ? target + "°C" : "--");
    }

    private int nozzleColor(@Nullable PrinterBlockEntity be) {
        FilamentMaterial m = currentMaterial(be);
        int t = menu.nozzleTemp();
        if (m == null || menu.nozzleTarget() == 0) {
            return Ui.TEXT;
        }
        if (t < m.nozzleMin - 3 || t > m.nozzleMax + 3) {
            return Ui.WARN;
        }
        return Ui.GOOD;
    }

    private int bedColor(@Nullable PrinterBlockEntity be) {
        FilamentMaterial m = currentMaterial(be);
        int t = menu.bedTemp();
        if (m == null || menu.bedTarget() == 0) {
            return Ui.TEXT;
        }
        if (t < m.bedMin - 3 || t > m.bedMax + 10) {
            return Ui.WARN;
        }
        return Ui.GOOD;
    }

    @Nullable
    private FilamentMaterial currentMaterial(@Nullable PrinterBlockEntity be) {
        if (be == null) {
            return null;
        }
        int tool = Math.max(0, menu.activeTool());
        ItemStack s = spool(be, tool);
        return s.getItem() instanceof FilamentSpoolItem f ? f.material() : null;
    }

    private String layerText(@Nullable PrinterBlockEntity be) {
        if (be == null || be.job() == null || be.plan() == null || be.plan().length == 0) {
            return "";
        }
        int[] plan = be.plan();
        int res = be.job().resolution();
        int cur = plan[Math.min(menu.progress(), plan.length - 1)] / (res * res) + 1;
        int top = plan[plan.length - 1] / (res * res) + 1;
        return Component.translatable("printcraft.gui.layer", Math.min(cur, top), top).getString();
    }

    private int remainingSeconds(@Nullable PrinterBlockEntity be) {
        PrinterTier tier = menu.tier();
        double speed = tier.voxelsPerTick * menu.speedMode().speed;
        if (be != null) {
            NozzleItem.Size n = menu.slots.get(PrinterBlockEntity.SLOT_NOZZLE).getItem().getItem() instanceof NozzleItem ni
                    ? ni.size() : null;
            if (n != null) {
                speed *= n.speedMultiplier;
            }
            FilamentMaterial m = currentMaterial(be);
            if (m != null) {
                speed *= m.speedMultiplier;
            }
        }
        return (int) Math.ceil((menu.total() - menu.progress()) / Math.max(0.01, speed * 20.0));
    }

    private void renderCamera(GuiGraphics g, @Nullable PrinterBlockEntity be) {
        if (be == null || be.job() == null || be.plan() == null) {
            return;
        }
        PrintedModelData job = be.job();
        int[] plan = be.plan();
        int count = Math.min(menu.progress(), plan.length);
        int[] palette = new int[GcodeParser.MAX_TOOLS];
        for (int i = 0; i < palette.length; i++) {
            palette[i] = be.paletteColor(i);
        }
        int key = count * 31 + Arrays.hashCode(palette) + System.identityHashCode(job);
        if (key != cameraKey || cameraModel == null) {
            cameraKey = key;
            byte[] vox = new byte[job.voxels().length];
            boolean preview = count == 0;
            for (int i = 0; i < (preview ? plan.length : count); i++) {
                vox[plan[i]] = job.voxels()[plan[i]];
            }
            if (preview) {
                // nothing printed yet: show a ghost preview of the whole model in grey
                Arrays.fill(palette, 0x4A4F59);
            }
            cameraModel = new PrintedModelData(job.resolution(), vox, palette, job.name());
            cameraStack = new ItemStack(ModContent.PRINTED_MODEL_ITEM);
            cameraStack.set(ModContent.PRINTED_MODEL, cameraModel);
        }
        g.pose().pushPose();
        g.pose().translate(72, 66, 100);
        float scale = 4.2f;
        g.pose().scale(scale, scale, scale);
        g.renderItem(cameraStack, -8, -8);
        g.pose().popPose();
    }

    private void filesLabels(GuiGraphics g) {
        if (files.isEmpty()) {
            g.drawString(font, Component.translatable("printcraft.gui.no_files"), LIST_X + 3, LIST_Y + 2, Ui.DIM, false);
            g.drawString(font, Component.translatable("printcraft.gui.no_files2"), LIST_X + 3, LIST_Y + 12, Ui.DIM, false);
        }
        for (int row = 0; row < ROWS; row++) {
            int i = scroll + row;
            if (i >= files.size()) {
                break;
            }
            String name = font.plainSubstrByWidth(GcodeLibrary.displayName(files.get(i)), LIST_W - 8);
            g.drawString(font, name, LIST_X + 3, LIST_Y + row * ROW_H + 1, i == selected ? 0xFFFFFFFF : Ui.TEXT, false);
        }
        int ix = 206, iy = 86;
        int res = menu.resolution();
        String detail = Component.translatable("printcraft.gui.detail").getString() + " ";
        g.drawString(font, detail, ix, iy, Ui.DIM, false);
        g.drawString(font, res > 0 ? res + "³" : Component.translatable("printcraft.gui.no_nozzle").getString(),
                ix + font.width(detail), iy, res > 0 ? Ui.TEXT : Ui.BAD, false);
        PrinterBlockEntity sbe = blockEntity();
        int extra = sbe == null ? 0 : sbe.supportVoxels();
        if (extra > 0) {
            // what the supports add to the loaded job
            int pct = (int) Math.round(100.0 * extra * com.evoled.printcraft.core.Supports.GRAMS
                    / Math.max(1, sbe.job().filledCount()));
            g.drawString(font, Component.translatable("printcraft.gui.supports_extra", pct), ix, iy + 10, 0xFF8FE0A8, false);
        } else if (selected >= 0 && selected < files.size()) {
            try {
                long kb = Files.size(files.get(selected)) / 1024;
                g.drawString(font, kb + " KB", ix, iy + 10, Ui.DIM, false);
            } catch (IOException ignored) {
            }
        }
        String status = ClientUploader.status();
        if (!status.isEmpty()) {
            List<net.minecraft.util.FormattedCharSequence> lines = font.split(Component.literal(status), 68);
            for (int i = 0; i < Math.min(2, lines.size()); i++) {
                g.drawString(font, lines.get(i), ix, iy + 24 + i * 10, Ui.DIM, false);
            }
        }
    }

    /**
     * The spool feeding a tool, as the client sees it: the printer's own slots come from the menu
     * (block entity items aren't synced to clients), AMS contents from the synced AMS block entity.
     */
    private ItemStack spool(@Nullable PrinterBlockEntity be, int tool) {
        return route(be, tool).stack;
    }

    private record Route(ItemStack stack, String label) {
    }

    /** Client-side mirror of the printer's filament routing (own slots from the menu, AMS from synced BEs). */
    private Route route(@Nullable PrinterBlockEntity be, int tool) {
        PrinterTier tier = menu.tier();
        List<com.evoled.printcraft.common.block.AmsBlockEntity> units = be == null ? List.of() : be.amsUnits();
        int internal = tier.internalFeeds();
        if (internal > 0) {
            if (tool < internal) {
                return new Route(menu.slots.get(PrinterBlockEntity.SLOT_SPOOL_0 + tool).getItem(), "Spool " + (tool + 1));
            }
            int unit = (tool - internal) / 4;
            if (unit < units.size()) {
                int slot = (tool - internal) % 4;
                return new Route(units.get(unit).getItem(slot), "AMS" + (unit + 1) + " #" + (slot + 1));
            }
            return new Route(ItemStack.EMPTY, "-");
        }
        if (tier.heads > 1) {
            int head = tool % tier.heads;
            int unit = tool / 4;
            if (unit < units.size()) {
                int slot = tool % 4;
                return new Route(units.get(unit).getItem(slot), "AMS" + (unit + 1) + " #" + (slot + 1) + " \u2192 H" + (head + 1));
            }
            return new Route(menu.slots.get(head).getItem(), "Head " + (head + 1));
        }
        if (!units.isEmpty()) {
            int unit = (tool / 4) % units.size();
            int slot = tool % 4;
            return new Route(units.get(unit).getItem(slot), "AMS" + (unit + 1) + " #" + (slot + 1));
        }
        return new Route(tool == 0 ? menu.slots.get(PrinterBlockEntity.SLOT_SPOOL_0).getItem() : ItemStack.EMPTY, "Spool");
    }

    private int cardCount() {
        PrinterBlockEntity be = blockEntity();
        return be == null ? 1 : Math.max(1, be.toolCount());
    }

    /** Little "MIXER" pill; rainbow and spinning dots while a blend is printing. */
    private void mixerBadge(GuiGraphics g, PrinterBlockEntity be, int x, int y) {
        boolean on = be.clientBlending();
        String text = Component.translatable("printcraft.gui.mixer_badge").getString();
        int w = font.width(text) + 14;
        int border = on ? 0xFF000000 | net.minecraft.util.Mth.hsvToRgb((Util.getMillis() % 3000L) / 3000f, 0.6f, 1f) : 0xFF6B3A8C;
        g.fill(x, y, x + w, y + 11, border);
        g.fill(x + 1, y + 1, x + w - 1, y + 10, 0xFF2A1838);
        // four dots = the four inlets; they chase while blending
        int[] dots = {0x00B7EB, 0xE6007E, 0xF2D13A, 0xF2F2F2};
        int lit = on ? (int) ((Util.getMillis() / 150) % 4) : -1;
        for (int k = 0; k < 4; k++) {
            int dx = x + 3 + (k % 2) * 3, dy = y + 3 + (k / 2) * 3;
            g.fill(dx, dy, dx + 2, dy + 2, (k == lit ? 0xFF000000 : 0x90000000) | dots[k]);
        }
        g.drawString(font, text, x + 11, y + 2, on ? 0xFFF0D8FF : 0xFFC8A8E0, false);
    }

    private static final int MIX_X0 = 138, MIX_X1 = 274, MIX_Y0 = 122, MIX_Y1 = 135;

    /**
     * Filament tab strip when a Colour Mixer is fitted (beside the temperature buttons): the MIXER
     * badge, a C/M/Y/W checklist and the blends in this job. Hover it for the details.
     */
    private void mixerPanel(GuiGraphics g, PrinterBlockEntity be) {
        g.fill(MIX_X0, MIX_Y0, MIX_X1, MIX_Y1, Ui.BORDER);
        g.fill(MIX_X0 + 1, MIX_Y0 + 1, MIX_X1 - 1, MIX_Y1 - 1, Ui.PANEL);
        mixerBadge(g, be, MIX_X0 + 1, MIX_Y0 + 1);
        boolean[] have = com.evoled.printcraft.common.MixerRules.present(be.clientMixFeeds());
        String[] letters = {"C", "M", "Y", "W"};
        int cx = MIX_X0 + 50;
        for (int k = 0; k < 4; k++) {
            int c = com.evoled.printcraft.common.MixerRules.rgb(com.evoled.printcraft.common.MixerRules.REQUIRED[k]);
            int bx = cx + k * 12;
            g.fill(bx, MIX_Y0 + 1, bx + 11, MIX_Y1 - 1, have[k] ? Ui.GOOD : Ui.BAD);
            g.fill(bx + 1, MIX_Y0 + 2, bx + 10, MIX_Y1 - 2, have[k] ? 0xFF000000 | c : 0xFF2A2D33);
            int tc = have[k] ? (k >= 2 ? 0xFF15181D : 0xFFFFFFFF) : Ui.BAD;
            g.drawString(font, letters[k], bx + 6 - font.width(letters[k]) / 2, MIX_Y0 + 3, tc, false);
        }
        int sx = cx + 4 * 12 + 3;
        if (!be.clientMixerReady()) {
            g.drawString(font, "!", sx + 2, MIX_Y0 + 3, Ui.WARN, false);
            return;
        }
        // blends in this job: result colour chips (the one printing now is outlined)
        int shown = 0;
        for (int t = 0; t < GcodeParser.MAX_TOOLS && sx + 9 < MIX_X1 - 1; t++) {
            if (be.mixTarget(t) < 0) {
                continue;
            }
            shown++;
            boolean act = be.clientBlending() && menu.activeTool() == t;
            g.fill(sx, MIX_Y0 + 2, sx + 9, MIX_Y1 - 2, act ? 0xFFFFFFFF : Ui.BORDER);
            g.fill(sx + 1, MIX_Y0 + 3, sx + 8, MIX_Y1 - 3, 0xFF000000 | be.clientPrintColor(t));
            sx += 10;
        }
        if (shown == 0) {
            g.drawString(font, "\u2713", sx + 2, MIX_Y0 + 3, Ui.GOOD, false);
        }
    }

    /** Tooltip for the mixer strip: what's missing (and what's loaded that doesn't count) or the blends. */
    private List<Component> mixerTooltip(PrinterBlockEntity be) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("printcraft.gui.mixer_title").withStyle(net.minecraft.ChatFormatting.LIGHT_PURPLE));
        boolean[] have = com.evoled.printcraft.common.MixerRules.present(be.clientMixFeeds());
        StringBuilder missing = new StringBuilder();
        for (int k = 0; k < have.length; k++) {
            if (!have[k]) {
                if (missing.length() > 0) {
                    missing.append(", ");
                }
                missing.append(Component.translatable("color.minecraft."
                        + com.evoled.printcraft.common.MixerRules.REQUIRED[k].getName()).getString());
            }
        }
        if (missing.length() > 0) {
            lines.add(Component.translatable("printcraft.gui.mixer_missing", missing.toString())
                    .withStyle(net.minecraft.ChatFormatting.GOLD));
            // loaded AMS colours the mixer ignores
            StringBuilder ignored = new StringBuilder();
            for (int s = 0; s < GcodeParser.MAX_TOOLS; s++) {
                int c = be.clientSpoolColor(s);
                if (c >= 0 && be.isAmsFeed(s) && com.evoled.printcraft.common.MixerRules.role(c) < 0) {
                    String n = nearestDyeName(c);
                    if (ignored.indexOf(n) < 0) {
                        if (ignored.length() > 0) {
                            ignored.append(", ");
                        }
                        ignored.append(n);
                    }
                }
            }
            if (ignored.length() > 0) {
                lines.add(Component.translatable("printcraft.gui.mixer_ignored", ignored.toString())
                        .withStyle(net.minecraft.ChatFormatting.GRAY));
            }
            lines.add(Component.translatable("printcraft.gui.mixer_how").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        } else {
            lines.add(Component.translatable("printcraft.gui.mixer_ready").withStyle(net.minecraft.ChatFormatting.GREEN));
            int blends = 0;
            for (int t = 0; t < GcodeParser.MAX_TOOLS; t++) {
                if (be.mixTarget(t) >= 0) {
                    blends++;
                }
            }
            lines.add(Component.translatable(blends > 0 ? "printcraft.gui.mixer_blends" : "printcraft.gui.mixer_none", blends)
                    .withStyle(net.minecraft.ChatFormatting.GRAY));
        }
        return lines;
    }

    private static String nearestDyeName(int color) {
        net.minecraft.world.item.DyeColor best = net.minecraft.world.item.DyeColor.WHITE;
        long bestD = Long.MAX_VALUE;
        for (net.minecraft.world.item.DyeColor d : net.minecraft.world.item.DyeColor.values()) {
            int c = com.evoled.printcraft.common.MixerRules.rgb(d);
            long dr = ((c >> 16) & 0xFF) - ((color >> 16) & 0xFF), dg = ((c >> 8) & 0xFF) - ((color >> 8) & 0xFF),
                    db = (c & 0xFF) - (color & 0xFF);
            long dist = dr * dr + dg * dg + db * db;
            if (dist < bestD) {
                bestD = dist;
                best = d;
            }
        }
        return Component.translatable("color.minecraft." + best.getName()).getString();
    }

    private void filamentLabels(GuiGraphics g) {
        PrinterBlockEntity be = blockEntity();
        PrinterTier tier = menu.tier();
        if (be != null && be.hasMixer()) {
            mixerPanel(g, be);
        }
        int cards = cardCount();
        if (cards > 4) {
            for (int i = 0; i < cards; i++) {
                int cx = 6 + (i % 4) * 67, cy = 19 + (i / 4) * 51;
                Route rt = route(be, i);
                g.drawString(font, "T" + (i + 1), cx + 17, cy + 5, Ui.TEXT, false);
                if (rt.stack().getItem() instanceof FilamentSpoolItem) {
                    g.drawString(font, font.plainSubstrByWidth(rt.label(), 30), cx + 33, cy + 5, Ui.DIM, false);
                    int rgb = FilamentSpoolItem.color(rt.stack());
                    g.drawString(font, font.plainSubstrByWidth(com.evoled.printcraft.common.ColorNames.name(rgb), 60), cx + 4,
                            cy + 17, Ui.TEXT, false);
                } else {
                    g.drawString(font, font.plainSubstrByWidth(rt.label(), 60), cx + 4, cy + 17, Ui.DIM, false);
                }
                if (rt.stack().getItem() instanceof FilamentSpoolItem sp) {
                    g.drawString(font, sp.material().displayName() + " " + FilamentSpoolItem.gramsLeft(rt.stack()) + "g",
                            cx + 4, cy + 27, Ui.TEXT, false);
                    int moist = FilamentSpoolItem.moisture(rt.stack()) / 10;
                    g.drawString(font, moist + "% \u2248", cx + 4, cy + 35, moist < 30 ? Ui.GOOD : moist < 60 ? Ui.WARN : Ui.BAD, false);
                } else {
                    g.drawString(font, Component.translatable("printcraft.gui.empty_slot"), cx + 4, cy + 29, Ui.DIM, false);
                }
            }
            return;
        }
        for (int i = 0; i < cards; i++) {
            int cx = 6 + (i % 2) * 136, cy = 19 + (i / 2) * 51;
            String source = route(be, i).label();
            g.drawString(font, source, cx + 128 - font.width(source), cy + 4, Ui.DIM, false);
            ItemStack s = spool(be, i);
            if (!(s.getItem() instanceof FilamentSpoolItem spool)) {
                g.drawString(font, Component.translatable(s.isEmpty() ? "printcraft.gui.empty_slot" : "printcraft.gui.empty_spool"),
                        cx + 5, cy + 8, Ui.DIM, false);
                continue;
            }
            FilamentMaterial m = spool.material();
            g.drawString(font, m.displayName() + "  " + FilamentSpoolItem.gramsLeft(s) + " g", cx + 24, cy + 4, Ui.TEXT, false);
            // the colour by name and hex, and which mixer feed it counts as
            int rgb = FilamentSpoolItem.color(s);
            int role = com.evoled.printcraft.common.MixerRules.role(rgb);
            String hexTag = com.evoled.printcraft.common.ColorNames.hex(rgb) + (role >= 0 ? " " + "CMYWK".charAt(role) : "");
            String cname = font.plainSubstrByWidth(com.evoled.printcraft.common.ColorNames.name(rgb), 100 - font.width(hexTag));
            g.drawString(font, cname, cx + 24, cy + 13, 0xFFE8D9A0, false);
            g.drawString(font, hexTag, cx + 28 + font.width(cname), cy + 13, Ui.DIM, false);
            boolean nozzleOk = m.nozzleMin <= tier.maxNozzleTemp;
            boolean bedOk = m.bedMin <= tier.maxBedTemp;
            g.drawString(font, "♨ " + m.nozzleMin + "-" + m.nozzleMax + "°C", cx + 4, cy + 23,
                    nozzleOk ? Ui.TEXT : Ui.BAD, false);
            g.drawString(font, "▭ " + m.bedMin + "-" + m.bedMax + "°C", cx + 70, cy + 23, bedOk ? Ui.TEXT : Ui.BAD, false);
            int moist = FilamentSpoolItem.moisture(s) / 10;
            String wet = moist < 30 ? "dry" : moist < 60 ? "damp" : "wet";
            g.drawString(font, Component.translatable("printcraft.gui.moisture",
                            Component.translatable("printcraft.moisture." + wet), moist), cx + 4, cy + 32,
                    moist < 30 ? Ui.GOOD : moist < 60 ? Ui.WARN : Ui.BAD, false);
            if (m.prefersEnclosure && !tier.enclosed) {
                g.drawString(font, "⚠", cx + 122, cy + 32, Ui.WARN, false);
            }
        }
    }

    private void maintenanceLabels(GuiGraphics g) {
        PrinterTier tier = menu.tier();
        g.drawString(font, Component.translatable(tier.autoLevel ? "printcraft.gui.auto_bed" : "printcraft.gui.manual_bed"),
                8, 20, Ui.TEXT, false);
        int lvl = levelErrorClient();
        boolean good = lvl <= PrinterBlockEntity.LEVEL_TOLERANCE;
        if (!tier.autoLevel) {
            String[] names = {"BL", "BR", "FL", "FR"};
            int sel = menu.levelCorner();
            for (int c = 0; c < 4; c++) {
                int[] d = dialCentre(c);
                // label sits just inside the bed, next to its dial
                String nm = names[c];
                int lx = c % 2 == 0 ? d[0] + 9 : d[0] - 9 - font.width(nm);
                g.drawString(font, nm, lx, d[1] - 4, 0xFF2A2210, false);
            }
            Component line;
            int color;
            if (sel < 0) {
                line = Component.translatable("printcraft.gui.pick_corner");
                color = Ui.DIM;
            } else {
                int off = menu.corner(sel);
                String word = Math.abs(off) <= PrinterBlockEntity.LEVEL_TOLERANCE ? "good" : off > 0 ? "tight" : "loose";
                line = Component.translatable("printcraft.gui.paper_feel", names[sel], Component.translatable("printcraft.level." + word));
                color = cornerColor(off);
            }
            g.drawString(font, line, 72 - font.width(line) / 2, 92, color, false);
            g.drawString(font, Component.translatable("printcraft.level.loose"), 8, 111, 0xFF6A8FB8, false);
            Component tight = Component.translatable("printcraft.level.tight");
            g.drawString(font, tight, 136 - font.width(tight), 111, 0xFFB86A5E, false);
            Component overall = Component.translatable(good ? "printcraft.gui.level_short_ok" : "printcraft.gui.level_short_bad");
            g.drawString(font, overall, 72 - font.width(overall) / 2, 111, good ? Ui.GOOD : Ui.WARN, false);
        } else {
            String state = menu.mode() == Mode.LEVELING
                    ? Component.translatable("printcraft.gui.probing").getString() + " " + (100 - menu.levelTicks() * 100 / 120) + "%"
                    : menu.levelCompensated() ? Component.translatable("printcraft.gui.mesh_ok").getString()
                    : Component.translatable("printcraft.gui.mesh_stale").getString();
            g.drawString(font, state, 72 - font.width(state) / 2, 95, menu.levelCompensated() ? Ui.GOOD : Ui.WARN, false);
        }

        // part cards
        int rx = 148;
        String[] keys = {"printcraft.gui.part_nozzle", "printcraft.gui.part_hotend", "printcraft.gui.part_plate"};
        int[] health = {menu.nozzleHealth(), menu.hotendHealth(), menu.plateHealth()};
        for (int i = 0; i < 3; i++) {
            part(g, rx, 20 + i * 23, keys[i], health[i]);
        }
        // stats, two columns
        int c1 = 148, c2 = 212, sy = 91;
        stat(g, c1, sy, Component.translatable("printcraft.stat.prints", menu.printsDone()));
        stat(g, c2, sy, Component.translatable("printcraft.stat.waste", menu.wasteGrams()));
        stat(g, c1, sy + 11, Component.translatable("printcraft.stat.nozzle", tier.maxNozzleTemp));
        stat(g, c2, sy + 11, Component.translatable("printcraft.stat.bed", tier.maxBedTemp));
        stat(g, c1, sy + 22, Component.translatable("printcraft.stat.detail", tier.maxResolution));
        stat(g, c2, sy + 22, Component.translatable(tier.enclosed ? "printcraft.stat.enclosed" : "printcraft.stat.open"));
        stat(g, c1, sy + 33, Component.translatable("printcraft.stat.ams", menu.get(PrinterBlockEntity.DATA_HAS_AMS), tier.maxAms));
        stat(g, c2, sy + 33, Component.translatable(tier.autoLevel ? "printcraft.stat.autolevel" : "printcraft.stat.manual"));
    }

    private void stat(GuiGraphics g, int x, int y, Component text) {
        g.drawString(font, font.plainSubstrByWidth(text.getString(), 62), x, y, Ui.DIM, false);
    }

    private void turnSelected(boolean tighten, boolean fine) {
        int sel = menu.levelCorner();
        if (sel < 0) {
            return;
        }
        click((fine ? PrinterBlockEntity.BUTTON_FINE_KNOB_0 : PrinterBlockEntity.BUTTON_KNOB_0) + sel * 2 + (tighten ? 1 : 0));
    }

    private void part(GuiGraphics g, int rx, int ry, String key, int health) {
        g.drawString(font, Component.translatable(key), rx, ry, Ui.TEXT, false);
        String v = health < 0 ? Component.translatable("printcraft.gui.missing").getString() : health + "%";
        g.drawString(font, v, rx + 124 - font.width(v), ry, health < 0 ? Ui.BAD : Ui.healthColor(health), false);
    }

    private int levelErrorClient() {
        int worst = 0;
        for (int c = 0; c < 4; c++) {
            worst = Math.max(worst, Math.abs(menu.corner(c)));
        }
        if (menu.tier().autoLevel && menu.levelCompensated()) {
            worst /= 10;
        }
        return worst;
    }

    private Component problemText(Problem problem) {
        int arg = menu.problemArg();
        return switch (problem) {
            case NO_FILAMENT -> {
                PrinterBlockEntity be = blockEntity();
                yield be != null && be.hasMixer() && be.mixTarget(arg) >= 0
                        ? Component.translatable("printcraft.gui.no_blend_feed")
                        : Component.translatable(problem.key(), "T" + (arg + 1));
            }
            default -> Component.translatable(problem.key(), arg);
        };
    }

    private static int modeColor(Mode mode) {
        return switch (mode) {
            case PRINTING, FINISHED -> Ui.GOOD;
            case HEATING, LEVELING, SWAPPING -> Ui.WARN;
            case PAUSED, FAILED -> Ui.BAD;
            default -> Ui.DIM;
        };
    }

    private static int accent(PrinterTier tier) {
        return switch (tier) {
            case BASIC -> 0xFF9AA3AD;
            case PRO -> 0xFF3D8BFF;
            case INDUSTRIAL -> 0xFFFF8A1F;
            case TOOLCHANGER -> 0xFFB65CFF;
            case LARGE -> 0xFFE8C547;
            case DELTA -> 0xFF2EC4B6;
            case DELTA_XL -> 0xFFE84A8B;
        };
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
        PrinterBlockEntity id = blockEntity();
        if (id != null && menu.tier() != PrinterTier.DELTA_XL && mouseX >= leftPos + 4 && mouseX < leftPos + 70
                && mouseY >= topPos + 2 && mouseY < topPos + 15) {
            g.renderTooltip(font, Component.literal(id.device().label()), mouseX, mouseY);
        }
        PrinterBlockEntity be = blockEntity();
        if (tab == Tab.FILAMENT && be != null && be.hasMixer()) {
            int rx = mouseX - leftPos, ry = mouseY - topPos;
            if (rx >= MIX_X0 && rx < MIX_X1 && ry >= MIX_Y0 && ry < MIX_Y1) {
                g.renderTooltip(font, mixerTooltip(be).stream().flatMap(c -> font.split(c, 220).stream()).toList(), mouseX, mouseY);
            }
        }
    }

    // ================================================================== input

    private boolean inList(double mx, double my) {
        double rx = mx - leftPos, ry = my - topPos;
        return tab == Tab.FILES && rx >= LIST_X && rx < LIST_X + LIST_W && ry >= LIST_Y && ry < LIST_Y + ROWS * ROW_H;
    }

    private boolean onBed(double mx, double my) {
        double rx = mx - leftPos, ry = my - topPos;
        return tab == Tab.MAINTENANCE && !menu.tier().autoLevel && rx >= BED_X0 - 2 && rx < BED_X1 + 2
                && ry >= BED_Y0 - 2 && ry < BED_Y1 + 2;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && onBed(mouseX, mouseY) && !menu.mode().isRunning()) {
            // pick the nearest corner: the head drives there for the paper test
            double rx = mouseX - leftPos, ry = mouseY - topPos;
            int corner = (rx > (BED_X0 + BED_X1) / 2.0 ? 1 : 0) + (ry > (BED_Y0 + BED_Y1) / 2.0 ? 2 : 0);
            click(PrinterBlockEntity.BUTTON_SELECT_CORNER_0 + corner);
            return true;
        }
        if (button == 0 && inMonitorList(mouseX, mouseY)) {
            int i = monScroll + (int) ((mouseY - topPos - MON_Y) / MON_ROW_H);
            if (i < monitorEntries().size()) {
                if (i == monSel) {
                    monitorPrint(); // double click prints
                } else {
                    monSel = i;
                }
            }
            return true;
        }
        if (button == 0 && inList(mouseX, mouseY)) {
            int row = (int) ((mouseY - topPos - LIST_Y) / ROW_H);
            int i = scroll + row;
            if (i < files.size()) {
                if (i == selected && loadButton.active) {
                    loadSelected();
                } else {
                    selected = i;
                    updateWidgets();
                }
            }
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (inMonitorList(mouseX, mouseY)) {
            monScroll = Math.max(0, monScroll - (int) Math.signum(scrollY));
            return true;
        }
        if (onBed(mouseX, mouseY) && menu.levelCorner() >= 0 && scrollY != 0) {
            turnSelected(scrollY > 0, true); // scroll = fine 0.01 mm steps
            return true;
        }
        if (inList(mouseX, mouseY)) {
            scroll = Math.max(0, Math.min(Math.max(0, files.size() - ROWS), scroll - (int) Math.signum(scrollY)));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void removed() {
        super.removed();
        ClientUploader.clearStatus();
    }
}
