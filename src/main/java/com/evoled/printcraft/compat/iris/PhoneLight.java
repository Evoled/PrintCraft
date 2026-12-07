package com.evoled.printcraft.compat.iris;

/** Shared switch between the phone's shader hand light and Veil's real beam. Safe to load anywhere. */
public final class PhoneLight {
    /**
     * Set when Veil draws the flashlight as a real directional beam: the all-round shader hand light
     * then stays low, so the light goes where the phone points instead of everywhere.
     */
    public static volatile boolean directionalBeam;

    private PhoneLight() {
    }
}
