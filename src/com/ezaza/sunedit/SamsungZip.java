package com.ezaza.sunedit;

import java.io.*;
import java.util.zip.*;

/** Samsung Channel_list_T-*.zip. The editable channel list is the SQLite member named dvbs. */
public class SamsungZip {
    public static boolean looksLike(byte[] zip) {
        if (zip == null || zip.length < 4 || zip[0] != 'P' || zip[1] != 'K') return false;
        try { return dvbs(zip) != null; } catch (Exception e) { return false; }
    }

    public static byte[] dvbs(byte[] zip) throws Exception {
        ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip));
        ZipEntry e;
        while ((e = in.getNextEntry()) != null) {
            if ("dvbs".equals(e.getName())) {
                byte[] out = read(in);
                in.close();
                if (Detect.prefix(out, "SQLite format 3\0")) return out;
                return null;
            }
        }
        in.close();
        return null;
    }

    public static byte[] replaceDvbs(byte[] zip, byte[] db) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(zip.length + 65536);
        ZipOutputStream out = new ZipOutputStream(bytes);
        ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip));
        ZipEntry e;
        boolean replaced = false;
        while ((e = in.getNextEntry()) != null) {
            byte[] data = read(in);
            ZipEntry copy = new ZipEntry(e.getName());
            copy.setTime(e.getTime());
            if (e.getComment() != null) copy.setComment(e.getComment());
            if ("dvbs".equals(e.getName())) { data = db; replaced = true; }
            out.putNextEntry(copy);
            out.write(data);
            out.closeEntry();
        }
        in.close(); out.close();
        if (!replaced) throw new Exception("ملف Samsung لا يحتوي dvbs");
        return bytes.toByteArray();
    }

    static byte[] read(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        return out.toByteArray();
    }
}
