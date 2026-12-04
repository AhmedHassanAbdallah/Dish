package com.ezaza.sunedit;

import java.util.*;

/**
 * CHMax (.chl) presented to the full editor as a synthetic db15-style Db.
 * Each synthetic record carries the original object's Index (+1) in bytes the
 * editor never touches: channels @66, transponders @34, satellites @32.
 * write() maps the edited records back onto the original CHMax objects and
 * re-serializes; untouched Unicode names that cannot round-trip through the
 * db15 encodings are preserved whenever the record's name bytes are unchanged.
 */
public class ChmaxDb extends Db {
    final Chmax src;

    ChmaxDb(Chmax c) {
        src = c;
        rec = 92; radRec = 92; satSz = 36; tpSz = 36;
    }

    static ChmaxDb from(Chmax c) {
        ChmaxDb db = new ChmaxDb(c);
        for (Chmax.Obj s : c.sats) db.sats.add(satRec(s));
        for (Chmax.Obj t : c.tps) db.tps.add(tpRec(t));
        for (Chmax.Obj ch : c.tv) db.tv.add(chRec(c, ch, false));
        for (Chmax.Obj ch : c.radio) db.radio.add(chRec(c, ch, true));
        return db;
    }

    static byte[] satRec(Chmax.Obj s) {
        byte[] b = new byte[36];
        int ang = s.getInt("Angle");
        boolean west = ang > 1800;
        long tenths = west ? 3600L - ang : ang;
        b[0] = (byte) (west ? 0x10 : 0);
        byte[] nm = encode(s.getString("Name"), 20);
        System.arraycopy(nm, 0, b, 4, nm.length);
        w32(b, 24, tenths);
        boolean cband = "C".equals(s.getString("Band"));
        w16(b, 28, cband ? 5150 : 9750);
        w16(b, 30, cband ? 5150 : 10600);
        w16(b, 32, s.getInt("Index") + 1);
        return b;
    }

    static byte[] tpRec(Chmax.Obj t) {
        byte[] b = new byte[36];
        String nm = t.getInt("Freq") + ("H".equals(t.getString("Pol")) ? "H" : "V");
        byte[] nb = nm.getBytes(java.nio.charset.Charset.forName("ISO-8859-1"));
        System.arraycopy(nb, 0, b, 0, Math.min(15, nb.length));
        w16(b, 16, t.getInt("Freq"));
        w16(b, 18, t.getInt("SR"));
        w16(b, 20, t.getInt("SatIndex"));
        w16(b, 22, t.getInt("Index"));
        b[24] = (byte) ("H".equals(t.getString("Pol")) ? 1 : 0);
        w16(b, 34, t.getInt("Index") + 1);
        return b;
    }

    static int audioPid(Chmax.Obj ch) {
        Object al = ch.v.get("Audio");
        if (al instanceof List && !((List<?>) al).isEmpty()) {
            Object f = ((List<?>) al).get(0);
            if (f instanceof Chmax.Obj) return ((Chmax.Obj) f).getInt("PID");
        }
        return 8191;
    }

    static byte[] chRec(Chmax c, Chmax.Obj ch, boolean radio) {
        byte[] b = new byte[92];
        b[1] = (byte) (radio ? 2 : 1);
        byte[] nm = encode(ch.getString("Name"), 42);
        System.arraycopy(nm, 0, b, 2, nm.length);
        w16(b, 44, ch.getInt("TPIndex"));
        w16(b, 46, ch.getInt("SID"));
        w16(b, 48, ch.getInt("VideoPID"));
        int ap = audioPid(ch);
        w16(b, 50, ap);
        String key = Chmax.key(ch);
        int mask = 0;
        for (int k = 0; k < c.favs.size() && k < 8; k++)
            if (Chmax.favList(c.favs.get(k), radio).contains(key)) mask |= FAV_VAL[k + 1];
        b[52] = (byte) mask;
        if (ch.getInt("CA") != 0) b[53] |= 0x10;
        if (!"MPEG2".equals(ch.getString("VideoType"))) w16(b, 54, 1);
        w16(b, 56, ch.getInt("VideoPID"));
        w16(b, 64, ap);
        w16(b, 66, ch.getInt("Index") + 1);
        return b;
    }

    static boolean nameBytesUnchanged(byte[] rec, int off, int len, String origName) {
        byte[] enc = encode(origName, len);
        for (int i = 0; i < len; i++) {
            byte want = i < enc.length ? enc[i] : 0;
            if (rec[off + i] != want) return false;
        }
        return true;
    }

    @Override
    public byte[] write() {
        // satellites: keep order shown in the editor, renumber
        Map<Integer, Chmax.Obj> bySat = new HashMap<>();
        for (Chmax.Obj o : src.sats) bySat.put(o.getInt("Index"), o);
        Set<Integer> usedSat = new HashSet<>();
        List<Chmax.Obj> newSats = new ArrayList<>();
        for (int i = 0; i < sats.size(); i++) {
            byte[] b = sats.get(i);
            int m = u16(b, 32) - 1;
            Chmax.Obj o = (m >= 0 && !usedSat.contains(m)) ? bySat.get(m) : null;
            if (o == null) {
                o = new Chmax.Obj();
                o.v.put("Type", "sat");
                o.v.put("Band", "KU");
            } else usedSat.add(m);
            o.v.put("Index", (long) i);
            if (!nameBytesUnchanged(b, 4, 20, o.getString("Name"))) o.v.put("Name", decode(b, 4, 20));
            long tenths = u32(b, 24);
            boolean west = (b[0] & 0x10) != 0;
            o.v.put("Angle", west ? 3600 - tenths : tenths);
            newSats.add(o);
        }

        // transponders
        Map<Integer, Chmax.Obj> byTp = new HashMap<>();
        for (Chmax.Obj o : src.tps) byTp.put(o.getInt("Index"), o);
        Set<Integer> usedTp = new HashSet<>();
        List<Chmax.Obj> newTps = new ArrayList<>();
        for (int i = 0; i < tps.size(); i++) {
            byte[] b = tps.get(i);
            int m = u16(b, 34) - 1;
            Chmax.Obj o = (m >= 0 && !usedTp.contains(m)) ? byTp.get(m) : null;
            if (o == null) {
                o = new Chmax.Obj();
                o.v.put("Type", "tp");
                o.v.put("FEC", "auto");
                o.v.put("plsNumber", 262142L);
                o.v.put("msTp", 0L);
                o.v.put("msIsid", 0L);
            } else usedTp.add(m);
            o.v.put("Index", (long) i);
            o.v.put("Freq", (long) u16(b, 16));
            o.v.put("SR", (long) u16(b, 18));
            o.v.put("SatIndex", (long) u16(b, 20));
            o.v.put("Pol", b[24] == 1 ? "H" : "V");
            newTps.add(o);
        }

        // channels
        Map<Integer, Chmax.Obj> byTv = new HashMap<>(), byRad = new HashMap<>();
        for (Chmax.Obj o : src.tv) byTv.put(o.getInt("Index"), o);
        for (Chmax.Obj o : src.radio) byRad.put(o.getInt("Index"), o);
        Set<Integer> usedTv = new HashSet<>(), usedRad = new HashSet<>();
        IdentityHashMap<Chmax.Obj, String> origKey = new IdentityHashMap<>();
        IdentityHashMap<Chmax.Obj, Integer> favMask = new IdentityHashMap<>();
        List<Chmax.Obj> newTv = mapChannels(tv, byTv, usedTv, false, origKey, favMask);
        List<Chmax.Obj> newRad = mapChannels(radio, byRad, usedRad, true, origKey, favMask);

        // favorites: keep the original entry order for surviving channels (keys
        // remapped when TPIndex changed), then append newly favorited channels
        Map<String, Chmax.Obj> byOrigKey = new HashMap<>();
        for (Map.Entry<Chmax.Obj, String> e : origKey.entrySet()) byOrigKey.put(e.getValue(), e.getKey());
        for (int k = 0; k < src.favs.size() && k < 8; k++) {
            for (int rad = 0; rad < 2; rad++) {
                List<Object> fl = Chmax.favList(src.favs.get(k), rad == 1);
                List<Object> keep = new ArrayList<>();
                Set<Chmax.Obj> listed = new HashSet<>();
                for (Object key : fl) {
                    Chmax.Obj o = byOrigKey.get(String.valueOf(key));
                    if (o == null) continue;
                    Integer m = favMask.get(o);
                    if (m != null && (m & FAV_VAL[k + 1]) != 0) { keep.add(Chmax.key(o)); listed.add(o); }
                }
                List<Chmax.Obj> order = rad == 1 ? newRad : newTv;
                for (Chmax.Obj o : order) {
                    Integer m = favMask.get(o);
                    if (m != null && (m & FAV_VAL[k + 1]) != 0 && !listed.contains(o)) keep.add(Chmax.key(o));
                }
                fl.clear();
                fl.addAll(keep);
            }
        }

        src.sats.clear(); src.sats.addAll(newSats);
        src.tps.clear(); src.tps.addAll(newTps);
        src.tv.clear(); src.tv.addAll(newTv);
        src.radio.clear(); src.radio.addAll(newRad);
        src.objects.clear();
        src.objects.add(src.index);
        src.objects.addAll(src.favs);
        src.objects.addAll(src.sats);
        src.objects.addAll(src.tps);
        src.objects.addAll(src.tv);
        src.objects.addAll(src.radio);
        src.dirty = true;
        return src.write();
    }

    List<Chmax.Obj> mapChannels(List<byte[]> list, Map<Integer, Chmax.Obj> byIdx, Set<Integer> used, boolean rad,
                                IdentityHashMap<Chmax.Obj, String> origKey, IdentityHashMap<Chmax.Obj, Integer> favMask) {
        List<Chmax.Obj> out = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            byte[] b = list.get(i);
            int m = u16(b, 66) - 1;
            Chmax.Obj o = (m >= 0 && !used.contains(m)) ? byIdx.get(m) : null;
            if (o != null) origKey.put(o, Chmax.key(o));
            if (o == null) {
                o = new Chmax.Obj();
                o.v.put("Type", "ch");
                o.v.put("TVType", rad ? "Radio" : "TV");
                o.v.put("PmtPID", 100L);
                o.v.put("TTXPID", 8191L);
                o.v.put("Lock", 0L);
                o.v.put("Skip", 0L);
                o.v.put("Hide", 0L);
                o.v.put("t2miPg", 0L);
                o.v.put("t2miPlpId", 0L);
                o.v.put("t2miPayloadPid", 8191L);
                o.v.put("Provider", "");
                o.v.put("Audio", new ArrayList<Object>());
                o.v.put("Sub", new ArrayList<Object>());
                o.v.put("PcrPID", (long) u16(b, 48));
                o.v.put("VideoType", (u16(b, 54) & 1) != 0 ? "H264" : "MPEG2");
            } else used.add(m);
            favMask.put(o, b[52] & 0xff);
            o.v.put("Index", (long) i);
            o.v.put("TPIndex", (long) u16(b, 44));
            o.v.put("SID", (long) u16(b, 46));
            o.v.put("VideoPID", (long) u16(b, 48));
            if (!nameBytesUnchanged(b, 2, 42, o.getString("Name"))) o.v.put("Name", decode(b, 2, 42));
            boolean scr = (b[53] & 0x10) != 0;
            if (!scr) o.v.put("CA", 0L);
            else if (o.getInt("CA") == 0) o.v.put("CA", 32768L);
            // VideoType/HD flag is display-only in the editor; never rewritten for existing channels.
            out.add(o);
        }
        return out;
    }

}
