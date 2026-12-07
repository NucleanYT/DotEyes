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

    // Which camera watches you: auto = front, but the back one when lying face down
    private static final String[] CAM_MODES = {"auto", "back", "front"};
    private int camMode = 0;
    private TextView camPill;
    private boolean faceDown = false;
    private long downSince = 0, upSince = 0;

    private GlyphMatrixManager glyph;
    private boolean glyphReady = false;
    private long lastGlyphAt = 0;
    private final EyeRenderer glyphRenderer = new EyeRenderer(EyeRenderer.glyph(), 13, 13);
    private final int[] glyphFrame = new int[13 * 13];
    private final float[] glyphHand = new float[13 * 13];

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
        TextView update = pill("↻ update", dp);
        update.setOnClickListener(v -> updater.checkAndInstall());

        // Camera pill (top-left): auto -> back -> front
        camPill = pill("◐ cam: auto", dp);
        camPill.setOnClickListener(v -> {
            camMode = (camMode + 1) % CAM_MODES.length;
            camPill.setText("◐ cam: " + CAM_MODES[camMode]);
            applyCamera();
        });

        FrameLayout root = new FrameLayout(this);
        root.addView(view, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.END);
        lp.setMargins(0, (int) (20 * dp), (int) (16 * dp), 0);
        root.addView(update, lp);
        FrameLayout.LayoutParams lp2 = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START);
        lp2.setMargins((int) (16 * dp), (int) (20 * dp), 0, 0);
        root.addView(camPill, lp2);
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
        applyCamera();
    }

    /** Front camera normally; back camera (Glyph side) when face down or chosen. */
    private void applyCamera() {
        if (camera == null) return;
        boolean back = camMode == 1 || (camMode == 0 && faceDown);
        camera.setUseBack(back);
        if (camMode == 0) camPill.setText(back ? "◐ cam: auto (back)" : "◐ cam: auto");
    }

    private TextView pill(String text, float dp) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(0xFFBDBDBD);
        t.setTextSize(13);
        t.setTypeface(Typeface.MONOSPACE);
        t.setPadding((int) (14 * dp), (int) (8 * dp), (int) (14 * dp), (int) (8 * dp));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x26FFFFFF);
        bg.setStroke((int) dp, 0x40FFFFFF);
        bg.setCornerRadius(100 * dp);
        t.setBackground(bg);
        return t;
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

        // Lying face down (screen to the table, Glyph up)? Needs ~0.6 s to switch.
        if (z < -7f) {
            upSince = 0;
            if (downSince == 0) downSince = now;
            if (!faceDown && now - downSince > 600) { faceDown = true; applyCamera(); }
        } else if (z > -3f) {
            downSince = 0;
            if (upSince == 0) upSince = now;
            if (faceDown && now - upSince > 600) { faceDown = false; applyCamera(); }
        }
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
        boolean waving = s.hand > 0.3f;
        if (waving) GlyphArt.hand(glyphHand, s.time); // waving hand instead of eyes
        for (int y = 0; y < 13; y++) {
            for (int x = 0; x < 13; x++) {
                float b = !GlyphArt.isLed(x, y) ? 0
                        : waving ? glyphHand[y * 13 + x]
                        : glyphRenderer.brightness(x + 0.5f, y + 0.5f, s);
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
