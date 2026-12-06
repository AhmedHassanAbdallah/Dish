package com.ezaza.sunedit;

import android.content.Context;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;

/**
 * Ready channel files added on the server (channel-files/starters.json) without a new APK.
 * The list is cached on disk; each file is downloaded once on first use and kept.
 */
public class Starters {
    static final String URL = FileUpdate.BASE + "starters.json";
    static volatile JSONArray list = new JSONArray();
    static volatile boolean loaded, refreshing;
    /** Why the last download failed (Arabic, shown to the user), or empty. */
    public static volatile String lastError = "";

    static File cacheFile(Context c) { return new File(FileUpdate.dir(c), "starters-cache.json"); }

    static File dlDir(Context c) {
        File d = new File(c.getFilesDir(), "starters-dl");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static void load(Context ctx) {
        final Context c = ctx.getApplicationContext();
        if (!loaded) {
            loaded = true;
            try {
                File f = cacheFile(c);
                if (f.exists()) list = new JSONArray(new String(FileUpdate.read(f), "UTF-8"));
            } catch (Exception ignored) { }
        }
        if (refreshing) return;
        refreshing = true;
        Thread t = new Thread(() -> {
            try { refreshNow(c); } finally { refreshing = false; }
        }, "starters-refresh");
        t.setDaemon(true);
        t.start();
    }

    /** Fetch the server list now (call off the UI thread). */
    public static boolean refreshNow(Context c) {
        try {
            byte[] b = FileUpdate.fetch(URL, 512 * 1024);
            JSONArray a = new JSONArray(new String(b, "UTF-8"));
            try (FileOutputStream out = new FileOutputStream(cacheFile(c))) { out.write(b); } catch (Exception ignored) { }
            list = a;
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    public static JSONArray entries() { return list == null ? new JSONArray() : list; }

    static boolean trusted(String url) {
        return url.startsWith("https://raw.githubusercontent.com/AhmedHassanAbdallah/")
                || url.startsWith("https://github.com/AhmedHassanAbdallah/");
    }

    static String fileName(JSONObject e) {
        String f = e.optString("file", "");
        if (f.isEmpty()) {
            String u = e.optString("url", "");
            f = u.substring(u.lastIndexOf('/') + 1);
        }
        f = f.replaceAll("[^A-Za-z0-9._-]", "_");
        return f.isEmpty() ? "starter.bin" : f;
    }

    /** File bytes: local copy when present, else one download (verified when the entry has sha256). Null on failure. */
    public static byte[] bytes(final Context c, final JSONObject e) {
        if (e == null) return null;
        final File f = new File(dlDir(c), fileName(e));
        try {
            if (f.exists() && f.length() > 0) {
                byte[] d = FileUpdate.read(f);
                String want = e.optString("sha256", "");
                if (want.isEmpty() || want.equalsIgnoreCase(FileUpdate.sha256(d))) return d;
            }
        } catch (Exception ignored) { }
        final byte[][] out = new byte[1][];
        lastError = "";
        Runnable job = () -> {
            try {
                String url = e.optString("url", "");
                if (!trusted(url)) { lastError = "رابط غير موثوق"; return; }
                byte[] d = FileUpdate.fetch(url, 64 * 1024 * 1024);
                String want = e.optString("sha256", "");
                if (!want.isEmpty() && !want.equalsIgnoreCase(FileUpdate.sha256(d))) { lastError = "الملف اتنزل ناقص أو متغيّر"; return; }
                File tmp = new File(f.getPath() + ".tmp");
                try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(d); }
                if (!tmp.renameTo(f)) { FileUpdate.copy(tmp, f); tmp.delete(); }
                out[0] = d;
            } catch (java.net.UnknownHostException | java.net.SocketTimeoutException net) {
                lastError = "مفيش اتصال بالإنترنت";
            } catch (java.io.FileNotFoundException nf) {
                lastError = "الملف مش موجود على السيرفر";
            } catch (Throwable t) {
                lastError = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            // Network is not allowed on the UI thread: run it on a helper thread and wait (files are small).
            Thread t = new Thread(job, "starter-dl");
            t.start();
            try { t.join(60000); } catch (InterruptedException ignored) { }
        } else job.run();
        if (out[0] == null && lastError.isEmpty()) lastError = "انتهى وقت التنزيل";
        return out[0];
    }
}
