package com.evoled.printcraft.common.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * A computer upgrade: right-click a Slicer Workstation or Laptop with it to install it. The computer's
 * Save window then gets an Export row that writes 3MF, STL or OBJ files for real slicers (Bambu
 * Studio, OrcaSlicer, PrusaSlicer, Cura) into the game folder. It drops back out when the computer is
 * broken.
 */
public class ExportModuleItem extends Item {
    public ExportModuleItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.printcraft.export_module.tip").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.printcraft.export_module.tip2").withStyle(ChatFormatting.DARK_GRAY));
    }
}
