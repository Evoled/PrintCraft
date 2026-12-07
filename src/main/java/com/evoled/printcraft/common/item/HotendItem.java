package com.evoled.printcraft.common.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * The tool head's hot-end (heater + thermistor + heat break). Wears while hot; when it fails the
 * printer can no longer heat until a new one is fitted. Durability is in hot seconds.
 */
public class HotendItem extends Item {
    /** One hour of heating. */
    public static final int LIFE_SECONDS = 3600;

    /** Which printers a hot end fits. The big machines need bigger, hotter, higher-flow ones. */
    public enum Kind {
        /** Desktop printers and the Delta. */
        STANDARD,
        /** Delta XL: a volcano heater block and a ducted part-cooling fan for its long, fast moves. */
        HIGH_FLOW,
        /** Large-Format gantry: a huge heater and a 2 mm nozzle mount, laying whole blocks of plastic. */
        GANTRY
    }

    private final Kind kind;

    public HotendItem(Properties properties) {
        this(Kind.STANDARD, properties);
    }

    public HotendItem(Kind kind, Properties properties) {
        super(properties);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.printcraft.hotend.fits." + kind.name().toLowerCase(java.util.Locale.ROOT))
                .withStyle(kind == Kind.STANDARD ? ChatFormatting.GRAY : ChatFormatting.GOLD));
        int left = stack.getMaxDamage() - stack.getDamageValue();
        tooltip.add(Component.translatable("tooltip.printcraft.hotend.life", left / 60, left % 60).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.printcraft.hotend.hint").withStyle(ChatFormatting.DARK_GRAY));
    }
}
