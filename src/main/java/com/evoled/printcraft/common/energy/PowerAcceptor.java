package com.evoled.printcraft.common.energy;

/** Implemented by block entities that accept energy from PrintCraft generators. */
public interface PowerAcceptor {
    /** Offers energy, returns how much was accepted. */
    long acceptEnergy(long amount, boolean simulate);
}
