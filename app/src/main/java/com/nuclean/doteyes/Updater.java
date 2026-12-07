package com.nuclean.doteyes;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * The Update button: checks the newest GitHub release of NucleanYT/DotEyes,
 * and if it's a newer build, downloads the APK and installs it over this one.
 */
public class Updater {

    private static final String TAG = "DotEyesUpdate";
    private static final String LATEST =
            "https://api.github.com/repos/NucleanYT/DotEyes/releases/latest";

    /** Where progress messages go (shown on screen). */
    public interface Status {
        void show(String message, boolean done);
    }

    private final Activity activity;
    private final Status status;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean busy = false;

    public Updater(Activity activity, Status status) {
        this.activity = activity;
        this.status = status;
    }

    public void checkAndInstall() {
        if (busy) return;
        // Android needs a one-time OK before an app can install updates
        if (!activity.getPackageManager().canRequestPackageInstalls()) {
            say("allow \"install unknown apps\", then tap update again", true);
            activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + activity.getPackageName())));
            return;
        }
        busy = true;
        say("checking for updates…", false);
        new Thread(this::run, "updater").start();
    }

    private void run() {
        try {
            long mine = activity.getPackageManager()
                    .getPackageInfo(activity.getPackageName(), 0).getLongVersionCode();

            JSONObject rel = new JSONObject(get(LATEST));
            String tag = rel.optString("tag_name", "");        // e.g. "build-7"
            long latest = parseBuild(tag);
            String apkUrl = null;
            JSONArray assets = rel.optJSONArray("assets");
            if (assets != null) {
                for (int i = 0; i < assets.length(); i++) {
                    JSONObject a = assets.getJSONObject(i);
                    if (a.optString("name").endsWith(".apk")) {
                        apkUrl = a.optString("browser_download_url");
                        break;
                    }
                }
            }
            if (latest <= mine || apkUrl == null) {
                say("you're up to date (build " + mine + ")", true);
                busy = false;
                return;
            }

            File apk = new File(activity.getCacheDir(), "update.apk");
            download(apkUrl, apk, latest);
            say("installing build " + latest + "…", false);
            install(apk);
        } catch (Exception e) {
            Log.w(TAG, "Update failed", e);
            say("update failed: " + e.getMessage(), true);
        }
        busy = false;
    }

    static long parseBuild(String tag) {
        String digits = tag.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) return -1;
        try {
            return Long.parseLong(digits);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private String get(String url) throws Exception {
        HttpURLConnection c = open(url);
        c.setRequestProperty("Accept", "application/vnd.github+json");
        try (InputStream in = c.getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } finally {
            c.disconnect();
        }
    }

    private void download(String url, File out, long build) throws Exception {
        HttpURLConnection c = open(url); // GitHub redirects to its file server; followed automatically
        long total = c.getContentLengthLong();
        try (InputStream in = c.getInputStream(); OutputStream os = new FileOutputStream(out)) {
            byte[] buf = new byte[64 * 1024];
            long got = 0;
            int lastPct = -1, n;
            while ((n = in.read(buf)) > 0) {
                os.write(buf, 0, n);
                got += n;
                int pct = total > 0 ? (int) (got * 100 / total) : -1;
                if (pct != lastPct && pct % 5 == 0) {
                    lastPct = pct;
                    say("downloading build " + build + "… " + pct + "%", false);
                }
            }
        } finally {
            c.disconnect();
        }
    }

    private static HttpURLConnection open(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestProperty("User-Agent", "DotEyes-app");
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setInstanceFollowRedirects(true);
        int code = c.getResponseCode();
        if (code >= 400) throw new Exception("server said " + code);
        return c;
    }

    /** Hands the APK to Android's installer; it shows the "Update this app?" screen. */
    private void install(File apk) throws Exception {
        PackageInstaller pi = activity.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(activity.getPackageName());
        int id = pi.createSession(params);
        try (PackageInstaller.Session session = pi.openSession(id)) {
            try (InputStream in = new FileInputStream(apk);
                 OutputStream out = session.openWrite("update", 0, apk.length())) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                session.fsync(out);
            }
            Intent done = new Intent(activity, InstallReceiver.class);
            PendingIntent pending = PendingIntent.getBroadcast(activity, id, done,
                    PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            session.commit(pending.getIntentSender());
        }
    }

    private void say(String msg, boolean done) {
        main.post(() -> status.show(msg, done));
    }
}
