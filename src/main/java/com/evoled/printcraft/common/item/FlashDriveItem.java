package com.evoled.printcraft.common.item;

import com.evoled.printcraft.common.component.DriveFiles;
import com.evoled.printcraft.common.component.PrintedModelData;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * USB flash drive: holds up to {@link DriveFiles#USB_CAPACITY} models (3D scans or files saved from a
 * computer). Right-click a Slicer Workstation or Laptop with it to plug it in.
 */
public class FlashDriveItem extends Item {
    public FlashDriveItem(Properties properties) {
        super(properties);
    }

    @Override
    public Component getName(ItemStack stack) {
        List<String> files = com.evoled.printcraft.common.storage.DeviceStorage.driveNames(stack);
        if (files.size() == 1 && !files.get(0).isEmpty()) {
            return Component.translatable("item.printcraft.flash_drive.named", files.get(0));
        }
        if (files.size() > 1) {
            return Component.translatable("item.printcraft.flash_drive.count", files.size());
        }
        return super.getName(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        Integer id = stack.get(com.evoled.printcraft.common.ModContent.DRIVE_ID);
        tooltip.add(id == null
                ? Component.translatable("tooltip.printcraft.drive.no_id").withStyle(ChatFormatting.DARK_GRAY)
                : Component.translatable("tooltip.printcraft.drive.id", id).withStyle(ChatFormatting.AQUA));
        List<String> files = com.evoled.printcraft.common.storage.DeviceStorage.driveNames(stack);
        if (files.isEmpty()) {
            tooltip.add(Component.translatable("tooltip.printcraft.drive.empty").withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.add(Component.translatable("tooltip.printcraft.drive.used", files.size(), DriveFiles.USB_CAPACITY)
                    .withStyle(ChatFormatting.GRAY));
            for (int i = 0; i < Math.min(6, files.size()); i++) {
                tooltip.add(Component.literal(" • " + files.get(i)).withStyle(ChatFormatting.DARK_GRAY));
            }
            if (files.size() > 6) {
                tooltip.add(Component.literal(" … +" + (files.size() - 6)).withStyle(ChatFormatting.DARK_GRAY));
            }
        }
        tooltip.add(Component.translatable("tooltip.printcraft.drive.hint").withStyle(ChatFormatting.DARK_GRAY));
    }
}
