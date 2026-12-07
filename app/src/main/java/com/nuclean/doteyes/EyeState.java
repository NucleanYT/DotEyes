package com.nuclean.doteyes;

/**
 * Everything that describes how the eyes look right now. The Brain sets the
 * "target" values; {@link #step} eases the current values toward them so
 * everything moves smoothly. Pure Java.
 */
public final class EyeState {

    // Current (drawn) values
    public float lookX, lookY;          // -1..1, where the eyes look
    public float tilt;                  // radians, whole face tilt
    public float openL = 1, openR = 1;  // 0 closed .. 1 open (L/R = screen side)
    public float happy, sad, angry, surprise, sleepy; // 0..1 expressions
    public float bounce;                // 0..1 bouncing amount
    public float hand;                  // 0..1 waving hand visibility
    public float zzz;                   // 0..1 sleeping "Z"s visibility

    // Targets (set by the Brain every frame)
    public float tLookX, tLookY, tTilt;
    public float tOpenL = 1, tOpenR = 1;
    public float tHappy, tSad, tAngry, tSurprise, tSleepy, tBounce, tHand, tZzz;

    /** Seconds since start, used for wobbles and the hand wave. */
    public float time;

    public void step(float dtSec) {
        time += dtSec;
        lookX = ease(lookX, tLookX, dtSec, 0.09f);
        lookY = ease(lookY, tLookY, dtSec, 0.09f);
        tilt = ease(tilt, tTilt, dtSec, 0.15f);
        openL = ease(openL, tOpenL, dtSec, 0.035f); // blinks are fast
        openR = ease(openR, tOpenR, dtSec, 0.035f);
        happy = ease(happy, tHappy, dtSec, 0.12f);
        sad = ease(sad, tSad, dtSec, 0.15f);
        angry = ease(angry, tAngry, dtSec, 0.15f);
        surprise = ease(surprise, tSurprise, dtSec, 0.08f);
        sleepy = ease(sleepy, tSleepy, dtSec, 0.4f);
        bounce = ease(bounce, tBounce, dtSec, 0.15f);
        hand = ease(hand, tHand, dtSec, 0.12f);
        zzz = ease(zzz, tZzz, dtSec, 0.5f);
    }

    /** Moves cur toward target; tau = seconds to get ~63% of the way. */
    private static float ease(float cur, float target, float dt, float tau) {
        float k = 1f - (float) Math.exp(-dt / tau);
        return cur + (target - cur) * k;
    }
}
