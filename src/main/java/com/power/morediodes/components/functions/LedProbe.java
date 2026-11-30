package com.power.morediodes.components.functions;

import org.patryk3211.powergrid.electricity.sim.special.PNJunctionWire;

/**
 * Trustworthy "how much current really flows through this LED" reader, shared by the matrices,
 * the 7-segment display and the bargraph.
 *
 * Why it exists: {@link PNJunctionWire#current()} is only the solver's linearised value
 * (Ieq + G * V of the last iteration). While the network has not converged - which is exactly what
 * happens when one pin of an LED is left unconnected (a dangling node with nothing to settle it) - that value
 * can be stale and large although no real loop exists, so the LED lit up with the negative (or positive)
 * side not connected.
 *
 * A reading is accepted only when
 *   1. the LED is in a network and that network has converged, and
 *   2. the current agrees with the diode equation evaluated at the voltage that really is across the LED
 *      (a stale linearisation gives a big current at a tiny voltage).
 * An unusable reading keeps the previous value for a short grace period (slow-converging circuits do
 * not flicker) and then counts as 0, so a pin that never settles stays dark.
 */
public final class LedProbe {

    /** Ticks an unusable reading may keep the last value before the LED is treated as off. */
    private static final int GRACE_TICKS = 20;
    /** Allowed overshoot of the solver current over the diode equation (relative). */
    private static final double TOLERANCE = 1.5D;
    /** Allowed absolute overshoot (A), covers solver noise around zero. */
    private static final double ABS_TOLERANCE = 1.0e-5D;

    private final PNJunctionWire[] leds;
    private final double saturationCurrent;
    private final int[] badTicks;
    private final double[] last;

    public LedProbe(PNJunctionWire[] leds, double saturationCurrent) {
        this.leds = leds;
        this.saturationCurrent = saturationCurrent;
        this.badTicks = new int[leds.length];
        this.last = new double[leds.length];
    }

    /** Trusted forward current (A) of LED i; 0 for a burnt (null) or unconnected LED. */
    public double current(int i) {
        PNJunctionWire led = leds[i];
        if (led == null || led.getNetwork() == null) {
            reset(i);
            return 0;
        }
        double raw = led.current();
        double v = led.potentialDifference();
        double expected = v > 0 ? LedPhysics.currentAt(v, saturationCurrent) : 0;
        boolean consistent = Double.isFinite(raw) && raw <= expected * TOLERANCE + ABS_TOLERANCE;

        if (led.isConverged() && consistent) {
            badTicks[i] = 0;
            return last[i] = Math.max(raw, 0);
        }
        if (++badTicks[i] <= GRACE_TICKS)
            return last[i];
        return last[i] = 0;
    }

    private void reset(int i) {
        badTicks[i] = 0;
        last[i] = 0;
    }
}
