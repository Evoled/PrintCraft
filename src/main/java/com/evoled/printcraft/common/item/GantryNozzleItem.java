package com.evoled.printcraft.common.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * The Large-Format gantry's 2 mm nozzle: a big bore for laying whole blocks of plastic. It only fits
 * the gantry's Gantry Hotend, and the gantry takes nothing else. Durability is in blocks laid.
 */
public class GantryNozzleItem extends NozzleItem {
    /** Blocks a brass gantry nozzle lays before it's worn out (hardened lasts {@link #HARDENED_LIFE}x). */
    public static final int BLOCKS = 3000;

    public GantryNozzleItem(boolean hardened, Properties properties) {
        // speed and wear behave like the biggest desktop nozzle's
        super(Size.MM_0_8, hardened, properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.printcraft.gantry_nozzle").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("tooltip.printcraft.gantry_nozzle.life",
                stack.getMaxDamage() - stack.getDamageValue()).withStyle(ChatFormatting.GRAY));
        if (hardened()) {
            tooltip.add(Component.translatable("tooltip.printcraft.nozzle.hardened", HARDENED_LIFE).withStyle(ChatFormatting.AQUA));
        }
    }
}
