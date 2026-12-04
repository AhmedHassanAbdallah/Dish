package com.ezaza.sunedit;

import java.util.List;

/** LG GlobalClone TLL smart-TV channel lists. */
public class TllChipset implements Chipset {
    public String id() { return "lgtv"; }
    public String title() { return "LG"; }
    public String subtitle() { return "يعمل الآن"; }
    public String example() { return "ملفات GlobalClone00001.TLL لشاشات LG: تعديل الاسم والترتيب والإخفاء والحذف"; }
    public boolean active() { return true; }
    public boolean detect(byte[] d) { return Tll.looksLike(d); }
    public Object parse(byte[] d) throws Exception { return Tll.parse(d); }
    public List<byte[]> channels(Object m, boolean radio) { return null; }
    public List<byte[]> transponders(Object m) { return null; }
    public List<byte[]> satellites(Object m) { return null; }
    public byte[] write(Object m) { return ((Tll) m).write(); }
}
