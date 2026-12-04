package com.ezaza.sunedit;

import java.nio.charset.Charset;
import java.util.Locale;

/**
 * HiSilicon receivers that export their channel list as an SQLite database (NSVC / .db) instead of
 * channel_list.xml. Recognised by the SQLite header plus HiSilicon-style table names in the schema,
 * which SQLite keeps in plain text near the start of the file.
 */
public class HisiNsvc {
    static final String[] MARKS = {"nsvc", "hi_svc", "hisvc", "hi_service", "t_service", "tb_service", "dvb_service"};

    public static boolean looksLike(byte[] d) {
        if (!Detect.prefix(d, "SQLite format 3\0")) return false;
        String head = new String(d, 0, Math.min(d.length, 512 * 1024), Charset.forName("ISO-8859-1")).toLowerCase(Locale.ROOT);
        if (head.contains("program_table") || head.contains("svl_") || head.contains("create table srv")) return false;
        for (String m : MARKS) if (head.contains(m)) return true;
        return false;
    }
}
