package com.evoled.printcraft.fabric;

import com.evoled.printcraft.client.ClientUploader;
import com.evoled.printcraft.client.PrintedModelItemRenderer;
import com.evoled.printcraft.client.PrintedModelRenderer;
import com.evoled.printcraft.client.PrinterRenderer;
import com.evoled.printcraft.client.screen.AmsScreen;
import com.evoled.printcraft.client.AmsRenderer;
import com.evoled.printcraft.client.screen.DryerScreen;
import com.evoled.printcraft.client.screen.MachineScreens;
import com.evoled.printcraft.client.screen.WorkstationScreen;
import com.evoled.printcraft.common.item.PlasticItem;
import com.evoled.printcraft.client.screen.GeneratorScreen;
import com.evoled.printcraft.client.screen.PrinterScreen;
import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.PrinterTier;
import com.evoled.printcraft.common.item.FilamentSpoolItem;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.BuiltinItemRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.ColorProviderRegistry;
import com.evoled.printcraft.PrintCraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

public class PrintCraftFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        // where a held Printed Structure will go
        // drawn into our own batch and flushed straight away, so shader mods (Iris / OptiFine) and other
        // renderers never see half-finished buffers
        net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents.AFTER_TRANSLUCENT.register(ctx -> {
            if (ctx.matrixStack() == null) {
                return;
            }
            var mc = net.minecraft.client.Minecraft.getInstance();
            if (mc.player == null || !(mc.player.getMainHandItem().getItem() instanceof com.evoled.printcraft.common.item.PrintedStructureItem
                    || mc.player.getOffhandItem().getItem() instanceof com.evoled.printcraft.common.item.PrintedStructureItem)) {
                return;
            }
            net.minecraft.client.renderer.MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
            com.evoled.printcraft.client.StructureGhost.render(ctx.matrixStack(), buffers, ctx.camera(),
                    ctx.tickCounter().getGameTimeDeltaPartialTick(false));
            buffers.endBatch();
        });
        MenuScreens.register(ModContent.PRINTER_MENU, PrinterScreen::new);
        MenuScreens.register(ModContent.AMS_MENU, AmsScreen::new);
        MenuScreens.register(ModContent.GENERATOR_MENU, GeneratorScreen::new);
        MenuScreens.register(ModContent.DRYER_MENU, DryerScreen::new);
        MenuScreens.register(ModContent.GRINDER_MENU, MachineScreens.GrinderScreen::new);
        MenuScreens.register(ModContent.EXTRUDER_MENU, MachineScreens.ExtruderScreen::new);
        MenuScreens.register(ModContent.WORKSTATION_MENU, WorkstationScreen::new);
        MenuScreens.register(ModContent.SCANNER_MENU, com.evoled.printcraft.client.screen.ScannerScreen::new);
        MenuScreens.register(ModContent.AREA_SCANNER_MENU, com.evoled.printcraft.client.screen.AreaScannerScreen::new);
        BlockEntityRenderers.register(ModContent.SCANNER_BE, com.evoled.printcraft.client.ScannerRenderer::new);
        BlockEntityRenderers.register(ModContent.SCAN_MARKER_BE, com.evoled.printcraft.client.ScanMarkerRenderer::new);
        BlockEntityRenderers.register(ModContent.AREA_SCANNER_BE, com.evoled.printcraft.client.AreaScannerRenderer::new);
        BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.cutout(), ModContent.AREA_SCANNER);
        com.evoled.printcraft.common.item.GuideBookItem.opener = () -> net.minecraft.client.Minecraft.getInstance()
                .setScreen(new com.evoled.printcraft.client.screen.GuideScreen());
        // printed blocks take their colour from their block entity
        net.fabricmc.fabric.api.client.rendering.v1.ColorProviderRegistry.BLOCK.register((state, level, pos, tint) ->
                level != null && pos != null && level.getBlockEntity(pos) instanceof com.evoled.printcraft.common.block.PrintedBlock.Entity be
                        ? be.color() : 0xD8D8D8, ModContent.PRINTED_BLOCK);
        BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.cutout(), ModContent.GANTRY_FOOT);
        BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.cutout(), ModContent.SCAN_MARKER);
        BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.cutout(), ModContent.SCANNER);
        BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.cutout(), ModContent.FLOOR_CABLE);
        BlockEntityRenderers.register(ModContent.AMS_BE, AmsRenderer::new);
        BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.translucent(), ModContent.AMS);
        BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.cutout(), ModContent.WORKSTATION, ModContent.LAPTOP);
        ColorProviderRegistry.ITEM.register((stack, tintIndex) -> tintIndex == 0
                ? 0xFF000000 | PlasticItem.color(stack) : -1, ModContent.PLASTIC_SCRAP, ModContent.PELLETS);
        BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.cutout(), ModContent.DRYER, ModContent.DRYER_QUAD);

        BlockEntityRenderers.register(ModContent.PRINTER_BE, PrinterRenderer::new);
        BlockEntityRenderers.register(ModContent.PRINTED_MODEL_BE, PrintedModelRenderer::new);

        BuiltinItemRendererRegistry.INSTANCE.register(ModContent.PRINTED_MODEL_ITEM, PrintedModelItemRenderer::render);
        BuiltinItemRendererRegistry.INSTANCE.register(ModContent.REPLICA, com.evoled.printcraft.client.ReplicaItemRenderer::render);

        ColorProviderRegistry.ITEM.register((stack, tintIndex) -> tintIndex == 1
                        ? 0xFF000000 | FilamentSpoolItem.color(stack) : -1,
                ModContent.SPOOLS.values().toArray(new Item[0]));

        for (var e : ModContent.PRINTERS.entrySet()) {
            // the enclosed printer has see-through glass panels
            BlockRenderLayerMap.INSTANCE.putBlock(e.getValue(),
                    e.getKey() == PrinterTier.INDUSTRIAL ? RenderType.translucent() : RenderType.cutout());
        }

        ClientUploader.sender = ClientPlayNetworking::send;
        com.evoled.printcraft.client.screen.PhoneScreen.sender = ClientPlayNetworking::send;
        com.evoled.printcraft.client.screen.MonitorScreen.sender = ClientPlayNetworking::send;
        com.evoled.printcraft.common.block.GantryMonitorBlock.openMonitor = pos -> net.minecraft.client.Minecraft.getInstance()
                .setScreen(new com.evoled.printcraft.client.screen.MonitorScreen(pos));
        com.evoled.printcraft.common.item.PrintPhoneItem.openScreen = () -> net.minecraft.client.Minecraft.getInstance()
                .setScreen(new com.evoled.printcraft.client.screen.PhoneScreen());
        ClientPlayNetworking.registerGlobalReceiver(com.evoled.printcraft.common.net.PhonePayloads.Status.TYPE,
                (payload, context) -> com.evoled.printcraft.client.screen.PhoneScreen.receive(payload));

        // Phone flashlight: the swap-hands key (F) toggles it while the phone is in the main hand, instead
        // of swapping hands. Consumed before Minecraft reads the key each tick.
        // A rebindable "Phone flashlight" key (Controls > PrintCraft, default L) does the same.
        net.minecraft.client.KeyMapping flashlightKey = net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper
                .registerKeyBinding(new net.minecraft.client.KeyMapping("key.printcraft.flashlight",
                        com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM, org.lwjgl.glfw.GLFW.GLFW_KEY_L,
                        "key.categories.printcraft"));
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.START_CLIENT_TICK.register(mc -> {
            if (mc.player == null || mc.screen != null || !(mc.player.getMainHandItem().is(ModContent.PRINT_PHONE)
                    || mc.player.getMainHandItem().is(ModContent.UV_FLASHLIGHT))) {
                while (flashlightKey.consumeClick()) {
                    // not holding the phone: drop the press so it doesn't fire later
                }
                return;
            }
            boolean pressed = false;
            while (mc.options.keySwapOffhand.consumeClick()) {
                pressed = true;
            }
            while (flashlightKey.consumeClick()) {
                pressed = true;
            }
            if (pressed) {
                ClientPlayNetworking.send(new com.evoled.printcraft.common.net.PhonePayloads.Action(
                        com.evoled.printcraft.common.net.PhonePayloads.FLASHLIGHT));
            }
        });
        // Veil installed: real spot/point lights for the phone (VILC makes them show in Iris shader packs)
        if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("veil")) {
            com.evoled.printcraft.compat.veil.VeilPhoneLights.register();
        }
        // the flash on the back of the phone lights up while the flashlight is on
        ItemProperties.register(ModContent.PRINT_PHONE, PrintCraft.id("flashlight"), (stack, level, entity, seed) ->
                stack.getOrDefault(ModContent.FLASHLIGHT, false) ? 1f : 0f);
        ItemProperties.register(ModContent.UV_FLASHLIGHT, PrintCraft.id("flashlight"), (stack, level, entity, seed) ->
                stack.getOrDefault(ModContent.FLASHLIGHT, false) ? 1f : 0f);

        // spool icons shrink as the filament is used up (item model overrides on printcraft:fill)
        for (Item spool : ModContent.SPOOLS.values()) {
            ItemProperties.register(spool, PrintCraft.id("fill"), (stack, level, entity, seed) ->
                    FilamentSpoolItem.gramsLeft(stack) / (float) FilamentSpoolItem.SPOOL_GRAMS);
        }
    }
}
