package com.ezaza.sunedit;

import java.util.ArrayList;
import java.util.List;

/**
 * Geometry for a dish pointed at a geostationary satellite. Longitudes are east positive.
 * Pure Java, no Android types, so the same code runs in a test on a computer.
 *
 * Station at latitude phi, satellite on the equator at longitude difference dl (satellite minus station).
 * Earth radius 6378.137 km, geostationary radius 42164.17 km.
 *   azimuth   = atan2(sin dl, -cos dl * sin phi)   (true north = 0, clockwise)
 *   elevation = asin((Rs cos dl cos phi - Re) / range)
 *   skew      = atan2(sin dl, tan phi)              (LNB polarisation tilt)
 */
public class DishMath {
    static final double RE = 6378.137, RS = 42164.17;

    public static class Sat {
        public final String name;
        public final double lon;
        public Sat(String name, double lon) { this.name = name; this.lon = lon; }
    }

    public static class Look {
        public double az, el, skew, range;
        public boolean visible() { return el > 0; }
    }

    public static Look look(double lat, double lon, double satLon) {
        double phi = Math.toRadians(lat);
        double dl = Math.toRadians(norm180(satLon - lon));
        double rs = RS / RE;
        double east = rs * Math.sin(dl);
        double north = -rs * Math.cos(dl) * Math.sin(phi);
        double up = rs * Math.cos(dl) * Math.cos(phi) - 1.0;
        double range = Math.sqrt(east * east + north * north + up * up);
        Look l = new Look();
        l.az = norm360(Math.toDegrees(Math.atan2(east, north)));
        l.el = Math.toDegrees(Math.asin(up / range));
        l.skew = Math.toDegrees(Math.atan2(Math.sin(dl), Math.tan(phi)));
        l.range = range * RE;
        return l;
    }

    public static double norm360(double a) { a %= 360.0; return a < 0 ? a + 360.0 : a; }
    public static double norm180(double a) { a = norm360(a); return a > 180 ? a - 360 : a; }

    /** The satellites used when the server list is missing or invalid. */
    public static List<Sat> defaults() {
        List<Sat> l = new ArrayList<Sat>();
        l.add(new Sat("نايل سات / يوتلسات 7° غرب", -7));
        l.add(new Sat("يوتلسات 5° غرب", -5));
        l.add(new Sat("يوتلسات 9° شرق", 9));
        l.add(new Sat("هوت بيرد 13° شرق", 13));
        l.add(new Sat("يوتلسات 16° شرق", 16));
        l.add(new Sat("أستر 19.2° شرق", 19.2));
        l.add(new Sat("بدر / عرب سات 26° شرق", 26));
        l.add(new Sat("أستر 28.2° شرق", 28.2));
        l.add(new Sat("تركسات 42° شرق", 42));
        l.add(new Sat("ياه سات 52.5° شرق", 52.5));
        return l;
    }
}
