package com.ezaza.sunedit;

import java.util.List;

/** HiSilicon receivers (channel_list.xml). */
public class HisiChipset implements Chipset {
    public String id() { return "hisi"; }
    public String title() { return "HiSilicon (هاي سليكون)"; }
    public String subtitle() { return "يعمل الآن"; }
    public String example() { return "أمثلة: أجهزة HiSilicon التي تقبل ملف channel_list.xml"; }
    public boolean active() { return true; }
    public boolean detect(byte[] d) { return HisiDb.isList(d); }
    public Object parse(byte[] d) throws Exception { return HisiDb.parse(d); }
    public List<byte[]> channels(Object m, boolean radio) { return null; }
    public List<byte[]> transponders(Object m) { return null; }
    public List<byte[]> satellites(Object m) { return null; }
    public byte[] write(Object m) { return ((HisiDb) m).write(); }
}
