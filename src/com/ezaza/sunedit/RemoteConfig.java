package com.ezaza.sunedit;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Server-side texts and switches (channel-files/config.json on GitHub), so wording and home layout
 * change without a new APK. Order of trust: last good download (cached on disk), then the copy bundled
 * in the APK assets, then the built-in defaults each caller passes. Every getter is type-checked and a
 * wrong type or a missing key returns the caller's fallback, so a bad config can never break a screen.
 */
public class RemoteConfig {
    static final String URL = FileUpdate.BASE + "config.json";
    static final int MAX = 512 * 1024;
    static volatile JSONObject cfg;
    static volatile boolean refreshing;

    static File cacheFile(Context c) { return new File(FileUpdate.dir(c), "config-cache.json"); }

    /** Synchronous load of the cached/bundled copy, then a quiet background refresh. */
    public static void load(final Context ctx) {
        final Context c = ctx.getApplicationContext();
        if (cfg == null) {
            JSONObject j = null;
            try {
                File f = cacheFile(c);
                if (f.exists()) j = new JSONObject(new String(FileUpdate.read(f), "UTF-8"));
            } catch (Exception ignored) { }
            if (j == null) {
                try (InputStream in = c.getAssets().open("config.json")) {
                    j = new JSONObject(new String(FileUpdate.read(in), "UTF-8"));
                } catch (Exception ignored) { }
            }
            if (j != null) set(j);
        }
        if (refreshing) return;
        refreshing = true;
        Thread t = new Thread(() -> {
            try { fresh(c); } finally { refreshing = false; }
        }, "config-refresh");
        t.setDaemon(true);
        t.start();
    }

    /** Download the config now. Returns the new copy, or the current one when offline. */
    public static JSONObject fresh(Context c) {
        try {
            byte[] b = FileUpdate.fetch(URL, MAX);
            JSONObject j = new JSONObject(new String(b, "UTF-8"));
            try (FileOutputStream out = new FileOutputStream(cacheFile(c))) { out.write(b); } catch (Exception ignored) { }
            set(j);
        } catch (Throwable ignored) { }
        return cfg;
    }

    static void set(JSONObject j) {
        cfg = j;
        try { MainActivity.applyRemote(j); } catch (Throwable ignored) { }
    }

    public static JSONObject raw() { return cfg; }

    public static String version() {
        JSONObject j = cfg;
        return j == null ? "" : j.optString("version", "");
    }

    /** Value at a dotted path ("home.texts.header.title"), or null. */
    public static Object at(String path) {
        Object cur = cfg;
        if (cur == null || path == null) return null;
        for (String k : path.split("\\.")) {
            if (!(cur instanceof JSONObject)) return null;
            JSONObject o = (JSONObject) cur;
            if (!o.has(k) || o.isNull(k)) return null;
            cur = o.opt(k);
        }
        return cur;
    }

    public static String s(String path, String fb) {
        Object o = at(path);
        if (o instanceof String) return (String) o;
        if (o instanceof Number || o instanceof Boolean) return String.valueOf(o);
        return fb;
    }

    public static boolean b(String path, boolean fb) {
        Object o = at(path);
        if (o instanceof Boolean) return (Boolean) o;
        if (o instanceof String) {
            String v = ((String) o).trim();
            if ("true".equalsIgnoreCase(v)) return true;
            if ("false".equalsIgnoreCase(v)) return false;
        }
        return fb;
    }

    public static int i(String path, int fb) {
        Object o = at(path);
        if (o instanceof Number) return ((Number) o).intValue();
        if (o instanceof String) try { return Integer.parseInt(((String) o).trim()); } catch (Exception ignored) { }
        return fb;
    }

    /** String array at path; anything else (or an empty array) keeps the fallback. */
    public static String[] arr(String path, String[] fb) {
        Object o = at(path);
        if (!(o instanceof JSONArray)) return fb;
        JSONArray a = (JSONArray) o;
        List<String> out = new ArrayList<>();
        for (int k = 0; k < a.length(); k++) {
            Object v = a.opt(k);
            if (v instanceof String && !((String) v).trim().isEmpty()) out.add((String) v);
        }
        if (out.isEmpty() && !path.endsWith(".hidden")) return fb;
        return out.toArray(new String[0]);
    }

    /** Text with {version} filled in. */
    public static String title(String path, String fb, int version) {
        return s(path, fb).replace("{version}", String.valueOf(version));
    }
}
