package com.evoled.printcraft.client.screen;

import com.evoled.printcraft.common.FilamentMaterial;
import com.evoled.printcraft.common.block.ExtruderBlockEntity;
import com.evoled.printcraft.common.block.GrinderBlockEntity;
import com.evoled.printcraft.common.item.FilamentSpoolItem;
import com.evoled.printcraft.common.menu.MachineMenus;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;

/** Screens for the recycling machines. */
public final class MachineScreens {
    private MachineScreens() {
    }

    abstract static class Base<M extends AbstractContainerMenu> extends AbstractContainerScreen<M> {
        private final int accent;

        Base(M menu, Inventory inventory, Component title, int accent) {
            super(menu, inventory, title);
            this.accent = accent;
            imageWidth = 176;
            imageHeight = 166;
            inventoryLabelY = imageHeight - 94;
        }

        @Override
        protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
            int x = leftPos, y = topPos;
            g.fill(x, y, x + imageWidth, y + imageHeight, Ui.BORDER);
            g.fill(x + 1, y + 1, x + imageWidth - 1, y + imageHeight - 1, Ui.BG);
            g.fill(x + 1, y + 1, x + imageWidth - 1, y + 3, accent);
            for (Slot slot : menu.slots) {
                Ui.slot(g, x + slot.x, y + slot.y);
            }
            drawExtras(g, x, y);
        }

        protected abstract void drawExtras(GuiGraphics g, int x, int y);

        @Override
        protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
            g.drawString(font, title, titleLabelX, titleLabelY + 2, Ui.TEXT, false);
            g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, Ui.DIM, false);
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            super.render(g, mouseX, mouseY, partialTick);
            renderTooltip(g, mouseX, mouseY);
        }
    }

    public static class GrinderScreen extends Base<MachineMenus.GrinderMenu> {
        public GrinderScreen(MachineMenus.GrinderMenu menu, Inventory inventory, Component title) {
            super(menu, inventory, title, 0xFF9AA3AD);
        }

        @Override
        protected void drawExtras(GuiGraphics g, int x, int y) {
            // arrow-style progress
            Ui.bar(g, x + 66, y + 41, x + 108, y + 45, menu.progress() / (float) GrinderBlockEntity.TICKS_PER_ITEM, Ui.ACCENT);
            Ui.bar(g, x + 8, y + 64, x + 168, y + 68, menu.energyPermille() / 1000f, 0xFF41C76B);
        }

        @Override
        protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
            super.renderLabels(g, mouseX, mouseY);
            g.drawString(font, Component.translatable("printcraft.gui.grinder_hint"), 8, 20, Ui.DIM, false);
        }
    }

    public static class ExtruderScreen extends Base<MachineMenus.ExtruderMenu> {
        public ExtruderScreen(MachineMenus.ExtruderMenu menu, Inventory inventory, Component title) {
            super(menu, inventory, title, 0xFFE0A030);
        }

        @Override
        protected void init() {
            super.init();
            addRenderableWidget(Button.builder(Component.translatable("printcraft.gui.cut_spool"), b -> {
                if (minecraft != null && minecraft.gameMode != null) {
                    minecraft.gameMode.handleInventoryButtonClick(menu.containerId, ExtruderBlockEntity.BUTTON_CUT);
                }
            }).bounds(leftPos + 120, topPos + 56, 48, 12).build());
        }

        @Override
        protected void drawExtras(GuiGraphics g, int x, int y) {
            // the strand being wound, in its blended colour
            int grams = menu.grams();
            int color = grams > 0 ? 0xFF000000 | menu.color() : Ui.SLOT_BG;
            g.fill(x + 82, y + 42, x + 130, y + 44, color);
            Ui.bar(g, x + 82, y + 30, x + 130, y + 34, grams / (float) FilamentSpoolItem.SPOOL_GRAMS, color);
            Ui.bar(g, x + 8, y + 72, x + 168, y + 76, menu.energyPermille() / 1000f, 0xFF41C76B);
        }

        @Override
        protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
            super.renderLabels(g, mouseX, mouseY);
            int m = menu.material();
            String mat = m >= 0 && m < FilamentMaterial.values().length ? FilamentMaterial.values()[m].displayName() : "--";
            g.drawString(font, mat + "  " + menu.grams() + " / " + FilamentSpoolItem.SPOOL_GRAMS + " g", 8, 20, Ui.TEXT, false);
            g.drawString(font, Component.translatable("printcraft.gui.extruder_slots"), 8, 57, Ui.DIM, false);
        }
    }
}
