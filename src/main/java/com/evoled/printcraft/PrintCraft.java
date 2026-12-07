package com.evoled.printcraft;

import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Shared constants. Loader-agnostic. */
public final class PrintCraft {
    public static final String MOD_ID = "printcraft";
    public static final Logger LOGGER = LoggerFactory.getLogger("PrintCraft");

    private PrintCraft() {
    }

    /**
     * The startup banner in the log: a little printer laying down the last layer of a cube. Plain
     * ASCII so it looks right in any console or log viewer.
     */
    public static void logBanner(String version) {
        if (!com.evoled.printcraft.common.PrintCraftConfig.logBanner) {
            return;
        }
        String v = version == null || version.isEmpty() ? "dev" : version;
        String[] art = {
                "",
                "    .===============================.",
                "    ||  [o]======[##]=======[o]  ||",
                "    ||           \\[==]/          ||  ___  ___  ___  _  _  ___  ___  ___   _   ___  ___",
                "    ||            \\  /           || | _ \\| _ \\|_ _|| \\| ||_ _|/ __|| _ \\ /_\\ | __||_ _|",
                "    ||             ''            || |  _/|   / | | | .` | | || (__ |   // _ \\| _|  | |",
                "    ||        .-########-.       || |_|  |_|_\\|___||_|\\_| |_| \\___||_|_/_/ \\_|_|   |_|",
                "    ||        |##########|       ||",
                "    ||        |##########|       ||  3D printers, scanners and slicers for Minecraft",
                "    ||  =======================  ||  v" + v + "",
                "    '==============================='",
                ""};
        for (String line : art) {
            LOGGER.info(line);
        }
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}
