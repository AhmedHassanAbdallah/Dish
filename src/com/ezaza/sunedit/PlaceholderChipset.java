package com.ezaza.sunedit;

import java.util.List;

/** Receiver type not supported yet: waits for real sample analysis. */
public class PlaceholderChipset implements Chipset {
    final String id, title, example;
    public PlaceholderChipset(String id, String title, String example) { this.id = id; this.title = title; this.example = example; }
    public String id() { return id; }
    public String title() { return title; }
    public String subtitle() { return "قريباً"; }
    public String example() { return example; }
    public boolean active() { return false; }
    public boolean detect(byte[] d) { return false; }
    public Object parse(byte[] d) throws Exception { throw new Exception("هذا النوع غير مدعوم بعد"); }
    public List<byte[]> channels(Object m, boolean radio) { return null; }
    public List<byte[]> transponders(Object m) { return null; }
    public List<byte[]> satellites(Object m) { return null; }
    public byte[] write(Object m) { return null; }
}
