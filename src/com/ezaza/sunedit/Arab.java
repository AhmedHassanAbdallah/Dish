package com.ezaza.sunedit;

import java.util.*;
import java.util.regex.*;

public class Arab {
    static final Map<String, String> D = new HashMap<>();
    static void a(String k, String v) { D.put(norm(k), v); }
    static String norm(String s) {
        s = s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        return s;
    }
    static {
        String[] p = {
            "al jazeera","الجزيرة","al jazeera mubasher","الجزيرة مباشر","aljazeera documentary","الجزيرة الوثائقية",
            "al arabiya","العربية","alarabiya","العربية","al hadath","الحدث","sky news arabia","سكاي نيوز عربية",
            "bbc arabic","بي بي سي عربي","bbc news arabic","بي بي سي عربي","france 24 arabic","فرانس 24 عربي",
            "dw arabia","دويتشه فيله عربية","rt arabic","ار تي عربي","alhurra","الحرة","al hurra","الحرة",
            "mbc","ام بي سي","mbc masr","ام بي سي مصر","mbc drama","ام بي سي دراما","mbc action","ام بي سي اكشن",
            "mbc max","ام بي سي ماكس","mbc iraq","ام بي سي العراق","mbc bollywood","ام بي سي بوليوود",
            "rotana","روتانا","rotana cinema","روتانا سينما","rotana classic","روتانا كلاسيك","rotana music","روتانا موسيقى",
            "rotana khalijia","روتانا خليجية","rotana drama","روتانا دراما","rotana comedy","روتانا كوميدي","rotana clip","روتانا كليب",
            "bein sports","بي ان سبورت","bein sport","بي ان سبورت","bein movies","بي ان موفيز","bein junior","بي ان جونيور",
            "bein sports news","بي ان سبورت نيوز","alkass","الكاس","al kass","الكاس","alkass one","الكاس 1",
            "ssc","اس اس سي","abu dhabi tv","ابوظبي","abu dhabi","ابوظبي","dubai tv","دبي","dubai sports","دبي سبورت",
            "sharjah tv","الشارقة","saudi","السعودية","saudi tv","السعودية","al ikhbariya","الاخبارية","alikhbaria","الاخبارية",
            "alikhbaria tv","الاخبارية","kuwait tv","الكويت","qatar tv","قطر","oman tv","عمان","bahrain tv","البحرين","yemen tv","اليمن",
            "nile news","النيل للاخبار","nile sport","النيل للرياضة","nile life","النيل لايف","nile cinema","النيل سينما",
            "nile comedy","النيل كوميدي","nile family","النيل للاسرة","nile culture","النيل للثقافة","nile drama","النيل دراما",
            "cbc","سي بي سي","cbc drama","سي بي سي دراما","cbc sofra","سي بي سي سفرة","cbc extra","سي بي سي اكسترا",
            "on","ون","on tv","ون","dmc","دي ام سي","dmc drama","دي ام سي دراما","al nahar","النهار","alnahar","النهار",
            "al hayat","الحياة","alhayat","الحياة","sada elbalad","صدى البلد","extra news","اكسترا نيوز",
            "lbci","ال بي سي اي","mtv lebanon","ام تي في لبنان","al jadeed","الجديد","al manar","المنار","otv","او تي في",
            "future tv","المستقبل","al sumaria","السومرية","alsumaria","السومرية","al sharqiya","الشرقية","alsharqiya","الشرقية",
            "al forat","الفرات","alforat","الفرات","al rasheed","الرشيد","iraqiya","العراقية","al iraqiya","العراقية",
            "al ghadeer","الغدير","al ahd","العهد","syria tv","سوريا","syria","سوريا","addounia","الدنيا","orient","اورينت","orient tv","اورينت",
            "roya","رؤيا","roya tv","رؤيا","roya news","رؤيا نيوز","roya kids","رؤيا كيدز","jordan tv","الاردن",
            "almamlaka","المملكة","al mamlaka","المملكة","palestine tv","فلسطين","al aqsa","الاقصى","alquds","القدس",
            "ennahar","النهار","echorouk","الشروق","wataniya","الوطنية","hannibal","حنبعل","nessma","نسمة",
            "2m","دوزيم","arryadia","الرياضية","al maghribia","المغربية","assadissa","السادسة","medi1 tv","ميدي 1 تي في","medi 1","ميدي 1",
            "majid","ماجد","almajd","المجد","al majd","المجد","almajd kids","المجد للاطفال","spacetoon","سبيس تون",
            "cartoon network arabic","كرتون نتورك بالعربية","cartoon network","كرتون نتورك","nickelodeon","نيكلوديون",
            "nick jr","نيك جونيور","disney channel","ديزني","toyor","طيور","toyor baby","طيور بيبي","toyor aljanah","طيور الجنة",
            "karameesh","كراميش","baraem","براعم","jeem","جيم","jeem tv","جيم","iqraa","اقرأ","iqraa tv","اقرأ",
            "makkah","مكة","makkah tv","قناة مكة","madina","المدينة","al madina","المدينة","quran","القرآن الكريم",
            "annas","الناس","alresalah","الرسالة","al resalah","الرسالة","alhiwar","الحوار","al hiwar","الحوار",
            "mazzika","مزيكا","melody","ميلودي","melody aflam","ميلودي افلام","melody classic","ميلودي كلاسيك","melody drama","ميلودي دراما",
            "wanasah","ونسة","sama dubai","سما دبي","nat geo abu dhabi","ناشيونال جيوغرافيك ابوظبي","national geographic","ناشيونال جيوغرافيك",
            "nat geo","ناشيونال جيوغرافيك","discovery","ديسكفري","animal planet","انيمال بلانيت","al araby","العربي","alaraby","العربي",
            "al mayadeen","الميادين","almayadeen","الميادين","al ghad","الغد","alghad","الغد","al qahera","القاهرة","al kahera wal nas","القاهرة والناس",
            "tahrir","التحرير","hona al asima","هنا العاصمة","nogoum fm","نجوم اف ام","al nahar drama","النهار دراما","al hayah drama","الحياة دراما"
        };
        for (int i = 0; i < p.length; i += 2) a(p[i], p[i + 1]);
    }

    static final Pattern CNTL = Pattern.compile("[\\p{Cntrl}]");
    static final Pattern SPACES = Pattern.compile("\\s+");

    public static String clean(String s) {
        s = CNTL.matcher(s.replace("\u0640", "")).replaceAll(" ");
        s = SPACES.matcher(s).replaceAll(" ").trim();
        return s;
    }

    // returns Arabic name or null if unknown
    public static String arabize(String name) {
        if (name == null) return null;
        String n = clean(name);
        if (n.isEmpty() || n.matches("(?s).*[\\u0600-\\u06FF].*")) return null;
        boolean hd = Pattern.compile("(?i)\\bhd\\b").matcher(n).find();
        boolean has4k = Pattern.compile("(?i)\\b4k\\b").matcher(n).find();
        String learned = Learned.get(n);
        if (learned != null && !learned.isEmpty()) return learned;
        String k = norm(n);
        k = k.replaceAll("(hd|sd|4k)$", "");
        String digits = "";
        Matcher m = Pattern.compile("^(.*?)(\\d+)$").matcher(k);
        String base = k;
        String v = lookup(k);
        if (v == null && m.matches()) {
            base = m.group(1);
            digits = m.group(2);
            v = lookup(base);
        }
        if (v == null) return null;
        StringBuilder sb = new StringBuilder(v);
        if (!digits.isEmpty()) sb.append(' ').append(digits);
        if (has4k) sb.append(" 4K"); else if (hd) sb.append(" HD");
        return sb.toString();
    }

    /** Tatweel (ـ) stretching in the arabize preview is off unless config.json turns it on. */
    public static final boolean TATWEEL_DEFAULT = false;

    static final Pattern ARABIC = Pattern.compile("[\\u0600-\\u06FF\\u0750-\\u077F\\uFB50-\\uFDFF\\uFE70-\\uFEFF]");

    public static boolean looksArabic(String s) { return s != null && ARABIC.matcher(s).find(); }

    /** Extra words from config.json ("arabize.words") win over the built-in dictionary. */
    static Object wordsSrc;
    static Map<String, String> words = new HashMap<>();

    static synchronized String lookup(String k) {
        Object src = RemoteConfig.at("arabize.words");
        if (src != wordsSrc) {
            wordsSrc = src;
            Map<String, String> w = new HashMap<>();
            if (src instanceof org.json.JSONObject) {
                org.json.JSONObject o = (org.json.JSONObject) src;
                for (Iterator<String> it = o.keys(); it.hasNext(); ) {
                    String key = it.next();
                    String val = o.optString(key, "");
                    if (!val.isEmpty()) w.put(norm(key), val);
                }
            }
            words = w;
        }
        String v = words.get(k);
        return v != null ? v : D.get(k);
    }

    static final Pattern TEST =Pattern.compile("(?iu)^\\s*(test(card)?\\b.*|test[ _-]?card.*|service[ _-]?\\d.*|service\\s*|spare\\b.*|demo\\b.*|null|no name|unknown|empty|legacy.*)?\\s*$");
    static final Pattern ADULT = Pattern.compile("(?iu)(xxx|porn|adult|erotic|playboy|hustler|penthouse|barely legal|brazzers|dorcel|red ?light|\\bsex\\b|sexy|سكس|جنس|اباح|إباح|للكبار)");

    public static boolean isTest(String n) { return TEST.matcher(n).matches(); }
    public static boolean isAdult(String n) { return ADULT.matcher(n).find(); }
}
