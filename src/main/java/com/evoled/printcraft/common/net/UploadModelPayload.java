package com.evoled.printcraft.common.net;

import com.evoled.printcraft.PrintCraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client -> server: one chunk of a voxelised model. Serverbound custom payloads are capped at
 * 32 KiB, so the encoded model is split into chunks and reassembled by {@link UploadAssembler}.
 * {@code target} is a printer position (BlockPos.asLong) when sent from a slicer workstation, or 0 when
 * sent from a printer's own screen.
 * Vanilla payload type, so the same class works on Fabric and NeoForge.
 */
public record UploadModelPayload(int containerId, long target, int uploadId, int part, int totalParts, String name,
                                 int[] palette, String extra, byte[] data)
        implements CustomPacketPayload {
    /** Special targets from a workstation: save the model instead of sending it to a printer. */
    public static final long SAVE_TO_PC = Long.MIN_VALUE, SAVE_TO_USB = Long.MIN_VALUE + 1, SAVE_TO_FLOPPY = Long.MIN_VALUE + 2;
    /** Export Module: write a 3MF / STL / OBJ (extra "fmt=3mf;mm=100") into the computer's or the drive's folder. */
    public static final long EXPORT_TO_PC = Long.MIN_VALUE + 3, EXPORT_TO_USB = Long.MIN_VALUE + 4;

    /**
     * Reads a "key=value;key=value" field from {@code extra} (scan source item, required detail...).
     */
    public String extraValue(String key) {
        for (String part : extra.split(";")) {
            int eq = part.indexOf('=');
            if (eq > 0 && part.substring(0, eq).equals(key)) {
                return part.substring(eq + 1);
            }
        }
        return "";
    }

    public static final int CHUNK_SIZE = 24 * 1024;
    public static final int MAX_PARTS = 16;

    public static final Type<UploadModelPayload> TYPE = new Type<>(PrintCraft.id("upload_model"));
    public static final StreamCodec<FriendlyByteBuf, UploadModelPayload> CODEC =
            CustomPacketPayload.codec(UploadModelPayload::write, UploadModelPayload::read);

    private void write(FriendlyByteBuf buf) {
        buf.writeVarInt(containerId);
        buf.writeLong(target);
        buf.writeVarInt(uploadId);
        buf.writeVarInt(part);
        buf.writeVarInt(totalParts);
        buf.writeUtf(name, 64);
        buf.writeVarIntArray(palette);
        buf.writeUtf(extra, 512);
        buf.writeByteArray(data);
    }

    private static UploadModelPayload read(FriendlyByteBuf buf) {
        return new UploadModelPayload(buf.readVarInt(), buf.readLong(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                buf.readUtf(64), buf.readVarIntArray(16), buf.readUtf(512), buf.readByteArray(CHUNK_SIZE));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
