package com.evoled.printcraft.common.item;

import com.evoled.printcraft.common.PrinterTier;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;
import java.util.Locale;

/**
 * A swappable nozzle. Smaller nozzles print finer detail (higher voxel resolution) but slower,
 * because each voxel is smaller and there are many more of them.
 */
public class NozzleItem extends Item {
    public enum Size {
        /** Micro nozzle: 64 detail, only the Delta printers can drive it (life-size statues). */
        MM_0_1("0_1", 0.1, 64, 0.25, 40000),
        MM_0_2("0_2", 0.2, 32, 0.5, 6000),
        MM_0_4("0_4", 0.4, 16, 1.0, 8000),
        MM_0_6("0_6", 0.6, 12, 1.6, 10000),
        MM_0_8("0_8", 0.8, 8, 2.4, 12000);

        public final String id;
        public final double millimetres;
        /** Resolution this nozzle can reach (still capped by the printer). */
        public final int resolution;
        /** Speed multiplier in voxels per tick. */
        public final double speedMultiplier;
        /** Voxels it can lay down before wearing out (worse when run hot or with wet filament). */
        public final int durability;

        Size(String id, double millimetres, int resolution, double speedMultiplier, int durability) {
            this.durability = durability;
            this.id = id;
            this.millimetres = millimetres;
            this.resolution = resolution;
            this.speedMultiplier = speedMultiplier;
        }

        public String label() {
            return String.format(Locale.ROOT, "%.1f mm", millimetres);
        }
    }

    /** Hardened steel nozzles last this many times longer than brass. */
    public static final int HARDENED_LIFE = 6;

    private final Size size;
    private final boolean hardened;

    public NozzleItem(Size size, Properties properties) {
        this(size, false, properties);
    }

    public NozzleItem(Size size, boolean hardened, Properties properties) {
        super(properties);
        this.size = size;
        this.hardened = hardened;
    }

    public Size size() {
        return size;
    }

    /** Hardened steel: far longer life, and no extra wear from overheating or wet filament. */
    public boolean hardened() {
        return hardened;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        int r = size.resolution;
        tooltip.add(Component.translatable("tooltip.printcraft.nozzle.detail", r, r, r).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.printcraft.nozzle.speed",
                String.format(Locale.ROOT, "%.1fx", size.speedMultiplier)).withStyle(ChatFormatting.GRAY));
        if (hardened) {
            tooltip.add(Component.translatable("tooltip.printcraft.nozzle.hardened", HARDENED_LIFE)
                    .withStyle(ChatFormatting.AQUA));
        }
        int health = stack.getMaxDamage() <= 0 ? 100 : 100 - stack.getDamageValue() * 100 / stack.getMaxDamage();
        tooltip.add(Component.translatable("tooltip.printcraft.wear", health).withStyle(
                health > 50 ? ChatFormatting.GREEN : health > 20 ? ChatFormatting.YELLOW : ChatFormatting.RED));
        StringBuilder caps = new StringBuilder();
        for (PrinterTier t : PrinterTier.values()) {
            if (t.maxResolution < r) {
                if (caps.length() > 0) {
                    caps.append(", ");
                }
                caps.append(t.id()).append(" ").append(t.maxResolution);
            }
        }
        if (caps.length() > 0) {
            tooltip.add(Component.translatable("tooltip.printcraft.nozzle.capped", caps.toString())
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
    }
}
