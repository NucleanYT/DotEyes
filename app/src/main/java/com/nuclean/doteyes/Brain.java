package com.nuclean.doteyes;

import java.util.Random;

/**
 * Decides how the eyes react. Feed it what the camera sees (face, waves) and
 * what the phone feels (taps, shakes); call {@link #update} every frame and it
 * sets the targets in the EyeState. Pure Java.
 *
 * Reactions:
 *  - follows your face with its eyes, tilts when you tilt your head
 *  - wave at it          -> it waves back (dot hand) and looks happy
 *  - smile               -> smiles back
 *  - wink / close eyes   -> copies you
 *  - get really close    -> surprised
 *  - shake head "no"     -> sad
 *  - nod "yes"           -> happy bounce
 *  - walk away           -> looks around, gets sleepy, falls asleep (Zzz)
 *  - come back           -> wakes up surprised, then happy
 *  - tap the screen      -> giggles
 *  - shake the phone     -> dizzy and grumpy
 */
public final class Brain {

    /** What the camera saw this frame (x/y already mirrored like a mirror). */
    public static final class Face {
        public boolean present;
        public float x, y;        // face centre, 0..1 on screen
        public float size;        // face width / frame width
        public float smile = -1;  // 0..1, or -1 if unknown
        public float eyeL = -1, eyeR = -1; // open probability for the screen-left/right eye
        public float roll, yaw, pitch;     // head angles in degrees
    }

    /** Short text describing what it's doing (for the little status line). */
    public String mood = "";

    private final Random rnd = new Random();

    private long lastFaceAt = 0, faceSince = 0; // starts awake
    private boolean greeted = false;
    private boolean asleep = false;
    private long wakeUntil = 0, happyUntil = 0, waveUntil = 0, tapUntil = 0;
    private long dizzyUntil = 0, sadUntil = 0, nodUntil = 0;
    private long blinkUntil = 0, nextBlinkAt = 2000;
    private long nextWanderAt = 0;
    private float wanderX = 0, wanderY = 0;

    private final Face face = new Face();
    private float backX = 0.5f, backY = 0.5f;
    private long backSeenAt = -100_000;
    private float smoothSmile = 0;
    private final ReversalCounter headShake = new ReversalCounter(9f, 1600, 3);
    private final ReversalCounter headNod = new ReversalCounter(7f, 1600, 3);

    // ------------------------------------------------------------ inputs

    public void onFace(Face f, long now) {
        if (f.present) {
            arrive(now);
            lastFaceAt = now;
            if (headShake.add(f.yaw, now)) sadUntil = now + 2400;
            if (headNod.add(f.pitch, now)) nodUntil = now + 1800;
        }
        face.present = f.present;
        face.x = f.x; face.y = f.y; face.size = f.size;
        face.smile = f.smile; face.eyeL = f.eyeL; face.eyeR = f.eyeR;
        face.roll = f.roll; face.yaw = f.yaw; face.pitch = f.pitch;
    }

    /** Someone showed up (face or hand): wake up / say hi if it's been a while. */
    private void arrive(long now) {
        if (!greeted || now - lastFaceAt > 1500) {
            faceSince = now;
            if (!greeted || asleep || now - lastFaceAt > 15_000) {
                wakeUntil = now + 1100;
                happyUntil = now + 2600;
                greeted = true;
            }
            asleep = false;
        }
    }

    /** The back camera sees something moving over the Glyph at (x, y), 0..1. */
    public void onBackMotion(float x, float y, long now) {
        arrive(now);
        lastFaceAt = now; // counts as "someone is here"
        backX = x;
        backY = y;
        backSeenAt = now;
    }

    public void onWave(long now) {
        waveUntil = now + 2800;
        if (asleep) { asleep = false; wakeUntil = now + 900; }
        lastFaceAt = Math.max(lastFaceAt, now - 1000); // someone is clearly there
    }

    public void onTap(long now) {
        tapUntil = now + 800;
        blinkUntil = now + 120;
        if (asleep) { asleep = false; wakeUntil = now + 900; lastFaceAt = now; }
    }

    public void onShake(long now) {
        dizzyUntil = now + 2600;
    }

    // ------------------------------------------------------------ update

    public void update(EyeState s, long now) {
        long away = now - lastFaceAt;
        boolean seen = face.present && away < 600;

        // Defaults
        float lookX = 0, lookY = 0, tilt = 0;
        float open = 1, openL = 1, openR = 1;
        float happy = 0, sad = 0, angry = 0, surprise = 0, sleepy = 0, bounce = 0, hand = 0, zzz = 0;
        mood = "";

        if (seen) {
            lookX = (face.x - 0.5f) * 2.6f;
            lookY = (face.y - 0.42f) * 2.4f;
            tilt = (float) Math.toRadians(clamp(face.roll, -25, 25));
            if (face.smile >= 0) smoothSmile += (face.smile - smoothSmile) * 0.3f;
            happy = smoothstep(0.45f, 0.8f, smoothSmile);
            if (happy > 0.5f) mood = "smiling back";
            if (face.size > 0.55f) { surprise = 1; mood = "whoa, too close!"; }

            // Copy winks / closed eyes (only when the camera is sure)
            boolean lShut = face.eyeL >= 0 && face.eyeL < 0.25f;
            boolean rShut = face.eyeR >= 0 && face.eyeR < 0.25f;
            boolean lOpen = face.eyeL > 0.6f, rOpen = face.eyeR > 0.6f;
            if (lShut && rOpen) { openL = 0; mood = "wink!"; }
            else if (rShut && lOpen) { openR = 0; mood = "wink!"; }
            else if (lShut && rShut) { open = 0; mood = "copying you"; }
        } else if (now - backSeenAt < 800) {
            // A hand moving over the Glyph side: look at it
            lookX = (backX - 0.5f) * 2.6f;
            lookY = (backY - 0.5f) * 2.4f;
            mood = "I see you back there";
        } else {
            // Nobody there: look around, then get sleepy, then sleep
            if (now >= nextWanderAt) {
                wanderX = rnd.nextFloat() * 2 - 1;
                wanderY = rnd.nextFloat() * 1.2f - 0.6f;
                nextWanderAt = now + 900 + rnd.nextInt(1800);
            }
            if (away > 5000) {
                lookX = wanderX;
                lookY = wanderY;
                mood = "where did you go?";
            }
            if (away > 18_000) {
                sleepy = smoothstep(18_000, 28_000, away);
                lookY = 0.4f;
                lookX *= 0.3f;
                mood = "getting sleepy…";
            }
            if (away > 28_000) asleep = true;
            if (asleep) {
                open = 0; sleepy = 1; zzz = 1; lookX = 0; lookY = 0.5f;
                mood = "zzz";
            }
        }

        // Events (later ones win)
        if (now < happyUntil) { happy = 1; if (mood.isEmpty()) mood = "hi!"; }
        if (now < nodUntil) { happy = 1; bounce = 1; mood = "yes!"; }
        if (now < sadUntil) { sad = 1; happy = 0; mood = "aww, no?"; }
        if (now < tapUntil) { happy = 1; bounce = 1; mood = "hehe"; }
        if (now < waveUntil) { happy = 1; hand = 1; bounce = 0.4f; mood = "hi! 👋"; }
        if (now < wakeUntil) { surprise = 1; happy = 0; open = 1; zzz = 0; sleepy = 0; mood = "oh! hi!"; }
        if (now < dizzyUntil) {
            float t = (dizzyUntil - now) / 400f;
            lookX = (float) Math.cos(t * 2.4) * 0.9f;
            lookY = (float) Math.sin(t * 2.4) * 0.7f;
            angry = 0.6f; happy = 0; sad = 0; open = Math.min(open, 0.75f);
            mood = "dizzy…";
        }

        // Random blinks while awake
        if (!asleep) {
            if (now >= nextBlinkAt) {
                blinkUntil = now + 130;
                nextBlinkAt = now + 2200 + rnd.nextInt(4000);
            }
            if (now < blinkUntil) open = 0;
        }

        s.tLookX = clamp(lookX, -1, 1);
        s.tLookY = clamp(lookY, -1, 1);
        s.tTilt = tilt;
        s.tOpenL = Math.min(open, openL);
        s.tOpenR = Math.min(open, openR);
        s.tHappy = happy;
        s.tSad = sad;
        s.tAngry = angry;
        s.tSurprise = surprise;
        s.tSleepy = sleepy;
        s.tBounce = bounce;
        s.tHand = hand;
        s.tZzz = zzz;
    }

    public boolean isAsleep() {
        return asleep;
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static float smoothstep(float a, float b, float x) {
        float t = clamp((x - a) / (b - a), 0, 1);
        return t * t * (3 - 2 * t);
    }
}
