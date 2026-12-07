package com.evoled.printcraft.fabric.compat;

import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.common.energy.EnergyBuffer;
import com.evoled.printcraft.common.energy.PowerSource;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant;
import team.reborn.energy.api.EnergyStorage;

/**
 * Team Reborn Energy integration (only loaded when that API is installed). Printers accept power
 * from any mod's cables/generators (Tech Reborn, Modern Industrialization, Energized Power...),
 * and PrintCraft generators can push into other mods' machines and cables.
 * NeoForge equivalent: Capabilities.EnergyStorage.BLOCK with an IEnergyStorage adapter.
 */
public final class TrEnergyCompat {
    private TrEnergyCompat() {
    }

    public static void register() {
        EnergyStorage.SIDED.registerForBlockEntity((printer, side) -> new Adapter(printer.energyBuffer()),
                ModContent.PRINTER_BE);
        EnergyStorage.SIDED.registerForBlockEntity((dryer, side) -> new Adapter(dryer.energyBuffer()),
                ModContent.DRYER_BE);
        EnergyStorage.SIDED.registerForBlockEntity((m, side) -> new Adapter(m.energyBuffer()), ModContent.GRINDER_BE);
        EnergyStorage.SIDED.registerForBlockEntity((m, side) -> new Adapter(m.energyBuffer()), ModContent.EXTRUDER_BE);
        EnergyStorage.SIDED.registerForBlockEntity((b, side) -> new Adapter(b.energyBuffer()), ModContent.BATTERY_BE);
        // other mods' cables can plug into any part of a Delta's frame
        EnergyStorage.SIDED.registerForBlocks((level, pos, state, be, side) -> {
            com.evoled.printcraft.common.block.PrinterBlockEntity p =
                    com.evoled.printcraft.common.block.PrinterFrameBlock.printerAt(level, pos);
            return p == null ? null : new Adapter(p.energyBuffer());
        }, ModContent.PRINTER_FRAME);
        PowerSource.foreignPush = (level, pos, side, amount) -> {
            EnergyStorage target = EnergyStorage.SIDED.find(level, pos, side);
            if (target == null || !target.supportsInsertion()) {
                return 0;
            }
            try (Transaction tx = Transaction.openOuter()) {
                long inserted = target.insert(amount, tx);
                tx.commit();
                return inserted;
            }
        };
    }

    /** Insert-only view of a printer's buffer that respects Fabric transactions. */
    private static final class Adapter extends SnapshotParticipant<Long> implements EnergyStorage {
        private final EnergyBuffer buffer;

        Adapter(EnergyBuffer buffer) {
            this.buffer = buffer;
        }

        @Override
        protected Long createSnapshot() {
            return buffer.amount();
        }

        @Override
        protected void readSnapshot(Long snapshot) {
            buffer.set(snapshot);
        }

        @Override
        public boolean supportsInsertion() {
            return true;
        }

        @Override
        public long insert(long maxAmount, TransactionContext transaction) {
            long accepted = buffer.insert(maxAmount, true);
            if (accepted > 0) {
                updateSnapshots(transaction);
                buffer.insert(accepted, false);
            }
            return accepted;
        }

        @Override
        public boolean supportsExtraction() {
            return false;
        }

        @Override
        public long extract(long maxAmount, TransactionContext transaction) {
            return 0;
        }

        @Override
        public long getAmount() {
            return buffer.amount();
        }

        @Override
        public long getCapacity() {
            return buffer.capacity();
        }
    }
}
