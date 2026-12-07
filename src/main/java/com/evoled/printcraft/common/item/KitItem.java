package com.evoled.printcraft.common.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.function.Supplier;

/**
 * A shipping box: what you get when you "order" a printer. Right-click to unbox; the contents
 * go straight into your inventory (or drop at your feet if it is full).
 */
public class KitItem extends Item {
    private final Supplier<List<ItemStack>> contents;

    public KitItem(Supplier<List<ItemStack>> contents, Properties properties) {
        super(properties);
        this.contents = contents;
    }

    public List<ItemStack> contents() {
        return contents.get();
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack box = player.getItemInHand(hand);
        if (!level.isClientSide) {
            for (ItemStack item : contents()) {
                player.getInventory().placeItemBackInInventory(item.copy());
            }
            level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BUNDLE_DROP_CONTENTS,
                    SoundSource.PLAYERS, 1.0f, 0.9f + level.random.nextFloat() * 0.2f);
            level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(),
                    SoundSource.PLAYERS, 0.8f, 0.8f);
            player.displayClientMessage(Component.translatable("printcraft.message.unboxed", box.getHoverName()), true);
            box.consume(1, player);
        }
        return InteractionResultHolder.sidedSuccess(box, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.printcraft.kit.open").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("tooltip.printcraft.kit.contains").withStyle(ChatFormatting.GRAY));
        for (ItemStack item : contents()) {
            Component line = item.getCount() > 1
                    ? Component.literal(" " + item.getCount() + "x ").append(item.getHoverName())
                    : Component.literal(" ").append(item.getHoverName());
            tooltip.add(line.copy().withStyle(ChatFormatting.DARK_GRAY));
        }
    }
}
