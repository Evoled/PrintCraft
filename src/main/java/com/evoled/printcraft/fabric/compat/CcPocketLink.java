package com.evoled.printcraft.fabric.compat;

import com.evoled.printcraft.PrintCraft;
import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.block.PrinterBlockEntity;
import com.evoled.printcraft.compat.cc.PrinterLinkUpgrade;
import dan200.computercraft.api.pocket.IPocketUpgrade;
import dan200.computercraft.api.upgrades.UpgradeData;
import dan200.computercraft.api.upgrades.UpgradeType;
import net.fabricmc.fabric.api.event.registry.RegistryEntryAddedCallback;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.Optional;

/**
 * Pocket computers and printers (only loaded with CC:Tweaked): registers the Printer Link pocket
 * upgrade type, and pairs a pocket computer docked in a printer's monitor, fitting the Printer Link if
 * it has no upgrade yet.
 */
public final class CcPocketLink {
    private static final ResourceLocation POCKET_UPGRADE_COMPONENT = ResourceLocation.fromNamespaceAndPath("computercraft", "pocket_upgrade");
    private static final ResourceKey<IPocketUpgrade> LINK_KEY = ResourceKey.create(IPocketUpgrade.REGISTRY, PrintCraft.id("printer_link"));

    private CcPocketLink() {
    }

    public static void register() {
        // CC creates its upgrade-type registry during its own start-up, which may come after ours
        ResourceLocation types = IPocketUpgrade.typeRegistry().location();
        Registry<?> existing = BuiltInRegistries.REGISTRY.get(types);
        if (existing != null) {
            registerType(existing);
        } else {
            RegistryEntryAddedCallback.event(BuiltInRegistries.REGISTRY).register((raw, id, registry) -> {
                if (id.equals(types)) {
                    registerType(registry);
                }
            });
        }
        PrinterBlockEntity.pocketPairer = CcPocketLink::pair;
    }

    @SuppressWarnings("unchecked")
    private static void registerType(Registry<?> registry) {
        Registry.register((Registry<UpgradeType<?>>) registry, PrintCraft.id("printer_link"), PrinterLinkUpgrade.TYPE);
    }

    @SuppressWarnings("unchecked")
    private static String pair(ItemStack pocket, net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos printer,
                               String printerName) {
        DataComponentType<UpgradeData<IPocketUpgrade>> type =
                (DataComponentType<UpgradeData<IPocketUpgrade>>) BuiltInRegistries.DATA_COMPONENT_TYPE.get(POCKET_UPGRADE_COMPONENT);
        if (type == null) {
            return null;
        }
        Optional<Holder.Reference<IPocketUpgrade>> link = level.registryAccess().registryOrThrow(IPocketUpgrade.REGISTRY).getHolder(LINK_KEY);
        if (link.isEmpty()) {
            PrintCraft.LOGGER.warn("PrintCraft's printer_link pocket upgrade is missing from the data packs");
            return null;
        }
        GlobalPos here = GlobalPos.of(level.dimension(), printer);
        UpgradeData<IPocketUpgrade> current = pocket.get(type);
        if (current != null && !(current.upgrade() instanceof PrinterLinkUpgrade)) {
            return "That pocket computer already has an upgrade - use a plain one, or craft one with a Printer Link";
        }
        if (current != null) {
            Optional<? extends GlobalPos> old = current.data().get(ModContent.PAIRED_PRINTER);
            if (old != null && old.isPresent() && old.get().equals(here)) {
                return null; // already paired with this printer
            }
        }
        DataComponentPatch data = DataComponentPatch.builder()
                .set(ModContent.PAIRED_PRINTER, here)
                .set(ModContent.PAIRED_NAME, printerName)
                .build();
        pocket.set(type, UpgradeData.of(link.get(), data));
        return "Pocket computer paired with " + printerName + " - run 'printcraft' on it";
    }
}
