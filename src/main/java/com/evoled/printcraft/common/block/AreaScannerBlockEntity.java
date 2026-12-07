package com.evoled.printcraft.common.block;

import com.evoled.printcraft.common.ModContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Area Scanner: a scanning tower linked to two Scan Markers. It scans everything between them
 * (blocks, mobs and players) and keeps rescanning live while its screen is open.
 * <p>
 * Linking (any of these):
 * <ul>
 *   <li>place a marker within range of a scanner that still needs one: it links itself;</li>
 *   <li>press Auto-link on the scanner screen (or right-click the scanner holding a marker): the two
 *       nearest markers are linked;</li>
 *   <li>right-click a marker with an empty hand, then right-click the scanner.</li>
 * </ul>
 * Two links make the box; a third replaces the oldest.
 */
public class AreaScannerBlockEntity extends ScannerBlockEntity {
    /** Markers can be this far from the Area Scanner. */
    public static final int LINK_RANGE = 48;
    /** The marker each player picked last, waiting to be linked to a scanner (server side). */
    public static final Map<UUID, BlockPos> PENDING_LINKS = new HashMap<>();

    private final List<BlockPos> markers = new ArrayList<>(2);

    public AreaScannerBlockEntity(BlockPos pos, BlockState state) {
        super(ModContent.AREA_SCANNER_BE, pos, state);
    }

    @Override
    public net.minecraft.world.inventory.AbstractContainerMenu createMenu(int containerId,
                                                                         net.minecraft.world.entity.player.Inventory inventory,
                                                                         net.minecraft.world.entity.player.Player player) {
        return new com.evoled.printcraft.common.menu.MachineMenus.AreaScannerMenu(containerId, inventory, this, data);
    }

    @Override
    public boolean isAreaScanner() {
        return true;
    }

    public List<BlockPos> markers() {
        return markers;
    }

    /** The two linked markers, or null if fewer are linked (or one was broken). */
    public BlockPos[] area() {
        if (markers.size() < 2 || level == null) {
            return null;
        }
        for (BlockPos m : markers) {
            if (!(level.getBlockEntity(m) instanceof ScanMarkerBlock.Entity)) {
                return null;
            }
        }
        return new BlockPos[]{markers.get(0), markers.get(1)};
    }

    /** Links a marker. Returns a message for the player. */
    public String link(BlockPos marker) {
        if (marker.distSqr(worldPosition) > (double) LINK_RANGE * LINK_RANGE) {
            return "That marker is too far away (max " + LINK_RANGE + " blocks)";
        }
        if (markers.contains(marker)) {
            return "Already linked";
        }
        if (markers.size() >= 2) {
            markers.remove(0);
        }
        markers.add(marker.immutable());
        setMessage(markers.size() < 2 ? "Marker 1 of 2 linked" : "Both markers linked");
        sync();
        return markers.size() < 2 ? "Linked marker 1 of 2 - now link the opposite corner"
                : "Linked both markers - the area is ready to scan";
    }

    /** Block entities in loaded chunks within {@code range} blocks of {@code centre}. */
    public static List<net.minecraft.world.level.block.entity.BlockEntity> blockEntitiesNear(
            net.minecraft.world.level.Level level, BlockPos centre, int range) {
        List<net.minecraft.world.level.block.entity.BlockEntity> out = new ArrayList<>();
        for (int cx = (centre.getX() - range) >> 4; cx <= (centre.getX() + range) >> 4; cx++) {
            for (int cz = (centre.getZ() - range) >> 4; cz <= (centre.getZ() + range) >> 4; cz++) {
                if (!level.hasChunk(cx, cz)) {
                    continue;
                }
                for (net.minecraft.world.level.block.entity.BlockEntity be : level.getChunk(cx, cz).getBlockEntities().values()) {
                    if (be.getBlockPos().distSqr(centre) <= (double) range * range) {
                        out.add(be);
                    }
                }
            }
        }
        return out;
    }

    /** Links the two markers nearest this scanner. Returns a message for the player. */
    public String autoLink() {
        if (level == null) {
            return "";
        }
        List<BlockPos> found = new ArrayList<>();
        for (net.minecraft.world.level.block.entity.BlockEntity be : blockEntitiesNear(level, worldPosition, LINK_RANGE)) {
            if (be instanceof ScanMarkerBlock.Entity) {
                found.add(be.getBlockPos().immutable());
            }
        }
        found.sort(java.util.Comparator.comparingDouble(p -> p.distSqr(worldPosition)));
        String msg;
        if (found.size() < 2) {
            msg = found.isEmpty() ? "No Scan Markers within " + LINK_RANGE + " blocks"
                    : "Only one Scan Marker within " + LINK_RANGE + " blocks - place another at the opposite corner";
            markers.clear();
            markers.addAll(found);
        } else {
            markers.clear();
            markers.add(found.get(0));
            markers.add(found.get(1));
            msg = "Linked the 2 nearest markers";
        }
        setMessage(msg);
        sync();
        return msg;
    }

    public void clearLinks() {
        markers.clear();
        setMessage("Links cleared");
        sync();
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    private void writeMarkers(CompoundTag tag) {
        ListTag list = new ListTag();
        for (BlockPos m : markers) {
            list.add(LongTag.valueOf(m.asLong()));
        }
        tag.put("Markers", list);
    }

    private void readMarkers(CompoundTag tag) {
        if (!tag.contains("Markers")) {
            return;
        }
        markers.clear();
        ListTag list = tag.getList("Markers", Tag.TAG_LONG);
        for (int i = 0; i < list.size() && i < 2; i++) {
            markers.add(BlockPos.of(((LongTag) list.get(i)).getAsLong()));
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        writeMarkers(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        readMarkers(tag);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        writeMarkers(tag);
        return tag;
    }
}
