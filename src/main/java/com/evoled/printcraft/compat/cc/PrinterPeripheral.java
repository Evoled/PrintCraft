package com.evoled.printcraft.compat.cc;

import com.evoled.printcraft.common.FilamentMaterial;
import com.evoled.printcraft.common.PrinterTier;
import com.evoled.printcraft.common.SpeedMode;
import com.evoled.printcraft.common.block.AmsBlockEntity;
import com.evoled.printcraft.common.block.PrinterBlockEntity;
import com.evoled.printcraft.common.component.PrintedModelData;
import com.evoled.printcraft.common.item.FilamentSpoolItem;
import com.evoled.printcraft.core.SampleGcode;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * CC:Tweaked peripheral "printcraft_printer". Lets a computer read G-code off a floppy disk
 * (disk drive) and send it to the printer, then start/monitor the print.
 *
 * <pre>
 * local p = peripheral.find("printcraft_printer")
 * local f = fs.open("disk/benchy.gcode", "r")
 * p.loadGcode("benchy", f.readAll()) f.close()
 * while p.isLoading() do sleep(0.5) end
 * p.start()
 * </pre>
 */
public class PrinterPeripheral implements IPeripheral {
    private final PrinterBlockEntity printer;

    public PrinterPeripheral(PrinterBlockEntity printer) {
        this.printer = printer;
    }

    @Override
    public String getType() {
        return "printcraft_printer";
    }

    @Override
    public boolean equals(@Nullable IPeripheral other) {
        return other instanceof PrinterPeripheral p && p.printer == printer;
    }

    @Override
    public Object getTarget() {
        return printer;
    }

    // ------------------------------------------------------------------ info

    @LuaFunction(mainThread = true)
    public final String getTier() {
        return printer.tier().id();
    }

    @LuaFunction(mainThread = true)
    public final Map<String, Object> getInfo() {
        PrinterTier t = printer.tier();
        Map<String, Object> m = new HashMap<>();
        m.put("tier", t.id());
        m.put("resolution", printer.effectiveResolution());
        m.put("maxResolution", t.maxResolution);
        m.put("nozzle", printer.nozzle() == null ? 0 : printer.nozzle().millimetres);
        m.put("style", t.style.name().toLowerCase(Locale.ROOT));
        m.put("maxNozzleTemp", t.maxNozzleTemp);
        m.put("voxelsPerSecond", t.voxelsPerTick * 20);
        m.put("heads", t.heads);
        m.put("supportsAms", t.supportsAms);
        m.put("amsUnits", printer.amsUnits().size());
        m.put("maxAms", t.maxAms);
        m.put("tools", printer.toolCount());
        return m;
    }

    @LuaFunction(mainThread = true)
    public final Map<String, Object> getStatus() {
        Map<String, Object> m = new HashMap<>();
        m.put("state", printer.mode().name().toLowerCase(Locale.ROOT));
        m.put("problem", printer.problem().name().toLowerCase(Locale.ROOT));
        m.put("temperature", Math.round(printer.temperature() * 10) / 10.0);
        m.put("targetTemperature", printer.nozzleTarget());
        m.put("bedTemperature", Math.round(printer.bedTemperature() * 10) / 10.0);
        m.put("bedTarget", printer.bedTarget());
        m.put("chamberTemperature", Math.round(printer.chamberTemperature() * 10) / 10.0);
        m.put("speed", printer.speedMode().name().toLowerCase(Locale.ROOT));
        m.put("energy", printer.energyBuffer().amount());
        m.put("energyCapacity", printer.energyBuffer().capacity());
        m.put("levelError", printer.levelError() / 100.0);
        m.put("firstLayerQuality", Math.round(printer.estimateQuality() * 100));
        m.put("progress", printer.progress());
        m.put("total", printer.totalVoxels());
        m.put("percent", printer.totalVoxels() == 0 ? 0 : printer.progress() * 100.0 / printer.totalVoxels());
        m.put("activeTool", printer.activeTool());
        m.put("loading", printer.isLoading());
        m.put("message", printer.lastMessage());
        PrintedModelData job = printer.job();
        if (job != null) {
            m.put("job", job.name());
        }
        return m;
    }

    @LuaFunction(mainThread = true)
    public final double getTemperature() {
        return printer.temperature();
    }

    @LuaFunction(mainThread = true)
    public final boolean isLoading() {
        return printer.isLoading();
    }

    @LuaFunction(mainThread = true)
    public final String getMessage() {
        return printer.lastMessage();
    }

    @LuaFunction(mainThread = true)
    public final List<Map<String, Object>> getSpools() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < printer.toolCount(); i++) {
            ItemStack s = printer.spoolStack(i);
            Map<String, Object> m = new HashMap<>();
            m.put("tool", i);
            describe(m, s);
            out.add(m);
        }
        return out;
    }

    private static void describe(Map<String, Object> m, ItemStack s) {
        if (s.getItem() instanceof FilamentSpoolItem spool) {
            FilamentMaterial mat = spool.material();
            m.put("material", mat.id());
            m.put("color", FilamentSpoolItem.color(s));
            m.put("grams", FilamentSpoolItem.gramsLeft(s));
            m.put("moisture", FilamentSpoolItem.moisture(s) / 10.0);
        } else {
            m.put("material", s.isEmpty() ? "none" : "empty_spool");
        }
    }

    private static void addSpools(List<Map<String, Object>> out, Container c, int n, String source) {
        for (int i = 0; i < n; i++) {
            ItemStack s = c.getItem(i);
            Map<String, Object> m = new HashMap<>();
            m.put("tool", i);
            m.put("source", source);
            if (s.getItem() instanceof FilamentSpoolItem spool) {
                FilamentMaterial mat = spool.material();
                m.put("material", mat.id());
                m.put("color", FilamentSpoolItem.color(s));
                m.put("grams", FilamentSpoolItem.gramsLeft(s));
                m.put("nozzleMin", mat.nozzleMin);
                m.put("nozzleMax", mat.nozzleMax);
                m.put("bedMin", mat.bedMin);
                m.put("bedMax", mat.bedMax);
                m.put("moisture", FilamentSpoolItem.moisture(s) / 10.0);
            } else {
                m.put("material", s.isEmpty() ? "none" : "empty_spool");
            }
            out.add(m);
        }
    }

    // ------------------------------------------------------------------ control

    /** Names of the built-in sample shapes, for loadSample(). */
    @LuaFunction
    public final List<String> listSamples() {
        return SampleGcode.ids();
    }

    /** Loads one of the built-in sample shapes (cube, sphere, house, rainbow, ...). */
    @LuaFunction(mainThread = true)
    public final boolean loadSample(String id) throws LuaException {
        SampleGcode.Sample sample = SampleGcode.byId(id);
        if (sample == null) {
            throw new LuaException("Unknown sample '" + id + "'. Try: " + String.join(", ", SampleGcode.ids()));
        }
        return printer.loadGcodeAsync(sample.fileName(), SampleGcode.generate(sample));
    }

    /**
     * Queues G-code for slicing. Returns true if accepted; poll isLoading()/getMessage() for the result.
     */
    @LuaFunction(mainThread = true)
    public final boolean loadGcode(String name, String gcode) throws LuaException {
        if (gcode.length() > PrinterBlockEntity.MAX_GCODE_CHARS) {
            throw new LuaException("G-code too large");
        }
        return printer.loadGcodeAsync(name, gcode);
    }

    @LuaFunction(mainThread = true)
    public final void setNozzleTemp(int celsius) {
        printer.setNozzleTarget(celsius);
    }

    @LuaFunction(mainThread = true)
    public final void setBedTemp(int celsius) {
        printer.setBedTarget(celsius);
    }

    /** silent, standard, sport or ludicrous */
    @LuaFunction(mainThread = true)
    public final void setSpeed(String mode) throws LuaException {
        try {
            printer.setSpeedMode(SpeedMode.valueOf(mode.toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException ex) {
            throw new LuaException("Speed must be silent, standard, sport or ludicrous");
        }
    }

    @LuaFunction(mainThread = true)
    public final boolean autoLevel() {
        return printer.startAutoLevel();
    }

    @LuaFunction(mainThread = true)
    public final Map<String, Object> getMaintenance() {
        Map<String, Object> m = new HashMap<>();
        m.put("nozzle", partInfo(printer.getItem(PrinterBlockEntity.SLOT_NOZZLE)));
        m.put("hotend", partInfo(printer.getItem(PrinterBlockEntity.SLOT_HOTEND)));
        m.put("plate", partInfo(printer.getItem(PrinterBlockEntity.SLOT_PLATE)));
        List<Double> c = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            c.add(printer.corner(i) / 100.0);
        }
        m.put("bedCorners", c);
        m.put("autoLevel", printer.tier().autoLevel);
        m.put("levelled", printer.levelError() <= PrinterBlockEntity.LEVEL_TOLERANCE);
        m.put("printsDone", printer.printsDone());
        return m;
    }

    private static Map<String, Object> partInfo(ItemStack stack) {
        Map<String, Object> m = new HashMap<>();
        m.put("installed", !stack.isEmpty());
        if (!stack.isEmpty()) {
            m.put("name", stack.getHoverName().getString());
            m.put("health", stack.getMaxDamage() <= 0 ? 100
                    : 100 - stack.getDamageValue() * 100 / stack.getMaxDamage());
        }
        return m;
    }

    @LuaFunction(mainThread = true)
    public final boolean start() {
        return printer.start();
    }

    @LuaFunction(mainThread = true)
    public final boolean pause() {
        return printer.pause();
    }

    @LuaFunction(mainThread = true)
    public final boolean resume() {
        return printer.start();
    }

    @LuaFunction(mainThread = true)
    public final boolean cancel() {
        return printer.cancel();
    }

    @LuaFunction(mainThread = true)
    public final boolean unload() {
        return printer.unload();
    }
}
