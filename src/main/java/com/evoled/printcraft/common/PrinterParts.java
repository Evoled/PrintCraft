package com.evoled.printcraft.common;

import com.evoled.printcraft.common.item.GantryNozzleItem;
import com.evoled.printcraft.common.item.HotendItem;
import com.evoled.printcraft.common.item.NozzleItem;
import net.minecraft.world.item.ItemStack;

/**
 * Which nozzles and hot ends fit which printer:
 * <ul>
 *   <li>Large-Format gantry: a Gantry Nozzle and a Gantry Hotend only;</li>
 *   <li>Delta XL: any desktop nozzle, but a High-Flow Hotend;</li>
 *   <li>everything else: desktop nozzles and the standard Hot End.</li>
 * </ul>
 */
public final class PrinterParts {
    private PrinterParts() {
    }

    public static HotendItem.Kind hotendFor(PrinterTier tier) {
        return tier.worldPrinter() ? HotendItem.Kind.GANTRY
                : tier == PrinterTier.DELTA_XL ? HotendItem.Kind.HIGH_FLOW : HotendItem.Kind.STANDARD;
    }

    public static boolean nozzleFits(PrinterTier tier, ItemStack stack) {
        if (!(stack.getItem() instanceof NozzleItem)) {
            return false;
        }
        boolean gantry = stack.getItem() instanceof GantryNozzleItem;
        return tier.worldPrinter() == gantry;
    }

    public static boolean hotendFits(PrinterTier tier, ItemStack stack) {
        return stack.getItem() instanceof HotendItem h && h.kind() == hotendFor(tier);
    }

    /** Is this a nozzle or hot end of some kind (fitting or not)? */
    public static boolean isPart(ItemStack stack) {
        return stack.getItem() instanceof NozzleItem || stack.getItem() instanceof HotendItem;
    }
}
