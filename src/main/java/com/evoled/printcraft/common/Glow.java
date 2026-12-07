package com.evoled.printcraft.common;

import com.evoled.printcraft.common.block.PrintedBlock;
import com.evoled.printcraft.common.block.PrintedModelBlock;
import com.evoled.printcraft.common.component.GlowCharge;
import com.evoled.printcraft.common.component.PrintedModelData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * Glow-in-the-dark (phosphorescent) filament. Prints made with it soak up light - daylight outside,
 * a bright lamp, or instantly from a UV light - and then glow in the dark, fading over several minutes.
 * <ul>
 *   <li>Placed prints and printed blocks keep their charge in the block state ({@link #GLOW}, 0-4),
 *       updated on random ticks, and give off a little real light.</li>
 *   <li>Print items keep a {@link GlowCharge} that fades on its own with time; they charge while held
 *       in the hand or lying on the ground in the light.</li>
 * </ul>
 * Per tool, glow is a bit on the material value ({@link #BIT}), so it travels with prints, G-code jobs
 * and saved models without any format change.
 */
public final class Glow {
    /** Set on a tool's material value when its filament glows. */
    public static final int BIT = 0x40;
    public static final int MAX = 4;
    /** Light given off at each glow level: faint, like real glow-in-the-dark plastic. */
    public static final int[] LIGHT = {0, 2, 3, 5, 7};
    public static final BooleanProperty PHOSPHOR = BooleanProperty.create("phosphor");
    public static final IntegerProperty GLOW = IntegerProperty.create("glow", 0, MAX);
    /** Ticks for an item's glow to halve. */
    private static final double HALF_LIFE = 2400;

    private Glow() {
    }

    public static boolean isGlow(int materialValue) {
        return materialValue >= 0 && (materialValue & BIT) != 0;
    }

    public static int encode(FilamentMaterial material, boolean glow) {
        return material.ordinal() | (glow ? BIT : 0);
    }

    /** Any tool of this model printed in glow filament. */
    public static boolean hasGlow(PrintedModelData data) {
        if (data == null) {
            return false;
        }
        int[] mats = data.materials();
        for (int m : mats) {
            if (isGlow(m)) {
                return true;
            }
        }
        return false;
    }

    public static boolean glowSpool(ItemStack spool) {
        return spool.getOrDefault(ModContent.GLOW, false);
    }

    // ------------------------------------------------------------------ light around a spot

    /**
     * The glow level the light here charges to: full in daylight under the open sky, part-way next to
     * torches and lamps, nothing in the dark.
     */
    public static int exposure(Level level, BlockPos pos) {
        int sky = level.getBrightness(LightLayer.SKY, pos) - level.getSkyDarken();
        int block = level.getBrightness(LightLayer.BLOCK, pos);
        int target = 0;
        if (sky >= 12) {
            target = MAX;
        } else if (sky >= 8) {
            target = 3;
        }
        if (block >= 13) {
            target = Math.max(target, 3);
        } else if (block >= 11) {
            target = Math.max(target, 2);
        }
        return target;
    }

    /** Brightest of the six sides of a block (its own glow doesn't count: it never reaches 11). */
    public static int blockExposure(Level level, BlockPos pos) {
        int best = 0;
        for (Direction d : Direction.values()) {
            BlockPos n = pos.relative(d);
            if (!level.getBlockState(n).isSolidRender(level, n)) {
                best = Math.max(best, exposure(level, n));
            }
        }
        return best;
    }

    // ------------------------------------------------------------------ blocks

    /** Random tick of a glowing block: charge up in the light, fade slowly in the dark. */
    public static void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!state.hasProperty(PHOSPHOR) || !state.getValue(PHOSPHOR)) {
            return;
        }
        int now = state.getValue(GLOW);
        int target = blockExposure(level, pos);
        int next = now;
        if (target > now) {
            next = target;
        } else if (now > 0 && target < now && random.nextBoolean()) {
            next = now - 1;
        }
        if (next != now) {
            level.setBlock(pos, state.setValue(GLOW, next), 2);
        }
    }

    /** UV light on a block: fully charged at once. True if it was a glowing block. */
    public static boolean uvCharge(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if ((state.getBlock() instanceof PrintedBlock || state.getBlock() instanceof PrintedModelBlock)
                && state.hasProperty(PHOSPHOR) && state.getValue(PHOSPHOR)) {
            if (state.getValue(GLOW) < MAX) {
                level.setBlock(pos, state.setValue(GLOW, MAX), 2);
            }
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ items

    /** Charge (0 to {@link GlowCharge#FULL}) an item has right now, faded since it was last charged. */
    public static int itemLevel(ItemStack stack, long gameTime) {
        GlowCharge c = stack.get(ModContent.GLOW_CHARGE);
        if (c == null || c.level() <= 0) {
            return 0;
        }
        long dt = Math.max(0, gameTime - c.time());
        return (int) Math.round(c.level() * Math.pow(0.5, dt / HALF_LIFE));
    }

    /** Block glow level (0-4) an item would have if placed now. */
    public static int itemGlowState(ItemStack stack, long gameTime) {
        return (int) Math.ceil(itemLevel(stack, gameTime) * MAX / (double) GlowCharge.FULL);
    }

    /** Charges an item towards {@code level} (never down); true if it changed. */
    public static boolean chargeItem(ItemStack stack, int level, long gameTime) {
        int now = itemLevel(stack, gameTime);
        if (level > now + 20) {
            stack.set(ModContent.GLOW_CHARGE, new GlowCharge(Math.min(GlowCharge.FULL, level), gameTime));
            return true;
        }
        return false;
    }

    /** The charge a block's glow level stands for, for the item it drops. */
    public static GlowCharge fromBlockState(int glow, long gameTime) {
        return new GlowCharge(glow * GlowCharge.FULL / MAX, gameTime);
    }

    /** An item held by or lying near {@code holder} soaks up the light there; true if it changed. */
    public static boolean exposeItem(ItemStack stack, Level level, Entity holder) {
        int target = exposure(level, holder.blockPosition().above());
        return target > 0 && chargeItem(stack, target * GlowCharge.FULL / MAX, level.getGameTime());
    }

    /** Light (0-15) a held glow print gives its holder with shader hand lights (Iris). */
    public static int heldLight(ItemStack stack, Level level) {
        return level == null || !glowingItem(stack) ? 0 : Math.round(itemLevel(stack, level.getGameTime()) * 7f / GlowCharge.FULL);
    }

    /** Server tick: glow prints lying on the ground charge in the light like held ones. */
    public static void tickItemEntities(ServerLevel level) {
        if (level.getGameTime() % 40 != 0) {
            return;
        }
        for (Entity e : level.getAllEntities()) {
            if (e instanceof net.minecraft.world.entity.item.ItemEntity item && glowingItem(item.getItem())) {
                ItemStack copy = item.getItem().copy();
                if (exposeItem(copy, level, item)) {
                    item.setItem(copy);
                }
            }
        }
    }

    /** Shared by glow print items: charge while held in either hand. */
    public static void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (level.isClientSide || level.getGameTime() % 20 != 0 || !glowingItem(stack)) {
            return;
        }
        boolean inHand = selected || (entity instanceof net.minecraft.world.entity.LivingEntity le && le.getOffhandItem() == stack);
        if (inHand) {
            exposeItem(stack, level, entity);
        }
    }

    /** Does this item hold a glowing print? */
    public static boolean glowingItem(ItemStack stack) {
        PrintedModelData data = stack.get(ModContent.PRINTED_MODEL);
        return data != null && hasGlow(data);
    }
}
