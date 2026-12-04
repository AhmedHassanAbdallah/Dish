package com.ezaza.sunedit;

import java.nio.charset.Charset;
import java.util.*;

/**
 * SQLite channel databases that are NOT the Twin "SRV / program_table" layout:
 *  - MediaTek: svl_3 (channels) + tsl_3_data_sat_dig (frequencies) + satl_3 (satellites), channel.db on smart TVs.
 *  - Toshiba/kilby servicelist: Service + ServiceItem(ChannelNumber) + ServiceList + DigitalService + Tuner.
 *  - Toshiba/loewe servicelist: Service + FavoriteItem(ChannelNum) + FavoriteList + DvbService + DvbSTuner.
 *
 * Everything here builds plain SQL strings through the small Db interface, so the exact same statements can be
 * run outside Android (see the JVM harness) before shipping. Editing happens on a private copy of the file;
 * the original is never touched, and the app saves to a NEW file.
 *
 * Nothing in this class has been tried on a real TV. It only rewrites names, channel numbers and whole rows
 * through the database's own columns; no binary layout is guessed.
 */
public class SqChan {

    public static final int NONE = 0, MTK = 1, KILBY = 2, LOEWE = 3, SRV = 4, PROG = 5;

    /** minimal SQL surface: rows come back as String[] (null stays null). */
    public interface Db {
        List<String[]> q(String sql);
        void e(String sql);
        void begin();
        void ok();
        void end();
    }

    public static class Item {
        public long id;          // membership row id (ServiceItem.Id / FavoriteItem.Id) or svl_rec_id
        public long sid;         // Service.Pid
        public long listId;      // ServiceListId / FavoriteId / -1
        public String name = "";
        public String sub = "";
        public int num;
        public boolean radio;
        public String list = "";
    }

    public static String lit(String v) { return v == null ? "NULL" : "'" + v.replace("'", "''") + "'"; }

    static long l(String v) { try { return v == null ? 0 : Long.parseLong(v.trim()); } catch (Exception e) { return 0; } }

    static int i(String v) { try { return v == null ? 0 : Integer.parseInt(v.trim()); } catch (Exception e) { return 0; } }

    static String nz(String v) { return v == null ? "" : v; }

    static boolean find(byte[] d, String s) {
        byte[] p = s.getBytes(Charset.forName("ISO-8859-1"));
        int limit = Math.min(d.length, 4 << 20) - p.length;
        outer:
        for (int i = 0; i <= limit; i++) {
            for (int j = 0; j < p.length; j++) if (d[i + j] != p[j]) continue outer;
            return true;
        }
        return false;
    }

    /**
     * Family from the schema text stored in the file itself (sqlite_master). The schema rows can spill past
     * page 1, so the whole file is scanned instead of just its head.
     */
    public static int sniff(byte[] d) {
        if (d == null || d.length < 100) return NONE;
        if (find(d, "CREATE TABLE svl_3")) return MTK;
        if (find(d, "CREATE TABLE ServiceItem")) return KILBY;
        if (find(d, "CREATE TABLE FavoriteItem")) return LOEWE;
        if (find(d, "CREATE TABLE SRV")) return SRV;
        if (find(d, "CREATE TABLE program_table")) return PROG;
        return NONE;
    }

    public static boolean has(Db db, String table) {
        return !db.q("select 1 from sqlite_master where type='table' and name=" + lit(table)).isEmpty();
    }

    public static int detect(Db db) {
        if (has(db, "svl_3")) return MTK;
        if (has(db, "SRV")) return SRV;
        if (has(db, "program_table")) return PROG;
        if (has(db, "ServiceItem") && has(db, "Service")) return KILBY;
        if (has(db, "FavoriteItem") && has(db, "Service")) return LOEWE;
        return NONE;
    }

    public static String label(int fam) {
        switch (fam) {
            case MTK: return "ميديا تيك";
            case KILBY: return "توشيبا";
            case LOEWE: return "توشيبا";
            case SRV: return "توين";
            case PROG: return "توين";
        }
        return "قاعدة بيانات";
    }

    public static boolean editable(int fam) { return fam == MTK || fam == KILBY || fam == LOEWE; }

    /** channel number written into MediaTek ch_id_txt: 4-wide number, then "   0" (as the vendor files store it). */
    static String chIdTxt(int num) {
        String n = String.valueOf(num);
        while (n.length() < 4) n = " " + n;
        return n + "   0";
    }

    static int chNum(String txt) {
        if (txt == null) return 0;
        String t = txt.trim();
        int sp = t.indexOf(' ');
        if (sp > 0) t = t.substring(0, sp);
        return i(t);
    }

    static String freqText(long freq, long sr) {
        if (freq <= 0) return "";
        long mhz = freq >= 1000000 ? freq / 1000 : freq;
        return mhz + (sr > 0 ? "  " + sr : "");
    }

    static List<Item> all(Db db, int fam) {
        List<Item> out = new ArrayList<>();
        if (fam == MTK) {
            boolean sat = has(db, "satl_3");
            boolean tsl = has(db, "tsl_3_data_sat_dig");
            String sql = "select v.svl_rec_id, v.ac_name, v.ch_id_txt, v.e_serv_type"
                    + (sat ? ", ifnull(s.ac_sat_name,'')" : ", ''")
                    + (tsl ? ", ifnull(f.freq,0), ifnull(f.sym_rate,0)" : ", 0, 0")
                    + " from svl_3 v"
                    + (sat ? " left join satl_3 s on s.satl_rec_id = v.satl_rec_id" : "")
                    + (tsl ? " left join tsl_3_data_sat_dig f on f.tsl_rec_id = v.tsl_rec_id" : "")
                    + " order by v.svl_rec_id";
            for (String[] r : db.q(sql)) {
                Item it = new Item();
                it.id = l(r[0]);
                it.sid = it.id;
                it.listId = -1;
                it.name = nz(r[1]);
                it.num = chNum(r[2]);
                it.radio = "2".equals(nz(r[3]).trim());
                String satName = nz(r[4]);
                String fr = freqText(l(r[5]), l(r[6]));
                it.list = satName;
                it.sub = (it.num > 0 ? "رقم " + it.num + "  •  " : "") + satName + (fr.isEmpty() ? "" : "  " + fr);
                out.add(it);
            }
            return out;
        }
        if (fam == KILBY) {
            boolean tun = has(db, "DigitalService") && has(db, "Tuner");
            String sql = "select i.Id, s.Pid, s.Name, i.ChannelNumber, ifnull(i.ServiceListId,-1), ifnull(l.Name,''), s.MediaType"
                    + (tun ? ", ifnull(t.Frequency,0), ifnull(t.Sr,0)" : ", 0, 0")
                    + " from ServiceItem i join Service s on s.Pid = i.ServiceId"
                    + " left join ServiceList l on l.Pid = i.ServiceListId"
                    + (tun ? " left join DigitalService d on d.ServiceId = s.Pid left join Tuner t on t.TunerId = d.TunerId" : "")
                    + " order by i.ChannelNumber, i.Id";
            for (String[] r : db.q(sql)) {
                Item it = new Item();
                it.id = l(r[0]);
                it.sid = l(r[1]);
                it.name = nz(r[2]);
                it.num = i(r[3]);
                it.listId = l(r[4]);
                it.list = nz(r[5]);
                it.radio = "2".equals(nz(r[6]).trim());
                String fr = freqText(l(r[7]), l(r[8]));
                it.sub = (it.num > 0 ? "رقم " + it.num + "  •  " : "") + it.list + (fr.isEmpty() ? "" : "  " + fr);
                out.add(it);
            }
            return out;
        }
        if (fam == LOEWE) {
            boolean tun = has(db, "DvbService") && has(db, "DvbSTuner");
            String sql = "select i.Id, s.Pid, s.Name, i.ChannelNum, ifnull(i.FavoriteId,-1), ifnull(l.Name,''), s.MediaType"
                    + (tun ? ", ifnull(t.Frequency,0), ifnull(t.SymbolRate,0)" : ", 0, 0")
                    + " from FavoriteItem i join Service s on s.Pid = i.ServiceId"
                    + " left join FavoriteList l on l.Pid = i.FavoriteId"
                    + (tun ? " left join DvbService d on d.ServiceId = s.Pid left join DvbSTuner t on t.TunerId = d.TunerId" : "")
                    + " order by i.ChannelNum, i.Id";
            for (String[] r : db.q(sql)) {
                Item it = new Item();
                it.id = l(r[0]);
                it.sid = l(r[1]);
                it.name = nz(r[2]);
                it.num = i(r[3]);
                it.listId = l(r[4]);
                it.list = nz(r[5]);
                it.radio = "2".equals(nz(r[6]).trim());
                String fr = freqText(l(r[7]), l(r[8]));
                it.sub = (it.num > 0 ? "رقم " + it.num + "  •  " : "") + it.list + (fr.isEmpty() ? "" : "  " + fr);
                out.add(it);
            }
            return out;
        }
        return out;
    }

    public static List<Item> load(Db db, int fam, boolean radio) {
        List<Item> out = new ArrayList<>();
        for (Item it : all(db, fam)) if (it.radio == radio) out.add(it);
        return out;
    }

    public static int total(Db db, int fam) { return all(db, fam).size(); }

    public static void rename(Db db, int fam, Item it, String name) {
        if (fam == MTK) {
            db.e("update svl_3 set ac_name=" + lit(name) + " where svl_rec_id=" + it.id);
            if (has(db, "svl_3_data_dvb"))
                db.e("update svl_3_data_dvb set s_svc_name=" + lit(name) + " where svl_rec_id=" + it.id);
            return;
        }
        if (fam == KILBY) {
            db.e("update Service set Name=" + lit(name) + " where Pid=" + it.sid);
            db.e("update ServiceItem set ServiceName=" + lit(name) + " where ServiceId=" + it.sid
                    + " and ServiceName is not null and ServiceName<>''");
            return;
        }
        if (fam == LOEWE) {
            db.e("update Service set Name=" + lit(name) + " where Pid=" + it.sid);
            db.e("update FavoriteItem set ServiceName=" + lit(name) + " where ServiceId=" + it.sid
                    + " and ServiceName is not null and ServiceName<>''");
        }
    }

    public static void delete(Db db, int fam, List<Item> victims) {
        if (victims.isEmpty()) return;
        db.begin();
        try {
            for (Item it : victims) {
                if (fam == MTK) {
                    db.e("delete from svl_3 where svl_rec_id=" + it.id);
                    if (has(db, "svl_3_data_dvb")) db.e("delete from svl_3_data_dvb where svl_rec_id=" + it.id);
                    for (String f : new String[]{"fav_1", "fav_2", "fav_3", "fav_4"})
                        if (has(db, f)) db.e("delete from " + f + " where ui2_svc_rec_id=" + it.id);
                } else if (fam == KILBY) {
                    db.e("delete from ServiceItem where Id=" + it.id);
                    if (has(db, "Lcn")) db.e("delete from Lcn where ServiceId=" + it.sid);
                    if (db.q("select 1 from ServiceItem where ServiceId=" + it.sid).isEmpty()) {
                        db.e("delete from Service where Pid=" + it.sid);
                        if (has(db, "DigitalService")) db.e("delete from DigitalService where ServiceId=" + it.sid);
                        if (has(db, "AnalogService")) db.e("delete from AnalogService where ServiceId=" + it.sid);
                    }
                } else if (fam == LOEWE) {
                    db.e("delete from FavoriteItem where Id=" + it.id);
                    if (has(db, "Lcn")) db.e("delete from Lcn where ServiceId=" + it.sid);
                    if (db.q("select 1 from FavoriteItem where ServiceId=" + it.sid).isEmpty()) {
                        db.e("delete from Service where Pid=" + it.sid);
                        if (has(db, "DvbService")) db.e("delete from DvbService where ServiceId=" + it.sid);
                        if (has(db, "AnalogService")) db.e("delete from AnalogService where ServiceId=" + it.sid);
                    }
                }
            }
            db.ok();
        } finally {
            db.end();
        }
    }

    /** MediaTek keeps its order in svl_rec_id; renumbering would break every cross reference, so it is not offered. */
    public static boolean canMove(int fam) { return fam == KILBY || fam == LOEWE; }

    /**
     * Move inside the same list. When the list is numbered 1..N (the normal case in these files) the whole list is
     * renumbered to the new order, so the channel really lands on the requested position. When the numbering is not
     * a plain sequence (duplicated numbers), only the two numbers are exchanged, and nothing happens if they match.
     */
    public static void move(Db db, int fam, long id, int pos) {
        List<Item> list = all(db, fam);
        Item src = null;
        for (Item it : list) if (it.id == id) src = it;
        if (src == null) return;
        List<Item> same = new ArrayList<>();
        for (Item it : list) if (it.listId == src.listId) same.add(it);
        int from = -1;
        for (int k = 0; k < same.size(); k++) if (same.get(k).id == id) from = k;
        if (from < 0) return;
        if (pos < 0) pos = 0;
        if (pos >= same.size()) pos = same.size() - 1;
        if (pos == from) return;
        String table = fam == KILBY ? "ServiceItem" : "FavoriteItem";
        String col = fam == KILBY ? "ChannelNumber" : "ChannelNum";
        boolean seq = true;
        for (int k = 0; k < same.size(); k++) if (same.get(k).num != k + 1) { seq = false; break; }
        if (seq) {
            List<Item> order = new ArrayList<>(same);
            order.remove(from);
            order.add(pos, src);
            db.begin();
            try {
                for (int k = 0; k < order.size(); k++) {
                    Item it = order.get(k);
                    if (it.num == k + 1) continue;
                    db.e("update " + table + " set " + col + "=" + (k + 1) + " where Id=" + it.id);
                }
                db.ok();
            } finally {
                db.end();
            }
            return;
        }
        Item dst = same.get(pos);
        if (dst.num == src.num) return;
        db.begin();
        try {
            db.e("update " + table + " set " + col + "=" + src.num + " where Id=" + dst.id);
            db.e("update " + table + " set " + col + "=" + dst.num + " where Id=" + src.id);
            db.ok();
        } finally {
            db.end();
        }
    }

    /** MediaTek channel number lives in ch_id_txt as text (" 42   0"); rewriting it keeps the file's own format. */
    public static boolean canRenumber(int fam) { return fam == MTK; }

    public static void renumber(Db db, int fam, long id, int num) {
        if (fam != MTK || num <= 0) return;
        db.e("update svl_3 set ch_id_txt=" + lit(chIdTxt(num)) + " where svl_rec_id=" + id);
    }
}
