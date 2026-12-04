package com.ezaza.sunedit;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;

/**
 * Reads the channel list out of a full SPI flash read of a Sunplus DK receiver (the "4 MB dump"
 * people make with a CH341A programmer) and builds a normal db15 database from it.
 *
 * Layout, as documented and checked against a real 4 MiB 1506F dump:
 * a block on a 0x1000 sector boundary starts with DE AD BE EF (little endian EF BE AD DE) and
 * holds the counts at +16 transponders, +20 TV, +24 radio, +28 satellites, then the 36-byte
 * satellite records at +32. Two gzip blobs, each behind a 4-byte little-endian length, hold the
 * transponder table (36-byte records) and the channel table (records of the database's own size:
 * 92, 96 or 100). The channel table keeps channels in storage slots; the order lists, pairs of
 * (slot, tag) with tag 0x0102 for TV and 0x0202 for radio, give the order the receiver shows.
 *
 * Nothing here is guessed from a name: every piece is found by its signature, and the result is a
 * plain db15 that the rest of the app already reads and writes.
 */
public class FlashDump {
    static final int STEP = 0x1000;          // flash sectors; blocks start on sector boundaries
    static final int SAT = 36, TP = 36;
    static final int TV_TAG = 0x0102, RADIO_TAG = 0x0202;
    static final long MARKER = 0xDEADBEEFL;
    static final int MAX_BLOB = 8 << 20;
    static final int[] SIZES = {92, 96, 100, 104, 108, 112, 116, 120, 124, 128, 132, 136, 140};

    static int u8(byte[] b, int o) { return b[o] & 0xff; }
    static int u16(byte[] b, int o) { return (b[o] & 0xff) | ((b[o + 1] & 0xff) << 8); }
    static long u32(byte[] b, int o) { return ((long) u16(b, o)) | (((long) u16(b, o + 2)) << 16); }

    static int findStore(byte[] f) {
        for (int at = 0; at + 64 <= f.length; at += STEP) {
            if (u32(f, at) != MARKER || u32(f, at + 4) != 0) continue;
            long sats = u32(f, at + 28);
            if (sats > 0 && sats < 200) return at;
        }
        return -1;
    }

    /** True when this looks like a flash read holding a live channel store. */
    public static boolean looks(byte[] f) {
        return f != null && f.length >= 0x2000 && findStore(f) >= 0;
    }

    /** The channel store as a normal db15 database. Throws with an Arabic message when it cannot. */
    public static Db read(byte[] f) throws Exception {
        int store = findStore(f);
        if (store < 0) throw new Exception("لم نجد قنوات محفوظة داخل قراءة الفلاش");

        int tps = (int) u32(f, store + 16), tvn = (int) u32(f, store + 20);
        int rn = (int) u32(f, store + 24), sn = (int) u32(f, store + 28);
        if (tps > 10000 || tvn > 20000 || rn > 20000 || sn < 1 || sn > 200)
            throw new Exception("أعداد القنوات داخل قراءة الفلاش غير منطقية");
        if (store + 32 + (long) sn * SAT > f.length)
            throw new Exception("قراءة الفلاش أقصر من أن تحمل الأقمار");

        byte[] tpTable = null, chTable = null;
        int size = 0;
        int tries = 0;
        for (int p = 4; p + 3 < f.length && (tpTable == null || chTable == null) && tries < 64; p++) {
            if (u8(f, p) != 0x1f || u8(f, p + 1) != 0x8b || u8(f, p + 2) != 0x08) continue;
            long len = u32(f, p - 4);
            if (len < 20 || len > 0x400000 || p + len > f.length) continue;
            tries++;
            byte[] blob = gunzip(f, p, (int) len);
            if (blob == null) continue;
            if (tpTable == null && looksLikeTransponders(blob, tps)) { tpTable = blob; continue; }
            if (chTable == null) {
                int s = channelSize(blob, tvn + rn);
                if (s > 0) { chTable = blob; size = s; }
            }
        }
        if (tpTable == null) throw new Exception("لم نجد جدول الترددات داخل قراءة الفلاش");
        if (chTable == null) throw new Exception("لم نجد جدول القنوات داخل قراءة الفلاش");

        List<Integer> tvOrder = findOrder(f, store, TV_TAG, tvn);
        List<Integer> radioOrder = findOrder(f, store, RADIO_TAG, rn);

        int slots = chTable.length / size;
        Db db = new Db();
        byte[] h = new byte[24];
        h[0] = 'd'; h[1] = 'b'; h[2] = '1'; h[3] = '5';
        Db.w32(h, 4, 0x153);
        Db.w32(h, 8, tps); Db.w32(h, 12, tvn); Db.w32(h, 16, rn); Db.w32(h, 20, sn);
        db.hdr = h;
        db.satSz = SAT; db.tpSz = TP; db.rec = size; db.radRec = size;
        for (int i = 0; i < sn; i++) db.sats.add(slice(f, store + 32 + i * SAT, SAT));
        for (int i = 0; i < tps; i++) db.tps.add(slice(tpTable, i * TP, TP));
        for (int slot : tvOrder) db.tv.add(channel(chTable, slots, size, slot));
        for (int slot : radioOrder) db.radio.add(channel(chTable, slots, size, slot));
        return db;
    }

    static byte[] channel(byte[] table, int slots, int size, int slot) throws Exception {
        if (slot < 0 || slot >= slots) throw new Exception("ترتيب القنوات داخل قراءة الفلاش غير سليم");
        return slice(table, slot * size, size);
    }

    /** The order list for one kind: count pairs of (slot, tag), searched inside the store's sectors. */
    static List<Integer> findOrder(byte[] f, int store, int tag, int count) throws Exception {
        List<Integer> out = new ArrayList<>();
        if (count == 0) return out;
        long end = Math.min((long) f.length - 4, store + 0x20000L);
        for (int at = store + 32; at + count * 4L <= end; at += 4) {
            if (u16(f, at + 2) != tag) continue;
            if (at >= 4 && u16(f, at - 2) == tag) continue;   // start of a run only
            int k = 0;
            while (k < count && u16(f, at + k * 4 + 2) == tag) k++;
            if (k < count) continue;
            for (int i = 0; i < count; i++) out.add(u16(f, at + i * 4));
            return out;
        }
        throw new Exception("لم نجد ترتيب القنوات داخل قراءة الفلاش");
    }

    static boolean looksLikeTransponders(byte[] b, int count) {
        if (count < 0 || b.length % TP != 0 || b.length < count * TP) return false;
        for (int i = 0; i < count; i++) {
            int o = i * TP;
            int freq = u16(b, o + 16), sr = u16(b, o + 18);
            if (freq < 2000 || freq > 15000 || sr < 500 || sr > 50000 || u8(b, o + 24) > 1) return false;
        }
        return true;
    }

    /** The record size at which the table holds exactly the used channels with a kind byte. */
    static int channelSize(byte[] b, int used) {
        for (int size : SIZES) {
            if (b.length % size != 0) continue;
            int n = b.length / size;
            if (n < used || n == 0) continue;
            int kinds = 0;
            for (int i = 0; i < n; i++) {
                int k = u8(b, i * size + 1);
                if (k == 1 || k == 2) kinds++;
            }
            if (kinds == used) return size;
        }
        return 0;
    }

    static byte[] gunzip(byte[] f, int at, int len) {
        GZIPInputStream in = null;
        try {
            in = new GZIPInputStream(new ByteArrayInputStream(f, at, len));
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(4096, len * 2));
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > MAX_BLOB) return null;
            }
            return out.toByteArray();
        } catch (Exception e) {
            return null;
        } finally {
            try { if (in != null) in.close(); } catch (Exception ignored) { }
        }
    }

    static byte[] slice(byte[] b, int at, int n) {
        byte[] out = new byte[n];
        System.arraycopy(b, at, out, 0, n);
        return out;
    }
}
