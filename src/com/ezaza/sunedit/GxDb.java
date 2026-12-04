package com.ezaza.sunedit;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.util.*;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * GX (CDX / GXDatabase) presented to the full editor as a synthetic Db.
 * Only the channel list (names, order, tv/radio split) and the satellite table
 * (display) are mapped; TP and favorite data are not mapped yet.
 * Each synthetic channel record carries the original body slot index (+1) at @66.
 * write() rebuilds the decompressed body: unchanged channel records are copied
 * verbatim, renames splice new name bytes in place (length byte updated),
 * deletions drop records, and the header counts/sizes are fixed before
 * recompression. Receiver acceptance of length-changing renames is unverified.
 */
public class GxDb extends Db {
    byte[] hdr = new byte[64];
    byte[] body;
    int[] recStart, recEnd, nameStart, nameEnd, selVal;
    boolean[] hasSelector;
    boolean wide, legacy;
    String[] origNames;

    static final Charset LATIN = Charset.forName("ISO-8859-1");
    static final Charset AR = Charset.forName("windows-1256");

    public static GxDb parse(byte[] raw) throws Exception {
        if (raw.length < 66 || !Detect.prefix(raw, "CDX\0")) throw new Exception("ليس ملف جي إكس المعروف");
        String h = new String(raw, 4, 20, LATIN);
        boolean wide = h.startsWith("GXDatabaseV66.05.sdx") && u16(raw, 44) == 432 && u16(raw, 46) == 496 && u16(raw, 50) == 16;
        boolean compact = h.startsWith("GXDatabaseV66.05.sdx") && u16(raw, 44) == 424 && u16(raw, 46) == 420 && u16(raw, 50) == 8;
        boolean legacy = h.startsWith("GXDatabaseV1.00.sdx") && u16(raw, 44) == 420 && u16(raw, 46) == 416;
        if (!wide && !compact && !legacy) throw new Exception("هذه النسخة من جي إكس لم تدعم بعد");
        int nameOffset = wide ? 42 : legacy ? 36 : 35;
        int nt = u16(raw, 36), nr = u16(raw, 38);
        if (nt + nr == 0 || nt + nr > 20000) throw new Exception("عدد قنوات غير معروف");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InflaterInputStream in = new InflaterInputStream(new java.io.ByteArrayInputStream(raw, 64, raw.length - 64))) {
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) != -1) { out.write(buf, 0, n); if (out.size() > 10000000) throw new Exception("الملف كبير جداً"); }
        }
        byte[] d = out.toByteArray();
        if (d.length + (wide ? 24 : 0) != u32(raw, 28)) throw new Exception("حجم الملف لا يطابق بياناته");
        List<Integer> starts = new ArrayList<>();
        for (int p = 0; p + 4 < d.length; p++) if (d[p] == 0x55 && d[p + 1] == 0x55 && d[p + 2] == 0 && d[p + 3] == 0) starts.add(p);
        if (starts.size() != nt + nr) throw new Exception("بنية مختلفة؛ لن نخمن أسماء القنوات");

        GxDb g = new GxDb();
        g.wide = wide; g.legacy = legacy;
        System.arraycopy(raw, 0, g.hdr, 0, 64);
        g.body = d;
        int n = starts.size();
        g.recStart = new int[n]; g.recEnd = new int[n];
        g.nameStart = new int[n]; g.nameEnd = new int[n];
        g.hasSelector = new boolean[n];
        g.selVal = new int[n];
        g.origNames = new String[n];
        g.rec = 92; g.radRec = 92; g.satSz = 36; g.tpSz = 36;
        for (int i = 0; i < n; i++) {
            int p = starts.get(i), length = u8(d, p + 4);
            int bound = i + 1 < n ? starts.get(i + 1) : d.length;
            // selector byte 01/06, or a printable first name char meaning no selector byte at all
            int sel0 = u8(d, p + nameOffset);
            boolean sel = !(sel0 >= 32 && sel0 < 127);
            int ns, end;
            if (legacy) {
                // GxNames semantics, unchanged; rename is refused for legacy on write
                ns = p + nameOffset + 1; end = p + nameOffset + 1 + length - 1;
                if (!sel) { ns--; end++; }
            } else {
                // wide/compact: length byte covers name + filler when a selector is present, name only
                // otherwise; the filler byte itself can be missing when the next record follows directly.
                ns = sel ? p + nameOffset + 1 : p + nameOffset;
                end = Math.min(ns + length, bound);
            }
            if (length < 1 || length > 80 || ns >= bound || ns >= d.length) throw new Exception("اسم غير معروف البنية");
            // selector 01 = Latin; 06/07 = windows-1256 Arabic; rarer values (09 seen) decode as 1256 too
            // and are only renormalized (to 01/06) if the user renames that channel.
            // name ends at the first non-printable byte; the remaining slot byte is filler (00/07 seen)
            int e = ns; while (e < end && u8(d, e) >= 32) e++;
            String name = new String(d, ns, e - ns, sel && sel0 != 1 ? AR : LATIN);
            g.recStart[i] = p; g.recEnd[i] = bound;
            g.nameStart[i] = ns; g.nameEnd[i] = end;
            g.hasSelector[i] = sel;
            g.selVal[i] = sel ? sel0 : 1;
            g.origNames[i] = name;
            byte[] b = new byte[92];
            b[1] = (byte) (i < nt ? 1 : 2);
            byte[] nm = encode(name, 42);
            System.arraycopy(nm, 0, b, 2, nm.length);
            w16(b, 66, i + 1);
            (i < nt ? g.tv : g.radio).add(b);
        }
        // satellite table (display only): 28-byte records, marker 16 26 68 29 at +16
        int p = 0;
        while (p + 28 <= d.length && d[p + 16] == 0x16 && d[p + 17] == 0x26 && d[p + 18] == 0x68 && d[p + 19] == 0x29) {
            byte[] s = new byte[36];
            int e = p; while (e < p + 9 && d[e] != 0) e++;
            byte[] nm = encode(new String(d, p, e - p, LATIN), 20);
            System.arraycopy(nm, 0, s, 4, nm.length);
            long ang = u16(d, p + 20);
            String pos = new String(d, p + 8, 4, LATIN).toLowerCase(Locale.US);
            boolean west = pos.contains("w");
            if (west && ang < 1800) { /* keep as is */ }
            w32(s, 24, ang);
            s[0] = (byte) (west ? 0x10 : 0);
            w16(s, 28, 9750); w16(s, 30, 10600);
            g.sats.add(s);
            p += 28;
        }
        return g;
    }

    @Override
    public byte[] write() {
        try {
            boolean[] used = new boolean[recStart.length];
            ByteArrayOutputStream nb = new ByteArrayOutputStream(body.length);
            nb.write(body, 0, recStart[0]);
            writeList(nb, tv, used);
            writeList(nb, radio, used);
            nb.write(body, recEnd[recEnd.length - 1], body.length - recEnd[recEnd.length - 1]);
            byte[] newBody = nb.toByteArray();

            ByteArrayOutputStream z = new ByteArrayOutputStream();
            try (DeflaterOutputStream dz = new DeflaterOutputStream(z, new Deflater(6))) { dz.write(newBody); }
            byte[] compressed = z.toByteArray();
            byte[] result = Arrays.copyOf(hdr, 64 + compressed.length);
            w16(result, 36, tv.size());
            w16(result, 38, radio.size());
            w32(result, 28, newBody.length + (wide ? 24 : 0));
            w32(result, 56, compressed.length);
            System.arraycopy(compressed, 0, result, 64, compressed.length);
            GxDb.parse(result); // structural self-check, same validation as the read path
            return result;
        } catch (Exception e) {
            String m = e.getMessage();
            throw new RuntimeException(m == null ? "تعذر حفظ ملف GX" : m);
        }
    }

    void writeList(ByteArrayOutputStream nb, List<byte[]> list, boolean[] used) throws Exception {
        for (byte[] c : list) {
            int idx = u16(c, 66) - 1;
            if (idx < 0 || idx >= recStart.length || used[idx]) throw new Exception("بنية قنوات GX تغيرت بشكل غير مدعوم");
            used[idx] = true;
            if (ChmaxDb.nameBytesUnchanged(c, 2, 42, origNames[idx])) {
                nb.write(body, recStart[idx], recEnd[idx] - recStart[idx]);
                continue;
            }
            String name = decode(c, 2, 42);
            boolean latin = isLatin(name);
            if (legacy) throw new Exception("نسخة GX القديمة V1.00: تغيير الاسم غير مدعوم في المحرر الكامل بعد (الترتيب والحذف يعملان): " + origNames[idx]);
            Charset cs = latin ? LATIN : AR;
            byte[] enc;
            try {
                java.nio.ByteBuffer bb = cs.newEncoder()
                    .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                    .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                    .encode(java.nio.CharBuffer.wrap(name));
                enc = new byte[bb.remaining()]; bb.get(enc);
            } catch (Exception x) {
                throw new Exception("الاسم الجديد لا يصلح لترميز ملف GX: " + name);
            }
            if (enc.length < 1 || enc.length > 79) throw new Exception("طول الاسم غير مقبول (الحد 79 حرفاً)");
            int rs = recStart[idx], ns = nameStart[idx], ne = nameEnd[idx], re = recEnd[idx];
            ByteArrayOutputStream rec = new ByteArrayOutputStream();
            boolean selector = hasSelector[idx];
            if (selector) {
                rec.write(body, rs, ns - 1 - rs);
                rec.write(latin ? 1 : (selVal[idx] == 7 || selVal[idx] == 6 ? selVal[idx] : 6));
            } else {
                rec.write(body, rs, ns - rs);
            }
            rec.write(enc, 0, enc.length);
            if (selector || legacy) rec.write(0);
            rec.write(body, ne, re - ne);
            byte[] recBytes = rec.toByteArray();
            recBytes[4] = (byte) (enc.length + (selector ? 1 : 0));
            nb.write(recBytes, 0, recBytes.length);
        }
    }
}
