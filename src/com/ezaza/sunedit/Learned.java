package com.ezaza.sunedit;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Arabic names the user typed by hand for Latin channel names. Auto-arabize uses them first,
 * so a correction made once applies to every file after that. Stored on this device only.
 */
public class Learned {
    static final Map<String, String> MAP = new HashMap<>();
    static SharedPreferences prefs;

    public static synchronized void init(Context c) {
        if (prefs != null) return;
        prefs = c.getApplicationContext().getSharedPreferences("learned", 0);
        MAP.clear();
        try {
            JSONObject j = new JSONObject(prefs.getString("map", "{}"));
            for (Iterator<String> it = j.keys(); it.hasNext(); ) {
                String k = it.next();
                MAP.put(k, j.optString(k));
            }
        } catch (Exception ignored) { }
    }

    static String key(String latin) { return Arab.norm(Arab.clean(latin)); }

    public static synchronized void put(Context c, String latin, String arabic) {
        if (prefs == null) init(c);
        String k = key(latin);
        String v = Arab.clean(arabic);
        if (k.isEmpty() || v.isEmpty()) return;
        MAP.put(k, v);
        try {
            JSONObject j = new JSONObject();
            for (Map.Entry<String, String> e : MAP.entrySet()) j.put(e.getKey(), e.getValue());
            prefs.edit().putString("map", j.toString()).apply();
        } catch (Exception ignored) { }
    }

    public static synchronized String get(String latin) {
        if (latin == null) return null;
        return MAP.get(key(latin));
    }

    public static synchronized int count() { return MAP.size(); }
}
