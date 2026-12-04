package com.ezaza.sunedit;

import java.util.List;

/** Common interface every receiver type implements. */
public interface Chipset {
    String id();
    String title();
    String subtitle();
    String example();
    boolean active();
    /** true if bytes look like this chipset's file */
    boolean detect(byte[] d);
    Object parse(byte[] d) throws Exception;
    List<byte[]> channels(Object model, boolean radio);
    List<byte[]> transponders(Object model);
    List<byte[]> satellites(Object model);
    byte[] write(Object model);
}
