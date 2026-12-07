package com.evoled.printcraft.common.item;

import com.evoled.printcraft.common.FilamentMaterial;
import com.evoled.printcraft.common.ModContent;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.DyedItemColor;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * Loose plastic that remembers its material and colour: purge waste / failed-print scrap, and the
 * pellets a grinder makes from it. Stacks only with the same material and colour.
 */
public class PlasticItem extends Item {
    /** Grams of plastic in one item. */
    public static final int GRAMS = 5;

    public PlasticItem(Properties properties) {
        super(properties);
    }

    public static ItemStack of(Item item, FilamentMaterial material, int color, int count) {
        ItemStack s = new ItemStack(item, count);
        s.set(ModContent.MATERIAL, material.ordinal());
        s.set(DataComponents.DYED_COLOR, new DyedItemColor(color & 0xFFFFFF, false));
        return s;
    }

    @Nullable
    public static FilamentMaterial material(ItemStack stack) {
        Integer m = stack.get(ModContent.MATERIAL);
        if (m == null || m < 0 || m >= FilamentMaterial.values().length) {
            return null;
        }
        return FilamentMaterial.values()[m];
    }

    public static int color(ItemStack stack) {
        return DyedItemColor.getOrDefault(stack, 0xD8D8D8) & 0xFFFFFF;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        FilamentMaterial m = material(stack);
        tooltip.add(Component.translatable("tooltip.printcraft.plastic.material",
                m == null ? Component.literal("?") : Component.translatable(m.translationKey())).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal(String.format(Locale.ROOT, "#%06X", color(stack))).withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("tooltip.printcraft.plastic.grams", GRAMS * stack.getCount())
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
