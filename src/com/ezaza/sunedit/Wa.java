package com.ezaza.sunedit;

/** Phone number in the international form wa.me expects (digits only, Egypt +20 for local 01xxxxxxxxx). */
public class Wa {
    public static String number(String phone) {
        if (phone == null) return "";
        String d = phone.replaceAll("[^0-9]", "");
        if (d.startsWith("00")) d = d.substring(2);
        if (d.length() == 11 && d.startsWith("01")) d = "2" + d;      // 010xxxxxxxx -> 2010xxxxxxxx
        else if (d.length() == 10 && d.startsWith("1")) d = "20" + d; // 10xxxxxxxx  -> 2010xxxxxxxx
        return d;
    }
}
