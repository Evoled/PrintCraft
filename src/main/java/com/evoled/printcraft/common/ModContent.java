package com.evoled.printcraft.common;

import com.evoled.printcraft.common.block.ScannerBlockEntity;
import com.evoled.printcraft.common.block.ScannerBlocks;
import com.evoled.printcraft.common.block.WorkstationBlockEntity;
import com.evoled.printcraft.common.item.FlashDriveItem;

import com.evoled.printcraft.common.block.AmsBlock;
import com.evoled.printcraft.common.block.AmsBlockEntity;
import com.evoled.printcraft.common.block.CableBlock;
import com.evoled.printcraft.common.block.ExtruderBlockEntity;
import com.evoled.printcraft.common.block.GrinderBlockEntity;
import com.evoled.printcraft.common.block.RecyclerBlocks;
import com.evoled.printcraft.common.block.WorkstationBlock;
import com.evoled.printcraft.common.menu.MachineMenus;
import com.evoled.printcraft.common.menu.WorkstationMenu;
import com.evoled.printcraft.common.block.DryerBlock;
import com.evoled.printcraft.common.block.DryerBlockEntity;
import com.evoled.printcraft.common.menu.DryerMenu;
import com.evoled.printcraft.common.block.GeneratorBlock;
import com.evoled.printcraft.common.block.GeneratorBlockEntity;
import com.evoled.printcraft.common.block.SolarPanelBlock;
import com.evoled.printcraft.common.block.SolarPanelBlockEntity;
import com.evoled.printcraft.common.item.BedPlateItem;
import com.evoled.printcraft.common.item.HotendItem;
import com.evoled.printcraft.common.item.PlasticItem;
import com.evoled.printcraft.common.menu.GeneratorMenu;
import com.mojang.serialization.Codec;
import net.minecraft.network.codec.ByteBufCodecs;
import com.evoled.printcraft.common.block.PrintedModelBlock;
import com.evoled.printcraft.common.block.PrintedModelBlockEntity;
import com.evoled.printcraft.common.block.PrinterBlock;
import com.evoled.printcraft.common.block.PrinterBlockEntity;
import com.evoled.printcraft.common.component.PrintedModelData;
import com.evoled.printcraft.common.item.FilamentSpoolItem;
import com.evoled.printcraft.common.item.KitItem;
import com.evoled.printcraft.common.item.NozzleItem;
import com.evoled.printcraft.common.item.PrintedModelItem;
import com.evoled.printcraft.common.menu.AmsMenu;
import com.evoled.printcraft.common.menu.PrinterMenu;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Every game object the mod adds, created eagerly. The loader layer (fabric package) registers them
 * under the names in the maps below. A NeoForge port would wrap these in DeferredRegister suppliers.
 */
public final class ModContent {
    private ModContent() {
    }

    public static final Map<String, Block> BLOCKS = new LinkedHashMap<>();
    public static final Map<String, Item> ITEMS = new LinkedHashMap<>();

    // ------------------------------------------------------------------ components
    public static final DataComponentType<PrintedModelData> PRINTED_MODEL = DataComponentType.<PrintedModelData>builder()
            .persistent(PrintedModelData.CODEC)
            .networkSynchronized(PrintedModelData.STREAM_CODEC)
            .build();

    /** Item a replica copies (registry id). */
    public static final DataComponentType<String> REPLICA_OF = DataComponentType.<String>builder()
            .persistent(com.mojang.serialization.Codec.STRING)
            .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8)
            .build();

    /** Filler in a filled filament spool (registry id of the ingot / gem / fibre). */
    public static final DataComponentType<String> ADDITIVE = DataComponentType.<String>builder()
            .persistent(com.mojang.serialization.Codec.STRING)
            .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8)
            .build();

    public static final net.minecraft.world.item.crafting.RecipeSerializer<com.evoled.printcraft.common.recipe.FilamentInfusionRecipe>
            INFUSION_SERIALIZER = new net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer<>(
            com.evoled.printcraft.common.recipe.FilamentInfusionRecipe::new);

    /** Files on a Flash Drive, or kept by a computer block when it is broken. */
    public static final DataComponentType<java.util.List<PrintedModelData>> DRIVE_FILES =
            DataComponentType.<java.util.List<PrintedModelData>>builder()
                    .persistent(PrintedModelData.CODEC.listOf())
                    .networkSynchronized(PrintedModelData.STREAM_CODEC.apply(net.minecraft.network.codec.ByteBufCodecs.list()))
                    .build();

    /** Glow-in-the-dark filament (spools infused with glow powder). */
    public static final DataComponentType<Boolean> GLOW = DataComponentType.<Boolean>builder()
            .persistent(com.mojang.serialization.Codec.BOOL).networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.BOOL)
            .build();
    /** How charged a glow-in-the-dark print item is, and since when. */
    public static final DataComponentType<com.evoled.printcraft.common.component.GlowCharge> GLOW_CHARGE =
            DataComponentType.<com.evoled.printcraft.common.component.GlowCharge>builder()
                    .persistent(com.evoled.printcraft.common.component.GlowCharge.CODEC)
                    .networkSynchronized(com.evoled.printcraft.common.component.GlowCharge.STREAM_CODEC)
                    .build();

    /** The PrintCraft Phone's flashlight is on (toggled with the swap-hands key while holding it). */
    public static final DataComponentType<Boolean> FLASHLIGHT = DataComponentType.<Boolean>builder()
            .persistent(com.mojang.serialization.Codec.BOOL).networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.BOOL)
            .build();

    /** Creative-only spools that never run out (and never get wet). */
    public static final DataComponentType<Boolean> INFINITE = DataComponentType.<Boolean>builder()
            .persistent(com.mojang.serialization.Codec.BOOL).networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.BOOL)
            .build();

    /** Energy kept in a broken Battery's item. */
    public static final DataComponentType<Long> STORED_ENERGY = DataComponentType.<Long>builder()
            .persistent(com.mojang.serialization.Codec.LONG).networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_LONG)
            .build();

    /** A Flash Drive's number: its files live in saves/<world>/printcraft/drives/<id>/. */
    public static final DataComponentType<Integer> DRIVE_ID = DataComponentType.<Integer>builder()
            .persistent(com.mojang.serialization.Codec.INT).networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_INT)
            .build();

    /** The printer a pocket computer's Printer Link is paired with (kept in the pocket upgrade's data). */
    public static final DataComponentType<net.minecraft.core.GlobalPos> PAIRED_PRINTER = DataComponentType.<net.minecraft.core.GlobalPos>builder()
            .persistent(net.minecraft.core.GlobalPos.CODEC).networkSynchronized(net.minecraft.core.GlobalPos.STREAM_CODEC)
            .build();
    /** The paired printer's name, as it was when paired. */
    public static final DataComponentType<String> PAIRED_NAME = DataComponentType.<String>builder()
            .persistent(com.mojang.serialization.Codec.STRING).networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8)
            .build();

    /** Names of the files on a Flash Drive (kept on the item for its tooltip and the XL monitor). */
    public static final DataComponentType<java.util.List<String>> DRIVE_INDEX =
            DataComponentType.<java.util.List<String>>builder()
                    .persistent(com.mojang.serialization.Codec.STRING.listOf())
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8
                            .apply(net.minecraft.network.codec.ByteBufCodecs.list()))
                    .build();

    /** A computer's storage number (printcraft/computers/<id>/), kept on its item when it's broken. */
    public static final DataComponentType<Integer> COMPUTER_ID = DataComponentType.<Integer>builder()
            .persistent(com.mojang.serialization.Codec.INT).networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_INT)
            .build();

    /** Names of the G-code files on a floppy sitting in a Delta XL monitor port (for its file list). */
    public static final DataComponentType<java.util.List<String>> FLOPPY_NAMES =
            DataComponentType.<java.util.List<String>>builder()
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8
                            .apply(net.minecraft.network.codec.ByteBufCodecs.list()))
                    .build();

    /** Filament moisture in tenths of a percent. */
    public static final DataComponentType<Integer> MOISTURE = DataComponentType.<Integer>builder()
            .persistent(Codec.intRange(0, 1000))
            .networkSynchronized(ByteBufCodecs.VAR_INT)
            .build();

    /** Filament material ordinal on scrap and pellets. */
    public static final DataComponentType<Integer> MATERIAL = DataComponentType.<Integer>builder()
            .persistent(Codec.intRange(0, 15))
            .networkSynchronized(ByteBufCodecs.VAR_INT)
            .build();

    // ------------------------------------------------------------------ blocks
    public static final EnumMap<PrinterTier, PrinterBlock> PRINTERS = new EnumMap<>(PrinterTier.class);

    static {
        for (PrinterTier tier : PrinterTier.values()) {
            PrinterBlock block = new PrinterBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(3.5f, 6.0f)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.METAL)
                    .noOcclusion()
                    // the screen glows a little on standby and more while the printer works
                    .lightLevel(st -> st.getValue(PrinterBlock.LIT) ? 10 : 5), tier);
            PRINTERS.put(tier, block);
            BLOCKS.put(tier.id() + "_printer", block);
        }
    }

    /** Invisible frame blocks a Delta printer reserves around and above its controller. */
    public static final com.evoled.printcraft.common.block.PrinterFrameBlock PRINTER_FRAME = block("printer_frame",
            new com.evoled.printcraft.common.block.PrinterFrameBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).strength(3.5f, 6.0f).sound(SoundType.METAL).noOcclusion()
                    .noLootTable().pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK).isViewBlocking((st, l, p) -> false).isSuffocating((st, l, p) -> false)));

    /** Battery bank (craftable) and the creative-only bottomless one. */
    public static final com.evoled.printcraft.common.block.BatteryBlock BATTERY = block("battery",
            new com.evoled.printcraft.common.block.BatteryBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
                    .strength(2.5f, 6.0f).requiresCorrectToolForDrops().sound(SoundType.METAL), false));
    public static final com.evoled.printcraft.common.block.BatteryBlock CREATIVE_BATTERY = block("creative_battery",
            new com.evoled.printcraft.common.block.BatteryBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PURPLE)
                    .strength(-1.0f, 3600000.0f).sound(SoundType.METAL).noLootTable(), true));

    public static final AmsBlock AMS = block("ams", new AmsBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_GRAY)
            .strength(3.0f, 6.0f)
            .requiresCorrectToolForDrops()
            .sound(SoundType.METAL)
            .noOcclusion()));

    public static final PrintedModelBlock PRINTED_MODEL_BLOCK = block("printed_model", new PrintedModelBlock(
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.SNOW)
                    .strength(0.6f)
                    .sound(SoundType.STONE)
                    .noOcclusion()
                    .dynamicShape()
                    .lightLevel(st -> Glow.LIGHT[st.getValue(Glow.GLOW)])));

    public static final GeneratorBlock GENERATOR = block("generator", new GeneratorBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.METAL)
            .strength(3.0f, 6.0f)
            .requiresCorrectToolForDrops()
            .sound(SoundType.METAL)
            .lightLevel(state -> state.getValue(GeneratorBlock.LIT) ? 10 : 0)));

    public static final SolarPanelBlock SOLAR_PANEL = block("solar_panel", new SolarPanelBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_BLUE)
            .strength(1.5f, 3.0f)
            .sound(SoundType.GLASS)
            .noOcclusion()));

    public static final CableBlock CABLE = block("power_cable", new CableBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_BLACK)
            .strength(0.3f)
            .sound(SoundType.WOOL)
            .noOcclusion()));
    /** Loose cable bundle that lies on the floor; joins the same power network as the boxed cable. */
    public static final com.evoled.printcraft.common.block.FloorCableBlock FLOOR_CABLE = block("floor_cable",
            new com.evoled.printcraft.common.block.FloorCableBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK).strength(0.5f).sound(SoundType.WOOL).noOcclusion()
                    .pushReaction(net.minecraft.world.level.material.PushReaction.DESTROY)));

    public static final DryerBlock DRYER = block("filament_dryer", new DryerBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_LIGHT_GRAY)
            .strength(2.0f, 4.0f)
            .sound(SoundType.METAL)
            .noOcclusion(), 1));

    public static final DryerBlock DRYER_QUAD = block("filament_dryer_quad", new DryerBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_LIGHT_GRAY)
            .strength(3.0f, 6.0f)
            .requiresCorrectToolForDrops()
            .sound(SoundType.METAL), 4));

    public static final RecyclerBlocks.Grinder GRINDER = block("grinder", new RecyclerBlocks.Grinder(BlockBehaviour.Properties.of()
            .mapColor(MapColor.METAL).strength(3.0f, 6.0f).requiresCorrectToolForDrops().sound(SoundType.METAL)));

    public static final RecyclerBlocks.Extruder EXTRUDER = block("filament_extruder", new RecyclerBlocks.Extruder(
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.0f, 6.0f).requiresCorrectToolForDrops()
                    .sound(SoundType.METAL)));

    public static final WorkstationBlock WORKSTATION = block("slicer_workstation", new WorkstationBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(1.5f).sound(SoundType.METAL)
                    .noOcclusion().lightLevel(s -> 8), false));

    public static final WorkstationBlock LAPTOP = block("laptop", new WorkstationBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY).strength(1.0f).sound(SoundType.METAL)
                    .noOcclusion().lightLevel(s -> 6), true));

    public static final ScannerBlocks.Scanner SCANNER = block("scanner_3d", new ScannerBlocks.Scanner(
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_LIGHT_GRAY).strength(3.0f, 6.0f)
                    .requiresCorrectToolForDrops().sound(SoundType.METAL).noOcclusion()
                    .lightLevel(s -> s.getValue(com.evoled.printcraft.common.block.MachineBlock.LIT) ? 7 : 0)));

    /** Full-size printed plastic, laid by the Large-Format Printer. */
    public static final com.evoled.printcraft.common.block.PrintedBlock PRINTED_BLOCK = block("printed_block",
            new com.evoled.printcraft.common.block.PrintedBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.SNOW).strength(1.0f, 3.0f).sound(SoundType.BAMBOO_WOOD)
                    .lightLevel(st -> Glow.LIGHT[st.getValue(Glow.GLOW)])));
    /** Corner foot of the Large-Format Printer's gantry (4 make the multiblock). */
    public static final Block GANTRY_FOOT = block("gantry_foot", new Block(BlockBehaviour.Properties.of()
            .mapColor(MapColor.METAL).strength(3.0f, 6.0f).requiresCorrectToolForDrops().sound(SoundType.METAL)
            .noOcclusion()));

    /** Large-area lidar scanner, linked to two Scan Markers. */
    public static final ScannerBlocks.AreaScanner AREA_SCANNER = block("area_scanner", new ScannerBlocks.AreaScanner(
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_LIGHT_GRAY).strength(3.0f, 6.0f)
                    .requiresCorrectToolForDrops().sound(SoundType.METAL).noOcclusion()
                    .lightLevel(st -> st.getValue(com.evoled.printcraft.common.block.MachineBlock.LIT) ? 9 : 2)));

    public static final com.evoled.printcraft.common.block.ScanMarkerBlock SCAN_MARKER = block("scan_marker",
            new com.evoled.printcraft.common.block.ScanMarkerBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_RED).strength(0.5f).sound(SoundType.METAL).noOcclusion()));

    /** The Gantry Monitor standing above a Large-Format controller (placed by mounting the monitor item). */
    public static final com.evoled.printcraft.common.block.GantryMonitorBlock GANTRY_MONITOR_BLOCK = block("gantry_monitor_block",
            new com.evoled.printcraft.common.block.GantryMonitorBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK).strength(1.5f, 6.0f).sound(SoundType.METAL).noOcclusion().noLootTable()
                    .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)
                    .lightLevel(s -> 9)));

    // ------------------------------------------------------------------ ores and UV
    /** Phosphor ore: gives Phosphor Crystals (ground into glow powder). Faintly luminous, like the crystal. */
    public static final Block PHOSPHOR_ORE = block("phosphor_ore", new net.minecraft.world.level.block.DropExperienceBlock(
            net.minecraft.util.valueproviders.UniformInt.of(2, 5), BlockBehaviour.Properties.of().mapColor(MapColor.STONE)
            .instrument(net.minecraft.world.level.block.state.properties.NoteBlockInstrument.BASEDRUM)
            .requiresCorrectToolForDrops().strength(3.0f, 3.0f).lightLevel(s -> 3)));
    public static final Block DEEPSLATE_PHOSPHOR_ORE = block("deepslate_phosphor_ore", new net.minecraft.world.level.block.DropExperienceBlock(
            net.minecraft.util.valueproviders.UniformInt.of(2, 5), BlockBehaviour.Properties.of().mapColor(MapColor.DEEPSLATE)
            .instrument(net.minecraft.world.level.block.state.properties.NoteBlockInstrument.BASEDRUM)
            .requiresCorrectToolForDrops().strength(4.5f, 3.0f).sound(SoundType.DEEPSLATE).lightLevel(s -> 3)));
    /** Rare-earth ore: Raw Rare Earth, smelted into ingots for UV LEDs and magnets. Deeper and rarer. */
    public static final Block RARE_EARTH_ORE = block("rare_earth_ore", new net.minecraft.world.level.block.DropExperienceBlock(
            net.minecraft.util.valueproviders.ConstantInt.of(0), BlockBehaviour.Properties.of().mapColor(MapColor.STONE)
            .instrument(net.minecraft.world.level.block.state.properties.NoteBlockInstrument.BASEDRUM)
            .requiresCorrectToolForDrops().strength(3.0f, 3.0f)));
    public static final Block DEEPSLATE_RARE_EARTH_ORE = block("deepslate_rare_earth_ore", new net.minecraft.world.level.block.DropExperienceBlock(
            net.minecraft.util.valueproviders.ConstantInt.of(0), BlockBehaviour.Properties.of().mapColor(MapColor.DEEPSLATE)
            .instrument(net.minecraft.world.level.block.state.properties.NoteBlockInstrument.BASEDRUM)
            .requiresCorrectToolForDrops().strength(4.5f, 3.0f).sound(SoundType.DEEPSLATE)));
    /** UV Lamp: a blacklight that charges glow-in-the-dark prints. */
    public static final com.evoled.printcraft.common.block.UvLampBlock UV_LAMP = block("uv_lamp",
            new com.evoled.printcraft.common.block.UvLampBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PURPLE)
                    .strength(0.8f).sound(SoundType.GLASS).noOcclusion()
                    .lightLevel(st -> st.getValue(com.evoled.printcraft.common.block.UvLampBlock.LIT) ? 9 : 0)));

    // ------------------------------------------------------------------ items
    static {
        for (Map.Entry<String, Block> e : new LinkedHashMap<>(BLOCKS).entrySet()) {
            if (e.getValue() != PRINTED_MODEL_BLOCK && e.getValue() != PRINTER_FRAME && e.getValue() != GANTRY_MONITOR_BLOCK) {
                ITEMS.put(e.getKey(), new BlockItem(e.getValue(), new Item.Properties()));
            }
        }
    }

    public static final Item PHOSPHOR_CRYSTAL = item("phosphor_crystal", new Item(new Item.Properties()));
    /** Glow pigment for filament infusion (strontium-aluminate style, ground from phosphor). */
    public static final Item GLOW_POWDER = item("glow_powder", new Item(new Item.Properties()));
    public static final Item RAW_RARE_EARTH = item("raw_rare_earth", new Item(new Item.Properties()));
    public static final Item RARE_EARTH_INGOT = item("rare_earth_ingot", new Item(new Item.Properties()));
    /** Ultraviolet LED: the light source in UV lamps and flashlights. */
    public static final Item UV_LED = item("uv_led", new Item(new Item.Properties()));
    public static final com.evoled.printcraft.common.item.UvFlashlightItem UV_FLASHLIGHT = item("uv_flashlight",
            new com.evoled.printcraft.common.item.UvFlashlightItem(new Item.Properties().stacksTo(1)));

    public static final PrintedModelItem PRINTED_MODEL_ITEM = item("printed_model",
            new PrintedModelItem(PRINTED_MODEL_BLOCK, new Item.Properties().stacksTo(16)));

    public static final com.evoled.printcraft.common.item.ReplicaItem REPLICA = item("replica",
            new com.evoled.printcraft.common.item.ReplicaItem(new Item.Properties().stacksTo(1)));
    /** Carbonised string: the carbon-fibre filler (other mods' carbon fibre works too). */
    public static final Item CARBON_FIBRE = item("carbon_fibre", new Item(new Item.Properties()));

    /** Lets the desktop 3D Scanner scan mobs and players. */
    public static final Item ENTITY_UPGRADE = item("entity_scan_upgrade", new Item(new Item.Properties().stacksTo(16)));
    public static final Item EXPORT_MODULE = item("export_module",
            new com.evoled.printcraft.common.item.ExportModuleItem(new Item.Properties().stacksTo(16)));
    /** Glue stick for the bed: better first-layer adhesion for a few prints. */
    public static final Item GLUE_STICK = item("glue_stick", new Item(new Item.Properties().durability(24)));
    /** The PrintCraft Manual. */
    public static final com.evoled.printcraft.common.item.GuideBookItem GUIDE = item("guide_book",
            new com.evoled.printcraft.common.item.GuideBookItem(new Item.Properties().stacksTo(1)));

    public static final com.evoled.printcraft.common.item.ScraperItem SCRAPER = item("plate_scraper",
            new com.evoled.printcraft.common.item.ScraperItem(new Item.Properties().durability(250)));

    public static final FlashDriveItem FLASH_DRIVE = item("flash_drive", new FlashDriveItem(new Item.Properties().stacksTo(1)));
    public static final com.evoled.printcraft.common.item.PrismaticShardItem PRISMATIC_SHARD = item("prismatic_shard",
            new com.evoled.printcraft.common.item.PrismaticShardItem(new Item.Properties().rarity(net.minecraft.world.item.Rarity.RARE)));
    public static final com.evoled.printcraft.common.item.ColorMixerItem COLOR_MIXER = item("color_mixer",
            new com.evoled.printcraft.common.item.ColorMixerItem(new Item.Properties().stacksTo(1)
                    .rarity(net.minecraft.world.item.Rarity.UNCOMMON)));

    public static final Item EMPTY_SPOOL = item("empty_spool", new Item(new Item.Properties().stacksTo(16)));

    public static final PlasticItem PLASTIC_SCRAP = item("plastic_scrap", new PlasticItem(new Item.Properties()));
    public static final PlasticItem PELLETS = item("plastic_pellets", new PlasticItem(new Item.Properties()));

    public static final HotendItem HOTEND = item("hotend",
            new HotendItem(new Item.Properties().durability(HotendItem.LIFE_SECONDS)));

    public static final EnumMap<BedPlateItem.Type, BedPlateItem> PLATES = new EnumMap<>(BedPlateItem.Type.class);

    static {
        for (BedPlateItem.Type type : BedPlateItem.Type.values()) {
            BedPlateItem plate = new BedPlateItem(type, new Item.Properties().durability(type.durability));
            PLATES.put(type, plate);
            ITEMS.put(type.id, plate);
        }
    }

    public static final EnumMap<FilamentMaterial, FilamentSpoolItem> SPOOLS = new EnumMap<>(FilamentMaterial.class);

    static {
        for (FilamentMaterial m : FilamentMaterial.values()) {
            FilamentSpoolItem spool = new FilamentSpoolItem(m, new Item.Properties().durability(FilamentSpoolItem.SPOOL_GRAMS));
            SPOOLS.put(m, spool);
            ITEMS.put(m.id() + "_spool", spool);
        }
    }

    public static final EnumMap<NozzleItem.Size, NozzleItem> NOZZLES = new EnumMap<>(NozzleItem.Size.class);

    static {
        for (NozzleItem.Size size : NozzleItem.Size.values()) {
            NozzleItem nozzle = new NozzleItem(size, new Item.Properties().durability(size.durability));
            NOZZLES.put(size, nozzle);
            ITEMS.put("nozzle_" + size.id, nozzle);
        }
    }

    /** Hardened steel versions: last {@link NozzleItem#HARDENED_LIFE}x longer. */
    public static final EnumMap<NozzleItem.Size, NozzleItem> HARDENED_NOZZLES = new EnumMap<>(NozzleItem.Size.class);

    static {
        for (NozzleItem.Size size : NozzleItem.Size.values()) {
            NozzleItem nozzle = new NozzleItem(size, true,
                    new Item.Properties().durability(size.durability * NozzleItem.HARDENED_LIFE));
            HARDENED_NOZZLES.put(size, nozzle);
            ITEMS.put("hardened_nozzle_" + size.id, nozzle);
        }
    }

    /** Delta XL hot end. */
    public static final HotendItem HIGH_FLOW_HOTEND = item("high_flow_hotend",
            new HotendItem(HotendItem.Kind.HIGH_FLOW, new Item.Properties().durability(HotendItem.LIFE_SECONDS * 2)));
    /** Large-Format gantry hot end. */
    public static final HotendItem GANTRY_HOTEND = item("gantry_hotend",
            new HotendItem(HotendItem.Kind.GANTRY, new Item.Properties().durability(HotendItem.LIFE_SECONDS * 3)));
    public static final com.evoled.printcraft.common.item.GantryNozzleItem GANTRY_NOZZLE = item("gantry_nozzle",
            new com.evoled.printcraft.common.item.GantryNozzleItem(false,
                    new Item.Properties().durability(com.evoled.printcraft.common.item.GantryNozzleItem.BLOCKS)));
    public static final com.evoled.printcraft.common.item.GantryNozzleItem HARDENED_GANTRY_NOZZLE = item("hardened_gantry_nozzle",
            new com.evoled.printcraft.common.item.GantryNozzleItem(true, new Item.Properties()
                    .durability(com.evoled.printcraft.common.item.GantryNozzleItem.BLOCKS * NozzleItem.HARDENED_LIFE)));
    /** Printed parts (print their part file in ABS, PETG or Carbon). */
    public static final com.evoled.printcraft.common.item.PrintedPartItem PRINTED_FAN_DUCT = item("printed_fan_duct",
            new com.evoled.printcraft.common.item.PrintedPartItem("Part - Fan Duct", new Item.Properties().stacksTo(16)));
    public static final com.evoled.printcraft.common.item.PrintedPartItem PRINTED_GANTRY_BRACKET = item("printed_gantry_bracket",
            new com.evoled.printcraft.common.item.PrintedPartItem("Part - Gantry Bracket", new Item.Properties().stacksTo(16)));
    /** Hardened steel and netherite, folded together: the big hot ends' heater blocks. */
    public static final Item REINFORCED_ALLOY = item("reinforced_alloy", new Item(new Item.Properties().fireResistant()));

    /** Mounts on a Large-Format printer: USB / floppy ports and a pocket computer dock. */
    public static final Item GANTRY_MONITOR = item("gantry_monitor", new Item(new Item.Properties().stacksTo(1)) {
        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, java.util.List<net.minecraft.network.chat.Component> tooltip,
                                    net.minecraft.world.item.TooltipFlag flag) {
            tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.printcraft.gantry_monitor")
                    .withStyle(net.minecraft.ChatFormatting.GRAY));
            tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.printcraft.gantry_monitor2")
                    .withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        }
    });
    /** A printer remote that needs no other mods: dock it in a printer's monitor, then use it anywhere. */
    public static final com.evoled.printcraft.common.item.PrintPhoneItem PRINT_PHONE = item("print_phone",
            irisPresent() ? com.evoled.printcraft.compat.iris.IrisCompat.phone(new Item.Properties().stacksTo(1))
                    : new com.evoled.printcraft.common.item.PrintPhoneItem(new Item.Properties().stacksTo(1)));

    /**
     * Iris (Fabric) or Oculus (NeoForge) is installed. Checked by class rather than mod id so it works on
     * both loaders; nothing is loaded or initialised by the check.
     */
    private static boolean irisPresent() {
        try {
            Class.forName("net.irisshaders.iris.api.v0.item.IrisItemLightProvider", false, ModContent.class.getClassLoader());
            com.evoled.printcraft.PrintCraft.LOGGER.info("Iris/Oculus found - the PrintCraft Phone lights up its holder with shaders");
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }
    /** Fits on a Gantry Monitor when CC:Tweaked isn't around: lights up the side screen and takes phone notes. */
    public static final Item PRINT_ANTENNA = item("print_antenna", new Item(new Item.Properties().stacksTo(16)) {
        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, java.util.List<net.minecraft.network.chat.Component> tooltip,
                                    net.minecraft.world.item.TooltipFlag flag) {
            tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.printcraft.print_antenna")
                    .withStyle(net.minecraft.ChatFormatting.GRAY));
        }
    });
    /** Crafted into a CC pocket computer (or added by docking one): lets it control a paired printer. */
    public static final Item PRINTER_LINK = item("printer_link", new Item(new Item.Properties().stacksTo(16)) {
        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, java.util.List<net.minecraft.network.chat.Component> tooltip,
                                    net.minecraft.world.item.TooltipFlag flag) {
            tooltip.add(net.minecraft.network.chat.Component.translatable("tooltip.printcraft.printer_link")
                    .withStyle(net.minecraft.ChatFormatting.GRAY));
        }
    });

    /** A finished Large-Format build, packed up to be placed anywhere. */
    public static final com.evoled.printcraft.common.item.PrintedStructureItem PRINTED_STRUCTURE = item("printed_structure",
            new com.evoled.printcraft.common.item.PrintedStructureItem(new Item.Properties().stacksTo(1)));

    /** Iron and coal ground together; smelt it in a blast furnace to get Hardened Steel. */
    public static final Item STEEL_BLEND = item("steel_blend", new Item(new Item.Properties()));
    public static final Item HARDENED_STEEL_INGOT = item("hardened_steel_ingot", new Item(new Item.Properties()));

    // ------------------------------------------------------------------ kits ("ordered" printers)
    public static final EnumMap<PrinterTier, KitItem> PRINTER_KITS = new EnumMap<>(PrinterTier.class);

    static {
        for (PrinterTier tier : PrinterTier.values()) {
            KitItem kit = new KitItem(() -> kitContents(tier), new Item.Properties().stacksTo(1));
            PRINTER_KITS.put(tier, kit);
            ITEMS.put(tier.id() + "_printer_kit", kit);
        }
    }

    public static final KitItem AMS_KIT = item("ams_kit", new KitItem(() -> List.of(
            new ItemStack(AMS),
            spool(FilamentMaterial.PLA, DyeColor.RED),
            spool(FilamentMaterial.PLA, DyeColor.YELLOW),
            spool(FilamentMaterial.PLA, DyeColor.BLUE),
            spool(FilamentMaterial.PLA, DyeColor.WHITE)
    ), new Item.Properties().stacksTo(1)));

    private static List<ItemStack> kitContents(PrinterTier tier) {
        ItemStack printer = new ItemStack(PRINTERS.get(tier));
        return switch (tier) {
            case BASIC -> List.of(printer,
                    new ItemStack(NOZZLES.get(NozzleItem.Size.MM_0_4)),
                    new ItemStack(HOTEND),
                    new ItemStack(PLATES.get(BedPlateItem.Type.COOL_PLATE)),
                    spool(FilamentMaterial.PLA, null),
                    new ItemStack(SOLAR_PANEL, 2));
            case PRO -> List.of(printer,
                    new ItemStack(NOZZLES.get(NozzleItem.Size.MM_0_4)),
                    new ItemStack(NOZZLES.get(NozzleItem.Size.MM_0_2)),
                    spool(FilamentMaterial.PLA, DyeColor.WHITE),
                    spool(FilamentMaterial.PLA, DyeColor.BLACK),
                    spool(FilamentMaterial.PETG, null),
                    new ItemStack(HOTEND),
                    new ItemStack(PLATES.get(BedPlateItem.Type.TEXTURED_PEI)),
                    new ItemStack(GENERATOR),
                    new ItemStack(Items.COAL, 16));
            case INDUSTRIAL -> List.of(printer,
                    new ItemStack(NOZZLES.get(NozzleItem.Size.MM_0_2)),
                    new ItemStack(NOZZLES.get(NozzleItem.Size.MM_0_4)),
                    new ItemStack(NOZZLES.get(NozzleItem.Size.MM_0_6)),
                    spool(FilamentMaterial.ABS, null),
                    spool(FilamentMaterial.PETG, DyeColor.ORANGE),
                    spool(FilamentMaterial.PLA, DyeColor.LIGHT_GRAY),
                    new ItemStack(HOTEND),
                    new ItemStack(PLATES.get(BedPlateItem.Type.ENGINEERING)),
                    new ItemStack(PLATES.get(BedPlateItem.Type.TEXTURED_PEI)),
                    new ItemStack(GENERATOR),
                    new ItemStack(Items.COAL_BLOCK, 2));
            case TOOLCHANGER -> List.of(printer,
                    new ItemStack(NOZZLES.get(NozzleItem.Size.MM_0_4)),
                    new ItemStack(NOZZLES.get(NozzleItem.Size.MM_0_2)),
                    spool(FilamentMaterial.PLA, DyeColor.RED),
                    spool(FilamentMaterial.PLA, DyeColor.YELLOW),
                    spool(FilamentMaterial.PLA, DyeColor.BLUE),
                    spool(FilamentMaterial.PLA, DyeColor.WHITE),
                    new ItemStack(HOTEND),
                    new ItemStack(PLATES.get(BedPlateItem.Type.SMOOTH_PEI)),
                    new ItemStack(GENERATOR),
                    new ItemStack(Items.COAL_BLOCK, 2));
            case LARGE -> List.of(printer,
                    new ItemStack(GANTRY_FOOT, 4),
                    new ItemStack(HARDENED_GANTRY_NOZZLE),
                    new ItemStack(GANTRY_HOTEND),
                    spool(FilamentMaterial.PLA, DyeColor.WHITE),
                    spool(FilamentMaterial.PLA, DyeColor.GRAY),
                    spool(FilamentMaterial.PLA, DyeColor.BROWN),
                    spool(FilamentMaterial.PLA, DyeColor.GREEN),
                    new ItemStack(GENERATOR, 2),
                    new ItemStack(Items.COAL_BLOCK, 8));
            case DELTA -> List.of(printer,
                    new ItemStack(NOZZLES.get(NozzleItem.Size.MM_0_1)),
                    new ItemStack(NOZZLES.get(NozzleItem.Size.MM_0_2)),
                    new ItemStack(HOTEND),
                    new ItemStack(PLATES.get(BedPlateItem.Type.TEXTURED_PEI)),
                    // C, M, Y, W for the built-in AMS on top, which feeds the built-in mixer
                    spool(FilamentMaterial.PLA, DyeColor.CYAN),
                    spool(FilamentMaterial.PLA, DyeColor.MAGENTA),
                    spool(FilamentMaterial.PLA, DyeColor.YELLOW),
                    spool(FilamentMaterial.PLA, DyeColor.WHITE),
                    new ItemStack(GENERATOR),
                    new ItemStack(Items.COAL_BLOCK, 4));
            case DELTA_XL -> List.of(printer,
                    new ItemStack(HARDENED_NOZZLES.get(NozzleItem.Size.MM_0_1)),
                    new ItemStack(NOZZLES.get(NozzleItem.Size.MM_0_2)),
                    new ItemStack(HIGH_FLOW_HOTEND, 2),
                    new ItemStack(PLATES.get(BedPlateItem.Type.TEXTURED_PEI)),
                    new ItemStack(PLATES.get(BedPlateItem.Type.SMOOTH_PEI)),
                    // C, M, Y, W go in the XL's own four mixer slots; black (and spares) in the AMS
                    new ItemStack(AMS),
                    spool(FilamentMaterial.PLA, DyeColor.CYAN),
                    spool(FilamentMaterial.PLA, DyeColor.MAGENTA),
                    spool(FilamentMaterial.PLA, DyeColor.YELLOW),
                    spool(FilamentMaterial.PLA, DyeColor.WHITE),
                    spool(FilamentMaterial.PLA, DyeColor.BLACK),
                    spool(FilamentMaterial.PLA, DyeColor.WHITE),
                    new ItemStack(FLASH_DRIVE),
                    new ItemStack(GENERATOR, 2),
                    new ItemStack(Items.COAL_BLOCK, 8));
        };
    }

    /** A full spool, optionally dyed. */
    public static ItemStack spool(FilamentMaterial material, DyeColor dye) {
        ItemStack s = new ItemStack(SPOOLS.get(material));
        if (dye != null) {
            s.set(DataComponents.DYED_COLOR, new DyedItemColor(dye.getTextureDiffuseColor() & 0xFFFFFF, true));
        }
        return s;
    }

    // ------------------------------------------------------------------ block entities
    public static final BlockEntityType<PrinterBlockEntity> PRINTER_BE = BlockEntityType.Builder
            .of(PrinterBlockEntity::new, PRINTERS.values().toArray(new Block[0]))
            .build(null);

    public static final BlockEntityType<AmsBlockEntity> AMS_BE = BlockEntityType.Builder
            .of(AmsBlockEntity::new, AMS)
            .build(null);

    public static final BlockEntityType<PrintedModelBlockEntity> PRINTED_MODEL_BE = BlockEntityType.Builder
            .of(PrintedModelBlockEntity::new, PRINTED_MODEL_BLOCK)
            .build(null);

    public static final BlockEntityType<com.evoled.printcraft.common.block.BatteryBlockEntity> BATTERY_BE = BlockEntityType.Builder
            .of(com.evoled.printcraft.common.block.BatteryBlockEntity::new, BATTERY, CREATIVE_BATTERY)
            .build(null);

    public static final BlockEntityType<GeneratorBlockEntity> GENERATOR_BE = BlockEntityType.Builder
            .of(GeneratorBlockEntity::new, GENERATOR)
            .build(null);

    public static final BlockEntityType<com.evoled.printcraft.common.block.UvLampBlock.Entity> UV_LAMP_BE = BlockEntityType.Builder
            .of(com.evoled.printcraft.common.block.UvLampBlock.Entity::new, UV_LAMP)
            .build(null);
    public static final BlockEntityType<SolarPanelBlockEntity> SOLAR_BE = BlockEntityType.Builder
            .of(SolarPanelBlockEntity::new, SOLAR_PANEL)
            .build(null);

    public static final BlockEntityType<DryerBlockEntity> DRYER_BE = BlockEntityType.Builder
            .of(DryerBlockEntity::new, DRYER, DRYER_QUAD)
            .build(null);

    public static final BlockEntityType<GrinderBlockEntity> GRINDER_BE = BlockEntityType.Builder
            .of(GrinderBlockEntity::new, GRINDER)
            .build(null);

    public static final BlockEntityType<ExtruderBlockEntity> EXTRUDER_BE = BlockEntityType.Builder
            .of(ExtruderBlockEntity::new, EXTRUDER)
            .build(null);

    public static final BlockEntityType<ScannerBlockEntity> SCANNER_BE = BlockEntityType.Builder
            .of(ScannerBlockEntity::new, SCANNER)
            .build(null);

    public static final BlockEntityType<com.evoled.printcraft.common.block.AreaScannerBlockEntity> AREA_SCANNER_BE =
            BlockEntityType.Builder.of(com.evoled.printcraft.common.block.AreaScannerBlockEntity::new, AREA_SCANNER).build(null);

    public static final BlockEntityType<com.evoled.printcraft.common.block.PrintedBlock.Entity> PRINTED_BLOCK_BE =
            BlockEntityType.Builder.of(com.evoled.printcraft.common.block.PrintedBlock.Entity::new, PRINTED_BLOCK).build(null);

    public static final BlockEntityType<com.evoled.printcraft.common.block.ScanMarkerBlock.Entity> SCAN_MARKER_BE =
            BlockEntityType.Builder.of(com.evoled.printcraft.common.block.ScanMarkerBlock.Entity::new, SCAN_MARKER).build(null);

    public static final BlockEntityType<WorkstationBlockEntity> WORKSTATION_BE = BlockEntityType.Builder
            .of(WorkstationBlockEntity::new, WORKSTATION, LAPTOP)
            .build(null);

    // ------------------------------------------------------------------ menus
    public static final MenuType<MachineMenus.ScannerMenu> SCANNER_MENU =
            new MenuType<>(MachineMenus.ScannerMenu::new, FeatureFlags.VANILLA_SET);
    public static final MenuType<MachineMenus.AreaScannerMenu> AREA_SCANNER_MENU =
            new MenuType<>(MachineMenus.AreaScannerMenu::new, FeatureFlags.VANILLA_SET);
    public static final MenuType<PrinterMenu> PRINTER_MENU = new MenuType<>(PrinterMenu::new, FeatureFlags.VANILLA_SET);
    public static final MenuType<AmsMenu> AMS_MENU = new MenuType<>(AmsMenu::new, FeatureFlags.VANILLA_SET);
    public static final MenuType<MachineMenus.GrinderMenu> GRINDER_MENU =
            new MenuType<>(MachineMenus.GrinderMenu::new, FeatureFlags.VANILLA_SET);
    public static final MenuType<MachineMenus.ExtruderMenu> EXTRUDER_MENU =
            new MenuType<>(MachineMenus.ExtruderMenu::new, FeatureFlags.VANILLA_SET);
    public static final MenuType<WorkstationMenu> WORKSTATION_MENU = new MenuType<>(WorkstationMenu::new, FeatureFlags.VANILLA_SET);
    public static final MenuType<DryerMenu> DRYER_MENU = new MenuType<>(DryerMenu::new, FeatureFlags.VANILLA_SET);
    public static final MenuType<GeneratorMenu> GENERATOR_MENU = new MenuType<>(GeneratorMenu::new, FeatureFlags.VANILLA_SET);

    // ------------------------------------------------------------------ helpers
    private static <T extends Block> T block(String name, T block) {
        BLOCKS.put(name, block);
        return block;
    }

    private static <T extends Item> T item(String name, T item) {
        ITEMS.put(name, item);
        return item;
    }

    /** Forces class initialisation. */
    public static void init() {
    }
}
