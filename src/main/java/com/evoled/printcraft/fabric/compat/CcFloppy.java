package com.evoled.printcraft.fabric.compat;

import com.evoled.printcraft.PrintCraft;
import com.evoled.printcraft.common.block.ScannerBlockEntity;
import dan200.computercraft.api.ComputerCraftAPI;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Writes 3D scans onto real CC:Tweaked floppy disks as {@code .gcode} files. Put the disk in a disk
 * drive next to a computer and run {@code print3d disk/<name>.gcode}. Only loaded when CC is installed.
 */
public final class CcFloppy implements ScannerBlockEntity.FloppyWriter {
    private static final ResourceLocation DISK = ResourceLocation.fromNamespaceAndPath("computercraft", "disk");
    private static final ResourceLocation DISK_ID = ResourceLocation.fromNamespaceAndPath("computercraft", "disk_id");

    private CcFloppy() {
    }

    public static void register() {
        ScannerBlockEntity.floppyWriter = new CcFloppy();
    }

    @Override
    public boolean accepts(ItemStack media) {
        return BuiltInRegistries.ITEM.getKey(media.getItem()).equals(DISK);
    }

    @Override
    @SuppressWarnings("unchecked")
    public ItemStack write(MinecraftServer server, ItemStack existing, String name, String gcode, int color) {
        DataComponentType<Object> idType = (DataComponentType<Object>) BuiltInRegistries.DATA_COMPONENT_TYPE.get(DISK_ID);
        Item diskItem = BuiltInRegistries.ITEM.get(DISK);
        if (idType == null || diskItem == null) {
            throw new IllegalStateException("CC:Tweaked disk item not found");
        }
        ItemStack disk = existing.isEmpty() ? new ItemStack(diskItem) : existing.copyWithCount(1);
        int id = -1;
        Object current = disk.get(idType);
        if (current != null) {
            id = idType.codecOrThrow().encodeStart(NbtOps.INSTANCE, current).result()
                    .filter(t -> t instanceof IntTag).map(t -> ((IntTag) t).getAsInt()).orElse(-1);
        }
        if (id < 0) {
            id = ComputerCraftAPI.createUniqueNumberedSaveDir(server, "disk");
            Object value = idType.codecOrThrow().parse(NbtOps.INSTANCE, IntTag.valueOf(id)).getOrThrow();
            disk.set(idType, value);
            disk.set(DataComponents.DYED_COLOR, new DyedItemColor(color & 0xFFFFFF, false));
            disk.set(DataComponents.CUSTOM_NAME, Component.literal("Scan: " + name));
        }
        String file = safeName(name) + ".gcode";
        Path dir = server.getWorldPath(LevelResource.ROOT).resolve("computercraft").resolve("disk").resolve(Integer.toString(id));
        try {
            Files.createDirectories(dir);
            Files.writeString(dir.resolve(file), gcode, StandardCharsets.UTF_8);
        } catch (Exception ex) {
            throw new IllegalStateException("Could not write " + file + " to disk " + id, ex);
        }
        PrintCraft.LOGGER.info("Wrote scan {} to floppy disk {} ({} KB)", file, id, gcode.length() / 1024);
        return disk;
    }

    @SuppressWarnings("unchecked")
    private static int diskId(ItemStack disk) {
        DataComponentType<Object> idType = (DataComponentType<Object>) BuiltInRegistries.DATA_COMPONENT_TYPE.get(DISK_ID);
        if (idType == null) {
            return -1;
        }
        Object current = disk.get(idType);
        if (current == null) {
            return -1;
        }
        return idType.codecOrThrow().encodeStart(NbtOps.INSTANCE, current).result()
                .filter(t -> t instanceof IntTag).map(t -> ((IntTag) t).getAsInt()).orElse(-1);
    }

    private static java.util.List<Path> gcodeFiles(MinecraftServer server, ItemStack disk) {
        int id = diskId(disk);
        if (id < 0) {
            return java.util.List.of();
        }
        Path dir = server.getWorldPath(LevelResource.ROOT).resolve("computercraft").resolve("disk").resolve(Integer.toString(id));
        if (!Files.isDirectory(dir)) {
            return java.util.List.of();
        }
        try (java.util.stream.Stream<Path> s = Files.list(dir)) {
            return s.filter(p -> {
                String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
                return Files.isRegularFile(p) && (n.endsWith(".gcode") || n.endsWith(".gco") || n.endsWith(".g"));
            }).sorted().limit(8).toList();
        } catch (Exception ex) {
            return java.util.List.of();
        }
    }

    @Override
    public java.util.List<String[]> readFiles(MinecraftServer server, ItemStack disk) {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        for (Path p : gcodeFiles(server, disk)) {
            try {
                if (Files.size(p) > 32L * 1024 * 1024) {
                    continue; // far too big for a disk anyway
                }
                String n = p.getFileName().toString();
                out.add(new String[]{n.substring(0, n.lastIndexOf('.')), Files.readString(p, StandardCharsets.UTF_8)});
            } catch (Exception ex) {
                PrintCraft.LOGGER.warn("Couldn't read {} from a floppy", p, ex);
            }
        }
        return out;
    }

    @Override
    public String signature(MinecraftServer server, ItemStack disk) {
        StringBuilder sb = new StringBuilder().append(diskId(disk));
        for (Path p : gcodeFiles(server, disk)) {
            try {
                sb.append('|').append(p.getFileName()).append(':').append(Files.size(p)).append(':')
                        .append(Files.getLastModifiedTime(p).toMillis());
            } catch (Exception ignored) {
            }
        }
        return sb.toString();
    }

    private static String safeName(String name) {
        String s = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]+", "_").replaceAll("^_+|_+$", "");
        return s.isEmpty() ? "scan" : s.length() > 32 ? s.substring(0, 32) : s;
    }
}
