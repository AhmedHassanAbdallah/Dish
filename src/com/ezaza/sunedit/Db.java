package com.ezaza.sunedit;

import java.nio.charset.Charset;
import java.util.*;

public class Db {
    static final int[] TP52={0,1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,20,21,24,25,26,27,28,29,30,31,32,33,34,35,36,37,38,39,40,41,42,43,44,45,46,47,48,49,50,51,16,17,18,19,22,23};
    public int satExtra=0;
    public byte[] extra=new byte[0];
    static final int[] TP36C={16,17,18,19,20,21,22,23,24,25,26,27,28,29,30,31,4,5,8,9,10,11,12,13,0,1,2,3,32,33,14,15,34,35,6,7};
    public byte[] hdr = new byte[24];
    public List<byte[]> sats = new ArrayList<>();
    public List<byte[]> tps = new ArrayList<>();
    public List<byte[]> tv = new ArrayList<>();
    public List<byte[]> radio = new ArrayList<>();
    public boolean utf8Names = false, nameFirst = false, mixedCombo = false;
    public int rec = 92, radRec = 92, satSz = 36, tpSz = 36, satPre = 0;

    public static int u8(byte[] b, int o) { return b[o] & 0xff; }
    public static int u16(byte[] b, int o) { return (b[o] & 0xff) | ((b[o + 1] & 0xff) << 8); }
    public static long u32(byte[] b, int o) { return (u16(b, o) | ((long) u16(b, o + 2) << 16)); }
    public static void w16(byte[] b, int o, int v) { b[o] = (byte) v; b[o + 1] = (byte) (v >> 8); }
    public static void w32(byte[] b, int o, long v) { w16(b, o, (int) (v & 0xffff)); w16(b, o + 2, (int) ((v >> 16) & 0xffff)); }

    public static Db parse(byte[] d) throws Exception {
        if (d.length < 24 || d[0] != 'd' || d[1] != 'b' || d[2] != '1' || d[3] != '5')
            throw new Exception("ليس ملف قنوات صن بلص (db15)");
        Db db = new Db();
        System.arraycopy(d, 0, db.hdr, 0, 24);
        int tpn = (int) u32(d, 8), tvn = (int) u32(d, 12), rn = (int) u32(d, 16), sn = (int) u32(d, 20);
        if (sn > 5000 || tpn > 50000 || tvn > 100000 || rn > 100000) throw new Exception("ليس ملف صن بلص");
        int[] SS = {36, 32}, TS = {36, 32, 20, 16};
        boolean found = false;
        for (int ss : SS) for (int ts : TS) {
            if (found) break;
            long base = 24L + (long) ss * sn + (long) ts * tpn;
            long rest = d.length - base;
            if (rest <= 0 && tvn + rn > 0) continue;
            // plausibility of first transponders (frequency in MHz)
            boolean tpok = true;
            int fo = ts >= 32 ? 16 : (ts == 20 ? 4 : 0);
            for (int i = 0; i < Math.min(tpn, 20) && tpok; i++) {
                int q = (int) (24 + (long) ss * sn + (long) i * ts) + fo;
                int f = u16(d, q);
                if (f != 0 && (f < 2800 || f > 14000)) tpok = false;
            }
            if (!tpok) continue;
            for (int a = 84; a <= 140 && !found; a += 2) {
                long rem = rest - (long) a * tvn;
                if (rem < 0) break;
                int b2;
                if (rn == 0) { if (rem != 0) continue; b2 = a; }
                else { if (rem % rn != 0) continue; long bb = rem / rn; if (bb < 84 || bb > 140) continue; b2 = (int) bb; }
                boolean ok = true;
                for (int i = 0; i < Math.min(tvn, 300) && ok; i++) if (u8(d, (int) (base + (long) i * a + 1)) != 1) ok = false;
                for (int i = 0; i < Math.min(rn, 100) && ok; i++) if (u8(d, (int) (base + (long) tvn * a + (long) i * b2 + 1)) != 2) ok = false;
                if (!ok) continue;
                db.satSz = ss; db.tpSz = ts; db.rec = a; db.radRec = b2;
                found = true;
            }
        }
        if (!found) {
            // Verified Combo 4M and Siga variants: 32-byte satellites,
            // 52-byte transponders, 40-byte name followed by flags.
            long base = 24L + 32L * sn + 52L * tpn;
            for (int size : new int[]{108,116}) {
                if (base + (long)size * (tvn + rn) != d.length) continue;
                boolean ok = true;
                for (int i=0;i<tvn+rn && ok;i++) {
                    int off=(int)(base+(long)i*size);
                    if (u8(d,off+41)!=(i<tvn?1:2) || u16(d,off+44)>=tpn) ok=false;
                }
                for (int i=0;i<tpn && ok;i++) {
                    int off=24+32*sn+52*i;
                    int f=u16(d,off+20);
                    if ((f!=0 && (f<2800 || f>14000)) || u16(d,off+26)>=sn) ok=false;
                }
                if (!ok) continue;
                db.satSz=32;db.tpSz=52;db.rec=size;db.radRec=size;db.nameFirst=true;found=true;break;
            }
        }
        if (!found) for(int ext:new int[]{0,4}) {
            long base=24L+32L*sn+ext+36L*tpn;
            if(base+112L*(tvn+rn)!=d.length) continue;
            boolean ok=true;
            for(int i=0;i<tvn+rn && ok;i++) {
                int off=(int)(base+112L*i);
                if(u8(d,off+41)!=(i<tvn?1:2)||u16(d,off+44)>=tpn)ok=false;
            }
            for(int i=0;i<tpn && ok;i++) {
                int off=24+32*sn+ext+36*i, f=u16(d,off+4);
                if((f!=0 && (f<2800||f>14000)) || u16(d,off+10)>=sn) ok=false;
            }
            if(!ok)continue;
            db.satSz=32;db.tpSz=36;db.rec=112;db.radRec=112;
            db.nameFirst=true;db.satExtra=ext;found=true;break;
        }
        if(!found) {
            long base=24L+32L*sn+52L*tpn;long pos=base;boolean ok=base<d.length;
            int normal=0,alternate=0;
            for(int i=0;i<tvn+rn && ok;i++) {
                if(pos+92>d.length){ok=false;break;}
                int p2=(int)pos,kind=i<tvn?1:2;
                boolean alt=pos+112<=d.length && u8(d,p2+41)==kind && u16(d,p2+44)<tpn;
                boolean std=u8(d,p2+1)==kind && u16(d,p2+44)<tpn;
                if(alt==std){ok=false;break;}
                if(alt){alternate++;pos+=112;}else{normal++;pos+=92;}
            }
            for(int i=0;i<tpn && ok;i++) {
                int p2=24+32*sn+52*i,f=u16(d,p2+20);
                if((f!=0&&(f<2800||f>14000))||u16(d,p2+26)>=sn)ok=false;
            }
            if(ok&&pos==d.length&&normal>0&&alternate>0){db.satSz=32;db.tpSz=52;db.rec=112;db.radRec=92;db.nameFirst=true;db.mixedCombo=true;found=true;}
        }
        if (!found) throw new Exception("نوع ملف صن بلص غير معروف بعد (تخطيط مختلف)");
        int p = 24;
        boolean pre1 = db.satSz < 36 && sn > 0 && u8(d, p + 3) != 0;
        db.satPre = pre1 ? 1 : 0;
        for (int i = 0; i < sn; i++) {
            byte[] x = new byte[36];
            if (db.nameFirst) {
                System.arraycopy(d,p,x,0,20);System.arraycopy(d,p+20,x,24,12);
            } else System.arraycopy(d, p, x, db.satPre, db.satSz);
            db.sats.add(x); p += db.satSz;
        }
        db.extra=Arrays.copyOfRange(d,p,p+db.satExtra);p+=db.satExtra;
        for (int i = 0; i < tpn; i++) {
            byte[] x = new byte[db.tpSz == 52 ? 52 : 36];
            if (db.tpSz == 52) { for(int j=0;j<52;j++) x[j]=d[p+TP52[j]]; }
            else if(db.nameFirst && db.tpSz==36) {for(int j=0;j<36;j++)x[j]=d[p+TP36C[j]];}
            else if (db.tpSz <= 20) System.arraycopy(d, p, x, db.tpSz == 20 ? 12 : 16, db.tpSz);
            else System.arraycopy(d, p, x, 0, Math.min(36, db.tpSz));
            db.tps.add(x); p += db.tpSz;
        }
        for (int i = 0; i < tvn; i++) { int size=db.mixedCombo?(u8(d,p+41)==1?112:92):db.rec;db.tv.add(Arrays.copyOfRange(d,p,p+size));p+=size; }
        for (int i = 0; i < rn; i++) { int size=db.mixedCombo?(u8(d,p+41)==2?112:92):db.radRec;db.radio.add(Arrays.copyOfRange(d,p,p+size));p+=size; }
        if (db.nameFirst) {
            for (List<byte[]> list : Arrays.asList(db.tv,db.radio)) for(byte[] c:list) {
                if(db.mixedCombo && c.length==92)continue;
                byte[] old=c.clone();c[0]=old[40];c[1]=old[41];System.arraycopy(old,0,c,2,40);
            }
        }
        // These NET layouts use selector 02 followed by UTF-8, not ISO-8859-6.
        if (db.satSz == 32 && db.tpSz == 20 && db.rec == 104) db.utf8Names = true;
        return db;
    }

    public int fixReadyNilesatLabel() {
        int count=0;
        for(int i=0;i<sats.size();i++) {
            byte[] old=sats.get(i);
            String name=java.text.Normalizer.normalize(decode(old,4,20),java.text.Normalizer.Form.NFKC)
                .replace("ـ", "").replaceAll("\\s+", "").trim();
            if(!name.equals("سميررشوان") || u32(old,24)!=70 || (old[0]&0x10)==0)continue;
            byte[] corrected=old.clone();Arrays.fill(corrected,4,24,(byte)0);
            byte[] encoded=encode("نايل سات",nameFirst?16:20);
            System.arraycopy(encoded,0,corrected,4,encoded.length);sats.set(i,corrected);count++;
        }
        return count;
    }

    public byte[] write() {
        int n = 24 + satExtra + satSz * sats.size() + tpSz * tps.size();
        for (byte[] c : tv) n += c.length;
        for (byte[] c : radio) n += c.length;
        byte[] o = new byte[n];
        System.arraycopy(hdr, 0, o, 0, 24);
        w32(o, 8, tps.size()); w32(o, 12, tv.size()); w32(o, 16, radio.size()); w32(o, 20, sats.size());
        int p = 24;
        for (byte[] b : sats) {
            if(nameFirst) {System.arraycopy(b,0,o,p,20);System.arraycopy(b,24,o,p+20,12);}
            else System.arraycopy(b, satPre, o, p, satSz);p+=satSz;
        }
        System.arraycopy(extra,0,o,p,extra.length);p+=extra.length;
        for (byte[] b : tps) {
            if (tpSz == 52) { for(int j=0;j<52;j++) o[p+TP52[j]]=b[j]; }
            else if(nameFirst && tpSz==36) {for(int j=0;j<36;j++)o[p+TP36C[j]]=b[j];}
            else if (tpSz <= 20) System.arraycopy(b, tpSz == 20 ? 12 : 16, o, p, tpSz);
            else System.arraycopy(b, 0, o, p, Math.min(36, tpSz));
            p += tpSz;
        }
        for (byte[] b : tv) { if (nameFirst && (!mixedCombo || b.length==112)) {
                byte[] raw=b.clone();System.arraycopy(b,2,raw,0,40);raw[40]=b[0];raw[41]=b[1];
                System.arraycopy(raw,0,o,p,b.length);
            } else System.arraycopy(b, 0, o, p, b.length); p += b.length; }
        for (byte[] b : radio) { if (nameFirst && (!mixedCombo || b.length==112)) {
                byte[] raw=b.clone();System.arraycopy(b,2,raw,0,40);raw[40]=b[0];raw[41]=b[1];
                System.arraycopy(raw,0,o,p,b.length);
            } else System.arraycopy(b, 0, o, p, b.length); p += b.length; }
        return o;
    }

    // ---- text ----
    public static String decode(byte[] b, int off, int len) {
        int end = off;
        while (end < off + len && b[end] != 0) end++;
        int n = end - off;
        if (n == 0) return "";
        int first = b[off] & 0xff;
        String cs = "ISO-8859-1";
        int start = off;
        if (first < 0x20) {
            if (first >= 1 && first <= 0x0b && first != 0x0) {
                cs = "ISO-8859-" + (first + 4);
                start = off + 1;
            } else if (first == 0x10 && n >= 3) {
                cs = "ISO-8859-" + (b[off + 2] & 0xff);
                start = off + 3;
            } else start = off + 1;
        }
        // Inspect before removing DVB control bytes: UTF-8 continuation bytes
        // overlap 80-9f. Some supplied NET names end in an incomplete character.
        String utf = utf8Text(b, start, end);
        if ((first == 2 || first == 0x15) && utf != null) return utf;
        byte[] t = new byte[end - start];
        int k = 0;
        for (int i = start; i < end; i++) {
            int c = b[i] & 0xff;
            if (c >= 0x80 && c <= 0x9f) continue;
            t[k++] = b[i];
        }
        try {
            return new String(t, 0, k, Charset.forName(cs));
        } catch (Exception e) {
            return new String(t, 0, k, Charset.forName("ISO-8859-1"));
        }
    }

    static String utf8Text(byte[] b, int start, int end) {
        for (int cut = 0; cut <= 3 && end - cut > start; cut++) {
            try {
                String s = Charset.forName("UTF-8").newDecoder()
                    .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                    .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                    .decode(java.nio.ByteBuffer.wrap(b, start, end - cut - start)).toString();
                boolean arabic = false;
                for (int i = 0; i < s.length(); i++)
                    if (s.charAt(i) >= '\u0600' && s.charAt(i) <= '\u06ff') arabic = true;
                if (!arabic) return null;
                if (cut > 0) {
                    int lead = b[end - cut] & 255;
                    int needed = lead >= 0xc2 && lead <= 0xdf ? 2 :
                        lead >= 0xe0 && lead <= 0xef ? 3 : lead >= 0xf0 && lead <= 0xf4 ? 4 : 0;
                    if (needed <= cut) return null;
                    for (int j = end - cut + 1; j < end; j++)
                        if ((b[j] & 0xc0) != 0x80) return null;
                }
                return s;
            } catch (Exception ignored) { }
        }
        return null;
    }

    public byte[] withChannelName(byte[] c, String name) {
        if (nameFirst && (!mixedCombo || c.length==112)) {
            byte[] n=c.clone();Arrays.fill(n,2,42,(byte)0);
            byte[] a=encode(name,40);System.arraycopy(a,0,n,2,a.length);return n;
        }
        if (!utf8Names) return withName(c, name);
        byte[] n = c.clone();
        Arrays.fill(n, 2, 44, (byte) 0);
        if (isLatin(name)) {
            byte[] a = encode(name, 42);
            System.arraycopy(a, 0, n, 2, a.length);
        } else {
            n[2] = 2;
            int pos = 3;
            for (int i = 0; i < name.length();) {
                int cp = name.codePointAt(i);
                byte[] a = new String(Character.toChars(cp)).getBytes(Charset.forName("UTF-8"));
                if (pos + a.length > 43) break;
                System.arraycopy(a, 0, n, pos, a.length);
                pos += a.length; i += Character.charCount(cp);
            }
        }
        return n;
    }

    public static boolean isLatin(String s) {
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) > 0xff) return false;
        return true;
    }

    public static byte[] encode(String s, int max) {
        byte[] r;
        if (isLatin(s)) {
            r = s.getBytes(Charset.forName("ISO-8859-1"));
        } else {
            byte[] a = s.getBytes(Charset.forName("ISO-8859-6"));
            r = new byte[a.length + 1];
            r[0] = 2;
            System.arraycopy(a, 0, r, 1, a.length);
        }
        if (r.length > max - 1) r = Arrays.copyOf(r, max - 1);
        return r;
    }

    // ---- channel accessors ----
    public static String chName(byte[] c) { return decode(c, 2, 42); }
    public static byte[] withName(byte[] c, String name) {
        byte[] n = c.clone();
        Arrays.fill(n, 2, 44, (byte) 0);
        byte[] e = encode(name, 42);
        System.arraycopy(e, 0, n, 2, e.length);
        return n;
    }
    public static int chTp(byte[] c) { return u16(c, 44); }
    public static int chSid(byte[] c) { return u16(c, 46); }
    public static int chFav(byte[] c) { return u8(c, 52); }
    public static boolean chScr(byte[] c) { return (u8(c, 53) & 0x10) != 0; }
    public static boolean chHd(byte[] c) { return (u16(c, 54) & 1) != 0; }
    public static byte[] withFav(byte[] c, int f) { byte[] n = c.clone(); n[52] = (byte) f; return n; }

    public static final int[] FAV_VAL = {0, 1, 2, 4, 8, 16, 32, 64, 128};
    public static final String[] FAV_NAME = {"بدون", "أخبار", "علوم", "رياضة", "أفلام", "أطفال", "موسيقى", "أزياء", "مال"};
    public static String favName(int v) {
        for (int i = 0; i < FAV_VAL.length; i++) if (FAV_VAL[i] == v) return FAV_NAME[i];
        return "";
    }

    public byte[] tpOf(byte[] c) { int i = chTp(c); return i < tps.size() ? tps.get(i) : null; }
    public int satIndexOf(byte[] c) { byte[] t = tpOf(c); return t == null ? 9999 : u16(t, 20); }
    public String satName(int i) { return i >= 0 && i < sats.size() ? decode(sats.get(i), 4, 20) : "?"; }
    public String tpText(byte[] c) {
        byte[] t = tpOf(c);
        if (t == null) return "";
        return u16(t, 16) + (u8(t, 24) == 1 ? " H " : " V ") + u16(t, 18);
    }
    public String satOf(byte[] c) { return satName(satIndexOf(c)); }
}
