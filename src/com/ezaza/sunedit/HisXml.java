package com.ezaza.sunedit;

import java.nio.charset.Charset;
import java.util.*;

/**
 * HiSilicon channel_list.xml: line-based XML, one element per line.
 * Structure: LIST -> satellite -> sat*(TP*) -> dvbs_video_list -> dvbs_radio_list -> dvbt_video_list.
 * Channels carry their own angel/freq/symbolrate/polar attributes.
 */
public class HisXml {

    public static boolean looksLike(byte[] d) {
        if (d == null || d.length < 40) return false;
        String h = new String(d, 0, Math.min(d.length, 256), Charset.forName("UTF-8"));
        return h.contains("<LIST>") || h.contains("<?xml");
    }

    public static Uni parse(byte[] data) {
        String s = new String(data, Charset.forName("UTF-8"));
        Uni u = new Uni();
        List<String[]> satAttrs = new ArrayList<>();
        List<Set<String>> satTps = new ArrayList<>(); // freq/sr/pol per sat block, for disambiguation
        String sec = "";
        for (String ln : s.split("\n", -1)) {
            ln = ln.trim();
            if (ln.startsWith("<sat ")) { satAttrs.add(attrs(ln)); satTps.add(new LinkedHashSet<String>()); sec = ""; continue; }
            if (ln.startsWith("<TP ") && !satTps.isEmpty()) {
                String[] a = attrs(ln);
                satTps.get(satTps.size() - 1).add(g(a, "freq") + "/" + g(a, "symbolrate") + "/" + g(a, "polar"));
                continue;
            }
            if (ln.startsWith("<dvbs_video_list")) { sec = "tv"; continue; }
            if (ln.startsWith("<dvbs_radio_list")) { sec = "radio"; continue; }
            if (ln.startsWith("<dvbt_video_list")) { sec = "dvbt"; continue; }
            if (ln.startsWith("</dvbs") || ln.startsWith("</satellite")) { sec = ""; continue; }
            if (ln.startsWith("<channel ")) {
                if ("dvbt".equals(sec)) continue; // terrestrial not converted
                String[] a = attrs(ln);
                Uni.Ch x = new Uni.Ch();
                x.name = unesc(a[0]);
                x.radio = "radio".equals(sec);
                x.hd = "1".equals(g(a, "HD"));
                x.locked = "1".equals(g(a, "locked"));
                x.sid = gi(a, "service_id");
                x.tsid = gi(a, "stream_id");
                x.nid = gi(a, "network_id");
                x.scr = gi(a, "ca_type") != 0;
                x.fav = gi(a, "fav");
                x.pmt = gi(a, "pmt"); x.pcr = gi(a, "pcr");
                x.vid = gi(a, "video"); x.aid = gi(a, "audio");
                x.freq = gi(a, "freq");
                x.sr = gi(a, "symbolrate");
                x.pol = g(a, "polar").isEmpty() ? "H" : g(a, "polar");
                String tpKey = g(a, "freq") + "/" + g(a, "symbolrate") + "/" + x.pol;
                String angel = g(a, "angel");
                String satName = satFor(satAttrs, satTps, angel, tpKey);
                int lnb = 9750;
                for (int i = 0; i < satAttrs.size(); i++)
                    if (satAttrs.get(i)[0].equals(satName)) { lnb = gi(satAttrs.get(i), "LNB"); if (lnb == 0) lnb = 9750; break; }
                x.sat = u.satIndex(satName, angle10(angel), lnb, angel);
                u.chs.add(x);
            }
        }
        if (u.chs.isEmpty() && satAttrs.isEmpty()) return null;
        u.notes.add("HiSilicon: القنوات الأرضية (dvbt) لا تدخل في التحويل");
        return u;
    }

    public static byte[] write(Uni u) {
        StringBuilder sb = new StringBuilder(u.chs.size() * 400 + 65536);
        sb.append("<?xml version='1.0' encoding='UTF-8' standalone='no' ?>\n<LIST>\n<satellite>\n");
        // TPs per sat from channels
        List<Set<String>> seen = new ArrayList<>();
        for (int i = 0; i < u.sats.size(); i++) seen.add(new LinkedHashSet<String>());
        for (Uni.Ch x : u.chs)
            if (x.sat >= 0 && x.sat < u.sats.size() && x.freq > 0)
                seen.get(x.sat).add(x.freq + "/" + x.sr + "/" + x.pol);
        for (int i = 0; i < u.sats.size(); i++) {
            Uni.Sat s = u.sats.get(i);
            sb.append("<sat name=\"").append(Uni.esc(s.name)).append("\" angle=\"").append(s.angelTag != null ? s.angelTag : Uni.angleStr(s.angle10))
              .append("\" LNB=\"").append(s.lnb).append("\" LNB2=\"10600\" LNBPower=\"1\" _22kHz=\"2\" DiSeqc=\"9\" selected=\"1\">\n");
            for (String tp : seen.get(i)) {
                String[] p = tp.split("/");
                sb.append("<TP freq=\"").append(p[0]).append("\" symbolrate=\"").append(p[1]).append("\" polar=\"").append(p[2]).append("\" />\n");
            }
            sb.append("</sat>\n");
        }
        sb.append("</satellite>\n<dvbs_video_list>\n");
        for (Uni.Ch x : u.chs) if (!x.radio) chLine(sb, u, x);
        sb.append("</dvbs_video_list>\n<dvbs_radio_list>\n");
        for (Uni.Ch x : u.chs) if (x.radio) chLine(sb, u, x);
        sb.append("</dvbs_radio_list>\n<dvbt_video_list>\n</dvbt_video_list>\n</LIST>\n");
        u.notes.add("HiSilicon: الـ PIDs المجهولة كتبت صفر - الريسيفر يحدثها عند البحث عادة");
        return sb.toString().getBytes(Charset.forName("UTF-8"));
    }

    private static void chLine(StringBuilder sb, Uni u, Uni.Ch x) {
        String angel = x.sat >= 0 && x.sat < u.sats.size() ? u.angelOf(x.sat) : "0.0E";
        int lnb = x.sat >= 0 && x.sat < u.sats.size() ? u.sats.get(x.sat).lnb : 9750;
        sb.append("<channel name=\"").append(Uni.esc(x.name)).append("\" HD=\"").append(x.hd ? 1 : 0)
          .append("\" locked=\"").append(x.locked ? 1 : 0)
          .append("\" tuner_id=\"0\" service_id=\"").append(x.sid)
          .append("\" stream_id=\"").append(x.tsid).append("\" network_id=\"").append(x.nid)
          .append("\" track=\"0\" ca_type=\"").append(x.scr ? 1 : 0)
          .append("\" fav=\"").append(x.fav)
          .append("\" pmt=\"").append(x.pmt).append("\" pcr=\"").append(x.pcr)
          .append("\" video=\"").append(x.vid).append("\" audio=\"").append(x.aid)
          .append("\" audio_type=\"0\" audio_lang=\"\" sub=\"0\" isi=\"0\" lcn=\"0\" video_type=\"0\" iks=\"0\" default_id=\"0\" signal_type=\"0\" angel=\"").append(angel)
          .append("\" lnb1=\"").append(lnb).append("\" lnb2=\"10600\" freq=\"").append(x.freq)
          .append("\" symbolrate=\"").append(x.sr).append("\" polar=\"").append(x.pol).append("\" />\n");
    }

    static String[] attrs(String ln) {
        // returns [name, "k=v", "k=v", ...] preserving order; values XML-unescaped
        List<String> out = new ArrayList<>();
        String name = "";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("([A-Za-z_0-9]+)=\"([^\"]*)\"").matcher(ln);
        while (m.find()) {
            if (m.group(1).equals("name")) name = unesc(m.group(2));
            else out.add(m.group(1) + "=" + unesc(m.group(2)));
        }
        String[] r = new String[out.size() + 1];
        r[0] = name;
        for (int i = 0; i < out.size(); i++) r[i + 1] = out.get(i);
        return r;
    }

    static String g(String[] a, String k) {
        for (int i = 1; i < a.length; i++)
            if (a[i].startsWith(k + "=")) return a[i].substring(k.length() + 1);
        return "";
    }

    static int gi(String[] a, String k) {
        try { return Integer.parseInt(g(a, k)); } catch (Exception e) { return 0; }
    }

    static int angle10(String s) {
        try {
            boolean w = s.endsWith("W");
            double v = Double.parseDouble(s.replace("W", "").replace("E", ""));
            return (int) Math.round(v * 10) * (w ? -1 : 1);
        } catch (Exception e) { return 0; }
    }

    /** Resolve a channel's satellite: same angel, preferring the sat whose TP list holds this freq/sr/pol. */
    static String satFor(List<String[]> sats, List<Set<String>> tps, String angel, String tpKey) {
        String first = null;
        for (int i = 0; i < sats.size(); i++) {
            if (!g(sats.get(i), "angle").equals(angel)) continue;
            if (first == null) first = sats.get(i)[0];
            if (tps.get(i).contains(tpKey)) return sats.get(i)[0];
        }
        return first != null ? first : angel;
    }

    static String unesc(String s) {
        return s.replace("&quot;", "\"").replace("&gt;", ">").replace("&lt;", "<").replace("&amp;", "&");
    }
}
