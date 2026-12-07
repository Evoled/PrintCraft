package net.irisshaders.iris.api.v0.item;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;

/**
 * Compile-time stand-in for Iris's handheld-light API, so PrintCraft builds without Iris on the
 * classpath. It is never packed into the PrintCraft jar: at runtime the real interface comes from Iris
 * (or Oculus), and PrintCraft only touches it when Iris is loaded.
 */
public interface IrisItemLightProvider {
    Vector3f DEFAULT_LIGHT_COLOR = new Vector3f(1, 1, 1);

    default int getLightEmission(Player player, ItemStack stack) {
        return 0; // the real default (block items glow like their block) lives in Iris
    }

    default Vector3f getLightColor(Player player, ItemStack stack) {
        return DEFAULT_LIGHT_COLOR;
    }
}
