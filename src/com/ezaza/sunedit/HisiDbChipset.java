package com.ezaza.sunedit;

import java.util.List;

/** HiSilicon receivers with an SQLite channel database (NSVC / .db). Opens in HisiDbActivity. */
public class HisiDbChipset implements Chipset {
    public String id() { return "hisidb"; }
    public String title() { return "HiSilicon db (هاي سليكون)"; }
    public String subtitle() { return "يعمل الآن"; }
    public String example() { return "أمثلة: أجهزة HiSilicon اللي بتطلّع ملف قنوات قاعدة بيانات (NSVC / db)"; }
    public boolean active() { return true; }
    public boolean detect(byte[] d) { return HisiNsvc.looksLike(d); }
    public Object parse(byte[] d) throws Exception { throw new Exception("يفتح في شاشة HiSilicon db"); }
    public List<byte[]> channels(Object m, boolean radio) { return null; }
    public List<byte[]> transponders(Object m) { return null; }
    public List<byte[]> satellites(Object m) { return null; }
    public byte[] write(Object m) { return null; }
}
