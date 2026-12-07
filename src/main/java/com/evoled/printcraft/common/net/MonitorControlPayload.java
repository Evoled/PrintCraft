package com.evoled.printcraft.common.net;

import com.evoled.printcraft.PrintCraft;
import com.evoled.printcraft.common.block.PrinterBlockEntity;
import com.evoled.printcraft.common.SpeedMode;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** A button on the Gantry Monitor's control screen. Only from someone standing at the monitor. */
public record MonitorControlPayload(BlockPos printer, int action, int arg) implements CustomPacketPayload {
    public static final int START = 1, PAUSE = 2, CANCEL = 3, SPEED = 4, OPEN_PRINTER = 5, REMOVE_ANTENNA = 6, CHANNEL = 7,
            CLEAR_SCREEN = 8, SUPPORTS = 9;
    public static final Type<MonitorControlPayload> TYPE = new Type<>(PrintCraft.id("monitor_control"));
    public static final StreamCodec<ByteBuf, MonitorControlPayload> CODEC = StreamCodec.of(
            (raw, p) -> {
                FriendlyByteBuf buf = new FriendlyByteBuf(raw);
                buf.writeBlockPos(p.printer);
                buf.writeVarInt(p.action);
                buf.writeVarInt(p.arg);
            },
            raw -> {
                FriendlyByteBuf buf = new FriendlyByteBuf(raw);
                return new MonitorControlPayload(buf.readBlockPos(), buf.readVarInt(), buf.readVarInt());
            });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** Server thread. */
    public static void handle(MonitorControlPayload msg, ServerPlayer player) {
        if (player.distanceToSqr(msg.printer.above().getCenter()) > 10 * 10
                || !(player.level().getBlockEntity(msg.printer) instanceof PrinterBlockEntity p) || !p.gantryMonitor()) {
            return;
        }
        switch (msg.action) {
            case START -> p.start();
            case PAUSE -> p.pause();
            case CANCEL -> p.cancel();
            case SPEED -> p.setSpeedMode(SpeedMode.byOrdinal((p.speedMode().ordinal() + 1) % SpeedMode.values().length));
            case SUPPORTS -> p.setSupports(!p.supports());
            case OPEN_PRINTER -> player.openMenu(p);
            case REMOVE_ANTENNA -> {
                ItemStack out = p.detachAntenna();
                if (!out.isEmpty() && !player.getInventory().add(out)) {
                    player.drop(out, false);
                }
            }
            case CHANNEL -> p.setWirelessChannel(msg.arg);
            case CLEAR_SCREEN -> p.resetSideTerm();
            default -> {
                return;
            }
        }
        if (!p.lastMessage().isEmpty()) {
            player.displayClientMessage(Component.literal(p.lastMessage()), true);
        }
    }
}
