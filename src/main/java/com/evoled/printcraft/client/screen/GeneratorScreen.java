package com.evoled.printcraft.client.screen;

import com.evoled.printcraft.common.block.GeneratorBlockEntity;
import com.evoled.printcraft.common.menu.GeneratorMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

public class GeneratorScreen extends AbstractContainerScreen<GeneratorMenu> {
    public GeneratorScreen(GeneratorMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 176;
        imageHeight = 166;
        inventoryLabelY = imageHeight - 94;
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        g.fill(x, y, x + imageWidth, y + imageHeight, Ui.BORDER);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + imageHeight - 1, Ui.BG);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + 3, 0xFFE07B22);
        for (Slot slot : menu.slots) {
            Ui.slot(g, x + slot.x, y + slot.y);
        }
        // flame
        int fx = x + GeneratorMenu.FUEL_X, fy = y + GeneratorMenu.FUEL_Y - 18;
        int h = menu.burnFraction() * 14 / 1000;
        g.fill(fx + 2, fy, fx + 14, fy + 14, Ui.PANEL);
        if (h > 0) {
            g.fill(fx + 3, fy + 14 - h, fx + 13, fy + 14, 0xFFFF8A1F);
            g.fill(fx + 6, fy + 14 - Math.max(1, h * 2 / 3), fx + 10, fy + 14, 0xFFFFD35A);
        }
        // energy bar
        int bx = x + 80, by = y + 20;
        Ui.bar(g, bx, by, bx + 84, by + 10, menu.energyFraction() / 1000f, 0xFF41C76B);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, titleLabelX, titleLabelY + 2, Ui.TEXT, false);
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, Ui.DIM, false);
        g.drawString(font, Ui.energy(menu.energy()), 80, 34, Ui.TEXT, false);
        g.drawString(font, menu.burning()
                        ? Component.translatable("printcraft.gui.generating", GeneratorBlockEntity.OUTPUT_PER_TICK)
                        : Component.translatable("printcraft.gui.no_fuel"), 80, 46,
                menu.burning() ? 0xFF41C76B : Ui.DIM, false);
        g.drawString(font, Component.translatable("printcraft.gui.generator_hint"), 8, 62, Ui.DIM, false);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
    }
}
