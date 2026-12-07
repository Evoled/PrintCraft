package com.evoled.printcraft.common.recipe;

import com.evoled.printcraft.PrintCraft;
import com.evoled.printcraft.common.AdditiveColors;
import com.evoled.printcraft.common.FilamentMaterial;
import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.item.FilamentSpoolItem;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/**
 * Filament infusion (crafting grid): one spool of plain filament + 1 to 4 of the same filler gives a
 * filled filament with the same amount left:
 * <ul>
 *   <li>any ingot ({@code printcraft:filament_metals}: vanilla and every mod's) - Metal-fill;</li>
 *   <li>any gem or mineral dust ({@code printcraft:filament_minerals}) - Gem-fill;</li>
 *   <li>carbon fibre ({@code printcraft:carbon_fibres}: ours, Tech Reborn's...) - PETG-CF;</li>
 *   <li>glow pigment ({@code printcraft:glow_pigments}: Glow Powder, glow ink...) - the same filament,
 *       any material and colour, made glow-in-the-dark.</li>
 * </ul>
 * The colour shifts towards the filler's (more filler, stronger tint) and the spool remembers which
 * filler it holds.
 */
public class FilamentInfusionRecipe extends CustomRecipe {
    public static final TagKey<Item> METALS = TagKey.create(Registries.ITEM, PrintCraft.id("filament_metals"));
    public static final TagKey<Item> MINERALS = TagKey.create(Registries.ITEM, PrintCraft.id("filament_minerals"));
    public static final TagKey<Item> CARBON = TagKey.create(Registries.ITEM, PrintCraft.id("carbon_fibres"));
    public static final TagKey<Item> GLOW_PIGMENTS = TagKey.create(Registries.ITEM, PrintCraft.id("glow_pigments"));

    public FilamentInfusionRecipe(CraftingBookCategory category) {
        super(category);
    }

    /** Which filled material an item makes, or null if it isn't a filler. */
    public static FilamentMaterial fillerType(ItemStack stack) {
        if (stack.is(CARBON)) {
            return FilamentMaterial.CARBON;
        }
        if (stack.is(METALS)) {
            return FilamentMaterial.METAL;
        }
        if (stack.is(MINERALS)) {
            return FilamentMaterial.MINERAL;
        }
        return null;
    }

    private record Parts(ItemStack spool, ItemStack filler, int fillers) {
    }

    private static boolean isGlowPigment(ItemStack stack) {
        return stack.is(GLOW_PIGMENTS);
    }

    private static Parts find(CraftingInput input) {
        ItemStack spool = ItemStack.EMPTY, filler = ItemStack.EMPTY;
        int fillers = 0;
        for (int i = 0; i < input.size(); i++) {
            ItemStack s = input.getItem(i);
            if (s.isEmpty()) {
                continue;
            }
            if (s.getItem() instanceof FilamentSpoolItem) {
                if (!spool.isEmpty() || !FilamentSpoolItem.isUsable(s)) {
                    return null; // one non-empty spool only
                }
                spool = s;
            } else if (fillerType(s) != null || isGlowPigment(s)) {
                if (!filler.isEmpty() && !ItemStack.isSameItem(filler, s)) {
                    return null; // all fillers must be the same item
                }
                filler = s;
                fillers++;
            } else {
                return null;
            }
        }
        if (spool.isEmpty() || filler.isEmpty() || fillers > 4) {
            return null;
        }
        FilamentSpoolItem sp = (FilamentSpoolItem) spool.getItem();
        if (isGlowPigment(filler)) {
            // any filament can be made glow-in-the-dark, but only once, and not the creative spools
            if (com.evoled.printcraft.common.Glow.glowSpool(spool) || FilamentSpoolItem.isInfinite(spool)) {
                return null;
            }
        } else if (sp.material().abrasive()) {
            return null; // fills go into plain filament only
        }
        return new Parts(spool, filler, fillers);
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return find(input) != null;
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        Parts p = find(input);
        if (p == null) {
            return ItemStack.EMPTY;
        }
        if (isGlowPigment(p.filler())) {
            // same filament, same amount, a little paler (the pigment is a pale green-white powder)
            ItemStack out = p.spool().copyWithCount(1);
            int base = FilamentSpoolItem.color(p.spool());
            double strength = 0.12 + 0.05 * (p.fillers() - 1);
            out.set(DataComponents.DYED_COLOR, new DyedItemColor(AdditiveColors.blend(base, 0xE6FFDC, strength), true));
            out.set(ModContent.GLOW, true);
            return out;
        }
        FilamentMaterial type = fillerType(p.filler());
        ItemStack out = new ItemStack(ModContent.SPOOLS.get(type));
        out.setDamageValue(Math.min(out.getMaxDamage() - 1, p.spool().getDamageValue()));
        FilamentSpoolItem.setMoisture(out, FilamentSpoolItem.moisture(p.spool()));
        String fillerId = BuiltInRegistries.ITEM.getKey(p.filler().getItem()).toString();
        int base = FilamentSpoolItem.color(p.spool());
        int tint = type == FilamentMaterial.CARBON ? 0x2B2B2E
                : AdditiveColors.of(fillerId, type == FilamentMaterial.METAL ? 0xA8ACB0 : 0xC8D0D0);
        double strength = (type == FilamentMaterial.CARBON ? 0.55 : 0.45) + 0.15 * (p.fillers() - 1);
        out.set(DataComponents.DYED_COLOR, new DyedItemColor(AdditiveColors.blend(base, tint, Math.min(0.95, strength)), true));
        out.set(ModContent.ADDITIVE, fillerId);
        if (com.evoled.printcraft.common.Glow.glowSpool(p.spool())) {
            out.set(ModContent.GLOW, true); // a glow filament keeps glowing when filled
        }
        return out;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModContent.INFUSION_SERIALIZER;
    }
}
