package com.evoled.printcraft.common.block;

import com.evoled.printcraft.PrintCraft;
import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.component.DriveFiles;
import com.evoled.printcraft.common.component.PrintedModelData;
import com.evoled.printcraft.core.SampleGcode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The slicer computer: a USB port holding one Flash Drive, and its own internal storage of saved
 * models (kept on the block item when the computer is broken, like a labelled ComputerCraft computer).
 * With CC:Tweaked it can also write G-code onto a floppy in a Disk Drive placed next to it.
 */
public class WorkstationBlockEntity extends BlockEntity implements com.evoled.printcraft.common.DeviceInfo.Device {
    // ================================================================== network identity

    private final com.evoled.printcraft.common.DeviceInfo device = new com.evoled.printcraft.common.DeviceInfo();

    @Override
    public com.evoled.printcraft.common.DeviceInfo device() {
        return device;
    }

    @Override
    public String deviceKind() {
        return isLaptop() ? "Laptop" : "PC";
    }

    @Override
    public void deviceChanged() {
        sync();
    }

    /** Called when the computer is used: a newly placed one gets its MAC. */
    public void ensureDevice() {
        if (level != null && device.ensure(level.getServer(), deviceKind())) {
            deviceChanged();
        }
    }

    private static final ResourceLocation CC_DISK = ResourceLocation.fromNamespaceAndPath("computercraft", "disk");

    private ItemStack drive = ItemStack.EMPTY;
    /** This computer's storage folder number (printcraft/computers/<id>), -1 until it first saves. */
    private int storageId = -1;
    /** Its files (read from disk on the server, synced to the client). */
    private List<PrintedModelData> pcFiles = new ArrayList<>();
    /** Files stored the old way (in the block's NBT) waiting to be moved onto disk. */
    private boolean migratePc;
    /** The plugged-in Flash Drive's files (read from its folder on disk, synced to the client). */
    private List<PrintedModelData> usbCache = List.of();
    /** G-code on a floppy in the USB port, sliced (the PC only; the laptop has no floppy slot). */
    private List<PrintedModelData> floppyFiles = List.of();
    /** G-code on a floppy in a Disk Drive next to the computer (PC or laptop). */
    private List<PrintedModelData> diskDriveFiles = List.of();

    public WorkstationBlockEntity(BlockPos pos, BlockState state) {
        super(ModContent.WORKSTATION_BE, pos, state);
    }

    // ================================================================== USB

    /** An Export Module is installed: the Save window can write 3MF / STL / OBJ files. */
    private boolean exportModule;

    public boolean hasExportModule() {
        return exportModule;
    }

    /** Installs an Export Module. False if one is already in. */
    public boolean installExportModule() {
        if (exportModule) {
            return false;
        }
        exportModule = true;
        sync();
        return true;
    }

    /** Takes the Export Module out (when broken). True if there was one. */
    public boolean removeExportModule() {
        boolean had = exportModule;
        exportModule = false;
        return had;
    }

    public ItemStack drive() {
        return drive;
    }

    /** The laptop: no floppy slot of its own (it can still read a Disk Drive beside it). */
    public boolean isLaptop() {
        return getBlockState().is(ModContent.LAPTOP);
    }

    public boolean driveIsFloppy() {
        return com.evoled.printcraft.common.FloppyFiles.isFloppy(drive);
    }

    /** Files on the plugged-in drive or floppy, then on a floppy in a neighbouring Disk Drive. */
    public List<PrintedModelData> usbFiles() {
        List<PrintedModelData> out = new ArrayList<>(driveIsFloppy() ? floppyFiles : usbCache);
        out.addAll(diskDriveFiles);
        return out;
    }

    /** How many of {@link #usbFiles()} come from the port (the rest are on the Disk Drive's floppy). */
    public int portFileCount() {
        return driveIsFloppy() ? floppyFiles.size() : usbCache.size();
    }

    /** Label for a usbFiles() entry: "USB", "Floppy" or "Disk". */
    public String usbSource(int index) {
        if (index >= portFileCount()) {
            return "Disk";
        }
        return driveIsFloppy() ? "Floppy" : "USB";
    }

    public boolean insert(ItemStack stack) {
        if (!drive.isEmpty() || stack.isEmpty()) {
            return false;
        }
        if (com.evoled.printcraft.common.FloppyFiles.isFloppy(stack) && isLaptop()) {
            return false;
        }
        drive = stack.copyWithCount(1);
        refreshFloppies();
        sync();
        return true;
    }

    public ItemStack eject() {
        ItemStack out = drive;
        drive = ItemStack.EMPTY;
        floppyFiles = List.of();
        usbCache = List.of();
        sync();
        return out;
    }

    /** This computer's storage number (-1 = none yet). */
    public int storageId() {
        return storageId;
    }

    /** Gives the computer its storage folder, moving any files it kept the old way onto disk. */
    private void ensureStorage() {
        if (storageId >= 0 || level == null || level.getServer() == null) {
            return;
        }
        storageId = com.evoled.printcraft.common.storage.DeviceStorage.newId(level.getServer(),
                com.evoled.printcraft.common.storage.DeviceStorage.Kind.COMPUTER);
        if (migratePc) {
            for (PrintedModelData f : pcFiles) {
                com.evoled.printcraft.common.storage.DeviceStorage.save(level.getServer(),
                        com.evoled.printcraft.common.storage.DeviceStorage.Kind.COMPUTER, storageId, f, DriveFiles.PC_CAPACITY);
            }
            migratePc = false;
        }
        setChanged();
    }

    /**
     * Re-reads everything from disk: this computer's files, the Flash Drive's, and floppies (in the
     * port or a Disk Drive beside the computer). Server only.
     */
    public void refreshFloppies() {
        if (level == null || level.isClientSide || level.getServer() == null) {
            return;
        }
        if (migratePc) {
            ensureStorage();
        }
        List<PrintedModelData> pc = storageId < 0 ? List.of() : com.evoled.printcraft.common.storage.DeviceStorage.files(
                level.getServer(), com.evoled.printcraft.common.storage.DeviceStorage.Kind.COMPUTER, storageId);
        List<PrintedModelData> usb = drive.getItem() instanceof com.evoled.printcraft.common.item.FlashDriveItem
                ? com.evoled.printcraft.common.storage.DeviceStorage.driveFiles(level.getServer(), drive) : List.of();
        if (!pc.equals(pcFiles) || !usb.equals(usbCache)) {
            pcFiles = new ArrayList<>(pc);
            usbCache = usb;
            sync();
        }
        List<PrintedModelData> port = driveIsFloppy()
                ? com.evoled.printcraft.common.FloppyFiles.read(level.getServer(), drive) : List.of();
        Object[] found = adjacentFloppy();
        List<PrintedModelData> beside = found == null ? List.of()
                : com.evoled.printcraft.common.FloppyFiles.read(level.getServer(), ((Container) found[0]).getItem((Integer) found[1]));
        if (!port.equals(floppyFiles) || !beside.equals(diskDriveFiles)) {
            floppyFiles = port;
            diskDriveFiles = beside;
            sync();
        }
    }

    // ================================================================== internal storage

    public List<PrintedModelData> pcFiles() {
        return pcFiles;
    }

    /** Saves to the computer. Returns a status message. */
    public String saveToPc(PrintedModelData file) {
        ensureStorage();
        boolean dropped = com.evoled.printcraft.common.storage.DeviceStorage.save(level.getServer(),
                com.evoled.printcraft.common.storage.DeviceStorage.Kind.COMPUTER, storageId, file, DriveFiles.PC_CAPACITY);
        refreshFloppies();
        return dropped ? "Saved " + file.name() + " (storage full: oldest file removed)"
                : "Saved " + file.name() + " to this computer (computers/" + storageId + ")";
    }

    /** Saves to the plugged-in Flash Drive. Returns a status message. */
    public String saveToUsb(PrintedModelData file) {
        if (drive.isEmpty()) {
            return "No flash drive plugged in";
        }
        if (driveIsFloppy()) {
            // a floppy in the port: write it as G-code, like the Disk Drive save
            try {
                String gcode = com.evoled.printcraft.common.storage.ModelFile.toGcode(file);
                int color = file.paletteColor(0) == PrintedModelData.NO_COLOR ? 0x3D8BFF : file.paletteColor(0);
                drive = ScannerBlockEntity.floppyWriter.write(level.getServer(), drive.copy(), file.name(), gcode, color);
                refreshFloppies();
                sync();
                return "Wrote " + file.name() + ".gcode to the floppy";
            } catch (Exception ex) {
                PrintCraft.LOGGER.warn("Floppy save failed", ex);
                return "Couldn't write to the floppy";
            }
        }
        boolean dropped = com.evoled.printcraft.common.storage.DeviceStorage.addToDrive(level.getServer(), drive, file);
        refreshFloppies();
        sync();
        return dropped ? "Saved " + file.name() + " (drive full: oldest file removed)"
                : "Saved " + file.name() + " to flash drive #" + drive.get(ModContent.DRIVE_ID);
    }

    /**
     * Export Module: writes the model as 3MF / STL / OBJ into this computer's folder or the plugged-in
     * Flash Drive's folder (next to its saved files). Meshing runs off the server thread; {@code reply}
     * gets the result on the server thread.
     */
    public void exportTo(boolean usb, PrintedModelData file, com.evoled.printcraft.core.export.MeshExport.Format format,
                         int mm, java.util.function.Consumer<String> reply) {
        if (level == null || level.getServer() == null) {
            return;
        }
        if (!exportModule) {
            reply.accept("This computer needs an Export Module");
            return;
        }
        net.minecraft.server.MinecraftServer server = level.getServer();
        java.nio.file.Path dir;
        String where;
        if (usb) {
            if (drive.isEmpty()) {
                reply.accept("No flash drive plugged in");
                return;
            }
            if (driveIsFloppy()) {
                reply.accept("Floppies only hold G-code - use a Flash Drive or the PC");
                return;
            }
            int id = com.evoled.printcraft.common.storage.DeviceStorage.driveId(server, drive);
            dir = com.evoled.printcraft.common.storage.DeviceStorage.dir(server,
                    com.evoled.printcraft.common.storage.DeviceStorage.Kind.DRIVE, id);
            where = "flash drive #" + id;
            sync();
        } else {
            ensureStorage();
            dir = com.evoled.printcraft.common.storage.DeviceStorage.dir(server,
                    com.evoled.printcraft.common.storage.DeviceStorage.Kind.COMPUTER, storageId);
            where = "this computer (computers/" + storageId + ")";
            sync();
        }
        String name = com.evoled.printcraft.common.storage.DeviceStorage.safeName(file.name());
        int[] colours = new int[file.palette().length];
        for (int i = 0; i < colours.length; i++) {
            colours[i] = file.paletteColor(i) == PrintedModelData.NO_COLOR ? -1 : file.paletteColor(i);
        }
        com.evoled.printcraft.core.VoxelModel model = file.toVoxelModel();
        java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            try {
                return com.evoled.printcraft.core.export.MeshExport.export(model, colours, name, format, mm, dir);
            } catch (java.io.IOException ex) {
                throw new java.io.UncheckedIOException(ex);
            }
        }, net.minecraft.Util.backgroundExecutor()).whenComplete((path, error) -> server.execute(() -> {
            if (error != null) {
                PrintCraft.LOGGER.warn("Export failed", error);
                reply.accept("Export failed: " + (error.getCause() != null ? error.getCause().getMessage() : error.getMessage()));
                return;
            }
            reply.accept("Exported " + path.getFileName() + " to " + where);
        }));
    }

    public void deletePc(int index) {
        if (storageId >= 0 && index >= 0 && index < pcFiles.size()) {
            com.evoled.printcraft.common.storage.DeviceStorage.delete(level.getServer(),
                    com.evoled.printcraft.common.storage.DeviceStorage.Kind.COMPUTER, storageId, index);
            refreshFloppies();
        }
    }

    public void deleteUsb(int index) {
        if (driveIsFloppy() || index >= portFileCount()) {
            return; // floppy files are deleted from a ComputerCraft computer (rm disk/<name>.gcode)
        }
        if (index >= 0 && index < usbCache.size()) {
            com.evoled.printcraft.common.storage.DeviceStorage.deleteFromDrive(level.getServer(), drive, index);
            refreshFloppies();
            sync();
        }
    }

    public void copyUsbToPc(int index) {
        List<PrintedModelData> files = usbFiles();
        if (index >= 0 && index < files.size()) {
            saveToPc(files.get(index));
        }
    }

    public void copyPcToUsb(int index) {
        if (index >= 0 && index < pcFiles.size()) {
            saveToUsb(pcFiles.get(index));
        }
    }

    // ================================================================== ComputerCraft floppy

    /** A Disk Drive (or any container) next to the computer holding a CC floppy: [container, slot], or null. */
    @Nullable
    private Object[] adjacentFloppy() {
        if (level == null) {
            return null;
        }
        for (Direction d : Direction.values()) {
            if (level.getBlockEntity(worldPosition.relative(d)) instanceof Container c) {
                for (int i = 0; i < c.getContainerSize(); i++) {
                    if (BuiltInRegistries.ITEM.getKey(c.getItem(i).getItem()).equals(CC_DISK)) {
                        return new Object[]{c, i};
                    }
                }
            }
        }
        return null;
    }

    /** Writes the model as a G-code file onto the floppy in a neighbouring Disk Drive. */
    public String saveToFloppy(PrintedModelData file) {
        if (ScannerBlockEntity.floppyWriter == null || level == null || level.getServer() == null) {
            return "ComputerCraft isn't installed";
        }
        Object[] found = adjacentFloppy();
        if (found == null) {
            return "Put a floppy disk in a Disk Drive next to this computer";
        }
        Container c = (Container) found[0];
        int slot = (Integer) found[1];
        try {
            String gcode = com.evoled.printcraft.common.storage.ModelFile.toGcode(file);
            int color = file.paletteColor(0) == PrintedModelData.NO_COLOR ? 0x3D8BFF : file.paletteColor(0);
            ItemStack disk = ScannerBlockEntity.floppyWriter.write(level.getServer(), c.getItem(slot).copy(), file.name(), gcode, color);
            c.setItem(slot, disk);
            c.setChanged();
            return "Wrote " + file.name() + ".gcode to the floppy";
        } catch (Exception ex) {
            PrintCraft.LOGGER.warn("Floppy save failed", ex);
            return "Couldn't write to the floppy";
        }
    }

    // ================================================================== sync / save

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    private void writeFiles(CompoundTag tag) {
        ListTag list = new ListTag();
        for (PrintedModelData f : pcFiles) {
            PrintedModelData.CODEC.encodeStart(NbtOps.INSTANCE, f).result().ifPresent(list::add);
        }
        tag.put("Files", list);
    }

    private static ListTag fileList(List<PrintedModelData> files) {
        ListTag list = new ListTag();
        for (PrintedModelData f : files) {
            PrintedModelData.CODEC.encodeStart(NbtOps.INSTANCE, f).result().ifPresent(list::add);
        }
        return list;
    }

    private static List<PrintedModelData> readList(CompoundTag tag, String key) {
        List<PrintedModelData> out = new ArrayList<>();
        ListTag list = tag.getList(key, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            PrintedModelData.CODEC.parse(NbtOps.INSTANCE, list.get(i)).result().ifPresent(out::add);
        }
        return out;
    }

    private void readFiles(CompoundTag tag) {
        pcFiles = new ArrayList<>();
        ListTag list = tag.getList("Files", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            PrintedModelData.CODEC.parse(NbtOps.INSTANCE, list.get(i)).result().ifPresent(pcFiles::add);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!drive.isEmpty()) {
            tag.put("Drive", drive.save(registries));
        }
        if (storageId >= 0) {
            tag.putInt("StorageId", storageId);
        } else if (migratePc) {
            writeFiles(tag); // not moved to disk yet: keep them
        }
        device.save(tag);
        if (exportModule) {
            tag.putBoolean("ExportModule", true);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        drive = tag.contains("Drive") ? ItemStack.parseOptional(registries, tag.getCompound("Drive")) : ItemStack.EMPTY;
        device.load(tag);
        exportModule = tag.getBoolean("ExportModule");
        if (tag.contains("StorageId")) {
            storageId = tag.getInt("StorageId");
        }
        if (tag.contains("Files")) {
            readFiles(tag);
            // the server loading a computer saved the old way: move its files onto disk when it's next used
            migratePc = storageId < 0 && !pcFiles.isEmpty() && !tag.contains("Synced");
        }
        if (tag.contains("UsbFiles")) {
            usbCache = readList(tag, "UsbFiles");
        }
        if (tag.contains("FloppyFiles")) { // client: the server's sliced floppy files
            floppyFiles = readList(tag, "FloppyFiles");
            diskDriveFiles = readList(tag, "DiskFiles");
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        // never send an empty tag: the client ignores empty updates, so an ejected drive would stay on screen
        tag.putBoolean("Synced", true);
        tag.putBoolean("ExportModule", exportModule);
        if (!drive.isEmpty()) {
            tag.put("Drive", drive.save(registries));
        }
        writeFiles(tag);
        tag.put("UsbFiles", fileList(usbCache));
        tag.putInt("StorageId", storageId);
        tag.put("FloppyFiles", fileList(floppyFiles));
        device.save(tag);
        tag.put("DiskFiles", fileList(diskDriveFiles));
        return tag;
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    // the computer keeps its files when broken and placed again
    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        Integer id = input.get(ModContent.COMPUTER_ID);
        if (id != null) {
            storageId = id;
        }
        List<PrintedModelData> files = input.get(ModContent.DRIVE_FILES);
        if (files != null && storageId < 0) {
            // an old computer item that carried its files: move them onto disk when it's first used
            pcFiles = new ArrayList<>(files);
            migratePc = true;
        }
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder builder) {
        super.collectImplicitComponents(builder);
        if (storageId >= 0) {
            builder.set(ModContent.COMPUTER_ID, storageId);
        } else if (!pcFiles.isEmpty()) {
            builder.set(ModContent.DRIVE_FILES, List.copyOf(pcFiles));
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void removeComponentsFromTag(CompoundTag tag) {
        tag.remove("Files");
        tag.remove("StorageId");
    }
}
