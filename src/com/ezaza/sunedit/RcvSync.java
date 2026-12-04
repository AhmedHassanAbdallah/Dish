package com.ezaza.sunedit;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.util.*;

/** Keeps the device in step with the receiver-files repo: new files, replaced files, removed files. Index only; files download on demand. */
public class RcvSync {
    static final String URL = "https://raw.githubusercontent.com/AhmedHassanAbdallah/receiver-channel-files/main/receivers.json";

    public static class Diff {
        public boolean ok, seeded;
        public int newFiles, newReceivers, removed;
        public Set<String> newIds = new HashSet<>();
        public Set<String> current = new HashSet<>();
        public String sig = "";
    }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("rcv", Context.MODE_PRIVATE); }

    /** Fetch the index (and cache it). Null when offline. */
    public static JSONObject fetch(Context c) {
        try {
            byte[] b = FileUpdate.fetch(URL, 8 * 1024 * 1024);
            JSONObject o = new JSONObject(new String(b, "UTF-8"));
            try (java.io.FileOutputStream fo = new java.io.FileOutputStream(new File(c.getFilesDir(), "rcv-index.json"))) { fo.write(b); }
            return o;
        } catch (Exception e) { return null; }
    }

    static Set<String> uploaded(JSONObject idx) {
        Set<String> s = new HashSet<>();
        Iterator<String> it = idx.keys();
        while (it.hasNext()) {
            String rid = it.next();
            JSONObject r = idx.optJSONObject(rid);
            JSONArray fs = r == null ? null : r.optJSONArray("files");
            for (int i = 0; fs != null && i < fs.length(); i++) {
                JSONObject f = fs.optJSONObject(i);
                if (f != null && f.optBoolean("uploaded")) s.add(rid + ":" + f.optString("id") + ":" + f.optString("sha"));
            }
        }
        return s;
    }

    /** Compare with what this device last saw. Changes nothing. */
    public static Diff diff(Context c, JSONObject idx) {
        Diff d = new Diff();
        d.ok = true;
        d.current = uploaded(idx);
        SharedPreferences p = prefs(c);
        d.seeded = p.getBoolean("seeded", false);
        if (!d.seeded) return d;
        Set<String> seen = p.getStringSet("seen", new HashSet<String>());
        Set<String> seenRids = new HashSet<>();
        for (String s : seen) seenRids.add(s.split(":")[0]);
        Set<String> newRids = new HashSet<>();
        for (String s : d.current) if (!seen.contains(s)) { d.newIds.add(s); if (!seenRids.contains(s.split(":")[0])) newRids.add(s.split(":")[0]); }
        for (String s : seen) if (!d.current.contains(s)) d.removed++;
        d.newFiles = d.newIds.size();
        d.newReceivers = newRids.size();
        List<String> l = new ArrayList<>(d.newIds); Collections.sort(l);
        d.sig = l.size() + ":" + (l.isEmpty() ? "" : l.get(0) + l.get(l.size() - 1));
        return d;
    }

    /** Apply: delete local copies of files that left the repo, remember what is current, mark the new ones. */
    public static void commit(Context c, Diff d) {
        SharedPreferences p = prefs(c);
        Set<String> seen = p.getStringSet("seen", new HashSet<String>());
        Set<String> goneIds = new HashSet<>();
        for (String s : seen) if (!d.current.contains(s)) { String[] a = s.split(":"); goneIds.add(a[0] + "_" + a[1]); }
        File dir = new File(c.getFilesDir(), "channel-files");
        File[] fl = dir.listFiles();
        if (fl != null) for (File f : fl) {
            String n = f.getName();
            for (String g : goneIds) {
                String[] a = g.split("_");
                if (n.startsWith("rcv" + a[0] + "_") && n.endsWith("_" + a[1] + ".bin")) { f.delete(); break; }
            }
        }
        Set<String> newMark = new HashSet<>();
        for (String s : d.newIds) { String[] a = s.split(":"); newMark.add(a[1]); }
        p.edit().putStringSet("seen", new HashSet<>(d.current)).putStringSet("new", newMark).putBoolean("seeded", true).apply();
    }

    public static boolean isNew(Context c, String fileId) { return prefs(c).getStringSet("new", new HashSet<String>()).contains(fileId); }

    public static String summary(Diff d) {
        if (d == null || !d.ok) return "";
        StringBuilder sb = new StringBuilder();
        if (d.newFiles > 0) sb.append("ملفات ريسيفرات جديدة: ").append(d.newFiles);
        if (d.newReceivers > 0) sb.append(sb.length() > 0 ? "\n" : "").append("ريسيفرات جديدة: ").append(d.newReceivers);
        if (d.removed > 0) sb.append(sb.length() > 0 ? "\n" : "").append("ملفات اتشالت أو اتبدلت: ").append(d.removed);
        return sb.toString();
    }
}
