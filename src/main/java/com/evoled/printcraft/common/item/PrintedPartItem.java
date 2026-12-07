package com.evoled.printcraft.common.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * A functional part that has to be printed: load its part file (from the gcode folder's
 * "Part - ..." files) and print it in a heat-resistant filament (ABS, PETG or Carbon). Used to craft
 * the big printers' hot ends and nozzles.
 */
public class PrintedPartItem extends Item {
    private final String fileName;

    public PrintedPartItem(String fileName, Properties properties) {
        super(properties);
        this.fileName = fileName;
    }

    public String fileName() {
        return fileName;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.printcraft.printed_part").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.printcraft.printed_part.file", fileName).withStyle(ChatFormatting.DARK_GRAY));
    }
}
