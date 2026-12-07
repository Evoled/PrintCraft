package com.evoled.printcraft.common.net;

import com.evoled.printcraft.PrintCraft;
import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.block.PrinterBlockEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.Locale;
import java.util.function.BiConsumer;

/** The PrintCraft Phone talking to its paired printer: an action (or just "how's it going?") and the answer. */
public final class PhonePayloads {
    public static final int REFRESH = 0, START = 1, PAUSE = 2, CANCEL = 3, NOTE = 4, FLASHLIGHT = 5;

    private PhonePayloads() {
    }

    /** Phone to server. */
    public record Action(int action, String text) implements CustomPacketPayload {
        public static final Type<Action> TYPE = new Type<>(PrintCraft.id("phone_action"));
        public static final StreamCodec<ByteBuf, Action> CODEC = StreamCodec.of(
                (raw, p) -> {
                    FriendlyByteBuf buf = new FriendlyByteBuf(raw);
                    buf.writeVarInt(p.action);
                    buf.writeUtf(p.text, 120);
                },
                raw -> {
                    FriendlyByteBuf buf = new FriendlyByteBuf(raw);
                    return new Action(buf.readVarInt(), buf.readUtf(120));
                });

        public Action(int action) {
            this(action, "");
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Server to phone. */
    public record Status(String name, boolean connected, String state, String job, int progress, int total, int nozzle,
                         int nozzleTarget, int bed, int bedTarget, String message, boolean screen) implements CustomPacketPayload {
        public static final Type<Status> TYPE = new Type<>(PrintCraft.id("phone_status"));
        public static final StreamCodec<ByteBuf, Status> CODEC = StreamCodec.of(
                (raw, p) -> {
                    FriendlyByteBuf buf = new FriendlyByteBuf(raw);
                    buf.writeUtf(p.name, 64);
                    buf.writeBoolean(p.connected);
                    buf.writeUtf(p.state, 32);
                    buf.writeUtf(p.job, 80);
                    buf.writeVarInt(p.progress);
                    buf.writeVarInt(p.total);
                    buf.writeVarInt(p.nozzle);
                    buf.writeVarInt(p.nozzleTarget);
                    buf.writeVarInt(p.bed);
                    buf.writeVarInt(p.bedTarget);
                    buf.writeUtf(p.message, 256);
                    buf.writeBoolean(p.screen);
                },
                raw -> {
                    FriendlyByteBuf buf = new FriendlyByteBuf(raw);
                    return new Status(buf.readUtf(64), buf.readBoolean(), buf.readUtf(32), buf.readUtf(80), buf.readVarInt(),
                            buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                            buf.readUtf(256), buf.readBoolean());
                });

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** The phone in the main hand switches its flashlight; works paired or not. */
    private static void toggleFlashlight(ServerPlayer player) {
        ItemStack phone = player.getMainHandItem();
        if (phone.is(ModContent.UV_FLASHLIGHT)) {
            com.evoled.printcraft.common.item.UvFlashlightItem.toggle(player, phone);
            return;
        }
        if (!phone.is(ModContent.PRINT_PHONE)) {
            return;
        }
        boolean on = !phone.getOrDefault(ModContent.FLASHLIGHT, false);
        if (on) {
            phone.set(ModContent.FLASHLIGHT, true);
        } else {
            phone.remove(ModContent.FLASHLIGHT);
        }
        player.level().playSound(null, player.blockPosition(), net.minecraft.sounds.SoundEvents.STONE_BUTTON_CLICK_ON,
                net.minecraft.sounds.SoundSource.PLAYERS, 0.35f, on ? 1.8f : 1.4f);
        player.displayClientMessage(net.minecraft.network.chat.Component.translatable(
                on ? "message.printcraft.phone.flashlight_on" : "message.printcraft.phone.flashlight_off"), true);
    }

    /** Server thread: do what the phone asked and send back how the printer's doing. */
    public static void handle(Action msg, ServerPlayer player, BiConsumer<ServerPlayer, Status> reply) {
        if (msg.action == FLASHLIGHT) {
            toggleFlashlight(player);
            return;
        }
        ItemStack phone = player.getMainHandItem().is(ModContent.PRINT_PHONE) ? player.getMainHandItem() : player.getOffhandItem();
        GlobalPos pos = phone.is(ModContent.PRINT_PHONE) ? phone.get(ModContent.PAIRED_PRINTER) : null;
        if (pos == null) {
            return;
        }
        String name = phone.getOrDefault(ModContent.PAIRED_NAME, "Printer");
        ServerLevel level = player.server.getLevel(pos.dimension());
        PrinterBlockEntity p = level != null && level.isLoaded(pos.pos())
                && level.getBlockEntity(pos.pos()) instanceof PrinterBlockEntity pb ? pb : null;
        if (p == null) {
            reply.accept(player, new Status(name, false, "", "", 0, 0, 0, 0, 0, 0, "", false));
            return;
        }
        switch (msg.action) {
            case START -> p.start();
            case PAUSE -> p.pause();
            case CANCEL -> p.cancel();
            case NOTE -> {
                String text = msg.text().strip();
                if (!text.isEmpty() && !p.postNote(player.getGameProfile().getName(), text)) {
                    player.displayClientMessage(net.minecraft.network.chat.Component.translatable("printcraft.phone.no_screen"), true);
                }
            }
            default -> {
            }
        }
        String job = p.job() == null ? "" : p.job().name();
        reply.accept(player, new Status(p.device().name(), true, p.mode().name().toLowerCase(Locale.ROOT), job, p.progress(),
                p.totalVoxels(), (int) Math.round(p.temperature()), p.nozzleTarget(), (int) Math.round(p.bedTemperature()),
                p.bedTarget(), p.lastMessage() == null ? "" : p.lastMessage(), p.hasAntenna()));
    }
}
