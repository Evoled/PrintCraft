package com.evoled.printcraft.common;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;

/**
 * A device's identity on the PrintCraft network: a unique MAC address handed out when it's placed,
 * and a name you can change. Printers, computers and scanners each carry one.
 */
public final class DeviceInfo {
    public static final int MAX_NAME = 24;

    private String mac = "";
    private String name = "";

    public String mac() {
        return mac;
    }

    public String name() {
        return name;
    }

    public boolean assigned() {
        return !mac.isEmpty();
    }

    /** Gives a newly placed device its MAC and a default name. True if anything changed. */
    public boolean ensure(MinecraftServer server, String kind) {
        if (server == null || assigned()) {
            return false;
        }
        mac = DeviceNetwork.get(server).newMac();
        if (name.isEmpty()) {
            name = kind + "-" + mac.substring(mac.length() - 5).replace(":", "");
        }
        return true;
    }

    /**
     * Applies settings from the Network panel. A blank MAC means "give me a new one". Returns a
     * message for the player.
     */
    public String apply(MinecraftServer server, String newName, String newMac) {
        StringBuilder msg = new StringBuilder();
        String n = newName == null ? "" : newName.replaceAll("[\\p{Cntrl}]", "").trim();
        if (!n.isEmpty() && !n.equals(name)) {
            name = n.length() > MAX_NAME ? n.substring(0, MAX_NAME) : n;
            msg.append("Renamed to ").append(name);
        }
        DeviceNetwork net = DeviceNetwork.get(server);
        String m = newMac == null ? "" : DeviceNetwork.normalise(newMac);
        if (m.isEmpty()) {
            String old = mac;
            mac = net.newMac();
            net.release(old);
            append(msg, "new MAC " + mac);
        } else if (!m.equals(mac)) {
            if (!DeviceNetwork.valid(m)) {
                append(msg, "\"" + newMac + "\" isn't a MAC address (like 02:3A:91:C4:7E:10)");
            } else if (!net.claim(m)) {
                append(msg, m + " is already used by another device");
            } else {
                net.release(mac);
                mac = m;
                append(msg, "MAC set to " + mac);
            }
        }
        return msg.length() == 0 ? "No changes" : msg.toString();
    }

    private static void append(StringBuilder sb, String s) {
        if (sb.length() > 0) {
            sb.append("; ");
        }
        sb.append(s);
    }

    public void save(CompoundTag tag) {
        if (!mac.isEmpty()) {
            tag.putString("Mac", mac);
        }
        if (!name.isEmpty()) {
            tag.putString("DeviceName", name);
        }
    }

    public void load(CompoundTag tag) {
        if (tag.contains("Mac")) {
            mac = tag.getString("Mac");
        }
        if (tag.contains("DeviceName")) {
            name = tag.getString("DeviceName");
        }
    }

    /** "Delta-7E10 · 02:3A:91:C4:7E:10" */
    public String label() {
        return assigned() ? name + " · " + mac : "(no address yet)";
    }

    /** Implemented by block entities that are on the network. */
    public interface Device {
        DeviceInfo device();

        /** Kind used in default names: "Printer", "PC", "Laptop", "Scanner"... */
        String deviceKind();

        /** Save and sync after the identity changed. */
        void deviceChanged();
    }
}
