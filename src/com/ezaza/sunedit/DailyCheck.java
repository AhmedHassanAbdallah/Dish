package com.ezaza.sunedit;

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
import android.graphics.drawable.Icon;
import android.os.Build;

/** Once-a-day light check (system job, no running service). Notifies only when the repo has something new. */
public class DailyCheck extends JobService {
    static final int JOB_ID = 7001;

    static void schedule(Context c) {
        try {
            JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js == null || js.getPendingJob(JOB_ID) != null) return;
            JobInfo.Builder b = new JobInfo.Builder(JOB_ID, new ComponentName(c, DailyCheck.class))
                .setPeriodic(24L * 60 * 60 * 1000)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setRequiresBatteryNotLow(true);
            js.schedule(b.build());
        } catch (Exception ignored) { }
    }

    @Override
    public boolean onStartJob(final JobParameters params) {
        new Thread(() -> {
            try {
                org.json.JSONObject idx = RcvSync.fetch(this);
                if (idx != null) {
                    RcvSync.Diff d = RcvSync.diff(this, idx);
                    if (!d.seeded) RcvSync.commit(this, d);
                    else if (d.newFiles > 0 && !d.sig.equals(RcvSync.prefs(this).getString("notified", ""))) {
                        notifyNew(d);
                        RcvSync.prefs(this).edit().putString("notified", d.sig).apply();
                    }
                }
            } catch (Exception ignored) { }
            jobFinished(params, false);
        }, "daily-check").start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) { return false; }

    /** One notification per new APK version listed in the manifest; tapping it opens the update sheet. */
    static void notifyAppUpdateIfNewer(Context c, org.json.JSONObject manifest) {
        if (manifest == null) return;
        try {
            int nv = manifest.optInt("apk_version", 0);
            int cur = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionCode;
            if (nv <= cur) return;
            android.content.SharedPreferences p = RcvSync.prefs(c);
            if (p.getInt("apk_notified", 0) >= nv) return;
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            Notification.Builder nb;
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(new NotificationChannel("app_update", "تحديث البرنامج", NotificationManager.IMPORTANCE_DEFAULT));
                nb = new Notification.Builder(c, "app_update");
            } else nb = new Notification.Builder(c);
            Intent i = new Intent(c, MainActivity.class).putExtra("show_update", true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent pi = PendingIntent.getActivity(c, 1, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            nb.setSmallIcon(Icon.createWithResource(c, c.getApplicationInfo().icon))
              .setContentTitle(MainActivity.NOTIFY_TITLE_TPL.replace("{version}", String.valueOf(nv)))
              .setContentText("تحديث جديد متاح — اضغط للتحديث")
              .setContentIntent(pi).setAutoCancel(true);
            nm.notify(7003, nb.build());
            p.edit().putInt("apk_notified", nv).apply();
        } catch (Exception ignored) { }
    }

    void notifyNew(RcvSync.Diff d) {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        Notification.Builder nb;
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel("updates", "تحديثات الملفات", NotificationManager.IMPORTANCE_DEFAULT));
            nb = new Notification.Builder(this, "updates");
        } else nb = new Notification.Builder(this);
        Intent i = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        nb.setSmallIcon(Icon.createWithResource(this, getApplicationInfo().icon))
          .setContentTitle("فيه ملفات قنوات جديدة")
          .setContentText("افتح البرنامج واضغط تحديث ملفات القنوات")
          .setContentIntent(pi).setAutoCancel(true);
        try { nm.notify(7002, nb.build()); } catch (Exception ignored) { }
    }
}
