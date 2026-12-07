package com.evoled.printcraft.fabric;

import com.evoled.printcraft.PrintCraft;
import com.evoled.printcraft.common.FilamentMaterial;
import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.PrinterTier;
import com.evoled.printcraft.common.net.UploadAssembler;
import com.evoled.printcraft.common.net.RemoteControlPayload;
import com.evoled.printcraft.common.net.UploadModelPayload;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;

/** Fabric entry point: registers the loader-agnostic content and wires up networking. */
public class PrintCraftFabric implements ModInitializer {
    private static final DyeColor[] SHOWCASE_COLORS = {
            DyeColor.WHITE, DyeColor.BLACK, DyeColor.RED, DyeColor.ORANGE, DyeColor.YELLOW,
            DyeColor.LIME, DyeColor.CYAN, DyeColor.BLUE, DyeColor.PURPLE, DyeColor.PINK
    };

    /**
     * Prismatic Shards turn up in hard-to-reach loot: ancient cities (deep dark) and end cities.
     * They can also be crafted around an Echo Shard, which itself only comes from ancient cities.
     */
    private static void addPrismaticShardLoot() {
        if (!com.evoled.printcraft.common.PrintCraftConfig.prismaticShardLoot) {
            return;
        }
        java.util.Map<net.minecraft.resources.ResourceKey<net.minecraft.world.level.storage.loot.LootTable>, Float> chances =
                java.util.Map.of(
                        net.minecraft.world.level.storage.loot.BuiltInLootTables.ANCIENT_CITY, 0.25f,
                        net.minecraft.world.level.storage.loot.BuiltInLootTables.END_CITY_TREASURE, 0.20f,
                        net.minecraft.world.level.storage.loot.BuiltInLootTables.BASTION_TREASURE, 0.15f,
                        net.minecraft.world.level.storage.loot.BuiltInLootTables.TRIAL_CHAMBERS_REWARD_OMINOUS_RARE, 0.30f);
        net.fabricmc.fabric.api.loot.v3.LootTableEvents.MODIFY.register((key, builder, source, registries) -> {
            Float chance = chances.get(key);
            if (chance == null || !source.isBuiltin()) {
                return;
            }
            builder.withPool(net.minecraft.world.level.storage.loot.LootPool.lootPool()
                    .setRolls(net.minecraft.world.level.storage.loot.providers.number.ConstantValue.exactly(1))
                    .when(net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition.randomChance(chance))
                    .add(net.minecraft.world.level.storage.loot.entries.LootItem.lootTableItem(ModContent.PRISMATIC_SHARD)));
        });
    }

    @Override
    public void onInitialize() {
        com.evoled.printcraft.common.PrintCraftConfig.load(net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir());
        PrintCraft.logBanner(net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer(PrintCraft.MOD_ID)
                .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse(""));
        // Light levels of PrintCraft blocks have changed between versions, and Minecraft never recomputes
        // light for blocks already in a world. Re-check our glowing machines once as their chunk loads.
        // ores generate in every Overworld biome alongside the vanilla ones
        for (String feature : new String[]{"ore_phosphor", "ore_rare_earth"}) {
            net.fabricmc.fabric.api.biome.v1.BiomeModifications.addFeature(
                    net.fabricmc.fabric.api.biome.v1.BiomeSelectors.foundInOverworld(),
                    net.minecraft.world.level.levelgen.GenerationStep.Decoration.UNDERGROUND_ORES,
                    net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.PLACED_FEATURE, PrintCraft.id(feature)));
        }
        // glow-in-the-dark prints lying on the ground charge in the light
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_WORLD_TICK.register(
                com.evoled.printcraft.common.Glow::tickItemEntities);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents.CHUNK_LOAD.register((level, chunk) -> {
            java.util.List<net.minecraft.core.BlockPos> glowing = new java.util.ArrayList<>();
            for (net.minecraft.world.level.block.entity.BlockEntity be : chunk.getBlockEntities().values()) {
                net.minecraft.world.level.block.state.BlockState st = be.getBlockState();
                if (st.getLightEmission() > 0 && PrintCraft.MOD_ID.equals(
                        net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getNamespace())) {
                    glowing.add(be.getBlockPos());
                }
            }
            if (!glowing.isEmpty()) {
                level.getServer().execute(() -> glowing.forEach(p -> level.getChunkSource().getLightEngine().checkBlock(p)));
            }
        });
        ModContent.init();
        addPrismaticShardLoot();

        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, PrintCraft.id("printed_model"), ModContent.PRINTED_MODEL);
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, PrintCraft.id("drive_files"), ModContent.DRIVE_FILES);
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, PrintCraft.id("floppy_names"), ModContent.FLOPPY_NAMES);
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, PrintCraft.id("drive_id"), ModContent.DRIVE_ID);
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, PrintCraft.id("paired_printer"), ModContent.PAIRED_PRINTER);
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, PrintCraft.id("paired_name"), ModContent.PAIRED_NAME);
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, PrintCraft.id("infinite"), ModContent.INFINITE);
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, PrintCraft.id("flashlight"), ModContent.FLASHLIGHT);
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, PrintCraft.id("glow"), ModContent.GLOW);
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, PrintCraft.id("glow_charge"), ModContent.GLOW_CHARGE);
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, PrintCraft.id("stored_energy"), ModContent.STORED_ENERGY);
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, PrintCraft.id("drive_index"), ModContent.DRIVE_INDEX);
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, PrintCraft.id("computer_id"), ModContent.COMPUTER_ID);
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, PrintCraft.id("replica_of"), ModContent.REPLICA_OF);
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, PrintCraft.id("additive"), ModContent.ADDITIVE);
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, PrintCraft.id("filament_infusion"), ModContent.INFUSION_SERIALIZER);
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, PrintCraft.id("moisture"), ModContent.MOISTURE);
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, PrintCraft.id("material"), ModContent.MATERIAL);
        ModContent.BLOCKS.forEach((name, block) -> Registry.register(BuiltInRegistries.BLOCK, PrintCraft.id(name), block));
        ModContent.ITEMS.forEach((name, item) -> Registry.register(BuiltInRegistries.ITEM, PrintCraft.id(name), item));
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, PrintCraft.id("printer"), ModContent.PRINTER_BE);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, PrintCraft.id("uv_lamp"), ModContent.UV_LAMP_BE);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, PrintCraft.id("ams"), ModContent.AMS_BE);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, PrintCraft.id("printed_model"), ModContent.PRINTED_MODEL_BE);
        Registry.register(BuiltInRegistries.MENU, PrintCraft.id("printer"), ModContent.PRINTER_MENU);
        Registry.register(BuiltInRegistries.MENU, PrintCraft.id("ams"), ModContent.AMS_MENU);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, PrintCraft.id("generator"), ModContent.GENERATOR_BE);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, PrintCraft.id("battery"), ModContent.BATTERY_BE);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, PrintCraft.id("solar_panel"), ModContent.SOLAR_BE);
        Registry.register(BuiltInRegistries.MENU, PrintCraft.id("generator"), ModContent.GENERATOR_MENU);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, PrintCraft.id("filament_dryer"), ModContent.DRYER_BE);
        Registry.register(BuiltInRegistries.MENU, PrintCraft.id("filament_dryer"), ModContent.DRYER_MENU);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, PrintCraft.id("grinder"), ModContent.GRINDER_BE);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, PrintCraft.id("filament_extruder"), ModContent.EXTRUDER_BE);
        Registry.register(BuiltInRegistries.MENU, PrintCraft.id("grinder"), ModContent.GRINDER_MENU);
        Registry.register(BuiltInRegistries.MENU, PrintCraft.id("filament_extruder"), ModContent.EXTRUDER_MENU);
        Registry.register(BuiltInRegistries.MENU, PrintCraft.id("slicer_workstation"), ModContent.WORKSTATION_MENU);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, PrintCraft.id("slicer_workstation"), ModContent.WORKSTATION_BE);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, PrintCraft.id("scanner_3d"), ModContent.SCANNER_BE);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, PrintCraft.id("scan_marker"), ModContent.SCAN_MARKER_BE);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, PrintCraft.id("area_scanner"), ModContent.AREA_SCANNER_BE);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, PrintCraft.id("printed_block"), ModContent.PRINTED_BLOCK_BE);
        Registry.register(BuiltInRegistries.MENU, PrintCraft.id("scanner_3d"), ModContent.SCANNER_MENU);
        Registry.register(BuiltInRegistries.MENU, PrintCraft.id("area_scanner"), ModContent.AREA_SCANNER_MENU);

        CreativeModeTab tab = FabricItemGroup.builder()
                .title(Component.translatable("itemGroup.printcraft"))
                .icon(() -> new ItemStack(ModContent.PRINTERS.get(PrinterTier.PRO)))
                .displayItems((params, output) -> {
                    for (PrinterTier tier : PrinterTier.values()) {
                        output.accept(ModContent.PRINTER_KITS.get(tier));
                    }
                    output.accept(ModContent.AMS_KIT);
                    for (PrinterTier tier : PrinterTier.values()) {
                        output.accept(ModContent.PRINTERS.get(tier));
                    }
                    output.accept(ModContent.AMS);
                    output.accept(ModContent.GENERATOR);
                    output.accept(ModContent.SOLAR_PANEL);
                    output.accept(ModContent.CABLE);
                    output.accept(ModContent.FLOOR_CABLE);
                    output.accept(ModContent.DRYER);
                    output.accept(ModContent.DRYER_QUAD);
                    output.accept(ModContent.WORKSTATION);
                    output.accept(ModContent.LAPTOP);
                    output.accept(ModContent.SCANNER);
                    output.accept(ModContent.SCAN_MARKER);
                    output.accept(ModContent.AREA_SCANNER);
                    output.accept(ModContent.ENTITY_UPGRADE);
                    output.accept(ModContent.EXPORT_MODULE);
                    output.accept(ModContent.GANTRY_MONITOR);
                    output.accept(ModContent.PRINTER_LINK);
                    output.accept(ModContent.PRINT_PHONE);
                    output.accept(ModContent.PRINT_ANTENNA);
                    output.accept(ModContent.GLUE_STICK);
                    output.accept(ModContent.GUIDE);
                    output.accept(ModContent.GANTRY_FOOT);
                    output.accept(ModContent.FLASH_DRIVE);
                    output.accept(ModContent.PRISMATIC_SHARD);
                    output.accept(ModContent.COLOR_MIXER);
                    output.accept(ModContent.GRINDER);
                    output.accept(ModContent.EXTRUDER);
                    output.accept(ModContent.PELLETS);
                    for (var nozzle : ModContent.NOZZLES.values()) {
                        output.accept(nozzle);
                    }
                    for (var nozzle : ModContent.HARDENED_NOZZLES.values()) {
                        output.accept(nozzle);
                    }
                    output.accept(ModContent.STEEL_BLEND);
                    output.accept(ModContent.CARBON_FIBRE);
                    output.accept(ModContent.HARDENED_STEEL_INGOT);
                    output.accept(ModContent.HOTEND);
                    output.accept(ModContent.REINFORCED_ALLOY);
                    output.accept(ModContent.PRINTED_FAN_DUCT);
                    output.accept(ModContent.PRINTED_GANTRY_BRACKET);
                    output.accept(ModContent.HIGH_FLOW_HOTEND);
                    output.accept(ModContent.GANTRY_HOTEND);
                    output.accept(ModContent.GANTRY_NOZZLE);
                    output.accept(ModContent.HARDENED_GANTRY_NOZZLE);
                    output.accept(ModContent.SCRAPER);
                    output.accept(ModContent.BATTERY);
                    output.accept(ModContent.CREATIVE_BATTERY);
                    // creative-only: one never-ending, any-colour spool of every material (white in the hand)
                    for (var spool : ModContent.SPOOLS.values()) {
                        output.accept(com.evoled.printcraft.common.item.FilamentSpoolItem.infinite(spool,
                                net.minecraft.world.item.DyeColor.WHITE.getTextureDiffuseColor() & 0xFFFFFF));
                    }
                    for (var plate : ModContent.PLATES.values()) {
                        output.accept(plate);
                    }
                    output.accept(ModContent.PLASTIC_SCRAP);
                    output.accept(ModContent.EMPTY_SPOOL);
                    for (FilamentMaterial m : FilamentMaterial.values()) {
                        output.accept(ModContent.SPOOLS.get(m));
                        for (DyeColor dye : SHOWCASE_COLORS) {
                            ItemStack s = new ItemStack(ModContent.SPOOLS.get(m));
                            s.set(DataComponents.DYED_COLOR, new DyedItemColor(dye.getTextureDiffuseColor() & 0xFFFFFF, true));
                            output.accept(s);
                        }
                    }
                    output.accept(ModContent.PRINTED_MODEL_ITEM);
                    // glow-in-the-dark and UV
                    output.accept(ModContent.UV_FLASHLIGHT);
                    output.accept(ModContent.UV_LAMP);
                    output.accept(ModContent.UV_LED);
                    output.accept(ModContent.GLOW_POWDER);
                    output.accept(ModContent.PHOSPHOR_CRYSTAL);
                    output.accept(ModContent.RAW_RARE_EARTH);
                    output.accept(ModContent.RARE_EARTH_INGOT);
                    output.accept(ModContent.PHOSPHOR_ORE);
                    output.accept(ModContent.DEEPSLATE_PHOSPHOR_ORE);
                    output.accept(ModContent.RARE_EARTH_ORE);
                    output.accept(ModContent.DEEPSLATE_RARE_EARTH_ORE);
                    for (com.evoled.printcraft.common.FilamentMaterial m : new com.evoled.printcraft.common.FilamentMaterial[]{
                            com.evoled.printcraft.common.FilamentMaterial.PLA, com.evoled.printcraft.common.FilamentMaterial.PETG}) {
                        net.minecraft.world.item.ItemStack glowSpool = new net.minecraft.world.item.ItemStack(ModContent.SPOOLS.get(m));
                        glowSpool.set(ModContent.GLOW, true);
                        output.accept(glowSpool);
                    }
                })
                .build();
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, PrintCraft.id("main"), tab);

        PayloadTypeRegistry.playC2S().register(UploadModelPayload.TYPE, UploadModelPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(UploadModelPayload.TYPE,
                (payload, context) -> context.server().execute(() -> UploadAssembler.handle(payload, context.player())));
        PayloadTypeRegistry.playC2S().register(RemoteControlPayload.TYPE, RemoteControlPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(com.evoled.printcraft.common.net.DeviceConfigPayload.TYPE,
                com.evoled.printcraft.common.net.DeviceConfigPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(com.evoled.printcraft.common.net.DeviceConfigPayload.TYPE,
                (payload, context) -> context.server().execute(
                        () -> com.evoled.printcraft.common.net.DeviceConfigPayload.handle(payload, context.player())));
        ServerPlayNetworking.registerGlobalReceiver(RemoteControlPayload.TYPE,
                (payload, context) -> context.server().execute(() -> RemoteControlPayload.handle(payload, context.player())));
        // Gantry Monitor control screen
        PayloadTypeRegistry.playC2S().register(com.evoled.printcraft.common.net.MonitorControlPayload.TYPE,
                com.evoled.printcraft.common.net.MonitorControlPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(com.evoled.printcraft.common.net.MonitorControlPayload.TYPE,
                (payload, context) -> context.server().execute(
                        () -> com.evoled.printcraft.common.net.MonitorControlPayload.handle(payload, context.player())));
        // PrintCraft Phone
        PayloadTypeRegistry.playC2S().register(com.evoled.printcraft.common.net.PhonePayloads.Action.TYPE,
                com.evoled.printcraft.common.net.PhonePayloads.Action.CODEC);
        PayloadTypeRegistry.playS2C().register(com.evoled.printcraft.common.net.PhonePayloads.Status.TYPE,
                com.evoled.printcraft.common.net.PhonePayloads.Status.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(com.evoled.printcraft.common.net.PhonePayloads.Action.TYPE,
                (payload, context) -> context.server().execute(() -> com.evoled.printcraft.common.net.PhonePayloads.handle(
                        payload, context.player(), ServerPlayNetworking::send)));
        // sneak + right-click with an item: Minecraft skips the block for that, so handle the monitor (and
        // mounting it) here
        net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (!player.isShiftKeyDown() || player.isSpectator()) {
                return net.minecraft.world.InteractionResult.PASS;
            }
            net.minecraft.world.item.ItemStack stack = player.getItemInHand(hand);
            net.minecraft.world.level.block.state.BlockState state = level.getBlockState(hit.getBlockPos());
            if (state.is(ModContent.GANTRY_FOOT) && hand == net.minecraft.world.InteractionHand.MAIN_HAND
                    && (stack.isEmpty() || stack.is(ModContent.GANTRY_FOOT.asItem()))) {
                // sneak + right-click a Gantry Foot: find the four feet and use them as the build zone
                com.evoled.printcraft.common.GantryZone.locate(level, hit.getBlockPos(), player);
                return net.minecraft.world.InteractionResult.SUCCESS;
            }
            if (state.getBlock() instanceof com.evoled.printcraft.common.block.GantryMonitorBlock) {
                return com.evoled.printcraft.common.block.GantryMonitorBlock.sneakUse(level, hit.getBlockPos(), state, player, stack,
                        hit.getLocation());
            }
            if (stack.is(ModContent.GANTRY_MONITOR)
                    && level.getBlockEntity(hit.getBlockPos()) instanceof com.evoled.printcraft.common.block.PrinterBlockEntity printer
                    && printer.tier().worldPrinter()) {
                if (!level.isClientSide) {
                    if (printer.attachGantryMonitor()) {
                        stack.consume(1, player);
                        level.playSound(null, hit.getBlockPos(), net.minecraft.sounds.SoundEvents.PISTON_EXTEND,
                                net.minecraft.sounds.SoundSource.BLOCKS, 0.8f, 1.2f);
                        player.displayClientMessage(net.minecraft.network.chat.Component.translatable("printcraft.gantry_monitor.mounted"), true);
                    } else {
                        player.displayClientMessage(net.minecraft.network.chat.Component.literal(printer.lastMessage()), true);
                    }
                }
                return net.minecraft.world.InteractionResult.SUCCESS;
            }
            return net.minecraft.world.InteractionResult.PASS;
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> UploadAssembler.forget(handler.getPlayer().getUUID()));

        if (FabricLoader.getInstance().isModLoaded("team_reborn_energy")) {
            com.evoled.printcraft.fabric.compat.TrEnergyCompat.register();
            PrintCraft.LOGGER.info("Team Reborn Energy found - printers accept power from other mods");
        }
        if (FabricLoader.getInstance().isModLoaded("computercraft")) {
            com.evoled.printcraft.fabric.compat.CcCompat.register();
            com.evoled.printcraft.fabric.compat.CcFloppy.register();
            PrintCraft.LOGGER.info("CC:Tweaked found - printer peripheral enabled");
        }
    }
}
