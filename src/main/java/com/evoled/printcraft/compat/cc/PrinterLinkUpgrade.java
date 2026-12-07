package com.evoled.printcraft.compat.cc;

import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.api.pocket.AbstractPocketUpgrade;
import dan200.computercraft.api.pocket.IPocketAccess;
import dan200.computercraft.api.upgrades.UpgradeType;
import net.minecraft.world.item.ItemStack;

/**
 * "Printer Link" pocket computer upgrade: gives the pocket a {@code printcraft_link} peripheral that
 * reaches the printer it was paired with (by docking it in a printer's monitor), wherever you carry it
 * while that printer is loaded. Craft a pocket computer with a Printer Link, or dock a plain one.
 */
public class PrinterLinkUpgrade extends AbstractPocketUpgrade {
    public static final UpgradeType<PrinterLinkUpgrade> TYPE = UpgradeType.simpleWithCustomItem(PrinterLinkUpgrade::new);

    public PrinterLinkUpgrade(ItemStack craftingItem) {
        super("upgrade.printcraft.printer_link.adjective", craftingItem);
    }

    @Override
    public UpgradeType<PrinterLinkUpgrade> getType() {
        return TYPE;
    }

    @Override
    public IPeripheral createPeripheral(IPocketAccess access) {
        return new PrinterLinkPeripheral(access);
    }
}
