package com.nuclean.doteyes;

/**
 * Works out how bright each dot should be (0..1) for a given EyeState.
 * Shapes are built from "signed distance" maths: negative = inside a shape.
 * The same code draws the big eyes on the screen and the tiny 13x13 ones on
 * the Glyph Matrix — only the sizes differ. Pure Java.
 */
public final class EyeRenderer {

    /** Layout, as fractions of the canvas width (except centreY: fraction of height). */
    public static final class Layout {
        float spacing, halfW, halfH, centreY, lookRangeX, lookRangeY, lineHalf, edge;
        boolean showHand, showZzz;
    }

    /** Big eyes for the phone screen, which has about {@code dotsAcross} dots across. */
    public static Layout screen(int dotsAcross) {
        Layout l = new Layout();
        l.spacing = 0.21f;
        l.halfW = 0.12f;
        l.halfH = 0.19f;
        l.centreY = 0.42f;
        l.lookRangeX = 0.08f;
        l.lookRangeY = 0.08f;
        l.lineHalf = 0.55f / dotsAcross; // closed eye = one row of dots
        l.edge = 0.9f / dotsAcross;      // soft edge about one dot wide
        l.showHand = true;
        l.showZzz = true;
        return l;
    }

    /** Small eyes for the 13x13 Glyph Matrix. */
    public static Layout glyph() {
        Layout l = new Layout();
        l.spacing = 0.22f;
        l.halfW = 0.13f;
        l.halfH = 0.25f;
        l.centreY = 0.5f;
        l.lookRangeX = 0.06f;
        l.lookRangeY = 0.06f;
        l.lineHalf = 0.5f / 13f;
        l.edge = 1.0f / 13f;
        l.showHand = false;
        l.showZzz = false;
        return l;
    }

    private final Layout L;
    private final float W, H;

    public EyeRenderer(Layout layout, float width, float height) {
        this.L = layout;
        this.W = width;
        this.H = height;
    }

    /** Brightness 0..1 of the point (px, py) in canvas pixels. */
    public float brightness(float px, float py, EyeState s) {
        float u = px / W, v = py / W; // work in "width units" so shapes stay round

        // Face centre (with bounce), then undo the face tilt around it
        float fcx = 0.5f;
        float fcy = (L.centreY * H) / W - s.bounce * 0.03f * (float) Math.abs(Math.sin(s.time * 9));
        float c = (float) Math.cos(-s.tilt), sn = (float) Math.sin(-s.tilt);
        float rx = (u - fcx) * c - (v - fcy) * sn;
        float ry = (u - fcx) * sn + (v - fcy) * c;

        float lookX = clamp(s.lookX, -1, 1) * L.lookRangeX;
        float lookY = clamp(s.lookY, -1, 1) * L.lookRangeY;

        float d = Math.min(
                eye(rx - (-L.spacing + lookX), ry - lookY, -1, s.openL, s),
                eye(rx - (L.spacing + lookX), ry - lookY, +1, s.openR, s));
        float b = smooth(d);

        if (L.showHand && s.hand > 0.01f) {
            float hx = u - 0.70f, hy = v - (0.80f * H / W);
            b = Math.max(b, smooth(hand(hx, hy, s)) * s.hand);
        }
        if (L.showZzz && s.zzz > 0.01f) {
            b = Math.max(b, zzz(u, v, s) * s.zzz);
        }
        return b;
    }

    // ---------------------------------------------------------------- eye

    /** Signed distance to one eye. side: -1 = left eye on screen, +1 = right. */
    private float eye(float x, float y, int side, float open, EyeState s) {
        float grow = 1f + 0.18f * s.surprise;
        float hw = L.halfW * grow * (1f - 0.12f * s.surprise);
        float fullH = L.halfH * grow;
        float hh = Math.max(fullH * clamp(open, 0, 1), L.lineHalf);
        // Squish while closing: rounder when surprised
        float r = Math.min(hw, hh) * (0.55f + 0.45f * Math.max(s.surprise, s.happy));
        float dBox = roundBox(x, y, hw, hh, r);

        // Eyelid line from above: sleepy (flat), angry (inner corner down), sad (outer down)
        float inner = -side * x / hw; // +1 at the inner corner, -1 at the outer
        float drop = Math.max(Math.max(
                0.55f * s.sleepy,
                s.angry * (0.30f + 0.45f * inner)),
                s.sad * (0.30f - 0.45f * inner));
        float lidY = -hh + 2f * hh * drop;
        float dLid = lidY - y;

        // Happy: a circle bites the bottom off, leaving an upside-down "U" (^ ^)
        float dHappy = -1;
        if (s.happy > 0.01f) {
            float cy = hh * (0.5f + (1f - s.happy) * 2.6f);
            float R = hh * 0.85f;
            dHappy = R - len(x, y - cy);
        }
        return Math.max(dBox, Math.max(dLid, dHappy));
    }

    // --------------------------------------------------------------- hand

    /** A waving dot hand, rocking around its wrist. */
    private float hand(float x, float y, EyeState s) {
        float ang = (float) Math.sin(s.time * 2 * Math.PI * 2.2) * 0.5f;
        float c = (float) Math.cos(-ang), sn = (float) Math.sin(-ang);
        float rx = x * c - y * sn, ry = x * sn + y * c;

        final float k = 1.7f; // overall hand size
        rx /= k;
        ry /= k;
        float d = roundBox(rx, ry + 0.06f, 0.075f, 0.065f, 0.03f);      // palm
        float[] fx = {-0.057f, -0.019f, 0.019f, 0.057f};
        float[] fl = {0.055f, 0.07f, 0.068f, 0.05f};
        for (int i = 0; i < 4; i++)                                      // fingers
            d = Math.min(d, roundBox(rx - fx[i], ry + 0.12f + fl[i] / 2, 0.0095f, fl[i] / 2 + 0.01f, 0.0095f));
        float tc = (float) Math.cos(0.7), ts = (float) Math.sin(0.7);    // thumb
        float tx = rx + 0.09f, ty = ry + 0.07f;
        d = Math.min(d, roundBox(tx * tc - ty * ts, tx * ts + ty * tc, 0.011f, 0.04f, 0.011f));
        return d * k;
    }

    // ---------------------------------------------------------------- zzz

    /** Three "Z"s floating up from the top-right while asleep. */
    private float zzz(float u, float v, EyeState s) {
        float best = 0;
        for (int i = 0; i < 3; i++) {
            float phase = (s.time * 0.35f + i / 3f) % 1f;
            float size = 0.05f + 0.04f * phase;
            float zx = 0.70f + 0.12f * phase;
            float zy = (0.25f * H / W) - 0.22f * phase;
            float alpha = phase < 0.15f ? phase / 0.15f : (1f - phase) / 0.85f;
            float d = zShape(u - zx, v - zy, size);
            best = Math.max(best, smooth(d) * alpha);
        }
        return best;
    }

    private float zShape(float x, float y, float s) {
        float t = L.lineHalf * 0.9f;
        float top = segment(x, y, -s, -s, s, -s) - t;
        float diag = segment(x, y, s, -s, -s, s) - t;
        float bot = segment(x, y, -s, s, s, s) - t;
        return Math.min(top, Math.min(diag, bot));
    }

    // --------------------------------------------------------------- maths

    private float smooth(float d) {
        return clamp(0.5f - d / L.edge, 0, 1);
    }

    static float roundBox(float x, float y, float hw, float hh, float r) {
        r = Math.min(r, Math.min(hw, hh));
        float qx = Math.abs(x) - hw + r, qy = Math.abs(y) - hh + r;
        return len(Math.max(qx, 0), Math.max(qy, 0)) + Math.min(Math.max(qx, qy), 0) - r;
    }

    static float segment(float px, float py, float ax, float ay, float bx, float by) {
        float pax = px - ax, pay = py - ay, bax = bx - ax, bay = by - ay;
        float h = clamp((pax * bax + pay * bay) / (bax * bax + bay * bay), 0, 1);
        return len(pax - bax * h, pay - bay * h);
    }

    static float len(float x, float y) {
        return (float) Math.sqrt(x * x + y * y);
    }

    static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
