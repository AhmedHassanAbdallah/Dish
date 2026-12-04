package com.ezaza.sunedit;

import java.util.List;

/** CHMax (.chl), used by Ali 2661/2662 and GX receivers with CHMax. */
public class ChmaxChipset implements Chipset {
    public String id() { return "chmax"; }
    public String title() { return "CHMax"; }
    public String subtitle() { return "يعمل الآن"; }
    public String example() { return "أمثلة: Qmax وSalik وAli 2661/2662 وأجهزة GX التي تقبل ملف .chl"; }
    public boolean active() { return true; }
    public boolean detect(byte[] d) { return Chmax.looksLike(d); }
    public Object parse(byte[] d) throws Exception { return ChmaxDb.from(Chmax.parse(d)); }
    public List<byte[]> channels(Object m, boolean radio) { return null; }
    public List<byte[]> transponders(Object m) { return null; }
    public List<byte[]> satellites(Object m) { return null; }
    public byte[] write(Object m) { return ((ChmaxDb) m).write(); }
}
