package com.ezaza.sunedit;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Private on-phone library. Files are copies and are never uploaded by this feature. */
public class Library {
    public static class Entry {
        public String id = "";
        public String name = "";
        public String family = "";
        public String type = "other";
        public long time = 0;
    }

    static File dir(Context c) {
        File d = new File(c.getFilesDir(), "library");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    static File index(Context c) { return new File(dir(c), "index.json"); }
    static File blob(Context c, Entry e) { return new File(dir(c), e.id + ".bin"); }

    public static List<Entry> list(Context c) {
        List<Entry> out = new ArrayList<>();
        try {
            File f = index(c);
            if (!f.exists()) return out;
            byte[] b = readFile(f);
            JSONArray a = new JSONArray(new String(b, "UTF-8"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Entry e = new Entry();
                e.id = o.optString("id");
                e.name = o.optString("name");
                e.family = o.optString("family");
                e.type = o.optString("type", "other");
                e.time = o.optLong("time");
                if (!e.id.isEmpty() && blob(c, e).exists()) out.add(e);
            }
        } catch (Exception ignored) { }
        Collections.sort(out, new Comparator<Entry>() {
            @Override public int compare(Entry a, Entry b) { return Long.compare(b.time, a.time); }
        });
        return out;
    }

    public static Entry save(Context c, String name, byte[] data) throws Exception {
        Entry e = new Entry();
        e.id = UUID.randomUUID().toString().replace("-", "");
        e.name = cleanName(name);
        e.type = typeOf(data);
        e.family = familyOf(c, data, e.type);
        e.time = System.currentTimeMillis();
        FileOutputStream out = new FileOutputStream(blob(c, e));
        out.write(data);
        out.close();
        List<Entry> all = list(c);
        all.add(0, e);
        writeIndex(c, all);
        return e;
    }

    public static byte[] read(Context c, Entry e) throws Exception { return readFile(blob(c, e)); }

    public static void rename(Context c, Entry entry, String name) throws Exception {
        List<Entry> all = list(c);
        for (Entry e : all) if (e.id.equals(entry.id)) e.name = cleanName(name);
        writeIndex(c, all);
    }

    public static void delete(Context c, Entry entry) throws Exception {
        List<Entry> all = list(c);
        List<Entry> keep = new ArrayList<>();
        for (Entry e : all) if (!e.id.equals(entry.id)) keep.add(e);
        blob(c, entry).delete();
        writeIndex(c, keep);
    }

    public static String date(Entry e) {
        return new SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US).format(new Date(e.time));
    }

    public static String extension(Entry e) {
        if ("twin".equals(e.type)) return ".db";
        if ("gx".equals(e.type)) return ".sdx";
        if ("chmax".equals(e.type)) return ".chl";
        if ("lgtv".equals(e.type)) return ".TLL";
        if ("samsungtv".equals(e.type)) return ".zip";
        return ".bin";
    }

    static String cleanName(String name) {
        String n = name == null ? "" : name.replace('\n', ' ').replace('\r', ' ').trim();
        if (n.isEmpty()) n = "ملف قنوات";
        return n.length() > 60 ? n.substring(0, 60) : n;
    }

    static String typeOf(byte[] d) {
        if (Detect.prefix(d, "db15")) return "sunplus";
        if (Tll.looksLike(d)) return "lgtv";
        if (SamsungZip.looksLike(d)) return "samsungtv";
        if (Detect.prefix(d, "SQLite format 3\0")) return "twin";
        if (Detect.prefix(d, "CDX\0")) return "gx";
        if (Chmax.looksLike(d)) return "chmax";
        return "other";
    }

    static String familyOf(Context c, byte[] data, String type) {
        if ("sunplus".equals(type)) {
            Family.Info info = Family.find(c.getAssets(), data);
            if (info != null && !info.family.isEmpty()) return info.family;
            if (info != null && !info.source.isEmpty()) return info.source;
            return "صن بلص db15";
        }
        if ("twin".equals(type)) return "توين";
        if ("lgtv".equals(type)) return "LG";
        if ("samsungtv".equals(type)) return "Samsung";
        if ("gx".equals(type)) return "GX";
        if ("chmax".equals(type)) return "CHMax";
        return "غير معروفة";
    }

    static byte[] readFile(File f) throws Exception {
        FileInputStream in = new FileInputStream(f);
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return out.toByteArray();
    }

    static void writeIndex(Context c, List<Entry> all) throws Exception {
        JSONArray a = new JSONArray();
        for (Entry e : all) {
            JSONObject o = new JSONObject();
            o.put("id", e.id);
            o.put("name", e.name);
            o.put("family", e.family);
            o.put("type", e.type);
            o.put("time", e.time);
            a.put(o);
        }
        FileOutputStream out = new FileOutputStream(index(c));
        out.write(a.toString().getBytes("UTF-8"));
        out.close();
    }
}
