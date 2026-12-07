package com.evoled.printcraft.common.net;

import com.evoled.printcraft.PrintCraft;
import com.evoled.printcraft.common.DeviceInfo;
import com.evoled.printcraft.common.menu.MachineMenus;
import com.evoled.printcraft.common.menu.PrinterMenu;
import com.evoled.printcraft.common.menu.WorkstationMenu;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/**
 * Network settings from a device's Network panel: its name and MAC (blank MAC = generate a new one).
 * Only accepted for the device whose screen the player has open.
 */
public record DeviceConfigPayload(BlockPos pos, String name, String mac) implements CustomPacketPayload {
    public static final Type<DeviceConfigPayload> TYPE = new Type<>(PrintCraft.id("device_config"));

    public static final StreamCodec<ByteBuf, DeviceConfigPayload> CODEC = StreamCodec.of(
            (raw, p) -> {
                FriendlyByteBuf buf = new FriendlyByteBuf(raw);
                buf.writeBlockPos(p.pos);
                buf.writeUtf(p.name, 64);
                buf.writeUtf(p.mac, 32);
            },
            raw -> {
                FriendlyByteBuf buf = new FriendlyByteBuf(raw);
                return new DeviceConfigPayload(buf.readBlockPos(), buf.readUtf(64), buf.readUtf(32));
            });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** Server thread. */
    public static void handle(DeviceConfigPayload msg, ServerPlayer player) {
        BlockPos open = null;
        if (player.containerMenu instanceof PrinterMenu pm) {
            open = pm.blockPos();
        } else if (player.containerMenu instanceof WorkstationMenu wm) {
            open = wm.workstationPos();
        } else if (player.containerMenu instanceof MachineMenus.ScannerMenu sm) {
            open = sm.scannerPos();
        }
        if (open == null || !open.equals(msg.pos) || player.distanceToSqr(msg.pos.getCenter()) > 64) {
            return;
        }
        if (player.level().getBlockEntity(msg.pos) instanceof DeviceInfo.Device d) {
            String result = d.device().apply(player.server, msg.name, msg.mac);
            d.deviceChanged();
            player.displayClientMessage(Component.literal(result), true);
        }
    }
}
