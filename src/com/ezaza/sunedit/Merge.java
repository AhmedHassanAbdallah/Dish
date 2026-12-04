package com.ezaza.sunedit;

import java.util.*;

/**
 * Merge several channel files of ONE format into one file of the same format, without duplicates.
 * Formats: 0 Sunplus db15 (.bin), 1 CHMax (.chl), 2 HiSilicon channel_list (.xml).
 * Every file goes through the universal model (Uni): satellites are matched by orbital position and band,
 * channels by satellite + frequency + polarisation + service id (or by name when the file has no SID).
 * The first file keeps its order; later files add only what is new, appended at the end.
 */
public class Merge {

    public static class FileRes {
        public String name;
        public int read, added;
        public String error;
    }

    public static class Res {
        public byte[] out;
        public String ext = "bin";
        public int kept, dup, tv, radio, sats;
        public final List<FileRes> files = new ArrayList<>();
        public final List<String> notes = new ArrayList<>();
    }

    static Uni read(int fmt, byte[] raw) throws Exception {
        if (raw == null || raw.length == 0) throw new Exception("ملف فاضي أو تعذّر قراءته");
        if (fmt == 1) {
            if (!Chmax.looksLike(raw)) throw new Exception("مش ملف CHMax");
            return Uni.fromChmax(Chmax.parse(raw));
        }
        if (fmt == 2) {
            if (!HisXml.looksLike(raw)) throw new Exception("مش ملف HiSilicon xml");
            Uni u = HisXml.parse(raw);
            if (u == null) throw new Exception("تعذّر قراءة ملف xml");
            return u;
        }
        if (FlashDump.looks(raw) && !(raw.length >= 4 && raw[0] == 'd' && raw[1] == 'b')) return Uni.fromSunplus(FlashDump.read(raw));
        return Uni.fromSunplus(Db.parse(raw));
    }

    static String satKey(Uni.Sat s) { return s.angle10 + "/" + (s.lnb == 5150 ? "C" : "KU"); }

    static String chKey(Uni u, Uni.Ch x, String satKey) {
        String base = (x.radio ? "R" : "T") + "|" + satKey;
        if (x.sid > 0 && x.freq > 0) return base + "|" + x.freq + "|" + (x.pol == null ? "H" : x.pol.substring(0, 1)) + "|" + x.sid;
        return base + "|n|" + Arab.norm(Arab.clean(x.name)) + "|" + x.freq;
    }

    public static Res run(int fmt, List<String> names, List<byte[]> blobs) {
        Res r = new Res();
        r.ext = fmt == 1 ? "chl" : fmt == 2 ? "xml" : "bin";
        Uni out = new Uni();
        Map<String, Integer> satIdx = new HashMap<>();
        Set<String> seen = new HashSet<>();
        for (int f = 0; f < blobs.size(); f++) {
            FileRes fr = new FileRes();
            fr.name = f < names.size() ? names.get(f) : ("ملف " + (f + 1));
            r.files.add(fr);
            Uni u;
            try { u = read(fmt, blobs.get(f)); }
            catch (Throwable e) { fr.error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(); continue; }
            for (String n : u.notes) if (!r.notes.contains(n)) r.notes.add(n);
            int[] map = new int[u.sats.size()];
            String[] keys = new String[u.sats.size()];
            for (int s = 0; s < u.sats.size(); s++) {
                Uni.Sat sat = u.sats.get(s);
                String k = satKey(sat);
                keys[s] = k;
                Integer have = satIdx.get(k);
                if (have == null) {
                    Uni.Sat ns = new Uni.Sat();
                    ns.name = sat.name; ns.angle10 = sat.angle10; ns.lnb = sat.lnb; ns.angelTag = sat.angelTag;
                    out.sats.add(ns);
                    have = out.sats.size() - 1;
                    satIdx.put(k, have);
                }
                map[s] = have;
            }
            for (Uni.Ch x : u.chs) {
                fr.read++;
                String sk = x.sat >= 0 && x.sat < keys.length ? keys[x.sat] : "?";
                String key = chKey(u, x, sk);
                if (!seen.add(key)) { r.dup++; continue; }
                x.sat = x.sat >= 0 && x.sat < map.length ? map[x.sat] : -1;
                out.chs.add(x);
                fr.added++;
            }
        }
        // Keep TV before radio with each file's order inside, as every writer expects.
        List<Uni.Ch> tv = new ArrayList<>(), rad = new ArrayList<>();
        for (Uni.Ch x : out.chs) (x.radio ? rad : tv).add(x);
        out.chs.clear();
        out.chs.addAll(tv);
        out.chs.addAll(rad);
        r.tv = tv.size();
        r.radio = rad.size();
        r.kept = out.chs.size();
        r.sats = out.sats.size();
        if (r.kept == 0) return r;
        try {
            if (fmt == 1) r.out = out.toChmax();
            else if (fmt == 2) r.out = HisXml.write(out);
            else r.out = out.toSunplus();
            for (String n : out.notes) if (!r.notes.contains(n)) r.notes.add(n);
        } catch (Throwable e) {
            r.kept = 0;
            r.notes.add("تعذّر كتابة الملف الناتج: " + e.getMessage());
        }
        return r;
    }

    public static String report(Res r, String outName) {
        StringBuilder sb = new StringBuilder();
        sb.append("الملف الناتج: ").append(outName).append('\n');
        sb.append(r.tv).append(" قناة تلفزيون، ").append(r.radio).append(" راديو، ").append(r.sats).append(" قمر\n");
        sb.append("اتشال ").append(r.dup).append(" قناة مكررة\n");
        for (FileRes f : r.files) {
            sb.append("\n• ").append(f.name).append(": ");
            if (f.error != null) sb.append("لم يُقرأ (").append(f.error).append(")");
            else sb.append(f.read).append(" قناة، أضاف ").append(f.added);
        }
        for (String n : r.notes) sb.append("\n- ").append(n);
        sb.append("\n\nالأصل ما اتغيّرش. الملف الناتج لم يُجرَّب على ريسيفر حقيقي بعد.");
        return sb.toString();
    }
}
