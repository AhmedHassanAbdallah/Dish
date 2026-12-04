package com.ezaza.sunedit;

import java.nio.charset.Charset;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * LG GlobalClone TLL. Two observed shapes are supported:
 * 1. XML DTV ITEM records (older LG clones).
 * 2. XML wrapping an ordered JSON legacybroadcast object (newer LG clones).
 * Unknown XML outside the edited records, and unknown JSON fields, are kept.
 */
public class Tll {
    static final Charset UTF8 = Charset.forName("UTF-8");
    static final Charset UTF16BE = Charset.forName("UTF-16BE");
    static final Pattern ITEM = Pattern.compile("<ITEM>.*?</ITEM>", Pattern.DOTALL);
    static final Pattern TAG_PR = Pattern.compile("<prNum>(-?\\d+)</prNum>");
    static final Pattern TAG_SERVICE = Pattern.compile("<serviceType>(-?\\d+)</serviceType>");
    static final Pattern TAG_INVIS = Pattern.compile("<isInvisable>(-?\\d+)</isInvisable>");

    public static class Channel {
        String raw;
        Chmax.Obj json;
        boolean radio;
        String name = "";
        int number;
        boolean hidden;
    }

    boolean jsonMode;
    String prefix = "", suffix = "";
    Chmax.Obj jsonRoot;
    List<Object> jsonChannels;
    public final List<Channel> channels = new ArrayList<>();
    public final List<Channel> tv = new ArrayList<>();
    public final List<Channel> radio = new ArrayList<>();
    public String model = "LG";

    public static boolean looksLike(byte[] d) {
        if (d == null || d.length < 32) return false;
        String h = new String(d, 0, Math.min(d.length, 4096), UTF8);
        return h.contains("<TLLDATA>") && h.contains("<ModelInfo>");
    }

    public static Tll parse(byte[] data) throws Exception {
        if (!looksLike(data)) throw new Exception("ليس ملف LG TLL معروف");
        String s = new String(data, UTF8);
        Tll t = new Tll();
        t.model = tagValue(s, "ModelName");
        int legacy = s.indexOf("<legacybroadcast>");
        int channel = s.indexOf("<CHANNEL>");
        if (legacy >= 0 && (channel < 0 || legacy > channel)) t.parseJsonShape(s, legacy);
        else t.parseXmlShape(s);
        if (t.channels.isEmpty()) throw new Exception("لا توجد قنوات داخل ملف LG");
        return t;
    }

    void parseXmlShape(String s) throws Exception {
        int channel = s.indexOf("<CHANNEL>");
        int dtv = channel < 0 ? -1 : s.indexOf("<DTV>", channel);
        int end = dtv < 0 ? -1 : s.indexOf("</DTV>", dtv);
        if (dtv < 0 || end < 0) throw new Exception("بنية LG TLL غير مفهومة");
        String section = s.substring(dtv, end);
        Matcher m = ITEM.matcher(section);
        List<int[]> spans = new ArrayList<>();
        while (m.find()) spans.add(new int[]{m.start(), m.end()});
        if (spans.isEmpty()) throw new Exception("لا توجد قنوات داخل ملف LG");
        int first = spans.get(0)[0], last = spans.get(spans.size() - 1)[1];
        for (int i = 0; i < spans.size(); i++) {
            int rawEnd = i + 1 < spans.size() ? spans.get(i + 1)[0] : spans.get(i)[1];
            Channel c = new Channel();
            c.raw = section.substring(spans.get(i)[0], rawEnd);
            c.number = intTag(c.raw, TAG_PR);
            c.radio = (c.number & 0x4000) != 0;
            c.hidden = intTag(c.raw, TAG_INVIS) != 0;
            c.name = readableName(xmlName(c.raw));
            channels.add(c);
        }
        prefix = s.substring(0, dtv + first);
        suffix = s.substring(dtv + last);
        regroup();
    }

    @SuppressWarnings("unchecked")
    void parseJsonShape(String s, int legacy) throws Exception {
        int start = legacy + "<legacybroadcast>".length();
        int end = s.indexOf("</legacybroadcast>", start);
        if (end < 0) throw new Exception("بنية LG TLL غير مفهومة");
        prefix = s.substring(0, start);
        suffix = s.substring(end);
        Object parsed = new Chmax.Json(s.substring(start, end)).value();
        if (!(parsed instanceof Chmax.Obj)) throw new Exception("بنية LG TLL غير مفهومة");
        jsonMode = true;
        jsonRoot = (Chmax.Obj) parsed;
        Object list = jsonRoot.v.get("channelList");
        if (!(list instanceof List)) throw new Exception("لا توجد قنوات داخل ملف LG");
        jsonChannels = (List<Object>) list;
        for (Object x : jsonChannels) {
            if (!(x instanceof Chmax.Obj)) continue;
            Chmax.Obj o = (Chmax.Obj) x;
            Channel c = new Channel();
            c.json = o;
            c.number = o.getInt("majorNumber");
            c.radio = (c.number & 0x4000) != 0;
            c.hidden = boolOf(o.v.get("Invisible"));
            c.name = readableName(o.getString("channelName"));
            channels.add(c);
        }
        regroup();
    }

    void regroup() {
        tv.clear(); radio.clear();
        for (Channel c : channels) (c.radio ? radio : tv).add(c);
    }

    public List<Channel> group(boolean rad) { return rad ? radio : tv; }

    public static String name(Channel c) { return readableName(c.name); }

    static String readableName(String name) {
        String clean = stripNamePadding(name);
        if (!looksByteSwapped(clean)) return clean;
        String decoded = stripNamePadding(lgSwapDecode(clean));
        return looksByteSwapped(decoded) ? clean : decoded;
    }

    static String stripNamePadding(String name) {
        if (name == null) return "";
        int end = name.length();
        while (end > 0 && name.charAt(end - 1) == 0) end--;
        return name.substring(0, end).trim();
    }

    static boolean looksByteSwapped(String name) {
        if (name == null || name.isEmpty()) return false;
        int wide = 0;
        for (int i = 0; i < name.length(); i++) if (name.charAt(i) >= 0x2E00) wide++;
        return wide * 2 >= name.length();
    }

    public static boolean hidden(Channel c) { return c.hidden; }

    public static void setName(Channel c, String name) {
        name = stripNamePadding(name);
        c.name = name;
        if (c.json != null) {
            c.json.set("channelName", name);
            c.json.set("chNameBase64", base64(pad32(utf8(name))));
            return;
        }
        c.raw = setXmlName(c.raw, name);
    }

    public static void setHidden(Channel c, boolean hidden) {
        c.hidden = hidden;
        if (c.json != null) c.json.set("Invisible", hidden);
        else c.raw = replaceIntTag(c.raw, TAG_INVIS, "<isInvisable>" + (hidden ? 1 : 0) + "</isInvisable>");
    }

    public void move(Channel c, int pos) {
        List<Channel> g = group(c.radio);
        int old = g.indexOf(c);
        if (old < 0) return;
        if (pos < 0) pos = 0;
        if (pos >= g.size()) pos = g.size() - 1;
        if (old == pos) return;
        g.remove(old);
        g.add(pos, c);
        syncGroups();
        renumber();
    }

    public void delete(Collection<Channel> victims) {
        Set<Channel> gone = Collections.newSetFromMap(new IdentityHashMap<Channel, Boolean>());
        gone.addAll(victims);
        for (Iterator<Channel> it = channels.iterator(); it.hasNext();) if (gone.contains(it.next())) it.remove();
        for (Iterator<Channel> it = tv.iterator(); it.hasNext();) if (gone.contains(it.next())) it.remove();
        for (Iterator<Channel> it = radio.iterator(); it.hasNext();) if (gone.contains(it.next())) it.remove();
        if (jsonMode) for (Iterator<Object> it = jsonChannels.iterator(); it.hasNext();) {
            Object x = it.next();
            for (Channel c : victims) if (x == c.json) { it.remove(); break; }
        }
        syncGroups();
        renumber();
    }

    void syncGroups() {
        channels.clear();
        channels.addAll(tv);
        channels.addAll(radio);
        if (!jsonMode) return;
        jsonChannels.clear();
        for (Channel c : tv) jsonChannels.add(c.json);
        for (Channel c : radio) jsonChannels.add(c.json);
    }

    void renumber() {
        renumberGroup(tv);
        renumberGroup(radio);
    }

    void renumberGroup(List<Channel> g) {
        if (g.isEmpty()) return;
        int base = g.get(0).number & 0x3fff;
        if (base <= 0) base = 1;
        for (int i = 0; i < g.size(); i++) setNumber(g.get(i), (g.get(i).radio ? 0x4000 : 0) + base + i);
    }

    static void setNumber(Channel c, int n) {
        c.number = n;
        if (c.json != null) c.json.set("majorNumber", (long) n);
        else c.raw = replaceIntTag(c.raw, TAG_PR, "<prNum>" + n + "</prNum>");
    }

    public byte[] write() {
        if (jsonMode) {
            StringBuilder body = new StringBuilder(prefix.length() + suffix.length() + 2_000_000);
            Chmax.writeValue(body, jsonRoot);
            return (prefix + body + suffix).getBytes(UTF8);
        }
        StringBuilder out = new StringBuilder(prefix.length() + suffix.length() + 2_000_000);
        out.append(prefix);
        for (Channel c : channels) out.append(c.raw);
        out.append(suffix);
        return out.toString().getBytes(UTF8);
    }

    public String describe() {
        return model + " • تلفزيون " + tv.size() + " • راديو " + radio.size();
    }

    static String tagValue(String s, String tag) {
        Matcher m = Pattern.compile("<" + tag + "[^>]*>(.*?)</" + tag + ">", Pattern.DOTALL).matcher(s);
        return m.find() ? unescapeXml(m.group(1).trim()) : "LG";
    }

    static int intTag(String raw, Pattern p) {
        Matcher m = p.matcher(raw);
        if (!m.find()) return 0;
        try { return Integer.parseInt(m.group(1)); } catch (Exception e) { return 0; }
    }

    static String replaceIntTag(String raw, Pattern p, String replacement) {
        Matcher m = p.matcher(raw);
        return m.find() ? m.replaceFirst(Matcher.quoteReplacement(replacement)) : raw;
    }

    static String xmlName(String raw) {
        Matcher hex = Pattern.compile("<hexVchName[^>]*>(.*?)</hexVchName>", Pattern.DOTALL).matcher(raw);
        Matcher name = Pattern.compile("<vchName[^>]*>(.*?)</vchName>", Pattern.DOTALL).matcher(raw);
        if (!name.find()) return "";
        String value = unescapeXml(name.group(1));
        return hex.find() ? value : lgSwapDecode(value);
    }

    static String setXmlName(String raw, String name) {
        Matcher hex = Pattern.compile("(<hexVchName[^>]*>)(.*?)(</hexVchName>)", Pattern.DOTALL).matcher(raw);
        if (hex.find()) {
            byte[] b = utf8(name);
            raw = hex.replaceFirst(Matcher.quoteReplacement(hex.group(1) + hex(b) + hex.group(3)));
            raw = replaceTag(raw, "notConvertedLengthOfVchName", String.valueOf(b.length));
            raw = replaceTag(raw, "lengthOfVchName", String.valueOf(b.length));
            return replaceTag(raw, "vchName", escapeXml(name));
        }
        byte[] nameBytes = lgNameBytes(name);
        String encoded = lgSwapEncode(nameBytes);
        raw = replaceTag(raw, "vchName", escapeXml(encoded));
        return replaceTag(raw, "lengthOfVchName", String.valueOf(nameBytes.length));
    }

    static String replaceTag(String raw, String tag, String value) {
        Matcher m = Pattern.compile("(<" + tag + "[^>]*>)(.*?)(</" + tag + ">)", Pattern.DOTALL).matcher(raw);
        return m.find() ? m.replaceFirst(Matcher.quoteReplacement(m.group(1) + value + m.group(3))) : raw;
    }

    static String escapeXml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    static String unescapeXml(String s) {
        return s.replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&");
    }

    static String lgSwapDecode(String encoded) {
        byte[] b = encoded.getBytes(UTF16BE);
        swap(b);
        String utf16 = new String(b, UTF16BE);
        if (!looksByteSwapped(utf16)) return utf16;
        try {
            String packed = java.nio.charset.Charset.forName("UTF-8").newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT).onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(b)).toString();
            if (!looksByteSwapped(packed)) return packed;
        } catch (Exception ignored) { }
        try {
            String legacy = new String(b, Charset.forName("windows-1256"));
            if (!looksByteSwapped(legacy)) return legacy;
        } catch (Exception ignored) { }
        return utf16;
    }

    static byte[] lgNameBytes(String name) {
        for (int i = 0; i < name.length(); i++) if (name.charAt(i) > 0x7F) return utf16be(name);
        return name.getBytes(Charset.forName("US-ASCII"));
    }

    static String lgSwapEncode(byte[] b) {
        byte[] copy = new byte[(b.length + 1) & ~1];
        System.arraycopy(b, 0, copy, 0, b.length);
        swap(copy);
        return new String(copy, UTF16BE);
    }

    static String swapDecode(String encoded) {
        if (encoded == null) return "";
        byte[] b = encoded.getBytes(UTF16BE);
        swap(b);
        return new String(b, UTF16BE);
    }

    static String swapEncode(String name) {
        byte[] b = name.getBytes(UTF16BE);
        swap(b);
        return new String(b, UTF16BE);
    }

    static void swap(byte[] b) {
        for (int i = 0; i + 1 < b.length; i += 2) { byte x = b[i]; b[i] = b[i + 1]; b[i + 1] = x; }
    }

    static byte[] utf8(String s) { return s.getBytes(UTF8); }
    static byte[] utf16be(String s) { return s.getBytes(UTF16BE); }

    static byte[] pad32(byte[] in) {
        byte[] out = new byte[32];
        int n = Math.min(in.length, 32);
        while (n > 0 && (in[n - 1] & 0xC0) == 0x80) n--; // never split a UTF-8 character
        System.arraycopy(in, 0, out, 0, n);
        return out;
    }

    static boolean boolOf(Object x) { return x instanceof Boolean ? (Boolean) x : "1".equals(String.valueOf(x)); }

    static String hex(byte[] b) {
        char[] h = "0123456789ABCDEF".toCharArray();
        StringBuilder out = new StringBuilder(b.length * 2);
        for (byte x : b) { out.append(h[(x >> 4) & 15]); out.append(h[x & 15]); }
        return out.toString();
    }

    static String base64(byte[] d) {
        char[] t = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();
        StringBuilder out = new StringBuilder((d.length + 2) / 3 * 4);
        for (int i = 0; i < d.length; i += 3) {
            int a = d[i] & 255, b = i + 1 < d.length ? d[i + 1] & 255 : 0, c = i + 2 < d.length ? d[i + 2] & 255 : 0;
            out.append(t[a >> 2]); out.append(t[((a & 3) << 4) | (b >> 4)]);
            out.append(i + 1 < d.length ? t[((b & 15) << 2) | (c >> 6)] : '=');
            out.append(i + 2 < d.length ? t[c & 63] : '=');
        }
        return out.toString();
    }
}
