package com.ezaza.sunedit;

import java.util.*;

/**
 * Montage channel files ("مونتاج"). Two known families:
 *  - magic 34 78 56 12: channel = adjacent pair of 48-byte records (name rec subtype 04, then data rec subtype 08), records end with 0x5A.
 *  - magic 2a 5e 5f 5e: channel = one 112-byte record, name UTF-16LE at +0x44, 0x5A at +0x6F.
 * Names are UTF-16LE. Empty space is 0xFF. No checksum found (receiver test pending).
 * Editing never touches the original bytes: write() rebuilds from the original with per-slot patches,
 * so an unchanged save is byte-identical.
 */
public class Montage {

    public static class Ch {
        public int unit = -1;      // index into units
        public String name = "";
    }

    static class Unit {
        int start, len;     // slot range in file
        int nameOff;        // absolute offset of UTF-16LE name
        int nameMax;        // max name bytes (multiple of 2)
        byte[] bytes;       // current (possibly patched) unit bytes
        boolean deleted;
    }

    public byte[] raw;
    public int family;                      // 1 = 0x12345678, 2 = *^_^
    public final List<Unit> units = new ArrayList<>();   // physical slots, file order
    public final List<Ch> tv = new ArrayList<>();        // logical channels, current order
    public final List<Ch> radio = new ArrayList<>();     // second table when present (guess, receiver test pending)

    public static boolean looksLike(byte[] d) {
        if (d == null || d.length < 8192) return false;
        boolean a = d[0] == 0x34 && d[1] == 0x78 && d[2] == 0x56 && d[3] == 0x12;
        boolean b = d[0] == 0x2a && d[1] == 0x5e && d[2] == 0x5f && d[3] == 0x5e;
        return a || b;
    }

    public static Montage parse(byte[] d) throws Exception {
        if (!looksLike(d)) throw new Exception("ليس ملف مونتاج معروف");
        Montage m = new Montage();
        m.raw = d;
        m.family = (d[0] == 0x34) ? 1 : 2;
        if (m.family == 1) m.parseA(); else m.parseB();
        if (m.tv.isEmpty()) throw new Exception("لا توجد قنوات مفهومة في الملف");
        return m;
    }

    /** family 0x12345678: 128B unit = name rec 48B [id:2][00][04][UTF-16LE name <=42B][5A at +0x2F] + data rec 80B [id:2][01][08][fields]. */
    void parseA() {
        List<Unit> all = new ArrayList<>();
        int i = 0x20;
        while (i + 128 <= raw.length) {
            if (isAUnit(i)) {
                Unit u = new Unit();
                u.start = i; u.len = 128; u.nameOff = i + 4; u.nameMax = 42;
                u.bytes = Arrays.copyOfRange(raw, i, i + 128);
                all.add(u);
                i += 128;
            } else i += 16;
        }
        finishTables(cluster(all));
    }

    /** split units into tables at large gaps (channels sit in bursts separated by 112B records). */
    static List<List<Unit>> cluster(List<Unit> all) {
        List<List<Unit>> tables = new ArrayList<>();
        List<Unit> cur = new ArrayList<>();
        int last = -100000;
        for (Unit u : all) {
            if (u.start - last > 8192 && cur.size() >= 20) { tables.add(cur); cur = new ArrayList<>(); }
            else if (u.start - last > 8192 && !cur.isEmpty()) cur = new ArrayList<>();
            cur.add(u);
            last = u.start;
        }
        if (cur.size() >= 20) tables.add(cur);
        return tables;
    }

    boolean isAUnit(int i) {
        if (i + 128 > raw.length) return false;
        if (raw[i + 2] != 0 || raw[i + 3] != 4) return false;
        if (raw[i + 0x2F] != 0x5A) return false;
        if (raw[i + 0x32] != 1 || (raw[i + 0x33] != 7 && raw[i + 0x33] != 8)) return false;
        int nl = nameLen(raw, i + 4, 42);
        return nl >= 4 && nameOk(raw, i + 4, nl);
    }

    /** family *^_^: 112B records with 0x5A at +0x6F and UTF-16LE name at +0x44. */
    void parseB() {
        List<Unit> all = new ArrayList<>();
        int i = 0x20;
        while (i + 112 <= raw.length) {
            int nl = nameLen(raw, i + 0x44, 42);
            if (raw[i + 0x6F] == 0x5A && raw[i + 0x42] == 0 && raw[i + 0x43] == 8 && nl >= 4 && nameOk(raw, i + 0x44, nl)) {
                Unit u = new Unit();
                u.start = i; u.len = 112; u.nameOff = i + 0x44; u.nameMax = 42;
                u.bytes = Arrays.copyOfRange(raw, i, i + 112);
                all.add(u);
                i += 112;
            } else i += 16;
        }
        finishTables(cluster(all));
    }

    void finishTables(List<List<Unit>> tables) {
        // biggest table = TV, second = radio (best guess; needs receiver confirmation)
        tables.sort((x, y) -> y.size() - x.size());
        for (int t = 0; t < tables.size() && t < 2; t++) {
            List<Unit> tab = tables.get(t);
            int base = units.size();
            units.addAll(tab);
            List<Ch> dst = t == 0 ? tv : radio;
            for (int k = 0; k < tab.size(); k++) {
                Ch c = new Ch();
                c.unit = base + k;
                c.name = name(this, c);
                dst.add(c);
            }
        }
    }

    /** length in bytes of the UTF-16LE name at off (stops at 0 or non-printable), capped. */
    static int nameLen(byte[] d, int off, int max) {
        int n = 0;
        while (n + 1 < max && off + n + 1 < d.length) {
            int ch = (d[off + n] & 0xFF) | ((d[off + n + 1] & 0xFF) << 8);
            if (ch == 0 || ch == 0xFFFF) break;
            if (ch < 0x20 || ch >= 0xFFFD) break;
            n += 2;
        }
        return n;
    }

    /** name must contain at least one real letter (Arabic or Latin), not only digits/punct. */
    static boolean nameOk(byte[] d, int off, int n) {
        for (int k = 0; k + 1 < n; k += 2) {
            int ch = (d[off + k] & 0xFF) | ((d[off + k + 1] & 0xFF) << 8);
            if ((ch >= 0x0600 && ch <= 0x06FF) || (ch >= 'A' && ch <= 'Z') || (ch >= 'a' && ch <= 'z')) return true;
        }
        return false;
    }

    public static String name(Montage m, Ch c) {
        Unit u = m.units.get(c.unit);
        int n = nameLen(u.bytes, u.nameOff - u.start, u.nameMax);
        StringBuilder sb = new StringBuilder();
        for (int k = 0; k < n; k += 2) {
            int ch = (u.bytes[u.nameOff - u.start + k] & 0xFF) | ((u.bytes[u.nameOff - u.start + k + 1] & 0xFF) << 8);
            sb.append((char) ch);
        }
        return sb.toString().trim();
    }

    public static void setName(Montage m, Ch c, String name) {
        Unit u = m.units.get(c.unit);
        int off = u.nameOff - u.start;
        Arrays.fill(u.bytes, off, off + u.nameMax, (byte) 0);
        byte[] nb;
        try { nb = name.getBytes("UTF-16LE"); }
        catch (Exception e) { return; }
        int n = Math.min(nb.length, u.nameMax);
        n -= n % 2;
        System.arraycopy(nb, 0, u.bytes, off, n);
    }

    public void move(Ch c, int pos) {
        List<Ch> group = tv.contains(c) ? tv : radio;
        int old = group.indexOf(c);
        if (old < 0) return;
        if (pos < 0) pos = 0;
        if (pos >= group.size()) pos = group.size() - 1;
        if (old == pos) return;
        group.remove(old);
        group.add(pos, c);
    }

    public void delete(Collection<Ch> victims) {
        for (Ch c : victims) units.get(c.unit).deleted = true;
    }

    /** Rebuild file: original bytes with units re-arranged/patched inside their table region. No edits => byte-identical. */
    public byte[] write() {
        byte[] out = raw.clone();
        writeGroup(out, tv);
        writeGroup(out, radio);
        return out;
    }

    void writeGroup(byte[] out, List<Ch> group) {
        if (group.isEmpty()) return;
        // slots = this table's units in file order
        List<Unit> slots = new ArrayList<>();
        for (Ch c : group) slots.add(units.get(c.unit));
        slots.sort((x, y) -> x.start - y.start);
        for (int k = 0; k < group.size(); k++) {
            Unit slot = slots.get(k);
            Unit src = units.get(group.get(k).unit);
            if (src.deleted) Arrays.fill(out, slot.start, slot.start + slot.len, (byte) 0xFF);
            else System.arraycopy(src.bytes, 0, out, slot.start, slot.len);
        }
    }
}
