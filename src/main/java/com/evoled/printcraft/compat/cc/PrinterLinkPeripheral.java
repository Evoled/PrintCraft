package com.evoled.printcraft.compat.cc;

import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.block.PrinterBlockEntity;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.api.pocket.IPocketAccess;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The pocket computer's end of a Printer Link: the same controls as a printer peripheral, sent to the
 * paired printer over the air. Works anywhere as long as the printer's chunk is loaded. Run the
 * {@code printcraft} program for a live status screen.
 */
public class PrinterLinkPeripheral implements IPeripheral {
    private final IPocketAccess access;

    public PrinterLinkPeripheral(IPocketAccess access) {
        this.access = access;
    }

    @Override
    public String getType() {
        return "printcraft_link";
    }

    @Override
    public boolean equals(@Nullable IPeripheral other) {
        return other instanceof PrinterLinkPeripheral p && p.access == access;
    }

    @Nullable
    private GlobalPos paired() {
        DataComponentPatch data = access.getUpgradeData();
        if (data == null) {
            return null;
        }
        Optional<? extends GlobalPos> pos = data.get(ModContent.PAIRED_PRINTER);
        return pos == null || pos.isEmpty() ? null : pos.get();
    }

    private String pairedName() {
        DataComponentPatch data = access.getUpgradeData();
        Optional<? extends String> name = data == null ? null : data.get(ModContent.PAIRED_NAME);
        return name == null || name.isEmpty() ? "" : name.get();
    }

    /** The paired printer, or null when it isn't loaded (or isn't there any more). */
    @Nullable
    private PrinterBlockEntity printer() {
        GlobalPos pos = paired();
        ServerLevel here = access.getLevel();
        if (pos == null || here == null) {
            return null;
        }
        ServerLevel level = here.getServer().getLevel(pos.dimension());
        if (level == null || !level.isLoaded(pos.pos())) {
            return null;
        }
        return level.getBlockEntity(pos.pos()) instanceof PrinterBlockEntity p ? p : null;
    }

    private PrinterPeripheral target() throws LuaException {
        if (paired() == null) {
            throw new LuaException("Not paired: dock this pocket computer in a printer's monitor");
        }
        PrinterBlockEntity p = printer();
        if (p == null) {
            throw new LuaException("The paired printer is out of reach (its chunk isn't loaded)");
        }
        return new PrinterPeripheral(p);
    }

    // ------------------------------------------------------------------ link

    @LuaFunction(mainThread = true)
    public final boolean isPaired() {
        return paired() != null;
    }

    @LuaFunction(mainThread = true)
    public final boolean isConnected() {
        return printer() != null;
    }

    /** {name, x, y, z, dimension, connected} of the paired printer, or nil. */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> getPrinter() {
        GlobalPos pos = paired();
        if (pos == null) {
            return null;
        }
        Map<String, Object> m = new HashMap<>();
        PrinterBlockEntity p = printer();
        m.put("name", p != null ? p.device().name() : pairedName());
        m.put("x", pos.pos().getX());
        m.put("y", pos.pos().getY());
        m.put("z", pos.pos().getZ());
        m.put("dimension", pos.dimension().location().toString());
        m.put("connected", p != null);
        if (p != null) {
            m.put("tier", p.tier().id());
        }
        return m;
    }

    // ------------------------------------------------------------------ printer controls

    @LuaFunction(mainThread = true)
    public final Map<String, Object> getStatus() throws LuaException {
        return target().getStatus();
    }

    @LuaFunction(mainThread = true)
    public final Map<String, Object> getInfo() throws LuaException {
        return target().getInfo();
    }

    @LuaFunction(mainThread = true)
    public final String getMessage() throws LuaException {
        return target().getMessage();
    }

    @LuaFunction(mainThread = true)
    public final List<Map<String, Object>> getSpools() throws LuaException {
        return target().getSpools();
    }

    @LuaFunction(mainThread = true)
    public final double getTemperature() throws LuaException {
        return target().getTemperature();
    }

    @LuaFunction(mainThread = true)
    public final boolean start() throws LuaException {
        return target().start();
    }

    @LuaFunction(mainThread = true)
    public final boolean pause() throws LuaException {
        return target().pause();
    }

    @LuaFunction(mainThread = true)
    public final boolean resume() throws LuaException {
        return target().resume();
    }

    @LuaFunction(mainThread = true)
    public final boolean cancel() throws LuaException {
        return target().cancel();
    }

    @LuaFunction(mainThread = true)
    public final void setSpeed(String mode) throws LuaException {
        target().setSpeed(mode);
    }

    @LuaFunction(mainThread = true)
    public final boolean loadGcode(String name, String gcode) throws LuaException {
        return target().loadGcode(name, gcode);
    }

    /** Posts a note to the printer's monitor side screen (needs a wireless adapter on the monitor). */
    @LuaFunction(mainThread = true)
    public final boolean postNote(String text) throws LuaException {
        target();
        PrinterBlockEntity p = printer();
        String from = access.getEntity() instanceof net.minecraft.world.entity.player.Player pl ? pl.getGameProfile().getName() : "pocket";
        return p != null && p.postNote(from, text.length() > 80 ? text.substring(0, 80) : text);
    }

    /** True if the printer's monitor has a side screen to post notes to. */
    @LuaFunction(mainThread = true)
    public final boolean hasScreen() throws LuaException {
        target();
        PrinterBlockEntity p = printer();
        return p != null && p.hasAntenna();
    }

    @LuaFunction(mainThread = true)
    public final List<String> listSamples() throws LuaException {
        return target().listSamples();
    }

    @LuaFunction(mainThread = true)
    public final boolean loadSample(String id) throws LuaException {
        return target().loadSample(id);
    }
}
