package com.ezaza.sunedit;
import java.nio.charset.Charset;

public class Detect {
    static boolean prefix(byte[] d,String s) {
        byte[] p=s.getBytes(Charset.forName("ISO-8859-1"));
        if(d.length<p.length)return false;
        for(int i=0;i<p.length;i++)if(d[i]!=p[i])return false;
        return true;
    }
    public static String describe(byte[] d) {
        if(d.length<8)return "الملف صغير جداً. لم نعرف نوعه.";
        if(prefix(d,"db15")) {
            try {Db.parse(d);return "هذا ملف قنوات صن بلص، والتطبيق يستطيع فتحه.";}
            catch(Exception e){return "هذا ملف صن بلص، لكن التطبيق لا يستطيع فتح هذه النسخة الآن."
                +"\nعدّادات الملف: ترددات "+Db.u32(d,8)+"، تلفزيون "+Db.u32(d,12)+"، راديو "+Db.u32(d,16)
                +"، أقمار "+Db.u32(d,20)+"، وحجم الملف "+d.length+" بايت.";}
        }
        if(Chmax.looksLike(d))return "هذا ملف CHMax (.chl)، والتطبيق يستطيع فتحه.";
        if(E2.looksLike(d))return "هذا ملف قنوات Enigma2 (lamedb)، والتطبيق يستطيع تحويله.";
        if(prefix(d,"CDX\0")) {
            String h=new String(d,0,Math.min(d.length,64),Charset.forName("ISO-8859-1"));
            if(h.contains("GXDatabase"))return "هذا ملف GX (جي إكس). التطبيق لا يستطيع تعديله الآن.";
            return "التطبيق لا يدعم هذا الملف الآن. لم نتأكد من نوع المعالج.";
        }
        if(prefix(d,"SQLite format 3\0")){
            int f=SqChan.sniff(d);
            if(f==SqChan.MTK)return "هذا ملف قنوات ميديا تيك (channel.db)، والتطبيق يستطيع فتحه.";
            if(f==SqChan.KILBY||f==SqChan.LOEWE)return "هذا ملف servicelist لتلفزيون توشيبا، والتطبيق يستطيع فتحه.";
            if(f==SqChan.PROG)return "هذا ملف قاعدة بيانات توين، والتطبيق يستطيع فتحه.";
            if(f==SqChan.SRV)return "هذه قاعدة بيانات SRV (سامسونج). افتح ملف سامسونج الأصلي (zip).";
            return "هذا ملف قاعدة بيانات، لكن نوعه غير معروف لنا. التطبيق لا يعدّله.";
        }
        if(FlashDump.looks(d))return "هذه قراءة كاملة لفلاش ريسيفر صن بلص، وفيها قنوات محفوظة. التطبيق يستطيع استخراج القنوات منها وفتحها كملف قنوات عادي.";
        if(prefix(d,"DB_0"))return "هذا الملف يشبه ملفات ستارنت كاريوكي التي فحصناها. التطبيق لا يدعمه الآن.";
        if(prefix(d,"0\0IS"))return "هذا الملف يشبه ملفات المنيو الذهبي التي فحصناها. التطبيق لا يدعمه الآن.";
        String scan=new String(d,0,Math.min(d.length,4096),Charset.forName("ISO-8859-1"));
        if(scan.contains("GxLoader"))return "هذا يبدو نسخة كاملة من جهاز GX، وليس قنوات فقط. لا تستخدمه كتحديث قنوات.";
        if(prefix(d,"\252\125\252\125"))return "قد يكون هذا نسخة كاملة من الجهاز، وليس قنوات فقط. التطبيق لا يدعمه الآن.";
        if(prefix(d,"Rar!")||prefix(d,"PK\003\004"))return "هذا ملف مضغوط. فك الضغط أولاً ثم اختر ملف القنوات من داخله.";
        if((d[0]&255)==255&&(d[1]&255)==216)return "هذه صورة، وليست ملف قنوات.";
        return "لم نعرف نوع هذا الملف. لا يمكن معرفة المعالج من اسم الملف فقط.";
    }
    public static String report(byte[] d,String name) {
        return "نتيجة الفحص:\n"+describe(d)+"\nلم نعدّل الملف.\nهذا لا يعني أن الريسيفر سيقبله.";
    }
}
