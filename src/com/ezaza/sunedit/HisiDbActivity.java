package com.ezaza.sunedit;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import java.io.File;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.util.*;

/**
 * Editor for HiSilicon channel databases (NSVC / SQLite). The layout differs between firmwares, so the
 * channel table and its columns are found from the schema itself: the table that holds service names,
 * an optional service-type column (TV / radio) and an optional channel-number column. Rename, move,
 * delete, auto-arabize and clean-up all run as plain SQL on a private copy; saving writes a NEW file.
 */
public class HisiDbActivity extends Activity {
    static final int REQ_SAVE = 9;
    static final String[] NAME_COLS = {"service_name", "servicename", "svc_name", "svcname", "chname", "ch_name", "channel_name",
            "channelname", "prog_name", "progname", "program_name", "programname", "name"};
    static final String[] TYPE_COLS = {"service_type", "svc_type", "servicetype", "svctype", "stype", "prog_type", "progtype",
            "tvtype", "tv_type", "av_type", "type"};
    static final String[] ORDER_COLS = {"lcn", "ch_num", "chnum", "channel_number", "channelnumber", "channel_no", "prog_no", "progno",
            "service_no", "serviceno", "num", "number", "sort", "order_idx", "orderidx", "position", "pos", "idx"};

    SQLiteDatabase sq;
    File work;
    String fileName;
    String table, nameCol, typeCol, orderCol;
    boolean radio = false, dirty = false;
    String query = "";
    final List<Long> ids = new ArrayList<>();
    final List<String> names = new ArrayList<>();
    final List<String> subs = new ArrayList<>();
    BaseAdapter ad;
    TextView info, tabTv, tabRadio;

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

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTheme(Theme.dark(this) ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
        Theme.apply(this);
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, new OnBackInvokedCallback() {
                @Override public void onBackInvoked() { leave(); }
            });
        }
        fileName = getIntent().getStringExtra("name");
        String path = getIntent().getStringExtra("path");
        try {
            work = new File(path);
            sq = SQLiteDatabase.openDatabase(work.getPath(), null, SQLiteDatabase.OPEN_READWRITE);
            if (!findSchema()) {
                toast("قاعدة البيانات دي مفيهاش جدول قنوات معروف.\nلم نعدّل الملف.");
                finish();
                return;
            }
        } catch (Exception e) {
            toast("تعذر فتح الملف: " + e.getMessage());
            finish();
            return;
        }
        buildUi();
        load();
    }

    // ---------------- schema detection ----------------

    static String pick(List<String> cols, String[] wanted) {
        for (String w : wanted) for (String c : cols) if (c.equalsIgnoreCase(w)) return c;
        return null;
    }

    boolean findSchema() {
        List<String> tables = new ArrayList<>();
        Cursor c = sq.rawQuery("select name from sqlite_master where type='table' and name not like 'sqlite_%' and name not like 'android_%'", null);
        while (c.moveToNext()) tables.add(c.getString(0));
        c.close();
        int best = -1;
        long bestRows = -1;
        for (String t : tables) {
            List<String> cols = new ArrayList<>();
            try {
                Cursor ci = sq.rawQuery("pragma table_info(" + q(t) + ")", null);
                while (ci.moveToNext()) cols.add(ci.getString(1));
                ci.close();
            } catch (Exception e) { continue; }
            String nc = pick(cols, NAME_COLS);
            if (nc == null) {
                for (String col : cols) {
                    String l = col.toLowerCase(Locale.ROOT);
                    if (l.contains("name") && !l.contains("sat") && !l.contains("net") && !l.contains("provider") && !l.contains("lnb") && !l.contains("tp")) { nc = col; break; }
                }
            }
            if (nc == null) continue;
            long rows;
            try {
                Cursor cc = sq.rawQuery("select count(*) from " + q(t), null);
                cc.moveToFirst();
                rows = cc.getLong(0);
                cc.close();
            } catch (Exception e) { continue; }
            if (rows == 0) continue;
            String tl = t.toLowerCase(Locale.ROOT);
            int score = 0;
            if (tl.contains("svc") || tl.contains("service") || tl.contains("prog") || tl.contains("chan")) score += 5;
            if (tl.contains("sat") || tl.contains("tp") || tl.contains("fav") || tl.contains("net") || tl.contains("bouquet")) score -= 3;
            for (String col : cols) {
                String l = col.toLowerCase(Locale.ROOT);
                if (l.equals("sid") || l.contains("service_id") || l.contains("svc_id") || l.contains("serviceid")) { score += 2; break; }
            }
            if (pick(cols, TYPE_COLS) != null) score += 1;
            if (score > best || (score == best && rows > bestRows)) {
                best = score;
                bestRows = rows;
                table = t;
                nameCol = nc;
                typeCol = pick(cols, TYPE_COLS);
                orderCol = pick(cols, ORDER_COLS);
            }
        }
        return table != null;
    }

    static String q(String ident) { return "\"" + ident.replace("\"", "\"\"") + "\""; }

    String where() {
        if (typeCol == null) return radio ? " where 0" : "";
        String r = "cast(" + q(typeCol) + " as integer) in (2,10)";
        return radio ? " where " + r : " where not (" + r + ") or " + q(typeCol) + " is null";
    }

    String orderBy() { return orderCol == null ? " order by rowid" : " order by cast(" + q(orderCol) + " as integer), rowid"; }

    // ---------------- names (text or blob) ----------------

    static boolean utf16(byte[] b) {
        int zeros = 0;
        for (int i = 1; i < b.length; i += 2) if (b[i] == 0) zeros++;
        return b.length >= 2 && zeros * 2 >= b.length / 2;
    }

    static String decode(byte[] b) {
        if (b == null) return "";
        boolean u16 = utf16(b);
        String s = new String(b, Charset.forName(u16 ? "UTF-16LE" : "UTF-8"));
        int z = s.indexOf('\0');
        return (z >= 0 ? s.substring(0, z) : s).trim();
    }

    String readName(Cursor c, int col) {
        if (c.isNull(col)) return "";
        if (c.getType(col) == Cursor.FIELD_TYPE_BLOB) return decode(c.getBlob(col));
        return c.getString(col).trim();
    }

    void writeName(long id, String name) {
        Cursor c = sq.rawQuery("select " + q(nameCol) + " from " + q(table) + " where rowid=" + id, null);
        boolean blob = false, u16 = false;
        int len = 0;
        if (c.moveToFirst() && !c.isNull(0) && c.getType(0) == Cursor.FIELD_TYPE_BLOB) {
            byte[] old = c.getBlob(0);
            blob = true; u16 = utf16(old); len = old.length;
        }
        c.close();
        if (blob) {
            byte[] nb = name.getBytes(Charset.forName(u16 ? "UTF-16LE" : "UTF-8"));
            byte[] out = len > nb.length ? Arrays.copyOf(nb, len) : nb; // keep fixed-size blobs fixed, zero-padded
            sq.execSQL("update " + q(table) + " set " + q(nameCol) + "=? where rowid=?", new Object[]{out, id});
        } else {
            sq.execSQL("update " + q(table) + " set " + q(nameCol) + "=? where rowid=?", new Object[]{name, id});
        }
    }

    // ---------------- UI ----------------

    void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        Theme.applyBackground(root);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setFitsSystemWindows(true);
        root.setPadding(dp(10), dp(14), dp(10), dp(10));
        TextView ttl = new TextView(this);
        ttl.setText("HiSilicon db: " + (fileName == null ? "" : fileName));
        ttl.setTextSize(18); ttl.setTypeface(Typeface.DEFAULT_BOLD); ttl.setTextColor(Theme.TXT);
        root.addView(ttl);
        TextView warn = new TextView(this);
        warn.setText("الجدول: " + table + "  •  تعديل الاسم" + (orderCol != null ? " والنقل" : "") + " والحذف. الملف الأصلي لا يتغيّر، والحفظ بملف جديد.");
        warn.setTextSize(12); warn.setTextColor(Theme.MUT);
        root.addView(warn);
        LinearLayout tabs = new LinearLayout(this);
        tabs.setPadding(0, dp(8), 0, dp(4));
        tabTv = btn("تلفزيون", true);
        tabRadio = btn("راديو", false);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, -2, 1);
        tp.setMargins(dp(3), 0, dp(3), 0);
        tabs.addView(tabTv, tp);
        tabs.addView(tabRadio, tp);
        if (typeCol != null) root.addView(tabs);
        tabTv.setOnClickListener(v -> { radio = false; tabs(); load(); });
        tabRadio.setOnClickListener(v -> { radio = true; tabs(); load(); });
        EditText s = new EditText(this);
        s.setHint("بحث بالاسم");
        s.setSingleLine(true);
        s.setTextColor(Theme.TXT);
        s.setHintTextColor(Theme.MUT);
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
            public int getCount() { return ids.size(); }
            public Object getItem(int i) { return null; }
            public long getItemId(int i) { return i; }
            public View getView(int i, View cv, ViewGroup pr) {
                FrameLayout w;
                Object[] h;
                if (cv == null) {
                    LinearLayout r = new LinearLayout(HisiDbActivity.this);
                    r.setGravity(Gravity.CENTER_VERTICAL);
                    r.setBackground(rr(Theme.CARD, 12));
                    r.setPadding(dp(12), dp(10), dp(8), dp(10));
                    w = new FrameLayout(HisiDbActivity.this);
                    w.setPadding(0, dp(3), 0, dp(3));
                    LinearLayout col = new LinearLayout(HisiDbActivity.this);
                    col.setOrientation(LinearLayout.VERTICAL);
                    TextView n = new TextView(HisiDbActivity.this);
                    n.setTextSize(16); n.setTextColor(Theme.TXT);
                    TextView sb = new TextView(HisiDbActivity.this);
                    sb.setTextSize(12); sb.setTextColor(Theme.MUT);
                    col.addView(n); col.addView(sb);
                    ImageView lg = new ImageView(HisiDbActivity.this);
                    LinearLayout.LayoutParams lgp = new LinearLayout.LayoutParams(dp(44), dp(44));
                    lgp.setMargins(0, 0, dp(10), 0);
                    r.addView(lg, lgp);
                    r.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
                    TextView del = btn("حذف", false);
                    r.addView(del);
                    w.addView(r);
                    w.setLayoutParams(new AbsListView.LayoutParams(-1, -2));
                    h = new Object[]{n, sb, lg, del};
                    w.setTag(h);
                } else {
                    w = (FrameLayout) cv;
                    h = (Object[]) w.getTag();
                }
                ((TextView) h[0]).setText(names.get(i));
                ((TextView) h[1]).setText(subs.get(i));
                Logos.into(HisiDbActivity.this, (ImageView) h[2], names.get(i));
                final int idx = i;
                ((TextView) h[3]).setOnClickListener(v -> confirmDelete(Collections.singletonList(ids.get(idx)), names.get(idx)));
                return w;
            }
        };
        lv.setAdapter(ad);
        lv.setOnItemClickListener((p, v, i, id) -> rowSheet(i));
        root.addView(lv, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout row1 = new LinearLayout(this), row2 = new LinearLayout(this);
        row1.setPadding(0, dp(6), 0, 0);
        TextView bAr = btn("تعريب", false), bClean = btn("حذف اختبار/كبار", false), bLib = btn("حفظ في ملفاتي", false), bSave = btn("حفظ كملف جديد", true);
        for (TextView t : new TextView[]{bAr, bClean}) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
            p.setMargins(dp(3), 0, dp(3), 0);
            row1.addView(t, p);
        }
        for (TextView t : new TextView[]{bLib, bSave}) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
            p.setMargins(dp(3), dp(6), dp(3), 0);
            row2.addView(t, p);
        }
        root.addView(row1);
        root.addView(row2);
        bAr.setOnClickListener(v -> arabizeAll());
        bClean.setOnClickListener(v -> cleanAll());
        bLib.setOnClickListener(v -> saveToLibrary());
        bSave.setOnClickListener(v -> save());
        setContentView(root);
        Theme.applyWindow(this);
        tabs();
    }

    void tabs() {
        tabTv.setTextColor(radio ? Theme.PUR : 0xFFFFFFFF); tabTv.setBackground(rr(radio ? Theme.PUR_L : Theme.PUR, 12));
        tabRadio.setTextColor(radio ? 0xFFFFFFFF : Theme.PUR); tabRadio.setBackground(rr(radio ? Theme.PUR : Theme.PUR_L, 12));
    }

    void load() {
        ids.clear(); names.clear(); subs.clear();
        int total = 0;
        String sel = "select rowid," + q(nameCol) + (orderCol != null ? "," + q(orderCol) : "") + " from " + q(table) + where() + orderBy();
        try {
            Cursor c = sq.rawQuery(sel, null);
            int pos = 0;
            while (c.moveToNext()) {
                total++;
                pos++;
                String n = readName(c, 1);
                if (!query.isEmpty() && !n.toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT))) continue;
                ids.add(c.getLong(0));
                names.add(n.isEmpty() ? "قناة بدون اسم" : n);
                subs.add(orderCol != null && !c.isNull(2) ? "رقم " + c.getString(2) : "ترتيب " + pos);
            }
            c.close();
        } catch (Exception e) {
            toast("تعذر قراءة القنوات: " + e.getMessage());
        }
        info.setText((radio ? "راديو: " : "تلفزيون: ") + total + " قناة، المعروض " + ids.size() + (dirty ? "  (تعديلات غير محفوظة)" : ""));
        ad.notifyDataSetChanged();
    }

    void rowSheet(final int i) {
        List<String> acts = new ArrayList<>();
        acts.add("تعديل الاسم");
        if (orderCol != null) acts.add("نقل لرقم");
        acts.add("حذف");
        final String[] a = acts.toArray(new String[0]);
        new Dlg(this).setTitle(names.get(i)).setItems(a, (d, w) -> {
            if ("تعديل الاسم".equals(a[w])) rename(i);
            else if ("نقل لرقم".equals(a[w])) move(i);
            else confirmDelete(Collections.singletonList(ids.get(i)), names.get(i));
        }).show();
    }

    EditText field(String text, int type) {
        EditText e = new EditText(this);
        e.setText(text);
        e.setInputType(type);
        e.setSelectAllOnFocus(true);
        e.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        return e;
    }

    void rename(final int i) {
        final String was = names.get(i);
        final EditText e = field(was, InputType.TYPE_CLASS_TEXT);
        new Dlg(this).setTitle("تعديل الاسم").setView(e).setPositiveButton("حفظ", (d, w) -> {
            String now = e.getText().toString().trim();
            if (now.isEmpty() || now.equals(was)) return;
            try {
                writeName(ids.get(i), now);
                if (Arab.looksArabic(now) && !Arab.looksArabic(was)) Learned.put(this, was, now);
                dirty = true;
            } catch (Exception ex) { toast("خطأ: " + ex.getMessage()); }
            load();
        }).setNegativeButton("إلغاء", null).show();
    }

    /** Put the channel at a 1-based position in the current tab and renumber the tab in order. */
    void move(final int i) {
        final EditText e = field(String.valueOf(i + 1), InputType.TYPE_CLASS_NUMBER);
        new Dlg(this).setTitle("نقل القناة").setMessage("الرقم الجديد (1 لأول القائمة)").setView(e).setPositiveButton("نقل", (d, w) -> {
            int target;
            try { target = Integer.parseInt(e.getText().toString().trim()); } catch (Exception ex) { return; }
            long id = ids.get(i);
            List<Long> all = new ArrayList<>();
            long base = Long.MAX_VALUE;
            Cursor c = sq.rawQuery("select rowid, cast(" + q(orderCol) + " as integer) from " + q(table) + where() + orderBy(), null);
            while (c.moveToNext()) { all.add(c.getLong(0)); if (!c.isNull(1)) base = Math.min(base, c.getLong(1)); }
            c.close();
            if (base == Long.MAX_VALUE || base < 0) base = 1;
            all.remove(id);
            target = Math.max(1, Math.min(target, all.size() + 1));
            all.add(target - 1, id);
            sq.beginTransaction();
            try {
                for (int k = 0; k < all.size(); k++)
                    sq.execSQL("update " + q(table) + " set " + q(orderCol) + "=? where rowid=?", new Object[]{base + k, all.get(k)});
                sq.setTransactionSuccessful();
                dirty = true;
            } catch (Exception ex) {
                toast("تعذر النقل: " + ex.getMessage());
            } finally { sq.endTransaction(); }
            load();
        }).setNegativeButton("إلغاء", null).show();
    }

    void confirmDelete(final List<Long> victims, String label) {
        new Dlg(this).setMessage(victims.size() == 1 ? "حذف \"" + label + "\"؟" : "حذف " + victims.size() + " قناة؟")
            .setPositiveButton("حذف", (d, w) -> deleteIds(victims)).setNegativeButton("إلغاء", null).show();
    }

    void deleteIds(List<Long> victims) {
        sq.beginTransaction();
        try {
            for (long id : victims) sq.execSQL("delete from " + q(table) + " where rowid=?", new Object[]{id});
            sq.setTransactionSuccessful();
            dirty = true;
        } catch (Exception e) {
            toast("تعذر الحذف: " + e.getMessage());
        } finally { sq.endTransaction(); }
        load();
    }

    void arabizeAll() {
        final List<long[]> hit = new ArrayList<>();
        final List<String> to = new ArrayList<>();
        Cursor c = sq.rawQuery("select rowid," + q(nameCol) + " from " + q(table), null);
        while (c.moveToNext()) {
            String a = Arab.arabize(readName(c, 1));
            if (a != null) { hit.add(new long[]{c.getLong(0)}); to.add(a); }
        }
        c.close();
        if (hit.isEmpty()) { toast("مفيش أسماء معروفة للتعريب."); return; }
        new Dlg(this).setMessage("تعريب " + hit.size() + " قناة من القاموس؟").setPositiveButton("تعريب", (d, w) -> {
            sq.beginTransaction();
            try {
                for (int k = 0; k < hit.size(); k++) writeName(hit.get(k)[0], to.get(k));
                sq.setTransactionSuccessful();
                dirty = true;
            } catch (Exception e) {
                toast("خطأ: " + e.getMessage());
            } finally { sq.endTransaction(); }
            load();
        }).setNegativeButton("إلغاء", null).show();
    }

    void cleanAll() {
        List<Long> victims = new ArrayList<>();
        Cursor c = sq.rawQuery("select rowid," + q(nameCol) + " from " + q(table), null);
        while (c.moveToNext()) {
            String n = readName(c, 1);
            if (Arab.isTest(Arab.clean(n)) || Arab.isAdult(n)) victims.add(c.getLong(0));
        }
        c.close();
        if (victims.isEmpty()) { toast("مفيش قنوات اختبار أو للكبار."); return; }
        confirmDelete(victims, "");
    }

    byte[] bytes() throws Exception {
        sq.close();
        try { return Library.readFile(work); }
        finally { sq = SQLiteDatabase.openDatabase(work.getPath(), null, SQLiteDatabase.OPEN_READWRITE); }
    }

    void saveToLibrary() {
        final EditText e = field(fileName == null ? "HiSilicon db" : fileName, InputType.TYPE_CLASS_TEXT);
        new Dlg(this).setTitle("حفظ نسخة في ملفاتي")
            .setMessage("سنحفظ نسخة جديدة داخل التطبيق. الملف الأصلي لا يتغير.")
            .setView(e)
            .setPositiveButton("حفظ", (d, w) -> {
                try {
                    Library.Entry saved = Library.save(this, e.getText().toString(), bytes());
                    dirty = false;
                    Toast.makeText(this, "تم الحفظ في ملفاتي: " + saved.name, Toast.LENGTH_SHORT).show();
                } catch (Exception error) {
                    toast("خطأ: " + error.getMessage());
                }
                load();
            }).setNegativeButton("إلغاء", null).show();
    }

    void save() {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/octet-stream");
        String base = fileName == null ? "hisilicon" : fileName.replaceAll("\\.[^.]*$", "");
        String ext = fileName != null && fileName.contains(".") ? fileName.substring(fileName.lastIndexOf('.')) : ".db";
        i.putExtra(Intent.EXTRA_TITLE, base + "_modified" + ext);
        startActivityForResult(i, REQ_SAVE);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req != REQ_SAVE || res != RESULT_OK || data == null || data.getData() == null) return;
        try (OutputStream os = getContentResolver().openOutputStream(data.getData(), "wt")) {
            os.write(bytes());
            dirty = false;
            Proxy.bump(this, "save.hisidb");
            Toast.makeText(this, "تم حفظ الملف الجديد", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            toast("خطأ: " + e.getMessage());
        }
        load();
    }

    void leave() {
        if (dirty) new Dlg(this).setMessage("الرجوع بدون حفظ؟")
            .setPositiveButton("رجوع", (d, w) -> finish()).setNegativeButton("بقاء", null).show();
        else finish();
    }

    @Override
    public void onBackPressed() { leave(); }

    @Override
    protected void onDestroy() { super.onDestroy(); Logos.shutdown(); try { if (sq != null) sq.close(); } catch (Exception ignored) { } }
}
