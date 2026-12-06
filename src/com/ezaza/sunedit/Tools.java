package com.ezaza.sunedit;

import java.util.*;

public class Tools {
    public static final String TAT = "\u0640";

    public static boolean isAr(char c) { return c >= 0x0621 && c <= 0x064A; }
    public static boolean hasAr(String s) { for (int i = 0; i < s.length(); i++) if (isAr(s.charAt(i))) return true; return false; }
    static final String CONN = "بتثجحخسشصضطظعغفقكلمنهيئ";
    static boolean connects(char c) { return CONN.indexOf(c) >= 0; }

    public static String strip(String s) { return s.replace(TAT, "").replaceAll("\\s+", " ").trim(); }

    // lengthen to 'target' characters by inserting kashida between connecting Arabic letters
    public static String kashida(String s, int target, int max) {
        String b = strip(s);
        if (target > max) target = max;
        return pad(b, target - b.length(), max);
    }

    /** Approximate on-screen width units of one character on the receivers' OSD Arabic font. */
    public static final int W_TAT = 6;

    static int glyphW(char c) {
        if (c == '\u0640') return W_TAT;
        if (c == ' ') return 4;
        switch (c) {
            case 'ا': case 'أ': case 'إ': case 'آ': case 'د': case 'ذ':
            case 'ر': case 'ز': case 'و': case 'ؤ': case 'ء': case 'ة':
            case 'ى':
                return 5;   // alef, dal, reh, waw and friends: narrow
            case 'م': case 'ع': case 'غ': case 'ح': case 'خ': case 'ج':
            case 'ه':
                return 8;   // meem, ain, ghain, hah, khah, jeem, heh: wide
            default:
                return 7;
        }
    }

    /** Approximate rendered width of a name, tatweel included. */
    public static int widthOf(String s) {
        int w = 0;
        for (int i = 0; i < s.length(); i++) w += glyphW(s.charAt(i));
        return w;
    }

    /** Like kashida, but pads until the approximate on-screen width reaches targetW. */
    public static String kashidaWidth(String s, int targetW, int max) {
        String b = strip(s);
        int need = (int) Math.round((targetW - widthOf(b)) / (double) W_TAT);
        if (need <= 0) return b;
        return pad(b, need, max);
    }

    /** Insert 'need' tatweels spread over the connecting slots of b. */
    static String pad(String b, int need, int max) {
        if (b.length() + need > max) need = max - b.length();
        if (need <= 0) return b;
        List<Integer> slots = new ArrayList<>();
        for (int i = 0; i + 1 < b.length(); i++)
            if (connects(b.charAt(i)) && isAr(b.charAt(i + 1))) slots.add(i);
        if (slots.isEmpty()) return b;
        int n = slots.size();
        int[] cnt = new int[n];
        int base = need / n, rem = need % n;
        for (int i = 0; i < n; i++) cnt[i] = base;
        for (int k = 0; k < rem; k++) cnt[(int) ((k + 0.5) * n / rem) % n]++;
        StringBuilder sb = new StringBuilder();
        int si = 0;
        for (int i = 0; i < b.length(); i++) {
            sb.append(b.charAt(i));
            if (si < n && slots.get(si) == i) {
                for (int k = 0; k < cnt[si]; k++) sb.append(TAT);
                si++;
            }
        }
        return sb.toString();
    }

    public static String beautify(String s) {
        s = Arab.clean(s).replace('\u06CC', '\u064A').replace('\u06A9', '\u0643');
        String[] w = s.split(" ");
        StringBuilder sb = new StringBuilder();
        for (String x : w) {
            if (sb.length() > 0) sb.append(' ');
            if (x.length() > 3 && x.equals(x.toUpperCase(Locale.ROOT)) && x.matches("[A-Z]+"))
                x = x.substring(0, 1) + x.substring(1).toLowerCase(Locale.ROOT);
            sb.append(x);
        }
        return sb.toString();
    }

    // ---- categories ----
    public static class Cat {
        public String name; public int fav; public String[] keys; public boolean on = true;
        Cat(String n, int f, String... k) { name = n; fav = f; keys = k; }
        public boolean match(String low) { for (String k : keys) if (low.contains(k)) return true; return false; }
    }

    public static List<Cat> defaultCats() {
        List<Cat> l = new ArrayList<>();
        l.add(new Cat("أخبار", 1, "news", "أخبار", "اخبار", "نيوز", "jazeera", "الجزيرة", "arabiya", "العربية", "hadath", "الحدث", "alhurra", "الحرة", "mubasher", "مباشر", "cnn", "bbc", "france 24", "dw ", "rt "));
        l.add(new Cat("دينية", 0, "quran", "قرآن", "قران", "iqraa", "اقرأ", "اقرا", "makkah", "مكة", "madina", "المدينة", "sunnah", "السنة", "resalah", "الرسالة", "islam", "إسلام", "اسلام", "god", "christ", "كنيسة", "annas", "الناس", "rahma", "رحمة", "nas ", "ناس"));
        l.add(new Cat("رياضة", 4, "sport", "سبورت", "bein", "بي ان", "alkass", "الكاس", "ssc", "اس اس سي", "eurosport", "dazn", "match", "ماتش", "كأس", "football", "arryadia", "الرياضية", "bola"));
        l.add(new Cat("أطفال", 16, "kids", "cartoon", "toon", "كرتون", "أطفال", "اطفال", "kid", "baby", "بيبي", "toyor", "طيور", "karameesh", "كراميش", "baraem", "براعم", "jeem", "جيم", "nick", "disney", "ديزني", "majid", "ماجد", "boomerang", "junior", "جونيور", "spacetoon", "سبيس"));
        l.add(new Cat("أفلام", 8, "movie", "film", "cinema", "أفلام", "افلام", "سينما", "aflam", "hbo", "osn movies", "action", "اكشن", "starz", "cine"));
        l.add(new Cat("مسلسلات ودراما", 0, "drama", "دراما", "مسلسل", "series", "novela", "turk", "تركي"));
        l.add(new Cat("موسيقى", 32, "music", "موسيقى", "mazzika", "مزيكا", "melody", "ميلودي", "clip", "كليب", "اغاني", "أغاني", "rotana music", "روتانا موسيقى", "mtv", "wanasa", "ونسة", "fm ", " fm", "radio"));
        l.add(new Cat("وثائقية", 2, "documentary", "وثائقي", "discovery", "ديسكفري", "nat geo", "geographic", "جيوغرافيك", "animal", "history", "love nature", "science", "علوم"));
        return l;
    }

    public static int classify(List<Cat> cats, String name) {
        String low = Arab.clean(name).toLowerCase(Locale.ROOT);
        for (int i = 0; i < cats.size(); i++) if (cats.get(i).on && cats.get(i).match(low)) return i;
        return -1;
    }
}
