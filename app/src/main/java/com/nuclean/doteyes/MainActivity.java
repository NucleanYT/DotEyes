package com.nuclean.doteyes;

import android.Manifest;
import android.content.ComponentName;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.activity.ComponentActivity;

import com.nothing.ketchum.Glyph;
import com.nothing.ketchum.GlyphMatrixManager;

/**
 * Dot Eyes: two big dot-matrix eyes that watch you through the front camera
 * and react — wave and they wave back, smile and they smile, and more.
 * The same eyes also show on the back Glyph Matrix.
 */
public class MainActivity extends ComponentActivity implements SensorEventListener {

    private static final String TAG = "DotEyes";
    private static final int REQ_CAMERA = 7;
    /** Glyph Matrix update rate (ms between frames). */
    private static final long GLYPH_FRAME_MS = 60;

    private final Brain brain = new Brain();
    private final EyeState state = new EyeState();
    private DotEyesView view;
    private CameraWatcher camera;
    private Updater updater;

    private SensorManager sensors;
    private long lastJoltAt = 0;

    private GlyphMatrixManager glyph;
    private boolean glyphReady = false;
    private long lastGlyphAt = 0;
    private final EyeRenderer glyphRenderer = new EyeRenderer(EyeRenderer.glyph(), 13, 13);
    private final int[] glyphFrame = new int[13 * 13];

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        view = new DotEyesView(this, brain, state);
        view.setFrameListener(this::drawGlyph);
        view.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN) brain.onTap(SystemClock.uptimeMillis());
            return true;
        });
        // Small "update" pill in the top-right corner
        float dp = getResources().getDisplayMetrics().density;
        TextView update = new TextView(this);
        update.setText("↻ update");
        update.setTextColor(0xFFBDBDBD);
        update.setTextSize(13);
        update.setTypeface(Typeface.MONOSPACE);
        update.setPadding((int) (14 * dp), (int) (8 * dp), (int) (14 * dp), (int) (8 * dp));
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(0x26FFFFFF);
        pill.setStroke((int) dp, 0x40FFFFFF);
        pill.setCornerRadius(100 * dp);
        update.setBackground(pill);
        update.setOnClickListener(v -> updater.checkAndInstall());

        FrameLayout root = new FrameLayout(this);
        root.addView(view, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.END);
        lp.setMargins(0, (int) (20 * dp), (int) (16 * dp), 0);
        root.addView(update, lp);
        setContentView(root);
        hideSystemBars();

        updater = new Updater(this, (msg, done) -> {
            view.setHint(msg);
            if (done) view.postDelayed(() -> view.setHint(null), 4000);
        });

        sensors = getSystemService(SensorManager.class);
        startGlyph();

        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        } else {
            view.setHint("allow the camera so I can see you");
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode != REQ_CAMERA) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            view.setHint(null);
            startCamera();
        } else {
            view.setHint("no camera: I can't see you (tap or shake me though)");
        }
    }

    private void startCamera() {
        if (camera != null) return;
        camera = new CameraWatcher(this, this, brain);
        camera.start(); // stops/starts with the app automatically
    }

    // --------------------------------------------------------- shake

    @Override
    protected void onResume() {
        super.onResume();
        Sensor acc = sensors == null ? null : sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (acc != null) sensors.registerListener(this, acc, SensorManager.SENSOR_DELAY_GAME);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (sensors != null) sensors.unregisterListener(this);
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        float x = e.values[0], y = e.values[1], z = e.values[2];
        float g = (float) Math.sqrt(x * x + y * y + z * z) / SensorManager.GRAVITY_EARTH;
        long now = SystemClock.uptimeMillis();
        if (g > 2.3f) {
            // Two strong jolts close together = a shake
            if (now - lastJoltAt > 120 && now - lastJoltAt < 700) brain.onShake(now);
            lastJoltAt = now;
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    // --------------------------------------------------------- glyph

    private void startGlyph() {
        try {
            glyph = GlyphMatrixManager.getInstance(getApplicationContext());
            glyph.init(new GlyphMatrixManager.Callback() {
                @Override
                public void onServiceConnected(ComponentName name) {
                    try {
                        glyph.register(Glyph.DEVICE_25111p); // Phone (4a) Pro
                        glyphReady = true;
                    } catch (Exception e) {
                        Log.w(TAG, "Glyph register failed", e);
                    }
                }

                @Override
                public void onServiceDisconnected(ComponentName name) {
                    glyphReady = false;
                }
            });
        } catch (Exception e) {
            Log.w(TAG, "No Glyph Matrix on this phone", e);
            glyph = null;
        }
    }

    /** Draws the same eyes, tiny, on the 13x13 Glyph Matrix (~16 fps). */
    private void drawGlyph(EyeState s, long now) {
        if (!glyphReady || glyph == null || now - lastGlyphAt < GLYPH_FRAME_MS) return;
        lastGlyphAt = now;
        for (int y = 0; y < 13; y++) {
            for (int x = 0; x < 13; x++) {
                int dx = x - 6, dy = y - 6;
                float b = dx * dx + dy * dy <= 41 ? glyphRenderer.brightness(x + 0.5f, y + 0.5f, s) : 0;
                glyphFrame[y * 13 + x] = Math.round(b * 2047); // 2047 = full brightness
            }
        }
        try {
            glyph.setAppMatrixFrame(glyphFrame);
        } catch (Exception e) {
            Log.w(TAG, "Glyph frame failed", e);
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (glyph != null) {
            try {
                glyph.closeAppMatrix();
            } catch (Exception e) {
                Log.w(TAG, "closeAppMatrix failed", e);
            }
        }
    }

    @Override
    protected void onDestroy() {
        if (camera != null) camera.shutdown();
        if (glyph != null) {
            try {
                glyph.unInit();
            } catch (Exception e) {
                Log.w(TAG, "unInit failed", e);
            }
        }
        super.onDestroy();
    }

    private void hideSystemBars() {
        WindowInsetsController c = getWindow().getInsetsController();
        if (c != null) {
            c.hide(WindowInsets.Type.systemBars());
            c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        }
    }
}
