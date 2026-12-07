package com.evoled.printcraft.fabric.compat;

import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.compat.cc.PrinterPeripheral;
import dan200.computercraft.api.peripheral.PeripheralLookup;

/**
 * Only loaded when CC:Tweaked is installed. On NeoForge the equivalent is registering a
 * capability provider for PeripheralCapability.get() - PrinterPeripheral itself is shared.
 */
public final class CcCompat {
    private CcCompat() {
    }

    public static void register() {
        PeripheralLookup.get().registerForBlockEntity((printer, direction) -> new PrinterPeripheral(printer),
                ModContent.PRINTER_BE);
        CcPocketLink.register();
        CcWireless.register();
    }
}
