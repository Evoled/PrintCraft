package com.evoled.printcraft.common.block;

import com.evoled.printcraft.common.FilamentMaterial;
import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.item.PlasticItem;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import org.jetbrains.annotations.Nullable;

/**
 * A full-size block of printed plastic, laid by the Large-Format Printer. Its colour is the filament's
 * (stored in the block entity, applied as a tint) and its surface shows the material: layer lines,
 * brushed metal, gem sparkle, carbon weave... Breaking it gives back some plastic scrap.
 */
public class PrintedBlock extends BaseEntityBlock {
    public static final MapCodec<PrintedBlock> CODEC = simpleCodec(PrintedBlock::new);
    public static final IntegerProperty FINISH = IntegerProperty.create("finish", 0, 7);

    public PrintedBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FINISH, FilamentMaterial.FINISH_PLASTIC)
                .setValue(com.evoled.printcraft.common.Glow.PHOSPHOR, false).setValue(com.evoled.printcraft.common.Glow.GLOW, 0));
    }

    /** Glow-in-the-dark blocks charge in the light and fade in the dark (on random ticks). */
    @Override
    protected boolean isRandomlyTicking(BlockState state) {
        return state.getValue(com.evoled.printcraft.common.Glow.PHOSPHOR);
    }

    @Override
    protected void randomTick(BlockState state, net.minecraft.server.level.ServerLevel level, BlockPos pos,
                              net.minecraft.util.RandomSource random) {
        com.evoled.printcraft.common.Glow.randomTick(state, level, pos, random);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FINISH, com.evoled.printcraft.common.Glow.PHOSPHOR, com.evoled.printcraft.common.Glow.GLOW);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    public static BlockState stateFor(FilamentMaterial material) {
        return stateFor(material, false, 0);
    }

    /** A printed block in this material; glow-in-the-dark ones start with {@code charge} (0-4). */
    public static BlockState stateFor(FilamentMaterial material, boolean glow, int charge) {
        return ModContent.PRINTED_BLOCK.defaultBlockState().setValue(FINISH, material.finish())
                .setValue(com.evoled.printcraft.common.Glow.PHOSPHOR, glow)
                .setValue(com.evoled.printcraft.common.Glow.GLOW, glow ? Math.max(0, Math.min(com.evoled.printcraft.common.Glow.MAX, charge)) : 0);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new Entity(pos, state);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && !player.isCreative() && level.getBlockEntity(pos) instanceof Entity be) {
            ItemStack scrap = PlasticItem.of(ModContent.PLASTIC_SCRAP, be.material(), be.color(), 2);
            Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, scrap);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    /** Colour and material of one printed block. */
    public static class Entity extends BlockEntity {
        private int color = 0xD8D8D8;
        private int material;

        public Entity(BlockPos pos, BlockState state) {
            super(ModContent.PRINTED_BLOCK_BE, pos, state);
        }

        public int color() {
            return color;
        }

        public FilamentMaterial material() {
            return FilamentMaterial.byOrdinal(material);
        }

        public void set(int color, FilamentMaterial material) {
            this.color = color & 0xFFFFFF;
            this.material = material.ordinal();
            setChanged();
            if (level != null && !level.isClientSide) {
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
            }
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putInt("Color", color);
            tag.putInt("Material", material);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            int old = color;
            color = tag.contains("Color") ? tag.getInt("Color") : 0xD8D8D8;
            material = tag.getInt("Material");
            if (level != null && level.isClientSide && old != color) {
                // the tint is baked into the chunk mesh: ask for a re-mesh with the new colour
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 8);
            }
        }

        @Override
        public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
            CompoundTag tag = new CompoundTag();
            tag.putInt("Color", color);
            tag.putInt("Material", material);
            return tag;
        }

        @Nullable
        @Override
        public Packet<ClientGamePacketListener> getUpdatePacket() {
            return ClientboundBlockEntityDataPacket.create(this);
        }
    }
}
