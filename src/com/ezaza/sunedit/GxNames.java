package com.ezaza.sunedit;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.nio.charset.Charset;

/** Read-only GX V66.05 variant with verified name offset 42. */
public class GxNames {
    private byte[] original,body;
    private final List<int[]> slots=new ArrayList<>();
    public final List<String> tv=new ArrayList<>(),radio=new ArrayList<>();
    public static GxNames parse(byte[] raw)throws Exception {
        if(raw.length<66 || !Detect.prefix(raw,"CDX\0"))throw new Exception("ليس ملف جي إكس المعروف");
        String h=new String(raw,4,20,Charset.forName("ISO-8859-1"));
        boolean wide=h.startsWith("GXDatabaseV66.05.sdx") && Db.u16(raw,44)==432 && Db.u16(raw,46)==496 && Db.u16(raw,50)==16;
        boolean compact=h.startsWith("GXDatabaseV66.05.sdx") && Db.u16(raw,44)==424 && Db.u16(raw,46)==420 && Db.u16(raw,50)==8;
        boolean legacy=h.startsWith("GXDatabaseV1.00.sdx")&&Db.u16(raw,44)==420&&Db.u16(raw,46)==416;
        if(!wide&&!compact&&!legacy)throw new Exception("هذه النسخة من جي إكس لم تدعم بعد");
        int nameOffset=wide?42:legacy?36:35;
        int nt=Db.u16(raw,36),nr=Db.u16(raw,38);
        if(nt+nr==0||nt+nr>20000)throw new Exception("عدد قنوات غير معروف");
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        try(InflaterInputStream in=new InflaterInputStream(new ByteArrayInputStream(raw,64,raw.length-64))) {
            byte[] buf=new byte[8192];int n;
            while((n=in.read(buf))!=-1){out.write(buf,0,n);if(out.size()>10000000)throw new Exception("الملف كبير جداً");}
        }
        byte[] d=out.toByteArray();
        if(d.length+(wide?24:0)!=Db.u32(raw,28))throw new Exception("حجم الملف لا يطابق بياناته");
        List<Integer> starts=new ArrayList<>();
        for(int p=0;p+4<d.length;p++)if(d[p]==0x55&&d[p+1]==0x55&&d[p+2]==0&&d[p+3]==0)starts.add(p);
        if(starts.size()!=nt+nr)throw new Exception("بنية مختلفة؛ لن نخمن أسماء القنوات");
        GxNames g=new GxNames();g.original=raw.clone();g.body=d;
        for(int i=0;i<starts.size();i++){
            int p=starts.get(i),length=Db.u8(d,p+4),end=p+nameOffset+1+length-1;
            int bound=i+1<starts.size()?starts.get(i+1):d.length;
            if(length<1||length>80||end>bound||p+nameOffset>=d.length)throw new Exception("اسم غير معروف البنية");
            int selector=Db.u8(d,p+nameOffset),nameStart=p+nameOffset+1;
            if(legacy && selector>=32 && selector<127){selector=1;nameStart--;end++;}
            if(selector!=1&&selector!=6)throw new Exception("ترميز اسم غير مدعوم");
            int e=nameStart;while(e<end&&d[e]!=0)e++;
            for(int j=nameStart;j<e;j++)if(Db.u8(d,j)<32)throw new Exception("اسم غير صالح");
            String name=new String(d,nameStart,e-nameStart,Charset.forName(selector==6?"windows-1256":"ISO-8859-1"));
            g.slots.add(new int[]{nameStart,e-nameStart,selector});
            (i<nt?g.tv:g.radio).add(name);
        }
        return g;
    }
    public int capacity(int index){return slots.get(index)[1];}
    public void rename(int index,String name)throws Exception {
        int[] slot=slots.get(index);
        Charset cs=Charset.forName(slot[2]==6?"windows-1256":"ISO-8859-1");
        java.nio.ByteBuffer encoded=cs.newEncoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
            .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT).encode(java.nio.CharBuffer.wrap(name));
        byte[] data=new byte[encoded.remaining()];encoded.get(data);
        if(data.length!=slot[1])throw new Exception("الاسم الجديد يجب أن يكون بنفس عدد بايتات الاسم القديم: "+slot[1]);
        for(byte b:data)if((b&255)<32)throw new Exception("الاسم يحتوي حروفاً غير مقبولة");
        System.arraycopy(data,0,body,slot[0],data.length);
        if(index<tv.size())tv.set(index,name);else radio.set(index-tv.size(),name);
    }
    public byte[] write()throws Exception {
        ByteArrayOutputStream stream=new ByteArrayOutputStream();
        try(DeflaterOutputStream zip=new DeflaterOutputStream(stream,new Deflater(6))) {zip.write(body);}
        byte[] compressed=stream.toByteArray(),result=Arrays.copyOf(original,64+compressed.length);
        Db.w32(result,56,compressed.length);System.arraycopy(compressed,0,result,64,compressed.length);
        GxNames.parse(result);return result;
    }
}
