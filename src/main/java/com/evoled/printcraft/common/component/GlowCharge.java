package com.evoled.printcraft.common.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * How charged a glow-in-the-dark print item was ({@code level}, 0 to {@link #FULL}) and when
 * ({@code time}, game ticks). The glow then fades by itself, so nothing needs to tick while the item
 * sits in a chest: {@link com.evoled.printcraft.common.Glow#itemLevel} works it out from the time.
 */
public record GlowCharge(int level, long time) {
    public static final int FULL = 1000;

    public static final Codec<GlowCharge> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("level").forGetter(GlowCharge::level),
            Codec.LONG.fieldOf("time").forGetter(GlowCharge::time)
    ).apply(i, GlowCharge::new));

    public static final StreamCodec<ByteBuf, GlowCharge> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, GlowCharge::level,
            ByteBufCodecs.VAR_LONG, GlowCharge::time,
            GlowCharge::new);
}
