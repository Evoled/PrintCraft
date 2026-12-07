package com.evoled.printcraft.common;

import com.evoled.printcraft.common.component.PrintedModelData;
import com.evoled.printcraft.common.storage.ModelFile;
import com.evoled.printcraft.core.VoxelModel;
import net.minecraft.world.item.Item;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;

/**
 * Functional parts you print to craft the big printers' hot ends and nozzles. Each one is a
 * PrintCraft G-code file ("Part - Fan Duct.gcode" ...) written into the gcode folder; printed in a
 * heat-resistant filament (ABS, PETG or Carbon) and without shape-changing defects, it comes off the
 * bed as the part item instead of a model.
 */
public final class PrintedParts {
    public static final int RES = 16;

    /** One part: its item, the file name, and the voxels. */
    public record Part(String id, String fileName, Shape shape) {
        public Item item() {
            return BuiltInItem.get(id);
        }
    }

    @FunctionalInterface
    public interface Shape {
        boolean filled(int x, int y, int z);
    }

    public static final List<Part> PARTS = List.of(
            // a hot-end fan duct: a hollow box shroud with a round fan opening on the front and a
            // ring-shaped outlet at the bottom that blows on the fresh plastic
            new Part("printed_fan_duct", "Part - Fan Duct", (x, y, z) -> {
                if (x < 3 || x > 12 || z < 3 || z > 12 || y > 11) {
                    return false;
                }
                boolean wall = x == 3 || x == 12 || z == 3 || z == 12 || y == 11;
                double dx = x - 7.5, dy = y - 7;
                if (z == 12 && dx * dx + dy * dy < 9) {
                    return false; // fan opening
                }
                if (y <= 1) {
                    double r = Math.hypot(x - 7.5, z - 7.5);
                    return r >= 2.5 && r <= 4.6; // outlet ring
                }
                double cx = x - 7.5, cz = z - 7.5;
                if (y == 11 && cx * cx + cz * cz < 4) {
                    return false; // hole for the hot end
                }
                return wall && y >= 2;
            }),
            // a gantry bracket: an L-shaped plate with ribs and four bolt holes
            new Part("printed_gantry_bracket", "Part - Gantry Bracket", (x, y, z) -> {
                if (x < 1 || x > 14 || z < 4 || z > 11) {
                    return false;
                }
                boolean base = y <= 2;
                boolean upright = z >= 9 && y <= 13;
                boolean rib = (x == 2 || x == 13) && y <= 13 - (11 - z) * 1.6 && z >= 4;
                if (!(base || upright || rib)) {
                    return false;
                }
                // bolt holes: two through the base, two through the upright
                if (base && (Math.hypot(x - 4.5, z - 6.5) < 1.2 || Math.hypot(x - 10.5, z - 6.5) < 1.2)) {
                    return false;
                }
                return !(upright && z >= 9 && (Math.hypot(x - 4.5, y - 9.5) < 1.2 || Math.hypot(x - 10.5, y - 9.5) < 1.2));
            }));

    private PrintedParts() {
    }

    /** The part a printed job's source names ("printcraft:printed_fan_duct"), or null. */
    @Nullable
    public static Part forSource(@Nullable String source) {
        if (source == null || !source.startsWith("printcraft:")) {
            return null;
        }
        String id = source.substring("printcraft:".length());
        for (Part p : PARTS) {
            if (p.id().equals(id)) {
                return p;
            }
        }
        return null;
    }

    /** True for the filaments a part next to a hot end can be printed in. */
    public static boolean heatResistant(FilamentMaterial m) {
        return m == FilamentMaterial.ABS || m == FilamentMaterial.PETG || m == FilamentMaterial.CARBON;
    }

    /** The part's PrintCraft G-code file text. */
    public static String gcode(Part part) {
        byte[] v = new byte[RES * RES * RES];
        for (int y = 0; y < RES; y++) {
            for (int z = 0; z < RES; z++) {
                for (int x = 0; x < RES; x++) {
                    if (part.shape().filled(x, y, z)) {
                        v[(y * RES + z) * RES + x] = 1;
                    }
                }
            }
        }
        int[] palette = new int[com.evoled.printcraft.core.GcodeParser.MAX_TOOLS];
        Arrays.fill(palette, PrintedModelData.NO_COLOR);
        palette[0] = 0xE8892B; // shown in orange: print it in ABS, PETG or Carbon
        PrintedModelData data = PrintedModelData.of(new VoxelModel(RES, v), palette, part.fileName())
                .withSource("printcraft:" + part.id());
        return ModelFile.toGcode(data);
    }

    /** Looks items up by id (avoids touching ModContent from this class's static init). */
    private static final class BuiltInItem {
        static Item get(String id) {
            return net.minecraft.core.registries.BuiltInRegistries.ITEM.get(com.evoled.printcraft.PrintCraft.id(id));
        }
    }
}
