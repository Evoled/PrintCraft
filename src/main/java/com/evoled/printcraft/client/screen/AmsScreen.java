package com.evoled.printcraft.client.screen;

import com.evoled.printcraft.common.menu.AmsMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

public class AmsScreen extends AbstractContainerScreen<AmsMenu> {
    private static final int BG = 0xFF23262C;
    private static final int BORDER = 0xFF3C414B;
    private static final int SLOT_BG = 0xFF0E0F12;
    private static final int TEXT = 0xFFE6E6E6;
    private static final int DIM = 0xFF8A8F99;

    public AmsScreen(AmsMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = AmsMenu.GUI_WIDTH;
        imageHeight = AmsMenu.GUI_HEIGHT;
        inventoryLabelY = imageHeight - 94;
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        g.fill(x, y, x + imageWidth, y + imageHeight, BORDER);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + imageHeight - 1, BG);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + 3, 0xFF3D8BFF);
        for (Slot slot : menu.slots) {
            g.fill(x + slot.x - 1, y + slot.y - 1, x + slot.x + 17, y + slot.y + 17, BORDER);
            g.fill(x + slot.x, y + slot.y, x + slot.x + 16, y + slot.y + 16, SLOT_BG);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, titleLabelX, titleLabelY, TEXT, false);
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, DIM, false);
        for (int i = 0; i < 4; i++) {
            g.drawString(font, "T" + i, AmsMenu.SPOOL_X + i * AmsMenu.SLOT_STEP + 4, AmsMenu.SPOOL_Y + 20, DIM, false);
        }
        g.drawString(font, Component.translatable("printcraft.gui.ams_hint"), 8, 64, DIM, false);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
    }
}
