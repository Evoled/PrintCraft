package com.evoled.printcraft.common.item;

import com.evoled.printcraft.common.FilamentMaterial;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;
import java.util.Locale;

/**
 * A removable build plate. Each surface grips each material differently; a mismatched plate means
 * prints are more likely to come loose on the first layers. Plates wear a little with every print.
 */
public class BedPlateItem extends Item {
    public enum Type {
        //                       PLA   PETG  ABS   TPU   durability
        COOL_PLATE("cool_plate", 1.00, 0.55, 0.35, 0.90, 150),
        TEXTURED_PEI("textured_pei", 0.92, 1.00, 0.85, 0.95, 400),
        SMOOTH_PEI("smooth_pei", 0.97, 0.80, 0.85, 0.90, 250),
        ENGINEERING("engineering", 0.75, 0.85, 1.00, 0.65, 300);

        public final String id;
        private final double[] adhesion;
        public final int durability;

        Type(String id, double pla, double petg, double abs, double tpu, int durability) {
            this.id = id;
            this.adhesion = new double[]{pla, petg, abs, tpu};
            this.durability = durability;
        }

        public double adhesion(FilamentMaterial m) {
            // filled filaments stick like their base plastic (metal/gem-fill PLA, carbon-fibre PETG)
            return adhesion[m.base().ordinal()];
        }
    }

    private final Type type;

    public BedPlateItem(Type type, Properties properties) {
        super(properties);
        this.type = type;
    }

    public Type type() {
        return type;
    }

    /** Adhesion for a material, reduced as the plate wears out. */
    public static double adhesion(ItemStack plate, FilamentMaterial m) {
        if (!(plate.getItem() instanceof BedPlateItem p)) {
            return 0;
        }
        double health = plate.getMaxDamage() <= 0 ? 1 : 1.0 - (double) plate.getDamageValue() / plate.getMaxDamage();
        return p.type.adhesion(m) * (0.75 + 0.25 * health);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.printcraft.plate.header").withStyle(ChatFormatting.GRAY));
        for (FilamentMaterial m : FilamentMaterial.values()) {
            double a = type.adhesion(m);
            ChatFormatting colour = a >= 0.95 ? ChatFormatting.GREEN : a >= 0.8 ? ChatFormatting.YELLOW : ChatFormatting.RED;
            String word = a >= 0.95 ? "great" : a >= 0.8 ? "good" : a >= 0.6 ? "fair" : "poor";
            tooltip.add(Component.literal("  " + m.displayName() + ": ")
                    .append(Component.translatable("printcraft.adhesion." + word.toLowerCase(Locale.ROOT)).withStyle(colour)));
        }
    }
}
