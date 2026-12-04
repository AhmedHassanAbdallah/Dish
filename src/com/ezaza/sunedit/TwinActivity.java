package com.ezaza.sunedit;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import java.io.*;
import java.util.*;

/** Editor for Twin-type receivers: SQLite channel database. Works on a private copy, saves to a NEW file. */
public class TwinActivity extends Activity {
    static final int REQ_SAVE = 7;
    SQLiteDatabase sq;
    File work;
    Chmax chmax;
    Montage montage;
    byte[] montageRaw;
    boolean montageBackupDone;
    byte[] chmaxRaw;
    boolean chmaxBackupDone;
    Tll tll;
    byte[] samsungZip;
    List<Chmax.Obj> chRows = new ArrayList<>();
    List<Montage.Ch> mRows = new ArrayList<>();
    List<Tll.Channel> tllRows = new ArrayList<>();
    boolean radio = false, dirty = false;
    String query = "";
    List<long[]> rows = new ArrayList<>(); // id
    List<String> names = new ArrayList<>();
    List<String> sats = new ArrayList<>();
    BaseAdapter ad;
    TextView info, tabTv, tabRadio;
    String fileName;
    int fam = SqChan.NONE;
    AndroidDb adb;
    List<SqChan.Item> sqItems = new ArrayList<>();

    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    GradientDrawable rr(int c, int r) { GradientDrawable g = new GradientDrawable(); g.setColor(c); g.setCornerRadius(dp(r)); return g; }

    TextView btn(String s, boolean filled) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(14); t.setGravity(Gravity.CENTER);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(filled ? 0xFFFFFFFF : Theme.PUR);
        t.setBackground(rr(filled ? Theme.PUR : Theme.PUR_L, 12));
        t.setPadding(dp(10), dp(10), dp(10), dp(10));
        return t;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTheme(Theme.dark(this) ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
        Theme.apply(this);
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, new OnBackInvokedCallback() {
                @Override public void onBackInvoked() { leaveTwinScreen(); }
            });
        }
        String path = getIntent().getStringExtra("path");
        fileName = getIntent().getStringExtra("name");
        work = new File(path);
        try {
            byte[] probe = Library.readFile(work);
            if (Tll.looksLike(probe)) {
                tll = Tll.parse(probe);
            } else if (SamsungZip.looksLike(probe)) {
                samsungZip = probe;
                File dbFile = new File(getCacheDir(), "samsung_work.db");
                FileOutputStream fo = new FileOutputStream(dbFile);
                fo.write(SamsungZip.dvbs(probe)); fo.close();
                work = dbFile;
                sq = SQLiteDatabase.openDatabase(work.getPath(), null, SQLiteDatabase.OPEN_READWRITE);
                sq.rawQuery("select count(*) from SRV", null).close();
            } else if (Chmax.looksLike(probe)) {
                chmax = Chmax.parse(probe);
                chmaxRaw = probe;
            } else if (Montage.looksLike(probe)) {
                montage = Montage.parse(probe);
                montageRaw = probe;
            } else {
                sq = SQLiteDatabase.openDatabase(work.getPath(), null, SQLiteDatabase.OPEN_READWRITE);
                adb = new AndroidDb();
                fam = SqChan.detect(adb);
                if (fam == SqChan.NONE) {
                    Toast.makeText(this, "هذه قاعدة بيانات، لكن نوعها غير معروف لنا.\nلم نعدّل الملف.", Toast.LENGTH_LONG).show();
                    finish();
                    return;
                }
                if (fam == SqChan.SRV) {
                    Toast.makeText(this, "هذه قاعدة بيانات SRV (سامسونج).\nافتح ملف سامسونج الأصلي (zip).", Toast.LENGTH_LONG).show();
                    finish();
                    return;
                }
                if (fam == SqChan.PROG) sq.rawQuery("select count(*) from program_table", null).close();
            }
        } catch (Exception e) {
            Toast.makeText(this, "تعذر فتح الملف: " + e.getMessage(), Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        Theme.applyBackground(root);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setFitsSystemWindows(true);
        root.setPadding(dp(10), dp(14), dp(10), dp(10));
        TextView ttl = new TextView(this);
        ttl.setText((tll != null ? "LG: " : samsungZip != null ? "Samsung: " : chmax != null ? "CHMax: " : montage != null ? "مونتاج: " : SqChan.editable(fam) ? SqChan.label(fam) + ": " : "توين: ") + fileName);
        ttl.setTextSize(18); ttl.setTypeface(Typeface.DEFAULT_BOLD); ttl.setTextColor(Theme.TXT);
        root.addView(ttl);
        TextView warn = new TextView(this);
        warn.setText(tll != null ? "دعم LG TLL غير مجرّب على شاشة. الملف الأصلي لا يتغيّر، والحفظ بملف جديد." : samsungZip != null ? "دعم Samsung غير مجرّب على شاشة. الملف الأصلي لا يتغيّر، والحفظ بملف جديد." : chmax != null ? "دعم CHMax غير مجرّب على جهاز. الملف الأصلي لا يتغيّر، والحفظ بملف جديد." : montage != null ? "مونتاج: تعديل الاسم والنقل والحذف. الملف الأصلي لا يتغيّر، والحفظ بملف جديد، وقبول الريسيفر غير مجرّب بعد." : SqChan.editable(fam) ? "قاعدة بيانات " + SqChan.label(fam) + ": تعديل الاسم" + (SqChan.canMove(fam) ? " والنقل" : "") + " والحذف. الملف الأصلي لا يتغيّر، والحفظ بملف جديد، وقبول التلفزيون غير مجرّب." : "الملف الأصلي لا يتغيّر، والحفظ بملف جديد.");
        warn.setTextSize(12); warn.setTextColor(Theme.MUT);
        root.addView(warn);
        LinearLayout tabs = new LinearLayout(this);
        tabs.setPadding(0, dp(8), 0, dp(4));
        tabTv = btn("تلفزيون", true);
        tabRadio = btn("راديو", false);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, -2, 1);
        tp.setMargins(dp(3), 0, dp(3), 0);
        tabs.addView(tabTv, tp); tabs.addView(tabRadio, tp);
        root.addView(tabs);
        tabTv.setOnClickListener(v -> { radio = false; tabs(); load(); });
        tabRadio.setOnClickListener(v -> { radio = true; tabs(); load(); });
        EditText s = new EditText(this);
        s.setHint("بحث بالاسم");
        s.setSingleLine(true);
        s.setBackground(rr(Theme.CARD, 12));
        s.setPadding(dp(12), dp(10), dp(12), dp(10));
        s.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence a, int x, int y, int z) { }
            public void onTextChanged(CharSequence a, int x, int y, int z) { }
            public void afterTextChanged(Editable e) { query = e.toString().trim(); load(); }
        });
        root.addView(s);
        info = new TextView(this);
        info.setTextSize(12); info.setTextColor(Theme.MUT);
        info.setPadding(dp(4), dp(6), dp(4), dp(4));
        root.addView(info);
        ListView lv = new ListView(this);
        lv.setDivider(null);
        ad = new BaseAdapter() {
            public int getCount() { return rows.size(); }
            public Object getItem(int i) { return null; }
            public long getItemId(int i) { return i; }
            public View getView(int i, View cv, ViewGroup pr) {
                FrameLayout w;
                Object[] h;
                if (cv == null) {
                    LinearLayout r = new LinearLayout(TwinActivity.this);
                    r.setGravity(Gravity.CENTER_VERTICAL);
                    r.setBackground(rr(Theme.CARD, 12));
                    r.setPadding(dp(12), dp(10), dp(8), dp(10));
                    AbsListView.LayoutParams ap = new AbsListView.LayoutParams(-1, -2);
                    w = new FrameLayout(TwinActivity.this);
                    w.setPadding(0, dp(3), 0, dp(3));
                    LinearLayout col = new LinearLayout(TwinActivity.this);
                    col.setOrientation(LinearLayout.VERTICAL);
                    TextView n = new TextView(TwinActivity.this);
                    n.setTextSize(16); n.setTextColor(Theme.TXT);
                    TextView sb = new TextView(TwinActivity.this);
                    sb.setTextSize(12); sb.setTextColor(Theme.MUT);
                    col.addView(n); col.addView(sb);
                    ImageView lg = new ImageView(TwinActivity.this);
                    LinearLayout.LayoutParams lgp = new LinearLayout.LayoutParams(dp(44), dp(44));
                    lgp.setMargins(0, 0, dp(10), 0);
                    r.addView(lg, lgp);
                    r.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
                    TextView del = btn("حذف", false);
                    r.addView(del);
                    w.addView(r);
                    w.setLayoutParams(ap);
                    h = new Object[]{n, sb, lg, del};
                    w.setTag(h);
                } else {
                    w = (FrameLayout) cv;
                    h = (Object[]) w.getTag();
                }
                ((TextView) h[0]).setText(names.get(i));
                ((TextView) h[1]).setText(sats.get(i));
                Logos.into(TwinActivity.this, (ImageView) h[2], names.get(i));
                final int idx = i;
                ((TextView) h[3]).setOnClickListener(v -> confirmDelete(idx));
                return w;
            }
        };
        lv.setAdapter(ad);
        lv.setOnItemClickListener((p, v, i, id) -> { if (tll != null) tllSheet(i); else if (samsungZip != null) samsungSheet(i); else if (chmax != null) chmaxSheet(i); else if (montage != null) montageSheet(i); else if (SqChan.editable(fam)) sqSheet(i); else rename(i); });
        root.addView(lv, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setPadding(0, dp(6), 0, 0);
        TextView bAr = btn("تعريب", false), bClean = btn("حذف اختبار/كبار", false), bLib = btn("حفظ في ملفاتي", false), bSave = btn("حفظ كملف جديد", true);
        LinearLayout row1 = new LinearLayout(this);
        LinearLayout row2 = new LinearLayout(this);
        for (TextView t : new TextView[]{bAr, bClean}) {
            LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(0, -2, 1);
            q.setMargins(dp(3), 0, dp(3), 0);
            row1.addView(t, q);
        }
        for (TextView t : new TextView[]{bLib, bSave}) {
            LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(0, -2, 1);
            q.setMargins(dp(3), dp(6), dp(3), 0);
            row2.addView(t, q);
        }
        bar.addView(row1);
        bar.addView(row2);
        root.addView(bar);
        bAr.setOnClickListener(v -> arabizeAll());
        bClean.setOnClickListener(v -> cleanAll());
        bLib.setOnClickListener(v -> saveToLibrary());
        bSave.setOnClickListener(v -> save());
        setContentView(root);
        Theme.applyWindow(this);
        Watermark.addToActivity(this);
        load();
    }

    void tabs() {
        tabTv.setTextColor(radio ? Theme.PUR : 0xFFFFFFFF); tabTv.setBackground(rr(radio ? Theme.PUR_L : Theme.PUR, 12));
        tabRadio.setTextColor(radio ? 0xFFFFFFFF : Theme.PUR); tabRadio.setBackground(rr(radio ? Theme.PUR : Theme.PUR_L, 12));
    }

    String satNameForTp(Map<Long, String> m, long tp) { String x = m.get(tp); return x == null ? "" : x; }

    String samsungName(Cursor c, int column) {
        String n = Tll.swapDecode(c.isNull(column) ? null : c.getString(column));
        return n.isEmpty() ? "قناة بدون اسم" : n;
    }

    void load() {
        rows.clear(); names.clear(); sats.clear(); chRows.clear(); tllRows.clear(); mRows.clear(); sqItems.clear();
        if (tll != null) {
            List<Tll.Channel> all = tll.group(radio);
            for (int i = 0; i < all.size(); i++) {
                Tll.Channel ch = all.get(i);
                String n = Tll.name(ch);
                if (!query.isEmpty() && !n.toLowerCase().contains(query.toLowerCase())) continue;
                rows.add(new long[]{i}); tllRows.add(ch); names.add(n);
                sats.add("رقم " + (ch.number & 0x3fff) + (Tll.hidden(ch) ? "  •  مخفي" : ""));
            }
            String shownModel = tll.model;
            int folderEnd = fileName == null ? -1 : fileName.indexOf('|');
            if (folderEnd > 0) shownModel = fileName.substring(0, folderEnd).trim();
            info.setText(shownModel + "  •  " + (radio ? "راديو: " : "تلفزيون: ") + all.size() + " قناة، المعروض " + rows.size() + (dirty ? "  (تعديلات غير محفوظة)" : ""));
            ad.notifyDataSetChanged();
            return;
        }
        if (montage != null) {
            List<Montage.Ch> all = radio ? montage.radio : montage.tv;
            for (int i = 0; i < all.size(); i++) {
                Montage.Ch ch = all.get(i);
                String n = ch.name;
                if (!query.isEmpty() && !n.toLowerCase().contains(query.toLowerCase())) continue;
                rows.add(new long[]{i}); mRows.add(ch); names.add(n);
                sats.add("");
            }
            info.setText((radio ? "راديو: " : "تلفزيون: ") + all.size() + " قناة، المعروض " + rows.size() + (dirty ? "  (تعديلات غير محفوظة)" : ""));
            ad.notifyDataSetChanged();
            return;
        }
        if (chmax != null) {
            List<Chmax.Obj> all = radio ? chmax.radio : chmax.tv;
            for (int i = 0; i < all.size(); i++) {
                Chmax.Obj ch = all.get(i);
                String n = Chmax.name(ch);
                if (!query.isEmpty() && !n.toLowerCase().contains(query.toLowerCase())) continue;
                rows.add(new long[]{i});
                chRows.add(ch);
                names.add(n);
                String fav = chmax.favName(ch);
                sats.add(chmax.satOf(ch) + "  " + chmax.tpText(ch) + (fav.equals("بدون") ? "" : "  " + fav));
            }
            info.setText((radio ? "راديو: " : "تلفزيون: ") + all.size() + " قناة، المعروض " + rows.size() + (dirty ? "  (تعديلات غير محفوظة)" : ""));
            ad.notifyDataSetChanged();
            return;
        }
        if (samsungZip != null) {
            String typeFilter = radio ? "s.srvType in (2,10)" : "s.srvType not in (2,10)";
            Cursor c = sq.rawQuery("select s.srvId,s.srvName,s.hidden,c.freq,c.pol,c.sr from SRV s left join CHNL c on c.chId=s.chId where " + typeFilter + " order by s.major, s.srvId", null);
            int tot = 0;
            while (c.moveToNext()) {
                tot++;
                String n = samsungName(c, 1);
                if (!query.isEmpty() && !n.toLowerCase().contains(query.toLowerCase())) continue;
                rows.add(new long[]{c.getLong(0)}); names.add(n);
                String fr = c.isNull(3) ? "" : String.valueOf(c.getLong(3) / 1000);
                String pol = c.isNull(4) ? "" : (c.getInt(4) == 1 ? " H " : c.getInt(4) == 0 ? " V " : " ");
                String sr = c.isNull(5) || c.getInt(5) == 65535 ? "" : String.valueOf(c.getInt(5));
                sats.add(fr + pol + sr + (c.getInt(2) != 0 ? "  •  مخفي" : ""));
            }
            c.close();
            info.setText((radio ? "راديو: " : "تلفزيون: ") + tot + " قناة، المعروض " + rows.size() + (dirty ? "  (تعديلات غير محفوظة)" : ""));
            ad.notifyDataSetChanged();
            return;
        }
        if (SqChan.editable(fam)) {
            List<SqChan.Item> all = SqChan.load(adb, fam, radio);
            for (int i = 0; i < all.size(); i++) {
                SqChan.Item it = all.get(i);
                String n = it.name.isEmpty() ? "قناة بدون اسم" : it.name;
                if (!query.isEmpty() && !n.toLowerCase().contains(query.toLowerCase())) continue;
                rows.add(new long[]{sqItems.size()});
                sqItems.add(it);
                names.add(n);
                sats.add(it.sub);
            }
            info.setText(SqChan.label(fam) + "  •  " + (radio ? "راديو: " : "تلفزيون: ") + all.size() + " قناة، المعروض " + rows.size() + (dirty ? "  (تعديلات غير محفوظة)" : ""));
            ad.notifyDataSetChanged();
            return;
        }
        Map<Long, String> tpSat = new HashMap<>();
        Cursor c = sq.rawQuery("select t.id, s.name, t.freq, t.sym_rate, t.pol from satellite_transponder_table t left join satellite_table s on s.id=t.sat_id", null);
        while (c.moveToNext()) tpSat.put(c.getLong(0), c.getString(1) + "  " + c.getInt(2) + (c.getInt(4) == 1 ? " H " : " V ") + c.getInt(3));
        c.close();
        c = sq.rawQuery("select id, name, tp_id from program_table where tv_type=? order by disp_order, id", new String[]{radio ? "1" : "0"});
        int tot = 0;
        while (c.moveToNext()) {
            tot++;
            String n = c.getString(1);
            if (!query.isEmpty() && !n.toLowerCase().contains(query.toLowerCase())) continue;
            rows.add(new long[]{c.getLong(0)});
            names.add(n);
            sats.add(satNameForTp(tpSat, c.getLong(2)));
        }
        c.close();
        info.setText((radio ? "راديو: " : "تلفزيون: ") + tot + " قناة، المعروض " + rows.size() + (dirty ? "  (تعديلات غير محفوظة)" : ""));
        ad.notifyDataSetChanged();
    }

    void rename(int i) {
        final EditText e = new EditText(this);
        e.setText(names.get(i));
        e.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        if (montage != null) {
            final Montage.Ch ch = mRows.get(i);
            new Watermark.Builder(this).setTitle("تعديل الاسم (حتى 21 حرفاً)").setView(e)
                .setPositiveButton("حفظ", (d, w) -> {
                    String nn = Arab.clean(e.getText().toString());
                    if (nn.length() > 21) nn = nn.substring(0, 21);
                    Montage.setName(montage, ch, nn);
                    ch.name = nn;
                    dirty = true; load();
                }).setNegativeButton("إلغاء", null).show();
            return;
        }
        if (tll != null) {
            final Tll.Channel ch = tllRows.get(i);
            new Watermark.Builder(this).setTitle("تعديل الاسم").setView(e)
                .setPositiveButton("حفظ", (d, w) -> { Tll.setName(ch, Arab.clean(e.getText().toString())); dirty = true; load(); })
                .setNegativeButton("إلغاء", null).show();
            return;
        }
        if (samsungZip != null) {
            final long id = rows.get(i)[0];
            new Watermark.Builder(this).setTitle("تعديل الاسم").setView(e)
                .setPositiveButton("حفظ", (d, w) -> { sq.execSQL("update SRV set srvName=? where srvId=?", new Object[]{Tll.swapEncode(Arab.clean(e.getText().toString())), id}); dirty = true; load(); })
                .setNegativeButton("إلغاء", null).show();
            return;
        }
        if (chmax != null) {
            final Chmax.Obj ch = chRows.get(i);
            new Watermark.Builder(this).setTitle("تعديل الاسم").setView(e)
                .setPositiveButton("حفظ", (d, w) -> {
                    chmax.setName(ch, Arab.clean(e.getText().toString()));
                    dirty = true; load();
                }).setNegativeButton("إلغاء", null).show();
            return;
        }
        if (SqChan.editable(fam)) {
            final SqChan.Item it = sqItems.get(i);
            new Watermark.Builder(this).setTitle("تعديل الاسم").setView(e)
                .setPositiveButton("حفظ", (d, w) -> {
                    String nn = Arab.clean(e.getText().toString());
                    if (nn.isEmpty()) return;
                    SqChan.rename(adb, fam, it, nn);
                    dirty = true; load();
                }).setNegativeButton("إلغاء", null).show();
            return;
        }
        final long id = rows.get(i)[0];
        new Watermark.Builder(this).setTitle("تعديل الاسم").setView(e)
            .setPositiveButton("حفظ", (d, w) -> {
                sq.execSQL("update program_table set name=? where id=?", new Object[]{e.getText().toString(), id});
                dirty = true; load();
            }).setNegativeButton("إلغاء", null).show();
    }

    void montageSheet(int i) {
        final int row = i;
        String[] actions = {"تعديل الاسم", "نقل", "حذف"};
        new Watermark.Builder(this).setTitle(names.get(i)).setItems(actions, (d, which) -> {
            if (which == 0) rename(row);
            else if (which == 1) montageMoveSheet(row);
            else confirmDelete(row);
        }).show();
    }

    void montageMoveSheet(int i) {
        final Montage.Ch ch = mRows.get(i); final EditText e = new EditText(this);
        e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER); e.setHint("الرقم الجديد");
        new Watermark.Builder(this).setTitle("نقل القناة").setView(e).setPositiveButton("نقل", (d, w) -> {
            try { int p = Integer.parseInt(e.getText().toString().trim()) - 1; montage.move(ch, p); dirty = true; load(); }
            catch (Exception error) { Toast.makeText(this, "اكتب رقماً صحيحاً", Toast.LENGTH_SHORT).show(); }
        }).setNegativeButton("إلغاء", null).show();
    }

    /** mandatory one-time backup of the untouched original into the in-app library before any save. */
    void chmaxBackup() {
        if (chmaxBackupDone || chmaxRaw == null) return;
        try {
            Library.save(this, (fileName == null ? "ملف CHMax" : fileName) + " - نسخة أصلية", chmaxRaw);
            chmaxBackupDone = true;
        } catch (Exception ignored) { }
    }
    void montageBackup() {
        if (montageBackupDone || montageRaw == null) return;
        try {
            Library.save(this, (fileName == null ? "ملف مونتاج" : fileName) + " - نسخة أصلية", montageRaw);
            montageBackupDone = true;
        } catch (Exception ignored) { }
    }

    void chmaxSheet(int i) {
        final int row = i;
        String[] actions = {"تعديل الاسم", "وضع في مفضلة", "نقل", "حذف"};
        new Watermark.Builder(this).setTitle(names.get(i)).setItems(actions, (d, which) -> {
            if (which == 0) rename(row);
            else if (which == 1) favSheet(row);
            else if (which == 2) moveSheet(row);
            else confirmDelete(row);
        }).show();
    }

    void tllSheet(int i) {
        final int row = i; String hide = Tll.hidden(tllRows.get(i)) ? "إظهار" : "إخفاء";
        String[] actions = {"تعديل الاسم", "نقل", hide, "حذف"};
        new Watermark.Builder(this).setTitle(names.get(i)).setItems(actions, (d, which) -> {
            if (which == 0) rename(row); else if (which == 1) tllMoveSheet(row);
            else if (which == 2) { Tll.setHidden(tllRows.get(row), !Tll.hidden(tllRows.get(row))); dirty = true; load(); }
            else confirmDelete(row);
        }).show();
    }
    void tllMoveSheet(int i) {
        final Tll.Channel ch = tllRows.get(i); final EditText e = new EditText(this);
        e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER); e.setHint("الرقم الجديد");
        new Watermark.Builder(this).setTitle("نقل القناة").setView(e).setPositiveButton("نقل", (d, w) -> {
            try { int p = Integer.parseInt(e.getText().toString().trim()) - 1; tll.move(ch, p); dirty = true; load(); }
            catch (Exception error) { Toast.makeText(this, "اكتب رقماً صحيحاً", Toast.LENGTH_SHORT).show(); }
        }).setNegativeButton("إلغاء", null).show();
    }
    void samsungSheet(int i) {
        final int row = i; final long id = rows.get(i)[0]; final boolean hidden = sats.get(i).contains("مخفي");
        String[] actions = {"تعديل الاسم", "نقل", hidden ? "إظهار" : "إخفاء", "حذف"};
        new Watermark.Builder(this).setTitle(names.get(i)).setItems(actions, (d, which) -> {
            if (which == 0) rename(row); else if (which == 1) samsungMoveSheet(row);
            else if (which == 2) { sq.execSQL("update SRV set hidden=? where srvId=?", new Object[]{hidden ? 0 : 1, id}); dirty = true; load(); }
            else confirmDelete(row);
        }).show();
    }
    void samsungMoveSheet(int i) {
        final long id = rows.get(i)[0]; final EditText e = new EditText(this);
        e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER); e.setHint("الرقم الجديد");
        new Watermark.Builder(this).setTitle("نقل القناة").setView(e).setPositiveButton("نقل", (d, w) -> {
            try { int p = Integer.parseInt(e.getText().toString().trim()) - 1; moveSamsung(id, p); dirty = true; load(); }
            catch (Exception error) { Toast.makeText(this, "اكتب رقماً صحيحاً", Toast.LENGTH_SHORT).show(); }
        }).setNegativeButton("إلغاء", null).show();
    }
    void moveSamsung(long id, int pos) {
        String filter = radio ? "srvType in (2,10)" : "srvType not in (2,10)"; List<Long> ids = new ArrayList<>();
        Cursor c = sq.rawQuery("select srvId from SRV where " + filter + " order by major, srvId", null);
        while (c.moveToNext()) ids.add(c.getLong(0)); c.close();
        int old = ids.indexOf(id); if (old < 0) return; if (pos < 0) pos = 0; if (pos >= ids.size()) pos = ids.size() - 1;
        ids.remove(old); ids.add(pos, id); sq.beginTransaction();
        try { for (int k = 0; k < ids.size(); k++) sq.execSQL("update SRV set major=? where srvId=?", new Object[]{k + 1, ids.get(k)}); sq.setTransactionSuccessful(); }
        finally { sq.endTransaction(); }
    }

    void favSheet(int i) {
        final Chmax.Obj ch = chRows.get(i);
        String[] names = new String[chmax.favs.size() + 1];
        names[0] = "بدون مفضلة";
        for (int k = 0; k < chmax.favs.size(); k++) names[k + 1] = chmax.favs.get(k).getString("Name");
        new Watermark.Builder(this).setTitle("المفضلة").setItems(names, (d, which) -> {
            chmax.setFav(ch, which - 1);
            dirty = true; load();
        }).show();
    }

    void moveSheet(int i) {
        final Chmax.Obj ch = chRows.get(i);
        final EditText e = new EditText(this);
        e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        e.setHint("الرقم الجديد");
        new Watermark.Builder(this).setTitle("نقل القناة").setView(e)
            .setPositiveButton("نقل", (d, w) -> {
                try {
                    int p = Integer.parseInt(e.getText().toString().trim()) - 1;
                    chmax.move(ch, p); dirty = true; load();
                } catch (Exception error) { Toast.makeText(this, "اكتب رقماً صحيحاً", Toast.LENGTH_SHORT).show(); }
            }).setNegativeButton("إلغاء", null).show();
    }

    void deleteIds(List<Long> ids) {
        if (SqChan.editable(fam)) {
            List<SqChan.Item> victims = new ArrayList<>();
            for (long id : ids) if (id >= 0 && id < sqItems.size()) victims.add(sqItems.get((int) id));
            SqChan.delete(adb, fam, victims);
            dirty = true; load(); return;
        }
        if (samsungZip != null) {
            sq.beginTransaction();
            try { for (long id : ids) { sq.execSQL("delete from SRV where srvId=?", new Object[]{id}); sq.execSQL("delete from SRV_DVB where srvId=?", new Object[]{id}); sq.execSQL("delete from SRV_FAV where srvId=?", new Object[]{id}); sq.execSQL("delete from SRV_EXT_APP where srvId=?", new Object[]{id}); if (hasTable("SRV_GENRE")) sq.execSQL("delete from SRV_GENRE where srvId=?", new Object[]{id}); } sq.setTransactionSuccessful(); }
            finally { sq.endTransaction(); } dirty = true; load(); return;
        }
        if (chmax != null) {
            List<Chmax.Obj> victims = new ArrayList<>();
            for (long id : ids) {
                List<Chmax.Obj> all = radio ? chmax.radio : chmax.tv;
                if (id >= 0 && id < all.size()) victims.add(all.get((int) id));
            }
            chmax.delete(victims);
            dirty = true; load();
            return;
        }
        sq.beginTransaction();
        try {
            for (long id : ids) {
                sq.execSQL("delete from program_table where id=?", new Object[]{id});
                sq.execSQL("delete from fav_prog_table where prog_id=?", new Object[]{id});
                sq.execSQL("delete from audio_table where prog_id=?", new Object[]{id});
                sq.execSQL("delete from subtitle_table where prog_id=?", new Object[]{id});
                sq.execSQL("delete from sat_program_mapping_table where program_id=?", new Object[]{id});
            }
            sq.setTransactionSuccessful();
        } finally { sq.endTransaction(); }
        dirty = true;
        load();
    }

    void confirmDelete(int i) {
        if (montage != null) {
            final Montage.Ch ch = mRows.get(i);
            new Watermark.Builder(this).setMessage("حذف \"" + names.get(i) + "\"؟")
                .setPositiveButton("حذف", (d, w) -> { montage.delete(Collections.singletonList(ch)); dirty = true; load(); })
                .setNegativeButton("إلغاء", null).show(); return;
        }
        if (tll != null) {
            final Tll.Channel ch = tllRows.get(i);
            new Watermark.Builder(this).setMessage("حذف \"" + names.get(i) + "\"؟")
                .setPositiveButton("حذف", (d, w) -> { tll.delete(Collections.singletonList(ch)); dirty = true; load(); })
                .setNegativeButton("إلغاء", null).show(); return;
        }
        final long id = rows.get(i)[0];
        new Watermark.Builder(this).setMessage("حذف \"" + names.get(i) + "\"؟")
            .setPositiveButton("حذف", (d, w) -> deleteIds(Collections.singletonList(id)))
            .setNegativeButton("إلغاء", null).show();
    }
    void sqSheet(int i) {
        final int row = i;
        String[] actions = SqChan.canMove(fam) ? new String[]{"تعديل الاسم", "نقل", "حذف"}
                : SqChan.canRenumber(fam) ? new String[]{"تعديل الاسم", "تغيير رقم القناة", "حذف"}
                : new String[]{"تعديل الاسم", "حذف"};
        new Watermark.Builder(this).setTitle(names.get(i)).setItems(actions, (d, which) -> {
            if (which == 0) rename(row);
            else if (which == actions.length - 1) confirmDelete(row);
            else if (SqChan.canMove(fam)) sqMoveSheet(row);
            else sqNumberSheet(row);
        }).show();
    }

    void sqMoveSheet(int i) {
        final SqChan.Item it = sqItems.get(i);
        final EditText e = new EditText(this);
        e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        e.setHint("الرقم الجديد");
        new Watermark.Builder(this).setTitle("نقل القناة").setView(e).setPositiveButton("نقل", (d, w) -> {
            try {
                int pos = Integer.parseInt(e.getText().toString().trim()) - 1;
                SqChan.move(adb, fam, it.id, pos);
                dirty = true; load();
            } catch (Exception error) { Toast.makeText(this, "اكتب رقماً صحيحاً", Toast.LENGTH_SHORT).show(); }
        }).setNegativeButton("إلغاء", null).show();
    }

    void sqNumberSheet(int i) {
        final SqChan.Item it = sqItems.get(i);
        final EditText e = new EditText(this);
        e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        e.setHint("رقم القناة");
        new Watermark.Builder(this).setTitle("تغيير رقم القناة").setView(e).setPositiveButton("حفظ", (d, w) -> {
            try {
                int num = Integer.parseInt(e.getText().toString().trim());
                if (num <= 0) throw new NumberFormatException();
                SqChan.renumber(adb, fam, it.id, num);
                dirty = true; load();
            } catch (Exception error) { Toast.makeText(this, "اكتب رقماً صحيحاً", Toast.LENGTH_SHORT).show(); }
        }).setNegativeButton("إلغاء", null).show();
    }

    /** the SQL surface SqChan needs, over the private working copy of the database. */
    class AndroidDb implements SqChan.Db {
        public List<String[]> q(String sql) {
            List<String[]> out = new ArrayList<>();
            Cursor c = sq.rawQuery(sql, null);
            try {
                int n = c.getColumnCount();
                while (c.moveToNext()) {
                    String[] r = new String[n];
                    for (int k = 0; k < n; k++) r[k] = c.isNull(k) ? null : c.getString(k);
                    out.add(r);
                }
            } finally { c.close(); }
            return out;
        }
        public void e(String sql) { sq.execSQL(sql); }
        public void begin() { sq.beginTransaction(); }
        public void ok() { sq.setTransactionSuccessful(); }
        public void end() { sq.endTransaction(); }
    }

    boolean hasTable(String name) { Cursor c = sq.rawQuery("select 1 from sqlite_master where type='table' and name=?", new String[]{name}); boolean ok = c.moveToFirst(); c.close(); return ok; }

    void arabizeAll() {
        if (SqChan.editable(fam)) {
            List<SqChan.Item> all = new ArrayList<>();
            all.addAll(SqChan.load(adb, fam, false));
            all.addAll(SqChan.load(adb, fam, true));
            int n = 0;
            adb.begin();
            try {
                for (SqChan.Item it : all) {
                    String nn = Arab.arabize(it.name);
                    if (nn == null || nn.isEmpty() || nn.equals(it.name)) continue;
                    SqChan.rename(adb, fam, it, nn);
                    n++;
                }
                adb.ok();
            } finally { adb.end(); }
            if (n > 0) dirty = true;
            Toast.makeText(this, "تم تعريب " + n + " قناة", Toast.LENGTH_SHORT).show();
            load();
            return;
        }
        if (tll != null) { int n = 0; for (Tll.Channel ch : tll.channels) { String o = Tll.name(ch), nn = Arab.arabize(o); if (nn != null && !nn.equals(o)) { Tll.setName(ch, nn); n++; } } if (n > 0) dirty = true; Toast.makeText(this, "تم تعريب " + n + " قناة", Toast.LENGTH_SHORT).show(); load(); return; }
        if (samsungZip != null) {
            List<Object[]> ups = new ArrayList<>(); Cursor c = sq.rawQuery("select srvId, srvName from SRV", null);
            while (c.moveToNext()) { String o = c.isNull(1) ? "" : Tll.swapDecode(c.getString(1)); String nn = Arab.arabize(o); if (nn != null && !nn.equals(o)) ups.add(new Object[]{Tll.swapEncode(nn), c.getLong(0)}); } c.close();
            sq.beginTransaction(); try { for (Object[] u : ups) sq.execSQL("update SRV set srvName=? where srvId=?", u); sq.setTransactionSuccessful(); } finally { sq.endTransaction(); }
            if (!ups.isEmpty()) dirty = true; Toast.makeText(this, "تم تعريب " + ups.size() + " قناة", Toast.LENGTH_SHORT).show(); load(); return;
        }
        if (chmax != null) {
            List<Chmax.Obj> all = new ArrayList<>();
            all.addAll(chmax.tv); all.addAll(chmax.radio);
            int n = 0;
            for (Chmax.Obj ch : all) {
                String o = Chmax.name(ch), nn = Arab.arabize(o);
                if (nn != null && !nn.equals(o)) { chmax.setName(ch, nn); n++; }
            }
            if (n > 0) dirty = true;
            Toast.makeText(this, "تم تعريب " + n + " قناة", Toast.LENGTH_SHORT).show();
            load();
            return;
        }
        int n = 0;
        List<Object[]> ups = new ArrayList<>();
        Cursor c = sq.rawQuery("select id, name from program_table", null);
        while (c.moveToNext()) {
            String o = c.getString(1), nn = Arab.arabize(o);
            if (nn != null && !nn.equals(o)) ups.add(new Object[]{nn, c.getLong(0)});
        }
        c.close();
        sq.beginTransaction();
        try {
            for (Object[] u : ups) sq.execSQL("update program_table set name=? where id=?", u);
            sq.setTransactionSuccessful();
        } finally { sq.endTransaction(); }
        if (!ups.isEmpty()) dirty = true;
        Toast.makeText(this, "تم تعريب " + ups.size() + " قناة", Toast.LENGTH_SHORT).show();
        load();
    }

    void cleanAll() {
        if (SqChan.editable(fam)) {
            final List<SqChan.Item> victims = new ArrayList<>();
            List<SqChan.Item> all = new ArrayList<>();
            all.addAll(SqChan.load(adb, fam, false));
            all.addAll(SqChan.load(adb, fam, true));
            for (SqChan.Item it : all) if (Arab.isTest(it.name) || Arab.isAdult(it.name)) victims.add(it);
            if (victims.isEmpty()) { Toast.makeText(this, "لا توجد قنوات اختبار أو للكبار", Toast.LENGTH_SHORT).show(); return; }
            new Watermark.Builder(this).setMessage("حذف " + victims.size() + " قناة (اختبار وللكبار)؟")
                .setPositiveButton("حذف", (d, w) -> { SqChan.delete(adb, fam, victims); dirty = true; load(); })
                .setNegativeButton("إلغاء", null).show();
            return;
        }
        if (tll != null) {
            final List<Tll.Channel> victims = new ArrayList<>(); for (Tll.Channel ch : tll.channels) { String n = Tll.name(ch); if (Arab.isTest(n) || Arab.isAdult(n)) victims.add(ch); }
            if (victims.isEmpty()) { Toast.makeText(this, "لا توجد قنوات اختبار أو للكبار", Toast.LENGTH_SHORT).show(); return; }
            new Watermark.Builder(this).setMessage("حذف " + victims.size() + " قناة (اختبار وللكبار)؟").setPositiveButton("حذف", (d, w) -> { tll.delete(victims); dirty = true; load(); }).setNegativeButton("إلغاء", null).show(); return;
        }
        if (samsungZip != null) {
            final List<Long> ids = new ArrayList<>(); Cursor c = sq.rawQuery("select srvId, srvName from SRV", null);
            while (c.moveToNext()) { String n = c.isNull(1) ? "" : Tll.swapDecode(c.getString(1)); if (Arab.isTest(n) || Arab.isAdult(n)) ids.add(c.getLong(0)); } c.close();
            if (ids.isEmpty()) { Toast.makeText(this, "لا توجد قنوات اختبار أو للكبار", Toast.LENGTH_SHORT).show(); return; }
            new Watermark.Builder(this).setMessage("حذف " + ids.size() + " قناة (اختبار وللكبار)؟").setPositiveButton("حذف", (d, w) -> deleteIds(ids)).setNegativeButton("إلغاء", null).show(); return;
        }
        if (chmax != null) {
            final List<Chmax.Obj> victims = new ArrayList<>();
            for (Chmax.Obj ch : chmax.tv) { String n = Chmax.name(ch); if (Arab.isTest(n) || Arab.isAdult(n)) victims.add(ch); }
            for (Chmax.Obj ch : chmax.radio) { String n = Chmax.name(ch); if (Arab.isTest(n) || Arab.isAdult(n)) victims.add(ch); }
            if (victims.isEmpty()) { Toast.makeText(this, "لا توجد قنوات اختبار أو للكبار", Toast.LENGTH_SHORT).show(); return; }
            new Watermark.Builder(this).setMessage("حذف " + victims.size() + " قناة (اختبار وللكبار)؟")
                .setPositiveButton("حذف", (d, w) -> { chmax.delete(victims); dirty = true; load(); }).setNegativeButton("إلغاء", null).show();
            return;
        }
        final List<Long> ids = new ArrayList<>();
        Cursor c = sq.rawQuery("select id, name from program_table", null);
        while (c.moveToNext()) { String n = c.getString(1); if (Arab.isTest(n) || Arab.isAdult(n)) ids.add(c.getLong(0)); }
        c.close();
        if (ids.isEmpty()) { Toast.makeText(this, "لا توجد قنوات اختبار أو للكبار", Toast.LENGTH_SHORT).show(); return; }
        new Watermark.Builder(this).setMessage("حذف " + ids.size() + " قناة (اختبار وللكبار) من كل الأقمار؟")
            .setPositiveButton("حذف", (d, w) -> deleteIds(ids)).setNegativeButton("إلغاء", null).show();
    }

    void saveToLibrary() {
        final EditText e = new EditText(this);
        e.setText(fileName == null ? "ملف توين" : fileName);
        e.setHint("اسم النسخة");
        e.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        new Watermark.Builder(this).setTitle("حفظ نسخة في ملفاتي")
            .setMessage("سنحفظ نسخة جديدة داخل التطبيق. الملف الأصلي لا يتغير.")
            .setView(e)
            .setPositiveButton("حفظ", (d, w) -> {
                try {
                    byte[] bytes;
                    if (tll != null) bytes = tll.write();
                    else if (samsungZip != null) { sq.close(); bytes = SamsungZip.replaceDvbs(samsungZip, Library.readFile(work)); }
                    else if (chmax != null) { chmaxBackup(); bytes = chmax.write(); }
                    else if (montage != null) { montageBackup(); bytes = montage.write(); }
                    else { sq.close(); bytes = Library.readFile(work); }
                    Library.Entry saved = Library.save(this, e.getText().toString(), bytes);
                    dirty = false;
                    Toast.makeText(this, "تم الحفظ في ملفاتي: " + saved.name, Toast.LENGTH_SHORT).show();
                } catch (Exception error) {
                    Toast.makeText(this, "خطأ: " + error.getMessage(), Toast.LENGTH_LONG).show();
                } finally {
                    if (chmax == null && tll == null && montage == null) try { sq = SQLiteDatabase.openDatabase(work.getPath(), null, SQLiteDatabase.OPEN_READWRITE); } catch (Exception ignored) { }
                    load();
                }
            }).setNegativeButton("إلغاء", null).show();
    }

    void save() {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/octet-stream");
        String base = fileName == null ? (tll != null ? "lg_tll" : samsungZip != null ? "samsung" : chmax != null ? "chmax" : montage != null ? "montage" : "twin") : fileName.replaceAll("\\.[^.]*$", "");
        i.putExtra(Intent.EXTRA_TITLE, base + (tll != null ? "_modified.TLL" : samsungZip != null ? "_modified.zip" : chmax != null ? "_modified.chl" : montage != null ? "_modified.bin" : "_modified.db"));
        startActivityForResult(i, REQ_SAVE);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req != REQ_SAVE || res != RESULT_OK || data == null || data.getData() == null) return;
        try {
            byte[] bytes;
            if (tll != null) bytes = tll.write();
            else if (samsungZip != null) { sq.close(); bytes = SamsungZip.replaceDvbs(samsungZip, Library.readFile(work)); sq = SQLiteDatabase.openDatabase(work.getPath(), null, SQLiteDatabase.OPEN_READWRITE); }
            else if (chmax != null) { chmaxBackup(); bytes = chmax.write(); }
            else if (montage != null) { montageBackup(); bytes = montage.write(); }
            else { sq.close(); bytes = Library.readFile(work); sq = SQLiteDatabase.openDatabase(work.getPath(), null, SQLiteDatabase.OPEN_READWRITE); }
            OutputStream os = getContentResolver().openOutputStream(data.getData(), "wt");
            os.write(bytes);
            os.close();
            dirty = false;
            Proxy.bump(this, tll != null ? "save.lgtv" : samsungZip != null ? "save.samsungtv"
                    : chmax != null ? "save.chmax" : montage != null ? "save.montage" : "save.twin");
            Toast.makeText(this, "تم حفظ الملف الجديد", Toast.LENGTH_SHORT).show();
            load();
        } catch (Exception e) {
            Toast.makeText(this, "خطأ: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    void leaveTwinScreen() {
        if (dirty) new Watermark.Builder(this).setMessage("الرجوع بدون حفظ؟")
            .setPositiveButton("رجوع", (d, w) -> finish()).setNegativeButton("بقاء", null).show();
        else finish();
    }

    @Override
    public void onBackPressed() { leaveTwinScreen(); }

    @Override
    protected void onDestroy() { super.onDestroy(); Logos.shutdown(); try { if (sq != null) sq.close(); } catch (Exception e) { } }
}
