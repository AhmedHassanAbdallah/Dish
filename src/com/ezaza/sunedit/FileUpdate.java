package com.ezaza.sunedit;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Channel-file updates from the app's GitHub repo. A manifest.json in the
 * channel-files folder lists every bundled file with its SHA-256; pressing
 * "تحديث ملفات القنوات" downloads only the files whose hash changed into
 * filesDir/channel-files/ and the app prefers those copies over the bundled
 * assets. Hashes are verified after download, so a bad or truncated file is
 * never used.
 */
public class FileUpdate {
    static final String BASE = "https://raw.githubusercontent.com/AhmedHassanAbdallah/Dish/main/channel-files/";
    static final String MANIFEST = BASE + "manifest.json";

    public static class Result {
        public boolean ok;
        public boolean offline;
        public boolean noManifest;
        public List<String> updated = new ArrayList<>();
        public String error = "";
    }

    static File dir(Context c) {
        File d = new File(c.getFilesDir(), "channel-files");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /** Updated copy of a bundled file, when one was downloaded before. */
    public static File override(Context c, String asset) {
        File f = new File(dir(c), asset.replace('/', '_'));
        return f.exists() && f.length() > 0 ? f : null;
    }

    /** Stream for a bundled file, preferring a downloaded update. Caller closes. */
    public static InputStream open(Context c, String asset) throws Exception {
        File o = override(c, asset);
        if (o != null) return new FileInputStream(o);
        return c.getAssets().open(asset);
    }

    /** The GitHub manifest, or null on any error/offline (caller stays silent and lets the user in). A successful fetch is cached on disk for the pickers' "new" badges. */
    public static JSONObject fetchManifest(Context c) {
        try {
            byte[] manifestBytes = fetch(MANIFEST, 200 * 1024);
            JSONObject manifest = new JSONObject(new String(manifestBytes, "UTF-8"));
            try (FileOutputStream out = new FileOutputStream(new File(dir(c), "manifest-cache.json"))) { out.write(manifestBytes); } catch (Exception ignored) {}
            return manifest;
        } catch (Exception e) {
            return null;
        }
    }

    /** Last manifest fetched online, or null if never fetched. */
    public static JSONObject cachedManifest(Context c) {
        try {
            File f = new File(dir(c), "manifest-cache.json");
            if (!f.exists()) return null;
            return new JSONObject(new String(read(f), "UTF-8"));
        } catch (Exception e) {
            return null;
        }
    }

    /** Files in the manifest newer than the local copies. Empty list = everything current. */
    public static List<JSONObject> outdated(Context c, JSONObject manifest) {
        try {
            JSONArray files = manifest.getJSONArray("files");
            List<JSONObject> stale = new ArrayList<>();
            for (int i = 0; i < files.length(); i++) {
                JSONObject f = files.getJSONObject(i);
                String asset = f.getString("asset");
                if (!asset.startsWith("starters/") && !asset.startsWith("smarttv/")) continue;
                String want = f.optString("sha256");
                if (want.isEmpty()) continue;
                String have;
                File o = override(c, asset);
                if (o != null) have = sha256(read(o));
                else {
                    try (InputStream in = c.getAssets().open(asset)) { have = sha256(read(in)); }
                    catch (Exception e) { have = ""; }
                }
                if (!want.equalsIgnoreCase(have)) stale.add(f);
            }
            return stale;
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    public static Result check(Context c) {
        Result r = new Result();
        try {
            byte[] manifestBytes;
            try {
                manifestBytes = fetch(MANIFEST, 200 * 1024);
            } catch (java.io.FileNotFoundException nf) {
                r.ok = true; r.noManifest = true;
                return r;
            }
            JSONObject manifest = new JSONObject(new String(manifestBytes, "UTF-8"));
            String base = manifest.optString("base", BASE);
            if (!base.startsWith("https://raw.githubusercontent.com/AhmedHassanAbdallah/")) base = BASE;
            JSONArray files = manifest.getJSONArray("files");
            List<JSONObject> stale = new ArrayList<>();
            for (int i = 0; i < files.length(); i++) {
                JSONObject f = files.getJSONObject(i);
                String asset = f.getString("asset");
                if (!asset.startsWith("starters/") && !asset.startsWith("smarttv/")) continue;
                String want = f.optString("sha256");
                if (want.isEmpty()) continue;
                String have;
                File o = override(c, asset);
                if (o != null) have = sha256(read(o));
                else {
                    try (InputStream in = c.getAssets().open(asset)) { have = sha256(read(in)); }
                    catch (Exception e) { have = ""; }
                }
                if (!want.equalsIgnoreCase(have)) stale.add(f);
            }
            for (JSONObject f : stale) {
                String asset = f.getString("asset");
                byte[] data = fetch(base + asset, 64 * 1024 * 1024);
                if (data.length != f.optLong("size", data.length)) throw new Exception("حجم غير مطابق: " + asset);
                if (!f.getString("sha256").equalsIgnoreCase(sha256(data))) throw new Exception("تحقق فشل: " + asset);
                File tmp = new File(dir(c), asset.replace('/', '_') + ".tmp");
                try (FileOutputStream out = new FileOutputStream(tmp)) { out.write(data); }
                File dest = new File(dir(c), asset.replace('/', '_'));
                if (!tmp.renameTo(dest)) { copy(tmp, dest); tmp.delete(); }
                r.updated.add(f.optString("name", asset) + (f.optString("date").isEmpty() ? "" : " • " + f.optString("date")));
            }
            r.ok = true;
        } catch (java.net.UnknownHostException | java.net.SocketTimeoutException net) {
            r.offline = true;
        } catch (Exception e) {
            r.error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        }
        return r;
    }

    static byte[] fetch(String url, int max) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        con.setConnectTimeout(12000);
        con.setReadTimeout(30000);
        con.setInstanceFollowRedirects(true);
        try {
            int code = con.getResponseCode();
            if (code == 404) throw new java.io.FileNotFoundException(url);
            if (code != 200) throw new Exception("HTTP " + code);
            try (InputStream in = con.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[65536];
                int n, total = 0;
                while ((n = in.read(buf)) != -1) {
                    total += n;
                    if (total > max) throw new Exception("ملف كبير جداً");
                    out.write(buf, 0, n);
                }
                return out.toByteArray();
            }
        } finally { con.disconnect(); }
    }

    static byte[] read(File f) throws Exception {
        try (InputStream in = new FileInputStream(f)) { return read(in); }
    }

    static byte[] read(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
        return out.toByteArray();
    }

    static String sha256(byte[] data) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(data);
        StringBuilder h = new StringBuilder();
        for (byte b : digest) h.append(String.format(Locale.ROOT, "%02x", b & 255));
        return h.toString();
    }

    static void copy(File a, File b) throws Exception {
        try (InputStream in = new FileInputStream(a); FileOutputStream out = new FileOutputStream(b)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
        }
    }
}
