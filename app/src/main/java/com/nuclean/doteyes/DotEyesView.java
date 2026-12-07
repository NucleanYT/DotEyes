package com.nuclean.doteyes;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;

/**
 * Draws the eyes as a Nothing-style dot grid filling the screen.
 * Every frame it asks the Brain what to do, eases the EyeState, and redraws.
 */
public class DotEyesView extends View {

    public interface FrameListener {
        /** Called once per drawn frame (used to update the Glyph Matrix). */
        void onFrame(EyeState state, long now);
    }

    private static final int DOTS_ACROSS = 36;

    private final Brain brain;
    private final EyeState state;
    private FrameListener listener;
    private String hint = null;

    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private EyeRenderer renderer;
    private long lastFrame = 0;

    public DotEyesView(Context c, Brain brain, EyeState state) {
        super(c);
        this.brain = brain;
        this.state = state;
        setBackgroundColor(Color.BLACK);
        text.setColor(0xFF8A8A8A);
        text.setTypeface(Typeface.MONOSPACE);
        text.setTextAlign(Paint.Align.CENTER);
    }

    public void setFrameListener(FrameListener l) {
        listener = l;
    }

    /** Small grey line at the bottom (e.g. "allow camera"). null = show mood. */
    public void setHint(String h) {
        hint = h;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        renderer = new EyeRenderer(EyeRenderer.screen(DOTS_ACROSS), w, h);
        text.setTextSize(w / 26f);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        long now = android.os.SystemClock.uptimeMillis();
        float dt = lastFrame == 0 ? 0.016f : Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;

        brain.update(state, now);
        state.step(dt);
        if (listener != null) listener.onFrame(state, now);

        int w = getWidth(), h = getHeight();
        if (renderer == null || w == 0) {
            postInvalidateOnAnimation();
            return;
        }
        float pitch = w / (float) DOTS_ACROSS;
        float radius = pitch * 0.36f;
        int rows = (int) (h / pitch);
        float yOff = (h - rows * pitch) / 2f;

        for (int r = 0; r < rows; r++) {
            float cy = yOff + (r + 0.5f) * pitch;
            for (int c = 0; c < DOTS_ACROSS; c++) {
                float cx = (c + 0.5f) * pitch;
                float b = renderer.brightness(cx, cy, state);
                // Faint grid of "off" dots, white "on" dots
                int g = 0x1C + Math.round(b * (0xFF - 0x1C));
                dot.setColor(Color.rgb(g, g, g));
                canvas.drawCircle(cx, cy, radius, dot);
            }
        }

        String line = hint != null ? hint : brain.mood;
        if (line != null && !line.isEmpty()) {
            canvas.drawText(line, w / 2f, h - pitch * 2.2f, text);
        }
        postInvalidateOnAnimation();
    }
}
