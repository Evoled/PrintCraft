package com.evoled.printcraft.common;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashSet;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The world's PrintCraft "network": every MAC address ever handed out, so each placed printer,
 * computer and scanner gets one nobody else has. Saved as {@code data/printcraft_network.dat}.
 */
public final class DeviceNetwork extends SavedData {
    private static final Pattern MAC = Pattern.compile("^([0-9A-F]{2}:){5}[0-9A-F]{2}$");
    private static final Random RANDOM = new Random();
    private static final Factory<DeviceNetwork> FACTORY = new Factory<>(DeviceNetwork::new, DeviceNetwork::load, null);

    private final Set<String> used = new HashSet<>();

    public static DeviceNetwork get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "printcraft_network");
    }

    private static DeviceNetwork load(CompoundTag tag, HolderLookup.Provider registries) {
        DeviceNetwork n = new DeviceNetwork();
        ListTag list = tag.getList("Macs", Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) {
            n.used.add(list.getString(i));
        }
        return n;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (String m : used) {
            list.add(StringTag.valueOf(m));
        }
        tag.put("Macs", list);
        return tag;
    }

    /** A fresh, never-used MAC (locally administered, like a virtual NIC: starts 02:). */
    public String newMac() {
        String mac;
        do {
            mac = String.format(Locale.ROOT, "02:%02X:%02X:%02X:%02X:%02X", RANDOM.nextInt(256), RANDOM.nextInt(256),
                    RANDOM.nextInt(256), RANDOM.nextInt(256), RANDOM.nextInt(256));
        } while (used.contains(mac));
        used.add(mac);
        setDirty();
        return mac;
    }

    /** Takes a MAC someone typed. False if it's malformed or another device has it. */
    public boolean claim(String mac) {
        if (!valid(mac) || used.contains(mac)) {
            return false;
        }
        used.add(mac);
        setDirty();
        return true;
    }

    /** Gives a MAC back (its device was renamed to another address). */
    public void release(String mac) {
        if (used.remove(mac)) {
            setDirty();
        }
    }

    public static boolean valid(String mac) {
        return mac != null && MAC.matcher(mac).matches();
    }

    /** "02:3a:91..." / "023A91..." / "02-3A-91..." -> "02:3A:91:..." (or the input if it can't be read). */
    public static String normalise(String mac) {
        String hex = mac == null ? "" : mac.toUpperCase(Locale.ROOT).replaceAll("[^0-9A-F]", "");
        if (hex.length() != 12) {
            return mac == null ? "" : mac.trim().toUpperCase(Locale.ROOT);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 12; i += 2) {
            if (i > 0) {
                sb.append(':');
            }
            sb.append(hex, i, i + 2);
        }
        return sb.toString();
    }
}
