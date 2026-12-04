package com.ezaza.sunedit;

import java.util.List;

/** Download-only software catalog placeholder. */
public class SoftwareChipset implements Chipset {
    public String id() { return "software"; }
    public String title() { return "سوفتوير الأجهزة"; }
    public String subtitle() { return "تنزيل ملفات فقط"; }
    public String example() { return "تنزيلات سوفتوير فقط، بدون تعديل"; }
    public boolean active() { return true; }
    public boolean detect(byte[] d) { return false; }
    public Object parse(byte[] d) throws Exception { throw new Exception("قريباً، جاري الإضافة"); }
    public List<byte[]> channels(Object m, boolean radio) { return null; }
    public List<byte[]> transponders(Object m) { return null; }
    public List<byte[]> satellites(Object m) { return null; }
    public byte[] write(Object m) { return null; }
}
