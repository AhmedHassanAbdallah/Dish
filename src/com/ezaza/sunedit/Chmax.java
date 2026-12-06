package com.ezaza.sunedit;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.util.*;

/** CHMax .chl files: a stream of compact JSON objects. Unknown fields and object order are preserved. */
public class Chmax {
    public static class Obj {
        public final LinkedHashMap<String, Object> v = new LinkedHashMap<>();
        public String getString(String k) { Object x = v.get(k); return x == null ? "" : String.valueOf(x); }
        public int getInt(String k) { Object x = v.get(k); return x instanceof Number ? ((Number) x).intValue() : 0; }
        public void set(String k, Object x) { v.put(k, x); }
    }

    public final List<Obj> objects = new ArrayList<>();
    public Obj index;
    public final List<Obj> sats = new ArrayList<>(), tps = new ArrayList<>(), favs = new ArrayList<>(), tv = new ArrayList<>(), radio = new ArrayList<>();
    byte[] orig;
    boolean dirty;
    long ohTP, ohChTV, ohCHRadio;
    int tv0, radio0, tp0;

    public static boolean looksLike(byte[] d) {
        if (d == null || d.length < 24 || d[0] != '{') return false;
        // the index object may list its keys in any order, so look for the fields instead of the exact prefix
        String h = new String(d, 0, Math.min(d.length, 256), Charset.forName("UTF-8"));
        return h.startsWith("{") && h.contains("\"Type\":\"index\"") && h.contains("\"ChTV\"") && h.contains("\"CHRadio\"");
    }

    public static Chmax parse(byte[] data) throws Exception {
        if (!looksLike(data)) throw new Exception("ليس ملف CHMax معروف");
        String s = new String(data, Charset.forName("UTF-8"));
        Json p = new Json(s);
        Chmax c = new Chmax();
        while (p.skipWs()) {
            Object x = p.value();
            if (!(x instanceof Obj)) throw new Exception("بنية CHMax غير مفهومة");
            Obj o = (Obj) x;
            c.objects.add(o);
            String t = o.getString("Type");
            if ("index".equals(t)) c.index = o;
            else if ("sat".equals(t)) c.sats.add(o);
            else if ("tp".equals(t)) c.tps.add(o);
            else if ("fav".equals(t)) c.favs.add(o);
            else if ("ch".equals(t)) {
                if ("Radio".equals(o.getString("TVType"))) c.radio.add(o); else c.tv.add(o);
            }
        }
        if (c.index == null || c.sats.isEmpty() || c.tv.isEmpty()) throw new Exception("ملف CHMax ناقص");
        c.orig = data;
        c.ohTP = c.index.getInt("TP"); c.ohChTV = c.index.getInt("ChTV"); c.ohCHRadio = c.index.getInt("CHRadio");
        c.tv0 = c.tv.size(); c.radio0 = c.radio.size(); c.tp0 = c.tps.size();
        return c;
    }

    public byte[] write() {
        if (!dirty && orig != null) return orig;
        reindex();
        updateHeader();
        return writeRaw();
    }

    byte[] writeRaw() {
        StringBuilder sb = new StringBuilder(objects.size() * 250);
        for (Obj o : objects) writeValue(sb, o);
        return sb.toString().getBytes(Charset.forName("UTF-8"));
    }

    void updateHeader() {
        index.set("Sat", (long) sats.size());
        index.set("FAV", (long) favs.size());
        // Observed convention in real files: ChTV/CHRadio hold 2x the channel count; keep the original value when a count is unchanged.
        index.set("TP", tps.size() == tp0 ? ohTP : (long) tps.size());
        index.set("ChTV", tv.size() == tv0 ? ohChTV : (long) tv.size() * 2);
        index.set("CHRadio", radio.size() == radio0 ? ohCHRadio : (long) radio.size() * 2);
    }

    public void reindex() {
        for (int i = 0; i < tv.size(); i++) tv.get(i).set("Index", (long) i);
        for (int i = 0; i < radio.size(); i++) radio.get(i).set("Index", (long) i);
    }

    public static String name(Obj c) { return c.getString("Name"); }
    public void setName(Obj c, String name) { c.set("Name", name); dirty = true; }
    public static String key(Obj c) { return c.getInt("TPIndex") + "-" + c.getInt("SID"); }
    public boolean isRadio(Obj c) { return "Radio".equals(c.getString("TVType")); }

    public Obj tpOf(Obj c) {
        int k = c.getInt("TPIndex");
        for (Obj t : tps) if (t.getInt("Index") == k) return t;
        return null;
    }

    public Obj satOfTp(Obj t) {
        if (t == null) return null;
        int k = t.getInt("SatIndex");
        for (Obj s : sats) if (s.getInt("Index") == k) return s;
        return null;
    }

    public String satOf(Obj c) { Obj s = satOfTp(tpOf(c)); return s == null ? "؟" : s.getString("Name"); }
    public String tpText(Obj c) {
        Obj t = tpOf(c);
        if (t == null) return "";
        return t.getInt("Freq") + " " + t.getString("Pol") + " " + t.getInt("SR");
    }

    public String favName(Obj c) {
        String k = key(c);
        for (Obj f : favs) if (favList(f, isRadio(c)).contains(k)) return f.getString("Name");
        return "بدون";
    }

    public void setFav(Obj c, int favIndex) {
        String k = key(c);
        for (Obj f : favs) {
            favList(f, true).remove(k);
            favList(f, false).remove(k);
        }
        if (favIndex >= 0 && favIndex < favs.size()) favList(favs.get(favIndex), isRadio(c)).add(k);
        dirty = true;
    }

    @SuppressWarnings("unchecked")
    static List<Object> favList(Obj f, boolean radio) {
        Object x = f.v.get(radio ? "RadioChs" : "TVChs");
        if (x instanceof List) return (List<Object>) x;
        List<Object> n = new ArrayList<>();
        f.set(radio ? "RadioChs" : "TVChs", n);
        return n;
    }

    public void delete(Collection<Obj> victims) {
        Set<Obj> gone = Collections.newSetFromMap(new IdentityHashMap<Obj, Boolean>());
        gone.addAll(victims);
        Set<String> keys = new HashSet<>();
        for (Obj c : gone) keys.add(key(c));
        removeObjects(objects, gone);
        removeObjects(tv, gone);
        removeObjects(radio, gone);
        for (Obj f : favs) {
            removeKeys(favList(f, true), keys);
            removeKeys(favList(f, false), keys);
        }
        if (!gone.isEmpty()) dirty = true;
    }

    static void removeObjects(List<Obj> list, Set<Obj> gone) {
        for (Iterator<Obj> it = list.iterator(); it.hasNext();) if (gone.contains(it.next())) it.remove();
    }

    static void removeKeys(List<Object> list, Set<String> gone) {
        for (Iterator<Object> it = list.iterator(); it.hasNext();) if (gone.contains(String.valueOf(it.next()))) it.remove();
    }

    public void move(Obj c, int pos) {
        boolean rad = isRadio(c);
        List<Obj> group = rad ? radio : tv;
        int old = group.indexOf(c);
        if (old < 0) return;
        if (pos < 0) pos = 0;
        if (pos >= group.size()) pos = group.size() - 1;
        if (old == pos) return;
        group.remove(old);
        group.add(pos, c);
        objects.remove(c);
        int insertAt = objects.size();
        int seen = 0;
        for (int i = 0; i < objects.size(); i++) {
            Obj x = objects.get(i);
            if (!"ch".equals(x.getString("Type")) || isRadio(x) != rad) continue;
            if (seen == pos) { insertAt = i; break; }
            seen++;
        }
        objects.add(insertAt, c);
        dirty = true;
    }

    static class Json {
        final String s; int p;
        Json(String s) { this.s = s; }
        boolean skipWs() { while (p < s.length() && Character.isWhitespace(s.charAt(p))) p++; return p < s.length(); }
        Object value() throws Exception {
            if (!skipWs()) throw new Exception("نهاية مفاجئة");
            char c = s.charAt(p);
            if (c == '{') return object();
            if (c == '[') return array();
            if (c == '"') return string();
            if (c == 't') { need("true"); return Boolean.TRUE; }
            if (c == 'f') { need("false"); return Boolean.FALSE; }
            if (c == 'n') { need("null"); return null; }
            return number();
        }
        void need(String x) throws Exception { if (!s.startsWith(x, p)) throw new Exception("JSON غير صالح"); p += x.length(); }
        Obj object() throws Exception {
            p++; Obj o = new Obj(); skipWs();
            if (p < s.length() && s.charAt(p) == '}') { p++; return o; }
            while (true) {
                skipWs(); String k = string(); skipWs();
                if (p >= s.length() || s.charAt(p) != ':') throw new Exception("JSON غير صالح");
                p++; o.v.put(k, value()); skipWs();
                if (p < s.length() && s.charAt(p) == ',') { p++; continue; }
                if (p < s.length() && s.charAt(p) == '}') { p++; return o; }
                throw new Exception("JSON غير صالح");
            }
        }
        List<Object> array() throws Exception {
            p++; List<Object> a = new ArrayList<>(); skipWs();
            if (p < s.length() && s.charAt(p) == ']') { p++; return a; }
            while (true) {
                a.add(value()); skipWs();
                if (p < s.length() && s.charAt(p) == ',') { p++; continue; }
                if (p < s.length() && s.charAt(p) == ']') { p++; return a; }
                throw new Exception("JSON غير صالح");
            }
        }
        String string() throws Exception {
            if (p >= s.length() || s.charAt(p) != '"') throw new Exception("JSON غير صالح");
            p++; StringBuilder b = new StringBuilder();
            while (p < s.length()) {
                char c = s.charAt(p++);
                if (c == '"') return b.toString();
                if (c != '\\') { b.append(c); continue; }
                if (p >= s.length()) break;
                char e = s.charAt(p++);
                if (e == '"' || e == '\\' || e == '/') b.append(e);
                else if (e == 'b') b.append('\b'); else if (e == 'f') b.append('\f'); else if (e == 'n') b.append('\n'); else if (e == 'r') b.append('\r'); else if (e == 't') b.append('\t');
                else if (e == 'u') { if (p + 4 > s.length()) throw new Exception("JSON غير صالح"); b.append((char) Integer.parseInt(s.substring(p, p + 4), 16)); p += 4; }
                else throw new Exception("JSON غير صالح");
            }
            throw new Exception("JSON غير صالح");
        }
        Number number() throws Exception {
            int st = p;
            if (p < s.length() && s.charAt(p) == '-') p++;
            while (p < s.length() && Character.isDigit(s.charAt(p))) p++;
            boolean dbl = false;
            if (p < s.length() && s.charAt(p) == '.') { dbl = true; p++; while (p < s.length() && Character.isDigit(s.charAt(p))) p++; }
            if (p < s.length() && (s.charAt(p) == 'e' || s.charAt(p) == 'E')) { dbl = true; p++; if (p < s.length() && (s.charAt(p) == '+' || s.charAt(p) == '-')) p++; while (p < s.length() && Character.isDigit(s.charAt(p))) p++; }
            String x = s.substring(st, p);
            return dbl ? (Number) Double.valueOf(x) : (Number) Long.valueOf(x);
        }
    }

    static void writeValue(StringBuilder sb, Object x) {
        if (x == null) sb.append("null");
        else if (x instanceof Obj) {
            Obj o = (Obj) x; sb.append('{'); boolean first = true;
            for (Map.Entry<String, Object> e : o.v.entrySet()) {
                if (!first) sb.append(','); first = false;
                writeString(sb, e.getKey()); sb.append(':'); writeValue(sb, e.getValue());
            }
            sb.append('}');
        } else if (x instanceof List) {
            sb.append('['); boolean first = true;
            for (Object y : (List<?>) x) { if (!first) sb.append(','); first = false; writeValue(sb, y); }
            sb.append(']');
        } else if (x instanceof String) writeString(sb, (String) x);
        else if (x instanceof Boolean || x instanceof Number) sb.append(String.valueOf(x));
        else writeString(sb, String.valueOf(x));
    }

    static void writeString(StringBuilder sb, String s) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') sb.append('\\').append(c);
            else if (c == '\b') sb.append("\\b"); else if (c == '\f') sb.append("\\f"); else if (c == '\n') sb.append("\\n"); else if (c == '\r') sb.append("\\r"); else if (c == '\t') sb.append("\\t");
            else if (c < 0x20) sb.append(String.format(Locale.US, "\\u%04x", (int) c));
            else sb.append(c);
        }
        sb.append('"');
    }
}
