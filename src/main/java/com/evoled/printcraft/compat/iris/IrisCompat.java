package com.evoled.printcraft.compat.iris;

import com.evoled.printcraft.common.item.PrintPhoneItem;
import net.minecraft.world.item.Item;

/**
 * The only door to classes that use Iris's API. Call it only after checking Iris (or Oculus) is loaded:
 * loading this class is what pulls those classes in.
 */
public final class IrisCompat {
    private IrisCompat() {
    }

    public static PrintPhoneItem phone(Item.Properties properties) {
        return new GlowingPhoneItem(properties);
    }
}
