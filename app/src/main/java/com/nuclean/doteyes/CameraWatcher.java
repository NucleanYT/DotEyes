package com.nuclean.doteyes;

import android.graphics.Rect;
import android.media.Image;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.util.Size;

import androidx.annotation.OptIn;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.resolutionselector.ResolutionSelector;
import androidx.camera.core.resolutionselector.ResolutionStrategy;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.lifecycle.LifecycleOwner;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.face.Face;
import com.google.mlkit.vision.face.FaceDetection;
import com.google.mlkit.vision.face.FaceDetector;
import com.google.mlkit.vision.face.FaceDetectorOptions;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Front camera -> face tracking (ML Kit, runs on the phone, no internet)
 * + wave detection. Sends everything to the Brain on the main thread.
 */
public class CameraWatcher {

    private static final String TAG = "DotEyesCam";

    private final android.content.Context context;
    private final LifecycleOwner owner;
    private final Brain brain;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final WaveDetector waves = new WaveDetector();
    private final FaceDetector faces;

    private byte[] yCopy = new byte[0];
    private volatile float[] lastFaceBox = null; // upright, fractions {l,t,r,b}

    public CameraWatcher(android.content.Context context, LifecycleOwner owner, Brain brain) {
        this.context = context;
        this.owner = owner;
        this.brain = brain;
        FaceDetectorOptions opts = new FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL) // smile + eyes
                .setMinFaceSize(0.12f)
                .build();
        faces = FaceDetection.getClient(opts);
    }

    public void start() {
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(context);
        future.addListener(() -> {
            try {
                ProcessCameraProvider provider = future.get();
                ResolutionSelector res = new ResolutionSelector.Builder()
                        .setResolutionStrategy(new ResolutionStrategy(new Size(640, 480),
                                ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                        .build();
                ImageAnalysis analysis = new ImageAnalysis.Builder()
                        .setResolutionSelector(res)
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build();
                analysis.setAnalyzer(worker, this::analyze);
                provider.unbindAll();
                provider.bindToLifecycle(owner, CameraSelector.DEFAULT_FRONT_CAMERA, analysis);
            } catch (Exception e) {
                Log.w(TAG, "Camera failed to start", e);
            }
        }, context.getMainExecutor());
    }

    public void shutdown() {
        worker.shutdown();
        faces.close();
    }

    @OptIn(markerClass = ExperimentalGetImage.class)
    private void analyze(ImageProxy proxy) {
        Image image = proxy.getImage();
        if (image == null) {
            proxy.close();
            return;
        }
        int rotation = proxy.getImageInfo().getRotationDegrees();
        int w = proxy.getWidth(), h = proxy.getHeight();
        long now = SystemClock.uptimeMillis();

        // 1) Wave detection on the brightness (Y) plane
        try {
            ImageProxy.PlaneProxy yPlane = proxy.getPlanes()[0];
            ByteBuffer buf = yPlane.getBuffer();
            int size = buf.remaining();
            if (yCopy.length < size) yCopy = new byte[size];
            buf.get(yCopy, 0, size);
            buf.rewind();
            if (waves.process(yCopy, w, h, yPlane.getRowStride(), rotation, lastFaceBox, now)) {
                main.post(() -> brain.onWave(SystemClock.uptimeMillis()));
            }
        } catch (Exception e) {
            Log.w(TAG, "Wave check failed", e);
        }

        // 2) Face tracking
        boolean sideways = rotation == 90 || rotation == 270;
        final float uprightW = sideways ? h : w;
        final float uprightH = sideways ? w : h;
        InputImage input = InputImage.fromMediaImage(image, rotation);
        faces.process(input)
                .addOnSuccessListener(list -> handleFaces(list, uprightW, uprightH))
                .addOnFailureListener(e -> Log.w(TAG, "Face detection failed", e))
                .addOnCompleteListener(t -> proxy.close());
    }

    private void handleFaces(List<Face> list, float fw, float fh) {
        Face best = null;
        for (Face f : list) {
            if (best == null || f.getBoundingBox().width() > best.getBoundingBox().width()) best = f;
        }
        Brain.Face out = new Brain.Face();
        if (best != null) {
            Rect b = best.getBoundingBox();
            lastFaceBox = new float[]{b.left / fw, b.top / fh, b.right / fw, b.bottom / fh};
            out.present = true;
            // The camera sees you un-mirrored; flip left/right so the eyes look AT you
            out.x = 1f - b.exactCenterX() / fw;
            out.y = b.exactCenterY() / fh;
            out.size = b.width() / fw;
            out.smile = prob(best.getSmilingProbability());
            out.eyeL = prob(best.getLeftEyeOpenProbability());
            out.eyeR = prob(best.getRightEyeOpenProbability());
            out.roll = best.getHeadEulerAngleZ();
            out.yaw = best.getHeadEulerAngleY();
            out.pitch = best.getHeadEulerAngleX();
        } else {
            lastFaceBox = null;
        }
        main.post(() -> brain.onFace(out, SystemClock.uptimeMillis()));
    }

    private static float prob(Float p) {
        return p == null ? -1f : p;
    }
}
