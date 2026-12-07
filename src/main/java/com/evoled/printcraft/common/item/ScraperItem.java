package com.evoled.printcraft.common.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/** Plate Scraper: right-click a printer to pop the finished part (or a failed print's mess) off the bed. */
public class ScraperItem extends Item {
    public ScraperItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.printcraft.scraper").withStyle(ChatFormatting.GRAY));
    }
}
