package com.ezaza.sunedit;

import java.nio.charset.Charset;
import java.util.*;

/**
 * Universal channel-list converter: normalized model plus readers/writers for
 * Sunplus db15, CHMax .chl, HiSilicon XML and GX (input only, names/order only).
 * Angle convention: signed tenths of a degree, east positive (7.0W = -70).
 * Freq/symbolrate in MHz / kS as integers, matching every supported format.
 */
public class Uni {

    public static class Sat {
        public String name = "";
        public int angle10 = 0;   // signed tenths of a degree, east positive
        public int lnb = 9750;    // KU universal default
        public String angelTag;   // original angel string when known (xml round-trip), else null
    }

    public static class Ch {
        public String name = "";
        public boolean radio;
        public int sat = -1;
        public int freq, sr, sid, tsid, nid, pmt, pcr, vid, aid;
        public String pol = "H";
        public boolean hd, scr, locked;
        public int fav; // 0 = none
    }

    public final List<Sat> sats = new ArrayList<>();
    public final List<Ch> chs = new ArrayList<>();
    public final List<String> notes = new ArrayList<>(); // honest conversion caveats

    int satIndex(String name, int angle10, int lnb) {
        return satIndex(name, angle10, lnb, null);
    }

    int satIndex(String name, int angle10, int lnb, String angelTag) {
        for (int i = 0; i < sats.size(); i++)
            if (sats.get(i).name.equals(name)) return i;
        Sat s = new Sat();
        s.name = name; s.angle10 = angle10; s.lnb = lnb; s.angelTag = angelTag;
        sats.add(s);
        return sats.size() - 1;
    }

    String angelOf(int i) {
        Sat s = sats.get(i);
        return s.angelTag != null ? s.angelTag : angleStr(s.angle10);
    }

    // ---------- readers ----------

    public static Uni fromSunplus(Db db) {
        Uni u = new Uni();
        for (byte[] s : db.sats) {
            int a = (int) Db.u32(s, 24);
            boolean west = (Db.u8(s, 0) & 0x10) != 0;
            int ang = a > 1800 ? a - 3600 : (west ? -a : a);
            u.satIndex(Db.decode(s, 4, 20), ang, Db.u16(s, 28));
        }
        for (int r = 0; r < 2; r++) {
            for (byte[] c : r == 0 ? db.tv : db.radio) {
                Ch x = new Ch();
                x.name = Db.chName(c);
                x.radio = r == 1;
                x.sid = Db.chSid(c);
                x.fav = Db.chFav(c);
                x.scr = Db.chScr(c);
                x.hd = Db.chHd(c);
                x.sat = db.satIndexOf(c);
                // stream ids live in the record; the top 3 bits of each u16 are flags, the low 13 are the PID
                x.vid = Db.u16(c, 12) & 0x1FFF;
                x.aid = Db.u16(c, 20) & 0x1FFF;
                x.pcr = Db.u16(c, 36) & 0x1FFF;
                x.pmt = Db.u16(c, 38) & 0x1FFF;
                byte[] t = db.tpOf(c);
                if (t != null) {
                    x.freq = Db.u16(t, 16);
                    x.sr = Db.u16(t, 18);
                    x.pol = Db.u8(t, 24) == 1 ? "H" : "V";
                }
                u.chs.add(x);
            }
        }
        return u;
    }

    public static Uni fromChmax(Chmax cx) {
        Uni u = new Uni();
        for (Chmax.Obj s : cx.sats) {
            int a = s.getInt("Angle");
            int ang = a > 1800 ? a - 3600 : a;
            Sat sat = new Sat();
            sat.name = s.getString("Name").trim();
            sat.angle10 = ang;
            sat.lnb = "C".equals(s.getString("Band")) ? 5150 : 9750;
            u.sats.add(sat); // keep CHL index alignment: no dedupe
        }
        for (int r = 0; r < 2; r++) {
            for (Chmax.Obj c : r == 0 ? cx.tv : cx.radio) {
                Ch x = new Ch();
                x.name = Chmax.name(c);
                x.radio = r == 1;
                x.sid = c.getInt("SID");
                x.pmt = c.getInt("PmtPID");
                x.pcr = c.getInt("PcrPID");
                x.vid = c.getInt("VideoPID");
                x.hd = "H264".equals(c.getString("VideoType")) || "HEVC".equals(c.getString("VideoType"));
                x.scr = c.getInt("CA") != 0;
                x.locked = c.getInt("Lock") != 0;
                Chmax.Obj t = cx.tpOf(c);
                if (t != null) {
                    x.freq = t.getInt("Freq");
                    x.sr = t.getInt("SR");
                    x.pol = t.getString("Pol").isEmpty() ? "H" : t.getString("Pol");
                    int si = t.getInt("SatIndex");
                    x.sat = si >= 0 && si < u.sats.size() ? si : -1;
                }
                u.chs.add(x);
            }
        }
        return u;
    }

    public static Uni fromGx(GxDb gx) {
        Uni u = fromSunplus(gx);
        u.notes.add("GX: تم تحويل الأسماء والترتيب فقط - بيانات الترددات غير مقروءة من هذا الصيغة");
        return u;
    }

    // ---------- writers ----------

    /** Sunplus db15, 36-byte sats/tps, 92-byte channels. */
    public byte[] toSunplus() {
        List<int[]> tpKeys = new ArrayList<>(); // sat, freq, sr, pol(H=1)
        List<int[]> chTp = new ArrayList<>();
        for (Ch x : chs) {
            int pk = x.pol != null && x.pol.startsWith("V") ? 0 : 1;
            int idx = -1;
            for (int i = 0; i < tpKeys.size(); i++) {
                int[] k = tpKeys.get(i);
                if (k[0] == x.sat && k[1] == x.freq && k[2] == x.sr && k[3] == pk) { idx = i; break; }
            }
            if (idx < 0) { idx = tpKeys.size(); tpKeys.add(new int[]{x.sat, x.freq, x.sr, pk}); }
            chTp.add(new int[]{idx});
        }
        List<Ch> tv = new ArrayList<>(), rad = new ArrayList<>();
        for (Ch x : chs) (x.radio ? rad : tv).add(x);
        byte[] hdr = new byte[24];
        byte[] m = "db15".getBytes(Charset.forName("US-ASCII"));
        System.arraycopy(m, 0, hdr, 0, 4);
        Db.w32(hdr, 8, tpKeys.size());
        Db.w32(hdr, 12, tv.size());
        Db.w32(hdr, 16, rad.size());
        Db.w32(hdr, 20, sats.size());
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        out.write(hdr, 0, hdr.length);
        for (Sat s : sats) {
            byte[] b = new byte[36];
            if (s.angle10 < 0) b[0] = 0x10;
            byte[] nb = encodeFit(s.name, 20);
            System.arraycopy(nb, 0, b, 4, Math.min(nb.length, 20));
            int a = s.angle10 < 0 ? 3600 + s.angle10 : s.angle10;
            Db.w32(b, 24, a);
            Db.w16(b, 28, s.lnb);
            out.write(b, 0, b.length);
        }
        for (int[] k : tpKeys) {
            byte[] t = new byte[36];
            Db.w16(t, 16, k[1]);
            Db.w16(t, 18, k[2]);
            Db.w16(t, 20, Math.max(k[0], 0));
            t[24] = (byte) k[3];
            out.write(t, 0, t.length);
        }
        int ci = 0;
        for (int r = 0; r < 2; r++) {
            for (Ch x : r == 0 ? tv : rad) {
                byte[] c = new byte[92];
                c[1] = (byte) (r == 0 ? 1 : 2);
                byte[] nb = encodeFit(x.name, 42);
                System.arraycopy(nb, 0, c, 2, Math.min(nb.length, 42));
                Db.w16(c, 44, chTp.get(ci)[0]);
                Db.w16(c, 46, x.sid);
                // carry the stream ids so the receiver does not have to scan to learn them
                if (x.vid > 0 && x.vid < 0x1FFF) Db.w16(c, 12, x.vid & 0x1FFF);
                if (x.aid > 0 && x.aid < 0x1FFF) Db.w16(c, 20, x.aid & 0x1FFF);
                if (x.pcr > 0 && x.pcr < 0x1FFF) Db.w16(c, 36, x.pcr & 0x1FFF);
                if (x.pmt > 0 && x.pmt < 0x1FFF) Db.w16(c, 38, x.pmt & 0x1FFF);
                c[52] = (byte) x.fav;
                if (x.scr) c[53] |= 0x10;
                if (x.hd) Db.w16(c, 54, Db.u16(c, 54) | 1);
                out.write(c, 0, c.length);
                ci++;
            }
        }
        boolean anyPid = false;
        for (Ch x : chs) if (x.vid > 0 || x.aid > 0 || x.pmt > 0) { anyPid = true; break; }
        if (anyPid) notes.add("Sunplus: تم نقل PIDs الفيديو والصوت وPCR وPMT - الريسيفر غالباً مش هيحتاج بحث، بس بعض الأجهزة بتتحقق منها أول مرة");
        else notes.add("Sunplus: مفيش PIDs في المصدر - الريسيفر هيتعلمها عند البحث");
        return out.toByteArray();
    }

    /** CHMax .chl built from scratch. */
    public byte[] toChmax() {
        Chmax cx = new Chmax();
        cx.index = new Chmax.Obj();
        cx.index.set("Type", "index");
        cx.index.set("Ver", 1L);
        cx.objects.add(cx.index);
        List<Ch> tv = new ArrayList<>(), rad = new ArrayList<>();
        for (Ch x : chs) (x.radio ? rad : tv).add(x);
        for (int i = 0; i < sats.size(); i++) {
            Sat s = sats.get(i);
            Chmax.Obj o = new Chmax.Obj();
            o.set("Type", "sat"); o.set("Index", (long) i); o.set("Name", s.name);
            o.set("Angle", (long) (s.angle10 < 0 ? 3600 + s.angle10 : s.angle10));
            o.set("Band", s.lnb == 5150 ? "C" : "KU");
            cx.objects.add(o); cx.sats.add(o);
        }
        Map<String, Integer> tpIdx = new LinkedHashMap<>();
        for (Ch x : chs) {
            String key = x.sat + "/" + x.freq + "/" + x.sr + "/" + x.pol;
            if (!tpIdx.containsKey(key)) {
                Chmax.Obj o = new Chmax.Obj();
                o.set("Type", "tp"); o.set("Index", (long) tpIdx.size());
                o.set("SatIndex", (long) Math.max(x.sat, 0));
                o.set("Freq", (long) x.freq); o.set("SR", (long) x.sr);
                o.set("Pol", x.pol); o.set("FEC", "auto");
                cx.objects.add(o); cx.tps.add(o);
                tpIdx.put(key, cx.tps.size() - 1);
            }
        }
        int i = 0;
        for (int r = 0; r < 2; r++) {
            for (Ch x : r == 0 ? tv : rad) {
                Chmax.Obj o = new Chmax.Obj();
                o.set("Type", "ch");
                o.set("TVType", r == 0 ? "TV" : "Radio");
                o.set("Index", (long) i++);
                o.set("TPIndex", (long) (int) tpIdx.get(x.sat + "/" + x.freq + "/" + x.sr + "/" + x.pol));
                o.set("SID", (long) x.sid);
                o.set("Name", x.name);
                o.set("VideoPID", (long) x.vid);
                if (x.aid > 0) o.set("AudioPID", (long) x.aid);
                o.set("PcrPID", (long) x.pcr);
                o.set("PmtPID", (long) x.pmt);
                o.set("TTXPID", 8191L);
                o.set("CA", x.scr ? 1L : 0L);
                o.set("Lock", x.locked ? 1L : 0L);
                o.set("Skip", 0L); o.set("Hide", 0L);
                o.set("VideoType", x.hd ? "H264" : "MPEG-2");
                cx.objects.add(o);
                (r == 0 ? cx.tv : cx.radio).add(o);
            }
        }
        cx.dirty = true;
        return cx.write();
    }

    /** Encode for db15; if too long, retry with tatweel (kashida) stripped so endings survive. */
    static byte[] encodeFit(String s, int max) {
        byte[] full = Db.encode(s, Integer.MAX_VALUE / 4);
        if (full.length <= max - 1) return Db.encode(s, max);
        if (s.indexOf('\u0640') >= 0) return Db.encode(s.replace("\u0640", ""), max);
        return Db.encode(s, max);
    }

    static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    static String angleStr(int a10) {
        int a = Math.abs(a10);
        String dir = a10 < 0 ? "W" : "E";
        return (a / 10) + "." + (a % 10) + dir;
    }

    public String summary() {
        int tv = 0, rad = 0;
        for (Ch x : chs) if (x.radio) rad++; else tv++;
        Set<String> tps = new LinkedHashSet<>();
        for (Ch x : chs) tps.add(x.sat + "/" + x.freq + "/" + x.sr + "/" + x.pol);
        return sats.size() + " قمر، " + tps.size() + " تردد، " + tv + " قناة، " + rad + " إذاعة";
    }
}
