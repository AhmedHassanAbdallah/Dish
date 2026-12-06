package com.ezaza.sunedit;

import java.nio.charset.Charset;
import java.util.*;

/**
 * Enigma2 channel lists (lamedb v4 text plus its satellite/transponder data).
 * Reader follows the layout OpenPLi's own eDVBDB parser reads: a "transponders" section of
 * namespace:tsid:onid keys each followed by a TAB "s freq:sr:pol:fec:pos:..." line, then a
 * "services" section of sid:ns:tsid:onid:type:number / name / provider triples.
 * Writer produces the same v4 text so a receiver or E-Channelizer can load it.
 * Pure Java, no Android types, so it can be tested on a computer.
 */
public class E2 {
    static final Charset UTF8 = Charset.forName("UTF-8");

    public static boolean looksLike(byte[] d) {
        if (d == null || d.length < 24) return false;
        String h = new String(d, 0, Math.min(d.length, 64), UTF8);
        return h.startsWith("eDVB services /");
    }

    static String posName(int pos10) {
        int a = Math.abs(pos10);
        String s = String.format(Locale.US, "%.1f", a / 10.0);
        return s + (pos10 < 0 ? "W" : "E");
    }

    public static Uni parse(byte[] data) {
        Uni u = new Uni();
        String text = new String(data, UTF8);
        String[] lines = text.split("\r?\n");
        Map<String, int[]> tps = new HashMap<>();  // ns:tsid:onid -> {freqHz, srHz, pol, pos10}
        int i = 0;
        boolean inTp = false, inSv = false;
        while (i < lines.length) {
            String l = lines[i].trim();
            if (l.equals("transponders")) { inTp = true; i++; continue; }
            if (l.equals("services")) { inTp = false; inSv = true; i++; continue; }
            if (l.equals("end")) { inSv = false; i++; continue; }
            if (inTp) {
                if (l.isEmpty() || l.equals("/")) { i++; continue; }
                if (l.indexOf(':') > 0 && !l.startsWith("s") && i + 1 < lines.length) {
                    String fe = lines[i + 1].trim();
                    if (fe.startsWith("s")) {
                        String[] f = fe.substring(1).trim().split(":");
                        if (f.length >= 5) {
                            try {
                                tps.put(l.toLowerCase(Locale.US), new int[]{
                                        Integer.parseInt(f[0].trim()),
                                        Integer.parseInt(f[1].trim()),
                                        Integer.parseInt(f[2].trim()),
                                        Integer.parseInt(f[4].trim())});
                            } catch (Exception ignored) { }
                        }
                        i += 2;
                        continue;
                    }
                }
                i++;
                continue;
            }
            if (inSv) {
                if (l.isEmpty()) { i++; continue; }
                String[] f = l.split(":");
                if (f.length >= 6 && !l.startsWith("p:") && !l.startsWith("#")) {
                    try {
                        int sid = Integer.parseInt(f[0], 16);
                        String key = (f[1] + ":" + f[2] + ":" + f[3]).toLowerCase(Locale.US);
                        int type = Integer.parseInt(f[4].trim());
                        String name = i + 1 < lines.length ? lines[i + 1].trim() : "";
                        i += 2;
                        while (i < lines.length && lines[i].trim().startsWith("p:")) i++;
                        if (name.isEmpty() || name.length() > 60) continue;
                        Uni.Ch x = new Uni.Ch();
                        x.name = name;
                        x.radio = type == 2;
                        x.sid = sid;
                        int[] t = tps.get(key);
                        if (t != null) {
                            x.freq = (t[0] + 500) / 1000;   // lamedb stores kHz -> MHz, rounded
                            x.sr = t[1] / 1000;             // Hz -> kS
                            x.pol = t[2] == 1 ? "V" : "H";
                            x.sat = u.satIndex(posName(t[3]), t[3], 9750);
                        } else {
                            x.sat = u.satIndex("?", 0, 9750);
                        }
                        u.chs.add(x);
                    } catch (Exception ignored) {
                        i++;
                    }
                    continue;
                }
                i++;
                continue;
            }
            i++;
        }
        u.notes.add("Enigma2: الترددات بتتقرب للميجاهرتز الصحيح (زي صيغة صن بلص)");
        u.notes.add("Enigma2: القنوات بتيجي من غير PIDs غالباً - الريسيفر بيدور عليها بنفسه");
        u.notes.add("Enigma2: ملف البوكيهات مش متضمن، الترتيب هنا زي ما هو في lamedb");
        return u;
    }

    /** lamedb v4 text. One transponder entry per satellite/freq/pol group, services in list order. */
    public static byte[] write(Uni u) {
        StringBuilder sb = new StringBuilder();
        sb.append("eDVB services /4/\n");
        sb.append("transponders\n");
        // group channels by satellite + frequency + polarisation
        LinkedHashMap<String, int[]> keys = new LinkedHashMap<>();  // key -> {sat, freq, sr, pol}
        List<String> chKey = new ArrayList<>();
        for (Uni.Ch x : u.chs) {
            String k = x.sat + "/" + x.freq + "/" + x.sr + "/" + x.pol;
            if (!keys.containsKey(k)) keys.put(k, new int[]{x.sat, x.freq, x.sr, "V".equals(x.pol) ? 1 : 0});
            chKey.add(k);
        }
        LinkedHashMap<String, String> nsOf = new LinkedHashMap<>();  // key -> "ns:tsid:onid"
        int tsid = 1;
        for (Map.Entry<String, int[]> e : keys.entrySet()) {
            int[] v = e.getValue();
            int sat = v[0];
            int ang10 = sat >= 0 && sat < u.sats.size() ? u.sats.get(sat).angle10 : 0;
            int hi = ang10 < 0 ? 3600 + ang10 : ang10;
            int ns = hi * 65536 + Math.max(0, v[1]) + (v[3] == 1 ? 32768 : 0);
            String id = String.format(Locale.US, "%08x:%04x:0001", ns, tsid++);
            nsOf.put(e.getKey(), id);
            sb.append(id).append('\n');
            sb.append("\ts ").append(v[1] * 1000).append(':').append(v[2] * 1000)
              .append(':').append(v[3]).append(":1:").append(ang10).append(":0:0\n");
            sb.append("/\n");
        }
        sb.append("end\n");
        sb.append("services\n");
        int num = 1;
        for (int i = 0; i < u.chs.size(); i++) {
            Uni.Ch x = u.chs.get(i);
            String id = nsOf.get(chKey.get(i));
            if (id == null) continue;
            String[] p = id.split(":");
            sb.append(String.format(Locale.US, "%04x:%s:%s:%s:%d:%d\n",
                    x.sid & 0xFFFF, p[0], p[1], p[2], x.radio ? 2 : 1, num++));
            String nm = x.name == null ? "" : x.name.replace('\n', ' ').replace('\r', ' ').trim();
            if (nm.isEmpty()) nm = "CH " + num;
            sb.append(nm).append('\n');
            sb.append("p:,\n");
        }
        sb.append("end\n");
        return sb.toString().getBytes(UTF8);
    }
}
