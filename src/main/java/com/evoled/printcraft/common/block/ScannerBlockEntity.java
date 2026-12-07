package com.evoled.printcraft.common.block;

import com.evoled.printcraft.PrintCraft;
import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.component.PrintedModelData;
import com.evoled.printcraft.common.item.FlashDriveItem;
import com.evoled.printcraft.common.menu.MachineMenus;
import com.evoled.printcraft.core.SampleGcode;
import com.evoled.printcraft.core.VoxelModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * 3D scanner. The client captures the target (the item in the scan slot, or a mob standing on the
 * platform) into a voxel model and uploads it; the scanner then runs a powered scan pass and writes
 * the result to media:
 * <ul>
 *   <li>a Flash Drive (inserted, or a new one) holding the scan, for the Slicer Workstation;</li>
 *   <li>with CC:Tweaked installed and no flash drive inserted: a floppy disk containing a real
 *       {@code .gcode} file, ready for {@code print3d disk/<name>.gcode}.</li>
 * </ul>
 */
public class ScannerBlockEntity extends MachineBlockEntity implements com.evoled.printcraft.common.DeviceInfo.Device {
    // ================================================================== network identity

    private final com.evoled.printcraft.common.DeviceInfo device = new com.evoled.printcraft.common.DeviceInfo();

    @Override
    public com.evoled.printcraft.common.DeviceInfo device() {
        return device;
    }

    @Override
    public String deviceKind() {
        return isAreaScanner() ? "AreaScanner" : "Scanner";
    }

    @Override
    public void deviceChanged() {
        sync();
    }

    public static final int SLOT_TARGET = 0, SLOT_MEDIA = 1, SLOT_OUT = 2;
    public static final int SCAN_TICKS = 80;
    public static final int ENERGY_PER_TICK = 30;
    public static final int RES = 32;
    private static final int[] TOP = {SLOT_TARGET, SLOT_MEDIA};
    private static final int[] BOTTOM = {SLOT_OUT};

    /**
     * Writes a floppy disk with a G-code file when CC:Tweaked is installed; set by the loader layer.
     * Args: server, blank floppy to reuse (or EMPTY for a new one), file name, G-code text, colour. Returns the disk.
     */
    public static FloppyWriter floppyWriter = null;

    @FunctionalInterface
    public interface FloppyWriter {
        ItemStack write(MinecraftServer server, ItemStack existing, String name, String gcode, int color);

        default boolean accepts(ItemStack media) {
            return false;
        }

        /** The G-code files on a floppy: {name, text} pairs (empty for a blank or unknown disk). */
        default java.util.List<String[]> readFiles(MinecraftServer server, ItemStack disk) {
            return java.util.List.of();
        }

        /** Something that changes whenever the disk's files change (id + names, sizes, times), or "". */
        default String signature(MinecraftServer server, ItemStack disk) {
            return "";
        }
    }

    @Nullable
    private PrintedModelData pending;
    private int scanTicks;
    private long scanStart;
    private String message = "";

    protected final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            BlockPos p = worldPosition;
            return switch (index) {
                case 0 -> (int) (energy.fraction() * 1000);
                case 1 -> scanTicks;
                case 2 -> p.getX() & 0xFFFF;
                case 3 -> (p.getX() >>> 16) & 0xFFFF;
                case 4 -> p.getY();
                case 5 -> p.getZ() & 0xFFFF;
                case 6 -> (p.getZ() >>> 16) & 0xFFFF;
                case 7 -> isAreaScanner() ? 1 : 0;
                case 8 -> entityUpgrade ? 1 : 0;
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {
        }

        @Override
        public int getCount() {
            return DATA_COUNT;
        }
    };

    public static final int DATA_COUNT = 9;
    /** Entity Scan Upgrade fitted (lets the small scanner scan mobs and players). */
    protected boolean entityUpgrade;

    public ScannerBlockEntity(BlockPos pos, BlockState state) {
        this(ModContent.SCANNER_BE, pos, state);
    }

    protected ScannerBlockEntity(net.minecraft.world.level.block.entity.BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state, 3, 40_000);
    }

    /** The large Area Scanner (scans the space between its linked markers) rather than the desktop scanner. */
    public boolean isAreaScanner() {
        return false;
    }

    public boolean hasEntityUpgrade() {
        return entityUpgrade;
    }

    public boolean installEntityUpgrade() {
        if (entityUpgrade) {
            return false;
        }
        entityUpgrade = true;
        setChanged();
        if (level != null) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
        return true;
    }

    /** Checks a scan's kind against what this scanner can do. Null if fine, else the reason. */
    public String rejectReason(String kind) {
        if ("hd".equals(kind)) {
            if (!isAreaScanner()) {
                return "Life-size entity scans need the Area Scanner";
            }
            return entityUpgrade ? null : "Fit an Entity Scan Upgrade to scan mobs and players";
        }
        if ("area".equals(kind) && !isAreaScanner()) {
            return "Area scans need the Area Scanner";
        }
        if ("mob".equals(kind) && !entityUpgrade && !isAreaScanner()) {
            return "Fit an Entity Scan Upgrade to scan mobs and players";
        }
        if (!"area".equals(kind) && isAreaScanner()) {
            return "The Area Scanner scans between its linked markers";
        }
        return null;
    }



    /** Shows a line on the scanner screen's status row (synced to clients). */
    protected void setMessage(String msg) {
        message = msg;
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    public String message() {
        return message;
    }

    public int scanTicks() {
        return scanTicks;
    }

    public long scanStart() {
        return scanStart;
    }

    /** Called (server thread) when a client finished capturing and uploaded the voxel model. */
    public void receiveScan(String name, VoxelModel model, int[] palette, String sourceItem, int minResolution) {
        receiveScan(name, model, palette, sourceItem, minResolution, 1);
    }

    public void receiveScan(String name, VoxelModel model, int[] palette, String sourceItem, int minResolution, int scale) {
        if (scanTicks > 0) {
            message = "Already scanning";
            return;
        }
        if (model.filledCount() == 0) {
            message = "Nothing to scan";
            return;
        }
        if (energy.amount() < (long) ENERGY_PER_TICK * SCAN_TICKS) {
            message = "Not enough power for a scan";
            return;
        }
        String clean = name == null || name.isBlank() ? "scan" : name.length() > 40 ? name.substring(0, 40) : name;
        pending = PrintedModelData.of(model, palette, clean).withSource(sourceItem == null ? "" : sourceItem)
                .withMinResolution(minResolution).withScale(scale);
        scanTicks = SCAN_TICKS;
        scanStart = level == null ? 0 : level.getGameTime();
        message = "Scanning " + clean + "...";
        if (level != null) {
            level.playSound(null, worldPosition, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.6f, 1.8f);
        }
        sync();
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, ScannerBlockEntity be) {
        if (be.device.ensure(level.getServer(), be.deviceKind())) {
            be.deviceChanged();
        }
        boolean working = false;
        if (be.scanTicks == 1 && !be.items.get(SLOT_OUT).isEmpty()) {
            be.finish(); // just reports "output full"; no power used while waiting
        } else if (be.scanTicks > 0 && be.energy.consume(ENERGY_PER_TICK)) {
            working = true;
            be.scanTicks--;
            if (be.scanTicks % 20 == 0) {
                level.playSound(null, pos, SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.BLOCKS, 0.3f, 1.9f);
            }
            if (be.scanTicks == 0) {
                be.finish();
            }
        }
        MachineBlock.setLit(level, pos, state, working);
    }

    private void finish() {
        if (pending == null || level == null || level.getServer() == null) {
            return;
        }
        if (!items.get(SLOT_OUT).isEmpty()) {
            if (!message.startsWith("Output is full")) {
                message = "Output is full - take the last scan out";
                sync();
            }
            scanTicks = 1; // wait here until the output slot is free
            return;
        }
        ItemStack media = items.get(SLOT_MEDIA);
        ItemStack result;
        boolean usedFloppy = false;
        try {
            if (media.getItem() instanceof FlashDriveItem || floppyWriter == null) {
                result = media.getItem() instanceof FlashDriveItem ? media.copyWithCount(1) : new ItemStack(ModContent.FLASH_DRIVE);
                if (com.evoled.printcraft.common.storage.DeviceStorage.addToDrive(level.getServer(), result, pending)) {
                    message = "Drive full - replaced its oldest file";
                }
            } else {
                String gcode = com.evoled.printcraft.common.storage.ModelFile.toGcode(pending);
                int color = pending.paletteColor(0) == PrintedModelData.NO_COLOR ? 0x3D8BFF : pending.paletteColor(0);
                ItemStack existing = floppyWriter.accepts(media) ? media.copyWithCount(1) : ItemStack.EMPTY;
                result = floppyWriter.write(level.getServer(), existing, pending.name(), gcode, color);
                usedFloppy = true;
            }
        } catch (Exception ex) {
            PrintCraft.LOGGER.warn("Scan output failed", ex);
            result = new ItemStack(ModContent.FLASH_DRIVE);
            com.evoled.printcraft.common.storage.DeviceStorage.addToDrive(level.getServer(), result, pending);
        }
        if (!media.isEmpty() && (media.getItem() instanceof FlashDriveItem || usedFloppy)) {
            media.shrink(1);
        }
        items.set(SLOT_OUT, result);
        if (!message.startsWith("Drive full")) {
            message = "Saved " + pending.name();
        }
        pending = null;
        level.playSound(null, worldPosition, SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.BLOCKS, 0.8f, 1.5f);
        setChanged();
        sync();
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("EntityUpgrade", entityUpgrade);
        tag.putInt("ScanTicks", scanTicks);
        tag.putLong("ScanStart", scanStart);
        tag.putString("Message", message);
        device.save(tag);
        return tag;
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("EntityUpgrade", entityUpgrade);
        tag.putInt("ScanTicks", scanTicks);
        tag.putLong("ScanStart", scanStart);
        tag.putString("Message", message);
        device.save(tag);
        if (pending != null) {
            PrintedModelData.CODEC.encodeStart(NbtOps.INSTANCE, pending).result().ifPresent(t -> tag.put("Pending", t));
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        if (tag.contains("EntityUpgrade")) {
            entityUpgrade = tag.getBoolean("EntityUpgrade");
        }
        if (tag.contains("Items")) {
            super.loadAdditional(tag, registries);
        }
        scanTicks = tag.getInt("ScanTicks");
        scanStart = tag.getLong("ScanStart");
        message = tag.getString("Message");
        device.load(tag);
        pending = tag.contains("Pending")
                ? PrintedModelData.CODEC.parse(NbtOps.INSTANCE, tag.get("Pending")).result().orElse(null) : null;
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return switch (slot) {
            case SLOT_TARGET -> true;
            case SLOT_MEDIA -> stack.getItem() instanceof FlashDriveItem || floppyWriter != null && floppyWriter.accepts(stack);
            default -> false;
        };
    }

    @Override
    public int getMaxStackSize() {
        return 1;
    }

    @Override
    public int[] getSlotsForFace(Direction side) {
        return side == Direction.DOWN ? BOTTOM : TOP;
    }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction dir) {
        return canPlaceItem(slot, stack) && items.get(slot).isEmpty();
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction dir) {
        return slot == SLOT_OUT;
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
        return new MachineMenus.ScannerMenu(containerId, inventory, this, data);
    }
}
