package com.nuclean.doteyes;

/**
 * Spots back-and-forth movement (a wave, a head shake, a nod): counts how many
 * times a value changes direction by at least {@code minSwing} within
 * {@code windowMs}. Pure Java.
 */
public final class ReversalCounter {

    private final float minSwing;
    private final long windowMs;
    private final int needed;

    private final long[] times = new long[16];
    private int count = 0;

    private boolean has = false;
    private float lo, hi;    // range seen before the first direction is known
    private float extreme;   // furthest point in the current direction
    private int dir = 0;     // +1 rising, -1 falling, 0 not known yet

    public ReversalCounter(float minSwing, long windowMs, int needed) {
        this.minSwing = minSwing;
        this.windowMs = windowMs;
        this.needed = needed;
    }

    /** Feed a new value; returns true when enough back-and-forth was seen. */
    public boolean add(float value, long now) {
        if (!has) {
            has = true;
            lo = hi = value;
            dir = 0;
            return false;
        }
        if (dir == 0) {
            lo = Math.min(lo, value);
            hi = Math.max(hi, value);
            if (hi - lo >= minSwing) {
                // Moving toward whichever end we're at now
                dir = (value == hi) ? 1 : -1;
                extreme = value;
            }
            return false;
        }

        if (dir == 1) {
            if (value > extreme) extreme = value;
            else if (value <= extreme - minSwing) {
                dir = -1;
                extreme = value;
                push(now);
            }
        } else {
            if (value < extreme) extreme = value;
            else if (value >= extreme + minSwing) {
                dir = 1;
                extreme = value;
                push(now);
            }
        }

        int recent = 0;
        for (int i = 0; i < count; i++) if (now - times[i] <= windowMs) recent++;
        if (recent >= needed) {
            reset();
            return true;
        }
        return false;
    }

    private void push(long now) {
        if (count == times.length) {
            System.arraycopy(times, 1, times, 0, times.length - 1);
            count--;
        }
        times[count++] = now;
    }

    public void reset() {
        has = false;
        count = 0;
        dir = 0;
    }
}
