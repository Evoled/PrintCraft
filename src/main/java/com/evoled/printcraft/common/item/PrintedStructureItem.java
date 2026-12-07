package com.evoled.printcraft.common.item;

import com.evoled.printcraft.common.FilamentMaterial;
import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.StructurePlacement;
import com.evoled.printcraft.common.block.PrintedBlock;
import com.evoled.printcraft.common.component.PrintedModelData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * A finished Large-Format build, packed up. Holding it shows a see-through ghost of where it will go;
 * right-click a block to set it down there, front row nearest you. Blocks in the way are broken (they
 * drop like you'd mined them); chests, shulker boxes, other storage and machines, and unbreakable
 * blocks stay put, and the structure just leaves that bit out.
 */
public class PrintedStructureItem extends Item {
    public PrintedStructureItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        ItemStack stack = context.getItemInHand();
        PrintedModelData data = stack.get(ModContent.PRINTED_MODEL);
        Player player = context.getPlayer();
        if (data == null || player == null) {
            return InteractionResult.PASS;
        }
        Level level = context.getLevel();
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        BlockPos origin = context.getClickedPos().relative(context.getClickedFace());
        Direction f = player.getDirection();
        int placed = place((ServerLevel) level, player, data, origin, f,
                com.evoled.printcraft.common.Glow.itemGlowState(stack, level.getGameTime()));
        if (placed == 0) {
            player.displayClientMessage(Component.translatable("printcraft.structure.nothing"), true);
            return InteractionResult.FAIL;
        }
        level.playSound(null, origin, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.6f, 1.4f);
        player.displayClientMessage(Component.translatable("printcraft.structure.placed", placed), true);
        if (!player.getAbilities().instabuild) {
            stack.shrink(1);
        }
        return InteractionResult.CONSUME;
    }

    /** Sets the structure down; returns how many blocks went in. */
    public static int place(ServerLevel level, Player player, PrintedModelData data, BlockPos origin, Direction f) {
        return place(level, player, data, origin, f, 0);
    }

    /** Sets the structure down; glow-in-the-dark blocks start at {@code glowState} (0-4). */
    public static int place(ServerLevel level, Player player, PrintedModelData data, BlockPos origin, Direction f,
                            int glowState) {
        int[] b = StructurePlacement.bounds(data);
        if (b == null) {
            return 0;
        }
        int r = data.resolution();
        byte[] v = data.voxels();
        boolean drops = !player.getAbilities().instabuild;
        int placed = 0;
        for (int y = b[1]; y <= b[4]; y++) {
            for (int z = b[2]; z <= b[5]; z++) {
                for (int x = b[0]; x <= b[3]; x++) {
                    int tv = v[(y * r + z) * r + x];
                    if (tv == 0) {
                        continue;
                    }
                    BlockPos pos = StructurePlacement.voxelPos(b, origin, f, x, y, z);
                    if (level.isOutsideBuildHeight(pos) || !level.mayInteract(player, pos)) {
                        continue;
                    }
                    BlockState here = level.getBlockState(pos);
                    if (!here.canBeReplaced()) {
                        if (StructurePlacement.protectedBlock(level, pos, here)) {
                            continue; // storage, machines, bedrock: left as they are
                        }
                        level.destroyBlock(pos, drops, player);
                    }
                    int tool = tv - 1;
                    FilamentMaterial m = FilamentMaterial.byOrdinal(Math.max(0, data.material(tool)));
                    int color = data.paletteColor(tool) == PrintedModelData.NO_COLOR ? 0xD8D8D8 : data.paletteColor(tool);
                    boolean glow = com.evoled.printcraft.common.Glow.isGlow(data.material(tool));
                    level.setBlock(pos, PrintedBlock.stateFor(m, glow, glow ? glowState : 0), 3);
                    if (level.getBlockEntity(pos) instanceof PrintedBlock.Entity pb) {
                        pb.set(color, m);
                    }
                    placed++;
                }
            }
        }
        return placed;
    }

    @Override
    public Component getName(ItemStack stack) {
        PrintedModelData data = stack.get(ModContent.PRINTED_MODEL);
        if (data != null && !data.name().isEmpty()) {
            return Component.translatable("item.printcraft.printed_structure.named", data.name());
        }
        return super.getName(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        PrintedModelData data = stack.get(ModContent.PRINTED_MODEL);
        int[] b = data == null ? null : StructurePlacement.bounds(data);
        if (b == null) {
            tooltip.add(Component.translatable("tooltip.printcraft.structure.empty").withStyle(ChatFormatting.GRAY));
            return;
        }
        int[] s = StructurePlacement.size(b);
        tooltip.add(Component.translatable("tooltip.printcraft.structure.size", s[0], s[1], s[2]).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.printcraft.structure.blocks", data.filledCount()).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.printcraft.structure.place").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("tooltip.printcraft.structure.keep").withStyle(ChatFormatting.DARK_GRAY));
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
