package com.evoled.printcraft.client.screen;

import com.evoled.printcraft.common.item.FilamentSpoolItem;
import com.evoled.printcraft.common.menu.DryerMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

public class DryerScreen extends AbstractContainerScreen<DryerMenu> {
    public DryerScreen(DryerMenu menu, Inventory inventory, Component title) {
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
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + 3, 0xFFE0A030);
        // heated chamber behind the spool slots
        int target = menu.target();
        int temp = menu.temperature();
        int glow = target > 0 ? Math.min(255, Math.max(0, (temp - 20) * 4)) : 0;
        g.fill(x + 36, y + 20, x + 150, y + 54, 0xFF000000 | (Math.min(255, 30 + glow / 3) << 16) | (25 << 8) | 25);
        for (int i = 0; i < menu.slots(); i++) {
            Slot slot = menu.slots.get(i);
            Ui.slot(g, x + slot.x, y + slot.y);
            ItemStack s = slot.getItem();
            if (s.getItem() instanceof FilamentSpoolItem) {
                float wet = (float) FilamentSpoolItem.wetness(s);
                int color = wet < 0.3f ? Ui.GOOD : wet < 0.6f ? Ui.WARN : Ui.BAD;
                Ui.bar(g, x + slot.x, y + slot.y + 19, x + slot.x + 16, y + slot.y + 21, wet, color);
            }
        }
        Ui.bar(g, x + 8, y + 62, x + 168, y + 66, menu.energyPermille() / 1000f, 0xFF41C76B);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, titleLabelX, titleLabelY + 2, Ui.TEXT, false);
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, Ui.DIM, false);
        String state = menu.target() > 0
                ? menu.temperature() + " / " + menu.target() + "°C"
                : Component.translatable("printcraft.gui.dryer_idle").getString();
        g.drawString(font, state, imageWidth - 8 - font.width(state), 6, menu.target() > 0 ? Ui.WARN : Ui.DIM, false);
        if (menu.energyPermille() == 0 && menu.target() > 0) {
            g.drawString(font, Component.translatable("printcraft.problem.no_power"), 8, 52, Ui.BAD, false);
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
    }
}
