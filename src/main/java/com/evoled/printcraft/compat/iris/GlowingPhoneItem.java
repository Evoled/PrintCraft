package com.evoled.printcraft.compat.iris;

import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.item.PrintPhoneItem;
import net.irisshaders.iris.api.v0.item.IrisItemLightProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;

/**
 * The PrintCraft Phone when Iris (or Oculus) is installed: shader packs with handheld lighting light the
 * player and the blocks around them from its screen. Only ever loaded through {@link IrisCompat}, so
 * nothing references Iris's interface when Iris isn't there.
 */
public class GlowingPhoneItem extends PrintPhoneItem implements IrisItemLightProvider {
    /** A paired phone's screen is on: cool blue-white, like the UI. */
    private static final Vector3f SCREEN = new Vector3f(0.55f, 0.82f, 1.0f);
    /** Unpaired: the lock screen, dimmer and whiter. */
    private static final Vector3f STANDBY = new Vector3f(0.8f, 0.88f, 1.0f);
    /** The flashlight LED: bright, slightly warm white. */
    private static final Vector3f FLASH = new Vector3f(1.0f, 0.96f, 0.88f);

    public GlowingPhoneItem(Properties properties) {
        super(properties);
    }

    @Override
    public int getLightEmission(Player player, ItemStack stack) {
        if (stack.getOrDefault(ModContent.FLASHLIGHT, false)) {
            // with Veil the beam does the work; keep only a little spill around the player
            return PhoneLight.directionalBeam ? 5 : 15;
        }
        if (PhoneLight.directionalBeam) {
            return 2; // Veil draws the screen's blue glow itself
        }
        // just the screen: a faint glow on your face and hands, not a lamp
        return stack.get(ModContent.PAIRED_PRINTER) != null ? 4 : 3;
    }

    @Override
    public Vector3f getLightColor(Player player, ItemStack stack) {
        if (stack.getOrDefault(ModContent.FLASHLIGHT, false)) {
            return FLASH;
        }
        return stack.get(ModContent.PAIRED_PRINTER) != null ? SCREEN : STANDBY;
    }
}
