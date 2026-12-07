package com.evoled.printcraft.common.net;

import com.evoled.printcraft.PrintCraft;
import com.evoled.printcraft.common.block.PrinterBlockEntity;
import com.evoled.printcraft.common.block.WorkstationBlock;
import com.evoled.printcraft.common.menu.WorkstationMenu;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/**
 * Workstation -> printer remote control (start / pause / stop / auto-level), sent from the Devices tab.
 * The server checks the player has that workstation open and the printer is within range.
 */
public record RemoteControlPayload(int containerId, long target, int button) implements CustomPacketPayload {
    public static final int START = 0, PAUSE = 1, STOP = 2, AUTO_LEVEL = 40;

    public static final Type<RemoteControlPayload> TYPE = new Type<>(PrintCraft.id("remote_control"));

    public static final StreamCodec<ByteBuf, RemoteControlPayload> CODEC = StreamCodec.of(
            (raw, p) -> {
                FriendlyByteBuf buf = new FriendlyByteBuf(raw);
                buf.writeVarInt(p.containerId);
                buf.writeLong(p.target);
                buf.writeVarInt(p.button);
            },
            raw -> {
                FriendlyByteBuf buf = new FriendlyByteBuf(raw);
                return new RemoteControlPayload(buf.readVarInt(), buf.readLong(), buf.readVarInt());
            });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** Server thread. */
    public static void handle(RemoteControlPayload msg, ServerPlayer player) {
        if (!(player.containerMenu instanceof WorkstationMenu menu) || menu.containerId != msg.containerId) {
            return;
        }
        if (msg.button != START && msg.button != PAUSE && msg.button != STOP && msg.button != AUTO_LEVEL
                && msg.button != PrinterBlockEntity.BUTTON_SUPPORTS) {
            return;
        }
        BlockPos ws = menu.workstationPos();
        BlockPos target = BlockPos.of(msg.target);
        if (target.distSqr(ws) > (double) WorkstationBlock.RANGE * WorkstationBlock.RANGE) {
            return;
        }
        if (player.level().getBlockEntity(target) instanceof PrinterBlockEntity printer) {
            printer.handleButton(msg.button);
        }
    }
}
