package com.ezaza.sunedit;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import org.json.JSONObject;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

/**
 * Customer profile (name + phone) and the optional one-time device registration.
 * Registration only happens when manifest.json carries a "register_url"; without one nothing
 * leaves the phone and the profile dialog is not shown. Usage counters (bump) stay on the device.
 */
public class Proxy {
    static SharedPreferences p(Context c) { return c.getApplicationContext().getSharedPreferences("profile", 0); }

    static String registerUrl(Context c) {
        JSONObject m = FileUpdate.cachedManifest(c);
        String u = m == null ? "" : m.optString("register_url", "").trim();
        return u.startsWith("https://") ? u : "";
    }

    /** True when the profile is filled in, or when there is nowhere to register it. */
    public static boolean hasProfile(Context c) {
        if (registerUrl(c).isEmpty()) return true;
        return !p(c).getString("name", "").isEmpty() && !p(c).getString("phone", "").isEmpty();
    }

    public static void saveProfile(Context c, String name, String phone) {
        p(c).edit().putString("name", name).putString("phone", phone).apply();
    }

    public static String phone(Context c) { return p(c).getString("phone", ""); }

    /**
     * Register this device once. Returns "ok", "exists", "already" (done before, or no server
     * configured), "offline" or "http NNN".
     */
    public static String registerOnce(Context c, JSONObject manifest) {
        if (p(c).getBoolean("registered", false)) return "already";
        String url = manifest == null ? "" : manifest.optString("register_url", "").trim();
        if (!url.startsWith("https://")) return "already";
        HttpURLConnection con = null;
        try {
            JSONObject body = new JSONObject();
            body.put("device", License.deviceB32(c));
            body.put("name", p(c).getString("name", ""));
            body.put("phone", p(c).getString("phone", ""));
            body.put("model", Build.MANUFACTURER + " " + Build.MODEL);
            body.put("sdk", Build.VERSION.SDK_INT);
            body.put("country", Locale.getDefault().getCountry());
            try { body.put("version", c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionCode); } catch (Exception ignored) { }
            byte[] data = body.toString().getBytes("UTF-8");
            con = (HttpURLConnection) new URL(url).openConnection();
            con.setConnectTimeout(12000);
            con.setReadTimeout(20000);
            con.setDoOutput(true);
            con.setRequestMethod("POST");
            con.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            try (OutputStream o = con.getOutputStream()) { o.write(data); }
            int code = con.getResponseCode();
            if (code == 200 || code == 201) {
                String r = new String(FileUpdate.read(con.getInputStream()), "UTF-8");
                p(c).edit().putBoolean("registered", true).apply();
                return r.contains("exists") ? "exists" : "ok";
            }
            if (code == 409) { p(c).edit().putBoolean("registered", true).apply(); return "exists"; }
            return "http " + code;
        } catch (java.net.UnknownHostException | java.net.SocketTimeoutException e) {
            return "offline";
        } catch (Exception e) {
            return e.getClass().getSimpleName();
        } finally {
            if (con != null) con.disconnect();
        }
    }

    /** Local usage counter (e.g. "open.sunplus"); never sent anywhere. */
    public static void bump(Context c, String key) {
        try {
            SharedPreferences s = c.getApplicationContext().getSharedPreferences("stats", 0);
            s.edit().putInt(key, s.getInt(key, 0) + 1).apply();
        } catch (Exception ignored) { }
    }
}
