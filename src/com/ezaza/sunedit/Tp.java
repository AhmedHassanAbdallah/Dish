package com.ezaza.sunedit;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.regex.*;

public class Tp {
    public int freq, sr;      // MHz, kS/s
    public boolean h;
    public String sys = "";
    public String names = "";
    public String src = "";   // satellite file

    public String text() { return freq + (h ? " H " : " V ") + sr; }

    public static final String BASE = "https://raw.githubusercontent.com/tvheadend/dtv-scan-tables/tvheadend/dvb-s/";
    public static final String LIST = "https://api.github.com/repos/tvheadend/dtv-scan-tables/contents/dvb-s?per_page=300";

    public static String http(String u) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", "SunplusEditor");
        if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            int n;
            while ((n = in.read(b)) > 0) bo.write(b, 0, n);
            return bo.toString("UTF-8");
        }
    }

    // cached fetch: file cache valid for 'maxAgeMs'
    public static String cached(File dir, String key, String url, long maxAgeMs) throws IOException {
        File f = new File(dir, key.replaceAll("[^A-Za-z0-9._-]", "_"));
        if (f.exists() && System.currentTimeMillis() - f.lastModified() < maxAgeMs) return read(f);
        try {
            String s = http(url);
            try (FileOutputStream o = new FileOutputStream(f)) { o.write(s.getBytes("UTF-8")); }
            return s;
        } catch (IOException e) {
            if (f.exists()) return read(f);
            throw e;
        }
    }

    static String read(File f) throws IOException {
        try (FileInputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            int n;
            while ((n = in.read(b)) > 0) bo.write(b, 0, n);
            return bo.toString("UTF-8");
        }
    }

    public static List<String> listFiles(String json) {
        List<String> r = new ArrayList<>();
        Matcher m = Pattern.compile("\"name\":\\s*\"([^\"]+)\"").matcher(json);
        while (m.find()) r.add(m.group(1));
        return r;
    }

    public static String posString(byte[] sat) {
        int tenths = (int) Db.u32(sat, 24);
        boolean west = (sat[0] & 0x10) != 0;
        return (tenths / 10) + "." + (tenths % 10) + (west ? "W" : "E");
    }

    public static List<String> filesForPos(List<String> all, String pos) {
        List<String> r = new ArrayList<>();
        for (String n : all) if (n.endsWith("-" + pos)) r.add(n);
        return r;
    }

    public static List<String> filesNear(List<String> all, String pos) {
        List<String> r = filesForPos(all, pos);
        if (!r.isEmpty()) return r;
        double want = Double.parseDouble(pos.substring(0, pos.length() - 1));
        char h = pos.charAt(pos.length() - 1);
        for (String n : all) {
            Matcher m = Pattern.compile("-(\\d+\\.\\d)([EW])$").matcher(n);
            if (m.find() && m.group(2).charAt(0) == h && Math.abs(Double.parseDouble(m.group(1)) - want) <= 0.5) r.add(n);
        }
        return r;
    }

    public static String enc(String n) {
        try { return URLEncoder.encode(n, "UTF-8").replace("+", "%20"); } catch (Exception e) { return n; }
    }

    // parse dtv-scan-tables text (new [CHANNEL] format and old "S freq pol sr" lines)
    public static List<Tp> parse(String txt, String src) {
        LinkedHashMap<String, Tp> map = new LinkedHashMap<>();
        String name = "";
        long f = 0, sr = 0;
        String pol = "", sys = "";
        boolean in = false;
        List<String[]> blocks = new ArrayList<>();
        for (String line : txt.split("\\r?\\n")) {
            String t = line.trim();
            if (t.startsWith("#") || t.isEmpty()) continue;
            if (t.startsWith("[")) {
                if (in) add(map, name, f, pol, sr, sys, src);
                in = true; f = 0; sr = 0; pol = ""; sys = "";
                name = t.replaceAll("^\\[|\\]$", "").replaceAll(",\\s*CHANNEL$", "");
            } else if (t.startsWith("FREQUENCY")) f = num(t);
            else if (t.startsWith("SYMBOL_RATE")) sr = num(t);
            else if (t.startsWith("POLARIZATION")) pol = t.substring(t.indexOf('=') + 1).trim();
            else if (t.startsWith("DELIVERY_SYSTEM")) sys = t.substring(t.indexOf('=') + 1).trim();
            else if (t.matches("^S2?\\s+\\d+\\s+[HVLR]\\s+\\d+.*")) {
                String[] p = t.split("\\s+");
                add(map, "", Long.parseLong(p[1]), p[2], Long.parseLong(p[3]), p[0].equals("S2") ? "DVBS2" : "DVBS", src);
            }
        }
        if (in) add(map, name, f, pol, sr, sys, src);
        return new ArrayList<>(map.values());
    }

    static long num(String t) {
        try { return Long.parseLong(t.substring(t.indexOf('=') + 1).trim()); } catch (Exception e) { return 0; }
    }

    static void add(Map<String, Tp> map, String name, long f, String pol, long sr, String sys, String src) {
        if (f <= 0 || sr <= 0) return;
        int mhz = (int) Math.round(f / 1000.0);
        if (mhz < 3000 || mhz > 15000) return;
        boolean h = pol.toUpperCase(Locale.ROOT).startsWith("H") || pol.toUpperCase(Locale.ROOT).startsWith("R");
        String k = mhz + (h ? "H" : "V");
        Tp t = map.get(k);
        if (t == null) {
            t = new Tp();
            t.freq = mhz; t.h = h; t.sr = (int) Math.round(sr / 1000.0); t.sys = sys; t.src = src;
            map.put(k, t);
        }
        if (!name.isEmpty() && t.names.length() < 40 && !t.names.contains(name)) t.names += (t.names.isEmpty() ? "" : "، ") + name;
    }

    // free text: lines like "11727 H 30000", "11727,V,27500", "11727 30000 H"
    public static List<Tp> parseFree(String txt) {
        List<Tp> r = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String line : txt.split("\\r?\\n")) {
            Matcher m = Pattern.compile("(\\d{4,5})\\D+?([HhVv])\\D+?(\\d{3,5})").matcher(line);
            int fr, sr; boolean h;
            if (m.find()) { fr = Integer.parseInt(m.group(1)); h = m.group(2).equalsIgnoreCase("H"); sr = Integer.parseInt(m.group(3)); }
            else {
                Matcher m2 = Pattern.compile("(\\d{4,5})\\D+?(\\d{3,5})\\D+?([HhVv])").matcher(line);
                if (!m2.find()) continue;
                fr = Integer.parseInt(m2.group(1)); sr = Integer.parseInt(m2.group(2)); h = m2.group(3).equalsIgnoreCase("H");
            }
            if (fr > 20000) continue;
            if (!seen.add(fr + "" + h)) continue;
            Tp t = new Tp(); t.freq = fr; t.sr = sr; t.h = h; t.src = "لصق";
            r.add(t);
        }
        return r;
    }

    // ---- compare with db ----
    public static boolean exists(Db db, int satIdx, Tp t) {
        for (byte[] x : db.tps) {
            if (Db.u16(x, 20) != satIdx) continue;
            if (Math.abs(Db.u16(x, 16) - t.freq) <= 2 && (Db.u8(x, 24) == 1) == t.h) return true;
        }
        return false;
    }

    public static void addTo(Db db, int satIdx, Tp t) {
        byte[] tpl = null;
        for (byte[] x : db.tps) if (Db.u16(x, 20) == satIdx) tpl = x;
        byte[] n = new byte[Math.max(36, db.tpSz)];
        if (tpl != null) System.arraycopy(tpl, 0, n, 0, Math.min(tpl.length, n.length));
        else {
            n[27] = 1; n[30] = (byte) 0xff; n[31] = (byte) 0xff;
        }
        Arrays.fill(n, 0, 16, (byte) 0);
        byte[] nm = (t.freq + (t.h ? "H" : "V")).getBytes();
        System.arraycopy(nm, 0, n, 0, Math.min(15, nm.length));
        Db.w16(n, 16, t.freq);
        Db.w16(n, 18, t.sr);
        Db.w16(n, 20, satIdx);
        Db.w16(n, 22, db.tps.size());
        n[24] = (byte) (t.h ? 1 : 0);
        db.tps.add(n);
    }
}
