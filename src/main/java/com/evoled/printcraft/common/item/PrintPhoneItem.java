package com.evoled.printcraft.common.item;

import com.evoled.printcraft.common.ModContent;
import net.minecraft.ChatFormatting;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * PrintCraft Phone: a printer remote that works without any other mod. Dock it in a printer's monitor
 * (the Delta XL's, or a Gantry Monitor) to pair it; then right-click it anywhere to see the print and
 * start, pause or cancel it, while that printer's chunk is loaded.
 */
public class PrintPhoneItem extends Item {
    /** Opens the phone's screen on the client (set by the client layer). */
    public static Runnable openScreen = () -> {
    };

    public PrintPhoneItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (stack.get(ModContent.PAIRED_PRINTER) == null) {
            if (!level.isClientSide) {
                player.displayClientMessage(Component.translatable("printcraft.phone.unpaired"), true);
            }
            return InteractionResultHolder.fail(stack);
        }
        if (level.isClientSide) {
            openScreen.run();
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        GlobalPos pos = stack.get(ModContent.PAIRED_PRINTER);
        if (pos == null) {
            tooltip.add(Component.translatable("tooltip.printcraft.phone.unpaired").withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.add(Component.translatable("tooltip.printcraft.phone.paired", stack.getOrDefault(ModContent.PAIRED_NAME, "?"),
                    pos.pos().toShortString()).withStyle(ChatFormatting.GREEN));
            tooltip.add(Component.translatable("tooltip.printcraft.phone.use").withStyle(ChatFormatting.DARK_GRAY));
        }
        tooltip.add(Component.translatable(stack.getOrDefault(ModContent.FLASHLIGHT, false)
                ? "tooltip.printcraft.phone.flashlight_on" : "tooltip.printcraft.phone.flashlight").withStyle(ChatFormatting.DARK_GRAY));
    }
}
