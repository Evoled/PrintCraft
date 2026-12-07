package com.evoled.printcraft.common.item;

import com.evoled.printcraft.common.FilamentMaterial;
import com.evoled.printcraft.common.ModContent;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * A spool of filament. Remaining filament is the item's durability (1 point = 1 gram).
 * Colour comes from the vanilla dyed_color component (dye it like leather armour).
 * Filament is hygroscopic: it slowly absorbs moisture while carried or loaded in an open printer,
 * and dries out inside an AMS. Wet filament strings (wastes plastic), sticks worse and clogs nozzles.
 */
public class FilamentSpoolItem extends Item {
    public static final int SPOOL_GRAMS = 1000;
    /** Moisture is stored in tenths of a percent (0..1000). */
    public static final int MAX_MOISTURE = 1000;
    /** Ticks between moisture gains while exposed. */
    public static final int MOISTURE_INTERVAL = 1200;
    /** Moisture gained per interval while exposed (1.0%). */
    public static final int MOISTURE_GAIN = 10;

    private final FilamentMaterial material;

    public FilamentSpoolItem(FilamentMaterial material, Properties properties) {
        super(properties);
        this.material = material;
    }

    public FilamentMaterial material() {
        return material;
    }

    /** A creative spool: never runs out, never gets wet. Only from the creative menu. */
    public static boolean isInfinite(ItemStack stack) {
        return Boolean.TRUE.equals(stack.get(ModContent.INFINITE));
    }

    /**
     * A creative spool counts as every colour: it prints whatever colour the job wants for its tool,
     * and a Colour Mixer treats it as all of cyan, magenta, yellow, white and black at once.
     */
    public static boolean isAnyColor(ItemStack stack) {
        return isInfinite(stack);
    }

    /** A creative, never-ending spool of this material (optionally dyed). */
    public static ItemStack infinite(FilamentSpoolItem item, int color) {
        ItemStack s = new ItemStack(item);
        s.set(ModContent.INFINITE, true);
        if (color >= 0) {
            s.set(DataComponents.DYED_COLOR, new DyedItemColor(color & 0xFFFFFF, true));
        }
        return s;
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return !isInfinite(stack) && super.isBarVisible(stack);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return isInfinite(stack) || super.isFoil(stack);
    }

    public static int color(ItemStack stack) {
        if (stack.getItem() instanceof FilamentSpoolItem spool) {
            return DyedItemColor.getOrDefault(stack, spool.material.defaultColor) & 0xFFFFFF;
        }
        return 0xFFFFFF;
    }

    public static int gramsLeft(ItemStack stack) {
        return stack.getMaxDamage() - stack.getDamageValue();
    }

    public static boolean isUsable(ItemStack stack) {
        return stack.getItem() instanceof FilamentSpoolItem && gramsLeft(stack) > 0;
    }

    /** Moisture in tenths of a percent. */
    public static int moisture(ItemStack stack) {
        Integer m = stack.get(ModContent.MOISTURE);
        return m == null ? 0 : m;
    }

    public static void setMoisture(ItemStack stack, int value) {
        int v = Math.max(0, Math.min(MAX_MOISTURE, value));
        if (v == 0) {
            stack.remove(ModContent.MOISTURE);
        } else {
            stack.set(ModContent.MOISTURE, v);
        }
    }

    public static void addMoisture(ItemStack stack, int delta) {
        if (delta > 0 && (!com.evoled.printcraft.common.PrintCraftConfig.filamentMoisture || isInfinite(stack))) {
            return; // moisture turned off in the config, or a creative spool
        }
        if (stack.getItem() instanceof FilamentSpoolItem) {
            setMoisture(stack, moisture(stack) + delta);
        }
    }

    /** Fraction 0..1 of how wet the spool is. */
    public static double wetness(ItemStack stack) {
        return moisture(stack) / (double) MAX_MOISTURE;
    }

    /** Extra filament used due to stringing/oozing when wet (1.0 = none). */
    public static double wasteFactor(ItemStack stack) {
        double m = wetness(stack);
        return m <= 0.5 ? 1.0 : 1.0 + (m - 0.5) * 1.2;
    }

    /** First-layer quality factor when wet. */
    public static double qualityFactor(ItemStack stack) {
        double m = wetness(stack);
        return m <= 0.5 ? 1.0 : Math.max(0.4, 1.0 - (m - 0.5) * 1.2);
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (!level.isClientSide && level.getGameTime() % MOISTURE_INTERVAL == 0) {
            addMoisture(stack, MOISTURE_GAIN);
        }
    }

    /** Filled filaments show their filler: "Metal Filament Spool (Bronze Ingot)"; glow ones say so. */
    @Override
    public Component getName(ItemStack stack) {
        Component name = baseName(stack);
        return stack.getOrDefault(ModContent.GLOW, false)
                ? Component.translatable("item.printcraft.spool_glow", name).withStyle(ChatFormatting.GREEN) : name;
    }

    private Component baseName(ItemStack stack) {
        String additive = stack.get(ModContent.ADDITIVE);
        if (additive != null) {
            net.minecraft.resources.ResourceLocation id = net.minecraft.resources.ResourceLocation.tryParse(additive);
            if (id != null && net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(id)) {
                return Component.translatable("item.printcraft.spool_with", super.getName(stack),
                        new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id)).getHoverName());
            }
        }
        if (isInfinite(stack)) {
            return Component.translatable("item.printcraft.spool_creative", super.getName(stack))
                    .withStyle(ChatFormatting.LIGHT_PURPLE);
        }
        return super.getName(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        if (isInfinite(stack)) {
            tooltip.add(Component.translatable("tooltip.printcraft.spool.infinite").withStyle(ChatFormatting.LIGHT_PURPLE));
            tooltip.add(Component.translatable("tooltip.printcraft.spool.any_colour").withStyle(ChatFormatting.AQUA));
            tooltip.add(Component.translatable("tooltip.printcraft.spool.any_colour2").withStyle(ChatFormatting.DARK_AQUA));
            tooltip.add(Component.translatable("tooltip.printcraft.spool.material",
                    Component.translatable(material.translationKey())).withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.translatable("tooltip.printcraft.spool.nozzle", material.nozzleMin, material.nozzleMax,
                    material.nozzleRecommended).withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.translatable("tooltip.printcraft.spool.bed", material.bedMin, material.bedMax,
                    material.bedRecommended).withStyle(ChatFormatting.GRAY));
            return;
        }
        if (stack.getOrDefault(ModContent.GLOW, false)) {
            tooltip.add(Component.translatable("tooltip.printcraft.spool.glow").withStyle(ChatFormatting.GREEN));
        }
        // colour: a swatch in the real colour, its name and hex code, and what the Colour Mixer makes of it
        int rgb = color(stack);
        boolean natural = !stack.has(DataComponents.DYED_COLOR);
        tooltip.add(Component.literal("\u2588\u2588 ").withStyle(st -> st.withColor(rgb))
                .append(Component.translatable(natural ? "tooltip.printcraft.spool.colour_natural" : "tooltip.printcraft.spool.colour",
                        com.evoled.printcraft.common.ColorNames.name(rgb)).withStyle(ChatFormatting.WHITE))
                .append(Component.literal("  " + com.evoled.printcraft.common.ColorNames.hex(rgb)).withStyle(ChatFormatting.DARK_GRAY)));
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        tooltip.add(Component.translatable("tooltip.printcraft.spool.rgb", r, g, b).withStyle(ChatFormatting.DARK_GRAY));
        int role = com.evoled.printcraft.common.MixerRules.role(rgb);
        String[] roles = {"cyan", "magenta", "yellow", "white", "black"};
        tooltip.add(role >= 0
                ? Component.translatable("tooltip.printcraft.spool.mix_role",
                        Component.translatable("tooltip.printcraft.spool.role." + roles[role])).withStyle(ChatFormatting.LIGHT_PURPLE)
                : Component.translatable("tooltip.printcraft.spool.mix_none").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("tooltip.printcraft.spool.material",
                Component.translatable(material.translationKey())).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.printcraft.spool.nozzle", material.nozzleMin, material.nozzleMax,
                material.nozzleRecommended).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.printcraft.spool.bed", material.bedMin, material.bedMax,
                material.bedRecommended).withStyle(ChatFormatting.GRAY));
        if (material.abrasive()) {
            tooltip.add(Component.translatable("tooltip.printcraft.spool.abrasive").withStyle(ChatFormatting.RED));
        }
        if (material.prefersEnclosure) {
            tooltip.add(Component.translatable("tooltip.printcraft.spool.enclosure").withStyle(ChatFormatting.GOLD));
        }
        tooltip.add(Component.translatable("tooltip.printcraft.spool.grams", gramsLeft(stack), SPOOL_GRAMS)
                .withStyle(ChatFormatting.DARK_GRAY));
        int m = moisture(stack);
        ChatFormatting c = m < 300 ? ChatFormatting.GREEN : m < 600 ? ChatFormatting.YELLOW : ChatFormatting.RED;
        String word = m < 300 ? "dry" : m < 600 ? "damp" : "wet";
        tooltip.add(Component.translatable("tooltip.printcraft.spool.moisture",
                Component.translatable("printcraft.moisture." + word), m / 10).withStyle(c));
        if (!stack.has(DataComponents.DYED_COLOR)) {
            tooltip.add(Component.translatable("tooltip.printcraft.spool.dye_hint").withStyle(ChatFormatting.DARK_GRAY,
                    ChatFormatting.ITALIC));
        }
    }
}
