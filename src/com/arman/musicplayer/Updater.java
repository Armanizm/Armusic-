package com.arman.musicplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

/**
 * v2.9: in-app updates from the public GitHub repo (Armanizm/Armusic-).
 * version.json on main: {"versionCode":234,"versionName":"2.9","apk":"https://…","sha256":"…","notes":"…"}.
 * The APK is streamed straight into a PackageInstaller session (no file provider needed), its SHA-256 checked,
 * then Android asks the user to confirm. Android itself refuses an APK signed with another key.
 */
final class Updater {
    private Updater() {}

    static final String VERSION_URL = "https://raw.githubusercontent.com/Armanizm/Armusic-/main/version.json";
    private static final String PREFS = "armusic_update";
    private static final long DAY = 86_400_000L;

    static final class Info {
        final long code; final String name, apk, sha256, notes;
        Info(long code, String name, String apk, String sha256, String notes) {
            this.code = code; this.name = name; this.apk = apk; this.sha256 = sha256; this.notes = notes;
        }
    }

    /** Pure; unit-tested. */
    static Info parse(String json) throws Exception {
        JSONObject o = new JSONObject(json);
        return new Info(o.getLong("versionCode"), o.optString("versionName"), o.getString("apk"),
                o.optString("sha256").toLowerCase(java.util.Locale.ROOT), o.optString("notes"));
    }

    static long currentCode(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
        } catch (Exception e) { return 0; }
    }

    private static String get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000); c.setReadTimeout(20000); c.setUseCaches(false);
        c.setRequestProperty("Cache-Control", "no-cache");
        try {
            if (c.getResponseCode() / 100 != 2) throw new IllegalStateException("HTTP " + c.getResponseCode());
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                byte[] buf = new byte[8192]; int n;
                while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
                return b.toString("UTF-8");
            }
        } finally { c.disconnect(); }
    }

    private static void toast(Activity a, String s) {
        if (!a.isFinishing()) Toast.makeText(a, Tr.t(s), Toast.LENGTH_LONG).show();
    }

    /** Silent, at most once a day; shows the dialog once per new version. */
    static void autoCheck(Activity a) {
        SharedPreferences p = a.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        if (now - p.getLong("last", 0) < DAY) return;
        p.edit().putLong("last", now).apply();
        AppExecutors.bg().execute(() -> {
            Info i;
            try { i = parse(get(VERSION_URL)); } catch (Exception e) { return; }
            if (i.code <= currentCode(a) || p.getLong("shown", 0) == i.code) return;
            a.runOnUiThread(() -> {
                if (a.isFinishing() || a.isDestroyed()) return;
                p.edit().putLong("shown", i.code).apply();
                offer(a, i);
            });
        });
    }

    /** Settings → About → Check for updates. */
    static void manualCheck(Activity a) {
        toast(a, "Checking for updates…");
        AppExecutors.bg().execute(() -> {
            try {
                Info i = parse(get(VERSION_URL));
                a.runOnUiThread(() -> {
                    if (a.isFinishing() || a.isDestroyed()) return;
                    if (i.code <= currentCode(a)) toast(a, "You have the latest version.");
                    else offer(a, i);
                });
            } catch (Exception e) {
                a.runOnUiThread(() -> toast(a, "Update check failed: " + e.getMessage()));
            }
        });
    }

    private static void offer(Activity a, Info i) {
        new AlertDialog.Builder(a)
                .setTitle(Tr.t("New version: ") + i.name)
                .setMessage(i.notes.isEmpty() ? Tr.t("A new Armusic version is ready. Your library and settings stay.") : i.notes)
                .setPositiveButton(Tr.t("Download & install"), (d, w) -> install(a, i))
                .setNegativeButton(Tr.t("Later"), null)
                .show();
    }

    private static void install(Activity a, Info i) {
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(a)
                    .setMessage(Tr.t("Allow Armusic to install updates, then try again."))
                    .setPositiveButton(Tr.t("Open settings"), (d, w) -> {
                        try { a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName()))); }
                        catch (Exception e) { a.startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS)); }
                    })
                    .setNegativeButton(Tr.t("Cancel"), null).show();
            return;
        }
        toast(a, "Downloading update…");
        Context app = a.getApplicationContext();
        AppExecutors.bg().execute(() -> {
            PackageInstaller.Session s = null;
            try {
                PackageInstaller pi = app.getPackageManager().getPackageInstaller();
                PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                sp.setAppPackageName(app.getPackageName());
                int id = pi.createSession(sp);
                s = pi.openSession(id);
                HttpURLConnection c = (HttpURLConnection) new URL(i.apk).openConnection();
                c.setConnectTimeout(15000); c.setReadTimeout(30000); c.setInstanceFollowRedirects(true);
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                try {
                    if (c.getResponseCode() / 100 != 2) throw new IllegalStateException("HTTP " + c.getResponseCode());
                    long len = c.getContentLengthLong();
                    try (InputStream in = c.getInputStream(); OutputStream out = s.openWrite("armusic.apk", 0, len > 0 ? len : -1)) {
                        byte[] buf = new byte[65536]; int n;
                        while ((n = in.read(buf)) > 0) { out.write(buf, 0, n); md.update(buf, 0, n); }
                        s.fsync(out);
                    }
                } finally { c.disconnect(); }
                StringBuilder hex = new StringBuilder();
                for (byte b : md.digest()) hex.append(String.format("%02x", b));
                if (!i.sha256.isEmpty() && !hex.toString().equals(i.sha256)) throw new IllegalStateException(Tr.t("damaged download (SHA-256 mismatch)"));
                int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                PendingIntent pend = PendingIntent.getBroadcast(app, 7341, new Intent(app, Result.class), flags);
                s.commit(pend.getIntentSender());
                s.close(); s = null;
            } catch (Exception e) {
                if (s != null) try { s.abandon(); } catch (Exception ignored) {}
                a.runOnUiThread(() -> toast(a, "Update failed: " + e.getMessage()));
            }
        });
    }

    /** Receives the installer's status; asks the user to confirm when Android needs it. */
    public static final class Result extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent in) {
            int st = in.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirm = in.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm != null) { confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); c.startActivity(confirm); }
            } else if (st != PackageInstaller.STATUS_SUCCESS) {
                String m = in.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                Toast.makeText(c, "Armusic update failed" + (m != null ? ": " + m : ""), Toast.LENGTH_LONG).show();
            }
        }
    }
}
