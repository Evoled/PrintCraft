package com.evoled.printcraft.common.menu;

import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.block.WorkstationBlock;
import com.evoled.printcraft.common.block.WorkstationBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;

/** Slotless menu for the slicer computer; only carries the workstation position. */
public class WorkstationMenu extends AbstractContainerMenu {
    private final ContainerData data;
    private final BlockPos serverPos;
    private final Player player;

    /** Client constructor. */
    public WorkstationMenu(int id, Inventory inventory) {
        super(ModContent.WORKSTATION_MENU, id);
        this.data = new SimpleContainerData(5);
        this.serverPos = null;
        this.player = inventory.player;
        addDataSlots(data);
    }

    /** Server constructor. */
    public WorkstationMenu(int id, Inventory inventory, BlockPos pos) {
        super(ModContent.WORKSTATION_MENU, id);
        this.serverPos = pos.immutable();
        this.player = inventory.player;
        this.data = new ContainerData() {
            @Override
            public int get(int index) {
                return switch (index) {
                    case 0 -> pos.getX() & 0xFFFF;
                    case 1 -> (pos.getX() >>> 16) & 0xFFFF;
                    case 2 -> pos.getY();
                    case 3 -> pos.getZ() & 0xFFFF;
                    case 4 -> (pos.getZ() >>> 16) & 0xFFFF;
                    default -> 0;
                };
            }

            @Override
            public void set(int index, int value) {
            }

            @Override
            public int getCount() {
                return 5;
            }
        };
        addDataSlots(data);
    }

    public BlockPos workstationPos() {
        if (serverPos != null) {
            return serverPos;
        }
        int x = (data.get(1) << 16) | (data.get(0) & 0xFFFF);
        int y = (short) data.get(2);
        int z = (data.get(4) << 16) | (data.get(3) & 0xFFFF);
        return new BlockPos(x, y, z);
    }

    public static final int BTN_EJECT = 0, BTN_DELETE_PC = 100, BTN_DELETE_USB = 200, BTN_USB_TO_PC = 300, BTN_PC_TO_USB = 400, BTN_REFRESH = 500;

    /**
     * Button 0: eject the flash drive into the player's inventory. 100+i / 200+i: delete file i from
     * the computer / the drive. 300+i: copy drive file i to the computer. 400+i: copy computer file i
     * to the drive.
     */
    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (id >= BTN_DELETE_PC && id < BTN_PC_TO_USB + 100
                && player.level().getBlockEntity(workstationPos()) instanceof WorkstationBlockEntity ws) {
            int i = id % 100;
            switch (id / 100) {
                case 1 -> ws.deletePc(i);
                case 2 -> ws.deleteUsb(i);
                case 3 -> ws.copyUsbToPc(i);
                case 4 -> ws.copyPcToUsb(i);
                default -> {
                    return false;
                }
            }
            return true;
        }
        if (id == BTN_REFRESH && player.level().getBlockEntity(workstationPos()) instanceof WorkstationBlockEntity ws) {
            ws.refreshFloppies();
            return true;
        }
        if (id == 0 && player.level().getBlockEntity(workstationPos()) instanceof WorkstationBlockEntity ws
                && !ws.drive().isEmpty()) {
            ItemStack drive = ws.eject();
            if (!player.getInventory().add(drive)) {
                player.drop(drive, false);
            }
            player.inventoryMenu.broadcastChanges(); // show it in the inventory straight away
            return true;
        }
        return false;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        BlockPos p = workstationPos();
        return player.level().getBlockState(p).getBlock() instanceof WorkstationBlock
                && player.distanceToSqr(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5) <= 64;
    }
}
