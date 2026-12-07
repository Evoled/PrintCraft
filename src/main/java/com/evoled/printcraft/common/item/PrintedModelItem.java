package com.evoled.printcraft.common.item;

import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.component.PrintedModelData;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;

import java.util.List;

/** The finished print. Places as a printed model block that keeps the voxel data. */
public class PrintedModelItem extends BlockItem {
    public PrintedModelItem(Block block, Properties properties) {
        super(block, properties);
    }

    /** Life-size statues need the space above them to be clear. */
    @Override
    protected boolean canPlace(net.minecraft.world.item.context.BlockPlaceContext context,
                               net.minecraft.world.level.block.state.BlockState state) {
        PrintedModelData data = context.getItemInHand().get(ModContent.PRINTED_MODEL);
        if (data != null && data.scale() > 1) {
            net.minecraft.core.BlockPos base = context.getClickedPos();
            for (int dy = 1; dy < data.scale(); dy++) {
                if (!context.getLevel().getBlockState(base.above(dy)).canBeReplaced()) {
                    if (context.getPlayer() != null && !context.getLevel().isClientSide) {
                        context.getPlayer().displayClientMessage(Component.translatable("printcraft.statue.no_room",
                                data.scale()), true);
                    }
                    return false;
                }
            }
        }
        return super.canPlace(context, state);
    }

    @Override
    public Component getName(ItemStack stack) {
        PrintedModelData data = stack.get(ModContent.PRINTED_MODEL);
        if (data != null && !data.name().isEmpty()) {
            return Component.translatable("item.printcraft.printed_model.named", data.name());
        }
        return super.getName(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        PrintedModelData data = stack.get(ModContent.PRINTED_MODEL);
        if (data == null) {
            tooltip.add(Component.translatable("tooltip.printcraft.model.blank").withStyle(ChatFormatting.GRAY));
            return;
        }
        int r = data.resolution();
        tooltip.add(Component.translatable("tooltip.printcraft.model.resolution", r, r, r).withStyle(ChatFormatting.GRAY));
        if (data.scale() > 1) {
            tooltip.add(Component.translatable("tooltip.printcraft.model.life_size", data.scale()).withStyle(ChatFormatting.GOLD));
        }
        tooltip.add(Component.translatable("tooltip.printcraft.model.voxels", data.filledCount()).withStyle(ChatFormatting.GRAY));
        // what went wrong while it printed
        String[] keys = {"stringing", "blobs", "under_extrusion", "layer_shift"};
        for (int i = 0; i < keys.length; i++) {
            if ((data.defects() & (1 << i)) != 0) {
                tooltip.add(Component.translatable("tooltip.printcraft.defect." + keys[i]).withStyle(ChatFormatting.RED));
            }
        }
        int colors = 0;
        for (int t = 0; t < com.evoled.printcraft.core.GcodeParser.MAX_TOOLS; t++) {
            if (data.paletteColor(t) != PrintedModelData.NO_COLOR) {
                colors++;
            }
        }
        if (colors > 1) {
            tooltip.add(Component.translatable("tooltip.printcraft.model.colors", colors).withStyle(ChatFormatting.GRAY));
        }
    }

    @Override
    public void inventoryTick(net.minecraft.world.item.ItemStack stack, net.minecraft.world.level.Level level,
                              net.minecraft.world.entity.Entity entity, int slot, boolean selected) {
        super.inventoryTick(stack, level, entity, slot, selected);
        com.evoled.printcraft.common.Glow.inventoryTick(stack, level, entity, slot, selected);
    }

    /**
     * Iris's handheld-light hook (Iris gives every item this method; without Iris it is never called):
     * a charged glow print lights its holder a little.
     */
    public int getLightEmission(net.minecraft.world.entity.player.Player player, net.minecraft.world.item.ItemStack stack) {
        return com.evoled.printcraft.common.Glow.heldLight(stack, player == null ? null : player.level());
    }

    public org.joml.Vector3f getLightColor(net.minecraft.world.entity.player.Player player, net.minecraft.world.item.ItemStack stack) {
        return new org.joml.Vector3f(0.75f, 1.0f, 0.8f); // the pale green of glow pigment
    }
}
