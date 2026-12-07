package com.nuclean.doteyes;

/**
 * Pixel art for the 13x13 Glyph Matrix. Pure Java.
 */
public final class GlyphArt {

    /** A waving hand (thumb on the left), 9 wide x 10 tall. */
    private static final String[] HAND = {
            "..#.#.#..",
            "..#.#.#.#",
            "..#.#.#.#",
            "..#.#.#.#",
            "#.#######",
            "#########",
            ".########",
            "..######.",
            "...####..",
            "...####..",
    };

    private GlyphArt() {}

    /** True where the 13x13 matrix has a real LED (a 137-LED circle). */
    public static boolean isLed(int x, int y) {
        int dx = x - 6, dy = y - 6;
        return dx * dx + dy * dy <= 41;
    }

    /**
     * Draws the hand into a 13x13 brightness frame (0..1), rocking side to
     * side: the fingertips swing, the wrist stays put.
     */
    public static void hand(float[] out, float time) {
        java.util.Arrays.fill(out, 0f);
        float swing = (float) Math.sin(time * 2 * Math.PI * 2.2); // same speed as the screen hand
        int rows = HAND.length, cols = HAND[0].length();
        int top = 2, left = 2;
        for (int r = 0; r < rows; r++) {
            int shift = Math.round(swing * 1.6f * (rows - 1 - r) / (rows - 1)); // top moves most
            for (int c = 0; c < cols; c++) {
                if (HAND[r].charAt(c) != '#') continue;
                int x = left + c + shift, y = top + r;
                if (x >= 0 && x < 13 && isLed(x, y)) out[y * 13 + x] = 1f;
            }
        }
    }
}
