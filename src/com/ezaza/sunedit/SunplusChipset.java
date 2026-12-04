package com.ezaza.sunedit;

import java.util.List;

public class SunplusChipset implements Chipset {
    public String id() { return "sunplus"; }
    public String title() { return "صن بلص (Sunplus)"; }
    public String subtitle() { return "يعمل الآن"; }
    public String example() { return "أمثلة: ريسيفر نايل سات وحيد/متحرك، ملفات BIN بصيغة db15 مثل HSP وMultistream وCombo وسيجا"; }
    public boolean active() { return true; }
    public boolean detect(byte[] d) { return d.length > 24 && d[0] == 'd' && d[1] == 'b' && d[2] == '1' && d[3] == '5'; }
    public Object parse(byte[] d) throws Exception { return Db.parse(d); }
    public List<byte[]> channels(Object m, boolean radio) { Db d = (Db) m; return radio ? d.radio : d.tv; }
    public List<byte[]> transponders(Object m) { return ((Db) m).tps; }
    public List<byte[]> satellites(Object m) { return ((Db) m).sats; }
    public byte[] write(Object m) { return ((Db) m).write(); }
}
