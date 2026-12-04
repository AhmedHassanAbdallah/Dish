package com.ezaza.sunedit;

import java.util.List;

/** Samsung Channel_list_T-*.zip smart-TV channel lists. */
public class SamsungTvChipset implements Chipset {
    public String id() { return "samsungtv"; }
    public String title() { return "Samsung"; }
    public String subtitle() { return "يعمل الآن"; }
    public String example() { return "ملفات Channel_list_T-*.zip لشاشات Samsung: تعديل الاسم والترتيب والإخفاء والحذف"; }
    public boolean active() { return true; }
    public boolean detect(byte[] d) { return SamsungZip.looksLike(d); }
    public Object parse(byte[] d) throws Exception { return SamsungZip.dvbs(d); }
    public List<byte[]> channels(Object m, boolean radio) { return null; }
    public List<byte[]> transponders(Object m) { return null; }
    public List<byte[]> satellites(Object m) { return null; }
    public byte[] write(Object m) { return null; }
}
