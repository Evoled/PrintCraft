package com.evoled.printcraft.common.net;

import com.evoled.printcraft.PrintCraft;
import com.evoled.printcraft.common.block.PrinterBlockEntity;
import com.evoled.printcraft.common.block.ScannerBlockEntity;
import com.evoled.printcraft.common.block.WorkstationBlock;
import com.evoled.printcraft.common.menu.MachineMenus;
import com.evoled.printcraft.common.menu.PrinterMenu;
import com.evoled.printcraft.common.menu.WorkstationMenu;
import net.minecraft.core.BlockPos;
import com.evoled.printcraft.core.VoxelModel;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.io.ByteArrayOutputStream;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Server side: collects upload chunks per player and hands the finished model to the printer. */
public final class UploadAssembler {
    private static final Map<UUID, Pending> PENDING = new ConcurrentHashMap<>();

    private UploadAssembler() {
    }

    private static final class Pending {
        final int uploadId;
        final byte[][] parts;
        int received;

        Pending(int uploadId, int total) {
            this.uploadId = uploadId;
            this.parts = new byte[total][];
        }
    }

    /** Must be called on the server thread. */
    public static void handle(UploadModelPayload msg, ServerPlayer player) {
        if (msg.totalParts() < 1 || msg.totalParts() > UploadModelPayload.MAX_PARTS || msg.part() < 0
                || msg.part() >= msg.totalParts()) {
            return;
        }
        if (player.containerMenu == null || player.containerMenu.containerId != msg.containerId()
                || !player.containerMenu.stillValid(player)) {
            PENDING.remove(player.getUUID());
            return;
        }
        PrinterBlockEntity printer = null;
        ScannerBlockEntity scanner = null;
        com.evoled.printcraft.common.block.WorkstationBlockEntity saveTo = null;
        if (player.containerMenu instanceof MachineMenus.ScannerMenu sm
                && player.level().getBlockEntity(sm.scannerPos()) instanceof ScannerBlockEntity s) {
            scanner = s;
        } else if (player.containerMenu instanceof PrinterMenu menu) {
            printer = menu.blockEntity();
        } else if (player.containerMenu instanceof WorkstationMenu ws && msg.target() >= UploadModelPayload.SAVE_TO_PC
                && msg.target() <= UploadModelPayload.EXPORT_TO_USB) {
            if (player.level().getBlockEntity(ws.workstationPos()) instanceof com.evoled.printcraft.common.block.WorkstationBlockEntity w) {
                saveTo = w;
            }
        } else if (player.containerMenu instanceof WorkstationMenu ws) {
            BlockPos target = BlockPos.of(msg.target());
            int range = WorkstationBlock.RANGE;
            if (ws.workstationPos().distSqr(target) <= (double) range * range
                    && player.level().getBlockEntity(target) instanceof PrinterBlockEntity p) {
                printer = p;
            }
        }
        if (printer == null && scanner == null && saveTo == null) {
            return;
        }
        Pending p = PENDING.get(player.getUUID());
        if (p == null || p.uploadId != msg.uploadId() || p.parts.length != msg.totalParts()) {
            p = new Pending(msg.uploadId(), msg.totalParts());
            PENDING.put(player.getUUID(), p);
        }
        if (p.parts[msg.part()] == null) {
            p.parts[msg.part()] = msg.data();
            p.received++;
        }
        if (p.received < p.parts.length) {
            return;
        }
        PENDING.remove(player.getUUID());
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        for (byte[] part : p.parts) {
            all.writeBytes(part);
        }
        try {
            VoxelModel model = VoxelModel.decode(all.toByteArray());
            int scale = 1;
            try {
                scale = msg.extraValue("scale").isEmpty() ? 1 : Integer.parseInt(msg.extraValue("scale"));
            } catch (NumberFormatException ignored) {
            }
            if (saveTo != null) {
                String name = msg.name().isBlank() ? "untitled" : msg.name();
                int[] pal = java.util.Arrays.copyOf(msg.palette(), com.evoled.printcraft.core.GcodeParser.MAX_TOOLS);
                int saveMinRes = 0;
                try {
                    saveMinRes = msg.extraValue("minres").isEmpty() ? 0 : Integer.parseInt(msg.extraValue("minres"));
                } catch (NumberFormatException ignored) {
                }
                com.evoled.printcraft.common.component.PrintedModelData file =
                        com.evoled.printcraft.common.component.PrintedModelData.of(model, pal, name)
                                .withSource(msg.extraValue("src")).withMinResolution(saveMinRes).withScale(scale);
                if (msg.target() == UploadModelPayload.EXPORT_TO_PC || msg.target() == UploadModelPayload.EXPORT_TO_USB) {
                    com.evoled.printcraft.core.export.MeshExport.Format fmt = com.evoled.printcraft.core.export.MeshExport.Format.THREE_MF;
                    for (com.evoled.printcraft.core.export.MeshExport.Format f : com.evoled.printcraft.core.export.MeshExport.Format.values()) {
                        if (f.ext.equals(msg.extraValue("fmt"))) {
                            fmt = f;
                        }
                    }
                    int mm = 100;
                    try {
                        mm = Math.max(5, Math.min(1000, Integer.parseInt(msg.extraValue("mm"))));
                    } catch (NumberFormatException ignored) {
                    }
                    saveTo.exportTo(msg.target() == UploadModelPayload.EXPORT_TO_USB, file, fmt, mm,
                            text -> player.displayClientMessage(Component.literal(text), true));
                    return;
                }
                String result = msg.target() == UploadModelPayload.SAVE_TO_PC ? saveTo.saveToPc(file)
                        : msg.target() == UploadModelPayload.SAVE_TO_USB ? saveTo.saveToUsb(file)
                        : saveTo.saveToFloppy(file);
                player.displayClientMessage(Component.literal(result), true);
                return;
            }
            if (scanner != null) {
                int[] pal = java.util.Arrays.copyOf(msg.palette(), com.evoled.printcraft.core.GcodeParser.MAX_TOOLS);
                int minRes = 0;
                try {
                    minRes = msg.extraValue("minres").isEmpty() ? 0 : Integer.parseInt(msg.extraValue("minres"));
                } catch (NumberFormatException ignored) {
                }
                String why = scanner.rejectReason(msg.extraValue("kind"));
                if (why != null) {
                    player.displayClientMessage(Component.literal(why), true);
                    return;
                }
                scanner.receiveScan(msg.name(), model, pal, msg.extraValue("src"), minRes, scale);
                return;
            }
            if (printer.loadJob(msg.name(), model)) {
                if (msg.palette().length == com.evoled.printcraft.core.GcodeParser.MAX_TOOLS) {
                    printer.setMixTargets(msg.palette()); // mixed colours from the slicer's filament mapping
                }
                printer.setJobSource(msg.extraValue("src")); // scanned items print as replicas
                printer.setJobScale(scale); // life-size statues
                String tooBig = printer.sizeProblem();
                if (tooBig != null) {
                    player.displayClientMessage(Component.literal(tooBig).withStyle(net.minecraft.ChatFormatting.GOLD), false);
                }
                player.displayClientMessage(Component.translatable("printcraft.message.loaded", msg.name()), true);
            } else {
                player.displayClientMessage(Component.literal(printer.lastMessage()), true);
            }
        } catch (IllegalArgumentException ex) {
            PrintCraft.LOGGER.warn("Rejected model upload from {}: {}", player.getName().getString(), ex.getMessage());
            player.displayClientMessage(Component.translatable("printcraft.message.bad_upload"), true);
        }
    }

    public static void forget(UUID player) {
        PENDING.remove(player);
    }
}
