package com.ezaza.sunedit;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Licensing, driven by manifest.json on GitHub:
 *  - "licensing_enabled": false turns everything off (app fully open).
 *  - "trial_days": free days counted from the first launch on this phone.
 *  - "banned_devices", "revoked_devices", "revoke_all_at", "banned_phones", "exempt_phones",
 *    "stopped" + "stop_message": remote control.
 * Activation codes are signed with the developer's private ECDSA key (tools/LicenseGen.java) and
 * checked here with the public key, so a code works on one device only and cannot be forged.
 * Code = type letter + base32(expiry day [2 bytes] + signature r||s [64 bytes]).
 */
public class License {
    public static final int OK = 0, TRIAL = 1, NEED_CODE = 2, BANNED = 3, STOPPED = 4;
    public static final long LIFETIME = Long.MAX_VALUE;
    static final int LIFETIME_DAYS = 0xFFFF;

    /** Public half of the activation key. The private half is kept by the developer, never in the app or repo. */
    static final String PUB = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEBz5XsZzuz/vdZoystQ7zBI9Kz8Ac6Qo6AjSPRSxvMIM6EAMAp2oRlOM5L0T79A97Cw6MRAFjJ90aReTiJvw6HA==";
    static final String B32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

    public static class Verdict {
        public final int state;
        public final String message;
        public final int daysLeft;
        Verdict(int state, String message, int daysLeft) { this.state = state; this.message = message; this.daysLeft = daysLeft; }
    }

    static SharedPreferences p(Context c) { return c.getApplicationContext().getSharedPreferences("lic", 0); }

    // ---------------- device id ----------------

    /** 5 stable bytes for this phone (hash of ANDROID_ID, which survives app reinstall). */
    public static byte[] deviceBytes(Context c) {
        try {
            String id = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ANDROID_ID);
            if (id == null || id.isEmpty()) {
                id = p(c).getString("rnd_id", "");
                if (id.isEmpty()) {
                    id = Long.toHexString(new java.security.SecureRandom().nextLong());
                    p(c).edit().putString("rnd_id", id).apply();
                }
            }
            byte[] h = MessageDigest.getInstance("SHA-256").digest(("sunedit-device:" + id).getBytes("UTF-8"));
            byte[] out = new byte[5];
            System.arraycopy(h, 0, out, 0, 5);
            return out;
        } catch (Exception e) {
            return new byte[5];
        }
    }

    /** Device number shown to the user, e.g. "K3ZA-BZPW". */
    public static String deviceB32(Context c) {
        String s = b32(deviceBytes(c));
        return s.substring(0, 4) + "-" + s.substring(4);
    }

    static String norm(String id) { return id == null ? "" : id.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT); }

    // ---------------- base32 ----------------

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
        ByteArrayOutputStream out = new ByteArrayOutputStream();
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

    // ---------------- codes ----------------

    static String cleanCode(String code) {
        return code == null ? "" : code.replaceAll("[\\s\\-]", "").toUpperCase(Locale.ROOT);
    }

    public static char codeType(String code) {
        String c = cleanCode(code);
        return c.isEmpty() ? '?' : c.charAt(0);
    }

    public static String typeName(char t) {
        switch (t) {
            case 'L': return "مدى الحياة";
            case 'Y': return "سنوي";
            case 'H': return "نصف سنوي";
            case 'Q': return "ربع سنوي";
            case 'M': return "شهري";
            case 'W': return "أسبوعي";
            default: return "اشتراك";
        }
    }

    /** Text the developer's key signs: same in tools/LicenseGen.java. */
    static byte[] message(byte[] device, char type, int days) throws Exception {
        return ("SUNEDIT1|" + b32(device) + "|" + type + "|" + days).getBytes("UTF-8");
    }

    /** Expiry time (ms, end of that UTC day) for a valid code on this device, LIFETIME, or -1 when invalid. */
    public static long verify(String code, byte[] device) {
        try {
            String c = cleanCode(code);
            if (c.length() < 10) return -1;
            char type = c.charAt(0);
            byte[] body = unb32(c.substring(1));
            if (body == null || body.length < 66) return -1;
            int days = ((body[0] & 255) << 8) | (body[1] & 255);
            byte[] raw = new byte[64];
            System.arraycopy(body, 2, raw, 0, 64);
            PublicKey key = KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(android.util.Base64.decode(PUB, android.util.Base64.DEFAULT)));
            Signature s = Signature.getInstance("SHA256withECDSA");
            s.initVerify(key);
            s.update(message(device, type, days));
            if (!s.verify(der(raw))) return -1;
            if (days == LIFETIME_DAYS) return LIFETIME;
            return (days + 1L) * 86400000L - 1;
        } catch (Throwable e) {
            return -1;
        }
    }

    /** r||s (32+32 bytes) to the DER form java.security expects. */
    static byte[] der(byte[] raw) {
        byte[] r = intDer(raw, 0), s = intDer(raw, 32);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(0x30);
        o.write(r.length + s.length);
        o.write(r, 0, r.length);
        o.write(s, 0, s.length);
        return o.toByteArray();
    }

    static byte[] intDer(byte[] raw, int off) {
        int i = off, end = off + 32;
        while (i < end - 1 && raw[i] == 0) i++;
        boolean pad = (raw[i] & 0x80) != 0;
        int len = end - i + (pad ? 1 : 0);
        byte[] out = new byte[len + 2];
        out[0] = 2;
        out[1] = (byte) len;
        int k = 2;
        if (pad) out[k++] = 0;
        System.arraycopy(raw, i, out, k, end - i);
        return out;
    }

    /** Store a code when it is valid for this device and not expired. */
    public static boolean activate(Context c, String code) {
        long exp = verify(code, deviceBytes(c));
        if (exp < 0 || exp <= trustedNow(c)) return false;
        p(c).edit().putString("code", cleanCode(code)).putLong("activated_at", System.currentTimeMillis()).apply();
        return true;
    }

    /** Clock that never goes backwards (turning the phone date back does not extend a trial or a code). */
    public static long trustedNow(Context c) {
        long now = System.currentTimeMillis();
        long seen = p(c).getLong("last_seen", 0);
        if (now > seen) { p(c).edit().putLong("last_seen", now).apply(); return now; }
        return seen;
    }

    public static String dateOf(long ms) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy/MM/dd", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(ms));
    }

    /** Expiry of the stored activation, or -1 when there is none / it is no longer valid. */
    static long activeUntil(Context c) {
        String code = p(c).getString("code", "");
        if (code.isEmpty()) return -1;
        long exp = verify(code, deviceBytes(c));
        return exp > trustedNow(c) ? exp : -1;
    }

    static long firstRun(Context c) {
        long f = p(c).getLong("first_run", 0);
        if (f == 0) { f = System.currentTimeMillis(); p(c).edit().putLong("first_run", f).apply(); }
        return f;
    }

    static boolean listHas(JSONArray a, String v) {
        if (a == null || v.isEmpty()) return false;
        for (int i = 0; i < a.length(); i++) if (norm(a.optString(i)).equals(v)) return true;
        return false;
    }

    // ---------------- verdict ----------------

    public static Verdict evaluate(Context c, JSONObject m) {
        firstRun(c);
        String dev = norm(deviceB32(c));
        String phone = norm(Proxy.phone(c));
        if (m == null) {
            // Never reached the server yet: let him in; the cached manifest applies once there is one.
            return new Verdict(OK, "", 0);
        }
        if (listHas(m.optJSONArray("banned_devices"), dev) || listHas(m.optJSONArray("banned_phones"), phone))
            return new Verdict(BANNED, m.optString("ban_message", "النسخة دي متوقفة على الجهاز ده. كلّم المطور."), 0);
        if (m.optBoolean("stopped", false) || m.optBoolean("stop", false))
            return new Verdict(STOPPED, m.optString("stop_message", "التطبيق متوقف مؤقتاً. جرّب بعدين."), 0);

        // Revocations wipe an activation made before the given time.
        long actAt = p(c).getLong("activated_at", 0);
        boolean revoke = actAt > 0 && m.optLong("revoke_all_at", 0) > actAt;
        JSONArray rv = m.optJSONArray("revoked_devices");
        for (int i = 0; rv != null && i < rv.length(); i++) {
            JSONObject o = rv.optJSONObject(i);
            if (o != null && norm(o.optString("id")).equals(dev) && o.optLong("at", Long.MAX_VALUE) > actAt && actAt > 0) revoke = true;
        }
        if (revoke) p(c).edit().remove("code").remove("activated_at").apply();

        if (!m.optBoolean("licensing_enabled", false)) return new Verdict(OK, "", 0);
        if (listHas(m.optJSONArray("exempt_phones"), phone)) return new Verdict(OK, "", 0);
        if (activeUntil(c) > 0) return new Verdict(OK, "", 0);

        int trialDays = m.optInt("trial_days", 0);
        long used = trustedNow(c) - firstRun(c);
        long left = trialDays * 86400000L - used;
        if (left > 0) return new Verdict(TRIAL, "", (int) ((left + 86399999L) / 86400000L));
        return new Verdict(NEED_CODE, m.optString("code_message",
                "انتهت الفترة التجريبية. ابعت رقم جهازك للمطور علشان ياخد كود التفعيل."), 0);
    }

    /** One line for the home footer: activation state or trial days left. */
    public static String statusLine(Context c) {
        long exp = activeUntil(c);
        if (exp == LIFETIME) return "مفعّل • مدى الحياة";
        if (exp > 0) return "مفعّل حتى " + dateOf(exp);
        JSONObject m = FileUpdate.cachedManifest(c);
        if (m == null || !m.optBoolean("licensing_enabled", false)) return "";
        Verdict v = evaluate(c, m);
        if (v.state == TRIAL) return "فترة تجريبية • باقي " + v.daysLeft + " يوم";
        return "";
    }
}
