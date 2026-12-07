package com.evoled.printcraft.common.block;

import com.evoled.printcraft.PrintCraft;
import com.evoled.printcraft.common.FilamentMaterial;
import com.evoled.printcraft.common.MixerRules;
import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.PrinterState.Mode;
import com.evoled.printcraft.common.PrinterState.Problem;
import com.evoled.printcraft.common.PrinterTier;
import com.evoled.printcraft.common.SpeedMode;
import com.evoled.printcraft.common.component.PrintedModelData;
import com.evoled.printcraft.common.energy.EnergyBuffer;
import com.evoled.printcraft.common.energy.PowerAcceptor;
import com.evoled.printcraft.common.item.BedPlateItem;
import com.evoled.printcraft.common.item.FilamentSpoolItem;
import com.evoled.printcraft.common.item.HotendItem;
import com.evoled.printcraft.common.item.NozzleItem;
import com.evoled.printcraft.common.item.PlasticItem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import com.evoled.printcraft.common.menu.PrinterMenu;
import com.evoled.printcraft.core.ColorMix;
import com.evoled.printcraft.core.GcodeParser;
import com.evoled.printcraft.core.ParsedGcode;
import com.evoled.printcraft.core.PrintPlan;
import com.evoled.printcraft.core.VoxelModel;
import com.evoled.printcraft.core.Voxelizer;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * The printer's brain.
 *
 * <ul>
 *   <li>Electric: heaters and motors draw from an internal buffer fed by generators, solar panels or
 *       other mods' cables. No power = heaters off and the print stalls.</li>
 *   <li>Temperatures: nozzle and bed have user-set targets (defaulting to the filament's recommended
 *       values at start). Too cold a nozzle stalls the print; a bed outside the filament's range hurts
 *       first-layer adhesion.</li>
 *   <li>Bed levelling: four corner offsets drift after prints. Basic/Pro are levelled by hand with
 *       the corner knobs; Industrial/Tool Changer probe and compensate automatically.</li>
 *   <li>First layers can detach (print fails) based on plate type, bed temperature, levelling, wet
 *       filament, enclosure and speed mode.</li>
 *   <li>Wear: nozzles per voxel, hot-ends per hot second, plates per print.</li>
 * </ul>
 */
public class PrinterBlockEntity extends BlockEntity implements WorldlyContainer, MenuProvider, PowerAcceptor,
        com.evoled.printcraft.common.DeviceInfo.Device {
    // ================================================================== network identity

    private final com.evoled.printcraft.common.DeviceInfo device = new com.evoled.printcraft.common.DeviceInfo();

    @Override
    public com.evoled.printcraft.common.DeviceInfo device() {
        return device;
    }

    @Override
    public String deviceKind() {
        return tier().id().equals("delta_xl") ? "DeltaXL" : Character.toUpperCase(tier().id().charAt(0)) + tier().id().substring(1);
    }

    @Override
    public void deviceChanged() {
        setChanged();
        syncNow();
    }

    // ------------------------------------------------------------------ slots
    public static final int SLOT_SPOOL_0 = 0;
    public static final int SLOT_PLATE = 4;
    public static final int SLOT_OUTPUT = 5;
    public static final int SLOT_NOZZLE = 6;
    public static final int SLOT_HOTEND = 7;
    public static final int SIZE = 8;

    // ------------------------------------------------------------------ tuning
    public static final double AMBIENT = 20.0;
    private static final double NOZZLE_COOL = 0.35;
    private static final double BED_COOL = 0.08;
    private static final int SYNC_INTERVAL = 5;
    public static final int MAX_GCODE_CHARS = 32 * 1024 * 1024;
    public static final long ENERGY_CAPACITY = 100_000;
    public static final long ENERGY_MAX_INSERT = 2_000;
    private static final int E_NOZZLE_HEAT = 12, E_NOZZLE_HOLD = 3, E_BED_HEAT = 20, E_BED_HOLD = 5, E_STANDBY = 1;
    public static final int AUTO_LEVEL_TICKS = 120;
    private static final int CORNER_LIMIT = 60;
    /** Good-enough levelling tolerance, hundredths of a mm. */
    public static final int LEVEL_TOLERANCE = 4;

    // ------------------------------------------------------------------ synced data layout
    public static final int DATA_MODE = 0, DATA_PROBLEM = 1, DATA_PROBLEM_ARG = 2, DATA_NOZZLE_T = 3,
            DATA_NOZZLE_TARGET = 4, DATA_BED_T = 5, DATA_BED_TARGET = 6, DATA_CHAMBER_T = 7, DATA_PROGRESS_LO = 8,
            DATA_PROGRESS_HI = 9, DATA_TOTAL_LO = 10, DATA_TOTAL_HI = 11, DATA_ACTIVE_TOOL = 12, DATA_TIER = 13,
            DATA_HAS_AMS = 14, DATA_X_LO = 15, DATA_X_HI = 16, DATA_Y = 17, DATA_Z_LO = 18, DATA_Z_HI = 19,
            DATA_RES = 20, DATA_SPEED = 21, DATA_CORNER_0 = 22, DATA_LEVEL_COMP = 26, DATA_AUTO_LEVEL = 27,
            DATA_ENERGY = 28, DATA_ENERGY_USE = 29, DATA_LEVEL_TICKS = 30, DATA_NOZZLE_HEALTH = 31,
            DATA_HOTEND_HEALTH = 32, DATA_PLATE_HEALTH = 33, DATA_QUALITY = 34, DATA_ENERGY_HUNDREDS = 35,
            DATA_PRINTS = 36, DATA_WASTE = 37, DATA_LEVEL_CORNER = 38, DATA_AREA = 39, DATA_GANTRY = 40, DATA_MONITOR = 41, DATA_COUNT = 42;

    // ------------------------------------------------------------------ menu buttons
    public static final int BUTTON_START = 0, BUTTON_PAUSE = 1, BUTTON_STOP = 2, BUTTON_UNLOAD = 3,
            BUTTON_NOZZLE_DOWN = 10, BUTTON_NOZZLE_UP = 11, BUTTON_BED_DOWN = 12, BUTTON_BED_UP = 13,
            BUTTON_NOZZLE_OFF = 14, BUTTON_BED_OFF = 15, BUTTON_RECOMMENDED = 16, BUTTON_SPEED_0 = 20,
            BUTTON_KNOB_0 = 30, BUTTON_AUTO_LEVEL = 40, BUTTON_TOGGLE_AUTO_LEVEL = 41,
            BUTTON_SELECT_CORNER_0 = 50, BUTTON_PARK = 54, BUTTON_FINE_KNOB_0 = 60, BUTTON_AREA = 70, BUTTON_SUPPORTS = 80, BUTTON_DETACH_MONITOR = 90,
            /** Delta XL monitor: 1000 + port * 100 + file index prints that file. */
            BUTTON_MONITOR = 1000;

    // ------------------------------------------------------------------ state
    private NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
    private final EnergyBuffer energy = new EnergyBuffer(ENERGY_CAPACITY, ENERGY_MAX_INSERT, this::setChanged);

    @Nullable
    private PrintedModelData job;
    @Nullable
    private int[] plan;
    /** Print supports under overhangs (a setting; can't change mid-print). */
    private boolean supports;
    /** The voxels actually printed: the job plus supports if they're on. */
    @Nullable
    private byte[] printVoxels;
    /** Overhanging voxels per layer of the job (for droop and curl without supports). */
    @Nullable
    private int[] overhangs;
    /** Grams of support printed per tool, snapped off as scrap when the part comes off. */
    private final double[] supportGrams = new double[GcodeParser.MAX_TOOLS];
    private int progress;
    private double progressAcc;
    private double nozzleTemp = AMBIENT;
    private int nozzleTarget;
    private double bedTemp = AMBIENT;
    private int bedTarget;
    private double chamberTemp = AMBIENT;
    private Mode mode = Mode.IDLE;
    private Problem problem = Problem.NONE;
    private int problemArg;
    private int activeTool = -1;
    private int activeSource = -1;
    private int swapTicks;
    private final int[] palette = new int[GcodeParser.MAX_TOOLS];
    // ---- what's on the bed after a print, and things that went wrong during it
    /** The finished (or stopped) part sitting on the bed until it's taken off. */
    @Nullable
    private PrintedModelData bedPart;
    /** A failed print's tangle of plastic is on the bed. */
    private boolean messOnBed;
    private int messColor = 0xD8D8D8;
    private int messSeed;
    /** Plastic scrap from a failed print, handed over when the bed is cleared. */
    private final List<ItemStack> messScrap = new ArrayList<>();
    /** {@link com.evoled.printcraft.core.PrintDefects} picked up during this print. */
    private int defects;
    private int defectSeed;
    /** The layer shift came from an overhang curling up (not Ludicrous speed). */
    private boolean curlShift;
    private int shiftLayer, shiftX, shiftZ;
    /** Nobody within this many blocks = unattended: spaghetti can happen. */
    public static final int UNATTENDED_RANGE = 24;
    /** Client: renderer smoothing of the head/bed when parking and presenting the part. */
    public float[] clientPark;
    public Object clientBedCache;
    public Object clientBedKey;

    /** Filament material printed with each tool this job (ordinal, -1 = not yet printed). */
    private final int[] materialsUsed = filled(-1);
    private final double[] gramDebt = new double[GcodeParser.MAX_TOOLS];
    private double nozzleWearDebt;
    private int hotTicks;
    private SpeedMode speedMode = SpeedMode.STANDARD;
    private final int[] corners = new int[4];
    private boolean levelInitialized;
    private boolean levelCompensated;
    private boolean autoLevelBeforePrint = true;
    private int levelTicks;
    /** Game time levelling started, so clients can animate the probe. */
    private long levelStartTick;
    private boolean printAfterLevel;
    private int lastLayerChecked = -1;
    private double lastQuality = 1.0;
    private int energyUse;
    /** Set when power ran out: stay off until the buffer has charged enough to run properly. */
    private boolean charging;
    private int printsDone;
    private final double[] wasteDebt = new double[GcodeParser.MAX_TOOLS];
    /** Tool changer: which filament source is loaded in each head (-1 = none yet this print). */
    private final int[] headLoaded = {-1, -1, -1, -1};
    /** Colour Mixer upgrade installed on the toolhead. */
    private boolean mixer;
    /** Per tool: colour to mix from the loaded filaments (mixer only), or -1 to print a spool as-is. */
    private final int[] mixTargets = filled(-1);
    /** Client: cache of mixed colours for the renderer. */
    private final int[] clientMixCache = filled(-2);
    private int clientMixKey;

    /** Client: material printed with each tool so far (for surface finishes). */
    public int[] clientMaterials() {
        return materialsUsed.clone();
    }

    private static int[] filled(int v) {
        int[] a = new int[GcodeParser.MAX_TOOLS];
        Arrays.fill(a, v);
        return a;
    }
    /** Total purge/prime waste this printer has pushed out, in grams. */
    private double wasteGrams;
    /** Manual levelling: the corner the head has moved to for the paper test (-1 = parked). */
    private int levelCorner = -1;
    public int clientLevelCorner = -1;
    public float clientLvlU = 0.08f, clientLvlV = 0.08f;
    private double lastRate;
    private boolean jobDirty = true;
    private boolean needsSync;
    private int syncTimer;
    private boolean loading;
    private String lastMessage = "";

    // ---- client-side mirrors (filled from sync packets)
    public final int[] clientSpoolColors = {-1, -1, -1, -1, -1, -1, -1, -1};
    public int clientActiveSource = -1;
    /** Colours of the spools physically loaded in the printer's own slots. */
    public final int[] clientOwnColors = {-1, -1, -1, -1};
    /** How full each own spool is (0..1), so the renderer can shrink the filament as it's used. */
    public final float[] clientOwnFill = {1f, 1f, 1f, 1f};
    public int clientResolution;
    public double clientRate;
    public double clientShownProgress = -1;
    public long clientLastFrame;
    public float clientSpin;

    // ---- client-side render cache (owned by the renderer / screen)
    @Nullable
    public Object clientRenderCache;
    public int clientRenderCount = -1;
    @Nullable
    public PrintedModelData clientRenderModel;

    private final ContainerData dataAccess = new ContainerData() {
        @Override
        public int get(int index) {
            BlockPos p = worldPosition;
            if (index >= DATA_CORNER_0 && index < DATA_CORNER_0 + 4) {
                return corners[index - DATA_CORNER_0];
            }
            return switch (index) {
                case DATA_MODE -> mode.ordinal();
                case DATA_PROBLEM -> problem.ordinal();
                case DATA_PROBLEM_ARG -> problemArg;
                case DATA_NOZZLE_T -> (int) Math.round(nozzleTemp);
                case DATA_NOZZLE_TARGET -> nozzleTarget;
                case DATA_BED_T -> (int) Math.round(bedTemp);
                case DATA_BED_TARGET -> bedTarget;
                case DATA_CHAMBER_T -> (int) Math.round(chamberTemp);
                case DATA_PROGRESS_LO -> progress & 0xFFFF;
                case DATA_PROGRESS_HI -> progress >>> 16;
                case DATA_TOTAL_LO -> totalVoxels() & 0xFFFF;
                case DATA_TOTAL_HI -> totalVoxels() >>> 16;
                case DATA_ACTIVE_TOOL -> activeTool;
                case DATA_TIER -> tier().ordinal();
                case DATA_HAS_AMS -> amsUnits().size();
                case DATA_X_LO -> p.getX() & 0xFFFF;
                case DATA_X_HI -> (p.getX() >>> 16) & 0xFFFF;
                case DATA_Y -> p.getY();
                case DATA_Z_LO -> p.getZ() & 0xFFFF;
                case DATA_Z_HI -> (p.getZ() >>> 16) & 0xFFFF;
                case DATA_RES -> effectiveResolution();
                case DATA_SPEED -> speedMode.ordinal();
                case DATA_LEVEL_COMP -> levelCompensated ? 1 : 0;
                case DATA_AUTO_LEVEL -> autoLevelBeforePrint ? 1 : 0;
                case DATA_ENERGY -> (int) (energy.fraction() * 1000);
                case DATA_ENERGY_USE -> charging ? -1 : energyUse;
                case DATA_LEVEL_TICKS -> levelTicks;
                case DATA_NOZZLE_HEALTH -> health(items.get(SLOT_NOZZLE));
                case DATA_HOTEND_HEALTH -> health(items.get(SLOT_HOTEND));
                case DATA_PLATE_HEALTH -> health(items.get(SLOT_PLATE));
                case DATA_QUALITY -> (int) Math.round(estimateQuality() * 100);
                case DATA_ENERGY_HUNDREDS -> (int) Math.min(Short.MAX_VALUE, energy.amount() / 100);
                case DATA_PRINTS -> Math.min(Short.MAX_VALUE, printsDone);
                case DATA_WASTE -> (int) Math.min(Short.MAX_VALUE, Math.round(wasteGrams));
                case DATA_LEVEL_CORNER -> levelCorner;
                case DATA_AREA -> areaSize;
                case DATA_GANTRY -> gantryMask();
                case DATA_MONITOR -> hasMonitor() ? 1 : 0;
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {
        }

        @Override
        public int getCount() {
            return DATA_COUNT;
        }
    };

    public PrinterBlockEntity(BlockPos pos, BlockState state) {
        super(ModContent.PRINTER_BE, pos, state);
        Arrays.fill(palette, PrintedModelData.NO_COLOR);
    }

    // ================================================================== accessors

    public PrinterTier tier() {
        return getBlockState().getBlock() instanceof PrinterBlock pb ? pb.tier() : PrinterTier.BASIC;
    }

    public EnergyBuffer energyBuffer() {
        return energy;
    }

    @Nullable
    public NozzleItem.Size nozzle() {
        return items.get(SLOT_NOZZLE).getItem() instanceof NozzleItem n
                && com.evoled.printcraft.common.PrinterParts.nozzleFits(tier(), items.get(SLOT_NOZZLE)) ? n.size() : null;
    }

    public boolean hasHotend() {
        return com.evoled.printcraft.common.PrinterParts.hotendFits(tier(), items.get(SLOT_HOTEND));
    }

    @Nullable
    public BedPlateItem.Type plate() {
        return items.get(SLOT_PLATE).getItem() instanceof BedPlateItem p ? p.type() : null;
    }

    /** Detail with the current nozzle (capped by the tier). 0 = no nozzle. Large-format: the build area size. */
    public int effectiveResolution() {
        NozzleItem.Size n = nozzle();
        if (tier().worldPrinter()) {
            return n == null ? 0 : areaSize;
        }
        return n == null ? 0 : Math.min(n.resolution, tier().maxResolution);
    }

    // ================================================================== large-format (world) printing

    /** Build area edge in blocks (large-format printer). */
    private int areaSize = 16;
    /** Client: smoothed gantry head position (block units relative to the controller), for the renderer. */
    public float[] clientGantry;

    public int areaSize() {
        return areaSize;
    }

    public Direction facing() {
        return getBlockState().getValue(PrinterBlock.FACING);
    }

    /**
     * Where voxel {@code idx} of a {@code res}-sized model goes in the world: the build area sits in front
     * of the controller, centred on it, starting at its height. The model's front faces the controller.
     */
    public BlockPos worldVoxelPos(int idx, int res) {
        int x = idx % res, z = (idx / res) % res, y = idx / (res * res);
        Direction f = facing(), right = f.getClockWise();
        if (zoneBase != null) {
            // a custom zone marked out with the feet
            return zoneBase.relative(f, res - 1 - z).relative(right, x).above(y);
        }
        int half = res / 2;
        return worldPosition.relative(f, 1 + (res - 1 - z)).relative(right, x - half).above(y);
    }

    /** Custom zone: where voxel (x = 0, y = 0, z = far end) goes; null = the standard area in front. */
    @Nullable
    private BlockPos zoneBase;
    /** Custom zone: the four feet that mark it (near-left, near-right, far-left, far-right). */
    @Nullable
    private BlockPos[] zoneFeet;

    public boolean customZone() {
        return zoneBase != null;
    }

    /** The height the build starts at. */
    public int zoneFloorY() {
        return zoneBase != null ? zoneBase.getY() : worldPosition.getY();
    }

    /**
     * Uses four Gantry Feet standing at the corners of a rectangle as the build zone. The build is the
     * biggest square that fits inside them (up to 64), centred, starting at the feet's height. Returns a
     * message for the player.
     */
    public String setCustomZone(BlockPos[] corners) {
        if (mode.isRunning() || mode == Mode.PAUSED) {
            return "Can't move the build zone while printing";
        }
        Direction f = facing(), right = f.getClockWise();
        int fmin = Integer.MAX_VALUE, fmax = Integer.MIN_VALUE, rmin = Integer.MAX_VALUE, rmax = Integer.MIN_VALUE, y = Integer.MAX_VALUE;
        for (BlockPos c : corners) {
            int fc = c.getX() * f.getStepX() + c.getZ() * f.getStepZ(), rc = c.getX() * right.getStepX() + c.getZ() * right.getStepZ();
            fmin = Math.min(fmin, fc);
            fmax = Math.max(fmax, fc);
            rmin = Math.min(rmin, rc);
            rmax = Math.max(rmax, rc);
            y = Math.min(y, c.getY());
        }
        int depth = fmax - fmin - 1, width = rmax - rmin - 1;
        int size = Math.min(com.evoled.printcraft.core.VoxelModel.MAX_RESOLUTION, Math.min(depth, width));
        if (size < 4) {
            return "That zone is too small - the feet need at least 4 blocks between them";
        }
        int baseF = fmin + 1 + (depth - size) / 2, baseR = rmin + 1 + (width - size) / 2;
        zoneBase = fromAxes(f, right, baseF, baseR, y);
        zoneFeet = new BlockPos[]{fromAxes(f, right, fmin, rmin, cornerY(corners, f, right, fmin, rmin)),
                fromAxes(f, right, fmin, rmax, cornerY(corners, f, right, fmin, rmax)),
                fromAxes(f, right, fmax, rmin, cornerY(corners, f, right, fmax, rmin)),
                fromAxes(f, right, fmax, rmax, cornerY(corners, f, right, fmax, rmax))};
        areaSize = size;
        resetPlan();
        setChanged();
        syncNow();
        return "Build zone set: " + size + " x " + size + " x " + size
                + (depth != width || size < Math.max(depth, width) ? " (the biggest square that fits between the feet)" : "");
    }

    private static int cornerY(BlockPos[] corners, Direction f, Direction right, int fc, int rc) {
        for (BlockPos c : corners) {
            if (c.getX() * f.getStepX() + c.getZ() * f.getStepZ() == fc && c.getX() * right.getStepX() + c.getZ() * right.getStepZ() == rc) {
                return c.getY();
            }
        }
        return corners[0].getY();
    }

    /** A block position from distances along the printer's forward and right axes. */
    private static BlockPos fromAxes(Direction f, Direction right, int fc, int rc, int y) {
        return new BlockPos(fc * f.getStepX() + rc * right.getStepX(), y, fc * f.getStepZ() + rc * right.getStepZ());
    }

    /** Back to the standard area in front of the controller. */
    public void clearCustomZone() {
        zoneBase = null;
        zoneFeet = null;
    }

    /** The four corner positions where Gantry Feet must stand. */
    public BlockPos[] gantryFeet() {
        if (zoneFeet != null) {
            return zoneFeet.clone();
        }
        Direction f = facing(), right = f.getClockWise();
        int half = areaSize / 2;
        int left = -half - 1, rightSide = areaSize - half;
        return new BlockPos[]{
                worldPosition.relative(right, left),
                worldPosition.relative(right, rightSide),
                worldPosition.relative(f, areaSize + 1).relative(right, left),
                worldPosition.relative(f, areaSize + 1).relative(right, rightSide)};
    }

    /** Bit i set = foot i is in place. */
    public int gantryMask() {
        if (level == null || !tier().worldPrinter()) {
            return 15;
        }
        int mask = 0;
        BlockPos[] feet = gantryFeet();
        for (int i = 0; i < feet.length; i++) {
            if (level.getBlockState(feet[i]).is(ModContent.GANTRY_FOOT)) {
                mask |= 1 << i;
            }
        }
        return mask;
    }

    public boolean gantryComplete() {
        return gantryMask() == 15;
    }

    private void cycleArea() {
        if (mode.isRunning() || mode == Mode.PAUSED) {
            lastMessage = "Can't resize the build area while printing";
            return;
        }
        int[] sizes = PrinterTier.AREA_SIZES;
        int i = 0;
        while (i < sizes.length && sizes[i] != areaSize) {
            i++;
        }
        areaSize = sizes[(i + 1) % sizes.length];
        clearCustomZone(); // the size buttons go back to the standard area in front
        resetPlan();
        lastMessage = "Build area " + areaSize + "x" + areaSize + "x" + areaSize + " - move the gantry feet";
        setChanged();
        syncNow();
    }

    @Nullable
    public PrintedModelData job() {
        return job;
    }

    public int progress() {
        return progress;
    }

    public int totalVoxels() {
        int[] p = plan();
        return p == null ? 0 : p.length;
    }

    public Mode mode() {
        return mode;
    }

    public Problem problem() {
        return problem;
    }

    public int problemArg() {
        return problemArg;
    }

    /** Nozzle temperature (also used by the renderer for the glowing tip). */
    public double temperature() {
        return nozzleTemp;
    }

    public int nozzleTarget() {
        return nozzleTarget;
    }

    public double bedTemperature() {
        return bedTemp;
    }

    public int bedTarget() {
        return bedTarget;
    }

    public double chamberTemperature() {
        return chamberTemp;
    }

    public int activeTool() {
        return activeTool;
    }

    public SpeedMode speedMode() {
        return speedMode;
    }

    public boolean isLoading() {
        return loading;
    }

    public String lastMessage() {
        return lastMessage;
    }

    public int paletteColor(int tool) {
        return palette[tool];
    }

    public int corner(int i) {
        return corners[i];
    }

    public boolean levelCompensated() {
        return levelCompensated;
    }

    public long levelStartTick() {
        return levelStartTick;
    }

    public int printsDone() {
        return printsDone;
    }

    @Nullable
    public int[] plan() {
        if (job == null) {
            return null;
        }
        if (plan == null) {
            plan = PrintPlan.buildOrder(job.resolution(), printVoxels());
        }
        return plan;
    }

    /** The job's voxels plus support columns (when supports are on), in print order's terms. */
    @Nullable
    public byte[] printVoxels() {
        if (job == null) {
            return null;
        }
        if (printVoxels == null) {
            printVoxels = supportsActive() ? com.evoled.printcraft.core.Supports.withSupports(job.voxels(), job.resolution())
                    : job.voxels();
        }
        return printVoxels;
    }

    /** Supports apply to this printer's prints (they're on, and it isn't a world printer). */
    public boolean supportsActive() {
        return supports && !tier().worldPrinter();
    }

    public boolean supports() {
        return supports;
    }

    /** Turns supports on or off for the next print. */
    public void setSupports(boolean on) {
        if (mode.isRunning() || mode == Mode.PAUSED) {
            lastMessage = "Can't change supports in the middle of a print";
            syncNow();
            return;
        }
        if (supports != on) {
            supports = on;
            resetPlan();
            lastMessage = on ? "Supports on: overhangs get support, a little more filament"
                    : "Supports off: steep overhangs may sag or curl";
        }
        setChanged();
        syncNow();
    }

    private void resetPlan() {
        plan = null;
        printVoxels = null;
        overhangs = null;
    }

    /** Overhang voxels in each layer of the job. */
    private int[] overhangs() {
        if (overhangs == null) {
            overhangs = job == null ? new int[0]
                    : com.evoled.printcraft.core.Supports.overhangsPerLayer(job.voxels(), job.resolution());
        }
        return overhangs;
    }

    /** Support voxels this print adds (0 with supports off). */
    public int supportVoxels() {
        byte[] v = printVoxels();
        return v == null || job == null || v == job.voxels() ? 0 : com.evoled.printcraft.core.Supports.count(v);
    }

    public ContainerData dataAccess() {
        return dataAccess;
    }

    public int comparatorSignal() {
        if (!items.get(SLOT_OUTPUT).isEmpty()) {
            return 15;
        }
        if (mode == Mode.IDLE || job == null) {
            return 0;
        }
        int total = Math.max(1, totalVoxels());
        return 1 + Math.min(13, progress * 13 / total);
    }

    private static int health(ItemStack stack) {
        if (stack.isEmpty()) {
            return -1;
        }
        if (stack.getMaxDamage() <= 0) {
            return 100;
        }
        return 100 - stack.getDamageValue() * 100 / stack.getMaxDamage();
    }

    // ================================================================== power

    @Override
    public long acceptEnergy(long amount, boolean simulate) {
        return energy.insert(amount, simulate);
    }

    // ================================================================== levelling

    /** Worst corner error in hundredths of a mm after any auto compensation. */
    public int levelError() {
        int worst = 0;
        for (int c : corners) {
            worst = Math.max(worst, Math.abs(c));
        }
        if (tier().autoLevel && levelCompensated) {
            return worst / 10;
        }
        return worst;
    }

    private static double levelFactor(int errorHundredths) {
        double err = errorHundredths / 100.0;
        if (err <= LEVEL_TOLERANCE / 100.0) {
            return 1.0;
        }
        return Math.max(0.15, 1.0 - (err - LEVEL_TOLERANCE / 100.0) / 0.3);
    }

    private void driftBed() {
        if (level == null) {
            return;
        }
        int d = tier().levelDrift;
        for (int i = 0; i < 4; i++) {
            corners[i] = clampCorner(corners[i] + level.random.nextInt(d * 2 + 1) - d);
        }
        levelCompensated = false;
    }

    private static int clampCorner(int v) {
        return Math.max(-CORNER_LIMIT, Math.min(CORNER_LIMIT, v));
    }

    public void turnKnob(int corner, boolean raise) {
        turnKnob(corner, raise, 2);
    }

    /** Turns a bed-levelling knob; step is in hundredths of a mm. */
    public void turnKnob(int corner, boolean raise, int step) {
        if (corner < 0 || corner > 3 || mode.isRunning()) {
            return;
        }
        corners[corner] = clampCorner(corners[corner] + (raise ? step : -step));
        levelCompensated = false;
        if (level != null) {
            level.playSound(null, worldPosition, SoundEvents.UI_LOOM_SELECT_PATTERN, SoundSource.BLOCKS, 0.25f,
                    raise ? 1.4f : 1.2f);
        }
        setChanged();
    }

    /** Moves the head to a bed corner for the paper test (manual printers), or parks it (-1). */
    public void selectLevelCorner(int corner) {
        if (mode.isRunning() || tier().autoLevel) {
            return;
        }
        levelCorner = corner >= 0 && corner < 4 ? corner : -1;
        setChanged();
        syncNow();
    }

    public int levelCorner() {
        return levelCorner;
    }

    public boolean startAutoLevel() {
        if (!tier().autoLevel || (mode != Mode.IDLE && mode != Mode.FINISHED && mode != Mode.FAILED)) {
            return false;
        }
        mode = Mode.LEVELING;
        levelTicks = AUTO_LEVEL_TICKS;
        levelStartTick = level == null ? 0 : level.getGameTime();
        printAfterLevel = false;
        problem = Problem.NONE;
        setChanged();
        syncNow();
        return true;
    }

    // ================================================================== quality

    /** First-layer quality estimate 0..1 for the next voxel's spool (shown in the GUI). */
    public double estimateQuality() {
        if (job == null) {
            return lastQuality;
        }
        int[] p = plan();
        if (p == null || p.length == 0) {
            return 1.0;
        }
        int tool = com.evoled.printcraft.core.Supports.tool(printVoxels()[p[Math.min(progress, p.length - 1)]]);
        return quality(spoolFor(tool).stack());
    }

    private double quality(ItemStack spool) {
        if (!(spool.getItem() instanceof FilamentSpoolItem s)) {
            return 0;
        }
        FilamentMaterial m = s.material();
        PrinterTier tier = tier();
        double q = BedPlateItem.adhesion(items.get(SLOT_PLATE), m);
        q *= m.bedTempFactor(bedTemp);
        q *= levelFactor(levelError());
        if (m.prefersEnclosure && !tier.enclosed) {
            q *= 0.75;
        }
        q *= FilamentSpoolItem.qualityFactor(spool);
        q *= speedMode.quality;
        if (!tier.autoLevel && !tier.worldPrinter()) {
            q *= 0.9; // hand-levelled printers are fussier about the first layer
        }
        if (glueLeft > 0) {
            q += 0.2; // a coat of glue holds the first layer down
        }
        return Math.max(0, Math.min(1, q));
    }

    // ================================================================== job control

    public boolean loadJob(String name, VoxelModel model) {
        if (mode.isRunning() || mode == Mode.PAUSED) {
            lastMessage = "Printer is busy";
            return false;
        }
        int res = effectiveResolution();
        if (res == 0) {
            lastMessage = "Insert a nozzle first";
            return false;
        }
        if (model.resolution() != res) {
            lastMessage = "Model detail " + model.resolution() + " does not match the nozzle (" + res + ") - load it again";
            return false;
        }
        if (model.filledCount() == 0) {
            lastMessage = "Model is empty - no extrusion moves found";
            return false;
        }
        String clean = name == null ? "" : name.length() > 64 ? name.substring(0, 64) : name;
        job = PrintedModelData.of(model, blankPalette(), clean);
        Arrays.fill(mixTargets, -1); // a new job brings its own mix colours (if any)
        resetPlan();
        jobDirty = true;
        progress = 0;
        progressAcc = 0;
        mode = Mode.IDLE;
        problem = Problem.NONE;
        lastMessage = "Loaded " + clean;
        setChanged();
        syncNow();
        return true;
    }

    // ================================================================== colour mixer

    public boolean hasMixer() {
        return mixer || builtInMixer();
    }

    /** The Delta printers come with a CMYKW Colour Mixer built into the effector. */
    public boolean builtInMixer() {
        return tier().isDelta();
    }

    /** Fits the Colour Mixer upgrade. Returns false if this printer can't take one or already has it. */
    public boolean installMixer() {
        if (hasMixer() || !tier().supportsAms) {
            return false;
        }
        mixer = true;
        lastMessage = "Colour mixer installed";
        setChanged();
        syncNow();
        return true;
    }

    /** Takes the mixer off again (only while not printing). */
    public boolean removeMixer() {
        if (!mixer || builtInMixer() || mode.isRunning() || mode == Mode.PAUSED) {
            return false;
        }
        mixer = false;
        Arrays.fill(mixTargets, -1);
        lastMessage = "Colour mixer removed";
        setChanged();
        syncNow();
        return true;
    }

    /** Filament per voxel of the loaded job: life-size statues use scale^3 more plastic per voxel. */
    private double gramsPerJobVoxel() {
        if (job == null) {
            return tier().gramsPer(effectiveResolution());
        }
        int sc = job.scale();
        return tier().gramsPer(job.resolution()) * sc * sc * sc;
    }

    /** Sets the loaded job's size in blocks (life-size statues are 2 or 3 blocks). */
    public void setJobScale(int scale) {
        if (job != null && scale != job.scale()) {
            job = job.withScale(scale);
            jobDirty = true;
            setChanged();
            syncNow();
        }
    }

    private PrintedModelData widthOf;
    private double widthBlocks;

    /** Why this printer can't make the loaded job at its size, or null if it fits. */
    @org.jetbrains.annotations.Nullable
    public String sizeProblem() {
        if (job == null) {
            return null;
        }
        PrinterTier t = tier();
        if (job.scale() > t.buildBlocks()) {
            return job.scale() == 2 ? "This life-size statue needs a Delta or Delta XL printer"
                    : "This life-size statue needs a Delta XL printer (3 blocks tall)";
        }
        if (t.isDelta() && job.scale() > 1) {
            if (widthOf != job) {
                // the footprint only changes with the job, so work it out once (preflight runs every tick)
                int[] b = job.bounds();
                widthOf = job;
                widthBlocks = b == null ? 0 : Math.max(b[3] - b[0], b[5] - b[2]) / (double) job.resolution() * job.scale();
            }
            double w = widthBlocks;
            {
                if (w > t.buildDiameter() + 1e-6) {
                    return String.format(java.util.Locale.ROOT, "Too wide for this bed (%.1f blocks, max %.1f) - use a Delta XL",
                            w, t.buildDiameter());
                }
            }
        }
        return null;
    }

    /** Marks the loaded job as a scan of an item, so it prints as a replica of that item. */
    public void setJobSource(String itemId) {
        if (job != null && itemId != null && !itemId.equals(job.sourceItem())) {
            job = job.withSource(itemId);
            jobDirty = true;
            setChanged();
        }
    }

    /** Sets which tools of the loaded job are mixed, and to what colour (from the slicer). */
    public void setMixTargets(int[] targets) {
        Arrays.fill(mixTargets, -1);
        if (targets == null) {
            return;
        }
        for (int i = 0; i < Math.min(targets.length, mixTargets.length); i++) {
            // the mixer blends any colour; without one, only a creative any-colour spool can take it
            if (hasMixer() || anyColorTool(i)) {
                mixTargets[i] = targets[i] < 0 ? -1 : targets[i] & 0xFFFFFF;
            }
        }
        jobDirty = true;
        setChanged();
        syncNow();
    }

    public int mixTarget(int tool) {
        return tool >= 0 && tool < mixTargets.length ? mixTargets[tool] : -1;
    }

    private boolean isMixed(int tool) {
        return hasMixer() && mixTarget(tool) >= 0;
    }

    /** Colours of every real feed slot (-1 where nothing usable is loaded). */
    private int[] feedColors() {
        int[] c = filled(-1);
        int tools = toolCount();
        for (int s = 0; s < tools && s < c.length; s++) {
            ItemStack sp = rawSpoolFor(s).stack();
            if (FilamentSpoolItem.isUsable(sp)) {
                c[s] = FilamentSpoolItem.color(sp);
            }
        }
        return c;
    }

    /** Whether a feed slot is fed from an AMS (the mixer only takes AMS filament). */
    public boolean isAmsFeed(int slot) {
        int internal = tier().internalFeeds();
        if (internal > 0) {
            // the XL's own four spools feed its mixer, then any AMS
            return slot < Math.min(GcodeParser.MAX_TOOLS, internal + amsUnits().size() * 4);
        }
        int units = amsUnits().size();
        if (units == 0) {
            return false;
        }
        return tier().heads > 1 ? slot < units * AmsBlockEntity.SIZE : slot < Math.min(GcodeParser.MAX_TOOLS, units * 4);
    }

    private boolean[] amsFeedFlags() {
        boolean[] f = new boolean[GcodeParser.MAX_TOOLS];
        for (int i = 0; i < f.length; i++) {
            f[i] = isAmsFeed(i);
        }
        return f;
    }

    /** Feeds the mixer can blend from: cyan/magenta/yellow/white/black spools in the AMS. */
    private int[] mixFeedColors() {
        return MixerRules.mixFeeds(feedColors(), amsFeedFlags());
    }

    /** True when cyan, magenta, yellow and white are all loaded in the AMS (or an any-colour spool is). */
    public boolean mixerReady() {
        return anyMixFeed() >= 0 || MixerRules.ready(mixFeedColors());
    }

    /** How much of each feed slot a mixed tool uses right now (all zero if nothing usable is loaded). */
    private double[] mixWeights(int tool) {
        int any = anyMixFeed();
        if (any >= 0) {
            double[] w = new double[GcodeParser.MAX_TOOLS];
            w[any] = 1.0; // a creative spool is every colour: it makes the blend on its own
            return w;
        }
        return ColorMix.weights(mixTarget(tool), mixFeedColors());
    }

    /** The mixer feed slot holding a creative any-colour spool, or -1. */
    private int anyMixFeed() {
        int tools = toolCount();
        for (int s = 0; s < tools && s < GcodeParser.MAX_TOOLS; s++) {
            if (isAmsFeed(s)) {
                ItemStack sp = rawSpoolFor(s).stack();
                if (FilamentSpoolItem.isUsable(sp) && FilamentSpoolItem.isAnyColor(sp)) {
                    return s;
                }
            }
        }
        return -1;
    }

    /** True if the spool feeding this tool is a creative any-colour spool. */
    private boolean anyColorTool(int tool) {
        return tool >= 0 && tool < toolCount() && FilamentSpoolItem.isAnyColor(rawSpoolFor(tool).stack());
    }

    /** Bit per feed slot: a creative any-colour spool is loaded there (synced to the client). */
    private int anyColorMask() {
        int mask = 0;
        int tools = toolCount();
        for (int s = 0; s < tools && s < GcodeParser.MAX_TOOLS; s++) {
            ItemStack sp = rawSpoolFor(s).stack();
            if (FilamentSpoolItem.isUsable(sp) && FilamentSpoolItem.isAnyColor(sp)) {
                mask |= 1 << s;
            }
        }
        return mask;
    }

    /** Client: synced {@link #anyColorMask()}. */
    public int clientAnyColor;

    /** Client: the slot feeding this tool holds a creative any-colour spool. */
    public boolean clientAnyColor(int tool) {
        return tool >= 0 && tool < 32 && (clientAnyColor & (1 << tool)) != 0;
    }

    /** Client: a creative any-colour spool sits in one of the mixer's feeds. */
    public boolean clientAnyMixFeed() {
        boolean[] ams = amsFeedFlags();
        for (int s = 0; s < ams.length; s++) {
            if (ams[s] && clientAnyColor(s)) {
                return true;
            }
        }
        return false;
    }

    /** Client: the mixer feeds as synced (process colours in AMS slots only). */
    public int[] clientMixFeeds() {
        return MixerRules.mixFeeds(clientSpoolColors.clone(), amsFeedFlags());
    }

    /** Client: true when the mixer has all its required colours. */
    public boolean clientMixerReady() {
        return clientAnyMixFeed() || MixerRules.ready(clientMixFeeds());
    }

    /** Client: how much of each feed slot a blended tool uses (all zero if not blended). */
    public double[] clientMixWeights(int tool) {
        int target = hasMixer() ? mixTarget(tool) : -1;
        if (target < 0) {
            return new double[GcodeParser.MAX_TOOLS];
        }
        if (clientAnyMixFeed()) {
            boolean[] ams = amsFeedFlags();
            double[] w = new double[GcodeParser.MAX_TOOLS];
            for (int s = 0; s < ams.length; s++) {
                if (ams[s] && clientAnyColor(s)) {
                    w[s] = 1.0;
                    break;
                }
            }
            return w;
        }
        return ColorMix.weights(target, clientMixFeeds());
    }

    /** Client: true while the active tool is a blend being printed. */
    public boolean clientBlending() {
        return hasMixer() && mode == Mode.PRINTING && activeTool >= 0 && mixTarget(activeTool) >= 0;
    }

    /** Client: the colour a tool prints in (mixed colour for mixed tools, else the spool's). */
    public int clientPrintColor(int tool) {
        int target = hasMixer() || clientAnyColor(tool) ? mixTarget(tool) : -1;
        if (target < 0) {
            return clientSpoolColor(tool);
        }
        if (clientAnyColor(tool) || (hasMixer() && clientAnyMixFeed())) {
            return target; // a creative spool makes the exact colour
        }
        int key = Arrays.hashCode(clientSpoolColors) * 31 + Arrays.hashCode(mixTargets);
        if (key != clientMixKey) {
            clientMixKey = key;
            Arrays.fill(clientMixCache, -2);
        }
        if (clientMixCache[tool] == -2) {
            int m = ColorMix.closest(target, clientMixFeeds());
            clientMixCache[tool] = m < 0 ? target : m;
        }
        return clientMixCache[tool];
    }

    public boolean loadGcodeAsync(String name, String gcode) {
        if (level == null || level.isClientSide || level.getServer() == null) {
            return false;
        }
        if (mode.isRunning() || mode == Mode.PAUSED) {
            lastMessage = "Printer is busy";
            return false;
        }
        if (loading) {
            lastMessage = "Already loading a file";
            return false;
        }
        if (gcode.length() > MAX_GCODE_CHARS) {
            lastMessage = "G-code too large";
            return false;
        }
        int res = effectiveResolution();
        if (res == 0) {
            lastMessage = "Insert a nozzle first";
            return false;
        }
        loading = true;
        lastMessage = "Slicing " + name + "...";
        MinecraftServer server = level.getServer();
        CompletableFuture.supplyAsync(() -> {
            PrintedModelData embedded = com.evoled.printcraft.common.storage.ModelFile.read(gcode);
            if (embedded != null) {
                return (Object) embedded; // PrintCraft G-code: the exact model, no slicing
            }
            ParsedGcode parsed = GcodeParser.parse(gcode);
            return (Object) Voxelizer.voxelize(parsed, res);
        }, Util.backgroundExecutor()).whenComplete((result, error) -> server.execute(() -> {
            loading = false;
            if (isRemoved()) {
                return;
            }
            if (error != null) {
                lastMessage = "Failed to read G-code: " + error.getMessage();
                PrintCraft.LOGGER.warn("G-code load failed", error);
            } else if (result instanceof PrintedModelData file) {
                loadFile(file, "PrintCraft G-code");
            } else {
                loadJob(name, (VoxelModel) result);
            }
            syncNow();
        }));
        return true;
    }

    /** Starts (or restarts after a failure), or resumes when paused. */
    public boolean start() {
        if (job == null) {
            problem = Problem.NO_JOB;
            lastMessage = "No file loaded";
            return false;
        }
        if (mode == Mode.PAUSED) {
            mode = Mode.HEATING;
            problem = Problem.NONE;
            syncNow();
            return true;
        }
        if (mode != Mode.IDLE && mode != Mode.FAILED && mode != Mode.FINISHED) {
            return false;
        }
        Problem pre = preflight(firstTool());
        if (pre != Problem.NONE && pre != Problem.NO_POWER) {
            problem = pre;
            return false;
        }
        progress = 0;
        progressAcc = 0;
        Arrays.fill(palette, PrintedModelData.NO_COLOR);
        Arrays.fill(materialsUsed, -1);
        defects = 0;
        defectSeed = level == null ? 0 : level.random.nextInt();
        Arrays.fill(supportGrams, 0);
        shiftLayer = shiftX = shiftZ = 0;
        Arrays.fill(gramDebt, 0);
        activeSource = -1;
        activeTool = -1;
        Arrays.fill(headLoaded, -1);
        lastLayerChecked = -1;
        problem = Problem.NONE;
        // Default to the filament profile unless the user pre-heated to their own targets.
        ItemStack first = spoolFor(firstTool()).stack();
        if (first.getItem() instanceof FilamentSpoolItem s) {
            if (nozzleTarget == 0) {
                nozzleTarget = Math.min(tier().maxNozzleTemp, s.material().nozzleRecommended);
            }
            if (bedTarget == 0) {
                bedTarget = Math.min(tier().maxBedTemp, s.material().bedRecommended);
            }
        }
        levelCorner = -1;
        mode = Mode.HEATING;
        lastMessage = "Heating";
        if (!tier().autoLevel && !tier().worldPrinter() && glueLeft == 0 && first.getItem() instanceof FilamentSpoolItem fs
                && BedPlateItem.adhesion(items.get(SLOT_PLATE), fs.material()) < 0.85) {
            lastMessage = "Heating - tip: " + fs.material().displayName() + " grips this plate poorly; a coat of glue helps";
        }
        setChanged();
        syncNow();
        return true;
    }

    public boolean pause() {
        if (mode.isRunning()) {
            mode = Mode.PAUSED;
            setChanged();
            syncNow();
            return true;
        }
        return false;
    }

    /** Stops a running/paused print (progress lost) or clears a failed one. */
    public boolean cancel() {
        if (mode == Mode.IDLE) {
            return false;
        }
        boolean wasPrinting = mode.isRunning() || mode == Mode.PAUSED;
        if (wasPrinting && progress > 0 && job != null) {
            outputPartial();
        } else if (mode == Mode.LEVELING) {
            levelTicks = 0;
        }
        mode = Mode.IDLE;
        progress = 0;
        progressAcc = 0;
        activeSource = -1;
        activeTool = -1;
        problem = Problem.NONE;
        nozzleTarget = 0;
        bedTarget = 0;
        setChanged();
        syncNow();
        return true;
    }

    /** Stopping mid-print: the part printed so far comes off the bed as a (partial) printed model. */
    private void outputPartial() {
        int[] p = plan();
        if (job == null || p == null || level == null || tier().worldPrinter()) {
            return; // a stopped large-format build simply stays where it is
        }
        byte[] vox = new byte[job.voxels().length];
        int n = Math.min(progress, p.length);
        for (int i = 0; i < n; i++) {
            vox[p[i]] = job.voxels()[p[i]];
        }
        String name = job.name().isEmpty() ? "Partial print" : job.name() + " (partial)";
        if (name.length() > 64) {
            name = name.substring(0, 64);
        }
        ItemStack part = new ItemStack(ModContent.PRINTED_MODEL_ITEM);
        PrintedModelData partial = new PrintedModelData(job.resolution(), vox, palette, name, materialsUsed, "", 0, defects,
                defectSeed);
        part.set(ModContent.PRINTED_MODEL, partial);
        bedPart = partial;
        jobDirty = true;
        ItemStack out = items.get(SLOT_OUTPUT);
        if (out.isEmpty()) {
            items.set(SLOT_OUTPUT, part);
        } else {
            Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 1.0,
                    worldPosition.getZ() + 0.5, part);
        }
        damage(SLOT_PLATE, 1);
        lastMessage = "Stopped - partial print removed (" + n + "/" + p.length + ")";
    }

    public boolean unload() {
        if (mode != Mode.IDLE && mode != Mode.FAILED && mode != Mode.FINISHED) {
            return false;
        }
        job = null;
        resetPlan();
        jobDirty = true;
        progress = 0;
        mode = Mode.IDLE;
        problem = Problem.NONE;
        lastMessage = "";
        setChanged();
        syncNow();
        return true;
    }

    public void setNozzleTarget(int t) {
        nozzleTarget = t <= 0 ? 0 : Math.max(150, Math.min(tier().maxNozzleTemp, t));
        setChanged();
    }

    public void setBedTarget(int t) {
        bedTarget = t <= 0 ? 0 : Math.max(25, Math.min(tier().maxBedTemp, t));
        setChanged();
    }

    public void setSpeedMode(SpeedMode m) {
        speedMode = m;
        setChanged();
    }

    public void applyRecommendedTemps() {
        ItemStack s = spoolFor(firstToolOrActive()).stack();
        if (s.getItem() instanceof FilamentSpoolItem spool) {
            setNozzleTarget(spool.material().nozzleRecommended);
            setBedTarget(spool.material().bedRecommended);
        }
    }

    // ================================================================== Delta XL monitor (3 USB / floppy ports)

    public static final int MONITOR_PORTS = 3;
    /** The monitor's pocket-computer dock (after the three ports). */
    public static final int DOCK_SLOT = 3, MONITOR_SLOTS = 4;
    /** Drives and floppies plugged into the monitor, and a docked pocket computer (Delta XL, or a gantry with its Monitor). */
    public final net.minecraft.world.SimpleContainer monitor = new net.minecraft.world.SimpleContainer(MONITOR_SLOTS) {
        @Override
        public void setChanged() {
            super.setChanged();
            monitorDirty = true;
            PrinterBlockEntity.this.setChanged();
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }

        @Override
        public boolean canPlaceItem(int slot, ItemStack stack) {
            if (slot == DOCK_SLOT) {
                return hasMonitor() && isDockable(stack);
            }
            return hasMonitor() && com.evoled.printcraft.common.FloppyFiles.isMedia(stack);
        }
    };

    /** Pairs a docked PrintCraft Phone (no ComputerCraft needed). */
    private static final class GlobalPosHolder {
        static void pairPhone(PrinterBlockEntity be, ItemStack phone) {
            if (be.level == null) {
                return;
            }
            net.minecraft.core.GlobalPos here = net.minecraft.core.GlobalPos.of(be.level.dimension(), be.worldPosition);
            if (here.equals(phone.get(ModContent.PAIRED_PRINTER)) && be.device.name().equals(phone.get(ModContent.PAIRED_NAME))) {
                return;
            }
            phone.set(ModContent.PAIRED_PRINTER, here);
            phone.set(ModContent.PAIRED_NAME, be.device.name());
            be.lastMessage = "Phone paired with " + be.device.name() + " - right-click it anywhere to check on the print";
            be.monitor.setChanged();
            be.syncNow();
        }
    }

    /** What the monitor's dock takes: a CC pocket computer, or a PrintCraft Phone. */
    public static boolean isDockable(ItemStack stack) {
        return stack.is(ModContent.PRINT_PHONE) || isPocketComputer(stack);
    }

    /** A CC:Tweaked pocket computer (normal or advanced). */
    public static boolean isPocketComputer(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        return id.startsWith("computercraft:pocket_computer");
    }

    /**
     * Pairs a docked pocket computer with this printer (set by the ComputerCraft compat layer). Returns a
     * message for the printer, or null if nothing changed.
     */
    public interface PocketPairer {
        @Nullable
        String pair(ItemStack pocket, net.minecraft.server.level.ServerLevel level, BlockPos printer, String printerName);
    }

    @Nullable
    public static PocketPairer pocketPairer = null;

    /** A Gantry Monitor is mounted on this Large-Format printer. */
    private boolean gantryMonitor;
    /** Client: synced {@link #gantryMonitor}. */
    public boolean gantryMonitor() {
        return gantryMonitor;
    }

    // ================================================================== wireless adapter + side screen

    /** A wireless adapter on the Gantry Monitor: a CC:Tweaked wireless / ender modem, or a PrintCraft Antenna. */
    private ItemStack antenna = ItemStack.EMPTY;
    /** The small screen beside the monitor (needs the adapter). */
    public final com.evoled.printcraft.common.SideTerminal sideTerm = new com.evoled.printcraft.common.SideTerminal();
    /** A computer (or phone) has drawn on the side screen: stop showing the dashboard. */
    private boolean sideTermUsed;
    /** Wireless channel the monitor listens on for computers (CC:Tweaked). */
    private int wirelessChannel = DEFAULT_CHANNEL;
    public static final int DEFAULT_CHANNEL = 7310;

    /** ComputerCraft's side of the wireless adapter (set by the compat layer). */
    public interface WirelessHook {
        /** Called every server tick while a CC modem is fitted: join the network, handle what arrived. */
        void tick(PrinterBlockEntity printer);

        /** The modem came off or the printer went away: leave the network. */
        void leave(PrinterBlockEntity printer);
    }

    @Nullable
    public static WirelessHook wirelessHook = null;

    public ItemStack antenna() {
        return antenna;
    }

    public boolean hasAntenna() {
        return !antenna.isEmpty() && gantryMonitor;
    }

    /** A CC:Tweaked wireless or ender modem (not just any antenna). */
    public static boolean isCcModem(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        return id.equals("computercraft:wireless_modem_normal") || id.equals("computercraft:wireless_modem_advanced");
    }

    public static boolean isAntenna(ItemStack stack) {
        return stack.is(ModContent.PRINT_ANTENNA) || isCcModem(stack);
    }

    /** Fits a wireless adapter to the Gantry Monitor. */
    public boolean attachAntenna(ItemStack stack) {
        if (!gantryMonitor || !antenna.isEmpty() || !isAntenna(stack)) {
            return false;
        }
        antenna = stack.copyWithCount(1);
        sideTermUsed = false;
        sideTerm.clear();
        lastMessage = isCcModem(antenna) ? "Modem fitted: computers can reach this printer on channel " + wirelessChannel
                : "Antenna fitted: the side screen shows the print, and phones can post notes to it";
        setChanged();
        syncNow();
        return true;
    }

    /** Takes the wireless adapter off; returns it (or EMPTY). */
    public ItemStack detachAntenna() {
        if (antenna.isEmpty()) {
            return ItemStack.EMPTY;
        }
        if (wirelessHook != null) {
            wirelessHook.leave(this);
        }
        ItemStack out = antenna;
        antenna = ItemStack.EMPTY;
        lastMessage = "Wireless adapter taken off";
        setChanged();
        syncNow();
        return out;
    }

    public int wirelessChannel() {
        return wirelessChannel;
    }

    public void setWirelessChannel(int channel) {
        wirelessChannel = Math.max(0, Math.min(65535, channel));
        setChanged();
        syncNow();
    }

    /** A computer (or phone) drew on the side screen. */
    public void markSideTermUsed() {
        sideTermUsed = true;
    }

    /** Back to the live dashboard. */
    public void resetSideTerm() {
        sideTermUsed = false;
        sideTerm.clear();
    }

    /** A note from a phone: shown on the side screen. */
    public boolean postNote(String from, String text) {
        if (!hasAntenna()) {
            return false;
        }
        if (!sideTermUsed) {
            sideTerm.setBackgroundColour(com.evoled.printcraft.common.SideTerminal.BLACK);
            sideTerm.clear();
            sideTermUsed = true;
        }
        String line = (from.isEmpty() ? "" : from + ": ") + text;
        while (!line.isEmpty()) {
            int n = Math.min(com.evoled.printcraft.common.SideTerminal.W, line.length());
            sideTerm.println(line.substring(0, n), com.evoled.printcraft.common.SideTerminal.YELLOW);
            line = line.substring(n);
        }
        syncNow();
        return true;
    }

    private void tickWireless(Level level) {
        if (!hasAntenna()) {
            if (!antenna.isEmpty() && !gantryMonitor) {
                // the monitor came off: the antenna drops with it
                net.minecraft.world.Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 1.2,
                        worldPosition.getZ() + 0.5, detachAntenna());
            }
            return;
        }
        if (isCcModem(antenna) && wirelessHook != null) {
            wirelessHook.tick(this);
        }
        if (!sideTermUsed && level.getGameTime() % 20 == 0) {
            drawDashboard();
        }
        if (sideTerm.dirty && level.getGameTime() % 5 == 0) {
            sideTerm.dirty = false;
            syncNow();
        }
    }

    /** The side screen when nobody's drawing on it: a live summary of the print. */
    private void drawDashboard() {
        com.evoled.printcraft.common.SideTerminal t = sideTerm;
        t.setBackgroundColour(com.evoled.printcraft.common.SideTerminal.BLACK);
        t.clear();
        t.setCursorPos(0, 0);
        t.setTextColour(com.evoled.printcraft.common.SideTerminal.ORANGE);
        t.write(cut(device.name()));
        t.setCursorPos(0, 1);
        int stateColour = switch (mode) {
            case PRINTING -> com.evoled.printcraft.common.SideTerminal.LIME;
            case PAUSED, SWAPPING -> com.evoled.printcraft.common.SideTerminal.YELLOW;
            case FAILED -> com.evoled.printcraft.common.SideTerminal.RED;
            case FINISHED -> com.evoled.printcraft.common.SideTerminal.LIGHT_BLUE;
            default -> com.evoled.printcraft.common.SideTerminal.LIGHT_GRAY;
        };
        t.setTextColour(stateColour);
        t.write(mode.name().charAt(0) + mode.name().substring(1).toLowerCase(java.util.Locale.ROOT));
        t.setCursorPos(0, 2);
        t.setTextColour(com.evoled.printcraft.common.SideTerminal.WHITE);
        t.write(job == null ? "No job" : cut(job.name()));
        int total = totalVoxels();
        float frac = total == 0 ? 0 : progress / (float) total;
        // progress bar
        int filled = Math.round(frac * com.evoled.printcraft.common.SideTerminal.W);
        t.setCursorPos(0, 3);
        t.setBackgroundColour(com.evoled.printcraft.common.SideTerminal.GREEN);
        t.write(" ".repeat(filled));
        t.setBackgroundColour(com.evoled.printcraft.common.SideTerminal.GRAY);
        t.write(" ".repeat(com.evoled.printcraft.common.SideTerminal.W - filled));
        t.setBackgroundColour(com.evoled.printcraft.common.SideTerminal.BLACK);
        t.setCursorPos(0, 4);
        t.setTextColour(com.evoled.printcraft.common.SideTerminal.LIGHT_GRAY);
        t.write(String.format(java.util.Locale.ROOT, "%.1f%% %d/%d", frac * 100, progress, total));
        int[] p = plan();
        if (p != null && p.length > 0 && job != null) {
            int res = job.resolution();
            int layer = p[Math.min(progress, p.length - 1)] / (res * res) + 1;
            int top = p[p.length - 1] / (res * res) + 1;
            t.setCursorPos(0, 5);
            t.write("Layer " + Math.min(layer, top) + "/" + top);
        }
        t.setCursorPos(0, 6);
        t.setTextColour(com.evoled.printcraft.common.SideTerminal.CYAN);
        t.write(String.format(java.util.Locale.ROOT, "%d/%dC  %d%% pwr", Math.round(nozzleTemp), nozzleTarget,
                Math.round(energy.fraction() * 100)));
        t.setCursorPos(0, 7);
        t.setTextColour(isCcModem(antenna) ? com.evoled.printcraft.common.SideTerminal.GRAY : com.evoled.printcraft.common.SideTerminal.GRAY);
        t.write(isCcModem(antenna) ? "ch " + wirelessChannel : "antenna");
    }

    private static String cut(String s) {
        return s.length() > com.evoled.printcraft.common.SideTerminal.W ? s.substring(0, com.evoled.printcraft.common.SideTerminal.W) : s;
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (wirelessHook != null && level != null && !level.isClientSide) {
            wirelessHook.leave(this);
        }
    }

    /** Game time the monitor was mounted (client: it rises out of the printer). */
    private long monitorMountedAt;

    public long monitorMountedAt() {
        return monitorMountedAt;
    }

    /** Mounts a Gantry Monitor (Large-Format only) on its pole above the controller. False if it can't. */
    public boolean attachGantryMonitor() {
        if (!tier().worldPrinter() || level == null) {
            return false;
        }
        if (gantryMonitor) {
            lastMessage = "This printer already has a monitor";
            return false;
        }
        BlockPos above = worldPosition.above();
        if (!level.getBlockState(above).canBeReplaced()) {
            lastMessage = "No room above the printer for the monitor";
            return false;
        }
        gantryMonitor = true;
        monitorMountedAt = level.getGameTime();
        level.setBlock(above, ModContent.GANTRY_MONITOR_BLOCK.defaultBlockState()
                .setValue(GantryMonitorBlock.FACING, facing()), 3);
        monitorDirty = true;
        lastMessage = "Gantry Monitor mounted: USB / floppy ports and a pocket computer dock";
        setChanged();
        syncNow();
        return true;
    }

    /** Takes the Gantry Monitor off, dropping it and whatever was plugged into it. */
    public void detachGantryMonitor() {
        if (!gantryMonitor || level == null) {
            return;
        }
        gantryMonitor = false;
        double x = worldPosition.getX() + 0.5, y = worldPosition.getY() + 1.2, z = worldPosition.getZ() + 0.5;
        for (int i = 0; i < MONITOR_SLOTS; i++) {
            ItemStack st = monitor.removeItemNoUpdate(i);
            if (!st.isEmpty()) {
                st.remove(ModContent.FLOPPY_NAMES);
                net.minecraft.world.Containers.dropItemStack(level, x, y, z, st);
            }
        }
        net.minecraft.world.Containers.dropItemStack(level, x, y, z, new ItemStack(ModContent.GANTRY_MONITOR));
        ItemStack ant = detachAntenna();
        if (!ant.isEmpty()) {
            net.minecraft.world.Containers.dropItemStack(level, x, y, z, ant);
        }
        if (level.getBlockState(worldPosition.above()).getBlock() instanceof GantryMonitorBlock) {
            level.setBlock(worldPosition.above(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
        }
        lastMessage = "Gantry Monitor taken off";
        monitorKinds = 0;
        setChanged();
        syncNow();
    }
    private boolean monitorDirty = true;
    /** Client: what's in each port, 2 bits each (0 empty, 1 USB, 2 floppy), for the renderer. */
    private int monitorKinds;

    public boolean hasMonitor() {
        return tier() == PrinterTier.DELTA_XL || (tier().worldPrinter() && gantryMonitor);
    }

    /** Client: everything plugged into the monitor, packed (2 bits per port, bits 6-7 the dock). */
    public int monitorKinds() {
        return monitorKinds;
    }

    public int monitorKind(int port) {
        return (monitorKinds >> (port * 2)) & 3;
    }

    private int computeMonitorKinds() {
        int k = 0;
        for (int i = 0; i < MONITOR_PORTS; i++) {
            ItemStack st = monitor.getItem(i);
            int v = st.isEmpty() ? 0 : st.getItem() instanceof com.evoled.printcraft.common.item.FlashDriveItem ? 1 : 2;
            k |= v << (i * 2);
        }
        if (!monitor.getItem(DOCK_SLOT).isEmpty()) {
            k |= (monitor.getItem(DOCK_SLOT).is(ModContent.PRINT_PHONE) ? 2 : 1) << 6; // 1 pocket computer, 2 phone
        }
        return k;
    }

    /** Server: note the file names on floppies (so the screen can list them) and update the renderer. */
    private void refreshMonitor(Level level) {
        monitorDirty = false;
        for (int i = 0; i < MONITOR_PORTS; i++) {
            ItemStack st = monitor.getItem(i);
            if (st.getItem() instanceof com.evoled.printcraft.common.item.FlashDriveItem) {
                // gives a new drive its number and refreshes its file list from disk
                com.evoled.printcraft.common.storage.DeviceStorage.driveFiles(level.getServer(), st);
            } else if (com.evoled.printcraft.common.FloppyFiles.isFloppy(st)) {
                List<String> names = com.evoled.printcraft.common.FloppyFiles.read(level.getServer(), st).stream()
                        .map(PrintedModelData::name).toList();
                if (!names.equals(st.get(ModContent.FLOPPY_NAMES))) {
                    st.set(ModContent.FLOPPY_NAMES, names);
                }
            }
        }
        // monitors mounted before they faced the printer's front: turn them round
        BlockState monState = level.getBlockState(worldPosition.above());
        if (gantryMonitor && monState.getBlock() instanceof GantryMonitorBlock && monState.getValue(GantryMonitorBlock.FACING) != facing()) {
            level.setBlock(worldPosition.above(), monState.setValue(GantryMonitorBlock.FACING, facing()), 3);
        }
        // the monitor stands on its pole above the controller (put it back if it went missing)
        if (gantryMonitor && !(level.getBlockState(worldPosition.above()).getBlock() instanceof GantryMonitorBlock)
                && level.getBlockState(worldPosition.above()).canBeReplaced()) {
            level.setBlock(worldPosition.above(), ModContent.GANTRY_MONITOR_BLOCK.defaultBlockState()
                    .setValue(GantryMonitorBlock.FACING, facing()), 3);
        }
        // a pocket computer or phone in the dock gets paired with this printer
        ItemStack pocket = monitor.getItem(DOCK_SLOT);
        if (pocket.is(ModContent.PRINT_PHONE)) {
            GlobalPosHolder.pairPhone(this, pocket);
        } else if (!pocket.isEmpty() && pocketPairer != null && level instanceof net.minecraft.server.level.ServerLevel sl) {
            String msg = pocketPairer.pair(pocket, sl, worldPosition, device.name());
            if (msg != null) {
                lastMessage = msg;
                monitor.setChanged();
                syncNow();
            }
        }
        int k = computeMonitorKinds();
        if (k != monitorKinds) {
            monitorKinds = k;
            syncNow();
        }
    }

    /** Loads file {@code index} from the drive in {@code port} as the job (Delta XL monitor). */
    public void loadFromMonitor(int port, int index) {
        if (!hasMonitor() || level == null || port < 0 || port >= MONITOR_PORTS) {
            return;
        }
        List<PrintedModelData> files = com.evoled.printcraft.common.FloppyFiles.files(level.getServer(), monitor.getItem(port));
        if (index < 0 || index >= files.size()) {
            lastMessage = "No such file on that drive";
            syncNow();
            return;
        }
        loadFile(files.get(index), "the monitor");
        syncNow();
    }

    /**
     * Loads a saved model as the job with everything it carries: its detail check, source item,
     * life-size scale and (with a mixer) its colours. Sets the message; returns true if loaded.
     */
    public boolean loadFile(PrintedModelData file, String from) {
        int res = effectiveResolution();
        if (res == 0) {
            lastMessage = "Insert a nozzle first";
            return false;
        }
        if (file.minResolution() > res) {
            lastMessage = "\"" + file.name() + "\" needs " + file.minResolution() + " detail - fit the 0.1 mm nozzle";
            return false;
        }
        VoxelModel model = file.toVoxelModel();
        if (model.resolution() != res) {
            model = model.resample(res);
        }
        if (!loadJob(file.name(), model)) {
            return false;
        }
        setJobSource(file.sourceItem());
        setJobScale(file.scale());
        // a mixer blends each of the file's own colours from C/M/Y/K/W
        int[] targets = new int[GcodeParser.MAX_TOOLS];
        java.util.Arrays.fill(targets, -1);
        boolean any = false;
        for (int t = 0; t < targets.length; t++) {
            int c = file.paletteColor(t);
            if (c != PrintedModelData.NO_COLOR) {
                targets[t] = c;
                any = true;
            }
        }
        if (any) {
            setMixTargets(targets);
        }
        lastMessage = "Loaded " + file.name() + " from " + from + (any && hasMixer() && !mixerReady()
                ? " - load cyan, magenta, yellow & white in the AMS to mix its colours" : "");
        return true;
    }

    public void handleButton(int id) {
        if (id >= BUTTON_MONITOR && id < BUTTON_MONITOR + MONITOR_PORTS * 100) {
            loadFromMonitor((id - BUTTON_MONITOR) / 100, (id - BUTTON_MONITOR) % 100);
            return;
        }
        if (id == BUTTON_DETACH_MONITOR) {
            detachGantryMonitor();
            return;
        }
        if (id == BUTTON_SUPPORTS) {
            setSupports(!supports);
            return;
        }
        if (id >= BUTTON_SPEED_0 && id < BUTTON_SPEED_0 + SpeedMode.values().length) {
            setSpeedMode(SpeedMode.byOrdinal(id - BUTTON_SPEED_0));
            return;
        }
        if (id >= BUTTON_SELECT_CORNER_0 && id < BUTTON_SELECT_CORNER_0 + 4) {
            selectLevelCorner(id - BUTTON_SELECT_CORNER_0);
            return;
        }
        if (id == BUTTON_PARK) {
            selectLevelCorner(-1);
            return;
        }
        if (id == BUTTON_AREA && tier().worldPrinter()) {
            cycleArea();
            return;
        }
        if (id >= BUTTON_FINE_KNOB_0 && id < BUTTON_FINE_KNOB_0 + 8) {
            int k = id - BUTTON_FINE_KNOB_0;
            turnKnob(k / 2, (k & 1) == 1, 1);
            return;
        }
        if (id >= BUTTON_KNOB_0 && id < BUTTON_KNOB_0 + 8) {
            int k = id - BUTTON_KNOB_0;
            turnKnob(k / 2, (k & 1) == 1);
            return;
        }
        switch (id) {
            case BUTTON_START -> start();
            case BUTTON_PAUSE -> {
                if (mode == Mode.PAUSED) {
                    start();
                } else {
                    pause();
                }
            }
            case BUTTON_STOP -> cancel();
            case BUTTON_UNLOAD -> unload();
            case BUTTON_NOZZLE_DOWN -> setNozzleTarget(nozzleTarget == 0 ? 0 : nozzleTarget - 5);
            case BUTTON_NOZZLE_UP -> setNozzleTarget(nozzleTarget == 0 ? 190 : nozzleTarget + 5);
            case BUTTON_BED_DOWN -> setBedTarget(bedTarget == 0 ? 0 : bedTarget - 5);
            case BUTTON_BED_UP -> setBedTarget(bedTarget == 0 ? 45 : bedTarget + 5);
            case BUTTON_NOZZLE_OFF -> setNozzleTarget(0);
            case BUTTON_BED_OFF -> setBedTarget(0);
            case BUTTON_RECOMMENDED -> applyRecommendedTemps();
            case BUTTON_AUTO_LEVEL -> startAutoLevel();
            case BUTTON_TOGGLE_AUTO_LEVEL -> {
                autoLevelBeforePrint = !autoLevelBeforePrint;
                setChanged();
            }
            default -> {
            }
        }
    }

    private int firstTool() {
        int[] p = plan();
        if (job == null || p == null || p.length == 0) {
            return 0;
        }
        return com.evoled.printcraft.core.Supports.tool(printVoxels()[p[0]]);
    }

    private int firstToolOrActive() {
        if (activeTool >= 0) {
            return activeTool;
        }
        int[] p = plan();
        if (job != null && p != null && p.length > 0) {
            return com.evoled.printcraft.core.Supports.tool(printVoxels()[p[Math.min(progress, p.length - 1)]]);
        }
        return 0;
    }

    // ================================================================== ticking

    /** Brighter light while working; only touches the world when it actually changes. */
    private void updateLit(Level level, boolean lit) {
        BlockState st = getBlockState();
        if (st.hasProperty(PrinterBlock.LIT) && st.getValue(PrinterBlock.LIT) != lit) {
            level.setBlock(worldPosition, st.setValue(PrinterBlock.LIT, lit), 3);
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, PrinterBlockEntity be) {
        be.tick(level);
    }

    private void tick(Level level) {
        PrinterTier tier = tier();
        if (device.ensure(level.getServer(), deviceKind())) {
            deviceChanged(); // a newly placed printer joins the network
        }
        if (hasMonitor() && (monitorDirty || level.getGameTime() % 200 == 0)) {
            refreshMonitor(level);
        }
        tickWireless(level);
        if (!levelInitialized) {
            // Fresh out of the box: the bed is never perfectly level.
            for (int i = 0; i < 4; i++) {
                corners[i] = level.random.nextInt(51) - 25;
            }
            levelInitialized = true;
            setChanged();
        }

        boolean running = mode.isRunning();
        boolean heatersAllowed = mode != Mode.FAILED && mode != Mode.FINISHED;
        boolean nozzleOn = heatersAllowed && nozzleTarget > 0 && hasHotend();
        boolean bedOn = heatersAllowed && bedTarget > 0 && plate() != null;
        boolean motors = mode == Mode.PRINTING || mode == Mode.SWAPPING || mode == Mode.LEVELING;

        // ---- energy for this tick
        int need = 0;
        if (nozzleOn) {
            need += nozzleTemp < nozzleTarget - 1 ? E_NOZZLE_HEAT : E_NOZZLE_HOLD;
        }
        if (bedOn) {
            need += bedTemp < bedTarget - 1 ? E_BED_HEAT : E_BED_HOLD;
        }
        if (motors) {
            need += (int) Math.ceil(tier.motionEnergy * speedMode.energy);
        }
        if (need > 0) {
            need += E_STANDBY;
        }
        // Hysteresis: after running dry, wait until there's enough stored to run for ~15 s
        // (min 5 kE) instead of flickering the heaters on and off every tick.
        long resume = Math.max(5_000L, need * 300L);
        if (charging && (need == 0 || energy.amount() >= Math.min(resume, energy.capacity() / 2))) {
            charging = false;
        }
        boolean powered = !com.evoled.printcraft.common.PrintCraftConfig.requirePower || (!charging && energy.consume(need));
        if (!com.evoled.printcraft.common.PrintCraftConfig.requirePower) {
            charging = false;
        }
        if (!powered && need > 0) {
            charging = true;
        }
        energyUse = powered ? need : 0;
        updateLit(level, powered && (running || nozzleOn || bedOn || mode == Mode.PAUSED));
        Problem tickProblem = Problem.NONE;
        if (!powered) {
            nozzleOn = false;
            bedOn = false;
            if (running || mode == Mode.PAUSED) {
                tickProblem = Problem.NO_POWER;
            }
        }

        // ---- temperatures
        double oldN = nozzleTemp, oldB = bedTemp;
        nozzleTemp = approach(nozzleTemp, nozzleOn ? Math.min(nozzleTarget, tier.maxNozzleTemp) : AMBIENT,
                tier.heatPerTick, NOZZLE_COOL);
        bedTemp = approach(bedTemp, bedOn ? Math.min(bedTarget, tier.maxBedTemp) : AMBIENT, tier.bedHeatPerTick, BED_COOL);
        double chamberGoal = tier.enclosed ? AMBIENT + (bedTemp - AMBIENT) * 0.5 : AMBIENT;
        chamberTemp += (chamberGoal - chamberTemp) * 0.01;
        if (Math.abs(oldN - nozzleTemp) > 1e-6 || Math.abs(oldB - bedTemp) > 1e-6) {
            setChanged();
        }

        // ---- wear: hot-end ages while hot
        if (nozzleTemp > 120 && hasHotend()) {
            if (++hotTicks >= 20) {
                hotTicks = 0;
                if (damage(SLOT_HOTEND, (int) Math.ceil(speedMode.wear))) {
                    breakPart(SLOT_HOTEND, Problem.HOTEND_BROKE);
                    tickProblem = Problem.HOTEND_BROKE;
                }
            }
        }

        // ---- moisture: spools loaded in an open printer slowly soak up water
        if (level.getGameTime() % FilamentSpoolItem.MOISTURE_INTERVAL == 0) {
            int gain = tier.enclosed ? FilamentSpoolItem.MOISTURE_GAIN / 2 : FilamentSpoolItem.MOISTURE_GAIN;
            for (int i = 0; i < tier.ownSpools(); i++) {
                FilamentSpoolItem.addMoisture(items.get(SLOT_SPOOL_0 + i), gain);
            }
        }

        // ---- state machine
        if (powered) {
            switch (mode) {
                case HEATING -> tickProblem = tickHeating(tier);
                case LEVELING -> {
                    if (--levelTicks <= 0) {
                        levelCompensated = true;
                        lastMessage = "Bed levelled (auto)";
                        if (printAfterLevel) {
                            beginPrinting();
                        } else {
                            mode = Mode.IDLE;
                        }
                        printAfterLevel = false;
                        lastLayerChecked = -1;
                        syncNow();
                    }
                }
                case PRINTING -> tickProblem = printStep(tier, level);
                case SWAPPING -> {
                    if (--swapTicks <= 0) {
                        mode = Mode.PRINTING;
                        syncNow();
                    }
                }
                default -> {
                }
            }
        }
        if (mode == Mode.FINISHED) {
            tickProblem = tryOutput() ? Problem.NONE : Problem.OUTPUT_FULL;
        }
        if (mode == Mode.FAILED) {
            tickProblem = Problem.DETACHED;
        }
        if (mode == Mode.PAUSED && (problem == Problem.NOZZLE_BROKE || problem == Problem.HOTEND_BROKE)
                && tickProblem == Problem.NONE) {
            tickProblem = problem; // keep showing why it paused
        }

        if (tickProblem == Problem.NO_FILAMENT && (mode.isRunning() || mode == Mode.PAUSED)
                && level.getGameTime() % 30 == 0) {
            // filament run-out alarm: two low beeps
            level.playSound(null, worldPosition, SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 0.9f, 0.53f);
            level.playSound(null, worldPosition, SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 0.6f, 0.5f);
        }
        if (tickProblem != problem) {
            problem = tickProblem;
            setChanged();
        }
        if (level.getGameTime() % 40 == 0) {
            markSync(); // keeps spool colours (incl. a neighbouring AMS) fresh on clients
        }
        if (needsSync && --syncTimer <= 0) {
            syncNow();
        }
    }

    private static double approach(double current, double goal, double heatRate, double coolRate) {
        if (current < goal) {
            return Math.min(goal, current + heatRate);
        }
        return Math.max(goal, current - coolRate);
    }

    /** Checks everything needed to print the given tool. */
    private Problem preflight(int tool) {
        PrinterTier tier = tier();
        if (job == null) {
            return Problem.NO_JOB;
        }
        if (nozzle() == null) {
            return Problem.NO_NOZZLE;
        }
        if (!hasHotend()) {
            return Problem.NO_HOTEND;
        }
        if (!tier.worldPrinter() && bedOccupied() && mode != Mode.PRINTING && mode != Mode.SWAPPING && progress == 0) {
            return Problem.BED_NOT_CLEAR; // take the last part (or the mess) off the bed first
        }
        if (tier.worldPrinter()) {
            if (!gantryComplete()) {
                return Problem.NO_GANTRY; // the four Gantry Feet must be in place
            }
        } else if (plate() == null) {
            return Problem.NO_PLATE;
        }
        if (job.resolution() != effectiveResolution()) {
            problemArg = job.resolution();
            return Problem.WRONG_NOZZLE;
        }
        if (sizeProblem() != null) {
            problemArg = job.scale();
            return Problem.TOO_BIG;
        }
        if (isMixed(tool) && !mixerReady()) {
            // the mixer only runs with cyan, magenta, yellow and white in the AMS
            return Problem.MIXER_FEEDS;
        }
        ItemStack s = spoolFor(tool).stack();
        if (!FilamentSpoolItem.isUsable(s)) {
            problemArg = tool;
            return Problem.NO_FILAMENT;
        }
        FilamentMaterial m = ((FilamentSpoolItem) s.getItem()).material();
        if (m.nozzleMin > tier.maxNozzleTemp) {
            problemArg = m.nozzleMin;
            return Problem.TOO_HOT_FOR_TIER;
        }
        if (m.bedMin > tier.maxBedTemp) {
            problemArg = m.bedMin;
            return Problem.BED_TOO_HOT_FOR_TIER;
        }
        return Problem.NONE;
    }

    private Problem tickHeating(PrinterTier tier) {
        int tool = nextTool();
        Problem p = preflight(tool);
        if (p != Problem.NONE) {
            return p;
        }
        boolean nozzleReady = nozzleTarget > 0 && nozzleTemp >= nozzleTarget - 3;
        boolean bedReady = bedTarget == 0 || bedTemp >= Math.min(bedTarget, tier.maxBedTemp) - 3;
        if (nozzleTarget == 0) {
            applyRecommendedTemps();
        }
        if (nozzleReady && bedReady) {
            if (tier.autoLevel && autoLevelBeforePrint && !levelCompensated && progress == 0) {
                mode = Mode.LEVELING;
                levelTicks = AUTO_LEVEL_TICKS;
                levelStartTick = level == null ? 0 : level.getGameTime();
                printAfterLevel = true;
                lastMessage = "Auto bed levelling";
            } else {
                beginPrinting();
            }
            syncNow();
        }
        return Problem.NONE;
    }

    /** Switches to printing; on a fresh start, lays a purge line (waste) first. */
    private void beginPrinting() {
        mode = Mode.PRINTING;
        lastMessage = "Printing";
        if (progress == 0 && tier().primeGrams() > 0) {
            int tool = nextTool();
            SpoolRef ref = spoolFor(tool);
            if (FilamentSpoolItem.isUsable(ref.stack())) {
                purge(ref, tool, tier().primeGrams());
            }
        }
    }

    private int nextTool() {
        int[] p = plan();
        if (job == null || p == null || p.length == 0 || progress >= p.length) {
            return 0;
        }
        return com.evoled.printcraft.core.Supports.tool(printVoxels()[p[progress]]);
    }

    /** Large-Format: ticks left of the short pause between layers. */
    private int layerPause;
    private static final int LAYER_PAUSE_TICKS = 10;

    private Problem printStep(PrinterTier tier, Level level) {
        if (layerPause > 0) {
            layerPause--;
            return Problem.NONE;
        }
        int[] p = plan();
        if (job == null || p == null) {
            mode = Mode.IDLE;
            return Problem.NO_JOB;
        }
        if (progress >= p.length) {
            finishPrint(level);
            return Problem.NONE;
        }
        int res = job.resolution();
        int tool = com.evoled.printcraft.core.Supports.tool(printVoxels()[p[progress]]);
        Problem pre = preflight(tool);
        if (pre != Problem.NONE) {
            return pre;
        }
        SpoolRef ref = spoolFor(tool);
        FilamentMaterial material = ((FilamentSpoolItem) ref.stack().getItem()).material();
        boolean mixed = isMixed(tool);
        double[] weights = mixed ? mixWeights(tool) : null;
        // a mixed colour counts as its own "filament": changing to/from it flushes the mixing chamber
        int sourceId = mixed ? 1000 + tool : ref.sourceId;

        // Tool / colour change?
        if (sourceId != activeSource) {
            boolean firstLoad = activeSource == -1;
            boolean mixChange = mixed || activeSource >= 1000;
            if (firstLoad && tier.heads > 1 && !mixed) {
                headLoaded[tool % tier.heads] = ref.sourceId;
            }
            FilamentMaterial previous = firstLoad ? null
                    : activeTool >= 0 && spoolFor(activeTool).stack().getItem() instanceof FilamentSpoolItem ps
                    ? ps.material() : null;
            activeSource = sourceId;
            activeTool = tool;
            if (previous != null && previous != material) {
                // different material: switch to its profile
                setNozzleTarget(material.nozzleRecommended);
            }
            if (!firstLoad && tier.swapTicks > 0) {
                // Tool changer swapping between heads that each hold their own filament: no purge.
                // Anything fed from an AMS has to unload/load and purge the old colour.
                boolean needsPurge;
                if (mixChange) {
                    needsPurge = true; // flush the old blend out of the mixing chamber
                } else if (tier.heads > 1) {
                    // Each head keeps whatever filament it last printed; switching heads is free,
                    // reloading a head with a different filament purges.
                    int head = tool % tier.heads;
                    needsPurge = headLoaded[head] != -1 && headLoaded[head] != ref.sourceId;
                    headLoaded[head] = ref.sourceId;
                } else {
                    needsPurge = true;
                }
                if (needsPurge && tier.purgeGrams > 0) {
                    purge(ref, tool, tier.purgeGrams);
                }
                mode = Mode.SWAPPING;
                swapTicks = needsPurge ? Math.max(tier.swapTicks, 40) : tier.swapTicks;
                syncNow();
                return Problem.NONE;
            }
            markSync();
        }

        if (nozzleTemp < material.nozzleMin) {
            problemArg = material.nozzleMin;
            return Problem.NOZZLE_TOO_COLD;
        }
        NozzleItem.Size nozzle = nozzle();
        if (nozzle == null) {
            return Problem.NO_NOZZLE;
        }
        boolean overheated = nozzleTemp > material.nozzleMax + 2;
        double speed = tier.voxelsPerTick * material.speedMultiplier * nozzle.speedMultiplier * speedMode.speed
                * com.evoled.printcraft.common.PrintCraftConfig.printSpeed;
        progressAcc += speed;
        lastRate = speed;
        int firstLayers = Math.max(1, (int) Math.ceil(res * 0.12));
        while (progressAcc >= 1.0 && progress < p.length) {
            int idx = p[progress];
            int pv = printVoxels()[idx];
            boolean support = com.evoled.printcraft.core.Supports.isSupport(pv);
            int t = com.evoled.printcraft.core.Supports.tool(pv);
            if (t != tool) {
                break;
            }
            ItemStack spool = ref.stack();
            if (!FilamentSpoolItem.isUsable(spool)) {
                break;
            }
            if (weights != null && !mixFeedsUsable(weights)) {
                break; // a feed ran out: next tick re-plans the blend with what's left
            }
            // first-layer adhesion check once per layer
            int layer = idx / (res * res);
            if (layer != lastLayerChecked) {
                lastLayerChecked = layer;
                if (tier.worldPrinter() && layer > 0) {
                    // the gantry lets each layer of blocks set before it starts the next
                    layerPause = LAYER_PAUSE_TICKS;
                    progressAcc = 0;
                    break;
                }
                double q = quality(spool);
                lastQuality = q;
                if (!tier.worldPrinter()) {
                    Problem trouble = rollDefects(level, tier, spool, overheated, layer);
                    if (trouble != Problem.NONE) {
                        return trouble;
                    }
                }
                if (layer < firstLayers && !tier.worldPrinter()) {
                    double chance = Math.pow(1.0 - q, 1.5) * 0.35;
                    if (level.random.nextDouble() < chance) {
                        failPrint(level);
                        return Problem.DETACHED;
                    }
                }
            }
            if (palette[tool] == PrintedModelData.NO_COLOR) {
                int mixedColor = weights == null ? -1
                        : anyMixFeed() >= 0 ? mixTarget(tool) : ColorMix.mix(weights, mixFeedColors());
                if (mixedColor < 0 && FilamentSpoolItem.isAnyColor(spool) && mixTarget(tool) >= 0) {
                    mixedColor = mixTarget(tool); // a creative spool prints the colour the job asks for
                }
                palette[tool] = mixedColor >= 0 ? mixedColor : FilamentSpoolItem.color(spool);
                materialsUsed[tool] = com.evoled.printcraft.common.Glow.encode(material,
                        com.evoled.printcraft.common.Glow.glowSpool(spool));
            }
            if (tier.worldPrinter()) {
                // lay a full-size block of plastic in the world
                BlockPos at = worldVoxelPos(idx, res);
                if (!level.getBlockState(at).canBeReplaced()) {
                    lastMessage = "Build area blocked at " + at.toShortString();
                    return Problem.AREA_BLOCKED;
                }
                boolean glow = com.evoled.printcraft.common.Glow.glowSpool(spool);
                // fresh glow plastic comes out with a little charge from the printer's own light
                level.setBlock(at, PrintedBlock.stateFor(material, glow, glow ? 2 : 0), 3);
                if (level.getBlockEntity(at) instanceof PrintedBlock.Entity pb) {
                    pb.set(palette[tool] == PrintedModelData.NO_COLOR ? FilamentSpoolItem.color(spool) : palette[tool], material);
                }
                if (level.random.nextInt(6) == 0) {
                    level.playSound(null, at, SoundEvents.BAMBOO_WOOD_PLACE, SoundSource.BLOCKS, 0.5f, 1.4f);
                }
            }
            double grams = gramsPerJobVoxel() * FilamentSpoolItem.wasteFactor(spool) * (overheated ? 1.15 : 1.0)
                    * (support ? com.evoled.printcraft.core.Supports.GRAMS : 1.0); // support is sparse
            if (support) {
                supportGrams[tool] += grams;
            }
            if (weights != null) {
                // every feed in the blend gives its share
                for (int s = 0; s < weights.length; s++) {
                    if (weights[s] > 0) {
                        consumeGrams(rawSpoolFor(s), s, grams * weights[s]);
                    }
                }
            } else {
                consumeGrams(ref, tool, grams);
            }
            // nozzle wear
            // hardened steel shrugs off heat and wet filament; brass wears twice as fast with either
            boolean hardened = items.get(SLOT_NOZZLE).getItem() instanceof NozzleItem ni && ni.hardened();
            nozzleWearDebt += speedMode.wear * (overheated && !hardened ? 2.0 : 1.0)
                    * (FilamentSpoolItem.wetness(spool) > 0.85 && !hardened ? 2.0 : 1.0)
                    // metal, gem and carbon-fibre fillers sand a brass nozzle away
                    * (material.abrasive() && !hardened ? 5.0 : 1.0);
            int wear = (int) nozzleWearDebt;
            if (wear > 0) {
                nozzleWearDebt -= wear;
                if (damage(SLOT_NOZZLE, wear)) {
                    progress++;
                    breakPart(SLOT_NOZZLE, Problem.NOZZLE_BROKE);
                    return Problem.NOZZLE_BROKE;
                }
            }
            progress++;
            progressAcc -= support ? com.evoled.printcraft.core.Supports.TIME : 1.0;
            markSync();
        }
        if (progressAcc > 4) {
            progressAcc = 4;
        }
        setChanged();
        if (progress >= p.length) {
            finishPrint(level);
        }
        return Problem.NONE;
    }

    /** 1.0 for a new nozzle, 0 for one about to break. */
    private double nozzleHealth() {
        ItemStack n = items.get(SLOT_NOZZLE);
        return n.isEmpty() || n.getMaxDamage() <= 0 ? 1.0 : 1.0 - (double) n.getDamageValue() / n.getMaxDamage();
    }

    /** Printers with a camera that watches for failures (they pause instead of making spaghetti). */
    private static boolean hasCamera(PrinterTier tier) {
        return tier == PrinterTier.INDUSTRIAL || tier == PrinterTier.TOOLCHANGER;
    }

    /**
     * Once per layer: what's going wrong? Wet filament, heat and a worn nozzle cause stringing; a badly
     * worn nozzle leaves blobs and gaps; Ludicrous speed can skip steps (layer shift); and a print left
     * unattended (or with a dying nozzle) can turn into spaghetti.
     */
    private Problem rollDefects(Level level, PrinterTier tier, ItemStack spool, boolean overheated, int layer) {
        double health = nozzleHealth();
        java.util.Random rnd = new java.util.Random(defectSeed * 31L + layer * 7919L + progress);
        int before = defects;
        if ((FilamentSpoolItem.wetness(spool) > 0.6 || overheated || health < 0.3) && rnd.nextDouble() < 0.25) {
            defects |= com.evoled.printcraft.core.PrintDefects.STRINGING;
        }
        if (health < 0.15 && rnd.nextDouble() < 0.2) {
            defects |= com.evoled.printcraft.core.PrintDefects.BLOBS;
        }
        if (health < 0.08 && rnd.nextDouble() < 0.2) {
            defects |= com.evoled.printcraft.core.PrintDefects.UNDER_EXTRUSION;
        }
        if (speedMode == SpeedMode.LUDICROUS && layer > 1 && (defects & com.evoled.printcraft.core.PrintDefects.LAYER_SHIFT) == 0
                && rnd.nextDouble() < 0.03) {
            defects |= com.evoled.printcraft.core.PrintDefects.LAYER_SHIFT;
            curlShift = false;
            shiftLayer = layer;
            shiftX = rnd.nextBoolean() ? 1 + rnd.nextInt(2) : -1 - rnd.nextInt(2);
            shiftZ = rnd.nextInt(3) - 1;
            level.playSound(null, worldPosition, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.7f, 0.6f);
        }
        // steep overhangs with no support: they sag, and curled-up edges can catch the nozzle
        int[] over = overhangs();
        int hanging = !supportsActive() && layer < over.length ? over[layer] : 0;
        if (hanging > 0 && job != null) {
            int res = job.resolution();
            double frac = Math.min(1.0, hanging / (double) (res * res) * 6.0);
            if ((defects & com.evoled.printcraft.core.PrintDefects.DROOP) == 0
                    && rnd.nextDouble() < Math.min(0.6, 0.08 + frac)) {
                defects |= com.evoled.printcraft.core.PrintDefects.DROOP;
            }
            if ((defects & com.evoled.printcraft.core.PrintDefects.LAYER_SHIFT) == 0 && layer > 1
                    && rnd.nextDouble() < Math.min(0.25, 0.01 + frac * 0.3)) {
                defects |= com.evoled.printcraft.core.PrintDefects.LAYER_SHIFT;
                shiftLayer = layer;
                shiftX = rnd.nextBoolean() ? 1 : -1;
                shiftZ = rnd.nextInt(3) - 1;
                curlShift = true;
                level.playSound(null, worldPosition, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.7f, 0.6f);
            }
        }
        if (!com.evoled.printcraft.common.PrintCraftConfig.printDefects) {
            defects = before; // turned off in the config
        }
        if (defects != before) {
            lastMessage = defectMessage(defects & ~before, curlShift);
            jobDirty = true; // the in-progress part shows the defect
        }
        // spaghetti: nobody watching, or the nozzle is nearly gone
        boolean alone = level.getNearestPlayer(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5,
                worldPosition.getZ() + 0.5, com.evoled.printcraft.common.PrintCraftConfig.unattendedRange, false) == null;
        double chance = !com.evoled.printcraft.common.PrintCraftConfig.spaghetti ? 0 : (alone ? com.evoled.printcraft.common.PrintCraftConfig.unattendedSpaghettiChance : 0) + (health < 0.05 ? 0.02 : 0)
                + (alone && (defects & com.evoled.printcraft.core.PrintDefects.LAYER_SHIFT) != 0 ? 0.01 : 0);
        if (layer > 0 && rnd.nextDouble() < chance) {
            if (hasCamera(tier)) {
                pause();
                lastMessage = "Camera spotted spaghetti starting - paused. Check the print and resume";
                level.playSound(null, worldPosition, SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.BLOCKS, 1.0f, 0.5f);
                return Problem.SPAGHETTI_DETECTED;
            }
            failPrint(level);
            problem = Problem.SPAGHETTI;
            lastMessage = alone ? "The print broke loose while nobody was watching - spaghetti everywhere!"
                    : "The worn nozzle lost the print - spaghetti everywhere!";
            syncNow();
            return Problem.SPAGHETTI;
        }
        return Problem.NONE;
    }

    private static String defectMessage(int newDefects, boolean curl) {
        if ((newDefects & com.evoled.printcraft.core.PrintDefects.LAYER_SHIFT) != 0) {
            return curl ? "Layer shift! A curled-up overhang caught the nozzle - turn on supports"
                    : "Layer shift! Ludicrous speed skipped steps";
        }
        if ((newDefects & com.evoled.printcraft.core.PrintDefects.DROOP) != 0) {
            return "Overhangs are sagging with nothing under them - turn on supports";
        }
        if ((newDefects & com.evoled.printcraft.core.PrintDefects.UNDER_EXTRUSION) != 0) {
            return "Under-extruding - the nozzle is nearly worn out";
        }
        if ((newDefects & com.evoled.printcraft.core.PrintDefects.BLOBS) != 0) {
            return "Blobs on the print - the nozzle is badly worn";
        }
        return "Stringing - wet filament, too hot or a worn nozzle";
    }

    // ================================================================== the bed after a print

    @Nullable
    public PrintedModelData bedPart() {
        return bedPart;
    }

    public boolean messOnBed() {
        return messOnBed;
    }

    public int messColor() {
        return messColor;
    }

    public int messSeed() {
        return messSeed;
    }

    public int defects() {
        return defects;
    }

    public int defectSeed() {
        return defectSeed;
    }

    /** Prints left on the current coat of glue (Glue Stick). */
    private int glueLeft;

    public int glueLeft() {
        return glueLeft;
    }

    /** A coat of glue on the plate: better adhesion for the next 3 prints. */
    public boolean applyGlue() {
        if (tier().worldPrinter() || plate() == null) {
            return false;
        }
        glueLeft = 3;
        lastMessage = "Glue applied - better adhesion for 3 prints";
        setChanged();
        syncNow();
        return true;
    }

    /** True if a part or a failed print is sitting on the bed. */
    public boolean bedOccupied() {
        return bedPart != null || messOnBed;
    }

    private void clearBed() {
        if (bedPart != null || messOnBed) {
            bedPart = null;
            messOnBed = false;
            jobDirty = true;
            setChanged();
            syncNow();
        }
    }

    /**
     * Take whatever is on the bed (sneak + empty hand, or the Plate Scraper): the finished part from the
     * output slot, or a failed print's scrap. Returns false if the bed was already clear.
     */
    /**
     * Chance a part comes off the bed by hand: smooth and cool plates grip hard, textured PEI lets go
     * easily, glue makes it stick, and everything releases better once the bed has cooled down.
     * The Plate Scraper always works.
     */
    public double handReleaseChance() {
        BedPlateItem.Type plate = plate();
        double c = plate == null ? 1.0 : switch (plate) {
            case TEXTURED_PEI -> 0.9;
            case SMOOTH_PEI -> 0.7;
            case ENGINEERING -> 0.6;
            case COOL_PLATE -> 0.5;
        };
        if (glueLeft > 0) {
            c -= 0.15;
        }
        if (bedTemp > 45) {
            c *= 0.5; // still warm: let it cool and the part pops off
        }
        return Math.max(0.05, c);
    }

    /** Sneak + empty hand: may fail if the part is stuck (see {@link #handReleaseChance()}). */
    public boolean takeFromBedByHand(Player player) {
        if (bedPart != null && level != null && level.random.nextDouble() > handReleaseChance()) {
            player.displayClientMessage(Component.translatable(bedTemp > 45 ? "printcraft.bed.stuck_hot" : "printcraft.bed.stuck"), true);
            level.playSound(null, worldPosition, SoundEvents.SCAFFOLDING_HIT, SoundSource.BLOCKS, 0.6f, 0.7f);
            return false;
        }
        return takeFromBed(player);
    }

    public boolean takeFromBed(Player player) {
        boolean took = false;
        ItemStack out = items.get(SLOT_OUTPUT);
        if (!out.isEmpty() && bedOccupied()) {
            giveTo(player, out.copy());
            items.set(SLOT_OUTPUT, ItemStack.EMPTY);
            took = true;
        }
        for (ItemStack scrap : messScrap) {
            giveTo(player, scrap.copy());
            took = true;
        }
        messScrap.clear();
        if (bedOccupied()) {
            took = true;
        }
        clearBed();
        if (took && level != null) {
            level.playSound(null, worldPosition, SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, 0.8f, 1.3f);
        }
        return took;
    }

    private static void giveTo(Player player, ItemStack stack) {
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
    }

    private boolean mixFeedsUsable(double[] weights) {
        for (int s = 0; s < weights.length; s++) {
            if (weights[s] > 0 && !FilamentSpoolItem.isUsable(rawSpoolFor(s).stack())) {
                return false;
            }
        }
        return true;
    }

    private void useGlue() {
        if (glueLeft > 0) {
            glueLeft--;
        }
    }

    private void finishPrint(Level level) {
        snapSupports();
        useGlue();
        mode = Mode.FINISHED;
        printsDone++;
        damage(SLOT_PLATE, 1);
        driftBed();
        nozzleTarget = 0;
        bedTarget = 0;
        syncNow();
        tryOutput();
    }

    /** The part came off the bed: you get a tangle of plastic scrap. */
    private void failPrint(Level level) {
        useGlue();
        mode = Mode.FAILED;
        problem = Problem.DETACHED;
        // The tangle on the bed: scrap in each colour that was printed so far.
        int[] p = plan();
        if (job != null && p != null) {
            int[] perTool = new int[GcodeParser.MAX_TOOLS];
            for (int i = 0; i < Math.min(progress, p.length); i++) {
                perTool[com.evoled.printcraft.core.Supports.tool(printVoxels()[p[i]])]++;
            }
            double g = gramsPerJobVoxel();
            for (int t = 0; t < perTool.length; t++) {
                if (perTool[t] == 0) {
                    continue;
                }
                int count = Math.max(1, (int) Math.round(perTool[t] * g / PlasticItem.GRAMS));
                ItemStack spool = spoolFor(t).stack();
                FilamentMaterial m = spool.getItem() instanceof FilamentSpoolItem fs ? fs.material() : FilamentMaterial.PLA;
                int color = palette[t] != PrintedModelData.NO_COLOR ? palette[t] : m.defaultColor;
                while (count > 0) {
                    int n = Math.min(64, count);
                    count -= n;
                    // stays on the bed as a tangle until it's cleared off
                    messScrap.add(PlasticItem.of(ModContent.PLASTIC_SCRAP, m, color, n));
                }
                messColor = color;
            }
        }
        damage(SLOT_PLATE, 1);
        driftBed();
        nozzleTarget = 0;
        bedTarget = 0;
        messOnBed = true;
        messSeed = level.random.nextInt();
        jobDirty = true;
        lastMessage = glueLeft == 0 && !tier().autoLevel
                ? "Print detached from the bed! Try a Glue Stick on the plate, and check levelling and bed temp."
                : "Print detached from the bed! Check levelling, bed temp, plate and filament.";
        level.playSound(null, worldPosition, SoundEvents.SLIME_SQUISH, SoundSource.BLOCKS, 0.8f, 0.6f);
        setChanged();
        syncNow();
    }

    /**
     * What comes off the bed: a scan of an item prints as a look-alike replica of that item (in the
     * material most of it was printed in); anything else is a printed model.
     */
    /** Why a printed part came out as just a model (appended to the finished message). */
    private String partNote = "";

    private ItemStack finishedItem() {
        PrintedModelData done = job.withPalette(palette).withMaterials(materialsUsed);
        if (defects != 0) {
            byte[] v = com.evoled.printcraft.core.PrintDefects.apply(done.voxels(), done.resolution(), defects, defectSeed,
                    shiftLayer, shiftX, shiftZ);
            done = done.withDefects(v, defects, defectSeed);
        }
        bedPart = done; // shown on the bed until it's taken off
        jobDirty = true;
        partNote = "";
        com.evoled.printcraft.common.PrintedParts.Part part = com.evoled.printcraft.common.PrintedParts.forSource(done.sourceItem());
        if (part != null) {
            // a functional part: it has to survive sitting next to a hot end, and come out the right shape
            FilamentMaterial m = FilamentMaterial.byOrdinal(mainMaterial(done));
            int bad = com.evoled.printcraft.core.PrintDefects.LAYER_SHIFT | com.evoled.printcraft.core.PrintDefects.UNDER_EXTRUSION
                    | com.evoled.printcraft.core.PrintDefects.DROOP | com.evoled.printcraft.core.PrintDefects.BLOBS;
            if (!com.evoled.printcraft.common.PrintedParts.heatResistant(m)) {
                partNote = " - but " + m.displayName() + " would soften next to a hot end: print parts in ABS, PETG or Carbon";
            } else if ((defects & bad) != 0) {
                partNote = " - but the defects mean it won't fit: print it again";
            } else {
                return new ItemStack(part.item());
            }
        }
        ItemStack replica = com.evoled.printcraft.common.item.ReplicaItem.of(done.sourceItem(), mainMaterial(done));
        if (!replica.isEmpty()) {
            return replica;
        }
        ItemStack result = new ItemStack(ModContent.PRINTED_MODEL_ITEM);
        result.set(ModContent.PRINTED_MODEL, done);
        return result;
    }

    /**
     * Takes the gantry's finished build out of the world into a Printed Structure item: every printed
     * block of this job still standing goes into it (and is removed); blocks someone broke are left out.
     */
    private ItemStack packStructure() {
        int res = job.resolution();
        byte[] vox = job.voxels().clone();
        if (level != null) {
            for (int i = 0; i < vox.length; i++) {
                if (vox[i] == 0) {
                    continue;
                }
                BlockPos at = worldVoxelPos(i, res);
                if (level.getBlockState(at).getBlock() instanceof PrintedBlock) {
                    level.setBlock(at, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                } else {
                    vox[i] = 0; // broken or replaced while printing
                }
            }
            level.playSound(null, worldPosition, SoundEvents.PISTON_CONTRACT, SoundSource.BLOCKS, 0.9f, 0.7f);
        }
        PrintedModelData packed = new PrintedModelData(res, vox, palette.clone(), job.name(), materialsUsed.clone(), "", 0, 0, 0);
        ItemStack stack = new ItemStack(ModContent.PRINTED_STRUCTURE);
        stack.set(ModContent.PRINTED_MODEL, packed);
        return stack;
    }

    /** Material of the tool that printed the most voxels. */
    private static int mainMaterial(PrintedModelData d) {
        int[] counts = new int[GcodeParser.MAX_TOOLS];
        for (byte b : d.voxels()) {
            int v = b & 0xFF;
            if (v > 0 && v <= counts.length) {
                counts[v - 1]++;
            }
        }
        int best = 0;
        for (int t = 1; t < counts.length; t++) {
            if (counts[t] > counts[best]) {
                best = t;
            }
        }
        return Math.max(0, d.material(best));
    }

    private boolean tryOutput() {
        if (job == null) {
            mode = Mode.IDLE;
            return true;
        }
        if (tier().worldPrinter()) {
            // the gantry lifts the finished build off its area and packs it into a placeable structure
            if (!items.get(SLOT_OUTPUT).isEmpty()) {
                lastMessage = "Empty the output slot so the gantry can pack up " + job.name();
                return false;
            }
            items.set(SLOT_OUTPUT, packStructure());
        } else {
            ItemStack result = finishedItem();
            ItemStack out = items.get(SLOT_OUTPUT);
            if (out.isEmpty()) {
                items.set(SLOT_OUTPUT, result);
            } else if (ItemStack.isSameItemSameComponents(out, result) && out.getCount() < out.getMaxStackSize()) {
                out.grow(1);
            } else {
                return false;
            }
        }
        mode = Mode.IDLE;
        progress = 0;
        progressAcc = 0;
        activeSource = -1;
        activeTool = -1;
        lastMessage = tier().worldPrinter() ? "Finished " + job.name() + " - packed into a Printed Structure (output slot)"
                : partNote.isEmpty() ? "Finished " + job.name() + " - take it off the bed (output slot, sneak+click or scraper)"
                : "Finished " + job.name() + partNote;
        if (level != null) {
            level.playSound(null, worldPosition, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.BLOCKS, 0.8f, 1.6f);
        }
        setChanged();
        syncNow();
        return true;
    }

    /** Damages a part; returns true if it broke. */
    private boolean damage(int slot, int amount) {
        if (!com.evoled.printcraft.common.PrintCraftConfig.partWear) {
            return false;
        }
        ItemStack s = items.get(slot);
        if (s.isEmpty() || s.getMaxDamage() <= 0 || amount <= 0) {
            return false;
        }
        int d = s.getDamageValue() + amount;
        if (d >= s.getMaxDamage()) {
            return true;
        }
        s.setDamageValue(d);
        setChanged();
        return false;
    }

    private void breakPart(int slot, Problem why) {
        items.set(slot, ItemStack.EMPTY);
        if (mode.isRunning()) {
            mode = Mode.PAUSED;
        }
        problem = why;
        lastMessage = why == Problem.NOZZLE_BROKE ? "The nozzle wore out - fit a new one and resume"
                : "The hot-end failed - fit a new one and resume";
        if (level != null) {
            SoundEvent sound = SoundEvents.ITEM_BREAK;
            level.playSound(null, worldPosition, sound, SoundSource.BLOCKS, 1.0f, 1.0f);
        }
        setChanged();
        syncNow();
    }

    /** The part comes off the bed: its supports snap off and go out the waste chute as scrap. */
    private void snapSupports() {
        double total = 0;
        for (int t = 0; t < supportGrams.length; t++) {
            double g = supportGrams[t];
            supportGrams[t] = 0;
            if (g <= 0) {
                continue;
            }
            total += g;
            int pieces = Math.max(1, (int) Math.round(g / PlasticItem.GRAMS));
            FilamentMaterial m = FilamentMaterial.byOrdinal(Math.max(0, materialsUsed[t]));
            int color = palette[t] == PrintedModelData.NO_COLOR ? 0xDDDDDD : palette[t];
            ejectWaste(PlasticItem.of(ModContent.PLASTIC_SCRAP, m, color, pieces));
        }
        if (total > 0) {
            wasteGrams += total;
            if (level != null) {
                level.playSound(null, worldPosition, SoundEvents.BAMBOO_BREAK, SoundSource.BLOCKS, 0.7f, 1.3f);
            }
        }
    }

    /** Uses filament that does not end up in the part and pushes it out the back as coloured scrap. */
    private void purge(SpoolRef ref, int tool, double grams) {
        if (hasMixer() || !com.evoled.printcraft.common.PrintCraftConfig.purgeWaste) {
            // the Colour Mixer meters each colour straight into the chamber: no purge lines, no waste
            return;
        }
        ItemStack spool = ref.stack();
        if (!(spool.getItem() instanceof FilamentSpoolItem fs)) {
            return;
        }
        FilamentMaterial material = fs.material();
        int color = FilamentSpoolItem.color(spool);
        consumeGrams(ref, tool, grams);
        wasteGrams += grams;
        wasteDebt[tool] += grams;
        int pieces = (int) (wasteDebt[tool] / PlasticItem.GRAMS);
        if (pieces > 0) {
            wasteDebt[tool] -= pieces * PlasticItem.GRAMS;
            ejectWaste(PlasticItem.of(ModContent.PLASTIC_SCRAP, material, color, pieces));
        }
    }

    /**
     * The waste chute at the back of the printer: straight into a chest/hopper/bin behind it if there is
     * one, otherwise dropped out the back, or on top of the printer if the back is blocked.
     */
    private void ejectWaste(ItemStack stack) {
        if (level == null || stack.isEmpty()) {
            return;
        }
        Direction back = getBlockState().hasProperty(PrinterBlock.FACING)
                ? getBlockState().getValue(PrinterBlock.FACING).getOpposite() : Direction.NORTH;
        BlockPos behind = worldPosition.relative(back);
        Container bin = HopperBlockEntity.getContainerAt(level, behind);
        if (bin != null) {
            stack = HopperBlockEntity.addItem(null, bin, stack, back.getOpposite());
            if (stack.isEmpty()) {
                return;
            }
        }
        double x, y, z;
        double vx = 0, vz = 0;
        if (level.getBlockState(behind).getCollisionShape(level, behind).isEmpty()) {
            x = worldPosition.getX() + 0.5 + back.getStepX() * 0.7;
            y = worldPosition.getY() + 0.2;
            z = worldPosition.getZ() + 0.5 + back.getStepZ() * 0.7;
            vx = back.getStepX() * 0.08;
            vz = back.getStepZ() * 0.08;
        } else {
            x = worldPosition.getX() + 0.5;
            y = worldPosition.getY() + 1.1;
            z = worldPosition.getZ() + 0.5;
        }
        ItemEntity entity = new ItemEntity(level, x, y, z, stack, vx, 0.08, vz);
        entity.setDefaultPickUpDelay();
        level.addFreshEntity(entity);
    }

    private void consumeGrams(SpoolRef ref, int tool, double grams) {
        gramDebt[tool] += grams;
        int whole = (int) gramDebt[tool];
        if (whole <= 0) {
            return;
        }
        gramDebt[tool] -= whole;
        ItemStack spool = ref.stack();
        if (!(spool.getItem() instanceof FilamentSpoolItem) || FilamentSpoolItem.isInfinite(spool)) {
            return; // creative spools never run out
        }
        int newDamage = Math.min(spool.getMaxDamage(), spool.getDamageValue() + whole);
        if (newDamage >= spool.getMaxDamage()) {
            ref.container.setItem(ref.slot, new ItemStack(ModContent.EMPTY_SPOOL));
            if (level != null) {
                // the end of the filament pulls through the sensor
                level.playSound(null, worldPosition, SoundEvents.DISPENSER_FAIL, SoundSource.BLOCKS, 1.0f, 0.7f);
            }
            markSync();
        } else {
            spool.setDamageValue(newDamage);
            ref.container.setChanged();
        }
    }

    // ================================================================== spool routing

    private record SpoolRef(Container container, int slot, int sourceId) {
        ItemStack stack() {
            return container.getItem(slot);
        }
    }

    /**
     * Where tool T(n) gets its filament.
     * <ul>
     *   <li>Basic: always the one spool.</li>
     *   <li>Pro / Industrial: T1-T4 from the first AMS, T5-T8 from the second (falls back to the
     *       first AMS if there is only one); no AMS = the one spool.</li>
     *   <li>Tool changer: AMS units first (AMS1 = T1-T4, AMS2 = T5-T8, fed into head T%4); tools not
     *       covered by an AMS use the heads' own spools (head T%4).</li>
     * </ul>
     * Source ids: own head/spool = head index (&lt;100); AMS = 100 + unit*4 + slot.
     */
    private SpoolRef spoolFor(int tool) {
        if (isMixed(tool)) {
            // a mixed colour is fed by several spools; checks (material, wetness, run-out) use the main one
            int main = ColorMix.primary(mixWeights(tool));
            if (main >= 0) {
                return rawSpoolFor(main);
            }
        }
        return rawSpoolFor(tool);
    }

    /** The physical spool behind a feed slot / tool number, ignoring mixing. */
    private SpoolRef rawSpoolFor(int tool) {
        PrinterTier tier = tier();
        int t = Math.max(0, tool) % GcodeParser.MAX_TOOLS;
        List<AmsBlockEntity> units = amsUnits();
        int internal = tier.internalFeeds();
        if (internal > 0) {
            // Delta XL: T1-T4 from its own spools, T5-T8 from an AMS
            if (t < internal) {
                return new SpoolRef(this, SLOT_SPOOL_0 + t, t);
            }
            int unit = (t - internal) / AmsBlockEntity.SIZE;
            if (unit < units.size()) {
                int slot = (t - internal) % AmsBlockEntity.SIZE;
                return new SpoolRef(units.get(unit), slot, 100 + unit * 4 + slot);
            }
            return new SpoolRef(this, SLOT_SPOOL_0 + t % internal, t % internal);
        }
        if (tier.heads > 1) {
            // AMS filament takes priority: AMS1 = T1-T4, AMS2 = T5-T8, each fed into head (T % 4).
            int unit = t / AmsBlockEntity.SIZE;
            if (unit < units.size()) {
                int slot = t % AmsBlockEntity.SIZE;
                return new SpoolRef(units.get(unit), slot, 100 + unit * 4 + slot);
            }
            // Tools not covered by an AMS use the heads' own spools.
            int head = t % tier.heads;
            return new SpoolRef(this, SLOT_SPOOL_0 + head, head);
        }
        if (!units.isEmpty()) {
            int unit = (t / AmsBlockEntity.SIZE) % units.size();
            int slot = t % AmsBlockEntity.SIZE;
            return new SpoolRef(units.get(unit), slot, 100 + unit * 4 + slot);
        }
        return new SpoolRef(this, SLOT_SPOOL_0, 0);
    }

    /** AMS units this printer uses: touching it, in a fixed side order, up to the tier's limit. */
    public List<AmsBlockEntity> amsUnits() {
        List<AmsBlockEntity> out = new ArrayList<>(2);
        if (level == null || tier().maxAms <= 0) {
            return out;
        }
        // the controller's sides, and on a Delta XL the sides of the bottom ring of its frame too
        int r = tier().frameRadius();
        for (int fx = -r; fx <= r && out.size() < tier().maxAms; fx++) {
            for (int fz = -r; fz <= r && out.size() < tier().maxAms; fz++) {
                BlockPos base = worldPosition.offset(fx, 0, fz);
                for (Direction d : Direction.values()) {
                    BlockPos n = base.relative(d);
                    if (d.getAxis().isHorizontal() && Math.abs(n.getX() - worldPosition.getX()) <= r
                            && Math.abs(n.getZ() - worldPosition.getZ()) <= r) {
                        continue; // inside the footprint
                    }
                    if (level.getBlockEntity(n) instanceof AmsBlockEntity ams && !out.contains(ams)) {
                        out.add(ams);
                        if (out.size() >= tier().maxAms) {
                            break;
                        }
                    }
                }
            }
        }
        return out;
    }

    /** Index of an AMS unit in this printer's list, or -1 if it isn't used. */
    public int amsIndex(AmsBlockEntity ams) {
        return amsUnits().indexOf(ams);
    }

    /** Number of filaments (tools) this printer can reach. */
    public int toolCount() {
        PrinterTier tier = tier();
        int units = amsUnits().size();
        if (tier.internalFeeds() > 0) {
            return Math.min(GcodeParser.MAX_TOOLS, tier.internalFeeds() + units * 4);
        }
        if (tier.heads > 1) {
            return units == 0 ? tier.heads : GcodeParser.MAX_TOOLS;
        }
        return units == 0 ? 1 : Math.min(GcodeParser.MAX_TOOLS, units * 4);
    }

    /** Colour of the spool feeding a tool, as last synced to the client (-1 = none). */
    public int clientSpoolColor(int tool) {
        return tool >= 0 && tool < clientSpoolColors.length ? clientSpoolColors[tool] : -1;
    }

    /** The spool that feeds a tool (for UIs). */
    public ItemStack spoolStack(int tool) {
        return spoolFor(tool).stack();
    }

    @Nullable
    public AmsBlockEntity findAms() {
        List<AmsBlockEntity> units = amsUnits();
        return units.isEmpty() ? null : units.get(0);
    }

    // ================================================================== sync

    private void markSync() {
        needsSync = true;
    }

    private void syncNow() {
        needsSync = false;
        syncTimer = SYNC_INTERVAL;
        if (level != null && !level.isClientSide) {
            BlockState s = getBlockState();
            level.sendBlockUpdated(worldPosition, s, s, 3);
        }
    }

    /** Full state for clients loading the chunk. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        writeJobState(tag, true);
        return tag;
    }

    /** Incremental updates leave the (large) job model out unless it changed. */
    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        boolean withJob = jobDirty;
        jobDirty = false;
        return ClientboundBlockEntityDataPacket.create(this, (be, registries) -> {
            CompoundTag tag = new CompoundTag();
            ((PrinterBlockEntity) be).writeJobState(tag, withJob);
            return tag;
        });
    }

    // ================================================================== save / load

    private void writeJobState(CompoundTag tag, boolean includeJob) {
        if (includeJob) {
            tag.putBoolean("HasJob", job != null);
            if (job != null) {
                PrintedModelData.CODEC.encodeStart(NbtOps.INSTANCE, job).result().ifPresent(t -> tag.put("Job", t));
            }
        }
        int tools = level == null ? 1 : toolCount();
        int[] colors = new int[GcodeParser.MAX_TOOLS];
        for (int i = 0; i < colors.length; i++) {
            if (i >= tools) {
                colors[i] = -1;
                continue;
            }
            ItemStack sp = level == null ? ItemStack.EMPTY : rawSpoolFor(i).stack();
            colors[i] = FilamentSpoolItem.isUsable(sp) ? FilamentSpoolItem.color(sp) : -1;
        }
        tag.putIntArray("SpoolColors", colors);
        tag.putBoolean("Mixer", mixer);
        tag.putInt("AnyColor", level == null ? 0 : anyColorMask());
        tag.putBoolean("Supports", supports);
        tag.putBoolean("GantryMonitor", gantryMonitor);
        if (level != null) {
            tag.putString("Antenna", antenna.isEmpty() ? "" : net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(antenna.getItem()).toString());
        }
        tag.put("SideTerm", sideTerm.save());
        tag.putBoolean("SideTermUsed", sideTermUsed);
        tag.putInt("Channel", wirelessChannel);
        tag.putLong("MonitorAt", monitorMountedAt);
        tag.putIntArray("MixTargets", mixTargets);
        tag.putInt("Res", effectiveResolution());
        tag.putInt("ActiveSource", activeSource);
        tag.putInt("LevelCorner", levelCorner);
        int[] own = new int[4];
        for (int i = 0; i < 4; i++) {
            ItemStack sp = items.get(SLOT_SPOOL_0 + i);
            own[i] = FilamentSpoolItem.isUsable(sp) ? FilamentSpoolItem.color(sp) : -1;
        }
        tag.putIntArray("OwnColors", own);
        int[] fill = new int[4];
        for (int i = 0; i < 4; i++) {
            ItemStack sp = items.get(SLOT_SPOOL_0 + i);
            fill[i] = FilamentSpoolItem.isUsable(sp) ? FilamentSpoolItem.gramsLeft(sp) * 1000 / FilamentSpoolItem.SPOOL_GRAMS : 0;
        }
        tag.putIntArray("OwnFill", fill);
        tag.putDouble("Rate", mode == Mode.PRINTING ? lastRate : 0);
        tag.putInt("Progress", progress);
        tag.putString("Mode", mode.name());
        tag.putInt("ActiveTool", activeTool);
        tag.putIntArray("Palette", palette);
        tag.putIntArray("Materials", materialsUsed);
        tag.putInt("Area", areaSize);
        if (zoneBase != null && zoneFeet != null) {
            tag.putLong("ZoneBase", zoneBase.asLong());
            tag.putLongArray("ZoneFeet", java.util.Arrays.stream(zoneFeet).mapToLong(BlockPos::asLong).toArray());
        } else {
            tag.putBoolean("NoZone", true);
        }
        tag.putInt("Defects", defects);
        tag.putInt("MonitorKinds", computeMonitorKinds());
        device.save(tag);
        tag.putInt("Glue", glueLeft);
        tag.putInt("DefectSeed", defectSeed);
        tag.putBoolean("Mess", messOnBed);
        tag.putInt("MessColor", messColor);
        tag.putInt("MessSeed", messSeed);
        if (includeJob) {
            tag.putBoolean("HasBedPart", bedPart != null);
            if (bedPart != null) {
                PrintedModelData.CODEC.encodeStart(NbtOps.INSTANCE, bedPart).result().ifPresent(t -> tag.put("BedPart", t));
            }
        }
        tag.putDouble("Temp", nozzleTemp);
        tag.putDouble("BedTemp", bedTemp);
        tag.putString("Message", lastMessage);
        tag.putLong("LevelStart", levelStartTick);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ContainerHelper.saveAllItems(tag, items, registries);
        writeJobState(tag, true);
        net.minecraft.nbt.ListTag mon = new net.minecraft.nbt.ListTag();
        for (int i = 0; i < MONITOR_SLOTS; i++) {
            CompoundTag e = new CompoundTag();
            if (!monitor.getItem(i).isEmpty()) {
                e.put("Item", monitor.getItem(i).save(registries));
            }
            mon.add(e);
        }
        tag.put("Monitor", mon);
        tag.putDouble("ProgressAcc", progressAcc);
        tag.putInt("ActiveSource", activeSource);
        tag.putInt("LevelCorner", levelCorner);
        int[] own = new int[4];
        for (int i = 0; i < 4; i++) {
            ItemStack sp = items.get(SLOT_SPOOL_0 + i);
            own[i] = FilamentSpoolItem.isUsable(sp) ? FilamentSpoolItem.color(sp) : -1;
        }
        tag.putIntArray("OwnColors", own);
        int[] fill = new int[4];
        for (int i = 0; i < 4; i++) {
            ItemStack sp = items.get(SLOT_SPOOL_0 + i);
            fill[i] = FilamentSpoolItem.isUsable(sp) ? FilamentSpoolItem.gramsLeft(sp) * 1000 / FilamentSpoolItem.SPOOL_GRAMS : 0;
        }
        tag.putIntArray("OwnFill", fill);
        tag.putInt("SwapTicks", swapTicks);
        tag.putLong("Energy", energy.amount());
        tag.putInt("NozzleTarget", nozzleTarget);
        tag.putInt("BedTarget", bedTarget);
        tag.putDouble("ChamberTemp", chamberTemp);
        tag.putString("Speed", speedMode.name());
        tag.putBoolean("Supports", supports);
        if (Arrays.stream(supportGrams).anyMatch(g -> g > 0)) {
            ListTag sg = new ListTag();
            for (double g : supportGrams) {
                sg.add(net.minecraft.nbt.DoubleTag.valueOf(g));
            }
            tag.put("SupportGrams", sg);
        }
        tag.putIntArray("Corners", corners);
        tag.putBoolean("LevelInit", levelInitialized);
        tag.putBoolean("LevelComp", levelCompensated);
        tag.putBoolean("AutoLevel", autoLevelBeforePrint);
        tag.putInt("LevelTicks", levelTicks);
        tag.putBoolean("PrintAfterLevel", printAfterLevel);
        tag.putInt("LastLayer", lastLayerChecked);
        tag.putInt("Prints", printsDone);
        tag.putDouble("WasteGrams", wasteGrams);
        tag.putDouble("NozzleWear", nozzleWearDebt);
        tag.putInt("ShiftLayer", shiftLayer);
        tag.putInt("ShiftX", shiftX);
        tag.putInt("ShiftZ", shiftZ);
        ListTag scrap = new ListTag();
        for (ItemStack st : messScrap) {
            scrap.add(st.save(registries));
        }
        tag.put("MessScrap", scrap);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("Items")) {
            items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
            ContainerHelper.loadAllItems(tag, items, registries);
        }
        if (tag.contains("Monitor")) {
            net.minecraft.nbt.ListTag mon = tag.getList("Monitor", net.minecraft.nbt.Tag.TAG_COMPOUND);
            for (int i = 0; i < Math.min(MONITOR_SLOTS, mon.size()); i++) {
                CompoundTag e = mon.getCompound(i);
                monitor.setItem(i, e.contains("Item") ? ItemStack.parseOptional(registries, e.getCompound("Item")) : ItemStack.EMPTY);
            }
        }
        if (tag.contains("HasJob")) {
            PrintedModelData newJob = null;
            if (tag.contains("Job")) {
                newJob = PrintedModelData.CODEC.parse(NbtOps.INSTANCE, tag.get("Job")).result().orElse(null);
            }
            if (newJob == null || !newJob.equals(job)) {
                resetPlan();
            }
            job = newJob;
        }
        if (tag.contains("SpoolColors")) {
            int[] c = tag.getIntArray("SpoolColors");
            for (int i = 0; i < clientSpoolColors.length; i++) {
                clientSpoolColors[i] = i < c.length ? c[i] : -1;
            }
            clientActiveSource = tag.getInt("ActiveSource");
            clientLevelCorner = tag.contains("LevelCorner") ? tag.getInt("LevelCorner") : -1;
            int[] own = tag.getIntArray("OwnColors");
            int[] fill = tag.getIntArray("OwnFill");
            for (int i = 0; i < 4; i++) {
                clientOwnColors[i] = i < own.length ? own[i] : -1;
                clientOwnFill[i] = i < fill.length ? fill[i] / 1000f : 1f;
            }
        }
        if (tag.contains("Mixer")) {
            mixer = tag.getBoolean("Mixer");
            clientAnyColor = tag.getInt("AnyColor");
            gantryMonitor = tag.getBoolean("GantryMonitor");
            if (tag.contains("Antenna")) {
                String id = tag.getString("Antenna");
                antenna = id.isEmpty() ? ItemStack.EMPTY : new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                        net.minecraft.resources.ResourceLocation.parse(id)));
            }
            if (tag.contains("SideTerm")) {
                sideTerm.load(tag.getCompound("SideTerm"));
            }
            sideTermUsed = tag.getBoolean("SideTermUsed");
            if (tag.contains("Channel")) {
                wirelessChannel = tag.getInt("Channel");
            }
            monitorMountedAt = tag.getLong("MonitorAt");
            boolean sup = tag.getBoolean("Supports");
            if (sup != supports) {
                supports = sup;
                resetPlan(); // the plan (and what's drawn) changes with supports
            }
            int[] mt = tag.getIntArray("MixTargets");
            for (int i = 0; i < mixTargets.length; i++) {
                mixTargets[i] = i < mt.length ? mt[i] : -1;
            }
        }
        clientResolution = tag.getInt("Res");
        clientRate = tag.getDouble("Rate");
        progress = tag.getInt("Progress");
        try {
            mode = Mode.valueOf(tag.getString("Mode"));
        } catch (IllegalArgumentException ex) {
            mode = Mode.IDLE;
        }
        activeTool = tag.contains("ActiveTool") ? tag.getInt("ActiveTool") : -1;
        if (tag.contains("Area")) {
            areaSize = tag.getInt("Area");
        }
        if (tag.contains("ZoneBase")) {
            zoneBase = BlockPos.of(tag.getLong("ZoneBase"));
            long[] feet = tag.getLongArray("ZoneFeet");
            zoneFeet = feet.length == 4 ? java.util.Arrays.stream(feet).mapToObj(BlockPos::of).toArray(BlockPos[]::new) : null;
            if (zoneFeet == null) {
                zoneBase = null;
            }
        } else if (tag.contains("NoZone")) {
            clearCustomZone();
        }
        defects = tag.getInt("Defects");
        device.load(tag);
        if (tag.contains("MonitorKinds")) {
            monitorKinds = tag.getInt("MonitorKinds");
        }
        glueLeft = tag.getInt("Glue");
        defectSeed = tag.getInt("DefectSeed");
        messOnBed = tag.getBoolean("Mess");
        messColor = tag.contains("MessColor") ? tag.getInt("MessColor") : 0xD8D8D8;
        messSeed = tag.getInt("MessSeed");
        if (tag.contains("HasBedPart")) {
            bedPart = tag.contains("BedPart")
                    ? PrintedModelData.CODEC.parse(NbtOps.INSTANCE, tag.get("BedPart")).result().orElse(null) : null;
        }
        int[] mats = tag.getIntArray("Materials");
        for (int i = 0; i < materialsUsed.length; i++) {
            materialsUsed[i] = i < mats.length ? mats[i] : -1;
        }
        int[] pal = tag.getIntArray("Palette");
        Arrays.fill(palette, PrintedModelData.NO_COLOR);
        System.arraycopy(pal, 0, palette, 0, Math.min(pal.length, palette.length));
        nozzleTemp = tag.contains("Temp") ? tag.getDouble("Temp") : AMBIENT;
        bedTemp = tag.contains("BedTemp") ? tag.getDouble("BedTemp") : AMBIENT;
        lastMessage = tag.getString("Message");
        levelStartTick = tag.getLong("LevelStart");
        if (tag.contains("Energy")) { // full save only (not the client update tag)
            progressAcc = tag.getDouble("ProgressAcc");
            activeSource = tag.getInt("ActiveSource");
            swapTicks = tag.getInt("SwapTicks");
            energy.set(tag.getLong("Energy"));
            nozzleTarget = tag.getInt("NozzleTarget");
            bedTarget = tag.getInt("BedTarget");
            chamberTemp = tag.contains("ChamberTemp") ? tag.getDouble("ChamberTemp") : AMBIENT;
            try {
                speedMode = SpeedMode.valueOf(tag.getString("Speed"));
            } catch (IllegalArgumentException ex) {
                speedMode = SpeedMode.STANDARD;
            }
            if (tag.contains("SupportGrams")) {
                ListTag sg = tag.getList("SupportGrams", net.minecraft.nbt.Tag.TAG_DOUBLE);
                for (int i = 0; i < Math.min(sg.size(), supportGrams.length); i++) {
                    supportGrams[i] = sg.getDouble(i);
                }
            }
            int[] c = tag.getIntArray("Corners");
            for (int i = 0; i < 4; i++) {
                corners[i] = i < c.length ? c[i] : 0;
            }
            levelInitialized = tag.getBoolean("LevelInit");
            levelCompensated = tag.getBoolean("LevelComp");
            autoLevelBeforePrint = !tag.contains("AutoLevel") || tag.getBoolean("AutoLevel");
            levelTicks = tag.getInt("LevelTicks");
            printAfterLevel = tag.getBoolean("PrintAfterLevel");
            lastLayerChecked = tag.contains("LastLayer") ? tag.getInt("LastLayer") : -1;
            printsDone = tag.getInt("Prints");
            wasteGrams = tag.getDouble("WasteGrams");
            nozzleWearDebt = tag.getDouble("NozzleWear");
            shiftLayer = tag.getInt("ShiftLayer");
            shiftX = tag.getInt("ShiftX");
            shiftZ = tag.getInt("ShiftZ");
            messScrap.clear();
            ListTag scrap = tag.getList("MessScrap", Tag.TAG_COMPOUND);
            for (int i = 0; i < scrap.size(); i++) {
                ItemStack.parse(registries, scrap.getCompound(i)).ifPresent(messScrap::add);
            }
        }
    }

    // ================================================================== container

    @Override
    public int getContainerSize() {
        return SIZE;
    }

    @Override
    public boolean isEmpty() {
        for (ItemStack s : items) {
            if (!s.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public ItemStack getItem(int slot) {
        return items.get(slot);
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        ItemStack r = ContainerHelper.removeItem(items, slot, amount);
        if (!r.isEmpty()) {
            setChanged();
        }
        afterOutputChange(slot);
        return r;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        ItemStack r = ContainerHelper.takeItem(items, slot);
        afterOutputChange(slot);
        return r;
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        items.set(slot, stack);
        stack.limitSize(getMaxStackSize(stack));
        setChanged();
        markSync();
        afterOutputChange(slot);
    }

    /** Taking the finished part out of the output slot takes it off the bed too. */
    private void afterOutputChange(int slot) {
        if (slot == SLOT_OUTPUT && items.get(SLOT_OUTPUT).isEmpty() && bedPart != null && level != null && !level.isClientSide) {
            bedPart = null;
            if (messScrap.isEmpty()) {
                messOnBed = false;
            }
            jobDirty = true;
            syncNow();
        }
    }

    @Override
    public boolean stillValid(Player player) {
        return Container.stillValidBlockEntity(this, player);
    }

    @Override
    public void clearContent() {
        items.clear();
    }

    public boolean isSpoolSlotActive(int slot) {
        return slot >= SLOT_SPOOL_0 && slot < SLOT_SPOOL_0 + tier().ownSpools();
    }

    /** Parts that can only be swapped while the printer isn't running. */
    public boolean partsUnlocked() {
        return !mode.isRunning();
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return switch (slot) {
            case SLOT_OUTPUT -> false;
            case SLOT_NOZZLE -> com.evoled.printcraft.common.PrinterParts.nozzleFits(tier(), stack) && partsUnlocked();
            case SLOT_HOTEND -> com.evoled.printcraft.common.PrinterParts.hotendFits(tier(), stack) && partsUnlocked();
            case SLOT_PLATE -> stack.getItem() instanceof BedPlateItem && partsUnlocked();
            default -> isSpoolSlotActive(slot) && stack.getItem() instanceof FilamentSpoolItem;
        };
    }

    private static final int[] SLOTS_DOWN = {SLOT_OUTPUT, 0, 1, 2, 3};
    private static final int[] SLOTS_OTHER = {0, 1, 2, 3};

    @Override
    public int[] getSlotsForFace(Direction side) {
        return side == Direction.DOWN ? SLOTS_DOWN : SLOTS_OTHER;
    }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction dir) {
        return dir != Direction.DOWN && canPlaceItem(slot, stack);
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction dir) {
        if (dir != Direction.DOWN) {
            return false;
        }
        return slot == SLOT_OUTPUT || (slot < SLOT_PLATE && stack.is(ModContent.EMPTY_SPOOL));
    }

    // ================================================================== menu

    @Override
    public Component getDisplayName() {
        return getBlockState().getBlock().getName();
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
        return new PrinterMenu(containerId, inventory, this, dataAccess);
    }

    private static int[] blankPalette() {
        int[] p = new int[GcodeParser.MAX_TOOLS];
        Arrays.fill(p, PrintedModelData.NO_COLOR);
        return p;
    }
}
