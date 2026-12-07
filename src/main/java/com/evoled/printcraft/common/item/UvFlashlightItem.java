package com.evoled.printcraft.common.item;

import com.evoled.printcraft.common.Glow;
import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.component.GlowCharge;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.List;

/**
 * UV Flashlight: a handheld blacklight. Right-click (or the Phone flashlight key / F) switches it on;
 * while held and on, anything glow-in-the-dark it points at charges up instantly - prints, printed
 * blocks and dropped glow items. With Veil it casts a real violet beam; with Iris it lights its holder.
 */
public class UvFlashlightItem extends Item {
    /** How far the beam reaches, in blocks. */
    public static final double RANGE = 18;
    private static final Vector3f UV = new Vector3f(0.55f, 0.3f, 1.0f);

    public UvFlashlightItem(Properties properties) {
        super(properties);
    }

    public static boolean isOn(ItemStack stack) {
        return stack.getOrDefault(ModContent.FLASHLIGHT, false);
    }

    /** Switches it on or off (shared with the flashlight key). */
    public static void toggle(Player player, ItemStack stack) {
        boolean on = !isOn(stack);
        if (on) {
            stack.set(ModContent.FLASHLIGHT, true);
        } else {
            stack.remove(ModContent.FLASHLIGHT);
        }
        player.level().playSound(null, player.blockPosition(), SoundEvents.STONE_BUTTON_CLICK_ON, SoundSource.PLAYERS,
                0.35f, on ? 1.9f : 1.5f);
        player.displayClientMessage(Component.translatable(on ? "message.printcraft.uv_on" : "message.printcraft.uv_off"), true);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide) {
            toggle(player, stack);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (level.isClientSide || !isOn(stack) || level.getGameTime() % 4 != 0 || !(entity instanceof LivingEntity holder)) {
            return;
        }
        if (!selected && holder.getOffhandItem() != stack) {
            return; // only shines while in a hand
        }
        Vec3 eye = holder.getEyePosition();
        Vec3 look = holder.getViewVector(1f);
        Vec3 up = Math.abs(look.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 right = look.cross(up).normalize();
        up = right.cross(look).normalize();
        double spread = 0.14; // about an 8 degree cone
        double[][] rays = {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        long now = level.getGameTime();
        for (double[] r : rays) {
            Vec3 dir = look.add(right.scale(r[0] * spread)).add(up.scale(r[1] * spread)).normalize();
            Vec3 end = eye.add(dir.scale(RANGE));
            BlockHitResult hit = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, holder));
            if (hit.getType() == HitResult.Type.BLOCK) {
                Glow.uvCharge(level, hit.getBlockPos());
                end = hit.getLocation();
            }
            // glow items lying in the beam
            AABB along = new AABB(eye, end).inflate(0.6);
            for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, along, e -> Glow.glowingItem(e.getItem()))) {
                ItemStack copy = item.getItem().copy();
                if (Glow.chargeItem(copy, GlowCharge.FULL, now)) {
                    item.setItem(copy);
                }
            }
        }
        // and whatever glow print is in the other hand
        Glow.chargeItem(holder.getMainHandItem() == stack ? holder.getOffhandItem() : holder.getMainHandItem(), GlowCharge.FULL, now);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable(isOn(stack) ? "tooltip.printcraft.uv_flashlight.on" : "tooltip.printcraft.uv_flashlight.off")
                .withStyle(isOn(stack) ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.printcraft.uv_flashlight.use").withStyle(ChatFormatting.DARK_GRAY));
    }

    /** Iris's handheld-light hook (only called with Iris): a soft violet glow around the holder. */
    public int getLightEmission(Player player, ItemStack stack) {
        return isOn(stack) ? 6 : 0;
    }

    public Vector3f getLightColor(Player player, ItemStack stack) {
        return UV;
    }
}
