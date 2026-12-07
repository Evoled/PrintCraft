package com.evoled.printcraft.common.component;

import com.evoled.printcraft.common.ModContent;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Files on a storage device (a Flash Drive item, or a computer's internal storage): a short list of
 * models, each with its name and colours. Older drives that held a single scan are read as one file.
 */
public final class DriveFiles {
    /** Files a Flash Drive can hold. */
    public static final int USB_CAPACITY = 8;
    /** Files a Slicer Workstation or Laptop can hold internally. */
    public static final int PC_CAPACITY = 24;

    private DriveFiles() {
    }

    public static List<PrintedModelData> read(ItemStack stack) {
        List<PrintedModelData> out = new ArrayList<>();
        if (stack.isEmpty()) {
            return out;
        }
        PrintedModelData legacy = stack.get(ModContent.PRINTED_MODEL);
        if (legacy != null) {
            out.add(legacy);
        }
        List<PrintedModelData> files = stack.get(ModContent.DRIVE_FILES);
        if (files != null) {
            out.addAll(files);
        }
        return out;
    }

    public static void write(ItemStack stack, List<PrintedModelData> files) {
        stack.remove(ModContent.PRINTED_MODEL);
        if (files.isEmpty()) {
            stack.remove(ModContent.DRIVE_FILES);
        } else {
            stack.set(ModContent.DRIVE_FILES, List.copyOf(files));
        }
    }

    /**
     * Adds a file to a list, replacing one with the same name. If the list is full the oldest file is
     * dropped. Returns true if something had to be dropped.
     */
    public static boolean add(List<PrintedModelData> files, PrintedModelData file, int capacity) {
        for (int i = 0; i < files.size(); i++) {
            if (files.get(i).name().equals(file.name())) {
                files.set(i, file);
                return false;
            }
        }
        boolean dropped = false;
        while (files.size() >= capacity) {
            files.remove(0);
            dropped = true;
        }
        files.add(file);
        return dropped;
    }

    /** Adds a file to a drive item. Returns true if the oldest file had to be dropped. */
    public static boolean add(ItemStack drive, PrintedModelData file) {
        List<PrintedModelData> files = read(drive);
        boolean dropped = add(files, file, USB_CAPACITY);
        write(drive, files);
        return dropped;
    }
}
