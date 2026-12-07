package com.nuclean.doteyes;

/**
 * Detects a hand wave from the camera's black-and-white (Y) image.
 * Pure Java, no ML needed.
 *
 * How: find pixels that changed since the last frame, ignoring your face and
 * body, and check they form ONE compact moving blob (a hand). Follow that
 * blob's left-right position; if it swings back and forth 4 times quickly,
 * that's a wave.
 *
 * Things that are NOT waves and get filtered out:
 *  - camera noise in dim light   (scattered changes, not one blob)
 *  - light flicker bands         (whole rows change: removed per row)
 *  - auto-exposure / phone moving (the whole picture changes)
 *  - head sway / talking / body  (face and body area are ignored)
 *  - nobody there                (only detects when a face is visible)
 */
public final class WaveDetector {

    private static final int GW = 48, GH = 36; // small motion grid
    private static final int DIFF = 30;        // brightness change that counts as motion
    private static final int MIN_CELLS = 10;   // smallest moving blob that counts as a hand

    /**
     * Back-camera mode (waving at the Glyph side): no face needed, and the hand
     * may be close to the lens so it can fill more of the picture.
     */
    private boolean backMode = false;

    private final int[] prev = new int[GW * GH];
    private final int[] cur = new int[GW * GH];
    private final int[] diff = new int[GW * GH];
    private final int[] rowTmp = new int[GW];
    private boolean hasPrev = false;

    private final ReversalCounter swings = new ReversalCounter(0.08f, 2000, 4);
    private float smoothU = Float.NaN; // running hand path (sum of movement steps); NaN = not started
    private long lastMotionAt = 0;
    private long cooldownUntil = 0;

    // Last frame's numbers, for tuning/tests
    public int dbgMoving;
    public float dbgCentre, dbgSpreadU, dbgSpreadV;
    public boolean dbgBlob;
    public float dbgCentreV;

    public void setBackMode(boolean back) {
        if (back != backMode) {
            backMode = back;
            hasPrev = false;
            swings.reset();
            smoothU = Float.NaN;
        }
    }

    /** True if a hand-like moving blob was seen in the last frame. */
    public boolean blobSeen() {
        return dbgBlob;
    }

    /** Where that blob was (upright picture, 0..1). */
    public float blobU() {
        return dbgCentre;
    }

    public float blobV() {
        return dbgCentreV;
    }

    /**
     * @param y        Y (brightness) plane of the camera frame
     * @param w,h      frame size, rowStride bytes per row
     * @param rotation degrees to rotate the frame so it's upright (0/90/180/270)
     * @param face     face box in the UPRIGHT frame, as fractions {l, t, r, b}, or null
     * @return true when a wave was just detected
     */
    public boolean process(byte[] y, int w, int h, int rowStride, int rotation, float[] face, long now) {
        // Shrink the frame to a 48x36 grid (average of 4 points per cell)
        for (int gy = 0; gy < GH; gy++) {
            for (int gx = 0; gx < GW; gx++) {
                int x0 = gx * w / GW, x1 = (gx + 1) * w / GW;
                int y0 = gy * h / GH, y1 = (gy + 1) * h / GH;
                int ax = x0 + (x1 - x0) / 4, bx = x0 + 3 * (x1 - x0) / 4;
                int ay = y0 + (y1 - y0) / 4, by = y0 + 3 * (y1 - y0) / 4;
                cur[gy * GW + gx] = ((y[ay * rowStride + ax] & 0xFF) + (y[ay * rowStride + bx] & 0xFF)
                        + (y[by * rowStride + ax] & 0xFF) + (y[by * rowStride + bx] & 0xFF)) >> 2;
            }
        }
        if (!hasPrev) {
            System.arraycopy(cur, 0, prev, 0, cur.length);
            hasPrev = true;
            return false;
        }

        // Changes since last frame, minus each sensor row's typical (median) change.
        // Light flicker and exposure changes shift whole rows at once; a hand only
        // covers part of a row, so the median ignores it.
        for (int gy = 0; gy < GH; gy++) {
            for (int gx = 0; gx < GW; gx++) {
                int i = gy * GW + gx;
                diff[i] = cur[i] - prev[i];
                rowTmp[gx] = diff[i];
            }
            java.util.Arrays.sort(rowTmp);
            // Flicker only nudges a row a little; a big change is a hand, keep it
            int median = Math.max(-18, Math.min(18, rowTmp[GW / 2]));
            for (int gx = 0; gx < GW; gx++) diff[gy * GW + gx] -= median;
        }
        System.arraycopy(cur, 0, prev, 0, cur.length);

        // Front camera: only look for waves while someone is actually there
        if (face == null && !backMode) {
            swings.reset();
            smoothU = Float.NaN;
            dbgBlob = false;
            return false;
        }
        float maxSpread = backMode ? 0.26f : 0.13f;
        float maxFrac = backMode ? 0.50f : 0.30f;
        float fl = 2, ft = 2, fr = -1, fb = -1; // "no face" box that matches nothing
        if (face != null) {
            float padX = (face[2] - face[0]) * 0.15f, padY = (face[3] - face[1]) * 0.15f;
            fl = face[0] - padX; ft = face[1] - padY; fr = face[2] + padX; fb = face[3] + padY;
        }

        int moving = 0;
        float su = 0, sv = 0, suu = 0, svv = 0;
        int nPos = 0, nNeg = 0;      // cells that got brighter / darker
        float sPos = 0, sNeg = 0;
        for (int gy = 0; gy < GH; gy++) {
            for (int gx = 0; gx < GW; gx++) {
                int dv = diff[gy * GW + gx];
                if (Math.abs(dv) < DIFF) continue;
                float nx = (gx + 0.5f) / GW, ny = (gy + 0.5f) / GH;
                float u, v; // upright coordinates 0..1
                switch (rotation) {
                    case 90:  u = 1 - ny; v = nx; break;
                    case 180: u = 1 - nx; v = 1 - ny; break;
                    case 270: u = ny; v = 1 - nx; break;
                    default:  u = nx; v = ny;
                }
                boolean inFace = u >= fl && u <= fr && v >= ft && v <= fb;
                boolean inBody = u >= fl && u <= fr && v > fb; // shoulders/chest under the face
                if (inFace || inBody) continue;
                moving++;
                su += u; sv += v; suu += u * u; svv += v * v;
                if (dv > 0) { nPos++; sPos += u; } else { nNeg++; sNeg += u; }
            }
        }

        float frac = moving / (float) (GW * GH);
        if (frac > maxFrac) {         // whole picture changed: phone moved
            dbgBlob = false;
            swings.reset();
            smoothU = Float.NaN;
            return false;
        }
        boolean blob = false;
        float mu = 0, mv = 0;
        if (moving >= MIN_CELLS) {
            mu = su / moving;
            mv = sv / moving;
            float spreadU = (float) Math.sqrt(Math.max(0, suu / moving - mu * mu));
            float spreadV = (float) Math.sqrt(Math.max(0, svv / moving - mv * mv));
            blob = spreadU < maxSpread && spreadV < maxSpread; // one compact thing moving
            dbgSpreadU = spreadU;
            dbgSpreadV = spreadV;
        }
        dbgMoving = moving;
        dbgCentre = mu;
        dbgCentreV = mv;
        dbgBlob = blob;
        if (!blob) {
            if (now - lastMotionAt > 350) {
                swings.reset();
                smoothU = Float.NaN;
            }
            return false;
        }
        lastMotionAt = now;
        if (now < cooldownUntil) return false;

        // Which way is the hand going? Its leading edge changes brightness one way
        // and its trailing edge the other, so (brighter centre - darker centre)
        // points along the movement. Adding that up gives the hand's path.
        if (nPos < 3 || nNeg < 3) return false;
        float step = sPos / nPos - sNeg / nNeg;
        if (Float.isNaN(smoothU)) smoothU = 0;
        smoothU += step;
        if (swings.add(smoothU, now)) {
            cooldownUntil = now + 4000;
            smoothU = Float.NaN;
            return true;
        }
        return false;
    }
}
