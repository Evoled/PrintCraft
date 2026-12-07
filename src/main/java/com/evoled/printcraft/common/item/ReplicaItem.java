package com.evoled.printcraft.common.item;

import com.evoled.printcraft.common.FilamentMaterial;
import com.evoled.printcraft.common.ModContent;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * A 3D-printed replica of an item: it looks exactly like the real thing (same model, same name, works
 * for modded items too) but it's plastic and does nothing. A TPU "netherite pickaxe" squeaks.
 */
public class ReplicaItem extends Item {
    public ReplicaItem(Properties properties) {
        super(properties);
    }

    /** A replica of {@code itemId} printed in {@code material}, or EMPTY if there is no such item. */
    public static ItemStack of(String itemId, int material) {
        Item original = original(itemId);
        if (original == null) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = new ItemStack(ModContent.REPLICA);
        stack.set(ModContent.REPLICA_OF, itemId);
        stack.set(ModContent.MATERIAL, material);
        return stack;
    }

    /** The item a replica copies (null if unknown, air, or itself a replica). */
    public static Item original(String itemId) {
        if (itemId == null || itemId.isEmpty()) {
            return null;
        }
        ResourceLocation id = ResourceLocation.tryParse(itemId);
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) {
            return null;
        }
        Item item = BuiltInRegistries.ITEM.get(id);
        return item == Items.AIR || item instanceof ReplicaItem ? null : item;
    }

    public static Item original(ItemStack replica) {
        return original(replica.get(ModContent.REPLICA_OF));
    }

    public static FilamentMaterial material(ItemStack stack) {
        Integer m = stack.get(ModContent.MATERIAL);
        return FilamentMaterial.byOrdinal(m == null ? 0 : m);
    }

    @Override
    public Component getName(ItemStack stack) {
        Item orig = original(stack);
        return orig == null ? super.getName(stack) : new ItemStack(orig).getHoverName();
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        // small and grey: easy to miss, which is the point
        tooltip.add(Component.translatable("tooltip.printcraft.replica",
                Component.translatable(material(stack).translationKey())).withStyle(ChatFormatting.DARK_GRAY));
    }

    private static SoundEvent sound(FilamentMaterial m) {
        return switch (m) {
            case TPU -> SoundEvents.SLIME_SQUISH_SMALL;
            case METAL -> SoundEvents.CHAIN_HIT;
            case MINERAL -> SoundEvents.AMETHYST_BLOCK_HIT;
            case CARBON -> SoundEvents.BAMBOO_WOOD_HIT;
            default -> SoundEvents.SCAFFOLDING_HIT;
        };
    }

    private static float pitch(FilamentMaterial m) {
        return m == FilamentMaterial.TPU ? 1.9f : 1.3f;
    }

    /** Right-click: TPU ones squeak, the others just make a hollow plastic noise. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        FilamentMaterial m = material(stack);
        level.playSound(player, player.blockPosition(), sound(m), SoundSource.PLAYERS, 0.8f,
                pitch(m) + (level.random.nextFloat() - 0.5f) * 0.2f);
        player.getCooldowns().addCooldown(this, 6);
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    /** Hitting someone with it does no more than a fist; a TPU one squeaks. */
    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        FilamentMaterial m = material(stack);
        attacker.level().playSound(null, target.blockPosition(), sound(m), SoundSource.PLAYERS, 1.0f, pitch(m));
        return true;
    }
}
