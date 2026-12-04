package com.ezaza.sunedit;

import java.nio.charset.Charset;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * HiSilicon channel_list.xml presented to the full editor as a synthetic
 * db15-style Db (same convention as ChmaxDb): channels carry their original
 * line index (+1) @66 and their original synthetic TP index (+1) @68;
 * satellites carry their original block index (+1) @32.
 * write() emits original lines verbatim wherever nothing changed, so an
 * unedited file round-trips byte-identically; edits (rename, fav, retune,
 * reorder, delete, add) rewrite only the affected lines.
 */
public class HisiDb extends Db {

    List<String> head = new ArrayList<>();   // lines up to and including </satellite>
    List<String> satSec = new ArrayList<>(); // verbatim sat block lines
    List<String> tvOrig = new ArrayList<>();
    List<String> radOrig = new ArrayList<>();
    List<Object> body = new ArrayList<>();   // after sat section: List<String> verbatim runs, or MARK_TV / MARK_RAD
    static final String MARK_TV = "\u0001TV", MARK_RAD = "\u0001RAD";

    List<String> origSatName = new ArrayList<>();
    List<String> origSatTag = new ArrayList<>();  // exact angel string per original sat
    List<Integer> origSatLnb = new ArrayList<>();
    List<List<String>> origSatTps = new ArrayList<>(); // verbatim TP lines per original sat

    static final Pattern ATTR = Pattern.compile("([A-Za-z_0-9]+)=\"([^\"]*)\"");

    static String attr(String ln, String k) {
        Matcher m = ATTR.matcher(ln);
        while (m.find()) if (m.group(1).equals(k)) return unesc(m.group(2));
        return "";
    }

    static int attrI(String ln, String k) {
        try { return Integer.parseInt(attr(ln, k)); } catch (Exception e) { return 0; }
    }

    static String unesc(String s) {
        return s.replace("&quot;", "\"").replace("&gt;", ">").replace("&lt;", "<").replace("&amp;", "&");
    }

    static int angle10(String s) {
        try {
            boolean w = s.endsWith("W");
            double v = Double.parseDouble(s.replace("W", "").replace("E", ""));
            return (int) Math.round(v * 10) * (w ? -1 : 1);
        } catch (Exception e) { return 0; }
    }

    static String angleStr(int a10) {
        int a = Math.abs(a10);
        return (a / 10) + "." + (a % 10) + (a10 < 0 ? "W" : "E");
    }

    public static boolean isList(byte[] d) {
        if (d == null || d.length < 100) return false;
        String h = new String(d, 0, Math.min(d.length, 4096), Charset.forName("UTF-8"));
        if (!h.contains("<LIST>")) return false;
        return new String(d, Charset.forName("UTF-8")).contains("dvbs_video_list");
    }

    public static HisiDb parse(byte[] data) throws Exception {
        if (!isList(data)) throw new Exception("ليس ملف HiSilicon معروف");
        String s = new String(data, Charset.forName("UTF-8"));
        String[] lines = s.split("\n", -1);
        HisiDb db = new HisiDb();
        db.rec = 92; db.radRec = 92; db.satSz = 36; db.tpSz = 36;

        int i = 0;
        // head through <satellite>
        for (; i < lines.length; i++) {
            String ln = lines[i].trim();
            db.head.add(lines[i]);
            if (ln.equals("<satellite>")) { i++; break; }
        }
        // sat section
        List<String> curTps = null;
        for (; i < lines.length; i++) {
            String ln = lines[i].trim();
            if (ln.equals("</satellite>")) { db.head.add(lines[i]); i++; break; }
            db.satSec.add(lines[i]);
            if (ln.startsWith("<sat ")) {
                db.origSatName.add(attr(ln, "name"));
                db.origSatTag.add(attr(ln, "angle"));
                db.origSatLnb.add(attrI(ln, "LNB"));
                curTps = new ArrayList<>();
                db.origSatTps.add(curTps);
            } else if (ln.startsWith("<TP ") && curTps != null) {
                curTps.add(lines[i]);
            }
        }
        // body: preserve section order; route channel lines into tvOrig/radOrig
        String mode = "";
        List<String> run = new ArrayList<>();
        db.body.add(run);
        for (; i < lines.length; i++) {
            String ln = lines[i].trim();
            if (ln.startsWith("<dvbs_video_list")) { mode = "tv"; run.add(lines[i]); continue; }
            if (ln.startsWith("<dvbs_radio_list")) { mode = "radio"; run.add(lines[i]); continue; }
            if (ln.startsWith("</dvbs_video_list") || ln.startsWith("</dvbs_radio_list")) { mode = ""; run.add(lines[i]); continue; }
            if (ln.startsWith("<dvbt_video_list")) { mode = "dvbt"; run.add(lines[i]); continue; }
            if (ln.startsWith("</dvbt_video_list")) { mode = ""; run.add(lines[i]); continue; }
            if (ln.startsWith("<channel ") && "tv".equals(mode)) {
                if (db.tvOrig.isEmpty()) { db.body.add(MARK_TV); run = new ArrayList<>(); db.body.add(run); }
                db.tvOrig.add(lines[i]);
                continue;
            }
            if (ln.startsWith("<channel ") && "radio".equals(mode)) {
                if (db.radOrig.isEmpty()) { db.body.add(MARK_RAD); run = new ArrayList<>(); db.body.add(run); }
                db.radOrig.add(lines[i]);
                continue;
            }
            run.add(lines[i]);
        }
        if (db.tvOrig.isEmpty() && db.radOrig.isEmpty()) throw new Exception("ملف HiSilicon بلا قنوات");

        // satellite records
        for (int k = 0; k < db.origSatName.size(); k++) {
            byte[] b = new byte[36];
            int a10 = angle10(db.origSatTag.get(k));
            if (a10 < 0) b[0] = 0x10;
            byte[] nm = encode(db.origSatName.get(k), 20);
            System.arraycopy(nm, 0, b, 4, Math.min(nm.length, 20));
            w32(b, 24, a10 < 0 ? 3600 + a10 : a10);
            int lnb = db.origSatLnb.get(k);
            w16(b, 28, lnb == 0 ? 9750 : lnb);
            w16(b, 32, k + 1);
            db.sats.add(b);
        }

        // synthetic TP table + channel records
        Map<String, Integer> tpIdx = new LinkedHashMap<>();
        for (int r = 0; r < 2; r++) {
            List<String> src = r == 0 ? db.tvOrig : db.radOrig;
            List<byte[]> dst = r == 0 ? db.tv : db.radio;
            for (int k = 0; k < src.size(); k++) {
                String ln = src.get(k);
                String angel = attr(ln, "angel");
                int sat = indexOfSat(db, angel);
                String pol = attr(ln, "polar").isEmpty() ? "H" : attr(ln, "polar");
                String key = sat + "/" + attr(ln, "freq") + "/" + attr(ln, "symbolrate") + "/" + pol;
                Integer ti = tpIdx.get(key);
                if (ti == null) {
                    ti = db.tps.size();
                    tpIdx.put(key, ti);
                    byte[] t = new byte[36];
                    String nm = attr(ln, "freq") + pol;
                    byte[] nb = nm.getBytes(Charset.forName("ISO-8859-1"));
                    System.arraycopy(nb, 0, t, 0, Math.min(15, nb.length));
                    w16(t, 16, attrI(ln, "freq"));
                    w16(t, 18, attrI(ln, "symbolrate"));
                    w16(t, 20, Math.max(sat, 0));
                    t[24] = (byte) ("H".equals(pol) ? 1 : 0);
                    w16(t, 34, 0); // synthetic: no original
                    db.tps.add(t);
                }
                byte[] c = new byte[92];
                c[1] = (byte) (r == 0 ? 1 : 2);
                byte[] nm = encode(attr(ln, "name"), 42);
                System.arraycopy(nm, 0, c, 2, Math.min(nm.length, 42));
                w16(c, 44, ti);
                w16(c, 46, attrI(ln, "service_id"));
                int fav = attrI(ln, "fav");
                c[52] = (byte) (fav >= 1 && fav <= 8 ? FAV_VAL[fav] : 0);
                if (attrI(ln, "ca_type") != 0) c[53] |= 0x10;
                if (attrI(ln, "HD") == 1) w16(c, 54, 1);
                w16(c, 56, attrI(ln, "video"));
                w16(c, 64, attrI(ln, "audio"));
                w16(c, 66, k + 1);       // original line index +1
                w16(c, 68, ti + 1);      // original synthetic TP index +1
                dst.add(c);
            }
        }
        return db;
    }

    static int indexOfSat(HisiDb db, String angel) {
        for (int k = 0; k < db.origSatTag.size(); k++)
            if (db.origSatTag.get(k).equals(angel)) return k;
        // channel references an angle with no sat block: append a synthetic sat
        int k = db.origSatTag.size();
        db.origSatTag.add(angel);
        db.origSatName.add(angel);
        db.origSatLnb.add(9750);
        db.origSatTps.add(new ArrayList<String>());
        byte[] b = new byte[36];
        int a10 = angle10(angel);
        if (a10 < 0) b[0] = 0x10;
        byte[] nm = encode(angel, 20);
        System.arraycopy(nm, 0, b, 4, Math.min(nm.length, 20));
        w32(b, 24, a10 < 0 ? 3600 + a10 : a10);
        w16(b, 28, 9750);
        w16(b, 32, k + 1);
        db.sats.add(b);
        return k;
    }

    static String setAttr(String ln, String k, String v) {
        Matcher m = Pattern.compile("(" + Pattern.quote(k) + "=\")[^\"]*(\")").matcher(ln);
        return m.replaceFirst("$1" + Matcher.quoteReplacement(v) + "$2");
    }

    String satTagFor(int satRecIdx) {
        if (satRecIdx < 0 || satRecIdx >= sats.size()) return "0.0E";
        byte[] b = sats.get(satRecIdx);
        int orig = u16(b, 32) - 1;
        int a10 = (int) u32(b, 24);
        boolean west = (b[0] & 0x10) != 0;
        int signed = west ? a10 - 3600 : a10;
        if (orig >= 0 && orig < origSatTag.size()) {
            // reuse the original tag when the angle was not edited
            if (angle10(origSatTag.get(orig)) == signed) return origSatTag.get(orig);
        }
        return angleStr(signed);
    }

    static boolean nameBytesUnchanged(byte[] rec, int off, int len, String origName) {
        byte[] enc = encode(origName, len);
        for (int i = 0; i < len; i++) {
            byte want = i < enc.length ? enc[i] : 0;
            if (rec[off + i] != want) return false;
        }
        return true;
    }

    boolean satsUnchanged() {
        if (sats.size() != origSatName.size()) return false;
        for (int i = 0; i < sats.size(); i++) {
            byte[] b = sats.get(i);
            if (u16(b, 32) - 1 != i) return false;
            if (!nameBytesUnchanged(b, 4, 20, origSatName.get(i))) return false;
            int a10 = (int) u32(b, 24);
            boolean west = (b[0] & 0x10) != 0;
            if ((west ? a10 - 3600 : a10) != angle10(origSatTag.get(i))) return false;
            int lnb = origSatLnb.get(i);
            if (u16(b, 28) != (lnb == 0 ? 9750 : lnb)) return false;
        }
        return true;
    }

    @Override
    public byte[] write() {
        StringBuilder sb = new StringBuilder((tvOrig.size() + radOrig.size()) * 400 + 65536);
        // head contains everything through </satellite>; emit it without the sat blocks
        for (String ln : head) if (!ln.trim().equals("</satellite>")) sb.append(ln).append('\n');
        if (satsUnchanged()) {
            for (String ln : satSec) sb.append(ln).append('\n');
        } else {
            Set<Integer> used = new HashSet<>();
            for (int i = 0; i < sats.size(); i++) {
                byte[] b = sats.get(i);
                int orig = u16(b, 32) - 1;
                String name = decode(b, 4, 20);
                int lnb = u16(b, 28);
                sb.append("<sat name=\"").append(Uni.esc(name)).append("\" angle=\"").append(satTagFor(i))
                  .append("\" LNB=\"").append(lnb).append("\" LNB2=\"10600\" LNBPower=\"1\" _22kHz=\"2\" DiSeqc=\"9\" selected=\"1\">\n");
                List<String> tps = (orig >= 0 && orig < origSatTps.size() && used.add(orig)) ? origSatTps.get(orig) : null;
                if (tps != null) for (String ln : tps) sb.append(ln).append('\n');
                else {
                    for (byte[] t : this.tps)
                        if (u16(t, 20) == i)
                            sb.append("<TP freq=\"").append(u16(t, 16)).append("\" symbolrate=\"").append(u16(t, 18))
                              .append("\" polar=\"").append(t[24] == 1 ? "H" : "V").append("\" />\n");
                }
                sb.append("</sat>\n");
            }
        }
        sb.append("</satellite>\n");
        for (Object seg : body) {
            if (MARK_TV.equals(seg)) writeChannels(sb, tv, tvOrig);
            else if (MARK_RAD.equals(seg)) writeChannels(sb, radio, radOrig);
            else for (String ln : (List<String>) seg) sb.append(ln).append('\n');
        }
        // split/join semantics: no newline after the very last piece
        if (sb.length() > 0 && sb.charAt(sb.length() - 1) == '\n') sb.setLength(sb.length() - 1);
        String out = sb.toString();
        return out.getBytes(Charset.forName("UTF-8"));
    }

    void writeChannels(StringBuilder sb, List<byte[]> list, List<String> origLines) {
        Set<Integer> used = new HashSet<>();
        for (byte[] b : list) {
            int li = u16(b, 66) - 1;
            String orig = (li >= 0 && li < origLines.size() && used.add(li)) ? origLines.get(li) : null;
            int ti = u16(b, 44);
            byte[] tp = ti >= 0 && ti < tps.size() ? tps.get(ti) : null;
            int favMask = b[52] & 0xff;
            if (orig != null) {
                int origFav = attrI(orig, "fav");
                int origMask = origFav >= 1 && origFav <= 8 ? FAV_VAL[origFav] : 0;
                boolean nameCh = !nameBytesUnchanged(b, 2, 42, attr(orig, "name"));
                boolean tpCh = u16(b, 68) - 1 != ti;
                boolean favCh = favMask != origMask;
                if (!nameCh && !tpCh && !favCh) { sb.append(orig).append('\n'); continue; }
                String ln = orig;
                if (nameCh) ln = setAttr(ln, "name", Uni.esc(decode(b, 2, 42)));
                if (favCh) {
                    int fav = 0;
                    for (int k = 1; k < FAV_VAL.length; k++) if ((favMask & FAV_VAL[k]) != 0) { fav = k; break; }
                    ln = setAttr(ln, "fav", String.valueOf(fav));
                }
                if (tpCh && tp != null) {
                    ln = setAttr(ln, "freq", String.valueOf(u16(tp, 16)));
                    ln = setAttr(ln, "symbolrate", String.valueOf(u16(tp, 18)));
                    ln = setAttr(ln, "polar", tp[24] == 1 ? "H" : "V");
                    int si = u16(tp, 20);
                    ln = setAttr(ln, "angel", satTagFor(si));
                    ln = setAttr(ln, "lnb1", String.valueOf(si >= 0 && si < sats.size() ? u16(sats.get(si), 28) : 9750));
                }
                sb.append(ln).append('\n');
                continue;
            }
            // new channel added in the editor
            int si = tp != null ? u16(tp, 20) : 0;
            sb.append("<channel name=\"").append(Uni.esc(decode(b, 2, 42)))
              .append("\" HD=\"").append((u16(b, 54) & 1) != 0 ? 1 : 0)
              .append("\" locked=\"0\" tuner_id=\"0\" service_id=\"").append(u16(b, 46))
              .append("\" stream_id=\"0\" network_id=\"0\" track=\"0\" ca_type=\"").append((b[53] & 0x10) != 0 ? 1 : 0)
              .append("\" fav=\"").append(favMask == 0 ? 0 : 1)
              .append("\" pmt=\"0\" pcr=\"0\" video=\"").append(u16(b, 56)).append("\" audio=\"").append(u16(b, 64))
              .append("\" audio_type=\"0\" audio_lang=\"\" sub=\"0\" isi=\"0\" lcn=\"0\" video_type=\"0\" iks=\"0\" default_id=\"0\" signal_type=\"0\" angel=\"").append(satTagFor(si))
              .append("\" lnb1=\"").append(si >= 0 && si < sats.size() ? u16(sats.get(si), 28) : 9750)
              .append("\" lnb2=\"10600\" freq=\"").append(tp != null ? u16(tp, 16) : 0)
              .append("\" symbolrate=\"").append(tp != null ? u16(tp, 18) : 0)
              .append("\" polar=\"").append(tp != null && tp[24] == 1 ? "H" : "V").append("\" />\n");
        }
    }
}
