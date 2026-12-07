package com.evoled.printcraft.common.block;

import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.component.PrintedModelData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

public class PrintedModelBlockEntity extends BlockEntity {
    @Nullable
    private PrintedModelData model;
    @Nullable
    private VoxelShape shape;

    // client-side render cache, owned by the renderer
    @Nullable
    public Object clientRenderCache;
    @Nullable
    public PrintedModelData clientRenderModel;

    public PrintedModelBlockEntity(BlockPos pos, BlockState state) {
        super(ModContent.PRINTED_MODEL_BE, pos, state);
    }

    @Nullable
    public PrintedModelData model() {
        return model;
    }

    public void setModel(@Nullable PrintedModelData model) {
        this.model = model;
        this.shape = null;
        setChanged();
    }

    /** Collision/outline shape: the bounding box of the printed voxels. */
    @Nullable
    public VoxelShape shape() {
        if (shape == null && model != null) {
            int[] b = model.bounds();
            if (b == null) {
                return null;
            }
            double r = model.resolution();
            double sc = model.scale(), off = (1 - sc) / 2;
            // life-size statues are bigger than the block: keep the hitbox to the base block (and a bit up)
            double x0 = Math.max(0, off + b[0] / r * sc), x1 = Math.min(1, off + b[3] / r * sc);
            double z0 = Math.max(0, off + b[2] / r * sc), z1 = Math.min(1, off + b[5] / r * sc);
            double y0 = b[1] / r * sc, y1 = Math.min(1.5, b[4] / r * sc);
            if (x1 - x0 < 0.05 || z1 - z0 < 0.05 || y1 - y0 < 0.05) {
                x0 = 0.25;
                x1 = 0.75;
                z0 = 0.25;
                z1 = 0.75;
                y0 = 0;
                y1 = Math.max(0.5, y1);
            }
            // turn the outline with the model: exact for quarter turns, the box round it for the rest
            int rot = getBlockState().hasProperty(PrintedModelBlock.ROTATION) ? getBlockState().getValue(PrintedModelBlock.ROTATION) : 0;
            double a = Math.toRadians(rot * 22.5);
            double cos = Math.cos(a), sin = Math.sin(a);
            double minX = 1, maxX = 0, minZ = 1, maxZ = 0;
            for (double[] c : new double[][]{{x0, z0}, {x1, z0}, {x0, z1}, {x1, z1}}) {
                double px = c[0] - 0.5, pz = c[1] - 0.5;
                // same turn as the renderer (degrees about Y, clockwise seen from above)
                double rx = px * cos - pz * sin, rz = px * sin + pz * cos;
                minX = Math.min(minX, rx + 0.5);
                maxX = Math.max(maxX, rx + 0.5);
                minZ = Math.min(minZ, rz + 0.5);
                maxZ = Math.max(maxZ, rz + 0.5);
            }
            shape = Shapes.box(Math.max(0, minX), y0, Math.max(0, minZ), Math.min(1, maxX), y1, Math.min(1, maxZ));
        }
        return shape;
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        PrintedModelData data = input.get(ModContent.PRINTED_MODEL);
        if (data != null) {
            this.model = data;
            this.shape = null;
        }
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder builder) {
        super.collectImplicitComponents(builder);
        if (model != null) {
            builder.set(ModContent.PRINTED_MODEL, model);
        }
        // a glow print keeps its charge when broken
        BlockState st = getBlockState();
        if (level != null && st.hasProperty(com.evoled.printcraft.common.Glow.PHOSPHOR) && st.getValue(com.evoled.printcraft.common.Glow.PHOSPHOR)) {
            builder.set(ModContent.GLOW_CHARGE, com.evoled.printcraft.common.Glow.fromBlockState(st.getValue(com.evoled.printcraft.common.Glow.GLOW), level.getGameTime()));
        }
    }

    @Override
    public void removeComponentsFromTag(CompoundTag tag) {
        super.removeComponentsFromTag(tag);
        tag.remove("Model");
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (model != null) {
            PrintedModelData.CODEC.encodeStart(NbtOps.INSTANCE, model).result().ifPresent(t -> tag.put("Model", t));
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("Model")) {
            model = PrintedModelData.CODEC.parse(NbtOps.INSTANCE, tag.get("Model")).result().orElse(null);
        } else {
            model = null;
        }
        shape = null;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
