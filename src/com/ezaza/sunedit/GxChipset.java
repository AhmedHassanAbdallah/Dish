package com.ezaza.sunedit;
import java.util.List;
public class GxChipset implements Chipset {
 public String id(){return "gx";}public String title(){return "GX (جي إكس)";}
 public String subtitle(){return "يعمل الآن";}
 public String example(){return "يفتح في المحرر الكامل مثل صن بلص: أدوات الأسماء والترتيب والحذف والمعاينة. أدوات الأقمار والترددات والمفضلة غير متاحة لهذه الصيغة بعد. النسخ المدعومة: V66.05 وV1.00.";}
 public boolean active(){return true;}public boolean detect(byte[]d){return Detect.prefix(d,"CDX\0");}
 public Object parse(byte[]d)throws Exception{return GxDb.parse(d);}
 public List<byte[]> channels(Object m,boolean r){return null;}public List<byte[]> transponders(Object m){return null;}public List<byte[]> satellites(Object m){return null;}
 public byte[] write(Object m){return ((GxDb)m).write();}
}
