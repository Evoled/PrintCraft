package com.evoled.printcraft.common.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * Colour Mixer upgrade: a mixing chamber for the toolhead. Right-click an AMS-capable printer (Pro
 * and up) to fit it; sneak-right-click the printer with an empty hand to take it off again.
 */
public class ColorMixerItem extends Item {
    public ColorMixerItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.printcraft.mixer.1").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.printcraft.mixer.2").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.printcraft.mixer.3").withStyle(ChatFormatting.DARK_GRAY));
    }
}
