package com.arman.musicplayer;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.List;

/** Checks followed podcasts a few times a day and posts a notification for new episodes. */
public class PodcastCheckJob extends JobService {
    static final int JOB_ID = 4711;

    static void schedule(Context c) {
        try {
            JobScheduler js = (JobScheduler) c.getSystemService(JOB_SCHEDULER_SERVICE);
            SharedPreferences p = c.getSharedPreferences("ui", MODE_PRIVATE);
            boolean want = p.getBoolean("podNotify", true) && !"[]".equals(p.getString("pods", "[]"));
            if (!want) { js.cancel(JOB_ID); return; }
            if (js.getPendingJob(JOB_ID) != null) return;
            js.schedule(new JobInfo.Builder(JOB_ID, new ComponentName(c, PodcastCheckJob.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(false)
                    .setPeriodic(6 * 60 * 60 * 1000L).build());
        } catch (Throwable ignored) { AppLog.w("PodcastCheckJob/schedule", ignored); }
    }

    @Override public boolean onStartJob(JobParameters params) {
        AppExecutors.io().execute(() -> { check(this); jobFinished(params, false); });
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) { return true; }

    static void check(Context c) {
        SharedPreferences p = c.getSharedPreferences("ui", MODE_PRIVATE);
        try {
            JSONArray pods = new JSONArray(p.getString("pods", "[]"));
            JSONObject last = new JSONObject(p.getString("podLast", "{}"));
            for (int i = 0; i < pods.length(); i++) {
                JSONObject o = pods.getJSONObject(i);
                MainActivity.Ent e = new MainActivity.Ent();
                e.kind = 1; e.src = "Podcast"; e.id = o.optString("feed"); e.name = o.optString("name"); e.art = o.optString("art", null);
                List<PlayerService.Track> eps = MainActivity.podcastEpisodes(e, 1);
                if (eps.isEmpty()) continue;
                String newest = eps.get(0).uri;
                String seen = last.optString(e.id, "");
                last.put(e.id, newest);
                if (!seen.isEmpty() && !seen.equals(newest)) {
                    notify(c, e, eps.get(0), i);
                    if (p.getBoolean("podAutoDl", false)) autoDownload(c, eps.get(0));
                }
            }
            p.edit().putString("podLast", last.toString()).apply();
        } catch (Exception ignored) { AppLog.w("PodcastCheckJob/check", ignored); }
    }

    static void autoDownload(Context c, PlayerService.Track t) {
        try {
            java.io.File f = PlayerService.epFile(t);
            if (f == null || f.exists() || t.downloadUrl == null) return;
            android.app.DownloadManager.Request r = new android.app.DownloadManager.Request(android.net.Uri.parse(t.downloadUrl));
            r.setTitle(t.title);
            r.setDescription("New episode • Armusic");
            r.addRequestHeader("User-Agent", "Armusic/3.7 (Android)");
            r.setAllowedNetworkTypes(android.app.DownloadManager.Request.NETWORK_WIFI);
            r.setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            r.setDestinationInExternalPublicDir(android.os.Environment.DIRECTORY_PODCASTS, PlayerService.epRel(t));
            ((android.app.DownloadManager) c.getSystemService(DOWNLOAD_SERVICE)).enqueue(r);
        } catch (Throwable ignored) { AppLog.w("PodcastCheckJob/autoDownload", ignored); }
    }

    static void notify(Context c, MainActivity.Ent e, PlayerService.Track t, int n) {
        try {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            if (Build.VERSION.SDK_INT >= 26)
                nm.createNotificationChannel(new NotificationChannel("episodes", "New podcast episodes", NotificationManager.IMPORTANCE_DEFAULT));
            Intent open = new Intent(c, MainActivity.class).putExtra("shortcut", "podcasts").setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent pi = PendingIntent.getActivity(c, 200 + n, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, "episodes") : new Notification.Builder(c);
            b.setSmallIcon(R.drawable.ic_note).setContentTitle("New episode: " + e.name).setContentText(t.title)
                    .setContentIntent(pi).setAutoCancel(true);
            nm.notify(300 + n, b.build());
        } catch (Throwable ignored) { AppLog.w("PodcastCheckJob/notify", ignored); }
    }
}
