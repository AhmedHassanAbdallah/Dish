import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Locale;

/**
 * Makes an activation code for one device. Needs the PRIVATE key file (license-private.der),
 * which must never be committed or shared.
 *
 *   java tools/LicenseGen.java license-private.der K3ZA-BZPW L          lifetime
 *   java tools/LicenseGen.java license-private.der K3ZA-BZPW Y          one year from today
 *   java tools/LicenseGen.java license-private.der K3ZA-BZPW M          30 days
 *   java tools/LicenseGen.java license-private.der K3ZA-BZPW D 45       45 days
 *
 * Types: L lifetime, Y year (365), H half year (182), Q quarter (91), M month (30), W week (7), D custom days.
 */
public class LicenseGen {
    static final String B32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

    public static void main(String[] a) throws Exception {
        if (a.length < 3) {
            System.err.println("usage: java tools/LicenseGen.java <license-private.der> <DEVICE-ID> <L|Y|H|Q|M|W|D> [days]");
            System.exit(1);
        }
        byte[] device = unb32(a[1].replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT));
        if (device == null || device.length != 5) throw new IllegalArgumentException("device id must be 8 base32 characters, e.g. K3ZA-BZPW");
        char type = Character.toUpperCase(a[2].charAt(0));
        int span;
        switch (type) {
            case 'L': span = -1; break;
            case 'Y': span = 365; break;
            case 'H': span = 182; break;
            case 'Q': span = 91; break;
            case 'M': span = 30; break;
            case 'W': span = 7; break;
            case 'D': span = Integer.parseInt(a[3]); break;
            default: throw new IllegalArgumentException("unknown type " + type);
        }
        int days = span < 0 ? 0xFFFF : (int) LocalDate.now(ZoneOffset.UTC).plusDays(span).toEpochDay();
        PrivateKey key = KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(Files.readAllBytes(Paths.get(a[0]))));
        Signature s = Signature.getInstance("SHA256withECDSA");
        s.initSign(key);
        s.update(("SUNEDIT1|" + b32(device) + "|" + type + "|" + days).getBytes("UTF-8"));
        byte[] raw = raw(s.sign());
        byte[] body = new byte[66];
        body[0] = (byte) (days >> 8);
        body[1] = (byte) days;
        System.arraycopy(raw, 0, body, 2, 64);
        System.out.println(type + b32(body));
        System.err.println(span < 0 ? "lifetime" : "expires " + LocalDate.ofEpochDay(days));
    }

    /** DER ECDSA signature to fixed r||s (32+32). */
    static byte[] raw(byte[] der) {
        int i = 2;
        if ((der[1] & 0x80) != 0) i += der[1] & 0x7f;
        byte[] out = new byte[64];
        for (int part = 0; part < 2; part++) {
            int len = der[i + 1];
            int start = i + 2;
            int skip = Math.max(0, len - 32);
            int copy = len - skip;
            System.arraycopy(der, start + skip, out, part * 32 + (32 - copy), copy);
            i = start + len;
        }
        return out;
    }

    static String b32(byte[] d) {
        StringBuilder sb = new StringBuilder();
        int buf = 0, bits = 0;
        for (byte b : d) {
            buf = (buf << 8) | (b & 255);
            bits += 8;
            while (bits >= 5) { sb.append(B32.charAt((buf >> (bits - 5)) & 31)); bits -= 5; }
        }
        if (bits > 0) sb.append(B32.charAt((buf << (5 - bits)) & 31));
        return sb.toString();
    }

    static byte[] unb32(String s) {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        int buf = 0, bits = 0;
        for (char ch : s.toCharArray()) {
            int v = B32.indexOf(ch);
            if (v < 0) return null;
            buf = (buf << 5) | v;
            bits += 5;
            if (bits >= 8) { out.write((buf >> (bits - 8)) & 255); bits -= 8; }
        }
        return out.toByteArray();
    }
}
