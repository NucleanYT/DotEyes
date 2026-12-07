package com.nuclean.doteyes;

/**
 * Detects a hand wave from the camera's black-and-white (Y) image:
 * it looks for moving pixels that are NOT your face, follows where the
 * movement is left-to-right, and reports a wave when that swings back and
 * forth a few times quickly. Pure Java, no ML needed.
 */
public final class WaveDetector {

    private static final int GW = 48, GH = 36; // small motion grid
    private static final int DIFF = 22;        // brightness change that counts as motion

    private final int[] prev = new int[GW * GH];
    private final int[] cur = new int[GW * GH];
    private boolean hasPrev = false;

    private final ReversalCounter swings = new ReversalCounter(0.05f, 1700, 3);
    private long lastMotionAt = 0;
    private long cooldownUntil = 0;

    /**
     * @param y        Y (brightness) plane of the camera frame
     * @param w,h      frame size, rowStride bytes per row
     * @param rotation degrees to rotate the frame so it's upright (0/90/180/270)
     * @param face     face box in the UPRIGHT frame, as fractions {l, t, r, b}, or null
     * @return true when a wave was just detected
     */
    public boolean process(byte[] y, int w, int h, int rowStride, int rotation, float[] face, long now) {
        // Shrink the frame to a 48x36 grid (sampling 4 points per cell)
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

        // Motion outside the face; track the left-right centre of it (upright view)
        float fl = 0, ft = 0, fr = 0, fb = 0;
        if (face != null) {
            float padX = (face[2] - face[0]) * 0.15f, padY = (face[3] - face[1]) * 0.15f;
            fl = face[0] - padX; ft = face[1] - padY; fr = face[2] + padX; fb = face[3] + padY;
        }
        int moving = 0;
        float sumU = 0;
        for (int gy = 0; gy < GH; gy++) {
            for (int gx = 0; gx < GW; gx++) {
                int i = gy * GW + gx;
                if (Math.abs(cur[i] - prev[i]) < DIFF) continue;
                float nx = (gx + 0.5f) / GW, ny = (gy + 0.5f) / GH;
                float u, v; // upright coordinates 0..1
                switch (rotation) {
                    case 90:  u = 1 - ny; v = nx; break;
                    case 180: u = 1 - nx; v = 1 - ny; break;
                    case 270: u = ny; v = 1 - nx; break;
                    default:  u = nx; v = ny;
                }
                if (face != null && u >= fl && u <= fr && v >= ft && v <= fb) continue;
                moving++;
                sumU += u;
            }
        }
        System.arraycopy(cur, 0, prev, 0, cur.length);

        float frac = moving / (float) (GW * GH);
        if (frac > 0.35f) {           // whole picture moved: the phone moved, not a hand
            swings.reset();
            return false;
        }
        if (frac < 0.004f) {          // nothing moving
            if (now - lastMotionAt > 400) swings.reset();
            return false;
        }
        lastMotionAt = now;
        if (now < cooldownUntil) return false;

        if (swings.add(sumU / moving, now)) {
            cooldownUntil = now + 2500;
            return true;
        }
        return false;
    }
}
