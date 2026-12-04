package com.ezaza.sunedit;

import java.util.List;

public class TwinChipset implements Chipset {
    public String id() { return "twin"; }
    public String title() { return "توين (Twin)"; }
    public String subtitle() { return "يعمل الآن"; }
    public String example() { return "أمثلة: ريسيفر توين 4000، ملفات DB (قاعدة SQLite) ثابت ومتحرك"; }
    public boolean active() { return true; }
    public boolean detect(byte[] d) { return d.length > 16 && d[0] == 'S' && d[1] == 'Q' && d[2] == 'L' && d[3] == 'i'; }
    public Object parse(byte[] d) throws Exception { throw new Exception("يفتح في شاشة توين"); }
    public List<byte[]> channels(Object m, boolean radio) { return null; }
    public List<byte[]> transponders(Object m) { return null; }
    public List<byte[]> satellites(Object m) { return null; }
    public byte[] write(Object m) { return null; }
}
